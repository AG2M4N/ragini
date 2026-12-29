package ragini.mobile.ui.reports

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ragini.core.PendingReport
import ragini.core.RecordSummary
import ragini.core.RecordsQuery
import ragini.mobile.components.GhostButton
import ragini.mobile.components.Modal
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.RevealError
import ragini.mobile.components.TextInput
import ragini.mobile.components.glide
import ragini.mobile.currentApi
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberLoad

private const val SEARCH_DELAY_MS = 250L

/** Finds the record a report belongs to and links the two. */
@Composable
internal fun AssignReportModal(
    visible: Boolean,
    report: PendingReport,
    busy: Boolean,
    error: String?,
    onAssign: (recordId: Int) -> Unit,
    onClose: () -> Unit,
) {
    Modal(visible = visible, onClose = onClose, title = "Assign report to a record") {
        Text(
            text = buildAnnotatedString {
                append("From filename: ")
                withStyle(
                    SpanStyle(fontFamily = RaginiText.monoFamily, color = RaginiColors.paper),
                ) {
                    append(report.patientId)
                }
                append("  ·  ${report.patientName.orEmpty()}")
                append("  ·  ${report.age.orEmpty()} · ${report.gender.orEmpty()}")
            },
            style = RaginiText.dim,
        )
        RecordSearch(initialSearch = report.patientId, busy = busy, onAssign = onAssign)
        RevealError(error)
        GhostButton(text = "Cancel", onClick = onClose, modifier = Modifier.align(Alignment.End))
    }
}

@Composable
private fun RecordSearch(initialSearch: String, busy: Boolean, onAssign: (recordId: Int) -> Unit) {
    val api = currentApi()
    var search by remember { mutableStateOf(initialSearch) }
    // Follows [search] once the typing pauses.
    var query by remember { mutableStateOf(initialSearch) }
    LaunchedEffect(search) {
        delay(SEARCH_DELAY_MS)
        query = search
    }

    val results = rememberLoad("assign-search/$query", enabled = query.isNotEmpty()) {
        api.records.list(RecordsQuery(search = query, limit = 20))
    }
    // The previous matches stay until the new ones arrive.
    var previous by remember { mutableStateOf<List<RecordSummary>?>(null) }
    val found = results.value?.records
    LaunchedEffect(found) {
        if (found != null) previous = found
    }
    val records = found ?: previous

    TextInput(
        value = search,
        onValueChange = { search = it },
        placeholder = "Search name, patient ID, or serial…",
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
        ),
    )
    RevealError(results.error, onRetry = results::refresh)
    when {
        !records.isNullOrEmpty() -> LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(records, key = { it.id }) { record ->
                RecordRow(
                    record = record,
                    enabled = !busy,
                    onAssign = { onAssign(record.id) },
                    modifier = Modifier.glide(this),
                )
            }
        }
        records == null && query.isNotEmpty() && results.loading -> SearchNote("Searching…")
        results.error == null -> SearchNote("No matches.")
    }
}

@Composable
private fun SearchNote(text: String) {
    Text(text = text, style = RaginiText.dim, modifier = Modifier.padding(Spacing.md))
}

@Composable
private fun RecordRow(
    record: RecordSummary,
    enabled: Boolean,
    onAssign: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(RaginiColors.cardAlt, RoundedCornerShape(Radius.sm))
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = record.patientName.orEmpty().ifEmpty { "—" }, style = RaginiText.body)
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontFamily = RaginiText.monoFamily)) {
                        append(record.patientId.orEmpty())
                    }
                    append("  ·  ${record.date.orEmpty()} · Sl# ${record.serialNo.orEmpty()}")
                },
                style = RaginiText.mute,
                color = RaginiColors.paperDim,
            )
        }
        PrimaryButton(text = "Assign", onClick = onAssign, enabled = enabled)
    }
}
