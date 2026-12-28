package ragini.mobile.ui.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ragini.core.PendingReport
import ragini.core.relativeTime
import ragini.core.userMessage
import ragini.mobile.components.Badge
import ragini.mobile.components.ConfirmModal
import ragini.mobile.components.DangerButton
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.GhostButton
import ragini.mobile.components.LoadingRow
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.ScreenFrame
import ragini.mobile.components.ScreenHeader
import ragini.mobile.components.Tone
import ragini.mobile.currentApi
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.LoadState
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad

private const val REFRESH_MS = 30_000L

private enum class Queue(val label: String, val countTone: Tone, val emptyText: String) {
    PENDING(
        "Pending",
        Tone.INFO,
        "No pending reports — every incoming report has matched a record.",
    ),
    MISMATCH("Mismatch", Tone.BAD, "No mismatched reports."),
    STUCK("Stuck", Tone.BAD, "No stuck reports — nothing is waiting on you."),
}

/** Reports that could not be matched to a record. The same for owners and staff. */
@Composable
fun ReportsScreen() {
    val api = currentApi()
    val scope = rememberCoroutineScope()
    var queue by rememberSaveable { mutableStateOf(Queue.PENDING) }

    val pending = rememberLoad("pending", refreshEveryMs = REFRESH_MS) { api.reports.pending() }
    val mismatch = rememberLoad("mismatch", refreshEveryMs = REFRESH_MS) { api.reports.mismatch() }
    val stuck = rememberLoad("stuck", refreshEveryMs = REFRESH_MS) { api.reports.stuck() }
    fun load(of: Queue): LoadState<List<PendingReport>> = when (of) {
        Queue.PENDING -> pending
        Queue.MISMATCH -> mismatch
        Queue.STUCK -> stuck
    }
    fun refreshAll() = Queue.entries.forEach { load(it).refresh() }

    val retryAll = rememberAction()
    val assign = rememberAction()
    var assignTarget by remember { mutableStateOf<PendingReport?>(null) }
    var discardTarget by remember { mutableStateOf<PendingReport?>(null) }

    // Several reports can be retried or discarded at the same time, so these
    // are tracked by report id. They run in the screen's scope because a row
    // that scrolls out of view would cancel its own.
    val retrying = remember { mutableStateListOf<Int>() }
    val discarding = remember { mutableStateListOf<Int>() }
    var rowError by remember { mutableStateOf<String?>(null) }
    fun runFor(id: Int, running: MutableList<Int>, call: suspend () -> Unit) {
        if (id in running) return
        running.add(id)
        rowError = null
        retryAll.clearError()
        scope.launch {
            try {
                call()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                rowError = e.userMessage()
            } finally {
                running.remove(id)
            }
            // After a failure too: it can move the report to another queue.
            refreshAll()
        }
    }

    val current = load(queue)
    ScreenFrame(refreshing = current.refreshing, onRefresh = current::refresh) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                title = "Reports",
                subtitle = "Awaiting a matching record or manual review",
                rightAccessory = {
                    RetryButton(
                        retrying = retryAll.busy,
                        onClick = {
                            rowError = null
                            retryAll.run {
                                api.reports.retryPending()
                                refreshAll()
                            }
                        },
                    )
                },
            )
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm),
            ) {
                Queue.entries.forEach {
                    QueueTab(
                        queue = it,
                        active = it == queue,
                        count = load(it).value?.size ?: 0,
                        onClick = { queue = it },
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = RaginiColors.border)
            (rowError ?: retryAll.error)?.let {
                ErrorBox(it, Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.md))
            }

            // Each queue starts at its top.
            key(queue) {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = Spacing.lg,
                        bottom = Spacing.xxl,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    current.error?.let { item { ErrorBox(it, onRetry = current::refresh) } }
                    if (current.loading) item { LoadingRow() }
                    if (current.value?.isEmpty() == true) {
                        item {
                            Text(
                                text = queue.emptyText,
                                style = RaginiText.dim,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = Spacing.xl),
                            )
                        }
                    }
                    items(current.value.orEmpty(), key = { it.id }) { report ->
                        ReportRow(
                            report = report,
                            retrying = report.id in retrying,
                            discarding = report.id in discarding,
                            onRetry = {
                                runFor(report.id, retrying) { api.reports.retryOne(report.id) }
                            },
                            onAssign = {
                                assign.clearError()
                                assignTarget = report
                            },
                            onDiscard = { discardTarget = report },
                        )
                    }
                }
            }
        }
    }

    assignTarget?.let { report ->
        AssignReportModal(
            report = report,
            busy = assign.busy,
            error = assign.error,
            onAssign = { recordId ->
                // Not the dialog's scope: closing it must not cancel the call.
                assign.run {
                    api.reports.assign(report.id, recordId)
                    if (assignTarget?.id == report.id) assignTarget = null
                    refreshAll()
                }
            },
            onClose = { assignTarget = null },
        )
    }
    discardTarget?.let { report ->
        ConfirmModal(
            visible = true,
            title = "Discard report?",
            message = "Discard the report for ${report.patientName.orEmpty().ifEmpty { "—" }}?" +
                "\n\nThe PDF file will be deleted.",
            confirmText = "Discard",
            onConfirm = { runFor(report.id, discarding) { api.reports.discard(report.id) } },
            onClose = { discardTarget = null },
            danger = true,
        )
    }
}

