package dev.milkyrhythm.journal

import java.math.BigDecimal
import java.math.MathContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

internal enum class ChartGrouping(private val labelMessage: JournalMessage) {
    Days(JournalMessage.Days), Weeks(JournalMessage.Weeks);

    val label: String get() = labelMessage.text()

    fun bucketStart(date: LocalDate, range: JournalDateRange): LocalDate = when (this) {
        Days -> date
        Weeks -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).coerceAtLeast(range.from)
    }

    fun buckets(range: JournalDateRange): List<JournalDateRange> = buildList {
        var start = range.from
        while (true) {
            val end = when (this@ChartGrouping) {
                Days -> start
                Weeks -> start.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).coerceAtMost(range.to)
            }
            add(JournalDateRange(start, end))
            if (end == range.to) break
            start = end.plusDays(1)
        }
    }

    fun isPartial(bucket: JournalDateRange): Boolean = this == Weeks && bucket.dayCount < 7

    fun axisLabel(bucket: JournalDateRange): String {
        val end = bucket.to.displayChartDate()
        if (this == Days) return end
        val start = if (bucket.from.month == bucket.to.month && bucket.from.year == bucket.to.year) {
            bucket.from.dayOfMonth.toString()
        } else bucket.from.displayChartDate()
        val dates = if (bucket.from == bucket.to) end else "$start–$end"
        return dates + if (isPartial(bucket)) "*" else ""
    }
}

private val polishChartDate = DateTimeFormatter.ofPattern("d.MM")
private val englishChartDate = DateTimeFormatter.ofPattern("d MMM")

internal fun LocalDate.displayChartDate(): String =
    format((if (JournalLanguage.isPolish) polishChartDate else englishChartDate).withLocale(JournalLanguage.locale))

internal fun JournalDateRange.displayRange(): String =
    if (from == to) from.displayDate() else "${from.displayDate()} – ${to.displayDate()}"

internal fun ChartGrouping.entriesByBucket(entries: List<JournalEntry>, range: JournalDateRange): Map<LocalDate, List<JournalEntry>> =
    entries.filter { it.type != EntryType.Weight && it.type != EntryType.Calendar && it.date in range }.groupBy { bucketStart(it.date, range) }

internal data class WeeklyWeightGain(
    val coveredDays: Int,
    val dailyGrams: BigDecimal,
    val estimated: Boolean,
)

internal fun weeklyWeightGain(bucket: JournalDateRange, gains: List<WeightGain>): WeeklyWeightGain? {
    var days = 0
    var grams = BigDecimal.ZERO
    var estimated = false
    for (gain in gains) {
        val start = maxOf(bucket.from, gain.start)
        val end = minOf(bucket.to, gain.end)
        if (start > end) continue
        val covered = JournalDateRange(start, end).dayCount
        days += covered
        grams += gain.dailyGrams * covered.toBigDecimal()
        estimated = estimated || gain.estimated
    }
    if (days == 0) return null
    return WeeklyWeightGain(days, grams.divide(days.toBigDecimal(), MathContext.DECIMAL128), estimated)
}
