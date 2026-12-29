package dev.milkyrhythm.journal

import java.math.BigDecimal
import java.math.MathContext

private class FeedingMeasurements(entries: List<JournalEntry>) {
    val sessions = entries.count { it.type == EntryType.Breastfeeding }
    val samples = entries.mapNotNull { entry ->
        if (entry.type == EntryType.Breastfeeding) (entry.fields[EntryField.WeightDifference] as? Number)?.toLong()
        else null
    }
    val enough = sessions > 0 && samples.size.toLong() * 2 >= sessions
    val measured = samples.fold(BigDecimal.ZERO) { sum, grams -> sum + grams.toBigDecimal() }
    val average = if (enough) measured.divide(samples.size.toBigDecimal(), MathContext.DECIMAL128) else null
    val estimatedPart = average?.multiply((sessions - samples.size).toBigDecimal())
}

internal data class MilkIntake(
    val weighedMl: BigDecimal,
    val estimatedMl: BigDecimal,
    val formulaMl: BigDecimal,
    val expressedMl: BigDecimal,
    val uncategorizedMl: BigDecimal,
    val hasUnknownAmount: Boolean,
) {
    val plottedMl: BigDecimal get() = weighedMl + estimatedMl + formulaMl + expressedMl + uncategorizedMl
}

internal data class FeedingChartPeriod(
    val sessions: Int,
    val samples: List<Long>,
    val average: BigDecimal?,
    val intake: MilkIntake?,
    val averageSampleCount: Int = 0,
) {
    val partial: Boolean get() = samples.size < sessions

    companion object {
        fun from(entries: List<JournalEntry>): FeedingChartPeriod {
            val days = entries.filter { it.type == EntryType.Breastfeeding || it.type == EntryType.Supplement }
                .groupBy(JournalEntry::date).values
            val measurements = days.map(::FeedingMeasurements)
            val allSamples = measurements.flatMap { it.samples }
            val qualified = measurements.filter { it.enough }.flatMap { it.samples }
            val average = if (qualified.isEmpty()) null else qualified.fold(BigDecimal.ZERO) { sum, value ->
                sum + value.toBigDecimal()
            }.divide(qualified.size.toBigDecimal(), MathContext.DECIMAL128)
            val intake = if (days.isEmpty() || measurements.any {
                    it.sessions > 0 && (it.average == null || it.average.signum() < 0)
                }) null else {
                val volumes = DayStatistics.from(entries)
                MilkIntake(
                    measurements.fold(BigDecimal.ZERO) { sum, day -> sum + day.measured },
                    measurements.fold(BigDecimal.ZERO) { sum, day -> sum + (day.estimatedPart ?: BigDecimal.ZERO) },
                    volumes.formula.totalMl ?: BigDecimal.ZERO,
                    volumes.supplementedExpressed.totalMl ?: BigDecimal.ZERO,
                    volumes.supplementWithoutKind.totalMl ?: BigDecimal.ZERO,
                    volumes.supplement.missing > 0,
                )
            }
            return FeedingChartPeriod(measurements.sumOf { it.sessions }, allSamples, average, intake, qualified.size)
        }
    }
}
