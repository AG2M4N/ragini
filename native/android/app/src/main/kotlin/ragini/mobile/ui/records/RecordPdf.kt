package ragini.mobile.ui.records

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ragini.mobile.BuildConfig
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.GhostButton
import ragini.mobile.components.PrimaryButton
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
import ragini.mobile.theme.Spacing

private const val PDF_TYPE = "application/pdf"

/** A downloaded PDF, ready to be viewed, shared or printed. */
internal class RecordPdf(val title: String, val file: File)

/**
 * Stores a PDF where other apps can be given access to it. These are patient
 * documents, so only the latest one is kept.
 */
internal suspend fun storePdf(
    context: Context,
    title: String,
    fileName: String,
    bytes: ByteArray,
): RecordPdf = withContext(Dispatchers.IO) {
    try {
        // Inside cacheDir/shared, the only folder the FileProvider exposes.
        val folder = File(context.cacheDir, "shared/records")
        folder.deleteRecursively()
        folder.mkdirs()
        val file = File(folder, fileName)
        file.writeBytes(bytes)
        RecordPdf(title, file)
    } catch (e: IOException) {
        // Not an IOException any more: that would read as a network problem.
        throw IllegalStateException("Could not save the document on this phone.", e)
    }
}

/** What to do with a downloaded PDF. Shows nothing while [pdf] is null. */
@Composable
internal fun RecordPdfSheet(pdf: RecordPdf?, onClose: () -> Unit) {
    if (pdf == null) return
    // Taken outside the sheet: printing needs the activity itself.
    val context = LocalContext.current
    var error by remember(pdf) { mutableStateOf<String?>(null) }

    fun attempt(action: () -> Unit) {
        error = try {
            action()
            onClose()
            null
        } catch (e: ActivityNotFoundException) {
            "No app on this phone can do this with a PDF."
        } catch (e: RuntimeException) {
            e.message ?: e.toString()
        }
    }

    RecordsSheet(title = pdf.title, onClose = onClose) {
        PrimaryButton(
            text = "View",
            onClick = { attempt { viewPdf(context, pdf) } },
            modifier = Modifier.fillMaxWidth(),
        )
        GhostButton(
            text = "Share",
            onClick = { attempt { sharePdf(context, pdf) } },
            modifier = Modifier.fillMaxWidth(),
        )
        GhostButton(
            text = "Print from this phone",
            onClick = { attempt { printPdf(context, pdf) } },
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { ErrorBox(it) }
    }
}

/** A sheet from the bottom with a heading, for a short list of choices. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecordsSheet(
    title: String,
    onClose: () -> Unit,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = Radius.lg, topEnd = Radius.lg),
        containerColor = RaginiColors.card,
        contentColor = RaginiColors.paper,
        scrimColor = RaginiColors.scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = RaginiColors.border2) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(text = title, style = RaginiText.h2)
            if (subtitle != null) Text(text = subtitle, style = RaginiText.dim)
            content()
        }
    }
}

private fun contentUri(context: Context, pdf: RecordPdf): Uri =
    FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", pdf.file)

private fun viewPdf(context: Context, pdf: RecordPdf) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(contentUri(context, pdf), PDF_TYPE)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(intent)
}

private fun sharePdf(context: Context, pdf: RecordPdf) {
    val uri = contentUri(context, pdf)
    val intent = Intent(Intent.ACTION_SEND)
        .setType(PDF_TYPE)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The chooser passes the read permission on only for what is in here.
    intent.clipData = ClipData.newRawUri(pdf.title, uri)
    context.startActivity(Intent.createChooser(intent, pdf.title))
}

private fun printPdf(context: Context, pdf: RecordPdf) {
    val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        ?: throw IllegalStateException("Printing is not available on this phone.")
    manager.print(pdf.file.name, PdfPrintAdapter(pdf.file), PrintAttributes.Builder().build())
}

/** Hands a finished PDF to Android's print dialog as it is. */
private class PdfPrintAdapter(private val file: File) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(file.name)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .build()
        callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        thread(name = "pdf-print") {
            try {
                FileInputStream(file).use { input ->
                    // Not closed here: the print framework owns the descriptor.
                    input.copyTo(FileOutputStream(destination.fileDescriptor))
                }
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                } else {
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                }
            } catch (e: IOException) {
                callback.onWriteFailed("Could not read the document.")
            }
        }
    }
}
