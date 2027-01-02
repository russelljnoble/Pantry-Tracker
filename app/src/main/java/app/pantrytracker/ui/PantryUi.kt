package app.pantrytracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.pantrytracker.PantryViewModel
import app.pantrytracker.WidgetTap
import app.pantrytracker.data.Item
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun PantryUi(model: PantryViewModel) {
    PantryTheme {
        val nav = rememberNavController()
        val openForm = { nav.navigate("edit") { launchSingleTop = true } }
        LaunchedEffect(model.widgetTap) {
            when (model.widgetTap) {
                // Leaves a form that is already open alone, so nothing typed is lost.
                WidgetTap.TYPE -> {
                    if (nav.currentDestination?.route !in setOf("edit", "date", "putaway")) {
                        model.edit(Item())
                        openForm()
                    }
                    model.widgetTap = null
                }
                // The items screen starts the scanner.
                WidgetTap.SCAN -> nav.popBackStack("items", inclusive = false)
                null -> Unit
            }
        }
        val add = { location: String? ->
            model.edit(if (location == null) Item() else Item(location = location))
            openForm()
        }
        val openAppearance = { nav.navigate("appearance") { launchSingleTop = true } }
        NavHost(nav, startDestination = "items") {
            composable("items") {
                ItemsScreen(model, openForm, openAppearance) { location -> BottomBar(nav, "items") { add(location) } }
            }
            composable("shopping") {
                ShoppingScreen(model, openPutAway = { nav.navigate("putaway") { launchSingleTop = true } }) { onAdd ->
                    BottomBar(nav, "shopping", "Add to the list", onAdd)
                }
            }
            composable("putaway") {
                PutAwayScreen(
                    model, openDateCamera = { nav.navigate("date") { launchSingleTop = true } },
                    onClose = { nav.popBackStack("putaway", inclusive = true) },
                )
            }
            composable("cleanup") {
                CleanupScreen(model, openForm, openHistory = { nav.navigate("history") { launchSingleTop = true } }) {
                    BottomBar(nav, "cleanup") { add(null) }
                }
            }
            composable("history") { HistoryScreen(model, onClose = { nav.popBackStack("history", inclusive = true) }) }
            composable("household") { HouseholdScreen(model) { BottomBar(nav, "household") { add(null) } } }
            composable("appearance") { AppearanceScreen(onClose = { nav.popBackStack("appearance", inclusive = true) }) }
            composable("edit") {
                EditScreen(
                    model, openDateCamera = { nav.navigate("date") { launchSingleTop = true } },
                    onClose = { nav.popBackStack("edit", inclusive = true) },
                )
            }
            composable("date") {
                val close = { nav.popBackStack("date", inclusive = true) }
                DateCameraScreen(onClose = { close() }) { model.setDate(model.dateFor, it); close() }
            }
        }
    }
}

@Composable
private fun BottomBar(
    nav: NavHostController, current: String, addLabel: String = "Add food", onAdd: () -> Unit,
) = FloatingBar(
    current,
    onTab = { route ->
        nav.navigate(route) {
            popUpTo("items") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    },
    addLabel = addLabel, onAdd = onAdd,
)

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
