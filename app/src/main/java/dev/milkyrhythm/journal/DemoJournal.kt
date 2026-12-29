package dev.milkyrhythm.journal

import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt
import kotlin.random.Random

internal data class DemoEntry(val id: String, val type: EntryType, val date: LocalDate, val time: LocalTime, val fields: Map<String, Any>)

internal object DemoJournal {
    const val daysPerBatch = 14
    private const val birthWeight = 3430L

    fun profile(today: LocalDate) = ChildProfile("Oliver", today.minusDays(1).minusMonths(2), ChildSex.Boy, birthWeight)

    private val weightAnchors = mapOf(0 to 3430, 3 to 3204, 7 to 3326, 12 to 3449, 21 to 3778, 30 to 4120, 42 to 4535, 63 to 5210)

    // Seed each day separately so resuming a partial import produces exactly the same entries.
    fun entries(birth: LocalDate, day: Int): List<DemoEntry> {
        val date = birth.plusDays(day.toLong())
        val random = Random(1977 + day)
        val feedCount = if (day == 0) 7 else random.nextInt(8, if (day < 18) 12 else 10)
        val weighedFeeds = (0 until feedCount).shuffled(random).take(if (day % 11 == 3) 2 else (feedCount + 1) / 2 + day % 2).toSet()
        val feeds = (0 until feedCount).map { index ->
            val base = if (day == 0) 475 + index * 138 else 55 + index * 1290 / (feedCount - 1)
            base + random.nextInt(-42, 43)
        }
        val calendar = mapOf(5 to "Newborn check-up", 15 to "Lactation support visit", 33 to "Weight check", 55 to "Family walk")
        val through = birth.plusMonths(2)
        return buildList {
            fun addAt(type: EntryType, minute: Int, vararg fields: Pair<String, Any>) {
                add(DemoEntry("demo-$day-${size}", type, date, LocalTime.ofSecondOfDay(minute * 60L), mapOf(*fields)))
            }

            addAt(EntryType.Weight, 425 + random.nextInt(0, 31), "weightGrams" to weight(day, random))
            for ((index, minute) in feeds.withIndex()) {
                val duration = random.nextInt(9, if (day < 9) 26 else 22)
                val firstSide = if ((day + index) % 2 == 0) "leftMinutes" else "rightMinutes"
                val secondSide = if (firstSide == "leftMinutes") "rightMinutes" else "leftMinutes"
                val details = mutableListOf<Pair<String, Any>>()
                val both = random.nextInt(4) != 0
                val first = if (both) duration * 2 / 3 else duration
                details.add(firstSide to first.toLong())
                if (both) details.add(secondSide to (duration - first).toLong())
                if (index in weighedFeeds) {
                    val mean = when (day) {
                        0 -> 6
                        1 -> 12
                        2 -> 23
                        else -> (34 + day * 1.7).roundToInt().coerceAtMost(76)
                    }
                    val spread = if (day < 3) 5 else 27
                    details.add("weightDifferenceGrams" to (mean + random.nextInt(-spread, spread + 1)).coerceAtLeast(1).toLong())
                }
                addAt(EntryType.Breastfeeding, minute, *details.toTypedArray())
            }
            val diapers = if (day < 5) (day + 2).coerceAtMost(6) else random.nextInt(6, 9)
            val stoolCount = if (day < 5) 1 + day / 2 else if (day < 42) random.nextInt(2, 5) else random.nextInt(1, 4)
            val stools = (0 until diapers).shuffled(random).take(stoolCount).toSet()
            val amounts = arrayOf("small", "medium", "medium", "large")
            for (index in 0 until diapers) {
                val minute = feeds[index * feeds.size / diapers] + random.nextInt(12, 31)
                val wet = amounts[if (day < 3) 0 else random.nextInt(amounts.size)]
                if (index in stools) addAt(EntryType.Diaper, minute, "pee" to wet, "poo" to amounts[random.nextInt(amounts.size)])
                else addAt(EntryType.Diaper, minute, "pee" to wet)
            }
            if (day >= 3) {
                val supplementCount = if (day in 5..14) 2 else if (day < 23 || day % 4 != 0) 1 else 0
                for (index in 0 until supplementCount) {
                    val amount = (if (day < 8) 15 else if (day < 20) 25 else 45) + 5 * random.nextInt(0, 5)
                    val expressed = day >= 8 && (day + index) % 3 != 0
                    val field = if (expressed) "expressedMl" else "formulaMl"
                    addAt(EntryType.Supplement, feeds[feedCount * (index + 2) / 4] + 22, field to amount.toDouble())
                }
                if (day < 25 || day % 5 != 0) {
                    val amount = ((day + 14).coerceAtMost(70) + random.nextInt(0, 22)).toDouble()
                    addAt(EntryType.Pumping, feeds[feedCount / 3] + 41, "breast" to "both", "volumeMl" to amount)
                }
            }
            calendar[day]?.let { addAt(EntryType.Calendar, 10 * 60, "title" to it) }
            if (date == through) {
                add(DemoEntry("demo-next-visit", EntryType.Calendar, through.plusDays(2), LocalTime.of(10, 30), mapOf("title" to "Two-month check-up")))
            }
        }
    }

    private fun weight(day: Int, random: Random): Long {
        if (day == 0) return birthWeight
        val start = weightAnchors.keys.last { it <= day }
        val end = weightAnchors.keys.first { it > day }
        val first = weightAnchors.getValue(start)
        val last = weightAnchors.getValue(end)
        return (first + (last - first) * (day - start) / (end - start) + random.nextInt(-26, 27)).toLong()
    }
}
