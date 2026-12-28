package ragini.mobile.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ragini.core.userMessage

// Loading and acting, the way every screen does it.

/** Something a screen reads from the server. Get one from [rememberLoad]. */
@Stable
class LoadState<T : Any> internal constructor() {
    /** The latest value. Kept while reloading and when a reload fails. */
    var value: T? by mutableStateOf(null)
        private set

    /** Why the last attempt failed, ready to show; null when it worked. */
    var error: String? by mutableStateOf(null)
        private set

    /** True from [refresh] until it finishes — for the pull-to-refresh spinner. */
    var refreshing: Boolean by mutableStateOf(false)
        private set

    /** Nothing to show yet, and nothing has gone wrong. */
    val loading: Boolean get() = value == null && error == null

    internal var generation: Int by mutableIntStateOf(0)
        private set

    /** Loads again now: after pulling down, or after changing something. */
    fun refresh() {
        refreshing = true
        generation++
    }

    internal fun skip() {
        refreshing = false
    }

    internal suspend fun run(load: suspend () -> T) {
        try {
            value = load()
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.userMessage()
        }
        refreshing = false
    }
}

// Lives as long as the screen is on the back stack, so coming back to it shows
// the previous data at once while it reloads.
internal class LoadStore : ViewModel() {
    val states = mutableMapOf<String, LoadState<*>>()
}

/**
 * Loads something when the screen appears, again whenever the app returns to
 * the foreground, and every [refreshEveryMs] while it is visible.
 *
 * ```
 * val api = currentApi()
 * val stats = rememberLoad("stats", refreshEveryMs = 30_000) { api.stats.get() }
 * ```
 *
 * @param key names what is loaded, unique within the screen. Include everything
 *   the request depends on ("records/$filter"), so a change loads anew.
 * @param enabled false to not load, e.g. what only owners may see.
 */
@Composable
fun <T : Any> rememberLoad(
    key: String,
    refreshEveryMs: Long? = null,
    enabled: Boolean = true,
    load: suspend () -> T,
): LoadState<T> {
    val store: LoadStore = viewModel()
    val state = remember(store, key) {
        @Suppress("UNCHECKED_CAST")
        store.states.getOrPut(key) { LoadState<T>() } as LoadState<T>
    }
    val latestLoad by rememberUpdatedState(load)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(state, lifecycleOwner, enabled, refreshEveryMs, state.generation) {
        if (!enabled) {
            state.skip()
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            state.run { latestLoad() }
            while (refreshEveryMs != null) {
                delay(refreshEveryMs)
                state.run { latestLoad() }
            }
        }
    }
    return state
}

/** Something the user does. Get one from [rememberAction]. */
@Stable
class ActionState internal constructor(private val scope: CoroutineScope) {
    var busy: Boolean by mutableStateOf(false)
        private set

    /** Why it failed, ready to show; null when it worked or is running. */
    var error: String? by mutableStateOf(null)
        private set

    fun clearError() {
        error = null
    }

    /** Runs [block], unless the previous one is still running. */
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.userMessage()
            } finally {
                busy = false
            }
        }
    }
}

/**
 * For buttons that call the server. The call is cancelled when the user leaves
 * the screen.
 *
 * ```
 * val save = rememberAction()
 * PrimaryButton("Save", busy = save.busy, onClick = {
 *     save.run { api.records.updateContact(id, update); record.refresh() }
 * })
 * save.error?.let { ErrorBox(it) }
 * ```
 */
@Composable
fun rememberAction(): ActionState {
    val scope = rememberCoroutineScope()
    return remember(scope) { ActionState(scope) }
}
