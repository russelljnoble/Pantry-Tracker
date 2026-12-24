package app.pantrytracker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.pantrytracker.PantryViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val Light = lightColorScheme(
    primary = Color(0xFF2E6B4F),
    primaryContainer = Color(0xFFB8E6CD),
    onPrimaryContainer = Color(0xFF002114),
    secondaryContainer = Color(0xFFD5E8DC),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9DD4B5),
    onPrimary = Color(0xFF003824),
    primaryContainer = Color(0xFF155239),
    onPrimaryContainer = Color(0xFFB8E6CD),
    secondaryContainer = Color(0xFF364B3F),
)

@Composable
fun PantryUi(model: PantryViewModel) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light) {
        val nav = rememberNavController()
        val openForm = { nav.navigate("edit") { launchSingleTop = true } }
        NavHost(nav, startDestination = "items") {
            composable("items") { ItemsScreen(model, openForm) { BottomBar(nav, "items") } }
            composable("cleanup") { CleanupScreen(model, openForm) { BottomBar(nav, "cleanup") } }
            composable("household") { HouseholdScreen(model) { BottomBar(nav, "household") } }
            composable("edit") { EditScreen(model, onClose = { nav.popBackStack("edit", inclusive = true) }) }
        }
    }
}

@Composable
private fun BottomBar(nav: NavHostController, current: String) {
    NavigationBar {
        listOf(
            Triple("items", "Items", Icons.Filled.Home),
            Triple("cleanup", "Clean-up", Icons.Filled.DateRange),
            Triple("household", "Household", Icons.Filled.Person),
        ).forEach { (route, label, icon) ->
            NavigationBarItem(
                selected = route == current,
                onClick = {
                    nav.navigate(route) {
                        popUpTo("items") { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(label) },
            )
        }
    }
}

/** Today's date, refreshed when the app returns to the foreground. */
@Composable
fun rememberToday(): Long {
    var today by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now().toEpochDay()
        onPauseOrDispose { }
    }
    return today
}

private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
fun formatDay(day: Long): String = LocalDate.ofEpochDay(day).format(dateFormat)

private const val DAY_MILLIS = 86_400_000L

/** Material's date picker works in UTC midnights, which map directly to epoch days. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPickerDialog(
    initial: Long, onDismiss: () -> Unit, onClear: (() -> Unit)? = null, onPick: (Long) -> Unit,
) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial * DAY_MILLIS)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = { state.selectedDateMillis?.let { onPick(Math.floorDiv(it, DAY_MILLIS)) } },
            ) { Text("OK") }
        },
        dismissButton = {
            Row {
                if (onClear != null) TextButton(onClick = onClear) { Text("No date") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) { DatePicker(state) }
}
