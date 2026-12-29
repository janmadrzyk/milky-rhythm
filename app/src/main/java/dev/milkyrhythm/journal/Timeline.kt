package dev.milkyrhythm.journal

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

enum class TimelineLayer(private val labelMessage: JournalMessage) {
    Diapers(JournalMessage.Diapers), Breastfeeding(JournalMessage.Breastfeeding), Pumping(JournalMessage.Pumping), Supplement(JournalMessage.SupplementalFeeding),
    Other(JournalMessage.OtherEvent);

    val label: String get() = labelMessage.text()
}

data class TimelineFocus(val entryId: String, val date: LocalDate, val instant: Instant?)

internal enum class TimelineLane(
    private val labelMessage: JournalMessage,
    val layer: TimelineLayer,
    val type: EntryType,
    val diaperField: EntryField? = null,
) {
    Pee(JournalMessage.Pee, TimelineLayer.Diapers, EntryType.Diaper, EntryField.Pee),
    Poo(JournalMessage.Poop, TimelineLayer.Diapers, EntryType.Diaper, EntryField.Poo),
    Breastfeeding(JournalMessage.Breastfeeding, TimelineLayer.Breastfeeding, EntryType.Breastfeeding),
    Pumping(JournalMessage.Pumping, TimelineLayer.Pumping, EntryType.Pumping),
    Supplement(JournalMessage.SupplementalFeeding, TimelineLayer.Supplement, EntryType.Supplement),
    Other(JournalMessage.OtherEvent, TimelineLayer.Other, EntryType.Other);

    fun includesType(entryType: EntryType): Boolean =
        entryType == type || (this == Other && entryType == EntryType.Calendar)

    val label: String get() = labelMessage.text()
}

internal enum class TimelineMilk(val fieldValue: String, private val labelMessage: JournalMessage) {
    Expressed("expressed", JournalMessage.ExpressedMilk), Formula("formula", JournalMessage.FormulaMilk), Unknown("", JournalMessage.TypeNotSpecified);

    val label: String get() = labelMessage.text()
}

