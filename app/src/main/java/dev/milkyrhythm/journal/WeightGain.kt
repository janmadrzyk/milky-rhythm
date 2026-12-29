package dev.milkyrhythm.journal

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal data class WeightGain(
    val previous: LocalDate,
    val end: LocalDate,
    val previousGrams: BigDecimal,
    val endGrams: BigDecimal,
) {
    val start: LocalDate get() = previous.plusDays(1)
    val totalGrams: BigDecimal get() = endGrams - previousGrams
    val estimated: Boolean get() = start != end
    val dailyGrams: BigDecimal get() = totalGrams.divide(ChronoUnit.DAYS.between(previous, end).toBigDecimal(), MathContext.DECIMAL128)
}

internal fun dailyWeightGains(entries: List<JournalEntry>): List<WeightGain> = entries
    .mapNotNull { entry -> entry.weightGrams?.let { entry.date to it.toBigDecimal() } }
    .groupBy({ it.first }, { it.second })
    .toSortedMap()
    .map { (date, grams) -> date to grams.reduce(BigDecimal::add).divide(grams.size.toBigDecimal(), MathContext.DECIMAL128) }
    .zipWithNext { (previous, previousGrams), (end, endGrams) -> WeightGain(previous, end, previousGrams, endGrams) }

internal fun BigDecimal.formatWeightChange(): String {
    val rounded = setScale(1, RoundingMode.HALF_UP)
    return (if (rounded.signum() > 0) "+" else "") + rounded.formatVolume()
}
