package dev.milkyrhythm.journal

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DailySummaryTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val beforeMidnight = Instant.parse("2026-01-11T22:59:00Z")
    private val midnight = Instant.parse("2026-01-11T23:00:00Z")
    private val today = midnight.atZone(zone).toLocalDate()

    @Test
    fun aggregatesOnlyJournalDayAndCountsEntriesWithoutDetails() {
        val entries = listOf(
            entry("yesterday", EntryType.Diaper, beforeMidnight, mapOf(EntryField.Pee to "small")),
            entry("mixed", EntryType.Diaper, midnight, mapOf(EntryField.Pee to "small", EntryField.Poo to "unspecified")),
            entry("dry", EntryType.Diaper, midnight, mapOf(EntryField.Poo to "medium")),
            entry("breastfeeding", EntryType.Breastfeeding, midnight),
            entry("supplement", EntryType.Supplement, midnight.plusSeconds(60)),
            JournalEntry("date-only", EntryType.Breastfeeding, today, null, emptyMap(), false),
            entry("historical-pumping", EntryType.Pumping, beforeMidnight, mapOf(EntryField.ExpressedVolume to 40.0)),
            entry("pumping-a", EntryType.Pumping, midnight, mapOf(EntryField.ExpressedVolume to 0.1)),
            entry("pumping-b", EntryType.Pumping, midnight, mapOf(EntryField.ExpressedVolume to 0.2)),
            entry("pumping-c", EntryType.Pumping, midnight),
        )
        val summary = DailySummary.from(entries, today)
        assertEquals(1, summary.wetDiapers)
        assertEquals(2, summary.dirtyDiapers)
        assertEquals(2, summary.breastfeedings)
        assertEquals(1, summary.supplements)
        assertEquals("0,3", summary.expressedMl?.formatVolume())
        assertEquals(1, summary.pumpingWithoutVolume)
        assertEquals("supplement", summary.latestFeeding?.id)
        assertEquals("40", DailySummary.from(entries, today.minusDays(1)).expressedMl?.formatVolume())
    }

    @Test
    fun distinguishesNoPumpingUnknownVolumeAndMeasuredZero() {
        val unknown = entry("unknown", EntryType.Pumping, midnight)
        val zero = entry("zero", EntryType.Pumping, midnight, mapOf(EntryField.ExpressedVolume to 0.0))
        assertEquals("0", DailySummary.from(emptyList(), today).expressedMl?.formatVolume())
        assertNull(DailySummary.from(listOf(unknown), today).expressedMl)
        val partial = DailySummary.from(listOf(unknown, zero), today)
        assertEquals("0", partial.expressedMl?.formatVolume())
        assertEquals(1, partial.pumpingWithoutVolume)
    }

    @Test
    fun latestFeedingAndWeightCanPredateTodayAndIgnoreFeedingWeightDifference() {
        val measurement = entry("weight", EntryType.Weight, beforeMidnight.minusSeconds(60), mapOf(EntryField.WeightGrams to 3600L))
        val feeding = entry("feeding", EntryType.Breastfeeding, beforeMidnight, mapOf(EntryField.WeightDifference to 15L))
        val summary = DailySummary.from(listOf(feeding, measurement), today)
        assertEquals(0, summary.breastfeedings)
        assertEquals("feeding", summary.latestFeeding?.id)
        assertEquals("weight", summary.latestWeight?.id)
        assertEquals(3600L, summary.latestWeight?.weightGrams)
    }

    @Test
    fun findsTheLatestBreastfeedingAndSupplementIndependently() {
        val olderBreastfeeding = entry("older", EntryType.Breastfeeding, beforeMidnight)
        val latestBreastfeeding = entry("breast", EntryType.Breastfeeding, midnight)
        val supplement = entry("bottle", EntryType.Supplement, midnight.plusSeconds(60))
        val entries = listOf(supplement, olderBreastfeeding, latestBreastfeeding)

        assertEquals(latestBreastfeeding, latestFeeding(entries, EntryType.Breastfeeding))
        assertEquals(supplement, latestFeeding(entries, EntryType.Supplement))
        assertNull(latestFeeding(listOf(supplement), EntryType.Breastfeeding))
        assertNull(latestFeeding(listOf(latestBreastfeeding), EntryType.Supplement))
    }

    private fun entry(id: String, type: EntryType, at: Instant, fields: Map<EntryField, Any> = emptyMap()): JournalEntry =
        JournalEntry(id, type, LocalDate.ofInstant(at, zone), at, fields, false)
}
