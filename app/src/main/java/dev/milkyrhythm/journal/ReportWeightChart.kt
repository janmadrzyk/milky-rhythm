package dev.milkyrhythm.journal

import android.graphics.Paint
import android.graphics.Path
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

private data class WeightPoint(val date: LocalDate, val kg: Double)
private val dateMark = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
private val weightDot = 0xFF703E66.toInt()

internal fun reportWeightChart(pages: PdfPages, report: JournalReport, reference: WhoWeightForAge?) {
    val measurements = report.entries.mapNotNull { entry -> entry.weightGrams?.let { WeightPoint(entry.date, it / 1000.0) } }
    pages.reserve(if (measurements.isEmpty()) 50f else 216f)
    pages.text(report.childSex?.whoTitle ?: JournalMessage.WeightMeasurements.text(), 17f, bold = true)
    if (measurements.isEmpty()) {
        pages.text(JournalMessage.NoWeightMeasurementsInTheSelected.text())
        return
    }
    val curves = weightCurves(report, reference)
    pages.text(JournalMessage.MeasurementsInPeriod.text(measurements.size), color = reportMuted)
    if (curves.isEmpty()) pages.text(JournalMessage.WhoChartUnavailable.text(), color = reportMuted)
    val minKg = minOf(measurements.minOf { it.kg }, curves.values.minOfOrNull { it.minOf(WeightPoint::kg) } ?: Double.POSITIVE_INFINITY)
    val maxKg = maxOf(measurements.maxOf { it.kg }, curves.values.maxOfOrNull { it.maxOf(WeightPoint::kg) } ?: Double.NEGATIVE_INFINITY)
    val padding = ((maxKg - minKg) * 0.08).coerceAtLeast(0.12)
    val lower = (minKg - padding).coerceAtLeast(0.0)
    val upper = maxKg + padding
    val tickFormat = if (upper - lower < 0.6) "%.2f" else "%.1f"
    pages.graphic(170f) { canvas, left, top, width ->
        val x0 = left + 31f
        val plotWidth = width - 58f
        val y0 = top + 20f
        val height = 114f
        val spanDays = ChronoUnit.DAYS.between(report.dates.from, report.dates.to)
        fun x(date: LocalDate): Float = x0 + plotWidth * if (spanDays == 0L) 0.5f else {
            (ChronoUnit.DAYS.between(report.dates.from, date).toDouble() / spanDays).toFloat()
        }
        fun y(kg: Double): Float = y0 + height * ((upper - kg) / (upper - lower)).toFloat()
        canvas.reportText(JournalMessage.WeightInKilograms.text(), left, top + 10f, color = reportMuted)
        for (tick in 0..4) {
            val value = lower + (upper - lower) * tick / 4
            val at = y(value)
            canvas.reportLine(x0, at, x0 + plotWidth, at)
            canvas.reportText(String.format(JournalLanguage.locale, tickFormat, value), x0 - 4f, at + 3f,
                size = 8f, color = reportMuted, align = Paint.Align.RIGHT)
        }
        val marks = (0..4).map { report.dates.from.plusDays(spanDays * it / 4) }.distinct()
        for (date in marks) {
            val at = x(date)
            canvas.reportLine(at, y0, at, y0 + height)
            canvas.reportText(date.format(dateMark.withLocale(JournalLanguage.locale)), at, y0 + height + 12f, size = 8f, color = reportMuted, align = Paint.Align.CENTER)
        }
        for ((centile, points) in curves) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = centile.argb
                style = Paint.Style.STROKE
                strokeWidth = if (centile == WeightCentile.P50) 1.4f else 0.8f
            }
            val path = Path().apply {
                for ((index, point) in points.withIndex()) {
                    if (index == 0) moveTo(x(point.date), y(point.kg)) else lineTo(x(point.date), y(point.kg))
                }
            }
            if (points.size == 1) canvas.drawCircle(x(points[0].date), y(points[0].kg), 1.8f, paint)
            else canvas.drawPath(path, paint)
            canvas.reportText(centile.name, x0 + 74f + centile.ordinal * 27f, top + 10f, size = 8f, color = centile.argb)
        }
        val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = weightDot }
        for (point in measurements) canvas.drawCircle(x(point.date), y(point.kg), 3f, pointPaint)
        canvas.reportText(JournalMessage.PlotMeasurementLegend.text(), x0, top + 164f, color = weightDot)
    }
}

private fun weightCurves(report: JournalReport, reference: WhoWeightForAge?): Map<WeightCentile, List<WeightPoint>> {
    val birth = report.birthDate ?: return emptyMap()
    if (reference == null) return emptyMap()
    val from = WhoWeightForAge.ageDays(birth, report.dates.from).coerceAtLeast(0)
    val to = WhoWeightForAge.ageDays(birth, report.dates.to).coerceAtMost(reference.lastDay.toLong())
    if (from > to) return emptyMap()
    return WeightCentile.entries.associateWith { curve ->
        (from.toInt()..to.toInt()).map { age -> WeightPoint(birth.plusDays(age.toLong()), reference.weightAtZScore(age, curve.z)) }
    }
}
