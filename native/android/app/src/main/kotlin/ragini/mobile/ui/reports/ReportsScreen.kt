package ragini.mobile.ui.reports

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import ragini.mobile.components.Bone
import ragini.mobile.components.BoneText
import ragini.mobile.components.ConfirmModal
import ragini.mobile.components.DangerButton
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.GhostButton
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.RevealError
import ragini.mobile.components.ScreenFrame
import ragini.mobile.components.ScreenHeader
import ragini.mobile.components.Skeleton
import ragini.mobile.components.Swap
import ragini.mobile.components.Tone
import ragini.mobile.components.WhilePresent
import ragini.mobile.components.entrance
import ragini.mobile.components.glide
import ragini.mobile.components.pressEffect
import ragini.mobile.components.rememberHaptics
import ragini.mobile.currentApi
import ragini.mobile.theme.Motion
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.LoadState
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad

private const val REFRESH_MS = 30_000L
private const val SKELETON_ROWS = 4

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
    val haptics = rememberHaptics()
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
                haptics.success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                rowError = e.userMessage()
                haptics.failure()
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
                modifier = Modifier.entrance(0),
            )
            Row(
                Modifier
                    .entrance(1)
                    .horizontalScroll(rememberScrollState())
                    .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm),
            ) {
                Queue.entries.forEach {
                    QueueTab(
                        queue = it,
                        active = it == queue,
                        count = load(it).value?.size ?: 0,
                        onClick = {
                            if (it != queue) haptics.select()
                            queue = it
                        },
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = RaginiColors.border)
            RevealError(
                rowError ?: retryAll.error,
                Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.md),
            )

            // Each queue has a list of its own, which starts at its top.
            AnimatedContent(
                targetState = queue,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    fadeIn(Motion.fade) togetherWith fadeOut(Motion.fade) using null
                },
                label = "queue",
            ) { shown ->
                QueueList(shown, load(shown)) { report ->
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

    WhilePresent(assignTarget) { report, visible ->
        AssignReportModal(
            visible = visible,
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
    WhilePresent(discardTarget) { report, visible ->
        ConfirmModal(
            visible = visible,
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
private fun QueueList(
    queue: Queue,
    reports: LoadState<List<PendingReport>>,
    row: @Composable (PendingReport) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg,
            end = Spacing.lg,
            top = Spacing.lg,
            bottom = Spacing.xxl,
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        reports.error?.let { message ->
            item(key = "error") {
                ErrorBox(message, Modifier.glide(this), onRetry = reports::refresh)
            }
        }
        if (reports.loading) {
            items(SKELETON_ROWS, key = { "skeleton/$it" }) { index ->
                ReportSkeleton(Modifier.glide(this).entrance(index + 2))
            }
        }
        if (reports.value?.isEmpty() == true) {
            item(key = "empty") {
                Text(
                    text = queue.emptyText,
                    style = RaginiText.dim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .glide(this)
                        .entrance(2)
                        .fillMaxWidth()
                        .padding(top = Spacing.xl),
                )
            }
        }
        itemsIndexed(reports.value.orEmpty(), key = { _, report -> report.id }) { index, report ->
            Box(Modifier.glide(this).entrance(index + 2)) { row(report) }
        }
    }
}

/** While [retrying] it shows a spinner and cannot be pressed. */
@Composable
private fun RetryButton(retrying: Boolean, onClick: () -> Unit) {
    GhostButton(text = "↻ Retry", onClick = onClick, busy = retrying)
}

@Composable
private fun QueueTab(queue: Queue, active: Boolean, count: Int, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val underline = animateFloatAsState(if (active) 1f else 0f, Motion.standard(), label = "line")
    val color by animateColorAsState(
        targetValue = if (active) RaginiColors.paper else RaginiColors.paperDim,
        animationSpec = Motion.standard(),
        label = "tab",
    )
    Row(
        modifier = Modifier
            .pressEffect(source)
            .selectable(
                selected = active,
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            )
            .drawBehind {
                // Grows from the middle.
                val line = 2.dp.toPx()
                val width = size.width * underline.value.coerceIn(0f, 1f)
                drawRect(
                    color = RaginiColors.accent,
                    topLeft = Offset((size.width - width) / 2, size.height - line),
                    size = Size(width, line),
                )
            }
            .padding(horizontal = Spacing.md, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = queue.label,
            color = color,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Swap(count to active) { (number, on) ->
            if (number > 0) Badge("$number", tone = if (on) queue.countTone else Tone.NEUTRAL)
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

/** As high as a [ReportRow], for when nothing is known yet. */
@Composable
private fun ReportSkeleton(modifier: Modifier = Modifier) {
    Skeleton(
        modifier
            .fillMaxWidth()
            .background(RaginiColors.card, RoundedCornerShape(Radius.md))
            .padding(Spacing.md),
    ) {
        Column {
            BoneText(150.dp, RaginiText.body)
            BoneText(180.dp, RaginiText.mute, Modifier.padding(top = 2.dp))
            BoneText(210.dp, RaginiText.mute, Modifier.padding(top = 2.dp))
            Row(
                modifier = Modifier.padding(top = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                repeat(3) { Bone(Modifier.size(width = 88.dp, height = 44.dp)) }
            }
        }
    }
}
