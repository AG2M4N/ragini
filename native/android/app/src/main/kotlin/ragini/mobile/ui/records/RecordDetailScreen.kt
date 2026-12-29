package ragini.mobile.ui.records

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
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
import ragini.core.RecordSummary
import ragini.core.TestLine
import ragini.core.relativeTime
import ragini.mobile.LocalAppState
import ragini.mobile.Snapshots
import ragini.mobile.components.AnimatedRows
import ragini.mobile.components.BoneText
import ragini.mobile.components.Card
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.Field
import ragini.mobile.components.GhostButton
import ragini.mobile.components.LineIcon
import ragini.mobile.components.LineIconKind
import ragini.mobile.components.Loaded
import ragini.mobile.components.Modal
import ragini.mobile.components.Morph
import ragini.mobile.components.NoticeBox
import ragini.mobile.components.Pill
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.ReportBadge
import ragini.mobile.components.Reveal
import ragini.mobile.components.RevealError
import ragini.mobile.components.RevealValue
import ragini.mobile.components.RollingText
import ragini.mobile.components.Screen
import ragini.mobile.components.Skeleton
import ragini.mobile.components.SuccessNote
import ragini.mobile.components.Swap
import ragini.mobile.components.TextInput
import ragini.mobile.components.TextLink
import ragini.mobile.components.Tone
import ragini.mobile.components.entrance
import ragini.mobile.components.gridBlock
import ragini.mobile.components.growsWhenSeen
import ragini.mobile.components.pressEffect
import ragini.mobile.components.pressable
import ragini.mobile.components.rememberGrowth
import ragini.mobile.components.rememberLast
import ragini.mobile.currentApi
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.theme.Motion
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.LoadState
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad
import ragini.mobile.ui.common.rememberNow

/**
 * One booking: patient, tests, money, contact, bill, report, earlier versions,
 * and the password-protected edit and delete.
 *
 * The top is there at once, from the row that was tapped. What changes the
 * record waits for a copy that arrived during this visit: working from an older
 * one could undo what someone else has entered since.
 */
@Composable
fun RecordDetailScreen(id: Int) {
    val api = currentApi()
    val navigator = LocalNavigator.current
    val snapshots = LocalAppState.current.snapshots
    val row = remember(id) { snapshots.row(id) }
    val record = rememberLoad(Snapshots.recordKey(id)) { api.records.detail(id) }
    val history = rememberLoad("history/$id") { api.records.history(id) }
    val detail = record.value

    // A page opened before shows what it showed then, unless the row that was
    // tapped just now knows better.
    val facts = when {
        detail == null -> row?.let { HeroFacts(it.value, detail = null) }
        !record.fresh && row != null && row.fetchedAt > record.fetchedAt ->
            HeroFacts(row.value, detail)
        else -> HeroFacts(detail)
    }

    Screen(
        refreshing = record.refreshing || history.refreshing,
        onRefresh = {
            record.refresh()
            history.refresh()
        },
    ) {
        Column(Modifier.padding(top = Spacing.sm).entrance(0)) {
            // Also above an old copy, which must not pass for a record that can
            // no longer be opened.
            RevealError(
                message = record.errorUnlessFresh?.let { "Could not load record: $it" },
                modifier = Modifier.padding(bottom = Spacing.md),
                onRetry = record::refresh,
            )
            if (facts != null || record.loading) PatientHero(facts)
        }
        if (detail != null || record.loading) {
            Loaded(detail, skeleton = { DetailSkeleton() }) { d ->
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    FinancialCard(d, Modifier.entrance(1))
                    TestsCard(d.tests, Modifier.entrance(2))
                    ContactCard(id, d, record, Modifier.entrance(3))
                    ReportCard(id, d, record, Modifier.entrance(4))
                    BillCard(id, Modifier.entrance(5))
                    HistoryCard(history, Modifier.entrance(6))
                    ManageRecordCard(
                        id = id,
                        d = d,
                        enabled = record.fresh,
                        onChanged = {
                            history.refresh()
                            record.refreshAndWait()
                        },
                        onDeleted = {
                            snapshots.forget(Snapshots.recordKey(id))
                            navigator.back()
                        },
                        modifier = Modifier.entrance(7),
                    )
                }
            }
        }
    }
}

