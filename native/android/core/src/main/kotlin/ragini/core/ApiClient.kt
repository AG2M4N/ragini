package ragini.core

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.encodeToString
import kotlinx.serialization.serializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * HTTP client for the Ragini server: bearer token, one shared refresh when the
 * access token has expired, JSON in and out.
 *
 * Every call throws [ApiException] when the server answers with an error and
 * [IOException] when it cannot be reached.
 *
 * @param baseUrl asked for every request, because the address changes while the
 *   app runs (clinic Wi-Fi, or the embedded Tailscale forwarder). It may wait
 *   until there is one, or throw [NotConnectedException]; `isRead` is true for
 *   a GET. See [ServerAddress].
 * @param onAuthExpired called once the tokens are no longer accepted and have
 *   been cleared. May be called on any thread.
 */
class ApiClient(
    private val http: OkHttpClient,
    private val tokens: TokenStore,
    private val baseUrl: suspend (isRead: Boolean) -> String,
    private val onAuthExpired: () -> Unit,
) {
    private val refreshLock = Mutex()

    suspend inline fun <reified T> get(path: String, authenticated: Boolean = true): T =
        decode(send("GET", path, null, authenticated), serializer<T>())

    suspend inline fun <reified T> delete(path: String): T =
        decode(send("DELETE", path, null, true), serializer<T>())

    /** POST without a body. */
    suspend inline fun <reified T> post(path: String): T =
        decode(send("POST", path, null, true), serializer<T>())

    suspend inline fun <reified B, reified T> post(
        path: String,
        body: B,
        authenticated: Boolean = true,
    ): T = decode(
        send("POST", path, RaginiJson.encodeToString(body), authenticated),
        serializer<T>(),
    )

    suspend inline fun <reified B, reified T> put(path: String, body: B): T =
        decode(send("PUT", path, RaginiJson.encodeToString(body), true), serializer<T>())

    suspend inline fun <reified B, reified T> patch(path: String, body: B): T =
        decode(send("PATCH", path, RaginiJson.encodeToString(body), true), serializer<T>())

    /** Raw bytes, for PDFs. */
    suspend fun bytes(path: String): ByteArray =
        execute("GET", path, null, true, accept = "*/*").bytes

    /**
     * Sends a request and returns the body of a successful reply. Prefer the
     * typed functions above.
     */
    suspend fun send(method: String, path: String, json: String?, authenticated: Boolean): String =
        execute(method, path, json, authenticated, accept = "application/json").text

    /** Decodes a successful reply. */
    fun <T> decode(body: String, deserializer: DeserializationStrategy<T>): T = try {
        RaginiJson.decodeFromString(deserializer, body)
    } catch (e: IllegalArgumentException) { // includes SerializationException
        throw IllegalStateException("The server sent a reply this app does not understand.", e)
    }

    private suspend fun execute(
        method: String,
        path: String,
        json: String?,
        authenticated: Boolean,
        accept: String,
    ): HttpResult {
        val isRead = method == "GET"
        var base = baseUrl(isRead)
        // Read after the wait for an address, during which it may have changed.
        val token = if (authenticated) tokens.accessToken else null
        var result = http.fetch(request(base, method, path, json, token, accept))

        if (result.status == 401 && authenticated && tokens.refreshToken != null) {
            val fresh = refreshAccessToken(rejected = token)
            // When the refresh fails, the original 401 is reported below.
            if (fresh != null) {
                base = baseUrl(isRead)
                result = http.fetch(request(base, method, path, json, fresh, accept))
            }
        }
        if (!result.isSuccess) throw apiException(result.status, result.text)
        return result
    }

    private fun request(
        base: String,
        method: String,
        path: String,
        json: String?,
        token: String?,
        accept: String,
    ): Request {
        val body: RequestBody? = when {
            json != null -> json.toRequestBody(JSON_TYPE)
            method == "GET" || method == "DELETE" -> null
            else -> ByteArray(0).toRequestBody(null)
        }
        val builder = try {
            Request.Builder().url(base.trimEnd('/') + path)
        } catch (e: IllegalArgumentException) {
            throw IOException("The server address is not valid.", e)
        }
        builder.header("Accept", accept)
        if (token != null) builder.header("Authorization", "Bearer $token")
        return builder.method(method, body).build()
    }

    /**
     * Returns a working access token, or null when signing in again is needed.
     * Requests that fail together wait for one refresh and share its result.
     */
    private suspend fun refreshAccessToken(rejected: String?): String? = refreshLock.withLock {
        val current = tokens.accessToken
        if (current != null && current != rejected) return@withLock current // already refreshed
        val refreshToken = tokens.refreshToken ?: return@withLock null
        // Outside the try: having no connection is no reason to sign out.
        val base = baseUrl(false)

        val fresh = try {
            val body = RaginiJson.encodeToString(RefreshRequest(refreshToken))
            val result = http.fetch(
                request(base, "POST", "/auth/refresh", body, null, "application/json"),
            )
            if (result.isSuccess) {
                RaginiJson.decodeFromString(RefreshResponse.serializer(), result.text).accessToken
            } else {
                null
            }
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) { // a reply that is not our JSON
            null
        }

        when {
            // Signed out, or in as someone else, while the refresh was running.
            tokens.refreshToken != refreshToken -> null
            fresh != null -> {
                tokens.updateAccessToken(fresh)
                fresh
            }
            else -> {
                tokens.clear()
                onAuthExpired()
                null
            }
        }
    }

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            // Generous: printing, backups and restores answer only when done.
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