internal data class TimelineEvent(
    val entry: JournalEntry,
    val lane: TimelineLane,
    val time: LocalTime?,
    val position: ClosedFloatingPointRange<Float>? = null,
    val end: ZonedDateTime? = null,
) {
    val notes: List<Pair<String, String>>
        get() = listOfNotNull(
            (entry.fields[EntryField.Note] as? String)?.takeIf { it.isNotBlank() }?.let { JournalMessage.Note.text() to it },
            entry.imported.note?.takeIf { it.isNotBlank() }?.let { JournalMessage.SourceNote.text() to it },
        )

    val dayFraction: Float?
        get() = position?.start ?: time?.toNanoOfDay()?.div(86_400_000_000_000.0)?.toFloat()

    val endFraction: Float?
        get() = position?.endInclusive ?: dayFraction

    val pumpDevice: PumpDevice
        get() = PumpDevice.entries.firstOrNull { it.key == entry.fields[EntryField.PumpingDevice] } ?: PumpDevice.Unspecified

    val milk: TimelineMilk?
        get() = if (lane != TimelineLane.Supplement) null else {
            val split = splitAmounts
            if (split.isNotEmpty()) split.singleOrNull()?.first
            else TimelineMilk.entries.find { it.fieldValue == entry.fields[EntryField.Milk] } ?: TimelineMilk.Unknown
        }

    val splitAmounts: List<Pair<TimelineMilk, String>>
        get() = if (lane != TimelineLane.Supplement) emptyList() else listOfNotNull(
            volume(EntryField.FormulaVolume)?.let { TimelineMilk.Formula to it },
            volume(EntryField.SupplementExpressedVolume)?.let { TimelineMilk.Expressed to it },
        )

    private val volumeField: EntryField?
        get() = when (lane) {
            TimelineLane.Pumping -> EntryField.ExpressedVolume
            TimelineLane.Supplement -> EntryField.DrunkVolume
            else -> null
        }

    private fun volume(field: EntryField): String? = entry.fields[field]?.let(field::display)

    val valueLabel: String?
        get() = if (lane == TimelineLane.Breastfeeding) {
            entry.nursingMinutes.takeIf { it.isNotEmpty() }?.let { minutes -> "${minutes.sumOf { it.toBigInteger() }} min" }
        } else {
            volumeField?.let(::volume)
        }

    private val weightDifferenceLabel: String?
        get() {
            if (lane != TimelineLane.Breastfeeding) return null
            val field = EntryField.WeightDifference
            val grams = entry.fields[field] as? Number ?: return null
            val sign = if (grams.toLong() > 0) "+" else ""
            return sign + field.display(grams)
        }

    val plotLabel: String?
        get() = listOfNotNull(valueLabel, weightDifferenceLabel).joinToString("\n").takeIf { it.isNotEmpty() }

    val glyph: String
        get() = if (entry.isEmptyDiaper) "○" else if (lane == TimelineLane.Pumping) pumpDevice.marker else when (entry.fields[lane.diaperField]) {
            "small" -> "•"
            "medium" -> "••"
            "large" -> "•••"
            "unspecified" -> "?"
            else -> "◆"
        }

    fun quantities(): List<String> {
        if (entry.isEmptyDiaper) return listOf(JournalMessage.EmptyDiaper.text())
        val diaper = lane.diaperField
        if (diaper != null) {
            return entry.fields[diaper]?.let { listOf("${diaper.label} · ${diaper.display(it)}") }.orEmpty()
        }
        val split = splitAmounts
        if (split.isNotEmpty()) return split.map { (kind, amount) -> "${kind.label} · $amount" }
        return when (lane) {
            TimelineLane.Breastfeeding -> listOf(EntryField.LeftMinutes, EntryField.RightMinutes).mapNotNull { field ->
                entry.fields[field]?.let { "${field.label} · ${field.display(it)}" }
            }.ifEmpty { listOf(JournalMessage.NoDurationRecorded.text()) } + listOfNotNull(
                weightDifferenceLabel?.let { "${EntryField.WeightDifference.label} · $it" },
            )
            TimelineLane.Pumping, TimelineLane.Supplement -> listOfNotNull(
                requireNotNull(volumeField).let { field ->
                    volume(field)?.let { "${field.label} · $it" } ?: JournalMessage.NoAmountRecorded.text()
                },
                milk?.let { JournalMessage.MilkTypeWithValue.text(it.label) },
                JournalMessage.BreastPumpWithValue.text(pumpDevice.label).takeIf { lane == TimelineLane.Pumping },
            )
            TimelineLane.Other -> if (entry.type == EntryType.Calendar) listOf(entry.displayTitle) else emptyList()
            else -> emptyList()
        }
    }
}

internal fun timelineEvents(entries: List<JournalEntry>, lane: TimelineLane, zone: ZoneId): List<TimelineEvent> =
    entries.asSequence()
        .filter(lane::includes)
        .map { TimelineEvent(it, lane, it.instant?.atZone(zone)?.toLocalTime()) }
        .sortedWith(compareBy<TimelineEvent> { it.time == null }.thenBy { it.time }.thenBy { it.entry.id })
        .toList()

private val diaperScales = setOf("small", "medium", "large", "unspecified")

private fun TimelineLane.includes(entry: JournalEntry): Boolean =
    includesType(entry.type) && (diaperField == null || entry.fields[diaperField] in diaperScales ||
        (this == TimelineLane.Pee && entry.isEmptyDiaper))

internal class TimelineDay(private val date: LocalDate, private val zone: ZoneId) {
    private val start = date.atStartOfDay(zone)
    private val end = date.plusDays(1).atStartOfDay(zone)
    private val first = start.toInstant()
    private val last = end.toInstant()
    private val nanos = Duration.between(first, last).toNanos().toDouble()

    val ticks: List<Pair<Float, String>> = buildList {
        var hour = start
        while (hour.isBefore(end)) {
            add(fraction(hour.toInstant()) to hour.format(timeFormat))
            hour = hour.plusHours(1)
        }
        add(1f to "24:00")
    }