/** Stands in for the cards below the top until the record is there. */
@Composable
private fun DetailSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        listOf("FINANCIAL SUMMARY" to 4, "TESTS" to 3, "CONTACT" to 3, "REPORT" to 2)
            .forEach { (title, lines) ->
                Card {
                    Text(text = title, style = RaginiText.label)
                    repeat(lines) { index ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BoneText(if (index % 2 == 0) 120.dp else 90.dp, RaginiText.body)
                            BoneText(if (index % 2 == 0) 64.dp else 80.dp, RaginiText.body)
                        }
                    }
                }
            }
    }
}

// ── Patient ─────────────────────────────────────────────────────────────────

private fun white(alpha: Float): Color = RaginiColors.paper.copy(alpha = alpha)

/** What the top of the page says. */
private data class HeroFacts(
    val name: String?,
    val patientId: String?,
    val serialNo: String?,
    val date: String?,
    val balance: Double,
    val reportReady: Boolean,
    val reportSent: Boolean,
    /** Null while it is not known: a row in a list does not have it. */
    val person: Person?,
) {
    data class Person(val age: String?, val sex: String?, val refDoctor: String?) {
        constructor(d: RecordDetail) : this(d.age, d.sex, d.refDoctor)
    }

    constructor(d: RecordDetail) : this(
        name = d.patientName,
        patientId = d.patientId,
        serialNo = d.serialNo,
        date = d.date,
        balance = d.balance ?: 0.0,
        reportReady = d.reportReady,
        reportSent = d.reportSent,
        person = Person(d),
    )

    constructor(row: RecordSummary, detail: RecordDetail?) : this(
        name = row.patientName,
        patientId = row.patientId,
        serialNo = row.serialNo,
        date = row.date,
        balance = row.balance,
        reportReady = row.reportReady,
        reportSent = row.reportSent,
        person = detail?.let { Person(it) },
    )
}

