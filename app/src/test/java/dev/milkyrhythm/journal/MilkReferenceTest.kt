package dev.milkyrhythm.journal

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MilkReferenceTest {
    private val birth = LocalDate.of(2026, 11, 13)

    @Test
    fun usesLatestWeightAtEachDateAndSumsOnlyTheDaysInTheBucket() {
        val first = birth.plusMonths(1)
        val second = first.plusDays(1)
        val entries = listOf(
            weight(first.minusDays(1), 4000), weight(second, 4800, "11"), weight(second, 5000, "15"),
            weight(second.plusDays(1), 6000),
        )
        val bucket = JournalDateRange(first, second)
        val result = milkReferenceBuckets(MilkReference.Formula, birth, entries, listOf(bucket)).getValue(first)
        assertEquals("1350", result.lowMl.formatVolume())
        assertEquals("1800", result.highMl.formatVolume())
        assertEquals(first.minusDays(1), result.days.getValue(first).weightDate)
        assertEquals(5000L, result.days.getValue(second).weightGrams)
    }

    @Test
    fun usesAgeSpecificObservedAveragesAndSkipsUnsupportedDates() {
        val first = birth.plusMonths(1)
        val third = birth.plusMonths(3)
        val invalid = first.minusDays(1)
        val end = birth.plusMonths(6).plusDays(1)
        val buckets = listOf(first, third, invalid, end).map { JournalDateRange(it, it) }
        val entries = listOf(weight(birth, 4000))
        val results = milkReferenceBuckets(MilkReference.BreastMilk, birth, entries, buckets)
        assertEquals(setOf(first, third), results.keys)
        assertEquals("540", results.getValue(first).lowMl.formatVolume())
        assertEquals("504", results.getValue(third).highMl.formatVolume())
        assertTrue(milkReferenceBuckets(MilkReference.Off, birth, entries, buckets).isEmpty())
        assertTrue(milkReferenceBuckets(MilkReference.Formula, null, entries, buckets).isEmpty())
        assertTrue(milkReferenceBuckets(MilkReference.Formula, birth, listOf(weight(first.plusDays(1), 4200)),
            listOf(JournalDateRange(first, first.plusDays(1)))).isEmpty())
    }

    @Test
    fun convertsDailyBreastMilkReferenceToThreeSessionScenariosWithoutSummingWeeks() {
        val firstMonth = birth.plusMonths(1)
        val week = JournalDateRange(firstMonth, firstMonth.plusDays(6))
        val day = JournalDateRange(firstMonth, firstMonth)
        val entries = listOf(weight(firstMonth, 4000), weight(firstMonth.plusDays(1), 4200))
        val daily = milkReferenceBuckets(MilkReference.BreastMilk, birth, entries, listOf(day)).getValue(day.from)
        assertEquals(listOf("67,5", "54", "45"), listOf(8, 10, 12).map { daily.gramsPerFeeding(it).formatVolume() })
        val weekly = milkReferenceBuckets(MilkReference.BreastMilk, birth, entries, listOf(week)).getValue(week.from)
        assertEquals(7, weekly.days.size)
        assertEquals(56.13, weekly.gramsPerFeeding(10).toDouble(), 0.01)
    }

    @Test
    fun usesActualCompletedFeedingsAndLimitsScenariosToToday() {
        val today = birth.plusMonths(2)
        val yesterday = today.minusDays(1)
        val earlier = today.minusDays(2)
        val records = listOf(
            List(10) { index -> JournalEntry("y-$index", EntryType.Breastfeeding, yesterday, null,
                if (index < 6) mapOf(EntryField.WeightDifference to 50L) else emptyMap(), false) },
            List(5) { JournalEntry("e-$it", EntryType.Breastfeeding, earlier, null, emptyMap(), false) },
            listOf(JournalEntry("t", EntryType.Breastfeeding, today, null, emptyMap(), false)),
        )
        val days = (0L..4).associate { offset ->
            val date = earlier.plusDays(offset)
            date to DailyMilkReference(earlier, 4500, 60, 600.toBigDecimal(), 600.toBigDecimal())
        }
        val daily = feedingSessionReferences(days.mapValues { (date, value) -> MilkReferenceBucket(mapOf(date to value)) },
            records, today, ChartGrouping.Days)
        val previous = daily.getValue(yesterday).single()
        assertEquals(10, previous.feedings)
        assertEquals(60.toBigDecimal(), previous.grams)
        assertEquals(listOf(8, 10, 12), daily.getValue(today).map { it.feedings })
        assertTrue(daily.getValue(today).all { it.scenario })
        assertTrue(today.plusDays(1) !in daily)
        val weekly = feedingSessionReferences(mapOf(earlier to MilkReferenceBucket(days)), records, today, ChartGrouping.Weeks)
        assertEquals(FeedingSessionReference(15, 80.toBigDecimal()), weekly.getValue(earlier).single())
    }

    private fun weight(date: LocalDate, grams: Long, hour: String = "12") = JournalEntry(
        "$date-$hour", EntryType.Weight, date, Instant.parse("${date}T$hour:00:00Z"),
        mapOf(EntryField.WeightGrams to grams), false,
    )
}
