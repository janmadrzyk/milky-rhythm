package dev.milkyrhythm.journal

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class JournalTimeTest {
    @Test
    fun usesLocalNightHoursAndRoundsNewEntriesDown() {
        assertFalse(isJournalNight(LocalTime.of(19, 59)))
        assertTrue(isJournalNight(LocalTime.of(20, 0)))
        assertTrue(isJournalNight(LocalTime.of(5, 59)))
        assertFalse(isJournalNight(LocalTime.of(6, 0)))
        assertEquals(LocalTime.of(21, 20), defaultEntryTime(LocalTime.of(21, 24, 59)))
    }

    @Test
    fun shiftsBothTimeAndDateAcrossMidnightAndUsesRoundedTimeWhenMissing() {
        val date = LocalDate.of(2026, 12, 19)
        val midnight = EntryDraft("test", EntryType.Diaper, date, LocalTime.MIDNIGHT)
        val previous = midnight.shiftTimeBy(-5, LocalTime.NOON)
        assertEquals(date.minusDays(1), previous.date)
        assertEquals(LocalTime.of(23, 55), previous.time)
        assertEquals(midnight, previous.shiftTimeBy(5, LocalTime.NOON))
        assertEquals(LocalTime.of(12, 5), midnight.copy(time = null).shiftTimeBy(5, LocalTime.of(12, 4)).time)
    }

    @Test
    fun returnsHomeAfterFiveFullMinutes() {
        assertFalse(shouldReturnHome(299_999))
        assertTrue(shouldReturnHome(300_000))
    }
}
