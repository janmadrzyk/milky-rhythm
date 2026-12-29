package dev.milkyrhythm.journal

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun ReportExportScreen(
    state: JournalState,
    back: (() -> Unit)?,
    prepare: (JournalDateRange) -> String?,
    save: (Uri?) -> Unit,
) {
    val period = if (state.statisticsPeriod == StatisticsPeriod.All) StatisticsPeriod.Recent.Week else state.statisticsPeriod
    val initial = period.dates(journalDay(requireNotNull(state.zone)))
    var from by rememberSaveable { mutableStateOf(initial.from) }
    var to by rememberSaveable { mutableStateOf(initial.to) }
    var preview by rememberSaveable { mutableStateOf(false) }
    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), save)
    val valid = !to.isBefore(from)
    val hasHistory = state.historyLoaded || state.entries.isNotEmpty()
    val export = state.reportExport
    val busy = export == ReportExportStatus.ChoosingFile || export == ReportExportStatus.Writing

    Screen {
        ScreenTitle(JournalMessage.ExportPDF.text(), back, state)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            JournalDateButton(JournalMessage.From.text(), from) { from = it }
            JournalDateButton(JournalMessage.To.text(), to) { to = it }
        }
        if (!valid) ErrorText(JournalMessage.ChooseAnEndDateOnOr.text())
        if (!hasHistory) Text(JournalMessage.HistoryNotLoaded.text())
        reportSourceNotice(state.fromCache, state.pending)?.let { Text(it) }
        Button(
            enabled = valid && hasHistory && !busy,
            onClick = {
                prepare(JournalDateRange(from, to))?.let(destination::launch)
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(JournalMessage.SavePDF.text()) }
        when (export) {
            ReportExportStatus.Writing -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(JournalMessage.SavingReport.text())
            }
            ReportExportStatus.Failed -> ErrorText(JournalMessage.SavePdfFailed.text())
            is ReportExportStatus.Saved -> {
                Text(export.filename?.let { JournalMessage.Saved.text(it) } ?: JournalMessage.PDFSaved.text())
                OutlinedButton(onClick = { preview = true }) { Text(JournalMessage.OpenPDF.text()) }
            }
            else -> Unit
        }
    }
    if (preview && export is ReportExportStatus.Saved) PdfPreview(export.uri) { preview = false }
}
