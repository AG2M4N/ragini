package ragini.mobile

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import ragini.mobile.theme.RaginiTheme
import ragini.mobile.ui.RootScreen

class MainActivity : ComponentActivity() {
    private val appState: AppState by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light icons on the app's dark background, whatever the system theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            RaginiTheme {
                CompositionLocalProvider(LocalAppState provides appState) {
                    RootScreen()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appState.connection.onForeground()
    }
}
