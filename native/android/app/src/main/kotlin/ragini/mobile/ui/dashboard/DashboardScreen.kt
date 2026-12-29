package ragini.mobile.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Date
import ragini.core.DayDues
import ragini.core.RecordSummary
import ragini.core.RecordsQuery
import ragini.core.RevenuePoint
import ragini.core.Stats
import ragini.core.UserRole
import ragini.core.UnpaidTotals
import ragini.core.duesByDay
import ragini.core.indianNumber
import ragini.core.relativeTime
import ragini.mobile.LocalAppState
import ragini.mobile.Snapshots
import ragini.mobile.components.AnimatedRows
import ragini.mobile.components.Avatar
import ragini.mobile.components.BoneCircle
import ragini.mobile.components.BoneText
import ragini.mobile.components.Card
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.Loaded
import ragini.mobile.components.LocalLoading
import ragini.mobile.components.OwnerMenu
import ragini.mobile.components.ReportBadge
import ragini.mobile.components.RevealError
import ragini.mobile.components.Screen
import ragini.mobile.components.StatTile
import ragini.mobile.components.Swap
import ragini.mobile.components.Tone
import ragini.mobile.components.entrance
import ragini.mobile.components.pressable
import ragini.mobile.components.rememberHaptics
import ragini.mobile.connection.ConnectionState
import ragini.mobile.currentApi
import ragini.mobile.currentUser
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.navigation.Tab
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.LoadState
import ragini.mobile.ui.common.rememberLoad
import ragini.mobile.ui.common.rememberToday
import ragini.mobile.ui.records.money

private const val REFRESH_MS = 30_000L

/** How many recent records are listed, and stood in for while they load. */
private const val RECENT = 8

/** The unpaid records as last added up. Read and written while loading, on any thread. */
private class Counted(@Volatile var totals: UnpaidTotals?) {
    /** The user asked for everything anew. */
    @Volatile
    var again = false
}

/**
 * The home tab. Revenue, the month's figures and recent activity are for owners
 * only; staff see today's dues and record count, and what needs attention.
 *
 * It shows the last known figures at once, also right after the app was started
 * and without a connection, and says from when they are.
 */
