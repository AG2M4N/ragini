package ragini.mobile.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import ragini.mobile.LocalAppState
import ragini.mobile.RootPhase
import ragini.mobile.navigation.AppNav
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiColors
import ragini.mobile.ui.login.LoginScreen

/** Reading the session takes a moment; only a slow phone needs to be told. */
private const val LAUNCH_PATIENCE_MS = 700L

/** Launch → login or the app itself. */
@Composable
fun RootScreen() {
    val phase by LocalAppState.current.phase.collectAsStateWithLifecycle()
    AnimatedContent(
        targetState = phase,
        modifier = Modifier.fillMaxSize().background(RaginiColors.bg),
        transitionSpec = { Motion.rootIn togetherWith Motion.rootOut using null },
        contentAlignment = Alignment.Center,
        label = "root",
    ) { shown ->
        when (shown) {
            RootPhase.LOADING -> Launching()
            RootPhase.LOGIN -> LoginScreen()
            RootPhase.MAIN -> AppNav()
        }
    }
}

@Composable
private fun Launching() {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LAUNCH_PATIENCE_MS)
        slow = true
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (slow) CircularProgressIndicator(color = RaginiColors.accent)
    }
}
