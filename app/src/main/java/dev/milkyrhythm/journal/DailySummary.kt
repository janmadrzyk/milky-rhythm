package dev.milkyrhythm.journal

import java.math.BigDecimal
import java.time.LocalDate

internal data class DailySummary(
    val wetDiapers: Int,
    val dirtyDiapers: Int,
    val breastfeedings: Int,
    val supplements: Int,
    val expressedMl: BigDecimal?,
    val pumpingWithoutVolume: Int,
    val latestFeeding: JournalEntry?,
    val latestWeight: JournalEntry?,
) {
    companion object {
        fun from(entries: List<JournalEntry>, today: LocalDate): DailySummary {
            val day = DayStatistics.from(entries.filter { it.date == today })
            return DailySummary(
                wetDiapers = day.wetDiapers,
                dirtyDiapers = day.dirtyDiapers,
                breastfeedings = day.breastfeeding.sessions,
                supplements = day.supplement.sessions,
                expressedMl = day.pumping.totalMl,
                pumpingWithoutVolume = day.pumping.missing,
                latestFeeding = latestFeeding(entries, EntryType.Breastfeeding, EntryType.Supplement),
                latestWeight = entries.asSequence()
                    .filter { it.weightGrams != null }
                    .minWithOrNull(JournalEntry.newestFirst),
            )
        }
    }
}

internal fun latestFeeding(entries: List<JournalEntry>, vararg types: EntryType): JournalEntry? = entries.asSequence()
    .filter { it.type in types }
    .minWithOrNull(JournalEntry.newestFirst)
