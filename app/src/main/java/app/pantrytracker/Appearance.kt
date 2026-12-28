package app.pantrytracker

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Mode(val label: String) { SYSTEM("Same as phone"), LIGHT("Light"), DARK("Dark") }

enum class FontChoice(val label: String) {
    CLEAN("Clean"), MODERN("Modern"), ROUNDED("Rounded"), CLASSIC("Classic"), HANDWRITTEN("Handwritten"), PHONE("Phone default")
}

/** A colour scheme, worked out from one strong colour for light mode and one soft one for dark. */
enum class Palette(val label: String, private val strong: Long, private val soft: Long) {
    SKY("Sky", 0xFF0062CC, 0xFF7DB5FF),
    GARDEN("Garden", 0xFF1F5B43, 0xFF93D5B0),
    OCEAN("Ocean", 0xFF1B5380, 0xFF9CCBF2),
    BERRY("Berry", 0xFF842B5C, 0xFFF3AED0),
    CLAY("Clay", 0xFF8C3D1C, 0xFFF5B797),
    LAVENDER("Lavender", 0xFF55428F, 0xFFCBBDF6),
    CHARCOAL("Charcoal", 0xFF34383C, 0xFFD3D7DB);

    fun scheme(dark: Boolean): ColorScheme = if (dark) dark(Color(soft)) else light(Color(strong))

    private fun light(main: Color): ColorScheme {
        fun tint(amount: Float) = lerp(Color.White, main, amount)
        val container = lerp(Color.White, Color(soft), 0.55f)
        val onContainer = lerp(main, Color.Black, 0.4f)
        val text = lerp(Color(0xFF18191A), main, 0.12f)
        return lightColorScheme(
            primary = main, onPrimary = Color.White, primaryContainer = container, onPrimaryContainer = onContainer,
            secondary = main, onSecondary = Color.White, secondaryContainer = container, onSecondaryContainer = onContainer,
            tertiary = main, onTertiary = Color.White, tertiaryContainer = container, onTertiaryContainer = onContainer,
            background = tint(0.055f), onBackground = text, surface = tint(0.055f), onSurface = text,
            surfaceVariant = tint(0.12f), onSurfaceVariant = lerp(Color(0xFF505456), main, 0.12f),
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = tint(0.09f),
            surfaceContainerHigh = tint(0.11f), surfaceContainerHighest = tint(0.14f),
            outline = lerp(Color(0xFF767A7C), main, 0.12f), outlineVariant = tint(0.24f),
            error = Color(0xFFB3321C), errorContainer = Color(0xFFFFDAD1), onErrorContainer = Color(0xFF7A1C0B),
        )
    }

    private fun dark(main: Color): ColorScheme {
        fun tint(amount: Float) = lerp(Color(0xFF0D0E0F), main, amount)
        val container = lerp(Color(0xFF0D0E0F), Color(strong), 0.8f)
        val onContainer = lerp(main, Color.White, 0.5f)
        val onMain = lerp(main, Color.Black, 0.78f)
        val text = lerp(Color(0xFFE6E7E8), main, 0.1f)
        return darkColorScheme(
            primary = main, onPrimary = onMain, primaryContainer = container, onPrimaryContainer = onContainer,
            secondary = main, onSecondary = onMain, secondaryContainer = container, onSecondaryContainer = onContainer,
            tertiary = main, onTertiary = onMain, tertiaryContainer = container, onTertiaryContainer = onContainer,
            background = Color.Black, onBackground = text, surface = Color.Black, onSurface = text,
            surfaceVariant = tint(0.18f), onSurfaceVariant = lerp(Color(0xFFB0B4B6), main, 0.12f),
            surfaceContainerLowest = tint(0.09f), surfaceContainerLow = tint(0.15f), surfaceContainer = tint(0.08f),
            surfaceContainerHigh = tint(0.13f), surfaceContainerHighest = tint(0.18f),
            outline = lerp(Color(0xFF8A8E90), main, 0.12f), outlineVariant = tint(0.25f),
            error = Color(0xFFFFB4A3), errorContainer = Color(0xFF6B2213), onErrorContainer = Color(0xFFFFDAD1),
        )
    }
}

