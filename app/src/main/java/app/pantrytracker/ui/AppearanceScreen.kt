package app.pantrytracker.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pantrytracker.AddFoodWidget
import app.pantrytracker.Appearance
import app.pantrytracker.AppearanceStore
import app.pantrytracker.FontChoice
import app.pantrytracker.Mode
import app.pantrytracker.Palette
import app.pantrytracker.R
import app.pantrytracker.WidgetColour
import app.pantrytracker.WidgetTap
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val store = AppearanceStore.get(context)
    val look by store.appearance.collectAsStateWithLifecycle()
    val title = MaterialTheme.typography.titleMedium
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Appearance") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val card = MaterialTheme.colorScheme.surfaceContainerLowest
            Panel(card) {
                Text("Light or dark", style = title)
                Choices(Mode.entries.map { it.label }, look.mode.label) { label ->
                    store.save(look.copy(mode = Mode.entries.first { it.label == label }))
                }
            }
            Panel(card) {
                Text("Light mode colours", style = title)
                Swatches(Palette.entries, look.lightPalette, { it.label }, { it.scheme(false).primary }) {
                    store.save(look.copy(lightPalette = it))
                }
                Text("Dark mode colours", Modifier.padding(top = 8.dp), style = title)
                Swatches(Palette.entries, look.darkPalette, { it.label }, { it.scheme(true).primary }) {
                    store.save(look.copy(darkPalette = it))
                }
            }
            Panel(card) {
                Text("Font", style = title)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FontChoice.entries.forEach { font ->
                        FilterChip(
                            font == look.font, { store.save(look.copy(font = font)) }, shape = CircleShape,
                            label = { Text(font.label, fontFamily = font.heading, fontSize = 17.sp) },
                        )
                    }
                }
            }
            Panel(card) {
                Text("Add food widget", style = title)
                WidgetOptions(look, store::save)
                val manager = AppWidgetManager.getInstance(context)
                if (manager?.isRequestPinAppWidgetSupported == true) {
                    Button(
                        onClick = {
                            manager.requestPinAppWidget(ComponentName(context, AddFoodWidget::class.java), null, null)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Add widget to home screen") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetSettingsScreen(onDone: () -> Unit) {
    val store = AppearanceStore.get(LocalContext.current)
    val look by store.appearance.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { TopAppBar(title = { Text("Add food widget") }) },
        bottomBar = {
            Button(
                onClick = onDone,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp).height(52.dp),
            ) { Text("Done") }
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            Panel(MaterialTheme.colorScheme.surfaceContainerLowest) { WidgetOptions(look, store::save) }
        }
    }
}

@Composable
private fun WidgetOptions(look: Appearance, save: (Appearance) -> Unit) {
    var opacity by remember(look.widgetOpacity) { mutableFloatStateOf(look.widgetOpacity.toFloat()) }
    var roundness by remember(look.widgetRoundness) { mutableFloatStateOf(look.widgetRoundness.toFloat()) }
    val label = MaterialTheme.typography.titleSmall

    WidgetPreview(look, opacity, roundness)
    Row(
        Modifier.fillMaxWidth().toggleable(look.widgetFollowsApp, role = Role.Switch) {
            save(look.copy(widgetFollowsApp = it))
        },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Match the app's colours", Modifier.weight(1f), style = label)
        Switch(look.widgetFollowsApp, onCheckedChange = null)
    }
    if (!look.widgetFollowsApp) {
        Text("Widget colour", style = label)
        Swatches(WidgetColour.entries, look.widgetColour, { it.label }, { it.background }) {
            save(look.copy(widgetColour = it))
        }
    }
    // Saved when the finger lifts, so the widget isn't redrawn for every step.
    Text("Opacity: ${opacity.roundToInt()}%", style = label)
    Slider(
        opacity, { opacity = it }, Modifier.semantics { contentDescription = "Opacity" }, valueRange = 0f..100f,
        onValueChangeFinished = { save(look.copy(widgetOpacity = opacity.roundToInt())) },
    )
    Text("Corner roundness: ${roundness.roundToInt()}%", style = label)
    Slider(
        roundness, { roundness = it }, Modifier.semantics { contentDescription = "Corner roundness" }, valueRange = 0f..100f,
        onValueChangeFinished = { save(look.copy(widgetRoundness = roundness.roundToInt())) },
    )
    Text("When tapped", style = label)
    Choices(WidgetTap.entries.map { it.label }, look.widgetTap.label) { picked ->
        save(look.copy(widgetTap = WidgetTap.entries.first { it.label == picked }))
    }
}

/** Shown over a stand-in wallpaper, so that opacity can be judged. */
@Composable
private fun WidgetPreview(look: Appearance, opacity: Float, roundness: Float) {
    val (back, content) = look.widgetColours(isSystemInDarkTheme())
    Box(
        Modifier.fillMaxWidth().height(120.dp).background(
            Brush.linearGradient(listOf(Color(0xFF6F9BD1), Color(0xFFE7B7A0), Color(0xFFF4E3B2))),
            MaterialTheme.shapes.small,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.size(72.dp).background(back.copy(alpha = opacity / 100), RoundedCornerShape((roundness / 2).roundToInt())),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(26.dp), tint = content)
            Text("Add food", color = content, fontSize = 13.sp, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun <T> Swatches(options: List<T>, selected: T, name: (T) -> String, colour: (T) -> Color, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val chosen = option == selected
            val fill = colour(option)
            Column(
                Modifier.width(76.dp).selectable(chosen, role = Role.RadioButton) { onSelect(option) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier.size(48.dp)
                        .border(if (chosen) 3.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .padding(if (chosen) 6.dp else 1.dp).background(fill, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (chosen) Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(20.dp), tint = readableOn(fill))
                }
                Text(name(option), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
        }
    }
}
