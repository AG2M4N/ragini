package ragini.mobile.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import ragini.core.RecordSummary
import ragini.core.RecordsQuery
import ragini.core.RevenuePoint
import ragini.core.Stats
import ragini.core.indianNumber
import ragini.core.isoDate
import ragini.core.relativeTime
import ragini.mobile.LocalAppState
import ragini.mobile.components.ActionCard
import ragini.mobile.components.Avatar
import ragini.mobile.components.Badge
import ragini.mobile.components.Card
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.OwnerMenu
import ragini.mobile.components.Screen
import ragini.mobile.components.StatTile
import ragini.mobile.components.Tone
import ragini.mobile.currentApi
import ragini.mobile.currentUser
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.navigation.Tab
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.LoadState
import ragini.mobile.ui.common.rememberLoad

private const val REFRESH_MS = 30_000L

/**
 * The home tab. Revenue, the month's figures and recent activity are for owners
 * only; staff see today's dues and record count, and what needs attention.
 */
@Composable
fun DashboardScreen() {
    val api = currentApi()
    val user = currentUser()
    val isOwner = LocalAppState.current.session.isOwner
    var showMenu by remember { mutableStateOf(false) }

    val stats = rememberLoad("stats", refreshEveryMs = REFRESH_MS) { api.stats.get() }
    val recent = rememberLoad("records/recent", refreshEveryMs = REFRESH_MS, enabled = isOwner) {
        api.records.list(RecordsQuery(limit = 8))
    }
    // The unpaid records are few enough to total per day and month here.
    val due = rememberLoad("records/due-all", refreshEveryMs = REFRESH_MS) {
        api.records.list(RecordsQuery(paidStatus = "due", limit = 500))
    }
    fun refresh() {
        stats.refresh()
        recent.refresh()
        due.refresh()
    }

    val series = stats.value?.revenueSeries.orEmpty()
    val dueRecords = due.value?.records.orEmpty()

    // Null means the latest: today, and the last days of the series.
    var selectedIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var windowStart by rememberSaveable { mutableStateOf<Int?>(null) }
    val today = series.lastIndex
    val selected = if (series.isEmpty()) -1 else (selectedIndex ?: today).coerceIn(0, today)
    val lastStart = (series.size - CANDLE_WINDOW).coerceAtLeast(0)
    val start = (windowStart ?: lastStart).coerceIn(0, lastStart)
    val point = series.getOrNull(selected)
    val isToday = selected == today

    // The window only scrolls when the selected day would be outside it.
    fun select(index: Int) {
        val next = index.coerceIn(0, today)
        selectedIndex = if (next == today) null else next
        if (next < start) {
            windowStart = next
        } else if (next > start + CANDLE_WINDOW - 1) {
            windowStart = next - CANDLE_WINDOW + 1
        }
    }

    Screen(
        crumb = todayLabel(),
        title = "Hello, ${firstName(user?.fullName).ifEmpty { user?.username.orEmpty() }}.",
        refreshing = stats.refreshing || recent.refreshing || due.refreshing,
        onRefresh = ::refresh,
        onMenu = if (isOwner) ({ showMenu = true }) else null,
    ) {
        ServerStatus(stats)
        (stats.error ?: due.error)?.let { ErrorBox(it, onRetry = ::refresh) }

        if (isOwner) {
            RevenueCard(
                series = series,
                start = start,
                selected = selected,
                isToday = isToday,
                onSelect = ::select,
                onToday = {
                    selectedIndex = null
                    windowStart = null
                },
            )
        }

        // These follow the selected candle.
        val dayDue = if (point == null) {
            emptyList()
        } else {
            dueRecords.filter { isoDate(it.date) == point.date }
        }
        val dayDueTotal = dayDue.sumOf { it.balance }
        val dayName = if (isToday) "today" else "that day"
        TileRow {
            Tile(
                label = "Outstanding",
                value = rupeeSign(dayDueTotal),
                hint = "$dayName · ${countOf(dayDue.size)}",
                tone = if (dayDueTotal > 0) Tone.BAD else Tone.GOOD,
            )
            Tile(
                label = "Total records",
                value = indianNumber(point?.bookings ?: 0),
                hint = dayName,
            )
        }

        if (isOwner) MonthStats(series, dueRecords)
        NeedsAttention(stats.value)
        if (isOwner) RecentActivity(recent.value?.records, recent.error, recent::refresh)
    }

    if (isOwner) OwnerMenu(visible = showMenu, onClose = { showMenu = false })
}

/** Whether the server answered the last request for the figures. */
@Composable
private fun ServerStatus(stats: LoadState<Stats>) {
    val (color, text) = when {
        stats.loading -> RaginiColors.paperMute to "Checking server…"
        stats.error != null -> RaginiColors.bad to "Server offline"
        else -> RaginiColors.good to "Server online"
    }
    Row(
        modifier = Modifier.padding(bottom = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text = text, style = RaginiText.dim)
    }
}

@Composable
private fun RevenueCard(
    series: List<RevenuePoint>,
    start: Int,
    selected: Int,
    isToday: Boolean,
    onSelect: (Int) -> Unit,
    onToday: () -> Unit,
) {
    val point = series.getOrNull(selected)
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = (if (isToday) "Today's revenue" else dayLabel(point?.date)).uppercase(),
                style = RaginiText.mute.copy(letterSpacing = 1.2.sp),
                modifier = Modifier.weight(1f),
            )
            if (!isToday) {
                Text(
                    text = "Today ›",
                    color = RaginiColors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onToday),
                )
            }
        }
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = RaginiColors.paperMute, fontSize = 30.sp)) {
                    append("₹")
                }
                append(indianNumber(point?.revenue ?: 0.0))
            },
            style = RaginiText.hero.copy(lineHeight = 56.sp, fontFeatureSettings = "tnum"),
            modifier = Modifier.padding(top = 6.dp),
        )
        if (series.size >= 2) {
            CandleChart(
                series = series,
                start = start,
                selected = selected,
                onSelect = onSelect,
                modifier = Modifier.padding(top = Spacing.md),
            )
        }
    }
}

