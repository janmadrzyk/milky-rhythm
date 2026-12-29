package dev.milkyrhythm.journal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun StatisticsPeriodFilter(
    period: StatisticsPeriod,
    range: JournalDateRange,
    grouping: ChartGrouping,
    change: (StatisticsPeriod) -> Unit,
    changeGrouping: (ChartGrouping) -> Unit,
) {
    var menu by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { menu = true }
                        .heightIn(min = 48.dp).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(JournalMessage.Range.text(), Modifier.weight(1f))
                    Text(when (period) {
                        is StatisticsPeriod.Recent -> period.label
                        StatisticsPeriod.All -> JournalMessage.EntireJournal.text()
                        is StatisticsPeriod.Custom -> JournalMessage.CustomRange.text()
                    })
                    Text("⌄")
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(JournalMessage.EntireJournal.text()) }, onClick = {
                    menu = false
                    change(StatisticsPeriod.All)
                })
                StatisticsPeriod.Recent.entries.forEach { recent ->
                    DropdownMenuItem(text = { Text(recent.label) }, onClick = {
                        menu = false
                        change(recent)
                    })
                }
                DropdownMenuItem(text = { Text(JournalMessage.CustomRange.text()) }, onClick = {
                    menu = false
                    choosing = true
                })
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(JournalMessage.GroupBy.text(), Modifier.weight(1f))
                SingleChoiceSegmentedButtonRow(Modifier.weight(1.7f)) {
                    ChartGrouping.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = grouping == option,
                            onClick = { changeGrouping(option) },
                            shape = SegmentedButtonDefaults.itemShape(index, ChartGrouping.entries.size),
                            icon = {},
                        ) { Text(option.label) }
                    }
                }
            }
        }
    }
    if (choosing) {
        StatisticsRangeDialog(range, dismiss = { choosing = false }) {
            change(StatisticsPeriod.Custom(it))
            choosing = false
        }
    }
}

private val StatisticsPeriod.Recent.label: String get() = JournalMessage.LastDays.text(days)

@Composable
private fun StatisticsRangeDialog(range: JournalDateRange, dismiss: () -> Unit, confirm: (JournalDateRange) -> Unit) {
    var from by rememberSaveable(range) { mutableStateOf(range.from) }
    var to by rememberSaveable(range) { mutableStateOf(range.to) }
    val valid = !to.isBefore(from)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(JournalMessage.CustomRange.text()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                JournalDateButton(JournalMessage.From.text(), from) { from = it }
                JournalDateButton(JournalMessage.To.text(), to) { to = it }
                if (!valid) ErrorText(JournalMessage.ChooseAnEndDateOnOr.text())
            }
        },
        confirmButton = {
            TextButton(onClick = { confirm(JournalDateRange(from, to)) }, enabled = valid) { Text(JournalMessage.Apply.text()) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(JournalMessage.Cancel.text()) } },
    )
}
