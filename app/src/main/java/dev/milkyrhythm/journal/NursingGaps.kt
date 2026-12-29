package dev.milkyrhythm.journal

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.LocalDate

internal data class NursingGap(val day: LocalDate, val seconds: Long, val sameDay: Boolean)

internal fun nursingGaps(entries: List<JournalEntry>): List<NursingGap> = entries.asSequence()
    .filter { it.type == EntryType.Breastfeeding }
    .mapNotNull { entry -> entry.instant?.let { entry.date to it } }
    .sortedBy { it.second }
    .zipWithNext { start, end ->
        NursingGap(end.first, Duration.between(start.second, end.second).seconds, start.first == end.first)
    }.toList()

internal data class NursingGapStats(val averageMinutes: BigDecimal? = null, val longestMinutes: BigDecimal? = null) {
    companion object {
        fun from(gaps: List<NursingGap>): NursingGapStats {
            val sameDay = gaps.filter { it.sameDay }
            val average = if (sameDay.isEmpty()) null else sameDay.fold(BigDecimal.ZERO) { sum, gap ->
                sum + gap.seconds.toBigDecimal()
            }.divide((60L * sameDay.size).toBigDecimal(), 0, RoundingMode.HALF_UP)
            val longest = gaps.maxOfOrNull { it.seconds }?.toBigDecimal()
                ?.divide(60.toBigDecimal(), 0, RoundingMode.HALF_UP)
            return NursingGapStats(average, longest)
        }
    }
}
