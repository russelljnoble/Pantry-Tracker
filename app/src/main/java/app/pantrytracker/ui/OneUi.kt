package app.pantrytracker.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Space between the cards and the sides of the screen. */
val gutter = 10.dp
private val corner = 26.dp

/** Rounds the outer corners of a card that is built from several rows. */
fun cardShape(first: Boolean, last: Boolean) = RoundedCornerShape(
    topStart = if (first) corner else 0.dp, topEnd = if (first) corner else 0.dp,
    bottomStart = if (last) corner else 0.dp, bottomEnd = if (last) corner else 0.dp,
)

/**
 * A screen in the One UI layout: a large centred title that scrolls away, leaving a small one in
 * the toolbar. The list runs on underneath a floating [bottomBar].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BigTitleScreen(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    /** Takes the place of the titles, e.g. while searching. */
    toolbar: (@Composable () -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
    snackbar: SnackbarHostState? = null,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val scrolled by remember { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    Scaffold(bottomBar = bottomBar, snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()), state,
            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp),
        ) {
            if (toolbar == null) item(key = "title") {
                Column(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 44.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        title, Modifier.semantics { heading() },
                        style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center,
                    )
                    if (subtitle != null) Text(
                        subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    )
                }
            }
            stickyHeader(key = "toolbar") {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                        .heightIn(min = 56.dp).padding(horizontal = gutter),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (toolbar != null) toolbar() else {
                        if (onBack != null) IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            if (scrolled) Text(
                                title, style = MaterialTheme.typography.titleLarge,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        actions()
                    }
                }
            }
            content()
        }
    }
}

/** The floating tabs, with the add button beside them. */
@Composable
fun FloatingBar(current: String, onTab: (String) -> Unit, addLabel: String, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            Modifier.weight(1f), shape = CircleShape, shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.surfaceContainerLow, // Lighter than the cards in dark mode.
        ) {
            Row(Modifier.height(64.dp).padding(5.dp).selectableGroup()) {
                listOf(
                    Triple("items", "Items", Icons.Filled.Home),
                    Triple("shopping", "Shopping", Icons.Filled.ShoppingCart),
                    Triple("cleanup", "Clean-up", Icons.Filled.DateRange),
                    Triple("household", "Household", Icons.Filled.Person),
                ).forEach { (route, label, icon) ->
                    val selected = route == current
                    val colour =
                        if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .selectable(selected, role = Role.Tab) { onTab(route) },
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(icon, contentDescription = null, Modifier.size(22.dp), tint = colour)
                        Text(
                            label, color = colour, style = MaterialTheme.typography.labelMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Surface(
            onClick = onAdd, Modifier.size(64.dp).semantics { contentDescription = addLabel }, shape = CircleShape,
            color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shadowElevation = 6.dp,
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Add, contentDescription = null, Modifier.size(30.dp)) }
        }
    }
}

/** One or two wide buttons fixed to the bottom of a form. */
@Composable
fun BottomButtons(confirm: String, onConfirm: () -> Unit, enabled: Boolean = true, onCancel: (() -> Unit)? = null) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onCancel != null) Button(
                onCancel, Modifier.weight(1f).height(54.dp),
                colors = ButtonDefaults.buttonColors(
                    MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface,
                ),
            ) { Text("Cancel", style = MaterialTheme.typography.titleMedium) }
            Button(onConfirm, Modifier.weight(1f).height(54.dp), enabled) {
                Text(confirm, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** A white block that groups related controls. */
@Composable
fun Panel(
    colour: Color = MaterialTheme.colorScheme.surfaceContainerLowest, spacing: Int = 10,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = colour, shape = cardShape(first = true, last = true),
        modifier = Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = 6.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = if (spacing == 0) 4.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.dp), content = content,
        )
    }
}

@Composable
fun Line() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

/** A line in a settings-style card, with its value or controls at the end. */
@Composable
fun CardRow(label: String, modifier: Modifier = Modifier, end: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 58.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        end()
    }
}

@Composable
fun Stepper(value: Int, range: IntRange, onChange: (Int) -> Unit) {
    IconButton(enabled = value > range.first, onClick = { onChange(value - 1) }) {
        Text("−", Modifier.semantics { contentDescription = "One fewer" }, style = MaterialTheme.typography.headlineSmall)
    }
    Text("$value", style = MaterialTheme.typography.titleMedium)
    IconButton(enabled = value < range.last, onClick = { onChange(value + 1) }) {
        Text("+", Modifier.semantics { contentDescription = "One more" }, style = MaterialTheme.typography.headlineSmall)
    }
}

/** A [CardRow] that opens a menu of choices. */
@Composable
fun MenuRow(label: String, options: List<String>, selected: String, emoji: Boolean = false, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    CardRow(label, Modifier.clickable(role = Role.DropdownList) { open = true }) {
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(selected, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            DropdownMenu(
                open, onDismissRequest = { open = false }, shape = RoundedCornerShape(corner),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                option, style = MaterialTheme.typography.bodyLarge,
                                color = if (option == selected) MaterialTheme.colorScheme.primary else Color.Unspecified,
                            )
                        },
                        leadingIcon = if (emoji) ({ Text(categoryEmoji(option), Modifier.clearAndSetSemantics { }) }) else null,
                        onClick = { open = false; onSelect(option) },
                    )
                }
            }
        }
    }
}

/** For actions beside a more important button. */
@Composable
fun quietButton() = ButtonDefaults.filledTonalButtonColors(
    MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface,
)

/** Text fields sit directly on their card, without a box of their own. */
@Composable
fun plainField() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
)

@Composable
fun Pill(
    label: String, selected: Boolean, colour: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    font: FontFamily? = null, onClick: () -> Unit,
) = FilterChip(
    selected, onClick, label = { Text(label, fontFamily = font, fontSize = if (font != null) 17.sp else TextUnit.Unspecified) },
    shape = CircleShape, border = null,
    colors = FilterChipDefaults.filterChipColors(
        containerColor = colour, labelColor = MaterialTheme.colorScheme.onSurface,
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    ),
)
