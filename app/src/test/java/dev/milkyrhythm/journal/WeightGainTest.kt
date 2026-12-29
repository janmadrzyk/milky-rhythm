package dev.milkyrhythm.journal

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeightGainTest {
    @Test
    fun averagesRepeatedMeasurementsAndSpreadsGapsOverTheWholeInterval() {
        val monday = LocalDate.of(2026, 12, 14)
        fun weight(day: Long, grams: Long) = JournalEntry("$day-$grams", EntryType.Weight, monday.plusDays(day),
            null, mapOf(EntryField.WeightGrams to grams), false)
        val gains = dailyWeightGains(listOf(weight(3, 4090), weight(0, 3990), weight(4, 4070), weight(0, 4010)))
        assertEquals(2, gains.size)
        val estimated = gains.first()
        assertEquals(monday.plusDays(1), estimated.start)
        assertEquals(monday.plusDays(3), estimated.end)
        assertEquals("4000", estimated.previousGrams.formatVolume())
        assertEquals("+90", estimated.totalGrams.formatWeightChange())
        assertEquals("+30", estimated.dailyGrams.formatWeightChange())
        assertTrue(estimated.estimated)
        val measured = gains.last()
        assertEquals("-20", measured.dailyGrams.formatWeightChange())
        assertFalse(measured.estimated)
    }
}
