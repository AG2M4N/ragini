package ragini.mobile.ui.connection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/** Shown to a signed-in user while there is no way to the server. */
@Composable
fun ConnectScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.xl),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "CLINIC NETWORK",
            style = RaginiText.mute.copy(letterSpacing = 2.sp),
            color = RaginiColors.accent,
            modifier = Modifier.padding(bottom = Spacing.sm),
        )
        ConnectionStatus()
        Text(
            text = "CONNECTION",
            style = RaginiText.label,
            modifier = Modifier.padding(top = Spacing.xxl, bottom = Spacing.sm),
        )
        ConnectionModePicker()
        ConnectionDetails(Modifier.padding(top = Spacing.lg))
    }
}
