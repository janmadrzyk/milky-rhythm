package dev.milkyrhythm.journal

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayStatisticsTest {
    private val date = LocalDate.of(2026, 12, 17)

    @Test
    fun usesLocalDatesIncludesDateOnlyAndCountsDiaperScalesIndependently() {
        val entries = listOf(
            entry(EntryType.Diaper, EntryField.Pee to "small", EntryField.Poo to "unspecified"),
            entry(EntryType.Diaper, EntryField.Poo to "medium"),
            entry(EntryType.Breastfeeding, EntryField.LeftMinutes to 4L, EntryField.RightMinutes to 7L),
            entry(EntryType.Breastfeeding, EntryField.LeftMinutes to 3L),
            entry(EntryType.Breastfeeding),
            entry(EntryType.Diaper, EntryField.Pee to "large").copy(date = date.minusDays(1)),
        )
        val day = DayStatistics.forRange(entries, JournalDateRange(date, date)).getValue(date)
        assertEquals(1, day.wetDiapers)
        assertEquals(2, day.dirtyDiapers)
        assertEquals(3, day.breastfeeding.sessions)
        assertEquals("7", day.breastfeeding.leftMinutes.toString())
        assertEquals("7", day.breastfeeding.rightMinutes.toString())
        assertEquals("14", day.breastfeeding.totalMinutes.toString())
    }

    @Test
    fun distinguishesNoSessionsUnknownVolumesZeroAndPartialTotalsBySeries() {
        val known = entry(EntryType.Pumping, EntryField.ExpressedVolume to 45.5)
        val unknown = entry(EntryType.Pumping)
        val bottle = entry(EntryType.Supplement, EntryField.DrunkVolume to 0)
        val day = DayStatistics.from(listOf(known, unknown, bottle))
        assertEquals("45,5", DailySeries.Pumping.value(day)?.formatVolume())
        assertEquals(2, day.pumping.sessions)
        assertEquals(1, day.pumping.missing)
        assertTrue(DailySeries.Pumping.isPartial(day))
        assertEquals("0", DailySeries.Supplement.value(day)?.formatVolume())
        assertEquals(1, day.supplement.sessions)
        assertFalse(DailySeries.Supplement.isPartial(day))
        val unmeasured = DayStatistics.from(listOf(unknown))
        assertNull(unmeasured.pumping.totalMl)
        assertEquals(1, unmeasured.pumping.missing)
        assertEquals(0, unmeasured.supplement.sessions)
        assertEquals("0", unmeasured.supplement.totalMl?.formatVolume())
        val changed = DayStatistics.from(listOf(known.copy(fields = mapOf(EntryField.ExpressedVolume to 50.5)), unknown))
        assertEquals("60", DailyChart.Pumping.axis(listOf(day, unmeasured, changed)).max.formatVolume())
    }

    private fun entry(type: EntryType, vararg fields: Pair<EntryField, Any>) =
        JournalEntry("${type.key}-${fields.contentHashCode()}", type, date, null, mapOf(*fields), false)

    @Test
    fun combinesMixedBottlesWithLegacyVolumesWithoutCountingAnExtraSession() {
        val mixed = entry(EntryType.Supplement, EntryField.FormulaVolume to 30.5, EntryField.SupplementExpressedVolume to 20)
        val oldFormula = entry(EntryType.Supplement, EntryField.DrunkVolume to 10, EntryField.Milk to "formula")
        val oldUnspecified = entry(EntryType.Supplement, EntryField.DrunkVolume to 15)
        val oldUnmeasured = entry(EntryType.Supplement, EntryField.Milk to "expressed")
        val day = DayStatistics.from(listOf(mixed, oldFormula, oldUnspecified, oldUnmeasured))
        assertEquals(4, day.supplement.sessions)
        assertEquals("75,5", day.supplement.totalMl?.formatVolume())
        assertEquals("40,5", day.formula.totalMl?.formatVolume())
        assertEquals("20", day.supplementedExpressed.totalMl?.formatVolume())
        assertEquals(listOf("40,5", "20"), DailyChart.Supplement.series.map { it.value(day)?.formatVolume() })
        assertEquals("15", day.supplementWithoutKind.totalMl?.formatVolume())
        assertTrue(DailySeries.SupplementedExpressed.isPartial(day))
    }
}
