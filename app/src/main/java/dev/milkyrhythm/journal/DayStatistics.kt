package dev.milkyrhythm.journal

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.time.LocalDate

internal data class FeedingDay(
    val sessions: Int,
    val leftMinutes: BigInteger?,
    val rightMinutes: BigInteger?,
    val sessionsWithoutDuration: Int,
) {
    val totalMinutes: BigInteger?
        get() = if (leftMinutes == null && rightMinutes == null) null
                else (leftMinutes ?: BigInteger.ZERO) + (rightMinutes ?: BigInteger.ZERO)
}

internal data class VolumeDay(val sessions: Int, val missing: Int, val totalMl: BigDecimal?)

internal data class DayStatistics(
    val wetDiapers: Int,
    val dirtyDiapers: Int,
    val breastfeeding: FeedingDay,
    val pumping: VolumeDay,
    val supplement: VolumeDay,
    val formula: VolumeDay,
    val supplementedExpressed: VolumeDay,
    val supplementWithoutKind: VolumeDay,
    val nursingGapStats: NursingGapStats = NursingGapStats(),
) {
    companion object {
        val Empty = from(emptyList())

        fun forRange(
            entries: List<JournalEntry>, dates: JournalDateRange, gaps: List<NursingGap> = nursingGaps(entries),
        ): Map<LocalDate, DayStatistics> {
            val gapsByDay = gaps.groupBy { it.day }
            return entries.filter { it.date in dates && it.type != EntryType.Weight }.groupBy { it.date }
                .mapValues { (date, day) -> from(day).copy(nursingGapStats = NursingGapStats.from(gapsByDay[date].orEmpty())) }
        }

        fun from(entries: List<JournalEntry>): DayStatistics {
            val types = entries.groupBy { it.type }
            val diapers = types[EntryType.Diaper].orEmpty()
            val feedings = types[EntryType.Breastfeeding].orEmpty()
            val supplements = types[EntryType.Supplement].orEmpty()
            return DayStatistics(
                wetDiapers = diapers.count { EntryField.Pee in it.fields },
                dirtyDiapers = diapers.count { EntryField.Poo in it.fields },
                breastfeeding = FeedingDay(
                    sessions = feedings.size,
                    leftMinutes = minutes(feedings, EntryField.LeftMinutes),
                    rightMinutes = minutes(feedings, EntryField.RightMinutes),
                    sessionsWithoutDuration = feedings.count {
                        it.minutes(EntryField.LeftMinutes) == null && it.minutes(EntryField.RightMinutes) == null
                    },
                ),
                pumping = volume(types[EntryType.Pumping].orEmpty()) { it.amount(EntryField.ExpressedVolume) },
                supplement = volume(supplements) { entry ->
                    entry.amount(EntryField.DrunkVolume) ?: supplementKinds.mapNotNull { entry.amount(it) }.reduceOrNull(BigDecimal::add)
                },
                formula = supplementVolume(supplements, EntryField.FormulaVolume, "formula"),
                supplementedExpressed = supplementVolume(supplements, EntryField.SupplementExpressedVolume, "expressed"),
                supplementWithoutKind = volume(supplements.filter {
                    supplementKinds.none(it.fields::containsKey) && it.fields[EntryField.Milk] !in listOf("formula", "expressed")
                }) { it.amount(EntryField.DrunkVolume) },
            )
        }

        private fun minutes(entries: List<JournalEntry>, field: EntryField): BigInteger? = entries
            .mapNotNull { it.minutes(field) }
            .reduceOrNull(BigInteger::add)

        private fun JournalEntry.minutes(field: EntryField) = (fields[field] as? Number)?.toString()?.toBigIntegerOrNull()

        private fun JournalEntry.amount(field: EntryField) = (fields[field] as? Number)?.toString()?.toBigDecimalOrNull()

        private fun supplementVolume(entries: List<JournalEntry>, field: EntryField, legacyKind: String): VolumeDay =
            volume(entries.filter { field in it.fields || it.fields[EntryField.Milk] == legacyKind }) {
                it.amount(field) ?: it.amount(EntryField.DrunkVolume)
            }

        private fun volume(entries: List<JournalEntry>, amount: (JournalEntry) -> BigDecimal?): VolumeDay {
            val measured = entries.mapNotNull(amount)
            return VolumeDay(
                sessions = entries.size,
                missing = entries.size - measured.size,
                totalMl = if (entries.isEmpty()) BigDecimal.ZERO else measured.reduceOrNull(BigDecimal::add),
            )
        }
    }
}

