package dev.milkyrhythm.journal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun JournalSetup(state: JournalState, model: JournalViewModel) {
    val back = { if (state.canNavigateBack) model.open(Page.Home) }
    BackHandler(enabled = state.page != Page.Home, onBack = back)
    when (state.page) {
        Page.ChildProfile -> ChildProfileScreen(state, back, model::saveChildProfile, model::openDemoJournal)
        Page.JoinJournal -> JoinJournalScreen(state, back, model::joinJournal)
        else -> Screen {
            ScreenTitle(APP_NAME)
            Text(JournalMessage.SetUpJournalHint.text())
            Button(onClick = { model.open(Page.ChildProfile) }, enabled = !state.workingWithInvitation) { Text(JournalMessage.SetUpJournal.text()) }
            OutlinedButton(onClick = { model.open(Page.JoinJournal) }) { Text(JournalMessage.JoinWithCode.text()) }
            TextButton(onClick = model::signOut) { Text(JournalMessage.SignOut.text()) }
        }
    }
}

@Composable
internal fun JoinJournalScreen(state: JournalState, back: (() -> Unit)?, join: (String) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    Screen {
        ScreenTitle(JournalMessage.JoinWithCode.text(), back)
        OutlinedTextField(
            value = code, onValueChange = { code = it.take(80) },
            label = { Text(JournalMessage.InvitationCode.text()) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            enabled = !state.workingWithInvitation,
        )
        state.invitationError?.let { ErrorText(it) }
        Button(onClick = { join(code) }, enabled = code.isNotBlank() && !state.workingWithInvitation) {
            Text(if (state.workingWithInvitation) JournalMessage.Working.text() else JournalMessage.JoinWithCode.text())
        }
    }
}

@Composable
internal fun InviteScreen(state: JournalState, back: (() -> Unit)?, generate: () -> Unit) {
    val context = LocalContext.current
    val code = state.invitationCode
    var copied by rememberSaveable(code) { mutableStateOf(false) }
    Screen {
        ScreenTitle(JournalMessage.InviteAnotherCaregiver.text(), back)
        if (!state.canInvite) {
            Text(JournalMessage.CaregiverJoined.text())
            return@Screen
        }
        Text(JournalMessage.InviteHint.text())
        state.invitationError?.let { ErrorText(it) }
        if (code == null) {
            Button(onClick = generate, enabled = !state.workingWithInvitation) {
                Text(if (state.workingWithInvitation) JournalMessage.Working.text() else JournalMessage.CreateInvitation.text())
            }
        } else {
            SelectionContainer { Text(code) }
            Button(onClick = {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, code)
                }
                context.startActivity(Intent.createChooser(share, null))
            }) { Text(JournalMessage.ShareCode.text()) }
            OutlinedButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText(JournalMessage.InvitationCode.text(), code))
                copied = true
            }) { Text(if (copied) JournalMessage.CodeCopied.text() else JournalMessage.CopyCode.text()) }
        }
    }
}
