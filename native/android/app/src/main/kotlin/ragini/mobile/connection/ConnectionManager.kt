package ragini.mobile.connection

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import ragini.core.ServerAddress
import ragini.core.ServerConfig
import ragini.core.probeServer

/** How the user wants the app to reach the server. */
enum class ConnectionMode(val label: String) {
    AUTOMATIC("Automatic"),
    LAN_ONLY("Clinic Wi-Fi"),
    TAILSCALE_ONLY("Tailscale"),
}

/** How it is reached right now. */
enum class ConnectionRoute(val label: String) {
    LAN("Clinic Wi-Fi"),
    TAILSCALE("Tailscale"),
}

sealed interface ConnectionState {
    data object Connecting : ConnectionState

    data class Ready(val route: ConnectionRoute) : ConnectionState

    /** This phone has to be added to the clinic's tailnet, in the browser. */
    data class NeedsSignIn(val authUrl: String) : ConnectionState

    /** Signed in to Tailscale; an admin still has to approve the phone. */
    data object NeedsApproval : ConnectionState

    data class Failed(val message: String) : ConnectionState
}

/**
 * Decides how to reach the server: straight to the clinic LAN when the server
 * answers there, otherwise through the embedded Tailscale node. Requests get
 * their address from [baseUrl], which waits while there is no way at all.
 */
