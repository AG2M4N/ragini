package ragini.mobile.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.navigation.Routes
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
import ragini.mobile.theme.Spacing

private class OwnerMenuItem(
    val label: String,
    val route: String,
    val glyph: String,
    val sub: String,
)

private val ITEMS = listOf(
    OwnerMenuItem("Users", Routes.OWNER_USERS, "👤", "Manage staff and owner accounts"),
    OwnerMenuItem("Agent Keys", Routes.OWNER_AGENT_KEYS, "🔑", "Reception PC API keys"),
    OwnerMenuItem("Audit Log", Routes.OWNER_AUDIT, "📋", "Every action by every actor"),
    OwnerMenuItem("Backups", Routes.OWNER_BACKUPS, "🗄️", "Snapshots and restore"),
    OwnerMenuItem("Config", Routes.OWNER_CONFIG, "⚙️", "Server config + recovery password"),
)

/** The owner-only sections, in a sheet from the bottom. Show it to owners only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerMenu(visible: Boolean, onClose: () -> Unit) {
    if (!visible) return
    val navigator = LocalNavigator.current
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = Radius.lg, topEnd = Radius.lg),
        containerColor = RaginiColors.card,
        contentColor = RaginiColors.paper,
        scrimColor = RaginiColors.scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = RaginiColors.border2) },
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl),
        ) {
            Text(text = "Owner tools", style = RaginiText.h1.copy(fontSize = 22.sp))
            Text(
                text = "Administrative settings — only owners see this menu.",
                color = RaginiColors.paperDim,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = Spacing.lg),
            )
            ITEMS.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(thickness = Dp.Hairline, color = RaginiColors.border)
                }
                OwnerMenuRow(item) {
                    onClose()
                    navigator.open(item.route)
                }
            }
            GhostButton(
                text = "Close",
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg),
            )
        }
    }
}

@Composable
private fun OwnerMenuRow(item: OwnerMenuItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.sm, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = item.glyph, fontSize = 22.sp, modifier = Modifier.width(40.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.label,
                color = RaginiColors.paper,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = item.sub,
                color = RaginiColors.paperMute,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(text = "›", color = RaginiColors.paperMute, fontSize = 20.sp)
    }
}
