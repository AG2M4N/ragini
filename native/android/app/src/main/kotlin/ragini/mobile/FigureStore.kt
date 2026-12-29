package ragini.mobile

import android.content.Context
import android.content.SharedPreferences
import ragini.core.SavedFigures

/**
 * Keeps the Home figures between launches, encrypted and in a file of their
 * own. [SavedFigures] is the only type it takes, because it has no room for
 * patient details. Everything here reads or writes the disk, so call it off the
 * main thread.
 *
 * It is only a copy of what the server has: whatever goes wrong with it, the
 * app carries on without.
 */
internal class FigureStore(context: Context) {
    private val prefs: SharedPreferences? = attempt {
        openEncryptedPrefs(context.applicationContext, FILE, probe = KEY)
    }

    fun read(): SavedFigures? =
        attempt { prefs?.getString(KEY, null) }?.let { SavedFigures.parse(it) }

    fun write(figures: SavedFigures) {
        attempt { prefs?.edit()?.putString(KEY, figures.toJson())?.commit() }
    }

    fun delete() {
        attempt { prefs?.edit()?.remove(KEY)?.commit() }
    }

    private fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: Exception) { // whatever the phone's Keystore comes up with
        null
    }

    private companion object {
        const val FILE = "ragini_figures"
        const val KEY = "home"
    }
}