@Composable
fun DashboardScreen() {
    val api = currentApi()
    val user = currentUser()
    val isOwner = user?.role == UserRole.OWNER
    val haptics = rememberHaptics()
    var showMenu by remember { mutableStateOf(false) }

    val stats = rememberLoad(Snapshots.STATS, refreshEveryMs = REFRESH_MS) { api.stats.get() }
    val recent = rememberLoad("records/recent", refreshEveryMs = REFRESH_MS, enabled = isOwner) {
        api.records.list(RecordsQuery(limit = RECENT)).records
    }
    // A server that is up to date says what is owed per day. From an older one
    // every unpaid record has to be downloaded to add them up: hundreds of
    // kilobytes, so only when the totals say that something has changed. Only
    // the sums are kept: they go to disk, where no patient details may be.
    val app = LocalAppState.current
    val counted = remember { Counted(app.snapshots.get<UnpaidTotals>(Snapshots.DUES)?.value) }
    val dues = rememberLoad(
        key = Snapshots.DUES,
        refreshEveryMs = REFRESH_MS,
        enabled = stats.fresh && stats.value?.duesByDay == null,
    ) {
        val current = checkNotNull(stats.value)
        val now = System.currentTimeMillis()
        val known = counted.totals
        if (known != null && !counted.again && !known.isOutdated(current, now)) {
            known
        } else {
            val unpaid = api.records.list(RecordsQuery(paidStatus = "due", limit = 500)).records
            UnpaidTotals(current, duesByDay(unpaid), now).also {
                counted.totals = it
                counted.again = false
            }
        }
    }
    val owed = stats.value?.duesByDay ?: dues.value?.days
    fun refresh() {
        stats.refresh()
        recent.refresh()
        counted.again = true
        dues.refresh()
    }

    val today = rememberToday()
    val series = stats.value?.revenueSeries
    val latest = series.orEmpty().lastIndex

    // Null means the latest: today, and the last days of the series.
    var selectedIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var windowStart by rememberSaveable { mutableStateOf<Int?>(null) }
    val selected = if (latest < 0) -1 else (selectedIndex ?: latest).coerceIn(0, latest)
    val lastStart = (latest + 1 - WEEK).coerceAtLeast(0)
    val start = (windowStart ?: lastStart).coerceIn(0, lastStart)
    val point = series?.getOrNull(selected)
    // The last day there are figures for need not be today: they may be old.
    val isToday = point?.date == today
    val endsToday = series?.lastOrNull()?.date == today

    fun select(index: Int) {
        if (index != selected) haptics.select()
        selectedIndex = index.takeIf { it != latest }
    }

    /** Shows the week before or after; the same day of it stays selected. */
    fun page(step: Int) {
        val next = (start + step * WEEK).coerceIn(0, lastStart)
        if (next == start) return
        select(selected + next - start)
        windowStart = next.takeIf { it != lastStart }
    }

    CompositionLocalProvider(LocalLoading provides !(stats.failed || dues.failed)) {
        Screen(
            crumb = remember(today) { todayLabel() },
            title = "Hello, ${firstName(user?.fullName).ifEmpty { user?.username.orEmpty() }}.",
            refreshing = stats.refreshing || recent.refreshing || dues.refreshing,
            onRefresh = ::refresh,
            onMenu = if (isOwner) ({ showMenu = true }) else null,
        ) {
            Column(Modifier.entrance(1)) {
                ServerStatus(stats, today)
                RevealError(
                    message = stats.error ?: dues.error,
                    modifier = Modifier.padding(top = Spacing.md),
                    onRetry = ::refresh,
                )
            }

            if (isOwner) {
                RevenueHero(
                    series = series,
                    start = start,
                    selected = selected,
                    isToday = isToday,
                    endsToday = endsToday,
                    onSelect = ::select,
                    onPage = ::page,
                    onLatest = {
                        haptics.select()
                        selectedIndex = null
                        windowStart = null
                    },
                    modifier = Modifier.entrance(2),
                )
                RevenueTrend(series, selected, Modifier.entrance(3))
            }

            // These follow the selected day.
            val dayDue = owed?.takeIf { series != null }?.let { known ->
                known.firstOrNull { it.date == point?.date } ?: DayDues("", 0.0, 0)
            }
            val dayName = if (isToday) "today" else "that day"
            TileRow(Modifier.entrance(4)) {
                Tile(
                    label = "Outstanding",
                    value = dayDue?.amount,
                    format = ::rupeeSign,
                    hint = "$dayName · ${countOf(dayDue?.count ?: 0)}",
                    tone = if ((dayDue?.amount ?: 0.0) > 0) Tone.BAD else Tone.GOOD,
                )
                Tile(
                    label = "Total records",
                    value = series?.let { point?.bookings?.toDouble() ?: 0.0 },
                    format = ::indianNumber,
                    hint = dayName,
                )
            }

            if (isOwner) {
                // Old figures are those of the month they were fetched in.
                val month by remember(stats) {
                    derivedStateOf {
                        if (stats.value == null) isoMonth() else isoMonth(Date(stats.fetchedAt))
                    }
                }
                MonthStats(
                    title = if (today.startsWith(month)) "this month" else monthName(month),
                    month = month,
                    series = series,
                    dues = owed,
                    discounts = stats.value?.totalDiscount,
                    modifier = Modifier.entrance(5),
                )
                DuesByAge(stats.value, Modifier.entrance(6))
            }
            NeedsAttention(stats.value, Modifier.entrance(7))
            if (isOwner) {
                RecentActivity(recent, onRetry = recent::refresh, modifier = Modifier.entrance(8))
            }
        }
    }

    if (isOwner) OwnerMenu(visible = showMenu, onClose = { showMenu = false })
}

/** Whether the figures below are the server's latest, or from when they are. */
@Composable
private fun ServerStatus(stats: LoadState<Stats>, today: String) {
    val connection by LocalAppState.current.connection.state.collectAsStateWithLifecycle()
    val connected = connection is ConnectionState.Ready
    val status = when {
        connected && stats.failed -> RaginiColors.bad to "Server offline"
        stats.value == null -> RaginiColors.paperMute to "Checking server…"
        connected && stats.fresh -> RaginiColors.good to "Server online"
        else ->
            RaginiColors.paperMute to "Numbers from ${fetchedLabel(stats.fetchedAt, today)}"
    }
    Swap(status) { (color, text) ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(color, CircleShape))
            Text(text = text, style = RaginiText.dim)
        }
    }
}

/** @param series null while it is not known, like [dues] and [discounts]. */
@Composable
private fun MonthStats(
    title: String,
    month: String,
    series: List<RevenuePoint>?,
    dues: List<DayDues>?,
    discounts: Double?,
    modifier: Modifier = Modifier,
) {
    val points = series?.filter { it.date.startsWith(month) }
    val revenue = points?.sumOf { it.revenue }
    val bookings = points?.sumOf { it.bookings } ?: 0
    val unpaid = dues?.filter { it.date.startsWith(month) }
    val outstanding = unpaid?.sumOf { it.amount }
    val unpaidCount = unpaid?.sumOf { it.count } ?: 0
    val collected = if (revenue == null || outstanding == null) {
        null
    } else {
        (revenue - outstanding).coerceAtLeast(0.0)
    }
    val rate = collected?.let { if (revenue != null && revenue > 0) it / revenue else 0.0 }
    val average = revenue?.let { if (bookings > 0) it / bookings else 0.0 }

    Section("Stats · $title", gap = Spacing.md, modifier = modifier) {
        TileRow {
            Tile("Total revenue", revenue, ::rupeeSign, "$bookings bills")
            Tile("Collected", collected, ::rupeeSign, "received")
        }
        TileRow {
            Tile(
                label = "Outstanding",
                value = outstanding,
                format = ::rupeeSign,
                hint = countOf(unpaidCount),
                tone = if ((outstanding ?: 0.0) > 0) Tone.BAD else Tone.GOOD,
            )
            Tile("Avg bill", average, ::rupeeSign, "per bill")
        }
        CollectionCard(rate, collected, outstanding, discounts)
    }
}

