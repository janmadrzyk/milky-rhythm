package dev.milkyrhythm.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun SyncStatus(state: JournalState) {
    val scheme = MaterialTheme.colorScheme
    val details = listOfNotNull(
        JournalMessage.CachedData.text().takeIf { state.fromCache },
        JournalMessage.PendingChanges.text().takeIf { state.pending },
        JournalMessage.SyncError.text().takeIf { state.syncError != null },
    ).ifEmpty { listOf(JournalMessage.JournalSynced.text()) }
    val icon = when {
        state.syncError != null -> R.drawable.ic_sync_error
        state.pending -> R.drawable.ic_sync_pending
        state.fromCache -> R.drawable.ic_sync_offline
        else -> R.drawable.ic_sync_done
    }
    val (container, content) = when {
        state.syncError != null -> scheme.errorContainer to scheme.onErrorContainer
        state.pending || state.fromCache -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        else -> scheme.primaryContainer to scheme.onPrimaryContainer
    }
    var expanded by rememberSaveable { mutableStateOf(false) }

    FilledTonalIconButton(
        onClick = { expanded = true },
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = container, contentColor = content),
    ) {
        Icon(painterResource(icon), contentDescription = details.joinToString(". "))
    }
    if (expanded) {
        AlertDialog(
            onDismissRequest = { expanded = false },
            title = { Text(JournalMessage.JournalSync.text()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    details.forEach { Text(it) }
                    state.syncError?.let { Text(it) }
                }
            },
            confirmButton = { TextButton(onClick = { expanded = false }) { Text(JournalMessage.Close.text()) } },
        )
    }
}
