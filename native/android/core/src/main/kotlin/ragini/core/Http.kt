package ragini.core

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal class HttpResult(val status: Int, val bytes: ByteArray) {
    val isSuccess: Boolean get() = status in 200..299
    val text: String get() = String(bytes, Charsets.UTF_8)
}

/** Runs the call off the caller's thread; cancelling the coroutine cancels it. */
internal suspend fun OkHttpClient.fetch(request: Request): HttpResult =
    suspendCancellableCoroutine { continuation ->
        val call = newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use { HttpResult(it.code, it.body?.bytes() ?: ByteArray(0)) }
                } catch (e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                    return
                }
                if (continuation.isActive) continuation.resume(result)
            }
        })
    }

/**
 * True when a Ragini server answers GET /healthz at [baseUrl] within
 * [timeoutMs]. Never throws for a server that is missing or misbehaving.
 */
suspend fun probeServer(http: OkHttpClient, baseUrl: String, timeoutMs: Long = 1_500): Boolean {
    val quick = http.newBuilder()
        .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()
    return try {
        val request = Request.Builder().url("${baseUrl.trimEnd('/')}/healthz").build()
        val result = quick.fetch(request)
        // Checking the body keeps a router's or hotspot's login page from
        // passing for the server.
        result.isSuccess &&
            RaginiJson.decodeFromString(StatusResponse.serializer(), result.text).status == "ok"
    } catch (e: IOException) {
        false
    } catch (e: IllegalArgumentException) { // bad URL, or a reply that is not our JSON
        false
    }
}
