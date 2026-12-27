package app.pantrytracker.ui

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pantrytracker.AppearanceStore
import app.pantrytracker.FontChoice
import app.pantrytracker.Freshness
import app.pantrytracker.R

@OptIn(ExperimentalTextApi::class)
private fun family(font: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(font, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)
private val Figtree = family(R.font.figtree, 400, 500, 600)
private val Bricolage = family(R.font.bricolage, 600, 700)
private val Nunito = family(R.font.nunito, 400, 600, 700)
private val Lora = family(R.font.lora, 400, 600, 700)
private val Caveat = family(R.font.caveat, 700)

val FontChoice.heading: FontFamily
    get() = when (this) {
        FontChoice.MODERN -> Bricolage
        FontChoice.ROUNDED -> Nunito
        FontChoice.CLASSIC -> Lora
        FontChoice.HANDWRITTEN -> Caveat
        FontChoice.PHONE -> FontFamily.Default
    }

private val FontChoice.body: FontFamily
    get() = when (this) {
        FontChoice.MODERN -> Figtree
        // Handwriting is hard to read when small, so only headings use it.
        FontChoice.ROUNDED, FontChoice.HANDWRITTEN -> Nunito
        FontChoice.CLASSIC -> Lora
        FontChoice.PHONE -> FontFamily.Default
    }

private fun typography(font: FontChoice) = Typography().run {
    // Caveat is drawn small for its size.
    val scale = if (font == FontChoice.HANDWRITTEN) 1.2f else 1f
    fun TextStyle.heading(weight: Int = 600) = copy(
        fontFamily = font.heading, fontWeight = FontWeight(weight), fontSize = fontSize * scale, letterSpacing = 0.sp,
    )
    fun TextStyle.body(weight: Int = 400) =
        copy(fontFamily = font.body, fontWeight = FontWeight(weight), letterSpacing = 0.sp)
    Typography(
        displayLarge.heading(), displayMedium.heading(), displaySmall.heading(700),
        headlineLarge.heading(700), headlineMedium.heading(700), headlineSmall.heading(),
        titleLarge.heading(700), titleMedium.heading(), titleSmall.body(600),
        bodyLarge.body(), bodyMedium.body(), bodySmall.body(),
        labelLarge.body(600), labelMedium.body(600), labelSmall.body(600),
    )
}

private val LocalDark = staticCompositionLocalOf { false }

/** Applies the chosen colours and font, and matches the system bar icons to them. */
@Composable
fun PantryTheme(content: @Composable () -> Unit) {
    val look by AppearanceStore.get(LocalContext.current).appearance.collectAsStateWithLifecycle()
    val dark = look.isDark(isSystemInDarkTheme())
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(dark) {
        val bars = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
        activity?.enableEdgeToEdge(bars, bars)
    }
    val colours = remember(look.lightPalette, look.darkPalette, dark) { look.scheme(dark) }
    val type = remember(look.font) { typography(look.font) }
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(
            colorScheme = colours,
            typography = type,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
            ),
            content = content,
        )
    }
}

fun readableOn(background: Color): Color = if (background.luminance() > 0.35f) Color.Black else Color.White

/** Background and text colours for an expiry label. */
@Composable
fun freshnessColours(freshness: Freshness): Pair<Color, Color> = when (freshness) {
    Freshness.EXPIRED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    Freshness.SOON ->
        if (LocalDark.current) Color(0xFF553E05) to Color(0xFFFFE0A0) else Color(0xFFFFE3A3) to Color(0xFF573D00)
    Freshness.FRESH -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    Freshness.UNDATED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

private val emoji = mapOf(
    "Dairy & eggs" to "🥛", "Meat & seafood" to "🍗", "Fruit & veg" to "🥕", "Bakery" to "🍞",
    "Canned & jarred" to "🥫", "Pasta, rice & grains" to "🍝", "Snacks" to "🍪", "Sauces & spices" to "🧂",
    "Baking" to "🧁", "Frozen" to "🧊", "Drinks" to "🧃",
)
fun categoryEmoji(category: String): String = emoji[category] ?: "📦"
