package dev.milkyrhythm.journal

import android.content.res.Resources
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import java.time.LocalDate

enum class ChildSex(val key: String, private val labelMessage: JournalMessage, private val whoTitleMessage: JournalMessage) {
    Girl("girl", JournalMessage.Girl, JournalMessage.WhoChartForGirls),
    Boy("boy", JournalMessage.Boy, JournalMessage.WhoChartForBoys);

    val label: String get() = labelMessage.text()
    internal val whoTitle: String get() = whoTitleMessage.text()
}

internal fun ChildSex.loadWhoReference(resources: Resources): WhoWeightForAge {
    val resource = when (this) {
        ChildSex.Girl -> R.raw.who_wfa_girls_2006_v1
        ChildSex.Boy -> R.raw.who_wfa_boys_2006_v1
    }
    return WhoWeightForAge.read(resources.openRawResource(resource).reader())
}

@Composable
internal fun ChildProfileScreen(
    state: JournalState,
    back: (() -> Unit)?,
    save: (String, LocalDate, ChildSex, Long) -> Unit,
    openDemo: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(state.childName.orEmpty()) }
    var date by rememberSaveable { mutableStateOf(state.birthDate?.toString()) }
    var sex by rememberSaveable { mutableStateOf(state.childSex?.name) }
    var weight by rememberSaveable { mutableStateOf(state.birthWeightGrams?.toString().orEmpty()) }
    val birth = date?.let(LocalDate::parse)
    val today = LocalDate.now(requireNotNull(state.zone))
    val selectDate = journalDatePicker(birth ?: today, latest = today) { date = it.toString() }
    val selectedSex = ChildSex.entries.find { it.name == sex }
    val birthWeight = weight.toLongOrNull()?.takeIf { it > 0 }
    val enabled = !state.profileSaving
    Screen {
        ScreenTitle(JournalMessage.ChildProfile.text(), back)
        if (!state.hasChildProfile) {
            Text(JournalMessage.SetUpChildProfile.text())
            if (openDemo != null) {
                OutlinedButton(onClick = openDemo, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    Text(JournalMessage.OpenDemoJournal.text())
                }
                Text(JournalMessage.DemoJournalHint.text())
            }
            state.demoBirthDate?.let { demoBirth ->
                TextButton(enabled = enabled, onClick = {
                    name = "Ola"
                    date = demoBirth.toString()
                    sex = ChildSex.Girl.name
                    weight = "3500"
                }) { Text(JournalMessage.FillWithSampleData.text()) }
            }
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(60) },
            label = { Text(JournalMessage.FirstName.text()) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = enabled,
        )
        OutlinedButton(onClick = selectDate, enabled = enabled) {
            Text(birth?.let { JournalMessage.DateOfBirth.text(it.displayDate()) } ?: JournalMessage.ChooseDateOfBirth.text())
        }
        Text(JournalMessage.Sex.text())
        ChildSex.entries.forEach { option ->
            FilterChip(
                selected = selectedSex == option,
                onClick = { sex = option.name },
                label = { Text(option.label) },
                enabled = enabled,
            )
        }
        OutlinedTextField(
            value = weight,
            onValueChange = { weight = it.filter { digit -> digit in '0'..'9' }.take(9) },
            label = { Text(JournalMessage.BirthWeightInGrams.text()) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            enabled = enabled,
        )
        state.profileError?.let { ErrorText(it) }
        Button(
            enabled = enabled && name.isNotBlank() && birth != null && birth <= today && selectedSex != null && birthWeight != null,
            onClick = { save(name, requireNotNull(birth), requireNotNull(selectedSex), requireNotNull(birthWeight)) },
        ) { Text(if (state.profileSaving) JournalMessage.Saving.text() else JournalMessage.SaveProfile.text()) }
    }
}
