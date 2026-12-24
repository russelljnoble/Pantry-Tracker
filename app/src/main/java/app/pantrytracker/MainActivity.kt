package app.pantrytracker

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
    }

    override fun onStart() {
        super.onStart()
        Household.get(this).startSync()
    }
}
