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

class TimelineTest {
    @Test
    fun exposesDistinctPumpMarkersAndDefaultsLegacyEntriesToUnspecified() {
        val entries = listOf(
            entry("a", EntryType.Pumping, "07:00", mapOf(EntryField.PumpingDevice to "medela")),
            entry("b", EntryType.Pumping, "08:00", mapOf(EntryField.PumpingDevice to "canpol")),
            entry("c", EntryType.Pumping, "09:00"),
        )
        val events = timelineEvents(entries, TimelineLane.Pumping, zone)
        assertEquals(listOf("M", "C", "•"), events.map { it.glyph })
        assertEquals(listOf("Laktator · Medela", "Laktator · Canpol", "Laktator · Nieokreślony"),
            events.map { it.quantities().last() })
    }

    @Test
    fun exposesNonBlankNotesIncludingImportedNotes() {
        val entry = JournalEntry("note", EntryType.Pumping, LocalDate.of(2026, 12, 19), null,
            mapOf(EntryField.Note to "Pierwsza linia\nDruga linia"), false, ImportedEntryDetails(note = "Opis z importu"))
        assertEquals(listOf("Notatka" to "Pierwsza linia\nDruga linia", "Notatka źródłowa" to "Opis z importu"),
            TimelineEvent(entry, TimelineLane.Pumping, null).notes)
        assertEquals(emptyList<Pair<String, String>>(), TimelineEvent(
            entry.copy(fields = mapOf(EntryField.Note to "  "), imported = ImportedEntryDetails()), TimelineLane.Pumping, null,
        ).notes)
    }

    @Test
    fun labelsAllHoursAndLocatesTheCurrentTimeOnlyOnItsDay() {
        val day = TimelineDay(LocalDate.of(2026, 12, 19), ZoneId.of("Europe/Warsaw"))
        assertEquals(25, day.ticks.size)
        assertEquals((0..24).map { "${it.toString().padStart(2, '0')}:00" }, day.ticks.map { it.second })
        assertEquals(1f / 24f, day.ticks[1].first, 0.0001f)
        assertEquals(9.5f / 24f, requireNotNull(day.currentTimeFraction(Instant.parse("2026-12-19T08:30:00Z"))), 0.0001f)
        assertNull(day.currentTimeFraction(Instant.parse("2026-12-18T22:59:59Z")))
        assertNull(day.currentTimeFraction(Instant.parse("2026-12-19T23:00:00Z")))
    }

    private val zone = ZoneId.of("Europe/Warsaw")
    private val date = LocalDate.of(2026, 1, 3)

    @Test
    fun savesAnEmptyDiaperAsOneTimelineCheckWithoutCountingPeeOrPoo() {
        val draft = EntryDraft("empty", EntryType.Diaper, date, LocalTime.of(8, 15))
        assertTrue(draft.canSave)
        val fresh = (draft.write(zone) as DraftWrite.Valid).fields
        assertEquals(true, fresh["emptyDiaper"])
        val saved = entry("empty", EntryType.Diaper, "07:15").copy(isEmptyDiaper = true)
        val event = TimelineDay(date, zone).events(listOf(saved), TimelineLane.Pee).single()
        assertEquals("○", event.glyph)
        assertEquals(listOf("Pusta pielucha"), event.quantities())
        assertTrue(TimelineDay(date, zone).events(listOf(saved), TimelineLane.Poo).isEmpty())
        assertEquals(0, DayStatistics.from(listOf(saved)).wetDiapers)
        assertEquals(0, DayStatistics.from(listOf(saved)).dirtyDiapers)

        val changed = (draft.copy(original = saved, values = mapOf(EntryField.Pee to "small")).write(zone) as DraftWrite.Valid).fields
        assertEquals("small", changed["pee"])
        assertEquals(com.google.firebase.firestore.FieldValue.delete(), changed["emptyDiaper"])
    }

    @Test
    fun keepsIndependentDiaperScalesAtTheSameLocalTime() {
        val mixed = entry("mixed", EntryType.Diaper, "07:15", mapOf(EntryField.Pee to "small", EntryField.Poo to "unspecified"))
        val wet = entry("wet", EntryType.Diaper, "07:20", mapOf(EntryField.Pee to "medium"))
        val pee = timelineEvents(listOf(wet, mixed), TimelineLane.Pee, zone)
        val poo = timelineEvents(listOf(wet, mixed), TimelineLane.Poo, zone)
        assertEquals(listOf("•", "••"), pee.map { it.glyph })
        assertEquals(listOf("?"), poo.map { it.glyph })
        assertEquals("08:15", pee.first().time.toString())
        assertEquals(pee.first().dayFraction, poo.single().dayFraction)
    }

