// STUB for tools/typecheck.sh, from memory of security-crypto 1.0.0.
package androidx.security.crypto
import android.content.*
object MasterKeys{ @JvmField val AES256_GCM_SPEC:android.security.keystore.KeyGenParameterSpec=TODO(); @JvmStatic fun getOrCreate(s:android.security.keystore.KeyGenParameterSpec):String="" }
class EncryptedSharedPreferences{ enum class PrefKeyEncryptionScheme{AES256_SIV}; enum class PrefValueEncryptionScheme{AES256_GCM}
 companion object{ @JvmStatic fun create(fileName:String,masterKeyAlias:String,context:Context,a:PrefKeyEncryptionScheme,b:PrefValueEncryptionScheme):SharedPreferences=TODO() } }
