package ragini.mobile.connection

import android.content.Context
import android.os.Build
import android.provider.Settings
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ragini.core.TailnetStatus
import tailnet.Tailnet

/** [message] is fit to show. */
class TailnetException(message: String, cause: Throwable) : Exception(message, cause)

/**
 * The Tailscale node built into the app (tailnet.aar, compiled from Go). Only
 * this app's traffic goes through it, so it needs no VPN permission. All calls
 * run off the main thread and throw [TailnetException] on failure.
 */
class TailnetNode(context: Context) {
    private val app: Context = context.applicationContext

    @Volatile
    private var started = false

    /** Does nothing when the node is already running. */
    suspend fun start() {
        call {
            // Holds the node's identity, so the phone stays signed in, and
            // everything else Tailscale writes.
            val stateDir = File(app.filesDir, "tailnet")
            stateDir.mkdirs()
            Tailnet.start(stateDir.absolutePath, hostname())
        }
        started = true
    }

    suspend fun status(): TailnetStatus = call { TailnetStatus.parse(Tailnet.state()) }

    /** A base URL on 127.0.0.1 that reaches [target] through the tailnet. */
    suspend fun proxy(target: String): String = call { Tailnet.proxy(target) }

    /**
     * Call when the app returns to the foreground. Returns the forwarder's
     * address, which may have changed, or null when there is none.
     */
    suspend fun resume(target: String): String? {
        if (!started) return null
        return call { Tailnet.resume(target) }.takeIf { it.isNotEmpty() }
    }

    /**
     * Removes this phone from the Tailscale network. The node has to be running
     * to be told, so it is started first if clinic Wi-Fi was used until now.
     */
    suspend fun logout() {
        start()
        call { Tailnet.logout() }
    }

    /** Recent log lines, newest last. */
    suspend fun logs(): String = if (started) call { Tailnet.logs() } else ""

    // Catches Throwable, not just Exception: on a CPU type the library was not
    // built for, loading it fails with an Error. No suspend function is called
    // inside, so this cannot swallow a cancellation.
    private suspend fun <T> call(block: () -> T): T = try {
        withContext(Dispatchers.IO) {
            try {
                block()
            } catch (e: LinkageError) {
                throw TailnetException("The built-in Tailscale does not support this phone.", e)
            } catch (e: Throwable) {
                throw TailnetException(e.message ?: e.toString(), e)
            }
        }
    } catch (e: TailnetException) {
        // A call cannot be interrupted, so it may fail long after it was given
        // up on. Whoever gave up, say because Wi-Fi works, must not hear of it.
        currentCoroutineContext().ensureActive()
        throw e
    }

    /** This phone's name in the Tailscale admin console: "ragini-android-…". */
    private fun hostname(): String {
        val name = Settings.Global.getString(app.contentResolver, "device_name") ?: Build.MODEL
        val device = (name ?: "phone")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(30)
            .trimEnd('-')
        return "ragini-android-" + device.ifEmpty { "phone" }
    }
}
