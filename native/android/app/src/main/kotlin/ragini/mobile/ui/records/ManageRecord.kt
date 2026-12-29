package ragini.mobile.ui.records

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.core.RecordDetail
import ragini.core.RecordEdit
import ragini.core.TestLine
import ragini.mobile.components.AnimatedRows
import ragini.mobile.components.Card
import ragini.mobile.components.DangerButton
import ragini.mobile.components.Field
import ragini.mobile.components.GhostButton
import ragini.mobile.components.Modal
import ragini.mobile.components.PasswordInput
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.RevealError
import ragini.mobile.components.RevealValue
import ragini.mobile.components.SuccessNote
import ragini.mobile.components.TextInput
import ragini.mobile.components.pressable
import ragini.mobile.currentApi
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.ActionState
import ragini.mobile.ui.common.rememberAction

private enum class ManageMode { EDIT, DELETE }

/**
 * Edit and delete. Shown to staff too: what protects these is an owner's
 * password, which the server checks.
 *
 * @param enabled false while [d] may be out of date.
 * @param onChanged reloads the record; the form stays busy until it returns.
 */
@Composable
internal fun ManageRecordCard(
    id: Int,
    d: RecordDetail,
    enabled: Boolean,
    onChanged: suspend () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val api = currentApi()
    var mode by remember { mutableStateOf<ManageMode?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    val action = rememberAction()
    // Leaving halfway would hide whether the change was made.
    val close = { if (!action.busy) mode = null }

    fun open(which: ManageMode) {
        action.clearError()
        saved = null
        mode = which
    }

    Card(modifier) {
        Text(text = "MANAGE RECORD", style = RaginiText.label)
        Text(
            text = "Editing or deleting requires the owner’s password.",
            style = RaginiText.mute,
            modifier = Modifier.padding(top = 4.dp, bottom = Spacing.md),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            GhostButton(
                text = "Edit details",
                onClick = { open(ManageMode.EDIT) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            DangerButton(
                text = "Delete",
                onClick = { open(ManageMode.DELETE) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
        }
        RevealValue(saved) { SuccessNote(it, Modifier.padding(top = Spacing.sm)) }
    }

    Modal(
        visible = mode == ManageMode.EDIT,
        onClose = close,
        title = "Edit record",
        subtitle = "Total = sum of test costs; balance recomputes automatically.",
    ) {
        EditForm(
            d = d,
            action = action,
            onCancel = close,
            onSave = { edit ->
                action.run {
                    api.records.editRecord(id, edit)
                    onChanged()
                    mode = null
                    saved = "Saved."
                }
            },
        )
    }
    Modal(
        visible = mode == ManageMode.DELETE,
        onClose = close,
        title = "Delete record",
        subtitle = "This permanently removes the record.",
    ) {
        DeleteForm(
            d = d,
            action = action,
            onCancel = close,
            onDelete = { password ->
                action.run {
                    api.records.deleteRecord(id, password)
                    mode = null
                    onDeleted()
                }
            },
        )
    }
}

// ── Edit ────────────────────────────────────────────────────────────────────

private class TestRow(name: String = "", charge: String = "0", subItems: String = "") {
    var name by mutableStateOf(name)
    var charge by mutableStateOf(charge)
    var subItems by mutableStateOf(subItems)
}

private val PLAIN_TEXT = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
)
private val AMOUNT = KeyboardOptions(keyboardType = KeyboardType.Decimal)

/** What is typed in an amount field; 0 when it is not a number. */
private fun amount(text: String): Double =
    text.replace(",", "").trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0

/** 1200.0 → "1200", 12.5 → "12.5" */
private fun plain(value: Double?): String {
    val number = value ?: 0.0
    return if (number % 1.0 == 0.0) number.toLong().toString() else number.toString()
}

@Composable
private fun EditForm(
    d: RecordDetail,
    action: ActionState,
    onCancel: () -> Unit,
    onSave: (RecordEdit) -> Unit,
) {
    var name by remember { mutableStateOf(d.patientName.orEmpty()) }
    var doctor by remember { mutableStateOf(d.refDoctor.orEmpty()) }
    var age by remember { mutableStateOf(d.age.orEmpty()) }
    var sex by remember { mutableStateOf(d.sex.orEmpty()) }
    var date by remember { mutableStateOf(d.date.orEmpty()) }
    var serial by remember { mutableStateOf(d.serialNo.orEmpty()) }
    var discount by remember { mutableStateOf(plain(d.discount)) }
    var received by remember { mutableStateOf(plain(d.totalReceived)) }
    val tests = remember {
        d.tests
            .map { TestRow(it.name, plain(it.charge), it.subItems.joinToString(", ")) }
            .toMutableStateList()
    }
    var password by remember { mutableStateOf("") }

    val charged = tests.sumOf { amount(it.charge) }
    val balance = (charged - amount(discount) - amount(received)).coerceAtLeast(0.0)

    TextField("Patient name", name, { name = it })
    TextField("Ref. doctor", doctor, { doctor = it })
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        TextField("Age", age, { age = it }, Modifier.weight(1f))
        TextField("Sex", sex, { sex = it }, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        TextField("Date", date, { date = it }, Modifier.weight(1f))
        TextField("Serial no", serial, { serial = it }, Modifier.weight(1f))
    }

    Text(text = "TESTS & CHARGES", style = RaginiText.label)
    AnimatedRows(tests.toList(), keyOf = { it }, spacing = Spacing.md) { _, test ->
        TestEditor(test, onRemove = { tests.remove(test) })
    }
    GhostButton(
        text = "+ Add test",
        onClick = { tests.add(TestRow()) },
        modifier = Modifier.fillMaxWidth(),
    )

    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        TextField("Discount", discount, { discount = it }, Modifier.weight(1f), AMOUNT)
        TextField("Received", received, { received = it }, Modifier.weight(1f), AMOUNT)
    }
    Text(
        text = buildAnnotatedString {
            append("Total ${money(charged)}   ·   Balance ")
            withStyle(
                SpanStyle(color = if (balance > 0) RaginiColors.bad else RaginiColors.good),
            ) { append(money(balance)) }
        },
        style = RaginiText.mute,
    )

    HorizontalDivider(thickness = 1.dp, color = RaginiColors.border)
    OwnerPassword(password, { password = it }, placeholder = "Required to save", action)
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        GhostButton(
            text = "Cancel",
            onClick = onCancel,
            enabled = !action.busy,
            modifier = Modifier.weight(1f),
        )
        PrimaryButton(
            text = "Save",
            onClick = {
                onSave(
                    RecordEdit(
                        ownerPassword = password,
                        patientName = name,
                        age = age,
                        sex = sex,
                        refDoctor = doctor,
                        date = date,
                        serialNo = serial,
                        discount = amount(discount),
                        totalReceived = amount(received),
                        tests = tests.filter { it.name.isNotBlank() }.map(::testLine),
                    ),
                )
            },
            enabled = password.isNotEmpty(),
            busy = action.busy,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun testLine(row: TestRow) = TestLine(
    name = row.name.trim(),
    charge = amount(row.charge),
    subItems = row.subItems.split(",").map { it.trim() }.filter { it.isNotEmpty() },
)

@Composable
private fun TextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = PLAIN_TEXT,
) {
    Field(label, modifier) {
        TextInput(
            value = value,
            onValueChange = onValueChange,
            keyboardOptions = keyboardOptions,
        )
    }
}

@Composable
private fun TestEditor(test: TestRow, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(Radius.sm)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(Dp.Hairline, RaginiColors.border2, shape)
            .padding(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextInput(
                value = test.name,
                onValueChange = { test.name = it },
                modifier = Modifier.weight(1f),
                placeholder = "Test name",
                keyboardOptions = PLAIN_TEXT,
            )
            // TextInput fills the width it is given.
            Box(Modifier.width(84.dp)) {
                TextInput(
                    value = test.charge,
                    onValueChange = { test.charge = it },
                    placeholder = "₹",
                    keyboardOptions = AMOUNT,
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .pressable(onRemove, shape, role = Role.Button)
                    .background(RaginiColors.badSoft)
                    .semantics { contentDescription = "Remove test" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "✕",
                    color = RaginiColors.bad,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        TextInput(
            value = test.subItems,
            onValueChange = { test.subItems = it },
            placeholder = "sub-items (comma separated, optional)",
            keyboardOptions = PLAIN_TEXT,
        )
    }
}

// ── Delete ──────────────────────────────────────────────────────────────────

@Composable
private fun DeleteForm(
    d: RecordDetail,
    action: ActionState,
    onCancel: () -> Unit,
    onDelete: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    Column {
        Text(text = d.patientName.orDash(), style = RaginiText.body)
        Text(
            text = "${d.patientId.orDash()} · ${d.date.orDash()} · ${money(d.totalCharged)}",
            style = RaginiText.mute,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    Text(
        text = "Removes the record, its history and stored report files. " +
            "(Backups still retain it.)",
        style = RaginiText.mute,
    )
    HorizontalDivider(thickness = 1.dp, color = RaginiColors.border)
    OwnerPassword(password, { password = it }, placeholder = "Required to delete", action)
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        GhostButton(
            text = "Cancel",
            onClick = onCancel,
            enabled = !action.busy,
            modifier = Modifier.weight(1f),
        )
        DangerButton(
            text = "Delete",
            onClick = { onDelete(password) },
            enabled = password.isNotEmpty(),
            busy = action.busy,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The owner's password, and why the last attempt failed. */
@Composable
private fun OwnerPassword(
    password: String,
    onChange: (String) -> Unit,
    placeholder: String,
    action: ActionState,
) {
    Field("Owner password") {
        PasswordInput(value = password, onValueChange = onChange, placeholder = placeholder)
    }
    RevealError(action.error)
}
