package dev.milkyrhythm.journal

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NearbyEntryTest {
    private val midnight = Instant.parse("2026-12-20T23:00:00Z")

    @Test
    fun findsTheClosestSameTypeOnEitherSideAndAcrossMidnight() {
        val previousDay = entry("previous-day", midnight.minusSeconds(1800))
        val after = entry("after", midnight.plusSeconds(1800))
        val closer = entry("closer", midnight.plusSeconds(60))
        val otherType = entry("other-type", midnight, EntryType.Diaper)

        assertEquals(previousDay, nearbyEntry(listOf(previousDay, otherType), EntryType.Weight, midnight))
        assertEquals(after, nearbyEntry(listOf(after), EntryType.Weight, midnight))
        assertEquals(closer, nearbyEntry(listOf(previousDay, after, closer), EntryType.Weight, midnight))
    }

    @Test
    fun ignoresDifferentTypesUnknownTimesAndEntriesOutsideTheWindow() {
        assertNull(nearbyEntry(listOf(
            entry("too-early", midnight.minusSeconds(1800).minusNanos(1)),
            entry("too-late", midnight.plusSeconds(1800).plusNanos(1)),
            entry("unknown", null),
            entry("other-type", midnight, EntryType.Pumping),
        ), EntryType.Weight, midnight))
    }

    private fun entry(id: String, instant: Instant?, type: EntryType = EntryType.Weight) =
        JournalEntry(id, type, (instant ?: midnight).atOffset(ZoneOffset.ofHours(1)).toLocalDate(), instant, emptyMap(), false)
}
