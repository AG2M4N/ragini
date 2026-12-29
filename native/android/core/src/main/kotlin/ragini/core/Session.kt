package ragini.core

import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/**
 * Who is signed in, and the API client that acts for them.
 *
 * @param baseUrl see [ApiClient]; usually [ServerAddress.await].
 * @param onExpired called when the server stops accepting this session: it ran
 *   out, or the account was signed in on another device. [user] is already
 *   null by then. May be called on any thread.
 */
class Session(
    private val tokens: TokenStore,
    baseUrl: suspend (isRead: Boolean) -> String,
    http: OkHttpClient = ApiClient.defaultHttpClient(),
    onExpired: () -> Unit = {},
) {
    private val currentUser = MutableStateFlow(
        if (tokens.accessToken != null) tokens.user else null,
    )

    /** The signed-in user, or null. */
    val user: StateFlow<User?> = currentUser.asStateFlow()

    val isSignedIn: Boolean get() = currentUser.value != null
    val isOwner: Boolean get() = hasRole(UserRole.OWNER)

    val api: Endpoints = Endpoints(
        ApiClient(
            http = http,
            tokens = tokens,
            baseUrl = baseUrl,
            onAuthExpired = {
                currentUser.value = null
                onExpired()
            },
        ),
    )

    fun hasRole(vararg allowed: UserRole): Boolean {
        val role = currentUser.value?.role ?: return false
        return role in allowed
    }

    /**
     * Signs in and stores the tokens. An account can be signed in on one device
     * at a time: without [force] this throws [ApiException] 409 when it is
     * already signed in somewhere else.
     */
    suspend fun login(username: String, password: String, force: Boolean = false): User {
        val response = api.auth.login(username, password, force)
        tokens.save(response.accessToken, response.refreshToken, response.user)
        currentUser.value = response.user
        return response.user
    }

    /**
     * Signs out here and, if the server can be reached quickly, there too.
     * The server is told first because it only accepts a sign-out from a
     * session that is still valid; if it never hears, the next sign-in is
     * treated as "already signed in elsewhere".
     */
    suspend fun logout() {
        try {
            val refreshToken = tokens.refreshToken
            if (refreshToken != null) {
                withTimeoutOrNull(LOGOUT_TIMEOUT_MS) { api.auth.logout(refreshToken) }
            }
        } catch (e: ApiException) {
            // Best effort.
        } catch (e: IOException) {
            // Best effort.
        } finally {
            tokens.clear()
            currentUser.value = null
        }
    }

    /** Re-reads the signed-in user from the server (role, last sign-in time). */
    suspend fun refreshUser(): User {
        val fresh = api.auth.me()
        if (isSignedIn) {
            tokens.updateUser(fresh)
            currentUser.value = fresh
        }
        return fresh
    }

    private companion object {
        const val LOGOUT_TIMEOUT_MS = 4_000L
    }
}
