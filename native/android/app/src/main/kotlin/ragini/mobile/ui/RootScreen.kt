package ragini.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ragini.mobile.LocalAppState
import ragini.mobile.RootPhase
import ragini.mobile.navigation.AppNav
import ragini.mobile.theme.RaginiColors
import ragini.mobile.ui.connection.ConnectScreen
import ragini.mobile.ui.login.LoginScreen

/** Loading → connecting → login → the app itself. */
@Composable
fun RootScreen() {
    val phase by LocalAppState.current.phase.collectAsStateWithLifecycle()
    Box(
        modifier = Modifier.fillMaxSize().background(RaginiColors.bg),
        contentAlignment = Alignment.Center,
    ) {
        when (phase) {
            RootPhase.LOADING -> CircularProgressIndicator(color = RaginiColors.accent)
            RootPhase.CONNECTING -> ConnectScreen()
            RootPhase.LOGIN -> LoginScreen()
            RootPhase.MAIN -> AppNav()
        }
    }
}
