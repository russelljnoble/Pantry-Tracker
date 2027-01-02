package app.pantrytracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pantrytracker.PantryViewModel
import app.pantrytracker.R
import app.pantrytracker.data.CATEGORIES
import app.pantrytracker.data.LOCATIONS
import app.pantrytracker.data.Remembered
import app.pantrytracker.data.remembered
import app.pantrytracker.data.suggestions
import app.pantrytracker.unopened

@Composable
fun EditScreen(model: PantryViewModel, openDateCamera: () -> Unit, onClose: () -> Unit) {
    val draft = model.draft
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var opening by rememberSaveable { mutableStateOf(false) }
    val known by model.remembered.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

    val snackbar = remember { SnackbarHostState() }
    val scan = rememberScanner(snackbar) { model.addFromBarcode(it, model.draft) }
    val today = rememberToday()

    BigTitleScreen(
        if (draft.id == 0L) "Add item" else "Edit item",
        bottomBar = {
            BottomButtons(
                "Save", { model.saveDraft(); onClose() }, enabled = draft.name.isNotBlank(), onCancel = onClose,
            )
        },
        snackbar = snackbar,
    ) {
        // One list entry, so that fields keep their state while scrolled out of sight.
        item {
            if (model.lookingUp) Column(
                Modifier.padding(horizontal = 26.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Looking up ${draft.barcode}…")
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            model.lookupMessage?.let {
                Text(it, Modifier.padding(horizontal = 26.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
            }

            FieldCard {
                TextField(
                    draft.name, model::typeName, Modifier.fillMaxWidth(),
                    label = { Text("Name") }, singleLine = true, keyboardOptions = sentences, colors = plainField(),
                    trailingIcon = if (draft.id != 0L) null else ({
                        IconButton(onClick = scan) {
                            Icon(
                                painterResource(R.drawable.ic_scan), contentDescription = "Scan a barcode",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }),
                )
                // Only for new items: an existing one already has its details.
                val matches = if (draft.id != 0L) emptyList() else suggestions(draft.name, known).filter {
                    it != draft.remembered()
                }
                if (matches.isNotEmpty()) Suggestions(matches) { model.fillFrom(it); focus.clearFocus() }
                Inset { Line() }
                TextField(
                    draft.brand, { model.draft = model.draft.copy(brand = it) }, Modifier.fillMaxWidth(),
                    label = { Text("Brand (optional)") }, singleLine = true, keyboardOptions = sentences, colors = plainField(),
                )
            }

            ExpiryCard(
                draft.expiryDay, today, draft.estimated, openCamera = { model.dateFor = null; openDateCamera() },
                openCalendar = { pickingDate = true },
            ) { model.setDate(null, it) }

            if (draft.id != 0L) Panel(spacing = 0) {
                val openedDay = draft.openedDay
                CardRow(if (openedDay == null) "Not opened" else "Opened ${formatDay(openedDay)}") {
                    if (openedDay == null) TextButton(onClick = { opening = true }, enabled = draft.name.isNotBlank()) { Text("Mark as opened") }
                    else TextButton(onClick = { model.draft = model.draft.unopened() }) { Text("Undo") }
                }
            }

            Panel(spacing = 0) {
                MenuRow("Where it lives", LOCATIONS, draft.location, onSelect = model::chooseLocation)
                Line()
                MenuRow("Category", CATEGORIES, draft.category, emoji = true, onSelect = model::chooseCategory)
                Line()
                CardRow("Quantity") {
                    Stepper(draft.quantity, 1..Int.MAX_VALUE) { model.draft = model.draft.copy(quantity = it) }
                }
            }

            FieldCard {
                TextField(
                    draft.tags, { model.draft = model.draft.copy(tags = it) }, Modifier.fillMaxWidth(),
                    label = { Text("Tags") }, singleLine = true, colors = plainField(),
                    supportingText = { Text("Separate with commas, e.g. lunchbox, gluten free") },
                )
                Inset { Line() }
                TextField(
                    draft.notes, { model.draft = model.draft.copy(notes = it) }, Modifier.fillMaxWidth(),
                    label = { Text("Notes (optional)") }, keyboardOptions = sentences, colors = plainField(),
                )
            }
        }
    }

    if (pickingDate) {
        DayPickerDialog(
            initial = draft.expiryDay ?: today,
            onDismiss = { pickingDate = false },
            onClear = { model.setDate(null, null); pickingDate = false },
            startWithCalendar = true,
            onPick = { model.setDate(null, it); pickingDate = false },
        )
    }
    if (opening) OpenDialog(model, model.tidyDraft(), onDismiss = { opening = false }) { days, location ->
        opening = false
        model.open(model.tidyDraft(), days, location)
        onClose()
    }
}

@Composable
private fun Inset(content: @Composable () -> Unit) = Box(Modifier.padding(horizontal = 16.dp)) { content() }

/** A card for text fields, which bring their own padding. */
@Composable
fun FieldCard(content: @Composable ColumnScope.() -> Unit) = Surface(
    Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 6.dp),
    shape = cardShape(first = true, last = true), color = MaterialTheme.colorScheme.surfaceContainerLowest,
) { Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), content = content) }

/** The date, with wheels that open under it when tapped. */
@Composable
fun ExpiryCard(
    day: Long?, today: Long, estimated: Boolean, openCamera: () -> Unit, openCalendar: () -> Unit, onChange: (Long?) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    // What the wheels last reported. A different date came from the calendar, so they start again from it.
    var fromWheels by remember { mutableStateOf(day) }
    var wheelsVersion by remember { mutableIntStateOf(0) }
    LaunchedEffect(day) {
        if (day != fromWheels) { fromWheels = day; wheelsVersion++ }
    }
    Panel(spacing = 0) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clickable(onClickLabel = if (open) "close" else "change") {
                    if (!open && day == null) { fromWheels = today; onChange(today) }
                    open = !open
                }.padding(vertical = 8.dp),
            ) {
                Text(
                    if (estimated) "Expiry date (estimate)" else "Expiry date", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    day?.let(::formatDay) ?: "Choose a date", style = MaterialTheme.typography.titleMedium,
                    color = if (day == null) MaterialTheme.colorScheme.primary else Color.Unspecified,
                )
            }
            if (day != null) TextButton(onClick = { open = false; onChange(null) }) { Text("No date") }
            IconButton(onClick = openCamera) {
                Icon(
                    painterResource(R.drawable.ic_camera), contentDescription = "Read date with camera",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = openCalendar) {
                Icon(Icons.Filled.DateRange, contentDescription = "Use calendar", tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (estimated) Text(
            "A typical time for fresh produce. Change it if yours looks riper or fresher.",
            Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (open && day != null) {
            // Without this, a wheel that reaches its end would start scrolling the form.
            val keepScroll = remember {
                object : NestedScrollConnection {
                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
                    override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
                }
            }
            key(wheelsVersion) {
                Box(Modifier.nestedScroll(keepScroll)) { DateWheels(day) { fromWheels = it; onChange(it) } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choices(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            Pill(option, option == selected) { onSelect(option) }
        }
    }
}

@Composable
fun Suggestions(matches: List<Remembered>, onPick: (Remembered) -> Unit) {
    Surface(
        Modifier.padding(horizontal = 8.dp, vertical = 4.dp), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column {
            Text(
                "Added before", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            matches.forEach { match ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(match) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CategoryTile(match.category, 40.dp)
                    Column {
                        Text(match.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            listOf(match.brand, match.location, match.category).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
