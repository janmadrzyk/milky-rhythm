package dev.milkyrhythm.journal

import java.io.OutputStream

internal fun writeJournalPdf(report: JournalReport, reference: WhoWeightForAge?, output: OutputStream) {
    val pages = PdfPages()
    try {
        pages.text(JournalMessage.JournalReport.text(), 24f, bold = true)
        pages.text("${report.dates.from.displayDate()} – ${report.dates.to.displayDate()}", 13f)
        pages.text(JournalMessage.JournalTimeZone.text(report.zone.id), color = reportMuted)
        report.sourceNotice?.let { notice ->
            pages.gap()
            pages.text(notice, bold = true)
        }
        pages.gap(16f)
        reportTimeline(pages, report)
        pages.gap(14f)
        reportDailyCharts(pages, report)
        pages.gap(14f)
        reportWeightChart(pages, report, reference)
        val details = report.detailEntries
        if (details.isNotEmpty()) {
            pages.newPage()
            pages.text(JournalMessage.ReportEntryDetails.text(), 20f, bold = true)
            for ((date, entries) in details.groupBy { it.date }) {
                pages.gap(12f)
                pages.reserve(68f)
                pages.text(date.displayDate(), 15f, bold = true)
                for (entry in entries) {
                    pages.gap(8f)
                    pages.reserve(42f)
                    val hour = entry.reportTimeSpan(report.zone)
                    val label = if (entry.isEmptyDiaper) JournalMessage.EmptyDiaper.text() else entry.type.label
                    pages.text("$hour · $label", 12f, bold = true)
                    for ((field, value) in entry.fields) pages.text("${field.label} · ${field.display(value)}")
                    entry.imported.note?.let { pages.text(JournalMessage.SourceNoteWithValue.text(it)) }
                    entry.imported.bottleMinutes?.let { pages.text(JournalMessage.BottleDurationWithValue.text(it)) }
                    entry.imported.pumpingEnd?.atZone(report.zone)?.let { end ->
                        pages.text(JournalMessage.PumpingEndWithValue.text(end.toLocalDate().displayDate(), end.format(timeFormat)))
                    }
                }
            }
        }
        pages.writeTo(output)
    } finally {
        pages.close()
    }
}
