package dev.milkyrhythm.journal

import java.time.Duration
import java.time.Instant

private val warningWindow = Duration.ofMinutes(30)

internal fun nearbyEntry(entries: List<JournalEntry>, type: EntryType, instant: Instant): JournalEntry? =
    entries.asSequence()
        .filter { it.type == type }
        .mapNotNull { entry -> entry.instant?.let { entry to Duration.between(instant, it).abs() } }
        .filter { (_, difference) -> difference <= warningWindow }
        .minByOrNull { (_, difference) -> difference }?.first
