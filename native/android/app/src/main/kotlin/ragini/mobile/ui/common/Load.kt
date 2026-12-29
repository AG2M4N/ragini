package ragini.mobile.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ragini.core.ApiException
import ragini.core.userMessage
import ragini.mobile.AppState
import ragini.mobile.HoldsUserData
import ragini.mobile.LocalAppState
import ragini.mobile.Snapshot
import ragini.mobile.components.Haptics
import ragini.mobile.components.rememberHaptics
import ragini.mobile.connection.ConnectionState

// Loading and acting, the way every screen does it.

/** A value fetched longer ago than this counts as old when the app comes back. */
private const val OLD_AFTER_MS = 60_000L

/**
 * Something a screen reads from the server. Get one from [rememberLoad]. It
 * starts with the last known value, if there is one, and updates it in place.
 */
@Stable
class LoadState<T : Any> internal constructor(private val key: String, private val app: AppState) {
    private val known: Snapshot<T>? = app.snapshots.get(key)

    /** The latest value. Kept while reloading and when a reload fails. */
    var value: T? by mutableStateOf(known?.value)
        private set

    /** When [value] arrived, in milliseconds since 1970; 0 without one. */
    var fetchedAt: Long by mutableLongStateOf(known?.fetchedAt ?: 0L)
        private set

    /**
     * True once [value] has arrived during this visit to the screen. False for
     * one that was kept from earlier, or that a change has made out of date.
     */
    var fresh: Boolean by mutableStateOf(false)
        private set

    private var failure: String? by mutableStateOf(null)
    private var asked: Boolean by mutableStateOf(false)

    /** The last attempt failed. */
    val failed: Boolean get() = failure != null

    /**
     * Why the last attempt failed, ready to show. Null when it worked, and also
     * when an update nobody asked for failed while there is a value to show.
     */
    val error: String? get() = failure?.takeIf { value == null || asked }

    /**
     * Like [error], but also when [value] is only a copy from earlier: for a
     * page about one thing, which may be gone by now.
     */
    val errorUnlessFresh: String? get() = failure?.takeIf { !fresh || asked }

    /** True from [refresh] until it finishes — for the pull-to-refresh spinner. */
    var refreshing: Boolean by mutableStateOf(false)
        private set

    /** Nothing to show yet, and nothing has gone wrong. */
    val loading: Boolean get() = value == null && failure == null

    internal var generation: Int by mutableIntStateOf(0)
        private set

    /**
     * Loads again now, because the user asked for it or changed something.
     * Without a connection the request waits, and nothing spins meanwhile.
     */
    fun refresh() {
        failure = null
        asked = true
        refreshing = app.connection.isReady
        if (app.connection.state.value is ConnectionState.Failed) app.connection.retry()
        generation++
    }

    /** Loads again now without showing it, when the request itself has changed. */
    fun reload() {
        generation++
    }

    /**
     * After a change made here: [value] is known to be old, so it no longer
     * counts as [fresh]. Returns when the new one, or an error, is there, or
     * when the connection is lost.
     */
    suspend fun refreshAndWait() {
        fresh = false
        refresh()
        snapshotFlow { refreshing }.first { !it }
    }

    internal fun endRefreshing() {
        refreshing = false
    }

    /** The app is visible again, perhaps after hours. */
    internal fun expire(refreshEveryMs: Long?) {
        val oldAfter = maxOf(OLD_AFTER_MS, 2 * (refreshEveryMs ?: 0))
        if (System.currentTimeMillis() - fetchedAt > oldAfter) fresh = false
    }

    internal suspend fun run(load: suspend () -> T) {
        val epoch = app.snapshots.epoch
        val startedIn = generation
        try {
            // Off the main thread, for the decoding: a day of records is a lot
            // to read in the middle of a scroll or an animation.
            val loaded = withContext(Dispatchers.Default) { load() }
            // Asked for before a change that was made meanwhile; the next load
            // is about to start.
            if (startedIn != generation) return
            val now = System.currentTimeMillis()
            value = loaded
            fetchedAt = now
            fresh = true
            failure = null
            asked = false
            app.snapshots.put(key, loaded, now, epoch)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is ApiException && e.status == 404) {
                // Gone: what is on screen can no longer be worked with.
                fresh = false
                app.snapshots.forget(key)
            }
            failure = e.userMessage()
            if (e is IOException) app.connection.onUnreachable()
        }
        refreshing = false
    }
}

// Lives as long as the screen is on the back stack, so coming back to it finds
// everything as it was.
internal class LoadStore : ViewModel(), HoldsUserData {
    val states = mutableMapOf<String, LoadState<*>>()

    override fun forgetUserData() = states.clear()
}

/**
 * Loads something when the screen appears, again whenever the app returns to
 * the foreground or the connection to the server, and every [refreshEveryMs]
 * while it is visible. Without a connection the request waits for one.
 *
 * ```
 * val api = currentApi()
 * val stats = rememberLoad("stats", refreshEveryMs = 30_000) { api.stats.get() }
 * ```
 *
 * @param key names what is loaded, for the whole app: its last value is shown
 *   wherever the same key is used again. Include everything the request depends
 *   on ("records/$filter"), so a change loads anew.
 * @param enabled false to not load, e.g. what only owners may see.
 */
@Composable
fun <T : Any> rememberLoad(
    key: String,
    refreshEveryMs: Long? = null,
    enabled: Boolean = true,
    load: suspend () -> T,
): LoadState<T> {
    val app = LocalAppState.current
    val store: LoadStore = viewModel()
    val state = remember(store, key) {
        app.snapshots.clearsToo(store)
        @Suppress("UNCHECKED_CAST")
        store.states.getOrPut(key) { LoadState<T>(key, app) } as LoadState<T>
    }
    val latestLoad by rememberUpdatedState(load)
    // Not a key of the effect: another interval is no reason to load again.
    val latestInterval by rememberUpdatedState(refreshEveryMs)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(state, lifecycleOwner, enabled, state.generation) {
        if (!enabled) {
            state.endRefreshing()
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            state.expire(latestInterval)
            // Starts over whenever the connection is lost. The new request then
            // waits, and so goes out the moment there is a connection again.
            app.connection.drops.collectLatest {
                if (!app.connection.isReady) state.endRefreshing()
                // The screen may still be fading away after signing out.
                while (app.session.isSignedIn) {
                    state.run { latestLoad() }
                    delay(latestInterval ?: break)
                }
            }
        }
    }
    return state
}

/** Something the user does. Get one from [rememberAction]. */
@Stable
class ActionState internal constructor(
    private val scope: CoroutineScope,
    private val haptics: Haptics,
) {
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
                haptics.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.userMessage()
                haptics.failure()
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
 * RevealError(save.error)
 * ```
 */
@Composable
fun rememberAction(): ActionState {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    return remember(scope, haptics) { ActionState(scope, haptics) }
}
