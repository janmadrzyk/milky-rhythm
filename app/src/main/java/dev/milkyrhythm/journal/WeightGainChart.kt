package dev.milkyrhythm.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.temporal.ChronoUnit

private data class GainBar(
    val bucket: JournalDateRange,
    val firstSlot: Int,
    val slots: Int,
    val dailyGrams: BigDecimal,
    val estimated: Boolean,
    val daily: WeightGain? = null,
    val coveredDays: Int = bucket.dayCount,
) {
    val label: String get() = (if (estimated) "~" else "") + dailyGrams.formatWeightChange()
}

@Composable
internal fun WeightGainChart(
    buckets: List<JournalDateRange>,
    grouping: ChartGrouping,
    gains: List<WeightGain>,
    weeklyGains: Map<JournalDateRange, WeeklyWeightGain>,
) {
    val visible = remember(buckets, grouping, gains, weeklyGains) {
        if (grouping == ChartGrouping.Weeks) buckets.mapIndexedNotNull { index, bucket ->
            weeklyGains[bucket]?.let { GainBar(bucket, index, 1, it.dailyGrams, it.estimated, coveredDays = it.coveredDays) }
        } else {
            val page = JournalDateRange(buckets.first().from, buckets.last().to)
            gains.filter { it.start <= page.to && it.end >= page.from }.map { gain ->
                val bucket = JournalDateRange(maxOf(page.from, gain.start), minOf(page.to, gain.end))
                val first = ChronoUnit.DAYS.between(page.from, bucket.from).toInt()
                GainBar(bucket, first, bucket.dayCount, gain.dailyGrams, gain.estimated, daily = gain)
            }
        }
    }
    var selected by remember(buckets, grouping) { mutableStateOf<GainBar?>(null) }
    val scheme = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    Card(colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(JournalChart.WeightGain.label, style = MaterialTheme.typography.titleMedium)
            if (visible.isEmpty()) {
                Text(JournalMessage.NoPairOfMeasurementsSpansThese.text(), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(JournalMessage.EstimatedWeightGainLegend.text(), style = MaterialTheme.typography.labelMedium)
                val rates = remember(grouping, gains, weeklyGains) {
                    if (grouping == ChartGrouping.Weeks) weeklyGains.values.map { it.dailyGrams }
                    else gains.map { it.dailyGrams }
                }
                val scale = ChartAxis.covering(rates.min(), rates.max())
                BoxWithConstraints(Modifier.fillMaxWidth().height(154.dp)) {
                    val axis = 36.dp
                    val slotWidth = (maxWidth - axis) / buckets.size
                    Canvas(Modifier.matchParentSize()) {
                        val plotStart = axis.toPx()
                        val slotPx = slotWidth.toPx()
                        val top = 23.dp.toPx()
                        val bottom = size.height - 32.dp.toPx()
                        fun y(value: BigDecimal) = bottom - scale.fraction(value) * (bottom - top)
                        val zero = y(BigDecimal.ZERO)
                        for (tick in scale.ticks) {
                            val at = y(tick)
                            val label = measurer.measure(tick.formatWeightChange(), textStyle)
                            drawText(label, topLeft = Offset(plotStart - label.size.width - 4.dp.toPx(), at - label.size.height / 2f))
                            drawLine(scheme.outlineVariant, Offset(plotStart, at), Offset(size.width, at), 1.dp.toPx())
                        }
                        for ((index, bucket) in buckets.withIndex()) {
                            val label = measurer.measure(grouping.axisLabel(bucket), textStyle, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = slotPx.toInt().coerceAtLeast(1)))
                            drawText(label, topLeft = Offset(plotStart + slotPx * (index + 0.5f) - label.size.width / 2f, size.height - 19.dp.toPx()))
                        }
                        for (gain in visible) {
                            val width = slotPx * gain.slots
                            val x = plotStart + slotPx * gain.firstSlot
                            val at = y(gain.dailyGrams)
                            val isNegative = gain.dailyGrams.signum() < 0
                            val barTop = if (isNegative) zero else minOf(at, zero - 2.dp.toPx())
                            val barBottom = if (isNegative) maxOf(at, zero + 2.dp.toPx()) else zero
                            val gap = if (gain.daily?.estimated == true) 2.dp.toPx() else width * 0.18f
                            drawRect(if (gain.estimated) scheme.tertiary else scheme.primary, Offset(x + gap, barTop),
                                Size((width - gap * 2f).coerceAtLeast(1f), barBottom - barTop))
                            val label = measurer.measure(gain.label, textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(1)))
                            val labelY = if (isNegative) barBottom + 2.dp.toPx() else barTop - label.size.height - 2.dp.toPx()
                            drawText(label, topLeft = Offset(x + (width - label.size.width) / 2, labelY.coerceAtLeast(0f)))
                        }
                    }
                    for (gain in visible) {
                        Box(Modifier.offset(x = axis + slotWidth * gain.firstSlot)
                            .width(slotWidth * gain.slots).height(154.dp)
                            .clickable(role = Role.Button, onClickLabel = JournalMessage.WeightGainDetails.text()) { selected = gain }
                            .semantics {
                                val estimate = if (gain.estimated) JournalMessage.Estimated.text() else ""
                                contentDescription = JournalMessage.WeightGainAccessibilitySummary.text(estimate, gain.bucket.displayRange(), gain.label)
                            })
                    }
                }
            }
        }
    }
    selected?.let { gain ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(JournalMessage.WeightGain.text()) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val dayGain = gain.daily
                if (dayGain != null) {
                    Text("${dayGain.previous.displayDate()} · ${dayGain.previousGrams.setScale(1, RoundingMode.HALF_UP).formatVolume()} g")
                    Text("${dayGain.end.displayDate()} · ${dayGain.endGrams.setScale(1, RoundingMode.HALF_UP).formatVolume()} g")
                    Text(JournalMessage.TotalChangeG.text(dayGain.totalGrams.formatWeightChange()))
                    if (gain.estimated) Text(JournalMessage.AverageGDay.text(gain.label))
                } else {
                    Text(gain.bucket.displayRange())
                    if (grouping.isPartial(gain.bucket)) Text(JournalMessage.PartialWeek.text())
                    Text(JournalMessage.AverageGDay.text(gain.label))
                    Text(JournalMessage.DaysMeasuredOrEstimated.text(gain.coveredDays, gain.bucket.dayCount))
                }
            }
        }, confirmButton = { TextButton(onClick = { selected = null }) { Text(JournalMessage.Close.text()) } })
    }
}
