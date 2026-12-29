package dev.milkyrhythm.journal

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartAxisTest {
    @Test
    fun usesRoundWholeTicksForVolumesCountsAndSignedWeightChanges() {
        fun labels(min: String, max: String) = ChartAxis.covering(BigDecimal(min), BigDecimal(max)).ticks.map { it.formatVolume() }

        assertEquals(listOf("0", "50", "100", "150"), labels("0", "132.5"))
        assertEquals(listOf("0", "2", "4", "6"), labels("0", "5.2"))
        assertEquals(listOf("-40", "-20", "0", "20", "40", "60"), labels("-30.3", "49.5"))
        assertEquals(listOf("0", "1"), labels("0", "0.5"))
        assertEquals(listOf("0", "1"), labels("0", "0"))
        assertEquals(listOf("-10", "-5", "0"), labels("-9.5", "-0.1"))
    }
}
