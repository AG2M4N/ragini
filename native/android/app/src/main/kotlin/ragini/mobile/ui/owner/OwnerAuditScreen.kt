package ragini.mobile.ui.owner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ragini.core.AuditEntry
import ragini.mobile.components.Badge
import ragini.mobile.components.CardSkeletons
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.ScreenFrame
import ragini.mobile.components.ScreenHeader
import ragini.mobile.components.Skeleton
import ragini.mobile.components.TextLink
import ragini.mobile.components.Tone
import ragini.mobile.components.entrance
import ragini.mobile.components.glide
import ragini.mobile.currentApi
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberLoad

private const val PAGE_SIZE = 50

private val TONES = mapOf(
    "login" to Tone.GOOD,
    "login_failed" to Tone.BAD,
    "logout" to Tone.NEUTRAL,
    "ingest_inserted" to Tone.INFO,
    "ingest_updated" to Tone.INFO,
    "ingest_stale" to Tone.NEUTRAL,
    "contact_added" to Tone.INFO,
    "contact_updated" to Tone.INFO,
    "report_pending" to Tone.WARN,
    "report_mismatch" to Tone.BAD,
    "report_matched" to Tone.GOOD,
    "report_assigned_manual" to Tone.GOOD,
    "report_discarded" to Tone.NEUTRAL,
    "report_sent" to Tone.ACCENT,
    "create_user" to Tone.GOOD,
    "update_user" to Tone.INFO,
    "create_agent_key" to Tone.GOOD,
    "revoke_agent_key" to Tone.BAD,
    "change_password" to Tone.INFO,
    "set_recovery_password" to Tone.INFO,
    "password_recovered" to Tone.WARN,
    "recovery_failed" to Tone.BAD,
)

@Composable
fun OwnerAuditScreen() = OwnerOnly { AuditContent() }

@Composable
private fun AuditContent() {
    val api = currentApi()
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableIntStateOf(0) }
    val offset = page * PAGE_SIZE
    val entries = rememberLoad("audit/$offset") {
        api.audit.list(limit = PAGE_SIZE, offset = offset)
    }
    // Every page starts at its top.
    val listState = rememberSaveable(page, saver = LazyListState.Saver) { LazyListState() }

    ScreenFrame(refreshing = entries.refreshing, onRefresh = entries::refresh) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = Spacing.xxl),
        ) {
            item(key = "header") {
                ScreenHeader(
                    title = null,
                    crumb = "Every action is recorded",
                    modifier = Modifier.entrance(0),
                )
            }
            if (entries.loading) {
                item(key = "skeleton") {
                    Box(Modifier.glide(this).entrance(1).padding(horizontal = Spacing.lg)) {
                        Skeleton { CardSkeletons(count = 6) }
                    }
                }
            }
            entries.error?.let { message ->
                item(key = "error") {
                    ErrorBox(
                        message = message,
                        modifier = Modifier.glide(this).padding(horizontal = Spacing.lg),
                        onRetry = entries::refresh,
                    )
                }
            }
            val list = entries.value.orEmpty()
            if (entries.value?.isEmpty() == true) {
                item(key = "empty") {
                    Text(
                        text = "No entries.",
                        style = RaginiText.dim,
                        modifier = Modifier.padding(horizontal = Spacing.lg),
                    )
                }
            }
            itemsIndexed(list, key = { _, entry -> entry.id }) { index, entry ->
                Column(
                    Modifier.glide(this).entrance(index + 1).padding(horizontal = Spacing.lg),
                ) {
                    if (index > 0) {
                        HorizontalDivider(thickness = 1.dp, color = RaginiColors.border)
                    }
                    AuditRow(entry)
                }
            }
            val hasOlder = list.size == PAGE_SIZE
            if (hasOlder || page > 0) {
                item(key = "pages") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    ) {
                        TextLink(
                            text = "Back to top",
                            color = RaginiColors.accent2,
                            onClick = {
                                if (page == 0) {
                                    scope.launch { listState.scrollToItem(0) }
                                } else {
                                    page = 0
                                }
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        if (hasOlder) {
                            TextLink(
                                text = "Older →",
                                color = RaginiColors.accent2,
                                onClick = { page++ },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuditRow(entry: AuditEntry) {
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.md)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Badge(text = entry.action, tone = TONES[entry.action] ?: Tone.NEUTRAL)
            Text(
                text = entry.timestamp,
                style = RaginiText.mono.copy(fontSize = 11.sp),
                color = RaginiColors.paperDim,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
        Text(
            text = entry.actorName.orEmpty().ifEmpty { entry.actorId },
            color = RaginiColors.paper,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (!entry.entityType.isNullOrEmpty()) {
            Text(
                text = "${entry.entityType}/${entry.entityId.orEmpty()}",
                style = RaginiText.mono,
                color = RaginiColors.paperMute,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        entry.details?.takeIf { it.isNotEmpty() }?.let {
            Text(
                text = it,
                style = RaginiText.dim,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        entry.ipAddress?.takeIf { it.isNotEmpty() }?.let {
            Text(
                text = it,
                style = RaginiText.mono.copy(fontSize = 11.sp),
                color = RaginiColors.paperDim,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
