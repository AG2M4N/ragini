package ragini.mobile.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** Calls [onTick] now, regularly, and at once when the app comes back. */
@Composable
private fun Tick(everyMs: Long, onTick: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                onTick()
                delay(everyMs)
            }
        }
    }
}

/**
 * The time, moving on every few seconds, so that "5m ago", "Online" and "Today"
 * do not go stale while a reload keeps returning the same data.
 */
@Composable
internal fun rememberNow(everyMs: Long = 15_000L): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    Tick(everyMs) { now = System.currentTimeMillis() }
    return now
}

/** Today as "2026-12-29". Recomposes only when it changes, at midnight. */
@Composable
internal fun rememberToday(): String {
    var today by remember { mutableStateOf(isoDay(Date())) }
    Tick(everyMs = 15_000L) { today = isoDay(Date()) }
    return today
}

private fun isoDay(date: Date): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
