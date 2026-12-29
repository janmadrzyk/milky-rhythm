package dev.milkyrhythm.journal

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoJournalTest {
    @Test
    fun coversTwoCalendarMonthsWithDailyWeightsAndVariedFeeds() {
        val today = LocalDate.of(2028, 3, 1)
        val profile = DemoJournal.profile(today)
        val through = profile.date.plusMonths(2)
        val age = ChronoUnit.DAYS.between(profile.date, through).toInt()
        val days = (0..age).map { day -> DemoJournal.entries(profile.date, day) }
        val entries = days.flatten()

        assertEquals(ChildSex.Boy, profile.sex)
        assertTrue(through < today)
        assertEquals(entries.size, entries.map(DemoEntry::id).distinct().size)
        for ((day, events) in days.withIndex()) {
            val weight = events.single { it.type == EntryType.Weight }
            assertEquals(profile.date.plusDays(day.toLong()), weight.date)
            val feeds = events.filter { it.type == EntryType.Breastfeeding }
            assertTrue(feeds.size in 7..11)
            assertTrue(feeds.any { "weightDifferenceGrams" in it.fields })
            assertTrue(feeds.any { "weightDifferenceGrams" !in it.fields })
            assertTrue(events.any { it.type == EntryType.Diaper })
        }
        val weights = entries.filter { it.type == EntryType.Weight }.map { it.fields.getValue("weightGrams") as Long }
        assertEquals(profile.weightGrams, weights.first())
        assertTrue(weights[3] < weights[0])
        assertTrue(weights[14] >= weights[0])
        assertTrue(weights.last() in 5000L..5300L)
        val supplements = entries.filter { it.type == EntryType.Supplement }
        assertTrue(supplements.any { "formulaMl" in it.fields })
        assertTrue(supplements.any { "expressedMl" in it.fields })
        assertTrue(entries.any { it.type == EntryType.Pumping })
        assertEquals(days[29], DemoJournal.entries(profile.date, 29))
        assertTrue(days.chunked(DemoJournal.daysPerBatch).all { group -> group.sumOf(List<DemoEntry>::size) < 499 })
    }
}
