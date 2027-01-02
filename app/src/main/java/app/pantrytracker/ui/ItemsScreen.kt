package app.pantrytracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pantrytracker.AppearanceStore
import app.pantrytracker.Freshness
import app.pantrytracker.PantryViewModel
import app.pantrytracker.R
import app.pantrytracker.WidgetTap
import app.pantrytracker.data.Item
import app.pantrytracker.data.LOCATIONS
import app.pantrytracker.data.Outcome
import app.pantrytracker.data.ShoppingEntry
import app.pantrytracker.data.tagList
import app.pantrytracker.expiryText
import app.pantrytracker.freshness
import app.pantrytracker.opened
import app.pantrytracker.openedLocation
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun ItemsScreen(
    model: PantryViewModel, openForm: () -> Unit, openAppearance: () -> Unit,
    /** Given the location being filtered by, if any. */
    bottomBar: @Composable (String?) -> Unit,
) {
    val loaded by model.items.collectAsStateWithLifecycle()
    val today = rememberToday()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val store = AppearanceStore.get(context)
    val look by store.appearance.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var location by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }

    val items = loaded.orEmpty()
    val categories = items.map { it.category }.distinct().sorted()
    val tags = items.flatMap { it.tagList }.distinct().sorted()
    // A filter whose last item was removed no longer has a chip, so it must not keep filtering.
    val activeCategory = category?.takeIf { it in categories }
    val activeTag = tag?.takeIf { it in tags }
    val shown = items.filter { item ->
        (location == null || item.location == location) &&
            (activeCategory == null || item.category == activeCategory) &&
            (activeTag == null || activeTag in item.tagList) &&
            (search.isBlank() || listOf(item.name, item.brand, item.tags)
                .any { it.contains(search.trim(), ignoreCase = true) })
    }

    val scan = rememberScanner(snackbar) { model.addFromBarcode(it); openForm() }
    val remove = rememberRemover(model, scope, snackbar)
    fun stopSearching() { search = ""; searching = false }
    BackHandler(searching) { stopSearching() }

    LaunchedEffect(model.widgetTap) {
        if (model.widgetTap == WidgetTap.SCAN) {
            model.widgetTap = null
            scan()
        }
    }

    val groups = shown.groupBy { freshness(it.expiryDay, today, model.settings.soonDays) }.toList()
    // A search looks inside collapsed groups too.
    fun isOpen(group: Freshness) = search.isNotBlank() || group !in look.collapsed

    BigTitleScreen(
        "Pantry Tracker", if (items.isEmpty()) null else summary(items, today, model.settings.soonDays),
        actions = {
            IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, contentDescription = "Search") }
            IconButton(onClick = scan) { Icon(painterResource(R.drawable.ic_scan), contentDescription = "Scan a barcode") }
            IconButton(onClick = openAppearance) { Icon(Icons.Filled.Settings, contentDescription = "Appearance") }
        },
        toolbar = if (!searching) null else ({ SearchField(search, { search = it }, onClose = ::stopSearching) }),
        bottomBar = { bottomBar(location) },
        snackbar = snackbar,
    ) {
        item(key = "filters") {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LOCATIONS.forEach { Filter(it, it == location) { location = it.takeIf { it != location } } }
                if (categories.size > 1) categories.forEach {
                    Filter("${categoryEmoji(it)} $it", it == activeCategory) { category = it.takeIf { it != activeCategory } }
                }
                tags.forEach { Filter("#$it", it == activeTag) { tag = it.takeIf { it != activeTag } } }
            }
        }
        if (loaded != null && shown.isEmpty()) item { EmptyPantry(filtered = items.isNotEmpty()) }
        groups.forEachIndexed { index, (group, members) ->
            val open = isOpen(group)
            val toggle = {
                store.save(look.copy(collapsed = if (open) look.collapsed + group else look.collapsed - group))
            }
            item(key = group) {
                if (open) SectionTitle(groupTitle(group), members.size, toggle)
                // Collapsed groups next to each other share one card.
                else CollapsedGroup(
                    groupTitle(group), members.size,
                    first = index == 0 || isOpen(groups[index - 1].first),
                    last = index == groups.lastIndex || isOpen(groups[index + 1].first), toggle,
                )
            }
            if (open) itemRows(members, today, model.settings.soonDays, { model.edit(it); openForm() }, remove)
        }
    }
}

