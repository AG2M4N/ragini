package ragini.mobile.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import kotlinx.coroutines.delay
import ragini.core.Endpoints
import ragini.core.RecordSummary
import ragini.core.RecordsQuery
import ragini.core.indianNumber
import ragini.core.relativeTime
import ragini.mobile.components.Badge
import ragini.mobile.components.Chip
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.LineIcon
import ragini.mobile.components.LineIconKind
import ragini.mobile.components.LoadingRow
import ragini.mobile.components.ScreenFrame
import ragini.mobile.components.ScreenHeader
import ragini.mobile.components.TextLink
import ragini.mobile.components.Tone
import ragini.mobile.components.personInitials
import ragini.mobile.currentApi
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberLoad

private const val PAGE_SIZE = 100
private const val REFRESH_MS = 5_000L
private const val SEARCH_DELAY_MS = 300L
private const val MAX_MISSING_SHOWN = 20

/**
 * All bookings: search, day stepper, payment and report filters, and which
 * serial numbers are missing on the chosen day. Keeps itself up to date.
 */
@Composable
fun RecordsScreen() {
    val api = currentApi()
    val navigator = LocalNavigator.current
    val now = rememberNow()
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
    val records = rememberLoad("records/$query", refreshEveryMs = REFRESH_MS) {
        loadListing(api, query, latest.listing, pages).also { latest.listing = it }
    }
    val listing = records.value
    val loadingMore = listing != null && listing.hasMore && pages > listing.pages

    // One day is normally a single page, so it can be sorted by serial. All
    // dates keep the server's order (newest first), or rows would move while
    // scrolling.
    val rows = remember(listing, day != null) {
        val all = listing?.rows.orEmpty()
        if (day != null) all.sortedByDescending { serialSortValue(it.serialNo) } else all
    }

    // The missing serials and the day's totals have their own request, so that
    // the search and the filters do not change which records they see.
    val serialsDay = day ?: today
    val serialsDate = RecordDays.api(serialsDay)
    val dayCheck = rememberLoad("serials/$serialsDate", refreshEveryMs = REFRESH_MS) {
        val page = api.records.list(RecordsQuery(date = serialsDate, limit = 500))
        DayCheck(
            missing = missingSerials(page.records),
            records = page.records.takeIf { it.size >= page.total },
        )
    }

    ScreenFrame(
        refreshing = records.refreshing && !loadingMore,
        onRefresh = {
            records.refresh()
            dayCheck.refresh()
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
                )
            }
            val dayRecords = dayCheck.value?.records
            if (day != null && dayRecords != null) {
                item(key = "summary") { DaySummary(dayRecords) }
            }
            item(key = "search") {
                SearchField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier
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
                )
            }
            item(key = "filters") {
                Filters(
                    paidStatus = paidStatus,
                    onPaidStatus = { paidStatus = it },
                    reportStatus = reportStatus,
                    onReportStatus = { reportStatus = it },
                )
            }
            dayCheck.value?.let { check ->
                item(key = "missing") {
                    MissingSerials(
                        missing = check.missing,
                        label = if (serialsDay == today) "today" else RecordDays.short(serialsDay),
                    )
                }
            }
            records.error?.let { message ->
                item(key = "error") {
                    ErrorBox(
                        message = message,
                        modifier = Modifier
                            .padding(horizontal = Spacing.lg)
                            .padding(bottom = Spacing.sm),
                        onRetry = records::refresh,
                    )
                }
            }
            if (records.loading) item(key = "loading") { LoadingRow() }
            if (listing != null && rows.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "No records match these filters.",
                        style = RaginiText.dim.copy(fontSize = 13.sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = Spacing.xl),
                    )
                }
            }
            items(items = rows, key = { it.id }) { record ->
                RecordRow(
                    record = record,
                    now = now,
                    onClick = { navigator.openRecord(record.id) },
                    allDates = day == null,
                    modifier = Modifier
                        .padding(horizontal = Spacing.lg)
                        .padding(bottom = Spacing.sm),
                )
            }
            if (listing != null && listing.hasMore) {
                // A new item for every page, so that reaching each end counts.
                item(key = "more/${listing.pages}") {
                    LaunchedEffect(Unit) {
                        if (pages <= listing.pages) {
                            pages = listing.pages + 1
                            records.refresh()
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

/** The time, moving on every few seconds so "2m ago" and "Today" stay right. */
@Composable
internal fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(REFRESH_MS)
            now = System.currentTimeMillis()
        }
    }
    return now
}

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

/** How many bookings, what they come to, and what is still owed. */
@Composable
private fun DaySummary(records: List<RecordSummary>) {
    val billed = records.sumOf { it.totalCharged - it.discount }
    val due = records.sumOf { it.balance.coerceAtLeast(0.0) }
    Row(
        modifier = Modifier
            .padding(horizontal = Spacing.lg)
            .padding(bottom = Spacing.md)
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        val block = Modifier.weight(1f).fillMaxHeight()
        SummaryBlock(
            value = indianNumber(records.size),
            label = "Bookings",
            fill = RaginiColors.indigo,
            labelColor = RaginiColors.paper.copy(alpha = 0.7f),
            modifier = block,
        )
        SummaryBlock(
            value = money(billed),
            label = "Billed",
            fill = RaginiColors.card,
            labelColor = RaginiColors.paperDim,
            modifier = block.border(1.dp, RaginiColors.border2, RoundedCornerShape(Radius.md)),
        )
        val dueColor = if (due > 0) RaginiColors.bad else RaginiColors.good
        SummaryBlock(
            value = money(due),
            label = if (due > 0) "Due" else "All paid",
            fill = if (due > 0) RaginiColors.badSoft else RaginiColors.goodSoft,
            valueColor = dueColor,
            labelColor = dueColor,
            modifier = block,
        )
    }
}

@Composable
private fun SummaryBlock(
    value: String,
    label: String,
    fill: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    valueColor: Color = RaginiColors.paper,
) {
    Column(
        modifier = modifier
            .background(fill, RoundedCornerShape(Radius.md))
            .heightIn(min = 64.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = value,
            color = valueColor,
            fontFamily = RaginiText.serif,
            // A lakh and more would not fit a third of a narrow phone.
            fontSize = when {
                value.length <= 7 -> 20.sp
                value.length <= 9 -> 17.sp
                else -> 14.sp
            },
        )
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
                            .clickable(role = Role.Button, onClick = { onValueChange("") })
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
private fun MissingSerials(missing: List<Long>, label: String) {
    val outer = Modifier
        .padding(horizontal = Spacing.lg)
        .padding(bottom = Spacing.md)
        .fillMaxWidth()
    if (missing.isEmpty()) {
        Row(
            modifier = outer,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).background(RaginiColors.mint, CircleShape))
            Text(text = "All serials accounted for", style = RaginiText.dim)
        }
        return
    }
    val extra = missing.size - MAX_MISSING_SHOWN
    val shape = RoundedCornerShape(Radius.md)
    Column(
        outer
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
) {
    val label = if (day == null) "All dates" else RecordDays.stepperLabel(day, today)
    Row(
        modifier = Modifier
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
                onClick = { onChange(if (day == null) today else RecordDays.plusDays(day, -1)) },
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(role = Role.Button, onClick = onPick)
                    .semantics {
                        contentDescription = "Choose a date"
                        stateDescription = label
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (day == today) RaginiColors.accent else RaginiColors.paper,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StepperArrow(
                glyph = "›",
                description = "Next day",
                // Never into the future.
                onClick = { if (day != null) onChange(minOf(RecordDays.plusDays(day, 1), today)) },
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
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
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
) {
    Column(Modifier.padding(horizontal = Spacing.lg).padding(bottom = Spacing.sm)) {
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
            .clip(shape)
            .background(RaginiColors.card)
            .border(Dp.Hairline, RaginiColors.border, shape)
            .clickable(onClick = onClick)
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
                Badge(
                    text = if (due) "Due ${money(record.balance)}" else "Paid",
                    tone = if (due) Tone.BAD else Tone.GOOD,
                    dot = true,
                )
                when {
                    record.reportSent -> Badge(text = "Sent", tone = Tone.INFO, dot = true)
                    record.reportReady -> Badge(text = "Ready", tone = Tone.ACCENT, dot = true)
                    else -> Badge(text = "Pending", dot = true)
                }
            }
        }
        // Limited, so that an odd value can never squeeze out the name.
        Column(Modifier.widthIn(max = 110.dp), horizontalAlignment = Alignment.End) {
            Text(
                text = money(record.totalCharged - record.discount),
                color = RaginiColors.paper,
                fontFamily = RaginiText.serif,
                fontSize = 17.sp,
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
            fontFamily = RaginiText.serif,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}