class ConnectionManager(
    context: Context,
    private val http: OkHttpClient,
    private val tailnet: TailnetNode,
    private val scope: CoroutineScope,
) {
    private val prefs = context.applicationContext
        .getSharedPreferences("ragini_connection", Context.MODE_PRIVATE)

    private val config: ServerConfig = context.applicationContext.assets
        .open("server-config.json")
        .bufferedReader()
        .use { ServerConfig.parse(it.readText()) }

    private val mutableState = MutableStateFlow<ConnectionState>(ConnectionState.Connecting)
    val state: StateFlow<ConnectionState> = mutableState.asStateFlow()

    val isReady: Boolean get() = mutableState.value is ConnectionState.Ready

    private val mutableMode = MutableStateFlow(savedMode())
    val mode: StateFlow<ConnectionMode> = mutableMode.asStateFlow()

    private val mutableDrops = MutableStateFlow(0)

    /**
     * Counts how often a working connection was lost. A reply that was still on
     * its way then will not arrive, so what was asked for has to be asked again.
     */
    val drops: StateFlow<Int> = mutableDrops.asStateFlow()

    // Set exactly while the state is Ready.
    private val address = ServerAddress()

    /** Where to send a request; see [ServerAddress.await]. */
    suspend fun baseUrl(isRead: Boolean): String = address.await(isRead)

    private var job: Job? = null
    private var lastRecheck = 0L

    fun setMode(mode: ConnectionMode) {
        if (mode == mutableMode.value) return
        mutableMode.value = mode
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        restart(showConnecting = true, resumed = false)
    }

    /**
     * Signs this phone out of Tailscale, then works out the connection again.
     * Using Tailscale afterwards needs a new sign-in.
     */
    suspend fun signOutOfTailscale() {
        tailnet.logout()
        prefs.edit().remove(KEY_USED_TAILSCALE).remove(KEY_ROUTE).apply()
        retry()
    }

    /** "Try again". */
    fun retry() = restart(showConnecting = true, resumed = false)

    /**
     * The app was opened, or came back to the foreground, perhaps on another
     * network. A working connection stays in use until a better one has been
     * found.
     */
    fun onForeground() {
        val opened = job == null
        restart(showConnecting = opened, resumed = !opened)
    }

    /**
     * A request got no answer although there seemed to be a connection: the
     * phone may have left the clinic's Wi-Fi. Looks again, but not every time.
     */
    fun onUnreachable() {
        val now = SystemClock.elapsedRealtime()
        if (!isReady || now - lastRecheck < RECHECK_MS) return
        // It may also be the server that is down. A phone that has never been on
        // Tailscale would then be asked to sign in there, for nothing.
        if (mutableMode.value == ConnectionMode.AUTOMATIC && isReady(ConnectionRoute.LAN) &&
            !prefs.getBoolean(KEY_USED_TAILSCALE, false)
        ) {
            return
        }
        lastRecheck = now
        restart(showConnecting = false, resumed = true)
    }

    /** The server's own address, for showing — never the local forwarder's. */
    fun serverAddress(route: ConnectionRoute): String {
        val url = when (route) {
            ConnectionRoute.LAN -> config.lanBaseUrl
            ConnectionRoute.TAILSCALE -> config.tailnetBaseUrl
        }
        return url.substringAfter("://")
    }

    /** The node's last log lines, for "Show connection details". */
    suspend fun logTail(): String {
        val lines = try {
            tailnet.logs()
        } catch (e: TailnetException) {
            e.message.orEmpty()
        }
        return lines.lines().takeLast(40).joinToString("\n").ifBlank { "No log lines yet." }
    }

    // Everything below runs on the main thread, so a cancelled attempt can
    // never overwrite the state set by the one that replaced it.

    private fun restart(showConnecting: Boolean, resumed: Boolean) {
        job?.cancel()
        if (showConnecting) notReady(ConnectionState.Connecting)
        job = scope.launch {
            if (resumed) reviveForwarder()
            when (mutableMode.value) {
                ConnectionMode.AUTOMATIC -> automatic(resumed)
                ConnectionMode.LAN_ONLY -> waitForLan()
                ConnectionMode.TAILSCALE_ONLY -> followTailnet(resumed)
            }
        }
    }

    private fun ready(route: ConnectionRoute, baseUrl: String) {
        address.set(baseUrl)
        mutableState.value = ConnectionState.Ready(route)
        if (lastRoute() == route) return
        val edit = prefs.edit().putString(KEY_ROUTE, route.name)
        if (route == ConnectionRoute.TAILSCALE) edit.putBoolean(KEY_USED_TAILSCALE, true)
        edit.apply()
    }

    private fun notReady(state: ConnectionState) {
        val lost = isReady
        address.clear()
        mutableState.value = state
        // Last: whoever is told asks again at once, and has to wait then.
        if (lost) mutableDrops.value++
    }

    /**
     * The system may have closed the forwarder's socket while the app was away.
     * This takes no time when it has not, and requests wait for it, so that the
     * first ones do not run into a dead port.
     */
    private suspend fun reviveForwarder() {
        if (!isReady(ConnectionRoute.TAILSCALE)) return
        val before = address.current
        address.clear()
        val reopened = try {
            tailnet.resume(config.tailnetBaseUrl)
        } catch (e: TailnetException) {
            null // followTailnet finds out what is wrong
        }
        (reopened ?: before)?.let(address::set)
    }

    /** Wi-Fi when it answers, otherwise Tailscale. */
    private suspend fun automatic(resumed: Boolean): Unit = coroutineScope {
        // Where Tailscale is in use, or was the last time, there is probably no
        // clinic Wi-Fi. Then nobody waits for that to be certain: both are
        // tried at once, and Wi-Fi still wins if it answers.
        val together = isReady(ConnectionRoute.TAILSCALE) ||
            lastRoute() == ConnectionRoute.TAILSCALE
        if (!together && tryLan()) return@coroutineScope
        val tailscale = launch { followTailnet(resumed) }
        var onLan = together && tryLan()
        while (!onLan) {
            // Until Tailscale is carrying traffic, keep trying the clinic's
            // Wi-Fi address as well: the first check can simply have been too
            // early, and a direct connection needs no sign-in.
            mutableState.first { it != ConnectionState.Ready(ConnectionRoute.TAILSCALE) }
            delay(POLL_MS)
            onLan = !isReady(ConnectionRoute.TAILSCALE) && tryLan()
        }
        tailscale.cancel()
    }

    private suspend fun tryLan(): Boolean {
        if (probeServer(http, config.lanBaseUrl)) {
            ready(ConnectionRoute.LAN, config.lanBaseUrl)
            return true
        }
        // It was in use, and is gone.
        if (isReady(ConnectionRoute.LAN)) notReady(ConnectionState.Connecting)
        return false
    }

    private suspend fun waitForLan() {
        // Wi-Fi may need a moment to reconnect after the phone wakes up.
        var attempt = 1
        while (!tryLan()) {
            if (attempt >= LAN_ATTEMPTS) {
                notReady(
                    ConnectionState.Failed(
                        "The clinic server does not answer on this network. " +
                            "Join the clinic Wi-Fi, or switch the connection to Automatic.",
                    ),
                )
            }
            attempt++
            delay(LAN_RETRY_MS)
        }
    }

    /**
     * Keeps the node running and follows its state until cancelled. After a
     * failure it tries again by itself, because requests are waiting.
     */
    private suspend fun followTailnet(resumed: Boolean) {
        while (true) {
            try {
                watchTailnet(resumed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notReady(ConnectionState.Failed(e.message ?: e.toString()))
            }
            delay(TAILNET_RETRY_MS)
        }
    }

    /** Starts the node, then follows its state until cancelled or it fails. */
    private suspend fun watchTailnet(resumed: Boolean) {
        // Not in use a moment ago, but its forwarder may be needed now.
        if (resumed && !isReady(ConnectionRoute.TAILSCALE)) tailnet.resume(config.tailnetBaseUrl)
        tailnet.start()
        while (true) {
            val status = tailnet.status()
            when {
                status.state == "Running" ->
                    ready(ConnectionRoute.TAILSCALE, tailnet.proxy(config.tailnetBaseUrl))
                status.state == "NeedsLogin" && status.authUrl.isNotEmpty() ->
                    notReady(ConnectionState.NeedsSignIn(status.authUrl))
                status.state == "NeedsMachineAuth" -> notReady(ConnectionState.NeedsApproval)
                else -> notReady(ConnectionState.Connecting)
            }
            // Keep watching when connected: the sign-in can expire or be
            // revoked.
            delay(if (status.state == "Running") READY_POLL_MS else POLL_MS)
        }
    }

    private fun isReady(route: ConnectionRoute): Boolean =
        mutableState.value == ConnectionState.Ready(route)

    private fun savedMode(): ConnectionMode {
        val saved = prefs.getString(KEY_MODE, null)
        return ConnectionMode.entries.firstOrNull { it.name == saved } ?: ConnectionMode.AUTOMATIC
    }

    /** How the server was reached the last time that worked. */
    private fun lastRoute(): ConnectionRoute? {
        val saved = prefs.getString(KEY_ROUTE, null)
        return ConnectionRoute.entries.firstOrNull { it.name == saved }
    }

    private companion object {
        const val KEY_MODE = "mode"
        const val KEY_ROUTE = "last_route"
        const val KEY_USED_TAILSCALE = "used_tailscale"
        const val LAN_ATTEMPTS = 3
        const val LAN_RETRY_MS = 2_000L
        const val POLL_MS = 1_500L
        const val READY_POLL_MS = 5_000L
        const val TAILNET_RETRY_MS = 10_000L
        const val RECHECK_MS = 15_000L
    }
}
