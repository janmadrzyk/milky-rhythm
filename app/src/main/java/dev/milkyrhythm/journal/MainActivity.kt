package dev.milkyrhythm.journal

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

internal val LocalJournalNight = staticCompositionLocalOf { false }

internal fun Color.chartInk(night: Boolean): Color = if (night) lerp(this, Color.White, 0.55f) else this

@Composable
private fun journalColors() = lightColorScheme(
    primary = colorResource(R.color.mala_accent),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFAD9E5),
    onPrimaryContainer = Color(0xFF432033),
    inversePrimary = Color(0xFFFFB0CE),
    secondary = Color(0xFF78515F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF5DCE5),
    onSecondaryContainer = Color(0xFF502A3C),
    tertiary = Color(0xFF775746),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFBE4D6),
    onTertiaryContainer = Color(0xFF4F3121),
    background = colorResource(R.color.mala_background),
    onBackground = Color(0xFF302129),
    surface = colorResource(R.color.mala_background),
    onSurface = Color(0xFF302129),
    surfaceVariant = Color(0xFFF4E2E9),
    onSurfaceVariant = Color(0xFF604B55),
    surfaceContainerLow = Color(0xFFFCEDF2),
    surfaceContainer = Color(0xFFF8E9EF),
    surfaceContainerHigh = Color(0xFFF4E3EA),
    surfaceContainerHighest = Color(0xFFEFD9E2),
    surfaceContainerLowest = Color.White,
    surfaceDim = Color(0xFFEBD7DF),
    surfaceBright = colorResource(R.color.mala_background),
    inverseSurface = Color(0xFF46313B),
    inverseOnSurface = Color(0xFFFFECF3),
    outline = Color(0xFF846977),
    outlineVariant = Color(0xFFD9BEC9),
    error = Color(0xFFAF2444),
    onError = Color.White,
    errorContainer = Color(0xFFFFD9E1),
    onErrorContainer = Color(0xFF650621),
)

private val journalNightColors = darkColorScheme(
    primary = Color(0xFFFFB0CE), onPrimary = Color(0xFF51243B),
    primaryContainer = Color(0xFF60344A), onPrimaryContainer = Color(0xFFFFD8E7),
    secondary = Color(0xFFE9B9CB), secondaryContainer = Color(0xFF49323F), onSecondaryContainer = Color(0xFFF9E1E9),
    tertiary = Color(0xFFF0BB9F), background = Color(0xFF181219), onBackground = Color(0xFFF4E4ED),
    surface = Color(0xFF181219), onSurface = Color(0xFFF4E4ED), onSurfaceVariant = Color(0xFFDBBFCF),
    surfaceContainerLow = Color(0xFF231A23), surfaceContainer = Color(0xFF2C202A),
    surfaceContainerHigh = Color(0xFF352633), surfaceContainerHighest = Color(0xFF40303F),
    outline = Color(0xFFA68B9B), outlineVariant = Color(0xFF5F4859),
)

private val journalShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        JournalLanguage.followPhoneLocale(resources.configuration.locales[0])
        val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.BLACK)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            JournalApp { night ->
                val style = if (night) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else bars
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
        }
    }
}

@Composable
private fun JournalApp(model: JournalViewModel = viewModel(), applySystemBars: (Boolean) -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val zone = state.zone ?: ZoneId.systemDefault()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scheduledNight by produceState(isJournalNight(ZonedDateTime.now(zone).toLocalTime()), zone, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = ZonedDateTime.now(zone)
                value = isJournalNight(now.toLocalTime())
                delay(60_000L - now.second * 1000L - now.nano / 1_000_000L)
            }
        }
    }
    val night = scheduledNight || isSystemInDarkTheme()
    LifecycleStartEffect(model) {
        model.enterForeground()
        onStopOrDispose { model.leaveForeground() }
    }
    LaunchedEffect(night) { applySystemBars(night) }
    CompositionLocalProvider(LocalJournalNight provides night) {
        MaterialTheme(colorScheme = if (night) journalNightColors else journalColors(), shapes = journalShapes) {
            JournalContent(state, model)
        }
    }
}