    fun currentTimeFraction(now: Instant): Float? = if (now >= first && now < last) fraction(now) else null

    fun events(entries: List<JournalEntry>, lane: TimelineLane): List<TimelineEvent> = entries.asSequence()
        .filter(lane::includes)
        .mapNotNull { entry ->
            val began = entry.instant
            if (began == null) {
                return@mapNotNull if (entry.date == date) TimelineEvent(entry, lane, null) else null
            }
            if (began >= last) return@mapNotNull null
            val ended = entry.timelineEnd(began)
            if (began < first && (ended == null || ended <= first)) return@mapNotNull null
            val from = fraction(maxOf(began, first))
            val to = ended?.let { fraction(minOf(it, last)) } ?: from
            TimelineEvent(entry, lane, began.atZone(zone).toLocalTime(), from..to, ended?.atZone(zone))
        }
        .sortedWith(compareBy<TimelineEvent> { it.dayFraction == null }.thenBy { it.dayFraction }.thenBy { it.entry.id })
        .toList()

    private fun fraction(time: Instant): Float = (Duration.between(first, time).toNanos() / nanos).toFloat()
}

internal fun JournalEntry.timelineEnd(start: Instant): Instant? = when (type) {
    EntryType.Pumping -> imported.pumpingEnd?.takeIf { it > start }
    EntryType.Supplement -> endAfterMinutes(start, listOfNotNull(imported.bottleMinutes))
    EntryType.Breastfeeding -> endAfterMinutes(start, nursingMinutes)
    EntryType.Other, EntryType.Calendar -> endInstant?.takeIf { it > start }
    else -> null
}

private val JournalEntry.nursingMinutes: List<Long>
    get() = listOf(EntryField.LeftMinutes, EntryField.RightMinutes).mapNotNull { field ->
        (fields[field] as? Number)?.toString()?.toLongOrNull()?.takeIf { it > 0 }
    }

private fun endAfterMinutes(start: Instant, minutes: List<Long>): Instant? = runCatching {
    minutes.filter { it > 0 }.fold(start) { end, amount -> end.plus(amount, ChronoUnit.MINUTES) }
        .takeIf { it > start }
}.getOrNull()

internal data class TimelineMarkerGroup(val start: Float, val end: Float, val events: List<TimelineEvent>)

internal fun timelineMarkerGroups(
    orderedEvents: List<TimelineEvent>,
    startInset: Float,
    axisWidth: Float,
    targetWidth: Float,
): List<TimelineMarkerGroup> = buildList {
    var clusterStart = 0f
    var clusterEnd = 0f
    var cluster = mutableListOf<TimelineEvent>()
    for (event in orderedEvents) {
        val fraction = event.dayFraction ?: continue
        val center = startInset + fraction * axisWidth
        val start = center - targetWidth / 2
        if (cluster.isEmpty() || start >= clusterEnd) {
            if (cluster.isNotEmpty()) add(TimelineMarkerGroup(clusterStart, clusterEnd, cluster))
            cluster = mutableListOf()
            clusterStart = start
        }
        cluster.add(event)
        val end = startInset + requireNotNull(event.endFraction) * axisWidth + targetWidth / 2
        clusterEnd = if (cluster.size == 1) end else maxOf(clusterEnd, end)
    }
    if (cluster.isNotEmpty()) add(TimelineMarkerGroup(clusterStart, clusterEnd, cluster))
}

internal fun timelineLabelTops(labels: List<Pair<Float, Float>>, height: Float, gap: Float): List<Float> {
    val tops = mutableListOf<Float>()
    var nextTop = 0f
    var usedHeight = 0f
    for ((center, labelHeight) in labels) {
        if (usedHeight + labelHeight > height) break
        val top = maxOf(nextTop, center - labelHeight / 2f)
        tops.add(top)
        nextTop = top + labelHeight + gap
        usedHeight += labelHeight + gap
    }
    var bottom = height
    for (index in tops.indices.reversed()) {
        tops[index] = minOf(tops[index], bottom - labels[index].second)
        bottom = tops[index] - gap
    }
    return tops
}
