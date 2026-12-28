package ragini.mobile.connection

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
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
 * Decides how to reach the server and keeps [baseUrl] pointing at it: straight
 * to the clinic LAN when the server answers there, otherwise through the
 * embedded Tailscale node.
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

    private val mutableMode = MutableStateFlow(savedMode())
    val mode: StateFlow<ConnectionMode> = mutableMode.asStateFlow()

    /** Where requests are sent. Changes while the app runs. */
    @Volatile
    var baseUrl: String = config.lanBaseUrl
        private set

    private var job: Job? = null

    /** Call once, when the app is ready to talk to the server. */
    fun start() {
        if (job == null) restart(showConnecting = true, resumed = false)
    }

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
        retry()
    }

    /** "Try again". */
    fun retry() = restart(showConnecting = true, resumed = false)

    /**
     * The app came back to the foreground, perhaps on another network. A
     * working connection stays in use until a better one has been found.
     */
    fun onForeground() {
        if (job != null) restart(showConnecting = false, resumed = true)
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
        if (showConnecting) mutableState.value = ConnectionState.Connecting
        job = scope.launch {
            when (mutableMode.value) {
                ConnectionMode.AUTOMATIC -> if (!tryLan()) followTailnet(resumed)
                ConnectionMode.LAN_ONLY -> waitForLan()
                ConnectionMode.TAILSCALE_ONLY -> followTailnet(resumed)
            }
        }
    }

    private suspend fun tryLan(): Boolean {
        if (!probeServer(http, config.lanBaseUrl)) return false
        baseUrl = config.lanBaseUrl
        mutableState.value = ConnectionState.Ready(ConnectionRoute.LAN)
        return true
    }

    private suspend fun waitForLan() {
        // Wi-Fi may need a moment to reconnect after the phone wakes up.
        var attempt = 1
        while (!tryLan()) {
            if (attempt >= LAN_ATTEMPTS) {
                mutableState.value = ConnectionState.Failed(
                    "The clinic server does not answer on this network. " +
                        "Join the clinic Wi-Fi, or switch the connection to Automatic.",
                )
            }
            attempt++
            delay(LAN_RETRY_MS)
        }
    }

    /** Starts the node, then follows its state until cancelled or it fails. */
    private suspend fun followTailnet(resumed: Boolean) {
        try {
            // The system may have closed the forwarder's socket meanwhile.
            val reopened = if (resumed) tailnet.resume(config.tailnetBaseUrl) else null
            if (reopened != null && isReady(ConnectionRoute.TAILSCALE)) baseUrl = reopened

            tailnet.start()
            while (true) {
                // Until Tailscale is carrying traffic, keep trying the clinic's
                // Wi-Fi address as well: the first check can simply have been
                // too early, and a direct connection needs no sign-in.
                if (mutableMode.value == ConnectionMode.AUTOMATIC &&
                    !isReady(ConnectionRoute.TAILSCALE) && tryLan()
                ) {
                    return
                }
                val status = tailnet.status()
                mutableState.value = when {
                    status.state == "Running" -> {
                        baseUrl = tailnet.proxy(config.tailnetBaseUrl)
                        ConnectionState.Ready(ConnectionRoute.TAILSCALE)
                    }
                    status.state == "NeedsLogin" && status.authUrl.isNotEmpty() ->
                        ConnectionState.NeedsSignIn(status.authUrl)
                    status.state == "NeedsMachineAuth" -> ConnectionState.NeedsApproval
                    else -> ConnectionState.Connecting
                }
                // Keep watching when connected: the sign-in can expire or be
                // revoked.
                delay(if (status.state == "Running") READY_POLL_MS else POLL_MS)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutableState.value = ConnectionState.Failed(e.message ?: e.toString())
        }
    }

    private fun isReady(route: ConnectionRoute): Boolean =
        mutableState.value == ConnectionState.Ready(route)

    private fun savedMode(): ConnectionMode {
        val saved = prefs.getString(KEY_MODE, null)
        return ConnectionMode.entries.firstOrNull { it.name == saved } ?: ConnectionMode.AUTOMATIC
    }

    private companion object {
        const val KEY_MODE = "mode"
        const val LAN_ATTEMPTS = 3
        const val LAN_RETRY_MS = 2_000L
        const val POLL_MS = 1_500L
        const val READY_POLL_MS = 5_000L
    }
}
