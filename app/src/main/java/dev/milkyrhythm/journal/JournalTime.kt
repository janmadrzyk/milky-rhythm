package dev.milkyrhythm.journal

import java.time.LocalTime

internal fun defaultEntryTime(time: LocalTime): LocalTime =
    LocalTime.of(time.hour, time.minute - time.minute % 5)

internal fun isJournalNight(time: LocalTime): Boolean = time.hour >= 20 || time.hour < 6

internal fun shouldReturnHome(backgroundMillis: Long): Boolean = backgroundMillis >= 5 * 60_000L

internal fun EntryDraft.shiftTimeBy(minutes: Long, now: LocalTime): EntryDraft {
    val shifted = date.atTime(time ?: defaultEntryTime(now)).plusMinutes(minutes)
    return copy(date = shifted.toLocalDate(), time = shifted.toLocalTime())
}
