package dev.milkyrhythm.journal

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalReportTest {
    private val first = LocalDate.of(2026, 12, 14)
    private val second = first.plusDays(1)
    private val zone = ZoneId.of("Europe/Warsaw")

    @Test
    fun includesTheOvernightContinuationWhenTheReportStartsTheNextMorning() {
        val zone = ZoneId.of("Europe/Warsaw")
        val morning = LocalDate.of(2026, 12, 15)
        val overnight = overnightEntry(morning, "2026-12-14T23:20:00Z")
        val atMidnight = overnightEntry(morning, "2026-12-14T23:00:00Z").copy(id = "midnight")
        val report = JournalReport.capture(
            JournalState(zone = zone, entries = listOf(overnight, atMidnight)),
            JournalDateRange(morning, morning),
        )

        assertTrue(report.entries.isEmpty())
        assertEquals(listOf(overnight), report.detailEntries)
        val day = report.timelineDays().single()
        assertEquals(morning, day.date)
        val continuation = day.rows.getValue(TimelineLane.Other).single()
        assertEquals(0f, requireNotNull(continuation.dayFraction), 0.0001f)
        assertEquals(20f / (24 * 60), requireNotNull(continuation.endFraction), 0.0001f)
        assertEquals("23:50 – ${morning.displayDate()} 00:20", overnight.reportTimeSpan(zone))
    }

    @Test
    fun clipsTheSameEventOnBothDaysWithoutDuplicatingItsDetails() {
        val zone = ZoneId.of("Europe/Warsaw")
        val morning = LocalDate.of(2026, 12, 15)
        val overnight = overnightEntry(morning, "2026-12-14T23:20:00Z")
        val feeding = overnight.copy(
            id = "feed", type = EntryType.Breastfeeding, endInstant = null,
            fields = mapOf(EntryField.LeftMinutes to 12L),
        )
        val yesterday = morning.minusDays(1)
        val report = JournalReport.capture(
            JournalState(zone = zone, entries = listOf(overnight, feeding)),
            JournalDateRange(yesterday, morning),
        )

        val (before, after) = report.timelineDays()
        assertEquals(yesterday, before.date)
        assertEquals(morning, after.date)
        assertEquals(1f, requireNotNull(before.rows.getValue(TimelineLane.Other).single().endFraction), 0.0001f)
        assertEquals(2f / (24 * 60),
            requireNotNull(after.rows.getValue(TimelineLane.Breastfeeding).single().endFraction), 0.0001f)
        assertEquals(listOf(feeding, overnight), report.detailEntries)
    }

    @Test
    fun placesAllLanesAndReportTicksOnTheSameScaleOnTheShortDstDay() {
        val date = LocalDate.of(2026, 3, 29)
        val time = Instant.parse("2026-03-29T04:00:00Z")
        val diaper = JournalEntry("diaper", EntryType.Diaper, date, time, mapOf(EntryField.Pee to "small"), false)
        val other = JournalEntry("other", EntryType.Other, date, time, emptyMap(), false)
        val report = JournalReport.capture(
            JournalState(zone = ZoneId.of("Europe/Warsaw"), entries = listOf(diaper, other)),
            JournalDateRange(date, date),
        )

        val day = report.timelineDays().single()
        val six = day.ticks.single { (_, hour) -> hour == "06:00" }.first
        assertEquals(5f / 23f, six, 0.0001f)
        assertEquals(six, requireNotNull(day.rows.getValue(TimelineLane.Pee).single().dayFraction), 0.0001f)
        assertEquals(six, requireNotNull(day.rows.getValue(TimelineLane.Other).single().dayFraction), 0.0001f)
    }

    private fun overnightEntry(morning: LocalDate, end: String) = JournalEntry(
        "overnight", EntryType.Other, morning.minusDays(1), Instant.parse("2026-12-14T22:50:00Z"),
        emptyMap(), false, endInstant = Instant.parse(end),
    )

    @Test
    fun keepsInclusiveLocalDatesChronologyAndSourceOrderWithoutHours() {
        val entries = listOf(
            entry("next-day", second.plusDays(1)),
            entry("late", first, "2026-12-14T20:00:00Z"),
            entry("source-two", first, order = 1),
            entry("second-day", second, "2026-12-14T23:00:00Z"),
            entry("early", first, "2026-12-14T00:00:00Z"),
            entry("source-one", first, order = 0),
            entry("previous-day", first.minusDays(1)),
        )
        val state = JournalState(zone = zone, entries = entries, profileCached = false, historyCached = false)
        val range = JournalDateRange(first, second)
        val report = JournalReport.capture(state, range)
        assertEquals(listOf("early", "late", "source-one", "source-two", "second-day"), report.entries.map { it.id })
        assertNull(report.sourceNotice)
        assertEquals("Milky_Rhythm_2026-12-14_2026-12-15.pdf", report.filename)
        assertTrue(JournalReport.capture(state, JournalDateRange(first.minusDays(9), first.minusDays(3))).entries.isEmpty())
    }

    @Test
    fun snapshotsWarningAtTheMomentOfExport() {
        val offline = JournalState(zone = zone, historyPending = true)
        val dates = JournalDateRange(first, first)
        val report = JournalReport.capture(offline, dates)
        assertTrue(requireNotNull(report.sourceNotice).contains("oczekujące na synchronizację"))
        val online = offline.copy(profileCached = false, historyCached = false, historyPending = false)
        assertNull(JournalReport.capture(online, dates).sourceNotice)
    }

    private fun entry(id: String, date: LocalDate, at: String? = null, order: Long? = null) = JournalEntry(
        id, EntryType.Diaper, date, at?.let(Instant::parse), emptyMap(), false, ImportedEntryDetails(order = order),
    )
}
