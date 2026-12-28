package ragini.core

/**
 * Where the signed-in user's tokens live. Reads happen on every request and may
 * come from any thread, so implementations keep the values in memory.
 */
interface TokenStore {
    val accessToken: String?
    val refreshToken: String?
    val user: User?

    /** Called after signing in. */
    fun save(accessToken: String, refreshToken: String, user: User)

    /** Called when the access token has been refreshed. */
    fun updateAccessToken(accessToken: String)

    fun updateUser(user: User)

    fun clear()
}

class InMemoryTokenStore(
    accessToken: String? = null,
    refreshToken: String? = null,
    user: User? = null,
) : TokenStore {
    @Volatile
    override var accessToken: String? = accessToken
        private set

    @Volatile
    override var refreshToken: String? = refreshToken
        private set

    @Volatile
    override var user: User? = user
        private set

    override fun save(accessToken: String, refreshToken: String, user: User) {
        this.accessToken = accessToken
        this.refreshToken = refreshToken
        this.user = user
    }

    override fun updateAccessToken(accessToken: String) {
        this.accessToken = accessToken
    }

    override fun updateUser(user: User) {
        this.user = user
    }

    override fun clear() {
        accessToken = null
        refreshToken = null
        user = null
    }
}
