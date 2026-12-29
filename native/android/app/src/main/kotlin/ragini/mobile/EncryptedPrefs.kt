package ragini.mobile

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/**
 * Opens preferences encrypted with a key from the Android Keystore. Reads the
 * disk, so call it off the main thread.
 *
 * Some phones lose or corrupt the Keystore key, after which the file can never
 * be read again. It is then started over: that costs a sign-in or a reload,
 * whereas failing here would stop the app from opening.
 *
 * @param probe a key that is used in the file, read once to see that it can be.
 */
internal fun openEncryptedPrefs(context: Context, file: String, probe: String): SharedPreferences {
    fun open(): SharedPreferences {
        val prefs = EncryptedSharedPreferences.create(
            file,
            MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        // Decrypts a value now, so that a bad key shows up here.
        prefs.getString(probe, null)
        return prefs
    }
    return try {
        open()
    } catch (e: Exception) {
        Log.w("Ragini", "$file is unreadable; starting over", e)
        context.deleteSharedPreferences(file)
        open()
    }
}
