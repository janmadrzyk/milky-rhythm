package dev.milkyrhythm.journal

import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal enum class MilkReference(private val title: JournalMessage, private val description: JournalMessage? = null) {
    Off(JournalMessage.MilkReferenceOff),
    BreastMilk(JournalMessage.MilkReferenceBreastMilk, JournalMessage.BreastMilkReferenceCaption),
    Formula(JournalMessage.FormulaMilk, JournalMessage.FormulaReferenceCaption);

    val label: String get() = title.text()
    val caption: String get() = description?.text().orEmpty()
}

internal data class DailyMilkReference(
    val weightDate: LocalDate,
    val weightGrams: Long,
    val ageDays: Long,
    val lowMl: BigDecimal,
    val highMl: BigDecimal,
)

internal data class MilkReferenceBucket(val days: Map<LocalDate, DailyMilkReference>) {
    val lowMl = days.values.fold(BigDecimal.ZERO) { total, day -> total + day.lowMl }
    val highMl = days.values.fold(BigDecimal.ZERO) { total, day -> total + day.highMl }

    fun gramsPerFeeding(feedingsPerDay: Int): BigDecimal =
        lowMl.divide(days.size.toBigDecimal() * feedingsPerDay.toBigDecimal(), MathContext.DECIMAL128)
}

internal val currentDayFeedingScenarios = listOf(8, 10, 12)

internal data class FeedingSessionReference(val feedings: Int, val grams: BigDecimal, val scenario: Boolean = false)

internal fun feedingSessionReferences(
    buckets: Map<LocalDate, MilkReferenceBucket>, entries: Collection<List<JournalEntry>>,
    today: LocalDate, grouping: ChartGrouping,
): Map<LocalDate, List<FeedingSessionReference>> {
    val counts = entries.asSequence().flatten().filter { it.type == EntryType.Breastfeeding }
        .groupingBy(JournalEntry::date).eachCount()
    return buckets.mapNotNull { (start, bucket) ->
        if (grouping == ChartGrouping.Days && start == today) {
            return@mapNotNull start to currentDayFeedingScenarios.map {
                FeedingSessionReference(it, bucket.gramsPerFeeding(it), scenario = true)
            }
        }
        // Compare only completed days with recorded breastfeeds on both sides of the calculation.
        val days = bucket.days.filterKeys { it < today && counts[it] != null }
        val sessions = days.keys.sumOf { counts.getValue(it) }
        if (sessions == 0) null
        else {
            val milk = days.values.fold(BigDecimal.ZERO) { total, day -> total + day.lowMl }
            start to listOf(FeedingSessionReference(sessions, milk.divide(sessions.toBigDecimal(), MathContext.DECIMAL128)))
        }
    }.toMap()
}

internal fun milkReferenceBuckets(
    reference: MilkReference, birth: LocalDate?, entries: List<JournalEntry>, buckets: List<JournalDateRange>,
): Map<LocalDate, MilkReferenceBucket> {
    if (reference == MilkReference.Off || birth == null) return emptyMap()
    val lastAge = birth.plusMonths(6)
    val firstAge = if (reference == MilkReference.Formula) birth.plusDays(7) else birth.plusMonths(1)
    val weights = entries.filter { it.weightGrams != null && it.date >= birth }
        .sortedWith(JournalEntry.newestFirst).distinctBy(JournalEntry::date).asReversed()
    val studyPoints = listOf(1L to 135, 3L to 126, 6L to 107)

    return buildMap {
        for (bucket in buckets) {
            if (bucket.from < firstAge || bucket.to > lastAge) continue
            val days = buildMap {
                for (offset in 0 until bucket.dayCount) {
                    val date = bucket.from.plusDays(offset.toLong())
                    val match = weights.binarySearchBy(date) { it.date }
                    val weight = weights.getOrNull(if (match >= 0) match else -match - 2) ?: continue
                    val grams = requireNotNull(weight.weightGrams)
                    val kg = BigDecimal.valueOf(grams, 3)
                    val rates = if (reference == MilkReference.Formula) 150.toBigDecimal() to 200.toBigDecimal()
                    else {
                        val (start, end) = studyPoints.zipWithNext().first { (_, next) -> date <= birth.plusMonths(next.first) }
                        val startDate = birth.plusMonths(start.first)
                        val span = ChronoUnit.DAYS.between(startDate, birth.plusMonths(end.first)).toBigDecimal()
                        val elapsed = ChronoUnit.DAYS.between(startDate, date).toBigDecimal()
                        val rate = start.second.toBigDecimal() + ((end.second - start.second).toBigDecimal() * elapsed)
                            .divide(span, MathContext.DECIMAL128)
                        rate to rate
                    }
                    put(date, DailyMilkReference(weight.date, grams, ChronoUnit.DAYS.between(birth, date),
                        rates.first * kg, rates.second * kg))
                }
            }
            if (days.size == bucket.dayCount) put(bucket.from, MilkReferenceBucket(days))
        }
    }
}
