package app.pantrytracker

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.pantrytracker.ui.PantryUi

class MainActivity : ComponentActivity() {
    private val model: PantryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PantryUi(model) }
        // Not when the screen is only being rebuilt, e.g. after rotating.
        if (savedInstanceState == null) handleWidgetTap(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleWidgetTap(intent)
    }

    private fun handleWidgetTap(intent: Intent) {
        model.widgetTap = when (intent.action) {
            ACTION_ADD -> WidgetTap.TYPE
            ACTION_SCAN -> WidgetTap.SCAN
            else -> return
        }
    }

    override fun onStart() {
        super.onStart()
        Household.get(this).startSync()
    }
}
