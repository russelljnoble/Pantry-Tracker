package app.pantrytracker.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pantrytracker.Freshness
import app.pantrytracker.PantryViewModel
import app.pantrytracker.freshness
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val REPEATS = linkedMapOf("Weekly" to 7, "Fortnightly" to 14, "Every 4 weeks" to 28)
private val HEADS_UP = linkedMapOf("1 day" to 1, "3 days" to 3, "7 days" to 7, "14 days" to 14)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanupScreen(model: PantryViewModel, openForm: () -> Unit, bottomBar: @Composable () -> Unit) {
    val items by model.items.collectAsStateWithLifecycle()
    val settings = model.settings
    val today = rememberToday()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }

    var allowed by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    LifecycleResumeEffect(Unit) {
        allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose { }
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }

    val toCheck = items.orEmpty().filter {
        freshness(it.expiryDay, today, settings.soonDays) in setOf(Freshness.EXPIRED, Freshness.SOON)
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Clean-up", style = MaterialTheme.typography.headlineMedium) }) },
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                val next = settings.nextCleanup
                Panel(
                    if (next != null && next <= today) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Text(
                        when {
                            next == null -> "No clean-up scheduled"
                            next < today -> "Clean-up overdue since ${formatDay(next)}"
                            next == today -> "Clean-up is due today"
                            else -> "Next clean-up: ${formatDay(next)}"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    OutlinedButton(onClick = { pickingDate = true }) {
                        Text(if (next == null) "Schedule a clean-up" else "Change date")
                    }
                    if (next != null) {
                        Button(onClick = model::finishCleanup, Modifier.fillMaxWidth()) { Text("Finish clean-up") }
                    }
                }
            }
            item {
                if (toCheck.isEmpty()) Text(
                    "Nothing expired or expiring soon.", Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ) else SectionTitle("To check", toCheck.size)
            }
            items(toCheck, key = { it.id }) { item ->
                ItemCard(
                    item, today, settings.soonDays,
                    onClick = { model.edit(item); openForm() },
                    onRemove = { removeWithUndo(model, item, scope, snackbar) },
                )
            }
            item {
                Panel(MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Text("Reminders", style = MaterialTheme.typography.titleMedium)
                    if (!allowed) {
                        Text("Notifications are off, so reminders won't appear.", color = MaterialTheme.colorScheme.error)
                        if (Build.VERSION.SDK_INT >= 33) {
                            Button(onClick = { askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text("Allow notifications")
                            }
                        }
                        Text("If nothing happens, turn them on in Android's settings for this app.")
                    }
                    Text("Repeat clean-up", style = MaterialTheme.typography.titleSmall)
                    Choices(REPEATS.keys.toList(), REPEATS.entries.firstOrNull { it.value == settings.cleanupEveryDays }?.key ?: "") {
                        model.update(settings.copy(cleanupEveryDays = REPEATS.getValue(it)))
                    }
                    Text("Warn me before items expire", style = MaterialTheme.typography.titleSmall)
                    Choices(HEADS_UP.keys.toList(), HEADS_UP.entries.firstOrNull { it.value == settings.soonDays }?.key ?: "") {
                        model.update(settings.copy(soonDays = HEADS_UP.getValue(it)))
                    }
                    Text("Remind me at about", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(onClick = { pickingTime = true }) {
                        Text(
                            LocalTime.of(settings.reminderMinute / 60, settings.reminderMinute % 60)
                                .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)),
                        )
                    }
                }
            }
        }
    }

    if (pickingDate) {
        DayPickerDialog(
            initial = settings.nextCleanup ?: today,
            onDismiss = { pickingDate = false },
            onClear = { model.update(settings.copy(nextCleanup = null)); pickingDate = false },
            onPick = {
                model.update(settings.copy(nextCleanup = it))
                pickingDate = false
                if (!allowed && Build.VERSION.SDK_INT >= 33) {
                    askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
        )
    }
    if (pickingTime) {
        val time = rememberTimePickerState(settings.reminderMinute / 60, settings.reminderMinute % 60)
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            confirmButton = {
                TextButton(onClick = {
                    model.update(settings.copy(reminderMinute = time.hour * 60 + time.minute))
                    pickingTime = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingTime = false }) { Text("Cancel") } },
            text = { TimePicker(time) },
        )
    }
}

/** A rounded block that groups related controls. */
@Composable
fun Panel(colour: Color, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = colour, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content) }
}
