package ragini.mobile

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ragini.core.ApiClient
import ragini.core.Endpoints
import ragini.core.Session
import ragini.core.User
import ragini.mobile.components.rememberLast
import ragini.mobile.connection.ConnectionManager
import ragini.mobile.connection.TailnetNode

/** Which of the app's top-level screens to show. */
enum class RootPhase {
    /** Reading the stored session. */
    LOADING,
    LOGIN,

    /** Signed in, whatever the connection is doing: requests wait for it. */
    MAIN,
}

/**
 * Owns what outlives any one screen: the session, the connection and the last
 * known data. In a composable, use [currentApi] and [currentUser], or
 * `LocalAppState.current` for the rest.
 */
class AppState(application: Application) : AndroidViewModel(application) {
    private val http = ApiClient.defaultHttpClient()

    val connection = ConnectionManager(application, http, TailnetNode(application), viewModelScope)

    val snapshots = Snapshots(viewModelScope)

    // Null until the encrypted store has been read.
    private val loadedSession = MutableStateFlow<Session?>(null)

    /** Available on every screen: nothing that uses it is shown before it loads. */
    val session: Session
        get() = checkNotNull(loadedSession.value) { "The session is not loaded yet" }

    val api: Endpoints get() = session.api

    private val mutableNotice = MutableStateFlow<String?>(null)

    /** Why the user is back at the login screen, when they did not sign out. */
    val signedOutNotice: StateFlow<String?> = mutableNotice.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val phase: StateFlow<RootPhase> = loadedSession
        .filterNotNull()
        .flatMapLatest { it.user }
        .map { user -> if (user == null) RootPhase.LOGIN else RootPhase.MAIN }
        .stateIn(viewModelScope, SharingStarted.Eagerly, RootPhase.LOADING)

    init {
        viewModelScope.launch {
            // One after the other: both may have to create the same key.
            val session = withContext(Dispatchers.IO) {
                Session(
                    tokens = EncryptedTokenStore(application),
                    baseUrl = connection::baseUrl,
                    http = http,
                    onExpired = {
                        mutableNotice.value = "You were signed out: the session ended, " +
                            "or the account was signed in on another device."
                    },
                )
            }
            val figures = withContext(Dispatchers.IO) { FigureStore(application) }
            val saved = withContext(Dispatchers.IO) { figures.read() }
            // Before the first screen, so that it has them from the start.
            snapshots.restore(figures, saved, session.user.value?.id)
            loadedSession.value = session
            // Nothing is kept once the session has ended, however it ended.
            session.user.collect { snapshots.belongTo(it?.id) }
        }
    }

    suspend fun login(username: String, password: String, force: Boolean = false): User {
        val user = session.login(username, password, force)
        mutableNotice.value = null
        return user
    }

    /** Returns to the login screen. Safe to call from any screen. */
    fun logout() {
        // Not the screen's scope: the screen goes away halfway through.
        viewModelScope.launch {
            session.logout()
            mutableNotice.value = null
        }
    }
}

val LocalAppState = staticCompositionLocalOf<AppState> { error("No AppState provided") }

/** The server's API, acting for the signed-in user. */
@Composable
fun currentApi(): Endpoints = LocalAppState.current.api

/**
 * The signed-in user. While signing out, still the one who was, because the
 * screen is seen fading away.
 */
@Composable
fun currentUser(): User? {
    val user by LocalAppState.current.session.user.collectAsStateWithLifecycle()
    return rememberLast(user)
}
