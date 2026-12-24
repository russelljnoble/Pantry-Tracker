package app.pantrytracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pantrytracker.Freshness
import app.pantrytracker.PantryViewModel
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
fun ItemsScreen(model: PantryViewModel, openForm: () -> Unit, bottomBar: @Composable () -> Unit) {
    val loaded by model.items.collectAsStateWithLifecycle()
    val today = rememberToday()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pantry Tracker") },
                actions = {
                    TextButton(onClick = { model.edit(Item(location = location ?: LOCATIONS.first())); openForm() }) {
                        Text("Add by hand")
                    }
                },
            )
        },
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = ::scan,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Scan") },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            OutlinedTextField(
                value = search, onValueChange = { search = it }, singleLine = true,
                placeholder = { Text("Search name, brand or tag") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            ChipRow(LOCATIONS, location) { location = it }
            if (categories.size > 1) ChipRow(categories, activeCategory) { category = it }
            if (tags.isNotEmpty()) ChipRow(tags, activeTag, prefix = "#") { tag = it }
            HorizontalDivider()
            if (loaded != null && shown.isEmpty()) {
                Text(
                    if (items.isEmpty()) "Nothing here yet. Scan a barcode to add your first item."
                    else "No items match these filters.",
                    Modifier.padding(24.dp),
                )
            }
            // Bottom space keeps the Scan button off the last row.
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(shown, key = { it.id }) { item ->
                    ItemRow(
                        item, today, model.settings.soonDays,
                        onClick = { model.edit(item); openForm() },
                        onRemove = { removeWithUndo(model, item, scope, snackbar) },
                    )
                }
            }
        }
    }
}

fun removeWithUndo(
    model: PantryViewModel, item: Item, scope: CoroutineScope, snackbar: SnackbarHostState,
) {
    model.delete(item)
    scope.launch {
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(
            "${item.name} removed", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short,
        )
        if (result == SnackbarResult.ActionPerformed) model.restore(item)
    }
}

@Composable
private fun ChipRow(options: List<String>, selected: String?, prefix: String = "", onSelect: (String?) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option.takeIf { it != selected }) },
                label = { Text(prefix + option) },
            )
        }
    }
}

@Composable
fun ItemRow(item: Item, today: Long, soonDays: Int, onClick: () -> Unit, onRemove: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        overlineContent = { Text("${item.location} · ${item.category}") },
        headlineContent = { Text(if (item.quantity > 1) "${item.name} × ${item.quantity}" else item.name) },
        supportingContent = {
            Column {
                val colour = when (freshness(item.expiryDay, today, soonDays)) {
                    Freshness.EXPIRED -> MaterialTheme.colorScheme.error
                    Freshness.SOON -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(expiryText(item.expiryDay, today), color = colour)
                if (item.tags.isNotEmpty()) Text(item.tagList.joinToString(" ") { "#$it" })
            }
        },
        trailingContent = {
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Delete, contentDescription = "Remove ${item.name}")
            }
        },
    )
}
