// STUB for tools/typecheck.sh, from memory of okhttp 4.12.0. Does nothing when run.
package okhttp3

import java.io.Closeable
import java.io.IOException
import java.util.concurrent.TimeUnit

class MediaType {
    companion object {
        fun String.toMediaType(): MediaType = TODO()
    }
}

abstract class RequestBody {
    companion object {
        fun String.toRequestBody(contentType: MediaType? = null): RequestBody = TODO()
        fun ByteArray.toRequestBody(
            contentType: MediaType? = null, offset: Int = 0, byteCount: Int = size,
        ): RequestBody = TODO()
    }
}

abstract class ResponseBody : Closeable {
    fun bytes(): ByteArray = TODO()
    fun string(): String = TODO()
}

class Response(val code: Int, val message: String, val body: ResponseBody?) : Closeable {
    val isSuccessful: Boolean get() = TODO()
    override fun close() {}
}

class Request {
    open class Builder {
        open fun url(url: String): Builder = this
        open fun header(name: String, value: String): Builder = this
        open fun addHeader(name: String, value: String): Builder = this
        open fun method(method: String, body: RequestBody?): Builder = this
        open fun build(): Request = TODO()
    }
}

interface Callback {
    fun onFailure(call: Call, e: IOException)
    fun onResponse(call: Call, response: Response)
}

interface Call {
    fun execute(): Response
    fun enqueue(responseCallback: Callback)
    fun cancel()
}

open class OkHttpClient {
    open fun newBuilder(): Builder = TODO()
    open fun newCall(request: Request): Call = TODO()

    class Builder {
        fun connectTimeout(timeout: Long, unit: TimeUnit): Builder = this
        fun writeTimeout(timeout: Long, unit: TimeUnit): Builder = this
        fun readTimeout(timeout: Long, unit: TimeUnit): Builder = this
        fun callTimeout(timeout: Long, unit: TimeUnit): Builder = this
        fun retryOnConnectionFailure(retryOnConnectionFailure: Boolean): Builder = this
        fun build(): OkHttpClient = TODO()
    }
}
