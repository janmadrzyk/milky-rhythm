package dev.milkyrhythm.journal

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private const val daysPerChart = 14
private val reportTickLabels = setOf("00:00", "06:00", "12:00", "18:00", "24:00")
private val activityColors = mapOf(
    TimelineLane.Pee to DailySeries.Pee.argb,
    TimelineLane.Poo to DailySeries.Poo.argb,
    TimelineLane.Breastfeeding to DailySeries.Breastfeeding.argb,
    TimelineLane.Pumping to DailySeries.Pumping.argb,
    TimelineLane.Supplement to DailySeries.Supplement.argb,
    TimelineLane.Other to 0xFF9A435B.toInt(),
)

internal fun reportTimeline(pages: PdfPages, report: JournalReport) {
    pages.reserve(60f)
    pages.text(JournalMessage.EventTimeline.text(), 17f, bold = true)
    val days = report.timelineDays()
    if (days.isEmpty()) {
        pages.text(JournalMessage.NoTimelineEventsInTheSelected.text())
        return
    }
    pages.text(JournalMessage.ReportDiaperLegend.text(), color = reportMuted)
    pages.text(JournalMessage.ReportEventLegend.text(), color = reportMuted)
    for ((date, ticks, rows) in days) {
        val unknown = rows.mapNotNull { (lane, entriesInLane) ->
            entriesInLane.count { it.time == null }.takeIf { it > 0 }?.let { "${lane.label} $it" }
        }
        pages.gap()
        val chartHeight = 27f + 20f * rows.size
        pages.reserve(chartHeight + if (unknown.isEmpty()) 24f else 50f)
        pages.text(date.displayDate(), 12f, bold = true)
        pages.graphic(chartHeight) { canvas, left, top, width ->
            val axisStart = left + 116f
            val axisWidth = width - 134f
            val firstRow = top + 26f
            for ((fraction, hour) in ticks) {
                if (hour !in reportTickLabels) continue
                val x = axisStart + axisWidth * fraction
                canvas.reportText(hour, x, top + 12f, size = 8f, color = reportMuted, align = Paint.Align.CENTER)
                canvas.reportLine(x, firstRow - 7f, x, firstRow + 20f * (rows.size - 1) + 6f)
            }
            for ((index, lane) in TimelineLane.entries.withIndex()) {
                val y = firstRow + 20f * index
                val colors = activityColors.getValue(lane)
                val events = rows.getValue(lane)
                canvas.reportText(lane.label, left, y + 3f, color = colors)
                canvas.reportLine(axisStart, y, axisStart + axisWidth, y)
                for (group in timelineMarkerGroups(events, axisStart, axisWidth, 14f)) {
                    for (event in group.events) {
                        val begin = requireNotNull(event.dayFraction)
                        val end = requireNotNull(event.endFraction)
                        if (end > begin) canvas.drawLine(axisStart + begin * axisWidth, y,
                            axisStart + end * axisWidth, y, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = colors
                                strokeWidth = 2f
                            })
                    }
                    val x = (group.start + group.end) / 2
                    val glyph = group.events.map { it.glyph }.distinct().singleOrNull() ?: "◆"
                    val label = if (group.events.size == 1) glyph else "$glyph ${group.events.size}"
                    canvas.reportText(label, x, y + 3f, color = colors, align = Paint.Align.CENTER)
                }
            }
        }
        if (unknown.isNotEmpty()) pages.text(JournalMessage.TimeUnknownWithValue.text(unknown.joinToString()), color = reportMuted)
    }
}