@Composable
private fun MonthStats(series: List<RevenuePoint>, dueRecords: List<RecordSummary>) {
    val month = isoMonth()
    val points = series.filter { it.date.startsWith(month) }
    val revenue = points.sumOf { it.revenue }
    val bookings = points.sumOf { it.bookings }
    val unpaid = dueRecords.filter { isoDate(it.date).startsWith(month) }
    val outstanding = unpaid.sumOf { it.balance }
    val collected = (revenue - outstanding).coerceAtLeast(0.0)
    val rate = if (revenue > 0) collected / revenue else 0.0
    val average = if (bookings > 0) (revenue / bookings).roundToLong() else 0L

    Section("Stats · this month", gap = Spacing.md) {
        TileRow {
            Tile("Total revenue", shortRupees(revenue), "$bookings bills")
            Tile("Collected", shortRupees(collected), "received")
        }
        TileRow {
            Tile(
                label = "Outstanding",
                value = rupeeSign(outstanding),
                hint = countOf(unpaid.size),
                tone = if (outstanding > 0) Tone.BAD else Tone.GOOD,
            )
            Tile(
                label = "Collection rate",
                value = "${(rate * 100).roundToInt()}%",
                hint = "collected ÷ payable",
                tone = if (rate < 0.75) Tone.WARN else Tone.GOOD,
            )
        }
        TileRow {
            Tile("Avg bill", shortRupees(average), "payable / bill")
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun NeedsAttention(stats: Stats?) {
    val navigator = LocalNavigator.current
    val ready = stats?.reportsReady ?: 0
    val pending = stats?.reportsPending ?: 0
    val mismatch = stats?.reportsMismatch ?: 0
    val stuck = stats?.reportsStuck ?: 0
    val toReview = pending + mismatch + stuck
    val dueCount = stats?.dueCount ?: 0

    Section("Needs attention", gap = Spacing.sm) {
        ActionCard(
            count = ready,
            title = "Reports ready to send via WhatsApp",
            sub = "Patient phone present, report uploaded",
            alert = ready > 0,
            onClick = { navigator.openTab(Tab.RECORDS) },
        )
        ActionCard(
            count = toReview,
            title = "Reports needing review",
            sub = "$pending pending · $mismatch mismatch · $stuck stuck",
            alert = toReview > 0,
            onClick = { navigator.openTab(Tab.REPORTS) },
        )
        ActionCard(
            count = dueCount,
            title = "Records with outstanding dues",
            sub = stats?.let { "${rupeeSign(it.totalDue)} unpaid" },
            alert = dueCount > 0,
            onClick = { navigator.openTab(Tab.RECORDS) },
        )
    }
}

/** @param records null while there is nothing to show yet. */
@Composable
private fun RecentActivity(records: List<RecordSummary>?, error: String?, onRetry: () -> Unit) {
    val navigator = LocalNavigator.current
    Section("Recent activity") {
        // The failure is in place of the list, not on top of an older one.
        if (records == null && error != null) {
            ErrorBox(error, onRetry = onRetry)
            return@Section
        }
        Card(padded = false) {
            if (records == null) {
                Text(
                    text = "Loading…",
                    color = RaginiColors.paperDim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(Spacing.lg),
                )
            } else if (records.isEmpty()) {
                Text(
                    text = "No records yet.",
                    color = RaginiColors.paperDim,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
                )
            }
            records?.forEachIndexed { index, record ->
                if (index > 0) {
                    HorizontalDivider(thickness = Dp.Hairline, color = RaginiColors.border)
                }
                RecentRow(record, onClick = { navigator.openRecord(record.id) })
            }
        }
    }
}

@Composable
private fun RecentRow(record: RecordSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name = record.patientName, size = 32.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = record.patientName.orEmpty().ifEmpty { "—" },
                style = RaginiText.body,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontFamily = RaginiText.monoFamily)) {
                        append(record.patientId.orEmpty())
                    }
                    append("  ·  ${record.date.orEmpty()} · ${relativeTime(record.updatedAt)}")
                },
                style = RaginiText.mute,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = rupeeSign(record.totalCharged - record.discount),
                color = RaginiColors.paper,
                fontSize = 13.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            when {
                record.reportSent -> Badge("Sent", tone = Tone.INFO, dot = true)
                record.reportReady -> Badge("Ready", tone = Tone.ACCENT, dot = true)
                else -> Badge("Pending", tone = Tone.NEUTRAL, dot = true)
            }
        }
    }
}

// ── Layout ──────────────────────────────────────────────────────────────────

/** A heading with its content close below it. */
@Composable
private fun Section(
    label: String,
    gap: Dp = Spacing.sm,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = Spacing.sm)) {
        Text(
            text = label.uppercase(),
            style = RaginiText.mute.copy(letterSpacing = 1.2.sp),
            modifier = Modifier.padding(bottom = Spacing.sm),
        )
        Column(verticalArrangement = Arrangement.spacedBy(gap), content = content)
    }
}

/** Tiles side by side, as tall as the tallest. */
@Composable
private fun TileRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        content = content,
    )
}

@Composable
private fun RowScope.Tile(label: String, value: String, hint: String, tone: Tone = Tone.NEUTRAL) {
    StatTile(
        label = label,
        value = value,
        hint = hint,
        tone = tone,
        modifier = Modifier.weight(1f).fillMaxHeight(),
    )
}

private fun countOf(records: Int): String = "$records record${if (records == 1) "" else "s"}"