@Composable
private fun RetryButton(retrying: Boolean, onClick: () -> Unit) {
    GhostButton(
        text = if (retrying) "Retrying…" else "↻ Retry",
        onClick = onClick,
        enabled = !retrying,
    )
}

@Composable
private fun QueueTab(queue: Queue, active: Boolean, count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .selectable(selected = active, role = Role.Tab, onClick = onClick)
            .drawBehind {
                if (active) {
                    val line = 2.dp.toPx()
                    drawRect(
                        color = RaginiColors.accent,
                        topLeft = Offset(0f, size.height - line),
                        size = Size(size.width, line),
                    )
                }
            }
            .padding(horizontal = Spacing.md, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = queue.label,
            color = if (active) RaginiColors.paper else RaginiColors.paperDim,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        if (count > 0) {
            Badge(count.toString(), tone = if (active) queue.countTone else Tone.NEUTRAL)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportRow(
    report: PendingReport,
    retrying: Boolean,
    discarding: Boolean,
    onRetry: () -> Unit,
    onAssign: () -> Unit,
    onDiscard: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(RaginiColors.card, RoundedCornerShape(Radius.md))
            .padding(Spacing.md),
    ) {
        Text(
            text = report.patientName.orEmpty().ifEmpty { "—" },
            style = RaginiText.body,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontFamily = RaginiText.monoFamily)) {
                    append(report.patientId)
                }
                append("  ·  ${report.age.orEmpty().ifEmpty { "—" }}")
                append(" · ${report.gender.orEmpty().ifEmpty { "—" }}")
            },
            style = RaginiText.mute,
            color = RaginiColors.paperDim,
            modifier = Modifier.padding(top = 2.dp),
        )
        val lastTry = report.lastAttempt.orEmpty()
        Text(
            text = "received ${relativeTime(report.firstReceived)}" +
                (if (lastTry.isEmpty()) "" else "  ·  last try ${relativeTime(lastTry)}") +
                "  ·  attempts: ${report.attempts}",
            style = RaginiText.mute,
            color = RaginiColors.paperDim,
            modifier = Modifier.padding(top = 2.dp),
        )
        FlowRow(
            modifier = Modifier.padding(top = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            RetryButton(retrying = retrying, onClick = onRetry)
            PrimaryButton(text = "Assign…", onClick = onAssign)
            DangerButton(text = "Discard", onClick = onDiscard, enabled = !discarding)
        }
    }
}
