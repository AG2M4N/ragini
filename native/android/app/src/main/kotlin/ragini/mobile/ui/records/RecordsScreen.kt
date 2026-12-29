package ragini.mobile.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ragini.core.Endpoints
import ragini.core.RecordSummary
import ragini.core.RecordsQuery
import ragini.core.indianNumber
import ragini.core.relativeTime
import ragini.mobile.components.Avatar
import ragini.mobile.components.Badge
import ragini.mobile.components.Chip
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.LoadingRow
import ragini.mobile.components.ScreenFrame
import ragini.mobile.components.ScreenHeader
import ragini.mobile.components.TextInput
import ragini.mobile.components.TextLink
import ragini.mobile.components.Tone
import ragini.mobile.currentApi
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberLoad

private const val CALENDAR_GLYPH = "▦"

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

    // Its own request, so that the search and the filters do not change which
    // serials it sees.
    val serialsDay = day ?: today
    val serialsDate = RecordDays.api(serialsDay)
    val missing = rememberLoad("serials/$serialsDate", refreshEveryMs = REFRESH_MS) {
        missingSerials(api.records.list(RecordsQuery(date = serialsDate, limit = 500)).records)
    }

    ScreenFrame(
        refreshing = records.refreshing && !loadingMore,
        onRefresh = {
            records.refresh()
            missing.refresh()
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
            missing.value?.let { serials ->
                item(key = "missing") {
                    MissingSerials(
                        missing = serials,
                        label = if (serialsDay == today) "today" else RecordDays.short(serialsDay),
                    )
                }
            }
            item(key = "search") {
                TextInput(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier
                        .padding(horizontal = Spacing.lg)
                        .padding(bottom = Spacing.md),
                    placeholder = "Search patient name, ID or serial…",
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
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
private fun rememberNow(): Long {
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

// ── Missing serials ─────────────────────────────────────────────────────────

@Composable
private fun MissingSerials(missing: List<Long>, label: String) {
    val none = missing.isEmpty()
    val extra = missing.size - MAX_MISSING_SHOWN
    val shape = RoundedCornerShape(Radius.sm)
    Column(
        Modifier
            .padding(horizontal = Spacing.lg)
            .padding(bottom = Spacing.sm)
            .fillMaxWidth()
            .background(RaginiColors.card, shape)
            .border(1.dp, if (none) RaginiColors.border else RaginiColors.bad, shape)
            .padding(horizontal = Spacing.md, vertical = 8.dp),
    ) {
        Text(
            text = ("Missing serials · $label" + if (none) "" else " (${missing.size})").uppercase(),
            style = RaginiText.mute.copy(fontSize = 10.sp, letterSpacing = 1.sp),
        )
        Text(
            text = if (none) {
                "None — all serials accounted for ✓"
            } else {
                missing.take(MAX_MISSING_SHOWN).joinToString(",  ") +
                    if (extra > 0) "  +$extra more" else ""
            },
            color = if (none) RaginiColors.paperMute else RaginiColors.bad,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

// ── Date ────────────────────────────────────────────────────────────────────

/** All · ‹ · day (opens the calendar) · › · calendar. */
@Composable
private fun DateStepper(
    day: Long?,
    today: Long,
    onChange: (Long?) -> Unit,
    onPick: () -> Unit,
) {
    val canGoForward = day != null && day < today
    Column(Modifier.padding(horizontal = Spacing.lg).padding(bottom = Spacing.md)) {
        Text(
            text = "DATE",
            style = RaginiText.mute.copy(fontSize = 10.sp, letterSpacing = 1.2.sp),
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepperPill(
                text = "All",
                description = "All dates",
                onClick = { onChange(null) },
                on = day == null,
            )
            StepperPill(
                text = "‹",
                description = "Previous day",
                onClick = { onChange(if (day == null) today else RecordDays.plusDays(day, -1)) },
                modifier = Modifier.width(38.dp),
                color = RaginiColors.accent,
                arrow = true,
            )
            StepperPill(
                text = if (day == null) "All dates" else RecordDays.stepperLabel(day, today),
                description = null,
                onClick = onPick,
                modifier = Modifier.weight(1f),
                color = RaginiColors.paper,
            )
            StepperPill(
                text = "›",
                description = "Next day",
                // Never into the future.
                onClick = { if (day != null) onChange(minOf(RecordDays.plusDays(day, 1), today)) },
                modifier = Modifier.width(38.dp),
                color = if (canGoForward) RaginiColors.accent else RaginiColors.border2,
                arrow = true,
                enabled = canGoForward,
            )
            StepperPill(
                // A plain grid glyph: Android draws the calendar emoji in full
                // colour, which clashes with the palette.
                text = CALENDAR_GLYPH,
                description = "Choose a date",
                onClick = onPick,
                modifier = Modifier.width(38.dp),
            )
        }
    }
}

@Composable
private fun StepperPill(
    text: String,
    description: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = RaginiColors.paper2,
    on: Boolean = false,
    arrow: Boolean = false,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(if (on) RaginiColors.accentSoft else RaginiColors.cardAlt)
            .border(1.dp, if (on) Color.Transparent else RaginiColors.border2, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                if (description != null) contentDescription = description
                if (on) selected = true
            }
            .padding(horizontal = if (arrow || text == CALENDAR_GLYPH) 0.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (on) RaginiColors.accent2 else color,
            fontSize = if (arrow) 20.sp else 13.sp,
            fontWeight = when {
                arrow -> FontWeight.Bold
                on -> FontWeight.SemiBold
                else -> FontWeight.Medium
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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

@Composable
private fun RecordRow(
    record: RecordSummary,
    now: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Radius.md)
    val paid = record.balance == 0.0
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(RaginiColors.card)
            .border(Dp.Hairline, RaginiColors.border, shape)
            .clickable(onClick = onClick)
            .padding(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name = record.patientName, size = 36.dp)
        Column(Modifier.weight(1f).padding(start = Spacing.sm)) {
            Text(
                text = record.patientName.orDash(),
                color = RaginiColors.paper,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = RaginiColors.paper,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    ) { append("Sl# ${record.serialNo ?: "—"}") }
                    append("   ·   ")
                    withStyle(SpanStyle(fontFamily = RaginiText.monoFamily)) {
                        append(record.patientId.orEmpty())
                    }
                    append("  ·  ${record.date.orEmpty()}")
                },
                style = RaginiText.mute,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (!record.phoneNumber.isNullOrBlank()) {
                Text(
                    text = "📞 ${record.phoneNumber}",
                    style = RaginiText.mute,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Column(
            modifier = Modifier.padding(start = Spacing.md),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = money(record.totalCharged - record.discount),
                color = RaginiColors.paper,
                fontSize = 13.sp,
            )
            if (record.balance > 0) {
                Text(
                    text = "Due ${money(record.balance)}",
                    color = RaginiColors.bad,
                    fontSize = 11.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Badge(
                    text = if (paid) "Paid" else "Due",
                    tone = if (paid) Tone.GOOD else Tone.BAD,
                    dot = true,
                )
                when {
                    record.reportSent -> Badge(text = "Sent", tone = Tone.INFO, dot = true)
                    record.reportReady -> Badge(text = "Ready", tone = Tone.ACCENT, dot = true)
                    else -> Badge(text = "Pending", dot = true)
                }
            }
            Text(
                text = relativeTime(record.updatedAt, now),
                style = RaginiText.mute.copy(fontSize = 10.sp),
            )
        }
    }
}
