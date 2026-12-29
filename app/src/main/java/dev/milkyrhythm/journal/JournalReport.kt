package dev.milkyrhythm.journal

import java.time.LocalDate
import java.time.ZoneId

internal data class JournalReport(
    val dates: JournalDateRange,
    val zone: ZoneId,
    val birthDate: LocalDate?,
    val childSex: ChildSex?,
    val entries: List<JournalEntry>,
    val sourceNotice: String?,
    val continuingEntries: List<JournalEntry> = emptyList(),
    val feedingGaps: List<NursingGap> = nursingGaps(entries),
) {
    val detailEntries: List<JournalEntry> get() = continuingEntries + entries

    val filename: String get() = "Milky_Rhythm_${dates.from}_${dates.to}.pdf"

    companion object {
        fun capture(state: JournalState, dates: JournalDateRange): JournalReport {
            val zone = requireNotNull(state.zone)
            val first = dates.from.atStartOfDay(zone).toInstant()
            val order = compareBy<JournalEntry> { it.date }.thenBy { it.instant == null }.thenBy { it.instant }
                .thenBy { it.imported.order ?: Long.MAX_VALUE }.thenBy { it.id }
            val activity = state.entries.filter { it.type != EntryType.Calendar }
            val continuing = activity.filter { entry ->
                val start = entry.instant ?: return@filter false
                entry.date < dates.from && start < first && entry.timelineEnd(start)?.isAfter(first) == true
            }
            return JournalReport(
                dates = dates,
                zone = zone,
                birthDate = state.birthDate,
                childSex = state.childSex,
                entries = activity.filter { it.date in dates }.sortedWith(order),
                sourceNotice = reportSourceNotice(state.fromCache, state.pending),
                continuingEntries = continuing.sortedWith(order),
                feedingGaps = nursingGaps(state.entries).filter { it.day in dates },
            )
        }
    }
}

internal data class ReportTimelineDay(
    val date: LocalDate,
    val ticks: List<Pair<Float, String>>,
    val rows: Map<TimelineLane, List<TimelineEvent>>,
)

internal fun JournalReport.timelineDays(): List<ReportTimelineDay> {
    val entriesByDate = sortedMapOf<LocalDate, MutableList<JournalEntry>>()
    for (entry in detailEntries) {
        if (entry.type == EntryType.Weight) continue
        val start = entry.instant
        val first = start?.atZone(zone)?.toLocalDate() ?: entry.date
        val last = start?.let(entry::timelineEnd)?.minusNanos(1)?.atZone(zone)?.toLocalDate() ?: first
        var date = first.coerceAtLeast(dates.from)
        val through = last.coerceAtMost(dates.to)
        while (date <= through) {
            entriesByDate.getOrPut(date, ::mutableListOf).add(entry)
            if (date == through) break
            date = date.plusDays(1)
        }
    }
    return entriesByDate.map { (date, entries) ->
        val day = TimelineDay(date, zone)
        ReportTimelineDay(date, day.ticks, TimelineLane.entries.associateWith { day.events(entries, it) })
    }
}

internal fun JournalEntry.reportTimeSpan(zone: ZoneId): String {
    val start = instant ?: return JournalMessage.TimeUnknown.text()
    val hour = start.atZone(zone).format(timeFormat)
    val end = timelineEnd(start)?.atZone(zone) ?: return hour
    val endHour = end.format(timeFormat)
    val endLabel = if (end.toLocalDate() == start.atZone(zone).toLocalDate()) endHour
        else "${end.toLocalDate().displayDate()} $endHour"
    return "$hour – $endLabel"
}

internal fun reportSourceNotice(fromCache: Boolean, pending: Boolean): String? = when {
    fromCache && pending -> JournalMessage.ReportCacheWithPendingChanges.text()
    fromCache -> JournalMessage.ReportCachedData.text()
    pending -> JournalMessage.ReportPendingChanges.text()
    else -> null
}