internal val supplementKinds = listOf(EntryField.FormulaVolume, EntryField.SupplementExpressedVolume)

internal enum class DailySeries(private val labelMessage: JournalMessage, val argb: Int, val fixedColor: Boolean = false) {
    Pee(JournalMessage.Pee, 0xFFFEEF59.toInt(), fixedColor = true),
    Poo(JournalMessage.Poop, 0xFFCF962C.toInt(), fixedColor = true),
    Breastfeeding(JournalMessage.Feeds, 0xFF405E3C.toInt()),
    BreastfeedingDuration(JournalMessage.BreastfeedingDuration, 0xFF405E3C.toInt()),
    Pumping(JournalMessage.Pumping, 0xFF4F4F97.toInt()),
    Supplement(JournalMessage.SupplementalFeeding, 0xFF9A435B.toInt()),
    Formula(JournalMessage.Formula, 0xFFF29B48.toInt(), fixedColor = true),
    SupplementedExpressed(JournalMessage.ExpressedMilk, 0xFF89C9F0.toInt(), fixedColor = true),
    AverageNursingGap(JournalMessage.AverageGap, 0xFF397768.toInt()),
    LongestNursingGap(JournalMessage.LongestGap, 0xFF9A435B.toInt());

    val label: String get() = labelMessage.text()

    fun value(day: DayStatistics): BigDecimal? = when (this) {
        Pee -> day.wetDiapers.toBigDecimal()
        Poo -> day.dirtyDiapers.toBigDecimal()
        Breastfeeding -> day.breastfeeding.sessions.toBigDecimal()
        BreastfeedingDuration -> if (day.breastfeeding.sessions == 0) BigDecimal.ZERO else day.breastfeeding.totalMinutes?.toBigDecimal()
        Pumping -> day.pumping.totalMl
        Supplement -> day.supplement.totalMl
        Formula -> day.formula.totalMl
        SupplementedExpressed -> day.supplementedExpressed.totalMl
        AverageNursingGap -> day.nursingGapStats.averageMinutes
        LongestNursingGap -> day.nursingGapStats.longestMinutes
    }

    fun isPartial(day: DayStatistics): Boolean = when (this) {
        BreastfeedingDuration -> day.breastfeeding.sessionsWithoutDuration > 0
        Pumping -> day.pumping.missing > 0
        Supplement -> day.supplement.missing > 0
        Formula -> day.formula.missing > 0
        SupplementedExpressed -> day.supplementedExpressed.missing > 0
        else -> false
    }
}

internal enum class DailyChart(private val labelMessage: JournalMessage, private val measurementUnit: String, vararg val series: DailySeries) {
    Diapers(JournalMessage.Diapers, "", DailySeries.Pee, DailySeries.Poo),
    Breastfeeding(JournalMessage.Breastfeeding, "", DailySeries.Breastfeeding),
    BreastfeedingDuration(JournalMessage.BreastfeedingDuration, "min", DailySeries.BreastfeedingDuration),
    Pumping(JournalMessage.Pumping, "ml", DailySeries.Pumping),
    Supplement(JournalMessage.SupplementalFeeding, "ml", DailySeries.Formula, DailySeries.SupplementedExpressed),
    NursingGaps(JournalMessage.GapsBetweenBreastfeeds, "min", DailySeries.AverageNursingGap, DailySeries.LongestNursingGap);

    val label: String get() = labelMessage.text()

    val unit: String get() = when (this) {
        Diapers -> JournalMessage.ItemCount.text()
        Breastfeeding -> JournalMessage.FewSessions.text()
        else -> measurementUnit
    }

    fun axis(days: Collection<DayStatistics>): ChartAxis {
        val max = days.asSequence().flatMap { day -> series.asSequence().mapNotNull { it.value(day) } }
            .maxOrNull() ?: BigDecimal.ZERO
        return ChartAxis.covering(BigDecimal.ZERO, max)
    }
}

internal fun BigDecimal.fractionOf(scale: BigDecimal): Float = divide(scale, MathContext.DECIMAL64).toFloat()
