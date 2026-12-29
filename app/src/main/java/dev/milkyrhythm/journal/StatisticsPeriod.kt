package dev.milkyrhythm.journal

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class JournalDateRange(val from: LocalDate, val to: LocalDate) {
    init {
        require(!to.isBefore(from))
    }

    val dayCount: Int get() = Math.toIntExact(ChronoUnit.DAYS.between(from, to) + 1)

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(from) && !date.isAfter(to)
}

sealed interface StatisticsPeriod {
    fun dates(today: LocalDate, entries: List<JournalEntry> = emptyList()): JournalDateRange

    enum class Recent(val days: Int) : StatisticsPeriod {
        Week(7), Month(30), Quarter(90);

        override fun dates(today: LocalDate, entries: List<JournalEntry>) =
            JournalDateRange(today.minusDays(days - 1L), today)
    }

    data class Custom(val range: JournalDateRange) : StatisticsPeriod {
        override fun dates(today: LocalDate, entries: List<JournalEntry>) = range
    }

    data object All : StatisticsPeriod {
        override fun dates(today: LocalDate, entries: List<JournalEntry>): JournalDateRange {
            val activity = entries.filter { it.type != EntryType.Calendar }
            return JournalDateRange(activity.minOfOrNull(JournalEntry::date) ?: today,
                activity.maxOfOrNull(JournalEntry::date) ?: today)
        }
    }
}
