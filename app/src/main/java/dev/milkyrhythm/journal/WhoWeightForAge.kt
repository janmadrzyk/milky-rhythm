package dev.milkyrhythm.journal

import java.io.Reader
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.ln
import kotlin.math.ln1p

internal class WhoWeightForAge private constructor(private val days: List<Lms>) {
    val lastDay: Int get() = days.lastIndex

    fun supports(ageDays: Long): Boolean = ageDays in 0L..lastDay.toLong()

    fun percentile(ageDays: Long, grams: Long): Double? {
        if (!supports(ageDays) || grams <= 0) return null
        val z = days[ageDays.toInt()].zScore(grams / 1000.0)
        // WHO Anthro reports percentiles within three standard deviations of the median.
        return if (abs(z) <= 3.0) normalCdf(z) * 100.0 else null
    }

    fun weightAtZScore(day: Int, z: Double): Double = days[day].weightAt(z)

    private data class Lms(val l: Double, val m: Double, val s: Double) {
        fun zScore(kg: Double): Double {
            val logRatio = ln(kg / m)
            return if (l == 0.0) logRatio / s else expm1(l * logRatio) / (l * s)
        }

        fun weightAt(z: Double): Double {
            val scaled = s * z
            return m * exp(if (l == 0.0) scaled else ln1p(l * scaled) / l)
        }
    }

    companion object {
        fun read(source: Reader): WhoWeightForAge = source.buffered().useLines { lines ->
            val rows = lines.iterator()
            require(rows.next() == "day,l,m,s")
            val parameters = rows.asSequence().mapIndexed { day, row ->
                val (age, l, m, s) = row.split(',')
                require(age.toInt() == day)
                Lms(l.toDouble(), m.toDouble(), s.toDouble())
            }.toList()
            require(parameters.size == 1857)
            WhoWeightForAge(parameters)
        }

        fun ageDays(birthDate: LocalDate, measurementDate: LocalDate): Long =
            ChronoUnit.DAYS.between(birthDate, measurementDate)

        private fun normalCdf(z: Double): Double {
            // Abramowitz and Stegun 26.2.17, maximum absolute error below 7.5e-8.
            val x = abs(z)
            val t = 1.0 / (1.0 + 0.2316419 * x)
            val polynomial = t * (0.319381530 + t * (-0.356563782 + t * (1.781477937 +
                t * (-1.821255978 + t * 1.330274429))))
            val tail = 0.3989422804014327 * exp(-x * x / 2.0) * polynomial
            return if (z < 0.0) tail else 1.0 - tail
        }
    }
}