internal fun reportDailyCharts(pages: PdfPages, report: JournalReport) {
    pages.reserve(63f)
    pages.text(JournalMessage.DailyCharts.text(), 17f, bold = true)
    val values = DayStatistics.forRange(report.entries, report.dates, report.feedingGaps)
    if (values.isEmpty()) {
        pages.text(JournalMessage.NoEventsToSummarizeInThe.text())
        return
    }
    val axes = DailyChart.entries.filterNot { it == DailyChart.BreastfeedingDuration }.associateWith { it.axis(values.values) }
    pages.text(JournalMessage.ReportAmountLegend.text(), color = reportMuted)
    if (!values.values.any { day ->
            listOf(day.pumping, day.supplement).any { it.sessions > it.missing }
        }) {
        pages.text(JournalMessage.NoMilkAmountsRecordedInThe.text(), color = reportMuted)
    }
    val blocks = values.keys.map { ChronoUnit.DAYS.between(report.dates.from, it) / daysPerChart }.distinct().sorted()
    for (block in blocks) {
        val start = report.dates.from.plusDays(block * daysPerChart)
        val end = start.plusDays(daysPerChart - 1L).coerceAtMost(report.dates.to)
        val days = (0 until JournalDateRange(start, end).dayCount).map { offset ->
            val date = start.plusDays(offset.toLong())
            date to (values[date] ?: DayStatistics.Empty)
        }
        pages.gap()
        pages.reserve(152f)
        pages.text("${start.displayDate()} – ${end.displayDate()}", 12f, bold = true)
        for ((chart, axis) in axes) chartPanel(pages, chart, days, axis)
    }
}

private fun chartPanel(pages: PdfPages, chart: DailyChart, days: List<Pair<LocalDate, DayStatistics>>, axis: ChartAxis) {
    pages.gap(6f)
    pages.reserve(137f)
    pages.text("${chart.label} (${chart.unit})", 12f, bold = true)
    pages.graphic(112f) { canvas, left, y, width ->
        val x0 = left + 39f
        val plotWidth = width - 39f
        val step = plotWidth / days.size
        val h = 63f
        val top = y + 21f
        val bottom = top + h
        var legendX = x0
        if (chart.series.size > 1) for (series in chart.series) {
            if (series.fixedColor) {
                canvas.reportText("■", legendX, y + 11f, color = series.argb)
                canvas.reportText(series.label, legendX + 10f, y + 11f, color = reportMuted)
            } else {
                canvas.reportText("■ ${series.label}", legendX, y + 11f, color = series.argb)
            }
            legendX += 99f
        }
        for (tick in axis.ticks) {
            val position = bottom - axis.fraction(tick) * h
            canvas.reportLine(x0, position, x0 + plotWidth, position)
            canvas.reportText(tick.formatVolume(), x0 - 4f, position + 3f, size = 8f, color = reportMuted, align = Paint.Align.RIGHT)
        }
        for ((index, pair) in days.withIndex()) {
            val (date, stats) = pair
            val center = x0 + (index + 0.5f) * step
            val groupWidth = minOf(step * 0.74f, 35f)
            val seriesStep = groupWidth / chart.series.size
            for ((seriesIndex, series) in chart.series.withIndex()) {
                val x = center - groupWidth / 2 + (seriesIndex + 0.5f) * seriesStep
                val amount = series.value(stats)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = series.argb
                    strokeWidth = 0.9f
                }
                if (amount == null) {
                    val diamond = Path().apply {
                        moveTo(x, bottom - 8f)
                        lineTo(x + 3f, bottom - 5f)
                        lineTo(x, bottom - 2f)
                        lineTo(x - 3f, bottom - 5f)
                        close()
                    }
                    paint.style = Paint.Style.STROKE
                    canvas.drawPath(diamond, paint)
                } else {
                    val barTop = bottom - maxOf(1.3f, h * axis.fraction(amount))
                    canvas.drawRect(x - seriesStep * 0.34f, barTop, x + seriesStep * 0.34f, bottom, paint)
                    if (series.isPartial(stats)) canvas.drawLine(x - 3f, barTop - 1f, x + 3f, barTop - 5f, paint)
                }
            }
            canvas.reportText(date.displayChartDate(), center, bottom + 12f, size = 8f, color = reportMuted, align = Paint.Align.CENTER)
        }
    }
}

internal fun Canvas.reportLine(x1: Float, y1: Float, x2: Float, y2: Float) {
    drawLine(x1, y1, x2, y2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = reportGrid
        strokeWidth = 0.7f
    })
}
