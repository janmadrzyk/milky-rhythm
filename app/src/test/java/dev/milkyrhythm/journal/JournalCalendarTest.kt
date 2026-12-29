package dev.milkyrhythm.journal

import com.google.firebase.Timestamp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalCalendarTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val day = LocalDate.of(2026, 12, 24)
    private val start = Instant.parse("2026-12-24T21:00:00Z")
    private val finish = Instant.parse("2026-12-26T23:00:00Z")
    private val calendar = JournalEntry("event", EntryType.Calendar, day, start,
        mapOf(EntryField.Title to "Wizyta"), false, endInstant = finish)

    @Test
    fun keepsCalendarAndTimelineAlignedAcrossMidnightAndOmitsCalendarFromPdf() {
        assertTrue(calendar.occursOn(day.plusDays(2), zone))
        assertFalse(calendar.occursOn(day.plusDays(3), zone))
        val timeline = TimelineDay(day.plusDays(1), zone).events(listOf(calendar), TimelineLane.Other).single()
        assertEquals(0f..1f, timeline.position)
        assertEquals(listOf("Wizyta"), timeline.quantities())
        val other = calendar.copy(id = "other", type = EntryType.Other, fields = mapOf(EntryField.Note to "Zwykła notatka"))
        val range = JournalDateRange(day, day.plusDays(3))
        val report = JournalReport.capture(JournalState(zone = zone, entries = listOf(calendar, other)), range)
        assertEquals(listOf(other), report.entries)
        assertEquals(JournalDateRange(day, day), StatisticsPeriod.All.dates(day, listOf(other, calendar.copy(date = day.plusDays(10)))))
        val later = JournalReport.capture(JournalState(zone = zone, entries = listOf(calendar, other)),
            JournalDateRange(day.plusDays(1), day.plusDays(1)))
        assertEquals(listOf(other), later.continuingEntries)
    }

    @Test
    fun writesExplicitEndDateAndRequiresTitleAndValidInterval() {
        val draft = EntryDraft("event", EntryType.Calendar, day, LocalTime.of(22, 0),
            values = mapOf(EntryField.Title to "  Wizyta  "), endTime = LocalTime.MIDNIGHT, endDate = day.plusDays(3))
        val write = draft.write(zone) as DraftWrite.Valid
        assertEquals("Wizyta", write.fields["title"])
        assertEquals(finish.epochSecond, (write.fields["eventEndTime"] as Timestamp).seconds)
        assertTrue(draft.copy(endDate = day).write(zone) is DraftWrite.Invalid)
        assertTrue(draft.copy(values = mapOf(EntryField.Title to "   ")).write(zone) is DraftWrite.Invalid)
        assertNull((draft.copy(endTime = null, endDate = null).write(zone) as DraftWrite.Valid).fields["eventEndTime"])
    }

    @Test
    fun countdownUsesStrictFutureAndChangesUnitsAt48Hours() {
        val previous = JournalLanguage.locale
        try {
            JournalLanguage.followPhoneLocale(java.util.Locale.forLanguageTag("pl-PL"))
            assertEquals("za 2 dni", calendarCountdown(start.minusSeconds(172800), start))
            assertEquals("za 47 godz. 59 min", calendarCountdown(start.minusSeconds(172799), start))
            JournalLanguage.followPhoneLocale(java.util.Locale.ENGLISH)
            assertEquals("in less than a minute", calendarCountdown(start.minusSeconds(10), start))
        } finally {
            JournalLanguage.followPhoneLocale(previous)
        }
        assertNull(nextCalendarEvent(listOf(calendar), start))
        assertEquals(calendar, nextCalendarEvent(listOf(calendar, calendar.copy(type = EntryType.Other)), start.minusSeconds(1)))
    }
}
