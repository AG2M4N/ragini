package ragini.mobile.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Light touch feedback. Android leaves it out when the user has switched it
 * off. Get it from [rememberHaptics].
 */
@Stable
class Haptics internal constructor(private val view: View) {
    /** Another chip, day or bar was chosen. */
    fun select() = perform(HapticFeedbackConstants.CLOCK_TICK)

    /** What was asked for has been done. */
    fun success() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        },
    )

    fun failure() = perform(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        },
    )

    private fun perform(feedback: Int) {
        view.performHapticFeedback(feedback)
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}
