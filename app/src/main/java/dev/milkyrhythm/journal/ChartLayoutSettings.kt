package dev.milkyrhythm.journal

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

internal enum class JournalChart(val activity: DailyChart?, private val title: JournalMessage? = null) {
    Diapers(DailyChart.Diapers),
    Breastfeeding(DailyChart.Breastfeeding),
    BreastfeedingDuration(DailyChart.BreastfeedingDuration),
    Pumping(DailyChart.Pumping),
    Supplement(DailyChart.Supplement),
    WeightGain(null, JournalMessage.DailyWeightGain),
    NursingGaps(DailyChart.NursingGaps),
    BreastfeedingMeasurements(null, JournalMessage.BreastfeedingWeightDifference),
    MilkIntake(null, JournalMessage.EstimatedMilkIntake);

    val label: String get() = activity?.label ?: requireNotNull(title).text()
}

internal data class ChartLayout(
    val order: List<JournalChart>,
    val hidden: Set<JournalChart>,
)

internal class ChartLayoutStore(context: Context) {
    private val preferences = context.getSharedPreferences("journal_charts", Context.MODE_PRIVATE)

    fun read(): ChartLayout {
        val savedOrder = preferences.getString("order", "").orEmpty().split(',')
            .flatMap(::storedCharts)
        val hidden = preferences.getStringSet("hidden", emptySet()).orEmpty()
        return ChartLayout((savedOrder + JournalChart.entries).distinct(), hidden.flatMap(::storedCharts).toSet())
    }

    fun write(layout: ChartLayout) {
        preferences.edit().putString("order", layout.order.joinToString(",") { it.name })
            .putStringSet("hidden", layout.hidden.map { it.name }.toSet()).apply()
    }

    private fun storedCharts(name: String): List<JournalChart> =
        if (name == "Milk") listOf(JournalChart.Pumping, JournalChart.Supplement)
        else JournalChart.entries.filter { it.name == name }
}

private val chartRowHeight = 68.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChartLayoutSheet(layout: ChartLayout, dismiss: () -> Unit, save: (ChartLayout) -> Unit) {
    var draft by remember { mutableStateOf(layout) }
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(JournalMessage.CustomizeCharts.text(), style = MaterialTheme.typography.headlineSmall)
            Column {
                for (chart in draft.order) key(chart) {
                    fun move(step: Int): Boolean {
                        val from = draft.order.indexOf(chart)
                        val to = from + step
                        if (to !in draft.order.indices) return false
                        val moved = draft.order.toMutableList()
                        moved.add(to, moved.removeAt(from))
                        draft = draft.copy(order = moved)
                        return true
                    }
                    var drag by remember { mutableFloatStateOf(0f) }
                    var dragging by remember { mutableStateOf(false) }
                    val moveCurrent by rememberUpdatedState<(Int) -> Boolean>(::move)
                    val checked = chart !in draft.hidden
                    Card(
                        Modifier.fillMaxWidth().height(chartRowHeight).zIndex(if (dragging) 1f else 0f)
                            .graphicsLayer { translationY = drag }.padding(vertical = 3.dp),
                        colors = CardDefaults.cardColors(containerColor = if (dragging) colors.secondaryContainer else colors.surfaceContainerHigh),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().height(chartRowHeight).padding(end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(48.dp)
                                    .semantics {
                                        contentDescription = JournalMessage.ChartOrder.text(chart.label)
                                        customActions = buildList {
                                            val index = draft.order.indexOf(chart)
                                            if (index > 0) add(CustomAccessibilityAction(JournalMessage.MoveUp.text()) { move(-1) })
                                            if (index < draft.order.lastIndex) add(CustomAccessibilityAction(JournalMessage.MoveDown.text()) { move(1) })
                                        }
                                    }
                                    .pointerInput(chart) {
                                        val rowHeight = chartRowHeight.toPx()
                                        detectVerticalDragGestures(
                                            onDragStart = { dragging = true },
                                            onDragEnd = { dragging = false; drag = 0f },
                                            onDragCancel = { dragging = false; drag = 0f },
                                        ) { change, amount ->
                                            change.consume()
                                            var offset = drag + amount
                                            val step = if (offset > 0f) 1 else -1
                                            while (kotlin.math.abs(offset) > rowHeight / 2 && offset * step > 0f) {
                                                if (!moveCurrent(step)) {
                                                    offset = (rowHeight / 2) * step
                                                    break
                                                }
                                                offset -= rowHeight * step
                                            }
                                            drag = offset
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Canvas(Modifier.size(20.dp)) {
                                    for (row in -1..1) for (column in listOf(-1, 1)) {
                                        drawCircle(colors.onSurfaceVariant, 1.5.dp.toPx(),
                                            Offset(center.x + column * 2.5.dp.toPx(), center.y + row * 5.dp.toPx()))
                                    }
                                }
                            }
                            Text(chart.label, Modifier.weight(1f).padding(end = 6.dp),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Switch(checked = checked, onCheckedChange = { show ->
                                draft = draft.copy(hidden = if (show) draft.hidden - chart else draft.hidden + chart)
                            }, modifier = Modifier.semantics { contentDescription = JournalMessage.ShowChart.text(chart.label) })
                        }
                    }
                }
            }
            Button(onClick = { save(draft) }, modifier = Modifier.fillMaxWidth()) { Text(JournalMessage.Done.text()) }
        }
    }
}
