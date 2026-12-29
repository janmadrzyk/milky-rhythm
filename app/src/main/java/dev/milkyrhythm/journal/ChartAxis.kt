package dev.milkyrhythm.journal

import java.math.BigDecimal
import java.math.RoundingMode

internal data class ChartAxis(val ticks: List<BigDecimal>) {
    val min: BigDecimal get() = ticks.first()
    val max: BigDecimal get() = ticks.last()

    fun fraction(value: BigDecimal): Float = (value - min).fractionOf(max - min)

    companion object {
        fun covering(min: BigDecimal, max: BigDecimal): ChartAxis {
            val lower = min.min(BigDecimal.ZERO)
            val upper = max.max(BigDecimal.ZERO).let { if (it == lower) it + BigDecimal.ONE else it }
            val desired = (upper - lower).divide(4.toBigDecimal()).max(BigDecimal.ONE)
            val magnitude = desired.stripTrailingZeros().let {
                BigDecimal.ONE.scaleByPowerOfTen(it.precision() - it.scale() - 1)
            }
            val step = listOf(1, 2, 5, 10).map { magnitude * it.toBigDecimal() }.first { it >= desired }
            val first = lower.divide(step, 0, RoundingMode.FLOOR).intValueExact()
            val last = upper.divide(step, 0, RoundingMode.CEILING).intValueExact()
            return ChartAxis((first..last).map { step * it.toBigDecimal() })
        }
    }
}
