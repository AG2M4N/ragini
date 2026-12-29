package ragini.mobile.ui.records

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import ragini.core.Endpoints
import ragini.core.RecordSummary
import ragini.core.RecordsQuery
import ragini.core.indianNumber
import ragini.core.relativeTime
import ragini.mobile.LocalAppState
import ragini.mobile.components.Badge
import ragini.mobile.components.Bone
import ragini.mobile.components.BoneText
import ragini.mobile.components.Chip
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.LineIcon
import ragini.mobile.components.LineIconKind
import ragini.mobile.components.Loaded
import ragini.mobile.components.Morph
import ragini.mobile.components.ReportBadge
import ragini.mobile.components.RollingText
import ragini.mobile.components.ScreenFrame
import ragini.mobile.components.ScreenHeader
import ragini.mobile.components.Skeleton
import ragini.mobile.components.Swap
import ragini.mobile.components.TextLink
import ragini.mobile.components.Tone
import ragini.mobile.components.entrance
import ragini.mobile.components.glide
import ragini.mobile.components.personInitials
import ragini.mobile.components.pressable
import ragini.mobile.components.rememberHaptics
import ragini.mobile.connection.ConnectionRoute
import ragini.mobile.connection.ConnectionState
import ragini.mobile.currentApi
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.theme.Motion
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberLoad
import ragini.mobile.ui.common.rememberNow

private const val PAGE_SIZE = 100

// Often on the clinic's own Wi-Fi; over Tailscale it may be mobile data.
private const val REFRESH_MS = 5_000L
private const val REFRESH_REMOTE_MS = 20_000L

/** Rows stood in for while nothing is known yet. */
private const val SKELETON_ROWS = 6
private const val SEARCH_DELAY_MS = 300L
private const val MAX_MISSING_SHOWN = 20

/**
 * All bookings: search, day stepper, payment and report filters, and which
 * serial numbers are missing on the chosen day. Keeps itself up to date.
 */
