package dev.milkyrhythm.journal

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun JournalEntry.occursOn(date: LocalDate, zone: ZoneId): Boolean {
    val start = instant ?: return this.date == date
    val first = date.atStartOfDay(zone).toInstant()
    val next = date.plusDays(1).atStartOfDay(zone).toInstant()
    return start < next && (start >= first || endInstant?.isAfter(first) == true)
}

internal fun nextCalendarEvent(events: List<JournalEntry>, now: Instant): JournalEntry? =
    events.asSequence().filter { it.type == EntryType.Calendar && it.instant?.isAfter(now) == true }
        .minWithOrNull(compareBy<JournalEntry> { it.instant }.thenBy { it.id })

internal fun calendarCountdown(now: Instant, start: Instant): String {
    val remaining = Duration.between(now, start)
    if (remaining >= Duration.ofDays(2)) return JournalMessage.CalendarInDays.text(remaining.toDays())
    val minutes = remaining.toMinutes().coerceAtLeast(0)
    if (minutes == 0L) return JournalMessage.CalendarInUnderMinute.text()
    return if (minutes < 60) JournalMessage.CalendarInMinutes.text(minutes) else JournalMessage.CalendarInHours.text(minutes / 60, minutes % 60)
}