    @Test
    fun groupsOverlappingTargetsWhileKeepingAllRecordsAndLeavesDateOnlyOffTheClockScale() {
        val first = entry("a", EntryType.Pumping, "07:40", mapOf(EntryField.ExpressedVolume to 45.0))
        val zero = entry("b", EntryType.Pumping, "07:40", mapOf(EntryField.ExpressedVolume to 0.0))
        val missing = entry("c", EntryType.Pumping, "07:40")
        val dateOnly = entry("date-only", EntryType.Pumping, null)
        val edited = entry("edited", EntryType.Pumping, "15:40")
        val events = timelineEvents(listOf(edited, missing, zero, first, dateOnly), TimelineLane.Pumping, zone)
        val groups = timelineMarkerGroups(events, 24f, 240f, 48f)
        assertEquals(listOf(listOf("a", "b", "c"), listOf("edited")), groups.map { group -> group.events.map { it.entry.id } })
        assertEquals(86.67f, (groups[0].start + groups[0].end) / 2 - 24f, 0.01f)
        assertEquals(80f, groups[1].start - groups[0].start, 0.01f)
        assertEquals(listOf("Odciągnięta ilość · 45 ml", "Laktator · Nieokreślony",
            "Odciągnięta ilość · 0 ml", "Laktator · Nieokreślony", "Brak podanej ilości", "Laktator · Nieokreślony"),
            groups.first().events.flatMap { it.quantities() })
        assertNull(events.last().dayFraction)
    }

    @Test
    fun usesRecordedDurationsAndLeavesEventsWithNoEndAsPoints() {
        val day = TimelineDay(date, zone)
        val feed = entry("feed", EntryType.Breastfeeding, "07:00", mapOf(
            EntryField.LeftMinutes to 10L, EntryField.RightMinutes to 20L,
        ))
        val supplement = entry("bottle", EntryType.Supplement, "08:00")
            .copy(imported = ImportedEntryDetails(bottleMinutes = 15))
        val pump = entry("pump", EntryType.Pumping, "09:00").copy(
            imported = ImportedEntryDetails(pumpingEnd = Instant.parse("${date}T09:10:00Z")),
        )
        val point = entry("point", EntryType.Pumping, "09:10")
        val entries = listOf(feed, supplement, pump, point)

        val nursing = day.events(entries, TimelineLane.Breastfeeding).single()
        assertEquals(8f / 24, requireNotNull(nursing.dayFraction), 0.00001f)
        assertEquals(8.5f / 24, requireNotNull(nursing.endFraction), 0.00001f)
        assertEquals("08:30", nursing.end?.toLocalTime().toString())
        assertEquals("30 min", nursing.valueLabel)
        assertEquals("09:15", day.events(entries, TimelineLane.Supplement).single().end?.toLocalTime().toString())

        val pumping = day.events(entries, TimelineLane.Pumping)
        assertEquals("10:10", pumping.first().end?.toLocalTime().toString())
        assertEquals(pumping.first().endFraction, pumping.last().dayFraction)
        assertEquals(pumping.last().dayFraction, pumping.last().endFraction)
        assertNull(pumping.last().end)
        val touchTarget = timelineMarkerGroups(pumping, 13f, 1440f, 26f).single()
        assertEquals(listOf("pump", "point"), touchTarget.events.map { it.entry.id })
        assertEquals(636f, touchTarget.end, 0.01f)
    }

    @Test
    fun keepsMilkTypesSeparateAndDistinguishesZeroVolumeFromMissingVolume() {
        val expressed = entry("expressed", EntryType.Supplement, "07:00", mapOf(
            EntryField.Milk to "expressed", EntryField.DrunkVolume to 12.5,
        ))
        val formula = entry("formula", EntryType.Supplement, "08:00", mapOf(
            EntryField.Milk to "formula", EntryField.DrunkVolume to 0.0,
        ))
        val unspecified = entry("unspecified", EntryType.Supplement, "09:00")
        val events = TimelineDay(date, zone).events(listOf(expressed, formula, unspecified), TimelineLane.Supplement)
        assertEquals(listOf(TimelineMilk.Expressed, TimelineMilk.Formula, TimelineMilk.Unknown), events.map { it.milk })
        assertEquals(listOf("12,5 ml", "0 ml", null), events.map { it.valueLabel })
        assertEquals("Rodzaj mleka · Mieszanka", events[1].quantities().last())
    }

    @Test
    fun keepsBothAmountLabelsWhenMilkTypesAreRecordedAtTheSameTime() {
        assertEquals(listOf(34f, 47f, 74f), timelineLabelTops(
            listOf(40f to 12f, 40f to 12f, 80f to 12f), height = 100f, gap = 1f,
        ))
        assertEquals(listOf(75f, 88f), timelineLabelTops(
            listOf(99f to 12f, 99f to 12f), height = 100f, gap = 1f,
        ))
    }