/** @param stats null while they are not known. */
@Composable
private fun NeedsAttention(stats: Stats?, modifier: Modifier = Modifier) {
    val navigator = LocalNavigator.current
    val pending = stats?.reportsPending ?: 0
    val mismatch = stats?.reportsMismatch ?: 0
    val stuck = stats?.reportsStuck ?: 0

    Section("Needs attention", modifier = modifier) {
        AttentionCard(
            glyph = "✓",
            color = RaginiColors.mint,
            count = stats?.reportsReady,
            title = "Reports ready to send via WhatsApp",
            sub = "Patient phone present, report uploaded",
            onClick = { navigator.openTab(Tab.RECORDS) },
        )
        AttentionCard(
            glyph = "!",
            color = RaginiColors.violet,
            count = stats?.let { pending + mismatch + stuck },
            title = "Reports needing review",
            sub = "$pending pending · $mismatch mismatch · $stuck stuck",
            onClick = { navigator.openTab(Tab.REPORTS) },
        )
        AttentionCard(
            glyph = "₹",
            color = RaginiColors.rose,
            count = stats?.dueCount,
            title = "Records with outstanding dues",
            sub = "${rupeeSign(stats?.totalDue ?: 0.0)} unpaid",
            onClick = { navigator.openTab(Tab.RECORDS) },
        )
    }
}

@Composable
private fun RecentActivity(
    recent: LoadState<List<RecordSummary>>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navigator = LocalNavigator.current
    val snapshots = LocalAppState.current.snapshots
    Section("Recent activity", modifier = modifier) {
        // The failure is in place of the list, not on top of an older one.
        val error = recent.error
        if (recent.value == null && error != null) {
            ErrorBox(error, onRetry = onRetry)
            return@Section
        }
        Card(padded = false) {
            Loaded(recent.value, skeleton = { RecentSkeleton() }) { records ->
                if (records.isEmpty()) {
                    Text(
                        text = "No records yet.",
                        color = RaginiColors.paperDim,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
                    )
                }
                AnimatedRows(records, keyOf = { it.id }) { index, record ->
                    Column {
                        if (index > 0) {
                            HorizontalDivider(
                                thickness = Dp.Hairline,
                                color = RaginiColors.border,
                            )
                        }
                        RecentRow(
                            record = record,
                            onClick = {
                                snapshots.noteRow(record, recent.fetchedAt)
                                navigator.openRecord(record.id)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSkeleton() {
    Column {
        repeat(RECENT) { index ->
            if (index > 0) {
                HorizontalDivider(thickness = Dp.Hairline, color = RaginiColors.border)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BoneCircle(32.dp)
                Column(Modifier.weight(1f)) {
                    BoneText(130.dp, RaginiText.body)
                    BoneText(160.dp, RaginiText.mute, Modifier.padding(top = 2.dp))
                }
                BoneText(56.dp, RaginiText.body)
            }
        }
    }
}

@Composable
private fun RecentRow(record: RecordSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressable(onClick, pressedScale = Motion.PRESSED_ROW_SCALE)
            .padding(Spacing.md),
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
                text = money(record.totalCharged - record.discount),
                color = RaginiColors.paper,
                fontSize = 13.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            ReportBadge(sent = record.reportSent, ready = record.reportReady)
        }
    }
}

// ── Layout ──────────────────────────────────────────────────────────────────

/** A heading with its content close below it. */
@Composable
private fun Section(
    label: String,
    modifier: Modifier = Modifier,
    gap: Dp = Spacing.sm,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(top = Spacing.sm)) {
        CapsLabel(label, Modifier.padding(bottom = Spacing.sm))
        Column(verticalArrangement = Arrangement.spacedBy(gap), content = content)
    }
}

/** Tiles side by side, as tall as the tallest. */
@Composable
private fun TileRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        content = content,
    )
}

@Composable
private fun RowScope.Tile(
    label: String,
    value: Double?,
    format: (Double) -> String,
    hint: String,
    tone: Tone = Tone.NEUTRAL,
) {
    StatTile(
        label = label,
        value = value,
        format = format,
        hint = hint,
        tone = tone,
        modifier = Modifier.weight(1f).fillMaxHeight(),
    )
}

private fun countOf(records: Int): String = "$records record${if (records == 1) "" else "s"}"