/** For example "1 expired, 2 to use soon". */
fun summary(items: List<Item>, today: Long, soonDays: Int): String {
    val counts = items.groupingBy { freshness(it.expiryDay, today, soonDays) }.eachCount()
    return listOfNotNull(
        counts[Freshness.EXPIRED]?.let { "$it expired" }, counts[Freshness.SOON]?.let { "$it to use soon" },
    ).joinToString().ifEmpty { "Nothing to use up soon" }
}

@Composable
private fun SearchField(text: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        text, onChange, Modifier.fillMaxWidth().padding(vertical = 4.dp).focusRequester(focus), singleLine = true,
        placeholder = { Text("Search name, brand or tag") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close search") } },
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

/** Returns a function that opens the barcode scanner. */
@Composable
fun rememberScanner(snackbar: SnackbarHostState, onScanned: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnScanned by rememberUpdatedState(onScanned)
    return {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
            )
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { result -> result.rawValue?.let { currentOnScanned(it) } }
            .addOnFailureListener {
                scope.launch {
                    snackbar.showSnackbar("The scanner isn't ready. Check your connection and try again, or add by hand.")
                }
            }
    }
}

private fun groupTitle(group: Freshness) = when (group) {
    Freshness.EXPIRED -> "Expired"
    Freshness.SOON -> "Use soon"
    Freshness.FRESH -> "Good for now"
    Freshness.UNDATED -> "No expiry date"
}

/** The small heading above an open group's card. */
@Composable
fun SectionTitle(title: String, count: Int, onCollapse: (() -> Unit)? = null) {
    val toggle = if (onCollapse == null) Modifier else Modifier
        .clickable(onClickLabel = "collapse", onClick = onCollapse).semantics { stateDescription = "Expanded" }
    val colour = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().then(toggle).heightIn(min = 48.dp).padding(start = 26.dp, end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = colour)
        Text("$count", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colour)
        if (onCollapse != null) Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null, tint = colour)
    }
}

