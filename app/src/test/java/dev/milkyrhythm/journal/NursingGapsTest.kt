package dev.milkyrhythm.journal

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NursingGapsTest {
    @Test
    fun keepsOvernightGapInNextDaysMaximumButOutOfTheAverage() {
        val previous = LocalDate.of(2026, 12, 24)
        val day = previous.plusDays(1)
        fun entry(id: String, date: LocalDate, time: String?, type: EntryType = EntryType.Breastfeeding) =
            JournalEntry(id, type, date, time?.let { Instant.parse("${date}T$it:00Z") }, emptyMap(), false)
        val entries = listOf(
            entry("last", day, "11:00"),
            entry("weight", day, "01:00", EntryType.Weight),
            entry("first", day, "06:00"),
            entry("prior", previous, "20:00"),
            entry("unknown", day, null),
            entry("second", day, "08:00"),
        )
        val gaps = nursingGaps(entries)
        assertEquals(listOf(day, day, day), gaps.map { it.day })
        val stats = DayStatistics.forRange(entries, JournalDateRange(day, day)).getValue(day).nursingGapStats
        assertEquals(150.toBigDecimal(), stats.averageMinutes)
        assertEquals(600.toBigDecimal(), stats.longestMinutes)
        val overnightOnly = NursingGapStats.from(gaps.take(1))
        assertNull(overnightOnly.averageMinutes)
        assertEquals(600.toBigDecimal(), overnightOnly.longestMinutes)
    }
}