@Composable
private fun JournalContent(state: JournalState, model: JournalViewModel) {
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            when (state.access) {
                Access.Starting, Access.Checking -> Screen {
                    ScreenTitle(APP_NAME)
                    CircularProgressIndicator()
                    Text(if (state.access == Access.Checking) JournalMessage.CheckingJournalAccess.text() else JournalMessage.Starting.text())
                }
                Access.SignedOut -> LoginScreen(state, model::authenticate, model::signIn)
                Access.NoJournal -> JournalSetup(state, model)
                Access.Denied, Access.Unavailable -> Screen {
                    val denied = state.access == Access.Denied
                    ScreenTitle(if (denied) JournalMessage.NoAccessToTheJournal.text() else JournalMessage.JournalUnavailable.text())
                    state.email?.let { Text(it) }
                    if (!denied) {
                        FilledTonalButton(onClick = model::retryAccess) { Text(JournalMessage.TryAgain.text()) }
                    }
                    OutlinedButton(onClick = model::signOut) { Text(JournalMessage.SignOut.text()) }
                }
                Access.Ready -> when {
                    state.demoImportPending -> Screen {
                        ScreenTitle(APP_NAME)
                        if (state.profileSaving) {
                            CircularProgressIndicator()
                            Text(JournalMessage.ImportingDemoJournal.text())
                        } else {
                            ErrorText(state.profileError ?: JournalMessage.ImportDemoFailed.text())
                            FilledTonalButton(onClick = model::resumeDemoJournal) { Text(JournalMessage.TryAgain.text()) }
                            OutlinedButton(onClick = model::signOut) { Text(JournalMessage.SignOut.text()) }
                        }
                    }
                    state.hasChildProfile -> JournalScreen(state, model)
                    else -> ChildProfileScreen(state, back = null, save = model::saveChildProfile)
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(
    state: JournalState,
    authenticate: (String, String, Boolean) -> Unit,
    signIn: (DemoCaregiver) -> Unit,
) {
    val context = LocalContext.current
    val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
    val requiresLocalNetwork = Build.VERSION.SDK_INT >= 37
    var networkAllowed by remember { mutableStateOf(!requiresLocalNetwork) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val canSubmit = !state.signingIn && email.isNotBlank() && password.isNotEmpty()
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    val requestNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        networkAllowed = allowed
        permissionDenied = !allowed
    }
    LifecycleResumeEffect(context) {
        networkAllowed = !requiresLocalNetwork ||
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose {}
    }
    Screen {
        ScreenTitle(APP_NAME)
        if (!networkAllowed) {
            Text(JournalMessage.AllowLocalNetworkAccessToConnect.text())
            Button(onClick = { requestNetwork.launch(permission) }) { Text(JournalMessage.AllowLocalNetworkAccess.text()) }
            if (permissionDenied) {
                TextButton(onClick = {
                    val appUri = Uri.fromParts("package", context.packageName, null)
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
                }) { Text(JournalMessage.AppSettings.text()) }
            }
            return@Screen
        }
        Text(JournalMessage.LocalDemoOfTheSharedJournal.text())
        OutlinedTextField(
            value = email, onValueChange = { email = it },
            label = { Text(JournalMessage.Email.text()) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it },
            label = { Text(JournalMessage.Password.text()) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
        )
        state.loginError?.let { ErrorText(it) }
        Button(onClick = { authenticate(email, password, false) }, enabled = canSubmit) {
            Text(JournalMessage.SignIn.text())
        }
        OutlinedButton(onClick = { authenticate(email, password, true) }, enabled = canSubmit) {
            Text(JournalMessage.CreateAccount.text())
        }
        DemoCaregiver.entries.forEach { caregiver ->
            TextButton(
                onClick = { signIn(caregiver) },
                enabled = !state.signingIn,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(JournalMessage.ContinueAs.text(caregiver.label.lowercase(JournalLanguage.locale))) }
        }
        if (state.signingIn) CircularProgressIndicator()
    }
}

@Composable
private fun JournalScreen(state: JournalState, model: JournalViewModel) {
    val pageState = rememberSaveableStateHolder()
    val previous = when (state.page) {
        Page.Home -> null
        Page.EntryForm -> state.entryFormBack
        Page.EntryDetails -> state.entryOrigin
        Page.Timeline -> state.timelineOrigin
        Page.History, Page.Weight, Page.DailyCharts, Page.Report -> Page.Statistics
        Page.Statistics, Page.ChooseEntry, Page.ChildProfile, Page.JoinJournal, Page.Invite, Page.Calendar -> Page.Home
    }
    val back = previous?.let { { if (state.canNavigateBack) model.open(it) } }
    BackHandler(enabled = back != null) { back?.invoke() }

    when (state.page) {
        Page.Home -> Screen {
            ScreenTitle(APP_SHORT_NAME, syncState = state)
            Text(JournalMessage.ChildSJournal.text(state.childName), style = MaterialTheme.typography.titleMedium)
            val breastfeeding = remember(state.entries) { latestFeeding(state.entries, EntryType.Breastfeeding) }
            val supplement = remember(state.entries) { latestFeeding(state.entries, EntryType.Supplement) }
            val zone = requireNotNull(state.zone)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(JournalMessage.LastBreastfeed.text(feedingHour(breastfeeding, zone)))
                Text(JournalMessage.LastSupplementalFeed.text(feedingHour(supplement, zone)))
                UpcomingCalendarText(state.entries)
            }
            Button(
                onClick = { model.open(Page.ChooseEntry) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
            ) { Text(JournalMessage.AddEntry.text(), style = MaterialTheme.typography.titleMedium) }
            FilledTonalButton(onClick = model::openTimeline, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                Text(JournalMessage.Timeline.text(), style = MaterialTheme.typography.titleMedium)
            }
            FilledTonalButton(
                onClick = { model.open(Page.Statistics) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
            ) { FeatureLabel(R.drawable.ic_feature_statistics, JournalMessage.Statistics.text(), style = MaterialTheme.typography.titleMedium) }
            FilledTonalButton(
                onClick = { model.open(Page.Calendar) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
            ) { FeatureLabel(R.drawable.ic_feature_calendar, JournalMessage.Calendar.text(), style = MaterialTheme.typography.titleMedium) }
            OutlinedButton(onClick = { model.open(Page.ChildProfile) }) { Text(JournalMessage.ChildProfile.text()) }
            if (state.canInvite) {
                OutlinedButton(onClick = { model.open(Page.Invite) }) { Text(JournalMessage.InviteAnotherCaregiver.text()) }
            }
            state.accountName?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            TextButton(onClick = model::signOut, enabled = !state.pending && state.historyObserved) {
                Text(JournalMessage.SignOut.text())
            }
            if (state.pending) Text(JournalMessage.YouCanSignOutAfterYour.text())
        }
        Page.ChildProfile -> ChildProfileScreen(state, back, model::saveChildProfile)
        Page.Invite -> InviteScreen(state, back, model::issueInvitation)
        Page.JoinJournal -> JoinJournalScreen(state, back, model::joinJournal)
        Page.ChooseEntry -> Screen {
            ScreenTitle(JournalMessage.AddEntry.text(), back)
            EntryType.entries.forEach { type ->
                FilledTonalButton(
                    onClick = { model.newEntry(type) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    CenteredEntryLabel(type)
                }
            }
        }
        Page.EntryForm -> state.draft?.let {
            val lastEditor = (state.selectedEntry?.lastEditedBy ?: it.original?.lastEditedBy)?.let(state::memberName)
            val zone = requireNotNull(state.zone)
            EntryForm(it, zone, back, lastEditor, model::changeDraft, model::saveEntry, model::deleteSelectedEntry)
            state.nearbyEntryWarning?.let { existing ->
                NearbyEntryWarning(existing, zone, model::cancelNearbyEntryWarning, model::confirmNearbyEntry)
            }
        }
        Page.Statistics -> pageState.SaveableStateProvider(Page.Statistics.name) {
            StatisticsScreen(
                state, back, showWeight = { model.open(Page.Weight) }, showHistory = { model.open(Page.History) },
                showTimeline = model::openTimeline,
                showDailyCharts = { model.open(Page.DailyCharts) },
                showReport = { model.open(Page.Report) },
                showEntry = model::showEntry,
            )
        }
        Page.Weight -> pageState.SaveableStateProvider(Page.Weight.name) {
            WeightScreen(state, back, model::showEntry, addWeight = { model.newEntry(EntryType.Weight) })
        }
        Page.History -> HistoryScreen(state, back, model::showEntry)
        Page.Calendar -> CalendarScreen(state, back, model::selectCalendarDate,
            { date -> model.newEntry(EntryType.Calendar, date) }, model::showEntry, model::clearCalendarFocus)
        Page.Timeline -> pageState.SaveableStateProvider(Page.Timeline.name) {
            TimelineScreen(
                state, back, model::toggleTimelineLayer, model::showEntry, model::editTimelineEntry,
                model::deleteEntry, model::newEntry, model::clearTimelineFocus,
            )
        }
        Page.DailyCharts -> pageState.SaveableStateProvider(Page.DailyCharts.name) {
            DailyChartsScreen(state, back, model::changeStatisticsPeriod, model::showEntry)
        }
        Page.Report -> ReportExportScreen(state, back, model::prepareReport, model::saveReport)
        Page.EntryDetails -> EntryDetails(
            state.selectedEntry, requireNotNull(state.zone), back, model::editSelectedEntry, model::deleteSelectedEntry,
        )
    }
}

private fun feedingHour(entry: JournalEntry?, zone: ZoneId): String {
    if (entry == null) return JournalMessage.NoEntries.text()
    return entry.instant?.atZone(zone)?.format(timeFormat) ?: JournalMessage.TimeUnknown.text()
}

@Composable
private fun HistoryScreen(state: JournalState, back: (() -> Unit)?, showEntry: (String) -> Unit) {
    val zone = requireNotNull(state.zone)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { ScreenTitle(JournalMessage.History.text(), back, state) }
        if (state.entries.isEmpty()) {
            item {
                Text(if (state.historyLoaded) JournalMessage.TheJournalIsEmpty.text() else JournalMessage.HistoryNotLoaded.text())
            }
        }
        items(state.entries, key = JournalEntry::id) { entry ->
            EntryCard(entry, zone) { showEntry(entry.id) }
        }
    }
}

@Composable
internal fun EntryCard(entry: JournalEntry, zone: ZoneId, open: () -> Unit) {
    Card(onClick = open, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FeatureLabel(entry.type.featureArt, entry.displayTitle, style = MaterialTheme.typography.titleMedium, size = 28.dp)
            Text(entry.dateAndTime(zone), style = MaterialTheme.typography.bodyMedium)
            if (entry.isEmptyDiaper) Text(JournalMessage.EmptyDiaper.text())
            for ((field, value) in entry.fields) {
                val label = "${field.label} · ${field.display(value)}"
                when (field) {
                    EntryField.Pee -> FeatureLabel(TimelineLane.Pee.featureArt, label, size = 22.dp)
                    EntryField.Poo -> FeatureLabel(TimelineLane.Poo.featureArt, label, size = 22.dp)
                    EntryField.Note, EntryField.Title -> Unit
                    else -> Text(label)
                }
            }
            if (entry.pending) Text(JournalMessage.WaitingToSync.text(), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun ErrorText(message: String) {
    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
}

@Composable
internal fun ScreenTitle(
    title: String,
    back: (() -> Unit)? = null,
    syncState: JournalState? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(horizontalAlignment = Alignment.Start) {
        back?.let { TextButton(onClick = it) { Text(JournalMessage.Back.text()) } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            action?.invoke()
            if (syncState != null) SyncStatus(syncState)
        }
        syncState?.syncError?.let { ErrorText(it) }
    }
}

@Composable
internal fun Screen(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        content = content,
    )
}
