package app.pantrytracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pantrytracker.PantryViewModel
import app.pantrytracker.data.LOCATIONS
import app.pantrytracker.data.ShoppingEntry
import app.pantrytracker.data.suggestions
import app.pantrytracker.parseShopping
import kotlinx.coroutines.launch

@Composable
fun ShoppingScreen(model: PantryViewModel, openPutAway: () -> Unit, bottomBar: @Composable (onAdd: () -> Unit) -> Unit) {
    val entries by model.shopping.collectAsStateWithLifecycle()
    val known by model.remembered.collectAsStateWithLifecycle()
    val problem by model.shoppingProblem.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    var text by rememberSaveable { mutableStateOf("") }

    val (ticked, toBuy) = entries.partition { it.ticked }
    fun add(typed: String) {
        if (typed.isNotBlank()) model.addToShopping(typed)
        text = ""
    }
    val remove = { entry: ShoppingEntry ->
        model.removeFromShopping(entry)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("${entry.name} removed", actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) model.saveShopping(entry)
        }
        Unit
    }

    BigTitleScreen(
        "Shopping", if (entries.isEmpty()) null else "${toBuy.size} to buy",
        bottomBar = {
            bottomBar {
                // The field may have scrolled away, and can only take focus once it is back.
                scope.launch { list.scrollToItem(0); withFrameNanos { }; focus.requestFocus() }
            }
        },
        snackbar = snackbar, state = list,
    ) {
        item(key = "add") {
            problem?.let { Panel { Text(it, color = MaterialTheme.colorScheme.error) } }
            FieldCard {
                TextField(
                    text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, colors = plainField(),
                    placeholder = { Text("Add an item, e.g. eggs x 2") },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions { add(text) },
                    trailingIcon = {
                        IconButton(onClick = { add(text) }, enabled = text.isNotBlank()) {
                            Icon(Icons.Filled.Add, contentDescription = "Add to list")
                        }
                    },
                )
                val (name, amount) = parseShopping(text)
                val matches = suggestions(name, known)
                if (matches.isNotEmpty()) Suggestions(matches) { add(if (amount > 1) "${it.name} x $amount" else it.name) }
            }
        }
        if (entries.isEmpty()) item(key = "empty") {
            Text(
                "Your list is empty. You can also add things as you use them up: tap the bin beside an item, then tick " +
                    "“Add to shopping list”.",
                Modifier.padding(horizontal = 26.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        entryRows(toBuy, model::tick, remove)
        if (ticked.isNotEmpty()) {
            item(key = "trolley") { SectionTitle("In the trolley", ticked.size) }
            entryRows(ticked, model::tick, remove)
            item(key = "put away") {
                Button(
                    onClick = { model.startPuttingAway(ticked); openPutAway() },
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp).heightIn(min = 54.dp),
                ) { Text("Put away ${ticked.size}", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

private fun LazyListScope.entryRows(
    entries: List<ShoppingEntry>, onTick: (ShoppingEntry, Boolean) -> Unit, onRemove: (ShoppingEntry) -> Unit,
) = itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = gutter), shape = cardShape(index == 0, index == entries.lastIndex),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column {
            if (index > 0) Box(Modifier.padding(horizontal = 18.dp)) { Line() }
            Row(Modifier.heightIn(min = 60.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).toggleable(entry.ticked, role = Role.Checkbox) { onTick(entry, it) }
                        .heightIn(min = 60.dp).padding(start = 18.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Checkbox(entry.ticked, onCheckedChange = null)
                    Text(
                        if (entry.quantity > 1) "${entry.name} × ${entry.quantity}" else entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        textDecoration = if (entry.ticked) TextDecoration.LineThrough else null,
                        color = if (entry.ticked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = { onRemove(entry) }) {
                    Icon(
                        Icons.Filled.Close, contentDescription = "Take ${entry.name} off the list",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Moves what was bought into the pantry, asking only for what can't be known. */
@Composable
fun PutAwayScreen(model: PantryViewModel, openDateCamera: () -> Unit, onClose: () -> Unit) {
    val today = rememberToday()
    var pickingFor by rememberSaveable { mutableStateOf<String?>(null) }
    val items = model.puttingAway
    // Nothing to show if Android restarted the app meanwhile; the list still has everything.
    LaunchedEffect(items.isEmpty()) { if (items.isEmpty()) onClose() }

    BigTitleScreen(
        "Put away", "Add the dates you know", bottomBar = {
            BottomButtons("Put away", { model.finishPuttingAway(); onClose() }, onCancel = onClose)
        },
    ) {
        items.forEach { item ->
            item(key = item.remoteId) {
                SectionTitle(item.name, item.quantity)
                Panel(spacing = 0) {
                    MenuRow("Where it lives", LOCATIONS, item.location) { model.relocate(item, it) }
                }
                ExpiryCard(
                    item.expiryDay, today, item.estimated, openCamera = { model.dateFor = item.remoteId; openDateCamera() },
                    openCalendar = { pickingFor = item.remoteId },
                ) { model.setDate(item.remoteId, it) }
            }
        }
    }
    pickingFor?.let { id ->
        DayPickerDialog(
            initial = items.firstOrNull { it.remoteId == id }?.expiryDay ?: today,
            onDismiss = { pickingFor = null },
            onClear = { model.setDate(id, null); pickingFor = null },
            startWithCalendar = true,
            onPick = { model.setDate(id, it); pickingFor = null },
        )
    }
}