@Composable
fun RecordsScreen() {
    val api = currentApi()
    val app = LocalAppState.current
    val navigator = LocalNavigator.current
    val connection by app.connection.state.collectAsStateWithLifecycle()
    val onWifi = connection == ConnectionState.Ready(ConnectionRoute.LAN)
    val refreshEveryMs = if (onWifi) REFRESH_MS else REFRESH_REMOTE_MS
    val now = rememberNow(REFRESH_MS)
    val today = RecordDays.startOfDay(now)

    var search by rememberSaveable { mutableStateOf("") }
    // `search`, once typing has paused.
    var appliedSearch by rememberSaveable { mutableStateOf("") }
    var paidStatus by rememberSaveable { mutableStateOf("") }
    var reportStatus by rememberSaveable { mutableStateOf("") }
    // Null for all dates.
    var day by rememberSaveable {
        mutableStateOf<Long?>(RecordDays.startOfDay(System.currentTimeMillis()))
    }
    var showPicker by remember { mutableStateOf(false) }

    LaunchedEffect(search) {
        if (search != appliedSearch) {
            delay(SEARCH_DELAY_MS)
            appliedSearch = search
        }
    }

    val query = RecordsQuery(
        date = day?.let(RecordDays::api),
        paidStatus = paidStatus,
        search = appliedSearch,
        reportStatus = reportStatus,
        limit = PAGE_SIZE,
    )
    // How many pages to show; scrolling to the end asks for one more.
    var pages by rememberSaveable(query.toString()) { mutableIntStateOf(1) }
    val latest = remember(query) { Latest() }
    val records = rememberLoad("records/$query", refreshEveryMs = refreshEveryMs) {
        loadListing(api, query, latest.listing, pages).also { latest.listing = it }
    }
    val listing = records.value

    // One day is normally a single page, so it can be sorted by serial. All
    // dates keep the server's order (newest first), or rows would move while
    // scrolling.
    val rows = remember(listing, day != null) {
        val all = listing?.rows.orEmpty()
        if (day != null) all.sortedByDescending { serialSortValue(it.serialNo) } else all
    }

    // Without a search or filter the list has all of the day, and with it the
    // missing serials and the day's totals. Otherwise those need a request of
    // their own; until it is answered, what the list said last still stands.
    val serialsDay = day ?: today
    val serialsDate = RecordDays.api(serialsDay)
    val wholeDay = day != null && paidStatus.isEmpty() && reportStatus.isEmpty() &&
        appliedSearch.isEmpty()
    val listed = remember(listing, wholeDay) {
        listing?.takeIf { wholeDay && !it.hasMore }
            ?.let { DayCheck(missing = missingSerials(it.rows), records = it.rows) }
    }
    val lastListed = remember(serialsDate) { LastCheck() }
    if (listed != null) lastListed.check = listed
    val checked = rememberLoad(
        key = "serials/$serialsDate",
        refreshEveryMs = refreshEveryMs,
        enabled = !wholeDay || listing?.hasMore == true,
    ) {
        val page = api.records.list(RecordsQuery(date = serialsDate, limit = 500))
        DayCheck(
            missing = missingSerials(page.records),
            records = page.records.takeIf { it.size >= page.total },
        )
    }

    ScreenFrame(
        refreshing = records.refreshing,
        onRefresh = {
            records.refresh()
            checked.refresh()
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = Spacing.xxl),
        ) {
            item(key = "header") {
                ScreenHeader(
                    title = "Records",
                    crumb = when {
                        listing != null -> indianNumber(listing.total) +
                            if (listing.total == 1) " record" else " records"
                        records.loading -> "Loading…"
                        else -> null
                    },
                    modifier = Modifier.entrance(0),
                )
            }
            val check = listed ?: checked.value ?: lastListed.check
            // Not for a day with more records than one request returns.
            if (day != null && (check == null || check.records != null)) {
                item(key = "summary") {
                    DaySummary(check?.records, Modifier.glide(this).entrance(1))
                }
            }
            item(key = "search") {
                SearchField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier
                        .glide(this)
                        .entrance(2)
                        .padding(horizontal = Spacing.lg)
                        .padding(bottom = Spacing.md),
                )
            }
            item(key = "date") {
                DateStepper(
                    day = day,
                    today = today,
                    onChange = { day = it },
                    onPick = { showPicker = true },
                    modifier = Modifier.glide(this).entrance(3),
                )
            }
            item(key = "filters") {
                Filters(
                    paidStatus = paidStatus,
                    onPaidStatus = { paidStatus = it },
                    reportStatus = reportStatus,
                    onReportStatus = { reportStatus = it },
                    modifier = Modifier.glide(this).entrance(4),
                )
            }
            if (check != null) {
                item(key = "missing") {
                    MissingSerials(
                        missing = check.missing,
                        label = if (serialsDay == today) "today" else RecordDays.short(serialsDay),
                        modifier = Modifier.glide(this).entrance(5),
                    )
                }
            }
            records.error?.let { message ->
                item(key = "error") {
                    ErrorBox(
                        message = message,
                        modifier = Modifier
                            .glide(this)
                            .padding(horizontal = Spacing.lg)
                            .padding(bottom = Spacing.sm),
                        onRetry = records::refresh,
                    )
                }
            }
            if (records.loading) {
                items(SKELETON_ROWS, key = { "skeleton/$it" }) { index ->
                    RecordRowSkeleton(rowModifier(index))
                }
            }
            if (listing != null && rows.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "No records match these filters.",
                        style = RaginiText.dim.copy(fontSize = 13.sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .glide(this)
                            .fillMaxWidth()
                            .padding(top = Spacing.xl),
                    )
                }
            }
            itemsIndexed(items = rows, key = { _, record -> record.id }) { index, record ->
                RecordRow(
                    record = record,
                    now = now,
                    onClick = {
                        app.snapshots.noteRow(record, records.fetchedAt)
                        navigator.openRecord(record.id)
                    },
                    allDates = day == null,
                    modifier = rowModifier(index),
                )
            }
            if (listing != null && listing.hasMore) {
                // A new item for every page, so that reaching each end counts.
                item(key = "more/${listing.pages}") {
                    LaunchedEffect(Unit) {
                        if (pages <= listing.pages) {
                            pages = listing.pages + 1
                            records.reload()
                        }
                    }
                    Text(
                        text = "Loading more…",
                        style = RaginiText.dim.copy(fontSize = 13.sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                    )
                }
            }
        }
    }

    if (showPicker) {
        DayPicker(
            initial = day ?: today,
            onPick = {
                day = it
                showPicker = false
            },
            onClose = { showPicker = false },
        )
    }
}

/** The first rows come in with the rest of the screen. */
@Composable
private fun LazyItemScope.rowModifier(index: Int): Modifier = Modifier
    .glide(this)
    .entrance(index + 5)
    .padding(horizontal = Spacing.lg)
    .padding(bottom = Spacing.sm)

// ── Loading ─────────────────────────────────────────────────────────────────

/** The rows loaded so far for one combination of filters. */
private data class Listing(
    val pages: Int = 0,
    val total: Int = 0,
    val rows: List<RecordSummary> = emptyList(),
    val hasMore: Boolean = true,
)

