package dev.milkyrhythm.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private fun decimal(value: Double): String = String.format(JournalLanguage.locale, "%.1f", value)

private data class Measurement(val entry: JournalEntry, val grams: Long)
private data class PlottedMeasurement(val day: Int, val kg: Double)

@Composable
internal fun WeightScreen(state: JournalState, back: (() -> Unit)?, showEntry: (String) -> Unit, addWeight: () -> Unit) {
    val measurements = remember(state.entries) {
        state.entries.mapNotNull { entry -> entry.weightGrams?.let { Measurement(entry, it) } }
    }
    val resources = LocalContext.current.resources
    val sex = state.childSex
    val reference = remember(resources, sex) { sex?.loadWhoReference(resources) }
    val latest = measurements.firstOrNull()
    val points = remember(measurements, state.birthDate, reference) {
        val birthDate = state.birthDate
        if (birthDate == null || reference == null) emptyList() else measurements.mapNotNull { measurement ->
            val day = WhoWeightForAge.ageDays(birthDate, measurement.entry.date)
            if (reference.supports(day)) PlottedMeasurement(day.toInt(), measurement.grams / 1000.0) else null
        }
    }
    val zone = requireNotNull(state.zone)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                ScreenTitle(JournalMessage.Weight.text(), back, state)
                state.birthWeightGrams?.let { Text(JournalMessage.BirthWeightValue.text(it)) }
            }
            if (latest == null) {
                item {
                    Text(if (state.historyLoaded) JournalMessage.NoWeightMeasurements.text() else JournalMessage.MeasurementsNotLoaded.text())
                }
            } else {
                val previous = measurements.getOrNull(1)
                item {
                    LatestWeight(latest, previous, percentileLabel(latest, state.birthDate, reference)) { showEntry(latest.entry.id) }
                }
                if (sex != null && reference != null && points.isNotEmpty()) {
                    item { WeightChart(points, reference, sex.whoTitle) }
                }
                item {
                    Text(JournalMessage.Measurements.text(), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                }
                itemsIndexed(measurements, key = { _, measurement -> measurement.entry.id }) { index, measurement ->
                    val previousMeasurement = measurements.getOrNull(index + 1)
                    val centile = percentileLabel(measurement, state.birthDate, reference, compact = true)
                    val summary = listOfNotNull(centile, previousMeasurement?.let { weightChange(measurement, it) }).joinToString(" · ")
                    Card(
                        onClick = { showEntry(measurement.entry.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("${measurement.grams} g", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Text(summary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(measurement.entry.dateAndTime(zone), style = MaterialTheme.typography.bodySmall)
                            if (measurement.entry.pending) Text(JournalMessage.WaitingToSync.text(),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        AddEntryButton(JournalMessage.AddWeightMeasurement.text(), Modifier.align(Alignment.BottomEnd).padding(16.dp), addWeight)
    }
}

@Composable
private fun LatestWeight(latest: Measurement, previous: Measurement?, percentile: String, open: () -> Unit) {
    Card(onClick = open, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(JournalMessage.LatestMeasurement.text(), style = MaterialTheme.typography.titleMedium)
            Text("${latest.grams} g", style = MaterialTheme.typography.headlineLarge)
            Text(latest.entry.date.displayDate())
            if (previous != null) {
                Text(JournalMessage.ChangeFromPreviousMeasurement.text(weightChange(latest, previous)))
            }
            Text(percentile, style = MaterialTheme.typography.titleSmall)
        }
    }
}

private fun weightChange(measurement: Measurement, previous: Measurement): String {
    val delta = measurement.grams - previous.grams
    return "${if (delta > 0) "+" else ""}$delta g"
}

private fun percentileLabel(measurement: Measurement, birthDate: LocalDate?, reference: WhoWeightForAge?, compact: Boolean = false): String {
    fun unavailable(reason: String) = if (compact) JournalMessage.PercentileMissing.text() else JournalMessage.PercentileUnavailable.text(reason)
    if (birthDate == null) return unavailable(JournalMessage.MissingDateOfBirth.text())
    if (reference == null) return unavailable(JournalMessage.MissingWhoChart.text())
    val age = WhoWeightForAge.ageDays(birthDate, measurement.entry.date)
    if (age < 0) return unavailable(JournalMessage.MeasurementBeforeBirth.text())
    if (!reference.supports(age)) return unavailable(JournalMessage.AgeOutsideThe0DayRange.text(reference.lastDay))
    val value = reference.percentile(age, measurement.grams)
        ?: return unavailable(JournalMessage.ResultOutsideTheWHOAnthroPercentile.text())
    return if (compact) JournalMessage.PercentileValue.text(decimal(value)) else JournalMessage.WhoPercentileAtMeasurement.text(decimal(value))
}

@Composable
private fun WeightChart(points: List<PlottedMeasurement>, reference: WhoWeightForAge, title: String) {
    val centileCurves = WeightCentile.entries
    val lastPoint = points.maxOf { it.day }.coerceAtLeast(4)
    val dayStep = listOf(1, 2, 5, 7, 14, 30, 60, 90, 180, 365, 500).first { it * 4 >= lastPoint }
    val lastDay = (ceil(lastPoint.toDouble() / dayStep).toInt() * dayStep).coerceAtMost(reference.lastDay)
    val series = remember(reference, lastDay) {
        centileCurves.map { curve -> DoubleArray(lastDay + 1) { reference.weightAtZScore(it, curve.z) } }
    }
    val minKg = minOf(series.last().min(), points.minOf { it.kg })
    val maxKg = maxOf(series.first().max(), points.maxOf { it.kg })
    val approximateStep = (maxKg - minKg) / 4.0
    val scale = 10.0.pow(floor(log10(approximateStep)))
    val kgStep = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * scale >= approximateStep } * scale
    val lower = floor(minKg / kgStep)
    val upper = ceil(maxKg / kgStep)
    val intervals = (upper - lower).roundToInt()
    val night = LocalJournalNight.current
    val measurementColor = Color(0xFF703E66).chartInk(night)
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)
    val small = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, color = axisColor)
    val measure = rememberTextMeasurer()
    val weightLabels = (0..intervals).map { tick -> measure.measure(decimal((lower + tick) * kgStep), small) }
    val curveLabels = centileCurves.map { curve -> measure.measure(curve.name, small.copy(color = Color(curve.argb).chartInk(night))) }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(JournalMessage.WeightInKilograms.text(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
            Canvas(
                Modifier.fillMaxWidth().height(238.dp).semantics {
                    contentDescription = JournalMessage.WeightChartDescription.text(points.size)
                },
            ) {
                val left = weightLabels.maxOf { it.size.width } + 10.dp.toPx()
                val right = size.width - curveLabels.maxOf { it.size.width } - 9.dp.toPx()
                val top = 12.dp.toPx()
                val bottom = size.height - 23.dp.toPx()
                fun x(day: Int) = left + day.toFloat() / lastDay * (right - left)
                fun y(kg: Double) = bottom - ((kg / kgStep - lower) / intervals).toFloat() * (bottom - top)
                for (tick in 0..intervals) {
                    val kg = (lower + tick) * kgStep
                    val position = y(kg)
                    val label = weightLabels[tick]
                    drawLine(gridColor, Offset(left, position), Offset(right, position))
                    drawText(label, topLeft = Offset(left - label.size.width - 6.dp.toPx(), position - label.size.height / 2f))
                }
                for (day in 0..lastDay step dayStep) {
                    val position = x(day)
                    val label = measure.measure(day.toString(), small)
                    drawLine(gridColor, Offset(position, top), Offset(position, bottom))
                    drawText(label, topLeft = Offset(position - label.size.width / 2f, bottom + 4.dp.toPx()))
                }
                val labelGap = curveLabels.maxOf { it.size.height } + 2.dp.toPx()
                var previousLabel = top - labelGap
                for ((index, curve) in centileCurves.withIndex()) {
                    val values = series[index]
                    val path = Path().apply {
                        moveTo(left, y(values.first()))
                        for (day in 1..lastDay) lineTo(x(day), y(values[day]))
                    }
                    drawPath(path, Color(curve.argb).chartInk(night), style = Stroke(if (curve == WeightCentile.P50) 2.dp.toPx() else 1.dp.toPx()))
                    val label = curveLabels[index]
                    val center = y(values.last()).coerceIn(
                        previousLabel + labelGap,
                        bottom - labelGap * (centileCurves.lastIndex - index),
                    )
                    previousLabel = center
                    drawText(label, topLeft = Offset(right + 4.dp.toPx(), center - label.size.height / 2f))
                }
                for (point in points) {
                    drawCircle(Color.White, 5.dp.toPx(), Offset(x(point.day), y(point.kg)))
                    drawCircle(measurementColor, 3.5.dp.toPx(), Offset(x(point.day), y(point.kg)))
                }
            }
            Text(JournalMessage.AgeFromBirthDays.text(), style = MaterialTheme.typography.labelMedium)
            Text(JournalMessage.PlotMeasurementLegend.text(), color = measurementColor, style = MaterialTheme.typography.labelMedium)
        }
    }
}