    @Test
    fun showsRecordedWeightDifferenceBelowTheNursingDuration() {
        val day = TimelineDay(date, zone)
        val feeding = entry("feed", EntryType.Breastfeeding, "08:15", mapOf(EntryField.LeftMinutes to 12L))
        val measurements = listOf(35L, -5L, 0L).map { grams ->
            feeding.copy(id = "feed-$grams", fields = feeding.fields + (EntryField.WeightDifference to grams))
        }
        val eventsById = day.events(measurements + feeding, TimelineLane.Breastfeeding).associateBy { it.entry.id }
        assertEquals("12 min\n+35 g", eventsById.getValue("feed-35").plotLabel)
        assertEquals("12 min\n-5 g", eventsById.getValue("feed--5").plotLabel)
        assertEquals("12 min\n0 g", eventsById.getValue("feed-0").plotLabel)
        assertEquals("12 min", eventsById.getValue("feed").plotLabel)
        assertEquals("Różnica wagi po karmieniu · +35 g", eventsById.getValue("feed-35").quantities().last())
    }

    @Test
    fun clipsAnOvernightIntervalToEachDateButKeepsItsRecordedEnd() {
        val pump = entry("overnight", EntryType.Pumping, "22:50").copy(
            imported = ImportedEntryDetails(pumpingEnd = Instant.parse("${date}T23:10:00Z")),
        )
        val start = TimelineDay(date, zone).events(listOf(pump), TimelineLane.Pumping).single()
        val continuation = TimelineDay(date.plusDays(1), zone).events(listOf(pump), TimelineLane.Pumping).single()
        assertEquals(1f, requireNotNull(start.endFraction), 0f)
        assertEquals(0f, requireNotNull(continuation.dayFraction), 0f)
        assertEquals(10f / 1440, requireNotNull(continuation.endFraction), 0.00001f)
        assertEquals(start.end, continuation.end)
        assertTrue(TimelineDay(date.plusDays(2), zone).events(listOf(pump), TimelineLane.Pumping).isEmpty())
    }

    @Test
    fun writesOtherEventsAsPointsOrOvernightIntervalsAndRemovesAnEditedEnd() {
        val note = mapOf(EntryField.Note to "Obserwacja")
        val point = EntryDraft("other", EntryType.Other, date, LocalTime.of(23, 50), values = note)
        val pointFields = (point.write(zone) as DraftWrite.Valid).fields
        assertEquals("Obserwacja", pointFields["note"])
        assertFalse("eventEndTime" in pointFields)
        assertTrue(point.copy(time = null).write(zone) is DraftWrite.Invalid)
        assertTrue(point.copy(endTime = point.time).write(zone) is DraftWrite.Invalid)
        val interval = point.copy(endTime = LocalTime.of(0, 10))
        val rangeFields = (interval.write(zone) as DraftWrite.Valid).fields
        val end = rangeFields.getValue("eventEndTime") as Timestamp
        val endInstant = Instant.ofEpochSecond(end.seconds, end.nanoseconds.toLong())
        assertEquals(date.plusDays(1).atTime(0, 10).atZone(zone).toInstant(), endInstant)

        val saved = JournalEntry(point.id, point.type, date, date.atTime(point.time).atZone(zone).toInstant(),
            note, false, endInstant = endInstant)
        assertEquals(1f, TimelineDay(date, zone).events(listOf(saved), TimelineLane.Other).single().endFraction)
        val next = TimelineDay(date.plusDays(1), zone).events(listOf(saved), TimelineLane.Other).single()
        assertEquals(0f, next.dayFraction)
        assertEquals(10f / 1440, requireNotNull(next.endFraction), 0.00001f)
        assertTrue("eventEndTime" in (point.copy(original = saved).write(zone) as DraftWrite.Valid).fields)
    }

    @Test
    fun elapsedTimeContinuesForwardAcrossTheRepeatedAutumnHour() {
        val autumn = LocalDate.of(2026, 10, 25)
        val pump = JournalEntry("clock-change", EntryType.Pumping, autumn, Instant.parse("2026-10-25T00:50:00Z"),
            emptyMap(), false, ImportedEntryDetails(pumpingEnd = Instant.parse("2026-10-25T01:10:00Z")))
        val day = TimelineDay(autumn, zone)
        val event = day.events(listOf(pump), TimelineLane.Pumping).single()
        assertEquals(20f / (25 * 60), requireNotNull(event.endFraction) - requireNotNull(event.dayFraction), 0.00001f)
        assertEquals(2, day.ticks.count { (_, label) -> label == "02:00" })
    }

    @Test
    fun periodIncludesBothDatesAndKeepsCustomDatesAfterMidnight() {
        val week = StatisticsPeriod.Recent.Week.dates(date)
        assertEquals(7, week.dayCount)
        assertTrue(date in week)
        assertTrue(date.minusDays(6) in week)
        assertFalse(date.minusDays(7) in week)
        assertEquals(30, StatisticsPeriod.Recent.Month.dates(date).dayCount)
        val sameDay = JournalDateRange(date, date)
        assertEquals(1, sameDay.dayCount)
        assertEquals(sameDay, StatisticsPeriod.Custom(sameDay).dates(date.plusDays(1)))
    }

    private fun entry(id: String, type: EntryType, utc: String?, fields: Map<EntryField, Any> = emptyMap()): JournalEntry =
        JournalEntry(id, type, date, utc?.let { Instant.parse("${date}T$it:00Z") }, fields, false)
}
