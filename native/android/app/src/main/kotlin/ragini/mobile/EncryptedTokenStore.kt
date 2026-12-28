package ragini.mobile

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import ragini.core.RaginiJson
import ragini.core.TokenStore
import ragini.core.User

/**
 * Keeps the signed-in user's tokens encrypted with a key from the Android
 * Keystore. Creating it reads the disk, so do that off the main thread; after
 * that, reads come from memory.
 */
class EncryptedTokenStore(context: Context) : TokenStore {
    private val prefs: SharedPreferences = openOrReset(context.applicationContext)

    @Volatile
    override var accessToken: String? = prefs.getString(KEY_ACCESS, null)
        private set

    @Volatile
    override var refreshToken: String? = prefs.getString(KEY_REFRESH, null)
        private set

    @Volatile
    override var user: User? = readUser()
        private set

    override fun save(accessToken: String, refreshToken: String, user: User) {
        this.accessToken = accessToken
        this.refreshToken = refreshToken
        this.user = user
        prefs.edit()
            .putString(KEY_ACCESS, accessToken)
            .putString(KEY_REFRESH, refreshToken)
            .putString(KEY_USER, RaginiJson.encodeToString(User.serializer(), user))
            .apply()
    }

    override fun updateAccessToken(accessToken: String) {
        this.accessToken = accessToken
        prefs.edit().putString(KEY_ACCESS, accessToken).apply()
    }

    override fun updateUser(user: User) {
        this.user = user
        prefs.edit()
            .putString(KEY_USER, RaginiJson.encodeToString(User.serializer(), user))
            .apply()
    }

    override fun clear() {
        accessToken = null
        refreshToken = null
        user = null
        prefs.edit().remove(KEY_ACCESS).remove(KEY_REFRESH).remove(KEY_USER).apply()
    }

    private fun readUser(): User? {
        val json = prefs.getString(KEY_USER, null) ?: return null
        return try {
            RaginiJson.decodeFromString(User.serializer(), json)
        } catch (e: IllegalArgumentException) { // includes SerializationException
            null
        }
    }

    private companion object {
        const val FILE = "ragini_session"
        const val KEY_ACCESS = "ragini_access_token"
        const val KEY_REFRESH = "ragini_refresh_token"
        const val KEY_USER = "ragini_user"

        /**
         * Some phones lose or corrupt the Keystore key, after which the file
         * can never be read again. Starting over only costs a sign-in, whereas
         * failing here would stop the app from opening.
         */
        fun openOrReset(context: Context): SharedPreferences = try {
            open(context)
        } catch (e: Exception) {
            Log.w("Ragini", "Stored session is unreadable; starting over", e)
            context.deleteSharedPreferences(FILE)
            open(context)
        }

        fun open(context: Context): SharedPreferences {
            val prefs = EncryptedSharedPreferences.create(
                FILE,
                MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
                context,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
            // Decrypts a value now, so that a bad key shows up here.
            prefs.getString(KEY_ACCESS, null)
            return prefs
        }
    }
}
