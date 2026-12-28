package expo.modules.raginitailnet

import android.system.Os
import expo.modules.kotlin.exception.CodedException
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import java.io.File
import tailnet.Tailnet

// JS-facing wrapper around the Go core (../go/tailnet.go). Every function is
// async on the JS side and runs off the main thread here, because starting the
// node and talking to it can block briefly.
class RaginiTailnetModule : Module() {
  override fun definition() = ModuleDefinition {
    Name("RaginiTailnet")

    AsyncFunction("start") { hostname: String ->
      go { Tailnet.start(stateDirectory(), hostname) }
    }

    AsyncFunction("state") {
      go { Tailnet.state() }
    }

    AsyncFunction("proxy") { target: String ->
      go { Tailnet.proxy(target) }
    }

    AsyncFunction("resume") { target: String ->
      go { Tailnet.resume(target) }
    }

    AsyncFunction("logout") {
      go { Tailnet.logout() }
    }

    AsyncFunction("stop") {
      go { Tailnet.stop() }
    }

    AsyncFunction("logs") {
      go { Tailnet.logs() }
    }
  }

  // The node's identity lives in the app's private files directory, which
  // persists across launches and app updates.
  private fun stateDirectory(): String {
    val context = appContext.reactContext
      ?: throw TailnetException("The app is not ready yet.")
    // Go has no usable default temp or home directory on Android.
    Os.setenv("TMPDIR", context.cacheDir.absolutePath, true)
    Os.setenv("HOME", context.filesDir.absolutePath, true)
    val dir = File(context.filesDir, "tailnet")
    dir.mkdirs()
    return dir.absolutePath
  }

  // Calls into the Go library. Catches Throwable, not just Exception: on a CPU
  // type the library was not built for, loading it fails with an Error.
  private fun <T> go(call: () -> T): T {
    try {
      return call()
    } catch (e: CodedException) {
      throw e
    } catch (e: Throwable) {
      throw TailnetException(e.message ?: e.toString())
    }
  }
}

internal class TailnetException(message: String) : CodedException("ERR_TAILNET", message, null)
