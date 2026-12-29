package dev.milkyrhythm.journal

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartGroupingTest {
    private val wednesday = LocalDate.of(2026, 12, 16)

    @Test
    fun allUsesTheOldestAndNewestAvailableEntries() {
        val oldest = wednesday.minusMonths(4)
        val latest = wednesday.minusDays(1)
        val entries = listOf(
            JournalEntry("latest", EntryType.Other, latest, null, emptyMap(), false),
            JournalEntry("oldest", EntryType.Weight, oldest, null, emptyMap(), false),
        )
        assertEquals(JournalDateRange(oldest, latest), StatisticsPeriod.All.dates(wednesday, entries))
        assertEquals(JournalDateRange(wednesday, wednesday), StatisticsPeriod.All.dates(wednesday))
    }

    @Test
    fun keepsWeeksAlignedToMondayAcrossTheYearAndClipsBothEdges() {
        val from = LocalDate.of(2026, 12, 30)
        val to = LocalDate.of(2027, 1, 13)
        val buckets = ChartGrouping.Weeks.buckets(JournalDateRange(from, to))
        assertEquals(listOf(5, 7, 3), buckets.map { it.dayCount })
        assertEquals(listOf("30.12–3.01*", "4–10.01", "11–13.01*"), buckets.map(ChartGrouping.Weeks::axisLabel))
        assertEquals(listOf(true, false, true), buckets.map(ChartGrouping.Weeks::isPartial))
        assertEquals(90, StatisticsPeriod.Recent.Quarter.dates(to).dayCount)
    }

    @Test
    fun sumsActivityAcrossDaysWithoutLosingMilkTypesOrIncludingDatesOutsideFilter() {
        val range = JournalDateRange(wednesday, wednesday.plusDays(5))
        fun entry(offset: Long, type: EntryType, fields: Map<EntryField, Any> = emptyMap()) =
            JournalEntry("$offset-${type.key}", type, wednesday.plusDays(offset), null, fields, false)
        val entries = listOf(
            entry(-1, EntryType.Supplement, mapOf(EntryField.FormulaVolume to 100)),
            entry(0, EntryType.Supplement, mapOf(EntryField.FormulaVolume to 30)),
            entry(2, EntryType.Supplement, mapOf(EntryField.FormulaVolume to 10, EntryField.SupplementExpressedVolume to 20)),
            entry(1, EntryType.Pumping),
            entry(3, EntryType.Pumping, mapOf(EntryField.ExpressedVolume to 15)),
            entry(4, EntryType.Diaper, mapOf(EntryField.Pee to "small")),
            entry(5, EntryType.Diaper, mapOf(EntryField.Pee to "medium")),
        )
        val grouped = ChartGrouping.Weeks.entriesByBucket(entries, range).mapValues { DayStatistics.from(it.value) }
        val week = grouped.getValue(wednesday)
        assertEquals(listOf("40", "20"), DailyChart.Supplement.series.map { it.value(week)?.formatVolume() })
        assertEquals("15", week.pumping.totalMl?.formatVolume())
        assertTrue(DailySeries.Pumping.isPartial(week))
        assertEquals(1, week.wetDiapers)
        assertEquals(1, grouped.getValue(range.to).wetDiapers)
    }

    @Test
    fun sumsBreastfeedingMinutesForEachBucketAndMarksMissingDurations() {
        val range = JournalDateRange(wednesday, wednesday.plusDays(5))
        fun feed(id: String, offset: Long, vararg minutes: Pair<EntryField, Long>) =
            JournalEntry(id, EntryType.Breastfeeding, wednesday.plusDays(offset), null, mapOf(*minutes), false)
        val entries = listOf(
            feed("before-range", -1, EntryField.LeftMinutes to 90L),
            feed("both", 0, EntryField.LeftMinutes to 6L, EntryField.RightMinutes to 4L),
            feed("right", 0, EntryField.RightMinutes to 7L),
            feed("left", 1, EntryField.LeftMinutes to 13L),
            feed("no-duration", 2),
            feed("next-week", 5, EntryField.RightMinutes to 8L),
        )
        val series = DailyChart.BreastfeedingDuration.series.single()
        val days = ChartGrouping.Days.entriesByBucket(entries, range).mapValues { DayStatistics.from(it.value) }
        val weeks = ChartGrouping.Weeks.entriesByBucket(entries, range).mapValues { DayStatistics.from(it.value) }

        assertEquals(17.toBigDecimal(), series.value(days.getValue(wednesday)))
        assertFalse(series.isPartial(days.getValue(wednesday)))
        assertNull(series.value(days.getValue(wednesday.plusDays(2))))
        assertEquals(0.toBigDecimal(), series.value(DayStatistics.Empty))
        assertEquals(30.toBigDecimal(), series.value(weeks.getValue(wednesday)))
        assertTrue(series.isPartial(weeks.getValue(wednesday)))
        assertEquals(8.toBigDecimal(), series.value(weeks.getValue(range.to)))
        assertFalse(series.isPartial(weeks.getValue(range.to)))
    }

    @Test
    fun weightsWeeklyGainByCoveredDaysAndDoesNotExtrapolate() {
        val friday = wednesday.plusDays(2)
        val gains = listOf(
            WeightGain(wednesday.minusDays(2), wednesday, 4000.toBigDecimal(), 4060.toBigDecimal()),
            WeightGain(wednesday, friday, 4060.toBigDecimal(), 4080.toBigDecimal()),
            WeightGain(friday, friday.plusDays(1), 4080.toBigDecimal(), 4120.toBigDecimal()),
        )
        val week = weeklyWeightGain(JournalDateRange(wednesday, wednesday.plusDays(4)), gains)!!
        assertEquals(4, week.coveredDays)
        assertEquals("+22,5", week.dailyGrams.formatWeightChange())
        assertTrue(week.estimated)
        val adjacentOnly = weeklyWeightGain(JournalDateRange(friday.plusDays(1), friday.plusDays(1)), gains)!!
        assertFalse(adjacentOnly.estimated)
        assertNull(weeklyWeightGain(JournalDateRange(friday.plusDays(2), friday.plusDays(4)), gains))
    }
}
