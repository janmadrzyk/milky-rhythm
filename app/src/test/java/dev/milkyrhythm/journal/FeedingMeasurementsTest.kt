package dev.milkyrhythm.journal

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedingMeasurementsTest {
    private val date = LocalDate.of(2026, 12, 27)

    @Test
    fun usesExactlyHalfAndEstimatesOnlyTheMissingFeedings() {
        val entries = listOf(feed(30), feed(50), feed(null), feed(null), supplement(60, 40))
        val result = FeedingChartPeriod.from(entries)
        assertEquals(4, result.sessions)
        assertEquals(2, result.averageSampleCount)
        assertEquals(listOf(30L, 50L), result.samples)
        assertEquals(40.toBigDecimal(), result.average)
        val milk = requireNotNull(result.intake)
        assertEquals(80.toBigDecimal(), milk.weighedMl)
        assertEquals(80.toBigDecimal(), milk.estimatedMl)
        assertEquals(260.toBigDecimal(), milk.plottedMl)
    }

    @Test
    fun retainsSamplesWithoutAnAverageOrTotalWhenCoverageIsTooLow() {
        val result = FeedingChartPeriod.from(listOf(feed(0), feed(null), feed(null), supplement(60, 40)))
        assertEquals(listOf(0L), result.samples)
        assertEquals(0, result.averageSampleCount)
        assertNull(result.average)
        assertNull(result.intake)
    }

    @Test
    fun countsOnlySamplesFromQualifiedDaysInTheWeeklyAverage() {
        val later = date.plusDays(1)
        val result = FeedingChartPeriod.from(listOf(feed(30), feed(50), feed(null), feed(null),
            feed(100).copy(date = later), feed(null).copy(date = later), feed(null).copy(date = later)))
        assertEquals(7, result.sessions)
        assertEquals(3, result.samples.size)
        assertEquals(2, result.averageSampleCount)
        assertEquals(40.toBigDecimal(), result.average)
    }

    @Test
    fun computesMissingFeedsFromEachDaysOwnAverage() {
        val result = FeedingChartPeriod.from(listOf(feed(40), feed(null), feed(null), feed(null),
            feed(65), feed(75), feed(100).copy(date = date.plusDays(1)), feed(null).copy(date = date.plusDays(1))))
        assertEquals(280.toBigDecimal(), requireNotNull(result.intake).estimatedMl)
    }

    private fun feed(grams: Long?) = JournalEntry("feed", EntryType.Breastfeeding, date, null,
        grams?.let { mapOf(EntryField.WeightDifference to it) }.orEmpty(), false)

    private fun supplement(formula: Long, expressed: Long) = JournalEntry("supplement", EntryType.Supplement, date, null,
        mapOf(EntryField.FormulaVolume to formula, EntryField.SupplementExpressedVolume to expressed), false)
}