enum class WidgetTap(val label: String) { TYPE("Add by hand"), SCAN("Scan a barcode") }

/** Colours offered for the widget when it doesn't follow the app. */
enum class WidgetColour(val label: String, val background: Color, val content: Color) {
    GREEN("Green", Color(0xFF1F5B43), Color.White),
    BLUE("Blue", Color(0xFF1B5380), Color.White),
    PINK("Pink", Color(0xFF842B5C), Color.White),
    ORANGE("Orange", Color(0xFF8C3D1C), Color.White),
    PURPLE("Purple", Color(0xFF55428F), Color.White),
    WHITE("White", Color.White, Color(0xFF1C1E1F)),
    BLACK("Black", Color(0xFF151617), Color.White),
}

/** How the app and its widget look on this phone. Not shared with the household. */
data class Appearance(
    val mode: Mode = Mode.SYSTEM,
    val lightPalette: Palette = Palette.SKY,
    val darkPalette: Palette = Palette.SKY,
    val font: FontChoice = FontChoice.CLEAN,
    val collapsed: Set<Freshness> = emptySet(),
    val widgetFollowsApp: Boolean = true,
    val widgetColour: WidgetColour = WidgetColour.GREEN,
    /** Percent. */
    val widgetOpacity: Int = 100,
    /** Percent, from square corners to fully round. */
    val widgetRoundness: Int = 50,
    val widgetTap: WidgetTap = WidgetTap.TYPE,
) {
    fun isDark(phoneIsDark: Boolean) = when (mode) {
        Mode.SYSTEM -> phoneIsDark
        Mode.LIGHT -> false
        Mode.DARK -> true
    }

    fun scheme(dark: Boolean) = (if (dark) darkPalette else lightPalette).scheme(dark)

    /** The widget's background and content colours. */
    fun widgetColours(phoneIsDark: Boolean): Pair<Color, Color> =
        if (widgetFollowsApp) scheme(isDark(phoneIsDark)).let { it.primary to it.onPrimary }
        else widgetColour.background to widgetColour.content
}

class AppearanceStore private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val appearance: StateFlow<Appearance> = state

    private fun load(): Appearance {
        val default = Appearance()
        return Appearance(
            mode = prefs.enum("mode", default.mode),
            lightPalette = prefs.enum("lightPalette", default.lightPalette),
            darkPalette = prefs.enum("darkPalette", default.darkPalette),
            font = prefs.enum("font", default.font),
            collapsed = prefs.getStringSet("collapsed", null).orEmpty()
                .mapNotNull { name -> Freshness.entries.find { it.name == name } }.toSet(),
            widgetFollowsApp = prefs.getBoolean("widgetFollowsApp", default.widgetFollowsApp),
            widgetColour = prefs.enum("widgetColour", default.widgetColour),
            widgetOpacity = prefs.getInt("widgetOpacity", default.widgetOpacity),
            widgetRoundness = prefs.getInt("widgetRoundness", default.widgetRoundness),
            widgetTap = prefs.enum("widgetTap", default.widgetTap),
        )
    }

    fun save(new: Appearance) {
        prefs.edit {
            putString("mode", new.mode.name)
            putString("lightPalette", new.lightPalette.name)
            putString("darkPalette", new.darkPalette.name)
            putString("font", new.font.name)
            putStringSet("collapsed", new.collapsed.map { it.name }.toSet())
            putBoolean("widgetFollowsApp", new.widgetFollowsApp)
            putString("widgetColour", new.widgetColour.name)
            putInt("widgetOpacity", new.widgetOpacity)
            putInt("widgetRoundness", new.widgetRoundness)
            putString("widgetTap", new.widgetTap.name)
        }
        state.value = new
        AddFoodWidget.updateAll(context)
    }

    companion object {
        @Volatile private var instance: AppearanceStore? = null

        fun get(context: Context): AppearanceStore = instance ?: synchronized(this) {
            instance ?: AppearanceStore(context.applicationContext).also { instance = it }
        }
    }
}

private inline fun <reified T : Enum<T>> SharedPreferences.enum(key: String, default: T): T =
    enumValues<T>().find { it.name == getString(key, null) } ?: default