/** What the whole of one day says, whatever the search and filters are. */
private class DayCheck(
    val missing: List<Long>,
    /** Null when the day has more records than one request returns. */
    val records: List<RecordSummary>?,
)

private class LastCheck {
    var check: DayCheck? = null
}

private class Latest {
    var listing: Listing? = null
}

/** Fetches only what is new when a page was added, otherwise every page again. */
private suspend fun loadListing(
    api: Endpoints,
    query: RecordsQuery,
    current: Listing?,
    pages: Int,
): Listing {
    var listing = current?.takeIf { it.hasMore && it.pages < pages } ?: Listing()
    while (listing.hasMore && listing.pages < pages) {
        val offset = listing.pages * PAGE_SIZE
        val page = api.records.list(query.copy(offset = offset))
        listing = Listing(
            pages = listing.pages + 1,
            total = page.total,
            // A new booking moves rows onto the next page; show them once.
            rows = (listing.rows + page.records).distinctBy { it.id },
            hasMore = page.records.isNotEmpty() && offset + page.records.size < page.total,
        )
    }
    return listing
}

// ── Day summary ─────────────────────────────────────────────────────────────

/**
 * How many bookings, what they come to, and what is still owed.
 *
 * @param records null while they are not known.
 */
@Composable
private fun DaySummary(records: List<RecordSummary>?, modifier: Modifier = Modifier) {
    val billed = records?.sumOf { it.totalCharged - it.discount }
    val due = records?.sumOf { it.balance.coerceAtLeast(0.0) }
    Row(
        modifier = modifier
            .padding(horizontal = Spacing.lg)
            .padding(bottom = Spacing.md)
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        val block = Modifier.weight(1f).fillMaxHeight()
        SummaryBlock(
            value = records?.size?.toDouble(),
            format = ::indianNumber,
            label = "Bookings",
            fill = RaginiColors.indigo,
            labelColor = RaginiColors.paper.copy(alpha = 0.7f),
            modifier = block,
        )
        SummaryBlock(
            value = billed,
            format = ::money,
            label = "Billed",
            fill = RaginiColors.card,
            labelColor = RaginiColors.paperDim,
            modifier = block.border(1.dp, RaginiColors.border2, RoundedCornerShape(Radius.md)),
        )
        val tone = when {
            due == null -> Tone.NEUTRAL
            due > 0 -> Tone.BAD
            else -> Tone.GOOD
        }
        SummaryBlock(
            value = due,
            format = ::money,
            label = if (tone == Tone.GOOD) "All paid" else "Due",
            fill = tone.background,
            valueColor = tone.foreground,
            labelColor = tone.foreground,
            modifier = block,
        )
    }
}

@Composable
private fun SummaryBlock(
    value: Double?,
    format: (Double) -> String,
    label: String,
    fill: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    valueColor: Color = RaginiColors.paper,
) {
    val shownFill by animateColorAsState(fill, Motion.standard(), label = "fill")
    Column(
        modifier = modifier
            .background(shownFill, RoundedCornerShape(Radius.md))
            .heightIn(min = 64.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Loaded(
            value = value,
            skeleton = {
                BoneText(
                    width = 48.dp,
                    style = SUMMARY_FIGURE,
                    color = RaginiColors.paper.copy(alpha = 0.12f),
                    light = RaginiColors.paper.copy(alpha = 0.22f),
                )
            },
        ) { known ->
            val length = format(known).length
            RollingText(
                value = known,
                format = format,
                style = SUMMARY_FIGURE,
                color = valueColor,
                // A lakh and more would not fit a third of a narrow phone.
                fontSize = when {
                    length <= 7 -> 18.sp
                    length <= 9 -> 16.sp
                    else -> 14.sp
                },
            )
        }
        Text(
            text = label.uppercase(),
            color = labelColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

private val SUMMARY_FIGURE = RaginiText.figure(18.sp)

// ── Search ──────────────────────────────────────────────────────────────────

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Radius.lg)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = RaginiText.body,
        cursorBrush = SolidColor(RaginiColors.accent),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(RaginiColors.cardAlt)
                    .border(1.dp, RaginiColors.border2, shape)
                    .heightIn(min = 46.dp)
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LineIcon(LineIconKind.SEARCH, RaginiColors.paperDim)
                Box(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 12.dp)) {
                    if (value.isEmpty()) {
                        Text(
                            text = "Search patient name, ID or serial…",
                            style = RaginiText.body,
                            color = RaginiColors.paperDim,
                        )
                    }
                    innerTextField()
                }
                if (value.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .pressable(
                                onClick = { onValueChange("") },
                                shape = CircleShape,
                                role = Role.Button,
                            )
                            .semantics { contentDescription = "Clear search" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "✕", color = RaginiColors.paperDim, fontSize = 14.sp)
                    }
                }
            }
        },
    )
}

