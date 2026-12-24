package app.pantrytracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.pantrytracker.PantryViewModel
import app.pantrytracker.data.CATEGORIES
import app.pantrytracker.data.LOCATIONS

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(model: PantryViewModel, onClose: () -> Unit) {
    val draft = model.draft
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (draft.id == 0L) "Add item" else "Edit item") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (model.lookingUp) {
                Text("Looking up ${draft.barcode}…")
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            model.lookupMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            OutlinedTextField(
                draft.name, { model.draft = model.draft.copy(name = it) }, Modifier.fillMaxWidth(),
                label = { Text("Name") }, singleLine = true, keyboardOptions = sentences,
            )
            OutlinedTextField(
                draft.brand, { model.draft = model.draft.copy(brand = it) }, Modifier.fillMaxWidth(),
                label = { Text("Brand (optional)") }, singleLine = true, keyboardOptions = sentences,
            )

            Text("Expiry date", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = { pickingDate = true }, Modifier.fillMaxWidth()) {
                Text(draft.expiryDay?.let(::formatDay) ?: "Choose a date")
            }

            Text("Where is it?", style = MaterialTheme.typography.titleSmall)
            Choices(LOCATIONS, draft.location) { model.draft = model.draft.copy(location = it) }

            Text("Category", style = MaterialTheme.typography.titleSmall)
            Choices(CATEGORIES, draft.category) { model.draft = model.draft.copy(category = it) }

            OutlinedTextField(
                draft.tags, { model.draft = model.draft.copy(tags = it) }, Modifier.fillMaxWidth(),
                label = { Text("Tags") }, singleLine = true,
                supportingText = { Text("Separate with commas, e.g. lunchbox, gluten free") },
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Quantity", style = MaterialTheme.typography.titleSmall)
                OutlinedButton(
                    enabled = draft.quantity > 1,
                    onClick = { model.draft = model.draft.copy(quantity = model.draft.quantity - 1) },
                ) { Text("−") }
                Text("${draft.quantity}")
                OutlinedButton(
                    onClick = { model.draft = model.draft.copy(quantity = model.draft.quantity + 1) },
                ) { Text("+") }
            }

            OutlinedTextField(
                draft.notes, { model.draft = model.draft.copy(notes = it) }, Modifier.fillMaxWidth(),
                label = { Text("Notes (optional)") }, keyboardOptions = sentences,
            )
            Button(
                enabled = draft.name.isNotBlank(),
                onClick = { model.saveDraft(); onClose() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save") }
        }
    }

    if (pickingDate) {
        DayPickerDialog(
            initial = draft.expiryDay ?: rememberToday(),
            onDismiss = { pickingDate = false },
            onClear = { model.draft = model.draft.copy(expiryDay = null); pickingDate = false },
            onPick = { model.draft = model.draft.copy(expiryDay = it); pickingDate = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choices(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(option == selected, { onSelect(option) }, label = { Text(option) })
        }
    }
}
