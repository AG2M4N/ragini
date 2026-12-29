package ragini.core

import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Nothing was sent, because there is no way to the server yet. [message] is fit to show. */
class NotConnectedException :
    IOException("Not connected to the clinic server yet. Try again in a moment.")

/**
 * Where requests go. The connection sets it when there is a way to the server
 * and clears it when there is none; requests made in between wait here.
 *
 * @param writeLimitMs how long a request that changes something waits. Someone
 *   is watching it, and it should not go out long after they gave up.
 */
class ServerAddress(private val writeLimitMs: Long = 20_000) {
    private val url = MutableStateFlow<String?>(null)

    /** Null while there is no way to the server. */
    val current: String? get() = url.value

    fun set(baseUrl: String) {
        url.value = baseUrl
    }

    fun clear() {
        url.value = null
    }

    /**
     * The base URL, as soon as there is one. A read waits for as long as it
     * takes, or until it is cancelled; anything else fails with
     * [NotConnectedException] after a while.
     */
    suspend fun await(isRead: Boolean): String {
        url.value?.let { return it }
        if (isRead) return url.filterNotNull().first()
        return withTimeoutOrNull(writeLimitMs) { url.filterNotNull().first() }
            ?: throw NotConnectedException()
    }
}