/** @param facts null while nothing is known. */
@Composable
private fun PatientHero(facts: HeroFacts?) {
    Box(Modifier.fillMaxWidth().gridBlock(RaginiColors.indigo).padding(18.dp)) {
        Loaded(facts, skeleton = { HeroSkeleton() }) { HeroText(it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroText(facts: HeroFacts) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Pill("Sl# ${facts.serialNo.orDash()}", RaginiColors.accent, RaginiColors.onAccent)
            Text(
                text = facts.date.orDash(),
                color = white(0.8f),
                fontSize = 13.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = facts.name.orDash(),
            style = RaginiText.h1.copy(lineHeight = 32.sp),
            modifier = Modifier.padding(top = Spacing.md),
        )
        Text(
            text = facts.patientId.orDash(),
            style = RaginiText.mono,
            color = white(0.7f),
            modifier = Modifier.padding(top = 2.dp),
        )
        FactRow(facts.person)
        FlowRow(
            modifier = Modifier.padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Swap(facts.balance) { balance ->
                if (balance > 0) {
                    Pill("Due ${money(balance)}", RaginiColors.rose, RaginiColors.onAccent)
                } else {
                    Pill("Paid", RaginiColors.mint, RaginiColors.onAccent)
                }
            }
            Swap(facts.reportSent to facts.reportReady) { (sent, ready) ->
                when {
                    sent -> Pill("Report sent", RaginiColors.mint, RaginiColors.onAccent)
                    ready -> Pill("Report ready", RaginiColors.accent, RaginiColors.onAccent)
                    else -> Pill("Report pending", white(0.2f), RaginiColors.paper)
                }
            }
        }
    }
}

@Composable
private fun HeroSkeleton() {
    Column {
        HeroBone(84.dp, RaginiText.body)
        HeroBone(190.dp, RaginiText.h1, Modifier.padding(top = Spacing.md))
        HeroBone(110.dp, RaginiText.mono, Modifier.padding(top = 2.dp))
        FactRow(null)
        HeroBone(150.dp, RaginiText.body, Modifier.padding(top = Spacing.md))
    }
}

@Composable
private fun HeroBone(width: Dp, style: TextStyle, modifier: Modifier = Modifier) =
    BoneText(width, style, modifier, color = white(0.12f), light = white(0.22f))

/** @param person null while it is not known. */
@Composable
private fun FactRow(person: HeroFacts.Person?) {
    Row(
        modifier = Modifier
            .padding(top = Spacing.lg)
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        val tile = Modifier.weight(1f).fillMaxHeight()
        Fact("Age", person?.let { it.age.orDash() }, tile)
        Fact("Sex", person?.let { it.sex.orDash() }, tile)
        Fact("Ref. doctor", person?.let { it.refDoctor.orDash() }, tile)
    }
}

@Composable
private fun Fact(label: String, value: String?, modifier: Modifier = Modifier) {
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
        Loaded(
            value = value,
            skeleton = { HeroBone(40.dp, RaginiText.body) },
            modifier = Modifier.padding(top = 3.dp),
        ) {
            Text(text = it, color = RaginiColors.paper, fontSize = factSize(it))
        }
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

/** For an amount, which counts to its new value when it changes. */
@Composable
private fun MoneyRow(k: String, amount: Double) = InfoRow(k) {
    RollingText(value = amount, format = ::money, color = RaginiColors.paper, fontSize = 13.sp)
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
private fun FinancialCard(d: RecordDetail, modifier: Modifier = Modifier) {
    val charged = d.totalCharged ?: 0.0
    val discount = d.discount ?: 0.0
    val received = d.totalReceived ?: 0.0
    val balance = d.balance ?: 0.0
    val payable = charged - discount
    Card(modifier) {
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
        MoneyRow("Total charged", charged)
        Reveal(discount > 0) {
            Column {
                InfoRow(k = "Discount", v = "− ${money(discount)}", tone = Tone.WARN)
                MoneyRow("Payable", payable)
            }
        }
        MoneyRow("Received", received)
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
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Swap(balance > 0) { owed ->
                    if (owed) {
                        RollingText(
                            value = balance,
                            format = ::money,
                            style = RaginiText.figure(22.sp),
                            color = RaginiColors.bad,
                        )
                    } else {
                        Text(
                            text = "Settled",
                            style = RaginiText.figure(22.sp),
                            color = RaginiColors.good,
                        )
                    }
                }
            }
        }
    }
}

/** How much of the payable amount has come in. The figures are above it. */
@Composable
private fun ReceivedBar(fraction: Float) {
    val growth = rememberGrowth()
    val filled = animateFloatAsState(fraction.coerceIn(0f, 1f), Motion.glide, label = "received")
    Box(
        Modifier
            .padding(bottom = Spacing.sm)
            .fillMaxWidth()
            .height(10.dp)
            .clip(CircleShape)
            .background(RaginiColors.ink3)
            .growsWhenSeen(growth)
            .drawBehind {
                drawRoundRect(
                    color = RaginiColors.mint,
                    size = Size(size.width * filled.value * growth.part(), size.height),
                    cornerRadius = CornerRadius(size.height / 2),
                )
            },
    )
}

// ── Tests ───────────────────────────────────────────────────────────────────

@Composable
private fun TestsCard(tests: List<TestLine>, modifier: Modifier = Modifier) {
    if (tests.isEmpty()) return
    Card(modifier) {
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
                RollingText(value = tests.sumOf { it.charge }, format = ::money, style = bold)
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
private fun ContactCard(
    id: Int,
    d: RecordDetail,
    record: LoadState<RecordDetail>,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<String?>(null) }
    Card(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "CONTACT", style = RaginiText.label, modifier = Modifier.weight(1f))
            Swap(editing) { open ->
                if (!open) {
                    TextLink(
                        text = "Edit",
                        onClick = {
                            saved = null
                            editing = true
                        },
                        enabled = record.fresh,
                    )
                }
            }
        }
        Morph(editing) { open ->
            if (open) {
                ContactForm(
                    id = id,
                    d = d,
                    record = record,
                    onSaved = { saved = "Saved." },
                    onClose = { editing = false },
                )
            } else {
                Contact(d)
            }
        }
        ActionNotes(success = saved)
    }
}

@Composable
private fun Contact(d: RecordDetail) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ContactRow(LineIconKind.PHONE, "Phone") { ContactValue(d.phoneNumber.orDash()) }
        ContactRow(LineIconKind.CHAT, "WhatsApp") {
            Swap(d.whatsappFlag) { on ->
                if (on) {
                    Pill("Yes", RaginiColors.goodSoft, RaginiColors.good)
                } else {
                    Pill("No", RaginiColors.cardAlt, RaginiColors.paperDim)
                }
            }
        }
        ContactRow(LineIconKind.CLOCK, "Report time") {
            ContactValue(d.expectedReportTime.orDash())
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
    onSaved: () -> Unit,
    onClose: () -> Unit,
) {
    val api = currentApi()
    val save = rememberAction()
    val toggle = remember { MutableInteractionSource() }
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
                .pressEffect(toggle, Motion.PRESSED_ROW_SCALE)
                .toggleable(
                    value = whatsapp,
                    interactionSource = toggle,
                    indication = LocalIndication.current,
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
        RevealError(save.error)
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
                        onSaved()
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
private fun BillCard(id: Int, modifier: Modifier = Modifier) {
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

    Card(modifier) {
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
    val space = Modifier.padding(top = Spacing.sm)
    RevealValue(success) { SuccessNote(it, space) }
    errors.forEach { RevealError(it, space) }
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
private fun ReportCard(
    id: Int,
    d: RecordDetail,
    record: LoadState<RecordDetail>,
    modifier: Modifier = Modifier,
) {
    Card(modifier) {
        Text(
            text = "REPORT",
            style = RaginiText.label,
            modifier = Modifier.padding(bottom = Spacing.md),
        )
        ReportTracker(d)
        Morph(d.reportReady) { ready ->
            if (ready) {
                Column {
                    InfoRow(k = "Status") { ReportBadge(sent = d.reportSent, ready = true) }
                    InfoRow(k = "Uploaded", v = d.reportUploadedAt.orDash())
                    Reveal(d.reportSent) { InfoRow(k = "Sent at", v = d.reportSentAt.orDash()) }
                    SendReport(id, d, record)
                    OpenAndPrintReport(id)
                }
            } else {
                Text(
                    text = "Report not yet uploaded. Will appear here as soon as the lab " +
                        "generates it.",
                    style = RaginiText.dim,
                )
            }
        }
    }
}

private class ReportStep(val name: String, val done: Boolean, val time: String?)

/** How far the report has come: booked, ready, sent. */
@Composable
private fun ReportTracker(d: RecordDetail) {
    val now = rememberNow()
    val growth = rememberGrowth()
    val steps = listOf(
        ReportStep("Booked", done = true, time = d.createdAt),
        ReportStep("Report ready", done = d.reportReady || d.reportSent, time = d.reportUploadedAt),
        ReportStep("Sent", done = d.reportSent, time = d.reportSentAt),
    )
    // Steps are filled one after the other, also when one is added later.
    val filled = animateFloatAsState(
        targetValue = steps.count { it.done }.toFloat(),
        animationSpec = Motion.glide,
        label = "steps",
    )
    Row(Modifier.fillMaxWidth().padding(bottom = Spacing.lg).growsWhenSeen(growth)) {
        steps.forEachIndexed { index, step ->
            Column(
                modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {
                    stateDescription = if (step.done) "Done" else "Not yet"
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                StepMark(
                    index = index,
                    last = index == steps.lastIndex,
                    filled = { filled.value * growth.part() },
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

/**
 * A step's circle, with its halves of the lines to the steps beside it.
 *
 * @param filled how many steps are, counted from the left and with the part of
 *   the one that is just being filled. Read while drawing.
 */
@Composable
private fun StepMark(index: Int, last: Boolean, filled: () -> Float) {
    Canvas(Modifier.fillMaxWidth().height(22.dp)) {
        val radius = 11.dp.toPx()
        val line = 2.dp.toPx()
        // The way to a step is its line, in two halves, and then its circle.
        fun share(step: Int, from: Float, to: Float) =
            ((filled() - step - from) / (to - from)).coerceIn(0f, 1f)

        fun drawHalf(start: Float, end: Float, share: Float) {
            val from = Offset(start, center.y)
            drawLine(RaginiColors.border2, from, Offset(end, center.y), line)
            if (share > 0f) {
                val reached = Offset(start + (end - start) * share, center.y)
                drawLine(RaginiColors.mint, from, reached, line)
            }
        }
        if (index > 0) drawHalf(0f, center.x - radius, share(index, 0.25f, 0.5f))
        if (!last) drawHalf(center.x + radius, size.width, share(index + 1, 0f, 0.25f))

        drawCircle(RaginiColors.border2, radius - line / 2, style = Stroke(width = line))
        val done = share(index, if (index == 0) 0f else 0.5f, 1f)
        if (done > 0f) {
            scale(done) {
                drawCircle(RaginiColors.mint, radius)
                fun at(x: Float, y: Float) = center + Offset(x.dp.toPx(), y.dp.toPx())
                val corner = at(-1.2f, 3.4f)
                drawLine(RaginiColors.onAccent, at(-4.6f, 0.2f), corner, line, StrokeCap.Round)
                drawLine(RaginiColors.onAccent, corner, at(4.8f, -3.4f), line, StrokeCap.Round)
            }
        }
    }
}

/** "Send via WhatsApp", asking first when the patient still owes money. */
@Composable
private fun SendReport(id: Int, d: RecordDetail, record: LoadState<RecordDetail>) {
    val api = currentApi()
    val send = rememberAction()
    var confirmDues by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf<String?>(null) }
    val hasPhone = !d.phoneNumber.isNullOrBlank()

    fun sendReport(despiteDues: Boolean) = send.run {
        try {
            api.records.sendReport(id, confirmWithDues = despiteDues)
            record.refreshAndWait()
            confirmDues = false
            sent = "Sent via WhatsApp."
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

    Reveal(!d.reportSent) {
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
    ActionNotes(success = sent, send.error)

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
        RevealError(send.error)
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

    RecordsSheet(
        visible = choosing,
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

/** Looks like a ghost button, with "Change" at the far end. */
@Composable
private fun PrinterButton(printer: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Radius.sm)
    Row(
        modifier = Modifier
            .padding(top = Spacing.sm)
            .fillMaxWidth()
            .pressable(onClick, shape, role = Role.Button)
            .background(RaginiColors.cardAlt)
            .border(Dp.Hairline, RaginiColors.border2, shape)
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
private fun HistoryCard(history: LoadState<List<RecordDetail>>, modifier: Modifier = Modifier) {
    val versions = history.value
    val state = when {
        versions == null && history.error != null -> HistoryState.FAILED
        versions == null -> HistoryState.LOADING
        versions.isEmpty() -> HistoryState.NONE
        else -> HistoryState.SOME
    }
    Card(modifier) {
        Morph(state) { shown ->
            when (shown) {
                HistoryState.LOADING -> Skeleton {
                    Column {
                        BoneText(120.dp, RaginiText.label)
                        BoneText(200.dp, RaginiText.body, Modifier.padding(top = Spacing.md))
                    }
                }
                HistoryState.FAILED -> ErrorBox(
                    "Could not load history: ${rememberLast(history.error).orEmpty()}",
                    onRetry = history::refresh,
                )
                HistoryState.NONE -> Text(
                    text = "No prior versions — this record has never been updated.",
                    style = RaginiText.dim,
                )
                HistoryState.SOME -> Column {
                    Text(text = "VERSION HISTORY", style = RaginiText.label)
                    val newestFirst = versions.orEmpty().sortedByDescending { it.version ?: 0 }
                    AnimatedRows(
                        items = newestFirst,
                        // Together they are different for every version.
                        keyOf = { "${it.version}/${it.recordedAt}" },
                        modifier = Modifier.padding(top = Spacing.md),
                    ) { index, version ->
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

private enum class HistoryState { LOADING, FAILED, NONE, SOME }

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
