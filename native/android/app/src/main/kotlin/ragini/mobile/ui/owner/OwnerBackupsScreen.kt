package ragini.mobile.ui.owner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import ragini.core.BackupInfo
import ragini.mobile.components.AnimatedRows
import ragini.mobile.components.Badge
import ragini.mobile.components.Card
import ragini.mobile.components.ConfirmModal
import ragini.mobile.components.DangerButton
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.Reveal
import ragini.mobile.components.Screen
import ragini.mobile.components.Tone
import ragini.mobile.components.WhilePresent
import ragini.mobile.components.entrance
import ragini.mobile.currentApi
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad

@Composable
fun OwnerBackupsScreen() = OwnerOnly { BackupsContent() }

@Composable
private fun BackupsContent() {
    val api = currentApi()
    val snapshots = rememberLoad("snapshots") { api.backups.list() }
    val run = rememberAction()
    val restore = rememberAction()
    var backedUp by remember { mutableStateOf<String?>(null) }
    var restored by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf<BackupInfo?>(null) }
    var restoring by remember { mutableStateOf<String?>(null) }

    Screen(
        crumb = snapshots.crumb { "${it.size} snapshots" },
        refreshing = snapshots.refreshing,
        onRefresh = snapshots::refresh,
        rightAccessory = {
            PrimaryButton(
                text = "↓ Backup now",
                onClick = {
                    run.run {
                        api.backups.run()
                        backedUp = "Backup completed."
                        snapshots.refresh()
                    }
                },
                busy = run.busy,
            )
        },
    ) {
        Text(
            text = "Automatic daily backups + the ability to take one now or restore from " +
                "any snapshot.",
            style = RaginiText.dim,
            modifier = Modifier.entrance(1),
        )
        LoadedList(snapshots) { list ->
            Column {
                Reveal(list.isEmpty()) {
                    Text(
                        text = "No backups yet. Tap \"Backup now\" to create the first one.",
                        style = RaginiText.dim,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(Spacing.xl),
                    )
                }
                AnimatedRows(list, keyOf = { it.timestamp }, spacing = Spacing.md) { _, snapshot ->
                    SnapshotCard(
                        snapshot = snapshot,
                        canRestore = !restore.busy,
                        restoring = restore.busy && restoring == snapshot.timestamp,
                        onRestore = { confirming = snapshot },
                    )
                }
            }
        }
    }

    WhilePresent(confirming) { snapshot, visible ->
        ConfirmModal(
            visible = visible,
            title = "Restore from this snapshot?",
            message = "${snapshot.label}\n\n" +
                "The current database will be saved as a pre-restore safety snapshot first." +
                "\n\nRecords added after this backup point will no longer be active (but " +
                "remain in the backup folder).",
            confirmText = "Restore",
            onConfirm = {
                restoring = snapshot.timestamp
                restore.run {
                    val result = api.backups.restore(snapshot.timestamp)
                    restored = "From ${result.restoredFrom}"
                    snapshots.refresh()
                }
            },
            onClose = { confirming = null },
            danger = true,
        )
    }
    NoticeModal(title = "Backup", message = backedUp, onClose = { backedUp = null })
    NoticeModal(title = "Backup failed", message = run.error, onClose = run::clearError)
    NoticeModal(title = "Restored", message = restored, onClose = { restored = null })
    NoticeModal(title = "Restore failed", message = restore.error, onClose = restore::clearError)
}

@Composable
private fun SnapshotCard(
    snapshot: BackupInfo,
    canRestore: Boolean,
    restoring: Boolean,
    onRestore: () -> Unit,
) {
    Card {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = snapshot.label, style = RaginiText.h2.copy(fontSize = 16.sp))
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "${plainNumber(snapshot.dbSizeKb)} KB", style = RaginiText.dim)
                    if (snapshot.hasSalt) {
                        Badge(text = "✓ pair", tone = Tone.GOOD)
                    } else {
                        Badge(text = "⚠ no salt", tone = Tone.WARN)
                    }
                }
            }
            DangerButton(
                text = "Restore",
                onClick = onRestore,
                enabled = canRestore,
                busy = restoring,
            )
        }
    }
}

/** "12" or "12.5": no trailing ".0", and no exponent for large values. */
private fun plainNumber(value: Double): String =
    BigDecimal.valueOf(value).toPlainString().removeSuffix(".0")
