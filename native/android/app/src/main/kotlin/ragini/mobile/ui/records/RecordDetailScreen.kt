package ragini.mobile.ui.records

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.core.ApiException
import ragini.core.ContactUpdate
import ragini.core.RecordDetail
import ragini.core.TestLine
import ragini.core.relativeTime
import ragini.mobile.components.Badge
import ragini.mobile.components.Card
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.Field
import ragini.mobile.components.GhostButton
import ragini.mobile.components.LineIcon
import ragini.mobile.components.LineIconKind
import ragini.mobile.components.LoadingRow
import ragini.mobile.components.Modal
import ragini.mobile.components.NoticeBox
import ragini.mobile.components.Pill
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.Screen
import ragini.mobile.components.TextInput
import ragini.mobile.components.TextLink
import ragini.mobile.components.Tone
import ragini.mobile.components.gridBlock
import ragini.mobile.currentApi
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.LoadState
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad

/**
 * One booking: patient, tests, money, contact, bill, report, earlier versions,
 * and the password-protected edit and delete.
 */
@Composable
fun RecordDetailScreen(id: Int) {
    val api = currentApi()
    val navigator = LocalNavigator.current
    val record = rememberLoad("record/$id") { api.records.detail(id) }
    val history = rememberLoad("history/$id") { api.records.history(id) }

    Screen(
        refreshing = record.refreshing || history.refreshing,
        onRefresh = {
            record.refresh()
            history.refresh()
        },
    ) {
        record.error?.let {
            ErrorBox("Could not load record: $it", onRetry = record::refresh)
        }
        if (record.loading) LoadingRow()
        record.value?.let { d ->
            PatientHero(d)
            FinancialCard(d)
            TestsCard(d.tests)
            ContactCard(id, d, record)
            ReportCard(id, d, record)
            BillCard(id)
            HistoryCard(history)
            ManageRecordCard(
                id = id,
                d = d,
                onChanged = {
                    history.refresh()
                    record.refreshAndWait()
                },
                onDeleted = navigator::back,
            )
        }
    }
}

// ── Patient ─────────────────────────────────────────────────────────────────

