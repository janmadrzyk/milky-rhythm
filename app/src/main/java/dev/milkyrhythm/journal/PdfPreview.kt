package dev.milkyrhythm.journal

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class RenderedPdfPage(val bitmap: Bitmap, val count: Int)

@Composable
internal fun PdfPreview(uri: Uri, close: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    var index by rememberSaveable(uri) { mutableIntStateOf(0) }
    var zoomed by rememberSaveable(uri) { mutableStateOf(false) }
    val rendered by produceState<Result<RenderedPdfPage>?>(null, uri, index) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { renderPdfPage(resolver, uri, index) } }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ScreenTitle(JournalMessage.PDFPreview.text(), close)
                val page = rendered?.getOrNull()
                if (page != null) {
                    Text(JournalMessage.PageOf.text(index + 1, page.count))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { index = (index - 1).coerceAtLeast(0) }, enabled = index > 0) { Text(JournalMessage.PreviousPage.text()) }
                        TextButton(onClick = { index = (index + 1).coerceAtMost(page.count - 1) }, enabled = index < page.count - 1) {
                            Text(JournalMessage.NextPage.text())
                        }
                        TextButton(onClick = { zoomed = !zoomed }) { Text(if (zoomed) JournalMessage.ZoomOut.text() else JournalMessage.ZoomIn.text()) }
                    }
                    key(index, zoomed) {
                        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                            val pageWidth = maxWidth * if (zoomed) 2f else 1f
                            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                                Image(
                                    page.bitmap.asImageBitmap(),
                                    contentDescription = JournalMessage.PageOfThePDFReport.text(index + 1),
                                    modifier = Modifier.width(pageWidth).aspectRatio(page.bitmap.width.toFloat() / page.bitmap.height),
                                )
                            }
                        }
                    }
                } else if (rendered == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    ErrorText(JournalMessage.PreviewUnavailableOpenTheSavedFile.text())
                }
            }
        }
    }
}

private fun renderPdfPage(resolver: ContentResolver, uri: Uri, index: Int): RenderedPdfPage {
    val descriptor = requireNotNull(resolver.openFileDescriptor(uri, "r"))
    val renderer = try {
        PdfRenderer(descriptor)
    } catch (error: Exception) {
        descriptor.close()
        throw error
    }
    return renderer.use { pdf ->
        pdf.openPage(index).use { page ->
            val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            val matrix = Matrix().apply { setScale(2f, 2f) }
            page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            RenderedPdfPage(bitmap, pdf.pageCount)
        }
    }
}
