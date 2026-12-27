package app.pantrytracker

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.pantrytracker.ui.PantryTheme
import app.pantrytracker.ui.WidgetSettingsScreen

/** Opened by the launcher when the widget is added or edited. */
class WidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Every option has a default, so leaving this screen keeps the widget rather than cancelling it.
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        AddFoodWidget.updateAll(this)
        enableEdgeToEdge()
        setContent { PantryTheme { WidgetSettingsScreen(onDone = ::finish) } }
    }
}
