package dev.milkyrhythm.journal

import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhoWeightForAgeTest {
    private val reference = WhoWeightForAge.read(File("src/main/res/raw/who_wfa_girls_2006_v1.csv").reader())

    @Test
    fun percentilesMatchOfficialExpandedTablesAtBirthAndBetweenMonths() {
        // Expected weights are the independently published P3, P50, P85 and P97 columns (kg to g).
        val examples = listOf(
            Triple(0L, 2440L, 3.0),
            Triple(0L, 3232L, 50.0),
            Triple(0L, 4166L, 97.0),
            Triple(17L, 4257L, 85.0),
            Triple(45L, 4674L, 50.0),
            Triple(73L, 4261L, 3.0),
            Triple(109L, 7832L, 97.0),
            Triple(1856L, 18389L, 50.0),
        )
        for ((day, grams, expected) in examples) {
            assertEquals("day $day, $grams g", expected, requireNotNull(reference.percentile(day, grams)), 0.06)
        }
    }

    @Test
    fun boysPercentilesMatchTheOfficialExpandedTable() {
        val boys = WhoWeightForAge.read(File("src/main/res/raw/who_wfa_boys_2006_v1.csv").reader())
        val examples = listOf(
            Triple(0L, 2507L, 3.0),
            Triple(0L, 3346L, 50.0),
            Triple(45L, 5748L, 85.0),
            Triple(109L, 8352L, 97.0),
            Triple(1856L, 18497L, 50.0),
        )
        for ((day, grams, expected) in examples) {
            assertEquals("day $day, $grams g", expected, requireNotNull(boys.percentile(day, grams)), 0.06)
        }
    }

    @Test
    fun curvesMatchOfficialTableToTheGram() {
        assertEquals(2.440, reference.weightAtZScore(0, -1.880793608), 0.00055)
        assertEquals(3.232, reference.weightAtZScore(0, 0.0), 0.00055)
        assertEquals(5.359, reference.weightAtZScore(45, 1.036433389), 0.00055)
        assertEquals(7.832, reference.weightAtZScore(109, 1.880793608), 0.00055)
    }

    @Test
    fun usesCalendarDaysAndRejectsUnsupportedAgesAndTails() {
        val birth = LocalDate.of(2024, 2, 29)
        assertEquals(0L, WhoWeightForAge.ageDays(birth, birth))
        assertEquals(17L, WhoWeightForAge.ageDays(birth, LocalDate.of(2024, 3, 17)))
        assertTrue(reference.supports(1856))
        assertNull(reference.percentile(-1, 3500))
        assertNull(reference.percentile(1857, 3500))
        assertNull(reference.percentile(0, 1800))
        assertNull(reference.percentile(0, 5200))
    }
}
