package ragini.mobile.ui.records

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.core.ApiException
import ragini.core.ContactUpdate
import ragini.core.RecordDetail
import ragini.core.TestLine
import ragini.mobile.components.Avatar
import ragini.mobile.components.Badge
import ragini.mobile.components.Card
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.Field
import ragini.mobile.components.GhostButton
import ragini.mobile.components.KVRow
import ragini.mobile.components.LoadingRow
import ragini.mobile.components.Modal
import ragini.mobile.components.NoticeBox
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.Screen
import ragini.mobile.components.TextInput
import ragini.mobile.components.TextLink
import ragini.mobile.components.Tone
import ragini.mobile.currentApi
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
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
            PatientCard(d)
            TestsCard(d.tests)
            FinancialCard(d)
            ContactCard(id, d, record)
            BillCard(id)
            ReportCard(id, d, record)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PatientCard(d: RecordDetail) {
    val balance = d.balance ?: 0.0
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name = d.patientName, size = 48.dp)
            Column(Modifier.weight(1f).padding(start = Spacing.md)) {
                Text(
                    text = d.patientName.orDash(),
                    style = RaginiText.h1.copy(fontSize = 20.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(fontFamily = RaginiText.monoFamily)) {
                            append(d.patientId.orDash())
                        }
                        append("  ·  ${d.date.orDash()}  ·  Sl# ${d.serialNo.orDash()}")
                    },
                    style = RaginiText.mute,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        FlowRow(
            modifier = Modifier.padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Badge(
                text = if (balance == 0.0) "Paid" else "Due ${money(balance)}",
                tone = if (balance == 0.0) Tone.GOOD else Tone.BAD,
                dot = true,
            )
            when {
                d.reportSent -> Badge(text = "Report Sent", tone = Tone.INFO, dot = true)
                d.reportReady -> Badge(text = "Report Ready", tone = Tone.ACCENT, dot = true)
                else -> Badge(text = "Report Pending", dot = true)
            }
            if (d.whatsappFlag) Badge(text = "via WhatsApp", tone = Tone.GHOST)
        }
        HorizontalDivider(
            modifier = Modifier.padding(vertical = Spacing.md),
            thickness = 1.dp,
            color = RaginiColors.border,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            Fact("Age · Sex", "${d.age.orDash()} · ${d.sex.orDash()}", Modifier.weight(1f))
            Fact("Ref. doctor", d.refDoctor.orDash(), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(text = label.uppercase(), style = RaginiText.label)
        Text(
            text = value,
            color = RaginiColors.paper,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

// ── Tests ───────────────────────────────────────────────────────────────────

@Composable
private fun TestsCard(tests: List<TestLine>) {
    if (tests.isEmpty()) return
    Card {
        Text(text = "Tests · ${tests.size}".uppercase(), style = RaginiText.label)
        tests.forEach { test ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(text = test.name, style = RaginiText.body)
                    if (test.subItems.isNotEmpty()) {
                        Text(
                            text = test.subItems.joinToString("  ·  "),
                            style = RaginiText.mute,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                Text(text = money(test.charge), style = RaginiText.body)
            }
        }
    }
}

// ── Money ───────────────────────────────────────────────────────────────────

@Composable
private fun FinancialCard(d: RecordDetail) {
    val charged = d.totalCharged ?: 0.0
    val discount = d.discount ?: 0.0
    val balance = d.balance ?: 0.0
    Card {
        Text(
            text = "FINANCIAL SUMMARY",
            style = RaginiText.label,
            modifier = Modifier.padding(bottom = Spacing.md),
        )
        KVRow(k = "Total charged", v = money(charged))
        if (discount > 0) {
            KVRow(k = "Discount", v = "− ${money(discount)}", tone = Tone.WARN)
            KVRow(k = "Payable", v = money(charged - discount))
        }
        KVRow(k = "Received", v = money(d.totalReceived))
        KVRow(
            k = "Balance",
            v = money(balance),
            total = true,
            tone = if (balance > 0) Tone.BAD else Tone.GOOD,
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
                TextLink(
                    text = "Edit",
                    onClick = { editing = true },
                    color = RaginiColors.accent2,
                )
            }
        }
        if (editing) {
            ContactForm(id, d, record, onClose = { editing = false })
        } else {
            KVRow(k = "Phone", v = d.phoneNumber.orDash())
            KVRow(k = "WhatsApp", v = if (d.whatsappFlag) "Yes" else "No")
            KVRow(k = "Report time", v = d.expectedReportTime.orDash())
        }
    }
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
            GhostButton(text = "Cancel", onClick = onClose, enabled = !save.busy)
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
            modifier = Modifier.fillMaxWidth(),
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
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
        )
        ActionNotes(success = printed, print.error, open.error)
    }
    RecordPdfSheet(pdf, onClose = { pdf = null })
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
        if (!d.reportReady) {
            Text(
                text = "Report not yet uploaded. Will appear here as soon as the lab " +
                    "generates it.",
                style = RaginiText.dim,
            )
            return@Card
        }
        KVRow(k = "Status") {
            if (d.reportSent) {
                Badge(text = "Sent", tone = Tone.INFO, dot = true)
            } else {
                Badge(text = "Ready", tone = Tone.ACCENT, dot = true)
            }
        }
        KVRow(k = "Uploaded", v = d.reportUploadedAt.orDash())
        if (d.reportSent) KVRow(k = "Sent at", v = d.reportSentAt.orDash())

        SendReport(id, d, record)
        OpenReport(id)
        PrintReport(id)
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

@Composable
private fun OpenReport(id: Int) {
    val api = currentApi()
    val context = LocalContext.current
    val open = rememberAction()
    var pdf by remember { mutableStateOf<RecordPdf?>(null) }

    GhostButton(
        text = "View / share branded report",
        onClick = {
            open.run {
                val bytes = api.records.reportPdf(id)
                pdf = storePdf(context, "Report", "report_$id.pdf", bytes)
            }
        },
        busy = open.busy,
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
    )
    ActionNotes(success = null, open.error)
    RecordPdfSheet(pdf, onClose = { pdf = null })
}

/** Prints the plain report on one of the clinic's printers. */
@Composable
private fun PrintReport(id: Int) {
    val api = currentApi()
    val context = LocalContext.current
    val choice = remember(context) { PrinterChoice(context) }
    val printerList = rememberLoad("report-printers") { api.records.reportPrinters() }
    val printers = printerList.value?.printers.orEmpty()
    var saved by remember { mutableStateOf(choice.load()) }
    var choosing by remember { mutableStateOf(false) }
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
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
    )
    Text(
        text = "Prints the un-branded report on the clinic printer (letterhead paper).",
        style = RaginiText.dim.copy(fontSize = 11.sp),
        modifier = Modifier.padding(top = 4.dp),
    )
    ActionNotes(success = printed, print.error)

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
                versions.sortedByDescending { it.version ?: 0 }.forEach { HistoryRow(it) }
            }
        }
    }
}

@Composable
private fun HistoryRow(v: RecordDetail) {
    val balance = v.balance ?: 0.0
    Row(
        modifier = Modifier.padding(top = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(9.dp)
                .border(2.dp, RaginiColors.accent, CircleShape),
        )
        Column(Modifier.weight(1f)) {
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
}