// ── Missing serials ─────────────────────────────────────────────────────────

@Composable
private fun MissingSerials(missing: List<Long>, label: String, modifier: Modifier = Modifier) {
    Morph(
        target = missing,
        modifier = modifier
            .padding(horizontal = Spacing.lg)
            .padding(bottom = Spacing.md)
            .fillMaxWidth(),
        kindOf = { it.isEmpty() },
    ) { shown ->
        if (shown.isEmpty()) NoneMissing() else MissingBox(shown, label)
    }
}

@Composable
private fun NoneMissing() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(RaginiColors.mint, CircleShape))
        Text(text = "All serials accounted for", style = RaginiText.dim)
    }
}

@Composable
private fun MissingBox(missing: List<Long>, label: String) {
    val extra = missing.size - MAX_MISSING_SHOWN
    val shape = RoundedCornerShape(Radius.md)
    Column(
        Modifier
            .fillMaxWidth()
            .background(RaginiColors.badSoft, shape)
            .border(1.dp, RaginiColors.bad, shape)
            .padding(horizontal = Spacing.md, vertical = 10.dp),
    ) {
        Text(
            text = "Missing serials · $label (${missing.size})".uppercase(),
            color = RaginiColors.badText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.sp,
        )
        Text(
            text = missing.take(MAX_MISSING_SHOWN).joinToString(",  ") +
                if (extra > 0) "  +$extra more" else "",
            color = RaginiColors.bad,
            fontFamily = RaginiText.monoFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

// ── Date ────────────────────────────────────────────────────────────────────

/** All, then ‹ · day (opens the calendar) · › in one container. */
@Composable
private fun DateStepper(
    day: Long?,
    today: Long,
    onChange: (Long?) -> Unit,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    fun label(of: Long?) = if (of == null) "All dates" else RecordDays.stepperLabel(of, today)
    fun step(to: Long) {
        haptics.select()
        onChange(to)
    }
    Row(
        modifier = modifier
            .padding(horizontal = Spacing.lg)
            .padding(bottom = Spacing.md)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Chip(
            text = "All",
            on = day == null,
            onClick = { onChange(null) },
            modifier = Modifier.semantics { contentDescription = "All dates" },
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .clip(CircleShape)
                .background(RaginiColors.card)
                .border(1.dp, RaginiColors.border2, CircleShape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepperArrow(
                glyph = "‹",
                description = "Previous day",
                onClick = { step(if (day == null) today else RecordDays.plusDays(day, -1)) },
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pressable(onPick, role = Role.Button)
                    .clipToBounds()
                    .semantics {
                        contentDescription = "Choose a date"
                        stateDescription = label(day)
                    },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = day,
                    transitionSpec = {
                        val from = initialState
                        val to = targetState
                        if (from == null || to == null) {
                            fadeIn(Motion.fade) togetherWith fadeOut(Motion.fade) using null
                        } else {
                            Motion.stepIn(to > from) togetherWith Motion.stepOut(to > from) using null
                        }
                    },
                    contentAlignment = Alignment.Center,
                    label = "day",
                ) { shown ->
                    Text(
                        text = label(shown),
                        color = if (shown == today) RaginiColors.accent else RaginiColors.paper,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            StepperArrow(
                glyph = "›",
                description = "Next day",
                // Never into the future.
                onClick = { if (day != null) step(minOf(RecordDays.plusDays(day, 1), today)) },
                enabled = day != null && day < today,
            )
        }
    }
}

@Composable
private fun StepperArrow(
    glyph: String,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Box(
        modifier = Modifier
            .width(48.dp)
            .fillMaxHeight()
            .pressable(onClick, enabled = enabled, role = Role.Button)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            color = if (enabled) RaginiColors.accent else RaginiColors.paperMute,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPicker(initial: Long, onPick: (Long) -> Unit, onClose: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = RecordDays.toPicker(initial))
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextLink(
                text = "OK",
                onClick = {
                    val picked = state.selectedDateMillis
                    if (picked == null) onClose() else onPick(RecordDays.fromPicker(picked))
                },
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )
        },
        dismissButton = {
            TextLink(text = "Cancel", onClick = onClose, color = RaginiColors.paperDim)
        },
    ) {
        DatePicker(state = state)
    }
}

// ── Filters ─────────────────────────────────────────────────────────────────

private val PAID_FILTERS = listOf("" to "All", "paid" to "Paid", "due" to "Has dues")
private val REPORT_FILTERS =
    listOf("" to "All", "pending" to "Pending", "ready" to "Ready", "sent" to "Sent")

@Composable
private fun Filters(
    paidStatus: String,
    onPaidStatus: (String) -> Unit,
    reportStatus: String,
    onReportStatus: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = Spacing.lg).padding(bottom = Spacing.sm)) {
        HorizontalDivider(
            modifier = Modifier.padding(bottom = Spacing.sm),
            thickness = Dp.Hairline,
            color = RaginiColors.border2,
        )
        FilterRow("Pay", PAID_FILTERS, paidStatus, onPaidStatus)
        FilterRow("Report", REPORT_FILTERS, reportStatus, onReportStatus)
    }
}

/** Continues on the next line instead of being cut off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterRow(
    label: String,
    choices: List<Pair<String, String>>,
    chosen: String,
    onChoose: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label.uppercase(),
            style = RaginiText.mute.copy(fontSize = 10.5.sp, letterSpacing = 1.2.sp),
            modifier = Modifier.align(Alignment.CenterVertically).padding(end = 6.dp),
        )
        choices.forEach { (value, name) ->
            Chip(text = name, on = chosen == value, onClick = { onChoose(value) })
        }
    }
}

// ── Row ─────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordRow(
    record: RecordSummary,
    now: Long,
    onClick: () -> Unit,
    allDates: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Radius.lg)
    val due = record.balance > 0
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressable(onClick, shape, pressedScale = Motion.PRESSED_ROW_SCALE)
            .background(RaginiColors.card)
            .border(Dp.Hairline, RaginiColors.border, shape)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        SerialBlock(record, due)
        Column(Modifier.weight(1f)) {
            Text(
                text = record.patientName.orDash(),
                color = RaginiColors.paper,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(record.patientId, record.date.takeIf { allDates })
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .orDash(),
                color = RaginiColors.paperDim,
                fontFamily = RaginiText.monoFamily,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
            FlowRow(
                modifier = Modifier.padding(top = Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Swap(record.balance) { balance ->
                    Badge(
                        text = if (balance > 0) "Due ${money(balance)}" else "Paid",
                        tone = if (balance > 0) Tone.BAD else Tone.GOOD,
                        dot = true,
                    )
                }
                ReportBadge(sent = record.reportSent, ready = record.reportReady)
            }
        }
        // Limited, so that an odd value can never squeeze out the name.
        Column(Modifier.widthIn(max = 110.dp), horizontalAlignment = Alignment.End) {
            Text(
                text = money(record.totalCharged - record.discount),
                style = RaginiText.figure(15.sp),
                textAlign = TextAlign.End,
            )
            Text(
                text = relativeTime(record.updatedAt, now),
                style = RaginiText.mute,
                textAlign = TextAlign.End,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** As high and wide as a [RecordRow], for when nothing is known yet. */
@Composable
private fun RecordRowSkeleton(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radius.lg)
    Skeleton(
        modifier
            .fillMaxWidth()
            .background(RaginiColors.card, shape)
            .border(Dp.Hairline, RaginiColors.border, shape)
            .padding(14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Bone(Modifier.size(46.dp), RoundedCornerShape(Radius.md))
            Column(Modifier.weight(1f)) {
                BoneText(140.dp, RaginiText.body.copy(fontSize = 16.sp))
                BoneText(90.dp, RaginiText.mono, Modifier.padding(top = 2.dp))
                BoneText(130.dp, RaginiText.body, Modifier.padding(top = Spacing.sm))
            }
            BoneText(52.dp, RaginiText.figure(15.sp))
        }
    }
}

/** The serial number, or the initials without one, in the payment's colour. */
@Composable
private fun SerialBlock(record: RecordSummary, due: Boolean) {
    val serial = record.serialNo?.trim().orEmpty()
    val text = serial.ifEmpty { personInitials(record.patientName) }
    // Not in sp: the text has to stay inside the square at any font size.
    val fontSize = with(LocalDensity.current) {
        when {
            text.length <= 3 -> 20.dp
            text.length == 4 -> 16.dp
            else -> 11.dp
        }.toSp()
    }
    Box(
        modifier = Modifier
            .size(46.dp)
            .background(
                if (due) RaginiColors.badSoft else RaginiColors.goodSoft,
                RoundedCornerShape(Radius.md),
            )
            .semantics { if (serial.isNotEmpty()) contentDescription = "Serial number $serial" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (due) RaginiColors.bad else RaginiColors.good,
            style = RaginiText.figure(fontSize),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}