@Composable
private fun CollapsedGroup(title: String, count: Int, first: Boolean, last: Boolean, onExpand: () -> Unit) {
    Surface(
        onClick = onExpand, shape = cardShape(first, last), color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().padding(start = gutter, end = gutter, top = if (first) 12.dp else 0.dp)
            .semantics { stateDescription = "Collapsed" },
    ) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            if (!first) Line()
            CardRow(title) {
                Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(
                    Icons.Filled.KeyboardArrowDown, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EmptyPantry(filtered: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_jar), contentDescription = null,
            Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            if (filtered) "No matches" else "Nothing here yet",
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        )
        Text(
            if (filtered) "Try another search or turn off a filter." else "Tap + to add your first item, or scan its barcode.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}

/** Returns a function that asks what happened to an item before taking it off the list. */
@Composable
fun rememberRemover(model: PantryViewModel, scope: CoroutineScope, snackbar: SnackbarHostState): (Item) -> Unit {
    var asking by remember { mutableStateOf<Item?>(null) }
    var opening by remember { mutableStateOf<Item?>(null) }
    val household by model.householdCode.collectAsStateWithLifecycle()

    fun offerUndo(message: String, undo: () -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) undo()
        }
    }

    asking?.let { item ->
        RemoveDialog(
            item, inHousehold = household != null, onDismiss = { asking = null },
            onDelete = {
                asking = null
                model.delete(item)
                offerUndo("${item.name} deleted") { model.restore(item) }
            },
            onOpen = { asking = null; opening = item },
            onFinish = { used, quantity, addToList ->
                asking = null
                val outcome = Outcome(item.name, item.category, used, quantity, LocalDate.now().toEpochDay())
                model.finish(item, outcome)
                val entry = ShoppingEntry(item.name, item.category)
                if (addToList) model.addToShopping(entry)
                val what = if (quantity > 1) "$quantity × ${item.name}" else item.name
                offerUndo("$what marked as ${if (used) "used" else "discarded"}") {
                    model.undoFinish(item, outcome)
                    if (addToList) model.removeFromShopping(entry) // Does nothing if it was on the list already.
                }
            },
        )
    }
    opening?.let { item ->
        OpenDialog(model, item, onDismiss = { opening = null }) { days, location ->
            opening = null
            val opened = model.open(item, days, location)
            offerUndo("${item.name} marked as opened") { model.undoOpen(item, opened) }
        }
    }
    return { asking = it }
}

@Composable
private fun RemoveDialog(
    item: Item, inHousehold: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit, onOpen: () -> Unit,
    onFinish: (used: Boolean, quantity: Int, addToList: Boolean) -> Unit,
) {
    var quantity by remember(item) { mutableIntStateOf(1) }
    var addToList by remember(item) { mutableStateOf(false) }
    val last = quantity == item.quantity
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What happened to ${item.name}?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.quantity > 1) {
                    CardRow("How many?") { Stepper(quantity, 1..item.quantity) { quantity = it } }
                    TextButton(onClick = { quantity = item.quantity }, enabled = quantity < item.quantity) {
                        Text("All ${item.quantity}")
                    }
                }
                if (last) Row(
                    Modifier.fillMaxWidth().toggleable(addToList, role = Role.Checkbox) { addToList = it }.heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(addToList, onCheckedChange = null)
                    Text("Add to shopping list", color = MaterialTheme.colorScheme.onSurface)
                }
                Button(onClick = { onFinish(true, quantity, last && addToList) }, Modifier.fillMaxWidth()) { Text("Used") }
                Button(onClick = { onFinish(false, quantity, last && addToList) }, Modifier.fillMaxWidth(), colors = quietButton()) { Text("Discarded") }
                if (item.openedDay == null) Button(onClick = onOpen, Modifier.fillMaxWidth(), colors = quietButton()) { Text("Just opened") }
                TextButton(
                    onClick = onDelete, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(if (item.quantity > 1) "Delete all ${item.quantity}" else "Delete") }
                Text(
                    "Delete is for items added by mistake, and isn't counted." +
                        if (inHousehold) " Any choice changes the pantry for your whole household." else "",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The steps get longer, so that a few taps reach any of them. */
private val OPEN_DAYS = (1..14) + listOf(21, 30, 60, 90, 180, 365)

/** Asks how long an opened item keeps. Shows once the usual answer for it is known. */
@Composable
fun OpenDialog(model: PantryViewModel, item: Item, onDismiss: () -> Unit, onOpen: (Int, String) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    var location by rememberSaveable { mutableStateOf(openedLocation(item)) }
    LaunchedEffect(item.remoteId) { if (chosen == null) chosen = model.openDays(item) }
    val days = chosen ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open ${item.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CardRow("Use within") {
                    Stepper(days, 1..OPEN_DAYS.last()) { new ->
                        chosen = if (new > days) OPEN_DAYS.first { it > days } else OPEN_DAYS.last { it < days }
                    }
                    Text(if (days == 1) "day" else "days")
                }
                MenuRow("Keep it in", LOCATIONS, location) { location = it }
                val day = item.opened(LocalDate.now().toEpochDay(), days, location, item.remoteId).expiryDay!!
                Text("New expiry date: ${formatDay(day)}", color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "This is a typical time. If the pack gives its own, use that. It's remembered for next time." +
                        if (item.quantity > 1) " One is opened; the rest keep their date." else "",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onOpen(days, location) }) { Text("Mark as opened") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Filter(label: String, selected: Boolean, onClick: () -> Unit) =
    Pill(label, selected, MaterialTheme.colorScheme.surfaceContainerLowest, onClick = onClick)

/** The items as rows of one card. */
fun LazyListScope.itemRows(
    items: List<Item>, today: Long, soonDays: Int, onClick: (Item) -> Unit, onRemove: (Item) -> Unit,
) = itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
    ItemRow(item, today, soonDays, index == 0, index == items.lastIndex, { onClick(item) }, { onRemove(item) })
}

@Composable
private fun ItemRow(
    item: Item, today: Long, soonDays: Int, first: Boolean, last: Boolean, onClick: () -> Unit, onRemove: () -> Unit,
) {
    Surface(
        onClick = onClick, shape = cardShape(first, last), color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
    ) {
        Column {
            if (!first) Box(Modifier.padding(start = 76.dp, end = 18.dp)) { Line() }
            Row(
                Modifier.heightIn(min = 76.dp).padding(start = 18.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CategoryTile(item.category, 44.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (item.quantity > 1) "${item.name} × ${item.quantity}" else item.name,
                        style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    val expiry = freshnessColour(freshness(item.expiryDay, today, soonDays))
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(expiry, fontWeight = FontWeight.SemiBold)) { append(expiryText(item.expiryDay, today)) }
                            if (item.estimated) append(" (estimate)")
                            append(", ${item.location.lowercase()}")
                            if (item.openedDay != null) append(", opened")
                        },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (item.tags.isNotEmpty()) Text(
                        item.tagList.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onRemove) {
                    Icon(
                        Icons.Outlined.Delete, contentDescription = "Remove ${item.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun CategoryTile(category: String, size: Dp = 48.dp) {
    Box(
        Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) { Text(categoryEmoji(category), fontSize = (size.value * 0.5f).sp) }
}
