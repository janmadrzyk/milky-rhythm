package dev.milkyrhythm.journal

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalLanguageTest {
    @Test
    fun labelsDatesAndAmountsFollowPhoneLanguage() {
        val originalLocale = JournalLanguage.locale
        val date = LocalDate.of(2026, 12, 5)
        try {
            JournalLanguage.followPhoneLocale(Locale.forLanguageTag("pl-PL"))
            assertEquals("Odciąganie", EntryType.Pumping.label)
            assertEquals("Nieokreślony", EntryField.PumpingDevice.choices["unspecified"])
            assertEquals("5 grudnia 2026", date.displayDate())
            assertEquals("12,5", "12.5".toBigDecimal().formatVolume())

            JournalLanguage.followPhoneLocale(Locale.US)
            assertEquals("Pumping", EntryType.Pumping.label)
            assertEquals("Unspecified", EntryField.PumpingDevice.choices["unspecified"])
            assertEquals("December 5, 2026", date.displayDate())
            assertEquals("12.5", "12.5".toBigDecimal().formatVolume())
            assertEquals(12.5, EntryField.ExpressedVolume.parse("12,5"))
            assertEquals(12.5, EntryField.ExpressedVolume.parse("12.5"))
            assertTrue(requireNotNull(reportSourceNotice(fromCache = true, pending = false)).contains("downloaded"))

            JournalLanguage.followPhoneLocale(Locale.FRANCE)
            assertEquals("Pumping", EntryType.Pumping.label)
        } finally {
            JournalLanguage.followPhoneLocale(originalLocale)
        }
    }
}
