package ragini.mobile.ui.records

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import ragini.mobile.components.Screen
import ragini.mobile.theme.RaginiText

/**
 * PLACEHOLDER — port of mobile/src/screens/RecordDetail.tsx. Replace the body; keep the
 * name and signature, which navigation/AppNav.kt uses.
 */
@Composable
fun RecordDetailScreen(id: Int) {
    Screen(title = "Record") {
        Text(text = "Record $id: this screen has not been built yet.", style = RaginiText.dim)
    }
}
