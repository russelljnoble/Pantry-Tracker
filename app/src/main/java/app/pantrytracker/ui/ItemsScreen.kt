package app.pantrytracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import app.pantrytracker.data.tagList
import app.pantrytracker.expiryText
import app.pantrytracker.freshness
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemsScreen(
    model: PantryViewModel, openForm: () -> Unit, openAppearance: () -> Unit, bottomBar: @Composable () -> Unit,
) {
    val loaded by model.items.collectAsStateWithLifecycle()
    val today = rememberToday()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val store = AppearanceStore.get(context)
    val look by store.appearance.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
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

    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
            )
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { result ->
                result.rawValue?.let { model.addFromBarcode(it); openForm() }
            }
            .addOnFailureListener {
                scope.launch {
                    snackbar.showSnackbar("The scanner isn't ready. Check your connection and try again, or add by hand.")
                }
            }
    }

    LaunchedEffect(model.widgetTap) {
        if (model.widgetTap == WidgetTap.SCAN) {
            model.widgetTap = null
            scan()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("Pantry Tracker", style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    IconButton(onClick = openAppearance) {
                        Icon(Icons.Filled.Settings, contentDescription = "Appearance")
                    }
                },
            )
        },
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtendedFloatingActionButton(
                    onClick = { model.edit(Item(location = location ?: LOCATIONS.first())); openForm() },
                ) { Text("Add by hand") }
                ExtendedFloatingActionButton(
                    onClick = ::scan,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Scan") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { padding ->
        // Bottom space keeps the Scan button and Add buttons off the last card.
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                TextField(
                    value = search, onValueChange = { search = it }, singleLine = true,
                    placeholder = { Text("Search name, brand or tag") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
            item {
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
            shown.groupBy { freshness(it.expiryDay, today, model.settings.soonDays) }.forEach { (group, members) ->
                // A search looks inside collapsed groups too.
                val open = search.isNotBlank() || group !in look.collapsed
                item(key = group) {
                    SectionTitle(groupTitle(group), members.size, open) {
                        store.save(look.copy(collapsed = if (open) look.collapsed + group else look.collapsed - group))
                    }
                }
                if (open) items(members, key = { it.id }) { item ->
                    ItemCard(
                        item, today, model.settings.soonDays,
                        onClick = { model.edit(item); openForm() },
                        onRemove = { removeWithUndo(model, item, scope, snackbar) },
                    )
                }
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

@Composable
fun SectionTitle(title: String, count: Int, open: Boolean = true, onToggle: (() -> Unit)? = null) {
    val toggle = if (onToggle == null) Modifier else Modifier
        .clickable(onClickLabel = if (open) "collapse" else "expand", onClick = onToggle)
        .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
    Row(
        Modifier.fillMaxWidth().then(toggle).heightIn(min = 48.dp).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            "$count", Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onToggle != null) Icon(
            if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
            if (filtered) "Try another search or turn off a filter." else "Scan a barcode to add your first item.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}

fun removeWithUndo(
    model: PantryViewModel, item: Item, scope: CoroutineScope, snackbar: SnackbarHostState,
) {
    model.delete(item)
    scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(
            "${item.name} removed", actionLabel = "Undo", duration = SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) model.restore(item)
    }
}

@Composable
private fun Filter(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected, onClick, label = { Text(label) }, shape = CircleShape)
}

@Composable
fun ItemCard(item: Item, today: Long, soonDays: Int, onClick: () -> Unit, onRemove: () -> Unit) {
    val (labelColour, labelText) = freshnessColours(freshness(item.expiryDay, today, soonDays))
    Surface(
        onClick = onClick, shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CategoryTile(item.category)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (item.quantity > 1) "${item.name} × ${item.quantity}" else item.name,
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(color = labelColour, contentColor = labelText, shape = CircleShape) {
                        Text(
                            expiryText(item.expiryDay, today), Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    Text(
                        item.location, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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

@Composable
fun CategoryTile(category: String, size: Dp = 48.dp) {
    Box(
        Modifier.size(size).background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.small)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) { Text(categoryEmoji(category), fontSize = (size.value * 0.5f).sp) }
}
