package app.pantrytracker.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pantrytracker.PantryViewModel
import app.pantrytracker.displayCode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdScreen(model: PantryViewModel, bottomBar: @Composable () -> Unit) {
    val code by model.householdCode.collectAsStateWithLifecycle()
    val problem by model.householdProblem.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    var confirmLeave by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = { TopAppBar(title = { Text("Household", style = MaterialTheme.typography.headlineMedium) }) }, bottomBar = bottomBar) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!model.householdAvailable) {
                Text("Household sharing isn't set up in this build of the app.", Modifier.padding(20.dp))
                return@Column
            }
            if (model.householdBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
            (model.householdError ?: problem)?.let { Text(it, Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error) }

            val current = code
            if (current == null) {
                Panel(MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Text("Share one pantry with the people you live with. Everyone can add, edit and remove items.")
                    Text("Items already on this phone will be added to the household.")
                    Button(
                        onClick = model::createHousehold, enabled = !model.householdBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Create a household") }
                }
                Panel(MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Text("Or join one", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        typed, { typed = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Household code") },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false,
                        ),
                    )
                    OutlinedButton(
                        onClick = { model.joinHousehold(typed) },
                        enabled = typed.isNotBlank() && !model.householdBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Join") }
                }
            } else {
                Panel(MaterialTheme.colorScheme.primaryContainer) {
                    Text("Your household code", style = MaterialTheme.typography.titleSmall)
                    Text(displayCode(current), style = MaterialTheme.typography.displaySmall)
                    Text("Anyone with this code can join and change the pantry, so only share it with your household.")
                    Button(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                                Intent.EXTRA_TEXT, "Join our Pantry Tracker household with the code ${displayCode(current)}",
                            )
                            context.startActivity(Intent.createChooser(send, null))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Share code") }
                    OutlinedButton(
                        onClick = { confirmLeave = true }, enabled = !model.householdBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Leave household") }
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave household?") },
            text = { Text("This phone keeps a copy of the items but stops sharing changes. You'll need the code to come back.") },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; typed = ""; model.leaveHousehold() }) { Text("Leave") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Cancel") } },
        )
    }
}