private fun white(alpha: Float): Color = RaginiColors.paper.copy(alpha = alpha)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PatientHero(d: RecordDetail) {
    val balance = d.balance ?: 0.0
    Column(
        Modifier
            .padding(top = Spacing.sm)
            .fillMaxWidth()
            .gridBlock(RaginiColors.indigo)
            .padding(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Pill("Sl# ${d.serialNo.orDash()}", RaginiColors.accent, RaginiColors.onAccent)
            Text(
                text = d.date.orDash(),
                color = white(0.8f),
                fontSize = 13.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = d.patientName.orDash(),
            style = RaginiText.h1.copy(lineHeight = 32.sp),
            modifier = Modifier.padding(top = Spacing.md),
        )
        Text(
            text = d.patientId.orDash(),
            style = RaginiText.mono,
            color = white(0.7f),
            modifier = Modifier.padding(top = 2.dp),
        )
        Row(
            modifier = Modifier
                .padding(top = Spacing.lg)
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            val tile = Modifier.weight(1f).fillMaxHeight()
            Fact("Age", d.age.orDash(), tile)
            Fact("Sex", d.sex.orDash(), tile)
            Fact("Ref. doctor", d.refDoctor.orDash(), tile)
        }
        FlowRow(
            modifier = Modifier.padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (balance > 0) {
                Pill("Due ${money(balance)}", RaginiColors.rose, RaginiColors.onAccent)
            } else {
                Pill("Paid", RaginiColors.mint, RaginiColors.onAccent)
            }
            when {
                d.reportSent -> Pill("Report sent", RaginiColors.mint, RaginiColors.onAccent)
                d.reportReady -> Pill("Report ready", RaginiColors.accent, RaginiColors.onAccent)
                else -> Pill("Report pending", white(0.2f), RaginiColors.paper)
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(white(0.1f), RoundedCornerShape(Radius.md))
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        Text(
            text = label.uppercase(),
            color = white(0.6f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.5.sp,
        )
        Text(
            text = value,
            color = RaginiColors.paper,
            fontSize = factSize(value),
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

/** Smaller for a long word, such as a doctor's name, so that it is not broken in two. */
private fun factSize(value: String): TextUnit {
    val longest = value.split(' ', '\n').maxOf { it.length }
    return when {
        longest <= 10 -> 14.sp
        longest <= 12 -> 12.sp
        longest <= 14 -> 10.sp
        else -> 9.sp
    }
}

/** The shared KVRow with a lighter name, which reads better on a card. */
@Composable
private fun InfoRow(k: String, v: String, tone: Tone = Tone.NEUTRAL) {
    InfoRow(k) {
        Text(
            text = v,
            color = if (tone == Tone.NEUTRAL) RaginiColors.paper else tone.foreground,
            fontSize = 13.sp,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun InfoRow(k: String, value: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = k,
            color = RaginiColors.paperDim,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        value()
    }
}

// ── Money ───────────────────────────────────────────────────────────────────

@Composable
private fun FinancialCard(d: RecordDetail) {
    val charged = d.totalCharged ?: 0.0
    val discount = d.discount ?: 0.0
    val received = d.totalReceived ?: 0.0
    val balance = d.balance ?: 0.0
    val payable = charged - discount
    Card {
        Text(
            text = "FINANCIAL SUMMARY",
            style = RaginiText.label,
            modifier = Modifier.padding(bottom = Spacing.md),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = "${money(received)} received",
                color = RaginiColors.paper,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(text = "of ${money(payable)}", color = RaginiColors.paperDim, fontSize = 13.sp)
        }
        ReceivedBar(if (payable > 0) (received / payable).toFloat() else 1f)
        InfoRow(k = "Total charged", v = money(charged))
        if (discount > 0) {
            InfoRow(k = "Discount", v = "− ${money(discount)}", tone = Tone.WARN)
            InfoRow(k = "Payable", v = money(payable))
        }
        InfoRow(k = "Received", v = money(received))
        HorizontalDivider(
            modifier = Modifier.padding(vertical = Spacing.sm),
            thickness = 1.dp,
            color = RaginiColors.border,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Balance",
                color = RaginiColors.paper,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (balance > 0) money(balance) else "₹0 · settled",
                style = RaginiText.h1,
                color = if (balance > 0) RaginiColors.bad else RaginiColors.good,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** How much of the payable amount has come in. The figures are above it. */
@Composable
private fun ReceivedBar(fraction: Float) {
    Box(
        Modifier
            .padding(bottom = Spacing.sm)
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
            .background(RaginiColors.ink3),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(RaginiColors.mint, CircleShape),
        )
    }
}

// ── Tests ───────────────────────────────────────────────────────────────────

@Composable
private fun TestsCard(tests: List<TestLine>) {
    if (tests.isEmpty()) return
    Card {
        Text(text = "Tests · ${tests.size}".uppercase(), style = RaginiText.label)
        tests.forEachIndexed { index, test -> TestRow(index + 1, test) }
        if (tests.size > 1) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = Spacing.md),
                thickness = 1.dp,
                color = RaginiColors.border,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                val bold = RaginiText.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(text = "Total", style = bold, modifier = Modifier.weight(1f))
                Text(text = money(tests.sumOf { it.charge }), style = bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TestRow(number: Int, test: TestLine) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(
            modifier = Modifier.size(24.dp).background(RaginiColors.ink3, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                color = RaginiColors.paper2,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Column(Modifier.weight(1f).padding(top = 2.dp)) {
            Text(text = test.name, style = RaginiText.body.copy(fontSize = 15.sp))
            if (test.subItems.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    test.subItems.forEach { item ->
                        Text(
                            text = item,
                            color = RaginiColors.paperDim,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .background(RaginiColors.cardAlt, RoundedCornerShape(Radius.sm))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        Text(
            text = money(test.charge),
            style = RaginiText.body.copy(fontSize = 15.sp),
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

// ── Contact ─────────────────────────────────────────────────────────────────

@Composable
private fun ContactCard(id: Int, d: RecordDetail, record: LoadState<RecordDetail>) {
    var editing by remember { mutableStateOf(false) }
    Card {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "CONTACT", style = RaginiText.label, modifier = Modifier.weight(1f))
            if (!editing) {
                TextLink(text = "Edit", onClick = { editing = true })
            }
        }
        if (editing) {
            ContactForm(id, d, record, onClose = { editing = false })
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ContactRow(LineIconKind.PHONE, "Phone") { ContactValue(d.phoneNumber.orDash()) }
                ContactRow(LineIconKind.CHAT, "WhatsApp") {
                    if (d.whatsappFlag) {
                        Pill("Yes", RaginiColors.goodSoft, RaginiColors.good)
                    } else {
                        Pill("No", RaginiColors.cardAlt, RaginiColors.paperDim)
                    }
                }
                ContactRow(LineIconKind.CLOCK, "Report time") {
                    ContactValue(d.expectedReportTime.orDash())
                }
            }
        }
    }
}

/** An icon and a name, with [value] at the right. */
@Composable
private fun ContactRow(icon: LineIconKind, label: String, value: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(RaginiColors.cardAlt, RoundedCornerShape(Radius.sm)),
            contentAlignment = Alignment.Center,
        ) {
            LineIcon(icon, RaginiColors.accent)
        }
        Text(text = label, color = RaginiColors.paperDim, fontSize = 13.sp)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { value() }
    }
}

@Composable
private fun ContactValue(text: String) {
    Text(text = text, style = RaginiText.body, textAlign = TextAlign.End)
}

@Composable
private fun ContactForm(
    id: Int,
    d: RecordDetail,
    record: LoadState<RecordDetail>,
    onClose: () -> Unit,
) {
    val api = currentApi()
    val save = rememberAction()
    // What was on file when editing began; a reload does not undo typing.
    var phone by remember { mutableStateOf(d.phoneNumber.orEmpty()) }
    var time by remember { mutableStateOf(d.expectedReportTime.orEmpty()) }
    var whatsapp by remember { mutableStateOf(d.whatsappFlag) }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Field("Phone number") {
            TextInput(
                value = phone,
                onValueChange = { phone = it },
                placeholder = "+91 9876543210",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
        }
        Field("Expected report time") {
            TextInput(
                value = time,
                onValueChange = { time = it },
                placeholder = "e.g. 5:00 PM today",
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = whatsapp,
                    role = Role.Switch,
                    onValueChange = { whatsapp = it },
                ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Switch(
                checked = whatsapp,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(uncheckedThumbColor = RaginiColors.paperDim),
            )
            Text(text = "Send report via WhatsApp", style = RaginiText.body)
        }
        save.error?.let { ErrorBox(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PrimaryButton(
                text = "Save",
                onClick = {
                    save.run {
                        api.records.updateContact(
                            id,
                            ContactUpdate(
                                phoneNumber = contactChange(phone, d.phoneNumber),
                                whatsappFlag = whatsapp,
                                expectedReportTime = contactChange(time, d.expectedReportTime),
                            ),
                        )
                        record.refreshAndWait()
                        onClose()
                    }
                },
                busy = save.busy,
                modifier = Modifier.weight(1f),
            )
            GhostButton(
                text = "Cancel",
                onClick = onClose,
                enabled = !save.busy,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * The server leaves a field alone when it gets null, and clears it when it gets
 * "". So null only for a field that was empty and still is.
 */
private fun contactChange(text: String, old: String?): String? =
    text.trim().takeUnless { it.isEmpty() && old.isNullOrEmpty() }

// ── Booking bill ────────────────────────────────────────────────────────────

private val URL_SCHEME = Regex("^https?://")

@Composable
private fun BillCard(id: Int) {
    val api = currentApi()
    val context = LocalContext.current
    val print = rememberAction()
    val open = rememberAction()
    var printed by remember { mutableStateOf<String?>(null) }
    var pdf by remember { mutableStateOf<RecordPdf?>(null) }

    fun clearNotes() {
        printed = null
        print.clearError()
        open.clearError()
    }

    Card {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "BOOKING BILL", style = RaginiText.label, modifier = Modifier.weight(1f))
            Text(text = "Thermal receipt", style = RaginiText.mute)
        }
        ButtonPair {
            PrimaryButton(
                text = "Print on thermal printer",
                onClick = {
                    clearNotes()
                    print.run {
                        val printer = api.records.printBill(id).printer.replace(URL_SCHEME, "")
                        printed = "Sent to the thermal printer ($printer)."
                    }
                },
                busy = print.busy,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            GhostButton(
                text = "View / share bill",
                onClick = {
                    clearNotes()
                    open.run {
                        val bytes = api.records.billPdf(id)
                        pdf = storePdf(context, "Booking bill", "bill_$id.pdf", bytes)
                    }
                },
                busy = open.busy,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        ActionNotes(success = printed, print.error, open.error)
    }
    RecordPdfSheet(pdf, onClose = { pdf = null })
}

/** Two buttons side by side, as high as the higher one. Give each a weight. */
@Composable
private fun ButtonPair(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        content = content,
    )
}

/** How the actions on a card went. */
@Composable
private fun ActionNotes(success: String?, vararg errors: String?) {
    if (success != null) {
        Text(
            text = success,
            color = RaginiColors.good,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = Spacing.sm),
        )
    }
    errors.filterNotNull().forEach { ErrorBox(it, Modifier.padding(top = Spacing.sm)) }
}

// ── Report ──────────────────────────────────────────────────────────────────

/** Remembers the report printer that was used last on this phone. */
private class PrinterChoice(context: Context) {
    private val store = context.getSharedPreferences("records", Context.MODE_PRIVATE)

    fun load(): String? = store.getString(KEY, null)

    fun save(printer: String) = store.edit().putString(KEY, printer).apply()

    private companion object {
        const val KEY = "ragini.reportPrinter"
    }
}

@Composable
private fun ReportCard(id: Int, d: RecordDetail, record: LoadState<RecordDetail>) {
    Card {
        Text(
            text = "REPORT",
            style = RaginiText.label,
            modifier = Modifier.padding(bottom = Spacing.md),
        )
        ReportTracker(d)
        if (!d.reportReady) {
            Text(
                text = "Report not yet uploaded. Will appear here as soon as the lab " +
                    "generates it.",
                style = RaginiText.dim,
            )
            return@Card
        }
        InfoRow(k = "Status") {
            if (d.reportSent) {
                Badge(text = "Sent", tone = Tone.INFO, dot = true)
            } else {
                Badge(text = "Ready", tone = Tone.ACCENT, dot = true)
            }
        }
        InfoRow(k = "Uploaded", v = d.reportUploadedAt.orDash())
        if (d.reportSent) InfoRow(k = "Sent at", v = d.reportSentAt.orDash())

        SendReport(id, d, record)
        OpenAndPrintReport(id)
    }
}

private class ReportStep(val name: String, val done: Boolean, val time: String?)

/** How far the report has come: booked, ready, sent. */
@Composable
private fun ReportTracker(d: RecordDetail) {
    val now = rememberNow()
    val steps = listOf(
        ReportStep("Booked", done = true, time = d.createdAt),
        ReportStep("Report ready", done = d.reportReady || d.reportSent, time = d.reportUploadedAt),
        ReportStep("Sent", done = d.reportSent, time = d.reportSentAt),
    )
    Row(Modifier.fillMaxWidth().padding(bottom = Spacing.lg)) {
        steps.forEachIndexed { index, step ->
            Column(
                modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {
                    stateDescription = if (step.done) "Done" else "Not yet"
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StepMark(
                    done = step.done,
                    first = index == 0,
                    // Null after the last step. A line has the colour of where it leads.
                    nextDone = steps.getOrNull(index + 1)?.done,
                )
                Text(
                    text = step.name,
                    color = if (step.done) RaginiColors.paper else RaginiColors.paperDim,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp),
                )
                val time = relativeTime(step.time, now)
                if (step.done && time.isNotEmpty()) {
                    Text(
                        text = time,
                        style = RaginiText.mute,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
        }
    }
}

/** A step's circle, with its halves of the lines to the steps beside it. */
@Composable
private fun StepMark(done: Boolean, first: Boolean, nextDone: Boolean?) {
    Canvas(Modifier.fillMaxWidth().height(22.dp)) {
        val radius = 11.dp.toPx()
        val line = 2.dp.toPx()
        fun color(reached: Boolean) = if (reached) RaginiColors.mint else RaginiColors.border2

        if (!first) {
            drawLine(
                color = color(done),
                start = Offset(0f, center.y),
                end = Offset(center.x - radius, center.y),
                strokeWidth = line,
            )
        }
        if (nextDone != null) {
            drawLine(
                color = color(nextDone),
                start = Offset(center.x + radius, center.y),
                end = Offset(size.width, center.y),
                strokeWidth = line,
            )
        }
        if (done) {
            drawCircle(RaginiColors.mint, radius)
            fun at(x: Float, y: Float) = center + Offset(x.dp.toPx(), y.dp.toPx())
            val corner = at(-1.2f, 3.4f)
            drawLine(RaginiColors.onAccent, at(-4.6f, 0.2f), corner, line, StrokeCap.Round)
            drawLine(RaginiColors.onAccent, corner, at(4.8f, -3.4f), line, StrokeCap.Round)
        } else {
            drawCircle(color(false), radius - line / 2, style = Stroke(width = line))
        }
    }
}

/** "Send via WhatsApp", asking first when the patient still owes money. */
@Composable
private fun SendReport(id: Int, d: RecordDetail, record: LoadState<RecordDetail>) {
    val api = currentApi()
    val send = rememberAction()
    var confirmDues by remember { mutableStateOf(false) }
    val hasPhone = !d.phoneNumber.isNullOrBlank()

    fun sendReport(despiteDues: Boolean) = send.run {
        try {
            api.records.sendReport(id, confirmWithDues = despiteDues)
            record.refreshAndWait()
            confirmDues = false
        } catch (e: ApiException) {
            if (e.status != 409 || despiteDues) throw e
            // The record changed since it was loaded: either it has dues now,
            // so ask after all, or the report has already been sent.
            record.refreshAndWait()
            val latest = record.value
            val hasDues = latest != null && latest.reportReady && !latest.reportSent &&
                (latest.balance ?: 0.0) > 0
            if (!hasDues) throw e
            confirmDues = true
        }
    }

    if (!d.reportSent) {
        PrimaryButton(
            text = if (hasPhone) "Send via WhatsApp" else "Add contact to send",
            onClick = {
                if ((d.balance ?: 0.0) > 0) {
                    send.clearError()
                    confirmDues = true
                } else {
                    sendReport(despiteDues = false)
                }
            },
            enabled = hasPhone,
            busy = send.busy,
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
        )
    }
    ActionNotes(success = null, send.error)

    Modal(
        visible = confirmDues,
        onClose = { confirmDues = false },
        title = "Patient has outstanding dues",
    ) {
        NoticeBox("⚠ Confirm before sending")
        Text(text = d.patientName.orDash(), style = RaginiText.h2.copy(fontSize = 16.sp))
        Text(
            text = buildAnnotatedString {
                append("Outstanding balance of ")
                withStyle(
                    SpanStyle(color = RaginiColors.bad, fontWeight = FontWeight.SemiBold),
                ) { append(money(d.balance)) }
                append(". The report will be sent via WhatsApp to ")
                withStyle(
                    SpanStyle(color = RaginiColors.paper2, fontFamily = RaginiText.monoFamily),
                ) { append(d.phoneNumber.orEmpty()) }
                append(".")
            },
            style = RaginiText.dim,
        )
        send.error?.let { ErrorBox(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            GhostButton(
                text = "Cancel",
                onClick = { confirmDues = false },
                modifier = Modifier.weight(1f),
            )
            PrimaryButton(
                text = "Send anyway",
                onClick = { sendReport(despiteDues = true) },
                busy = send.busy,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Opens the branded report, or prints the plain one on one of the clinic's
 * printers.
 */
@Composable
private fun OpenAndPrintReport(id: Int) {
    val api = currentApi()
    val context = LocalContext.current
    val choice = remember(context) { PrinterChoice(context) }
    val printerList = rememberLoad("report-printers") { api.records.reportPrinters() }
    val printers = printerList.value?.printers.orEmpty()
    var saved by remember { mutableStateOf(choice.load()) }
    var choosing by remember { mutableStateOf(false) }
    val open = rememberAction()
    var pdf by remember { mutableStateOf<RecordPdf?>(null) }
    val print = rememberAction()
    var printed by remember { mutableStateOf<String?>(null) }

    fun select(printer: String) {
        saved = printer
        choice.save(printer)
    }

    if (printers.size > 1) {
        PrinterButton(
            printer = saved?.takeIf { it in printers } ?: printers.first(),
            onClick = { choosing = true },
        )
    }
    ButtonPair(Modifier.padding(top = Spacing.sm)) {
        GhostButton(
            text = "View / share branded report",
            onClick = {
                open.run {
                    val bytes = api.records.reportPdf(id)
                    pdf = storePdf(context, "Report", "report_$id.pdf", bytes)
                }
            },
            busy = open.busy,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        GhostButton(
            text = "Print report (no branding)",
            onClick = {
                printed = null
                print.run {
                    // The list may still be on its way, or have failed to load.
                    val available = printerList.value?.printers
                        ?: api.records.reportPrinters().printers
                    val target = saved?.takeIf { it in available }
                        ?: available.firstOrNull()
                        ?: throw IllegalStateException("No report printer configured on the server.")
                    val used = api.records.printReport(id, target).printer
                    select(target)
                    printed = "Sent to $used — printing without branding."
                }
            },
            busy = print.busy,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
    Text(
        text = "Prints the un-branded report on the clinic printer (letterhead paper).",
        style = RaginiText.dim.copy(fontSize = 11.sp),
        modifier = Modifier.padding(top = 4.dp),
    )
    ActionNotes(success = printed, open.error, print.error)
    RecordPdfSheet(pdf, onClose = { pdf = null })

    if (choosing) {
        RecordsSheet(
            title = "Report printer",
            onClose = { choosing = false },
            subtitle = "Choose where to print (no branding):",
        ) {
            printers.forEach { printer ->
                GhostButton(
                    text = printer,
                    onClick = {
                        select(printer)
                        choosing = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TextLink(
                text = "Cancel",
                onClick = { choosing = false },
                modifier = Modifier.align(Alignment.CenterHorizontally),
                color = RaginiColors.paperDim,
            )
        }
    }
}

/** Looks like a ghost button, with "Change" at the far end. */
@Composable
private fun PrinterButton(printer: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.sm)
    Row(
        modifier = Modifier
            .padding(top = Spacing.sm)
            .fillMaxWidth()
            .clip(shape)
            .background(RaginiColors.cardAlt)
            .border(Dp.Hairline, RaginiColors.border2, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Printer: $printer",
            style = RaginiText.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(text = "Change ▾", style = RaginiText.body, color = RaginiColors.paperMute)
    }
}

// ── Earlier versions ────────────────────────────────────────────────────────

@Composable
private fun HistoryCard(history: LoadState<List<RecordDetail>>) {
    val versions = history.value
    val error = history.error
    Card {
        when {
            versions == null && error != null ->
                ErrorBox("Could not load history: $error", onRetry = history::refresh)
            versions == null -> Text(text = "Loading history…", style = RaginiText.dim)
            versions.isEmpty() -> Text(
                text = "No prior versions — this record has never been updated.",
                style = RaginiText.dim,
            )
            else -> {
                Text(text = "VERSION HISTORY", style = RaginiText.label)
                val newestFirst = versions.sortedByDescending { it.version ?: 0 }
                Column(Modifier.padding(top = Spacing.md)) {
                    newestFirst.forEachIndexed { index, version ->
                        HistoryRow(
                            v = version,
                            first = index == 0,
                            last = index == newestFirst.lastIndex,
                        )
                    }
                }
            }
        }
    }
}

/** One version on the timeline that runs down the left. */
@Composable
private fun HistoryRow(v: RecordDetail, first: Boolean, last: Boolean) {
    val balance = v.balance ?: 0.0
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val radius = 5.dp.toPx()
                val dot = Offset(radius, 8.dp.toPx())
                val line = 2.dp.toPx()
                if (!first) {
                    val end = dot - Offset(0f, radius)
                    drawLine(RaginiColors.border2, Offset(dot.x, 0f), end, line)
                }
                if (!last) {
                    val end = Offset(dot.x, size.height)
                    drawLine(RaginiColors.border2, dot + Offset(0f, radius), end, line)
                }
                drawCircle(RaginiColors.accent, radius, dot)
            }
            .padding(start = 22.dp, bottom = if (last) 0.dp else Spacing.lg),
    ) {
        Text(
            text = "v${v.version ?: 0} · superseded ${v.recordedAt.orDash()}",
            style = RaginiText.mute,
        )
        Text(
            text = buildAnnotatedString {
                append("charged ${money(v.totalCharged)} · balance ")
                withStyle(
                    SpanStyle(color = if (balance > 0) RaginiColors.bad else RaginiColors.good),
                ) { append(money(balance)) }
            },
            style = RaginiText.body.copy(fontSize = 13.sp),
            modifier = Modifier.padding(top = 2.dp),
        )
        if (!v.paidStatus.isNullOrBlank()) {
            Text(text = v.paidStatus.orEmpty(), style = RaginiText.mute)
        }
    }
}
