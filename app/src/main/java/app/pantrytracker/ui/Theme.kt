package app.pantrytracker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pantrytracker.Freshness
import app.pantrytracker.R

private val Light = lightColorScheme(
    primary = Color(0xFF1F5B43), onPrimary = Color.White,
    primaryContainer = Color(0xFFCBE8D6), onPrimaryContainer = Color(0xFF0B3323),
    secondary = Color(0xFF1F5B43), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCBE8D6), onSecondaryContainer = Color(0xFF0B3323),
    background = Color(0xFFF1F5EE), onBackground = Color(0xFF17211B),
    surface = Color(0xFFF1F5EE), onSurface = Color(0xFF17211B),
    onSurfaceVariant = Color(0xFF52605A), surfaceVariant = Color(0xFFE2EADF),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFE8EFE5), surfaceContainerHigh = Color(0xFFE2EADF),
    surfaceContainerHighest = Color(0xFFDBE5D8),
    outline = Color(0xFF75857C), outlineVariant = Color(0xFFCBD6CC),
    error = Color(0xFFB3321C), errorContainer = Color(0xFFFFDAD1), onErrorContainer = Color(0xFF7A1C0B),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF93D5B0), onPrimary = Color(0xFF063823),
    primaryContainer = Color(0xFF1D4B37), onPrimaryContainer = Color(0xFFC6EBD5),
    secondary = Color(0xFF93D5B0), onSecondary = Color(0xFF063823),
    secondaryContainer = Color(0xFF1D4B37), onSecondaryContainer = Color(0xFFC6EBD5),
    background = Color(0xFF0F1612), onBackground = Color(0xFFE1E9E2),
    surface = Color(0xFF0F1612), onSurface = Color(0xFFE1E9E2),
    onSurfaceVariant = Color(0xFFA9B8AE), surfaceVariant = Color(0xFF26312B),
    surfaceContainerLowest = Color(0xFF1A231E), surfaceContainerLow = Color(0xFF1A231E),
    surfaceContainer = Color(0xFF18211C), surfaceContainerHigh = Color(0xFF222C26),
    surfaceContainerHighest = Color(0xFF2B3630),
    outline = Color(0xFF82938A), outlineVariant = Color(0xFF36433C),
    error = Color(0xFFFFB4A3), errorContainer = Color(0xFF6B2213), onErrorContainer = Color(0xFFFFDAD1),
)

@OptIn(ExperimentalTextApi::class)
private fun family(font: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(font, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)
private val Body = family(R.font.figtree, 400, 500, 600)
private val Heading = family(R.font.bricolage, 600, 700)

private val Type = Typography().run {
    fun TextStyle.heading(weight: Int = 600) = copy(fontFamily = Heading, fontWeight = FontWeight(weight), letterSpacing = 0.sp)
    fun TextStyle.body(weight: Int = 400) = copy(fontFamily = Body, fontWeight = FontWeight(weight), letterSpacing = 0.sp)
    Typography(
        displayLarge.heading(), displayMedium.heading(), displaySmall.heading(700),
        headlineLarge.heading(700), headlineMedium.heading(700), headlineSmall.heading(),
        titleLarge.heading(700), titleMedium.heading(), titleSmall.body(600),
        bodyLarge.body(), bodyMedium.body(), bodySmall.body(),
        labelLarge.body(600), labelMedium.body(600), labelSmall.body(600),
    )
}

@Composable
fun PantryTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) Dark else Light,
    typography = Type,
    shapes = Shapes(
        extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
    ),
    content = content,
)

/** Background and text colours for an expiry label. */
@Composable
fun freshnessColours(freshness: Freshness): Pair<Color, Color> = when (freshness) {
    Freshness.EXPIRED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    Freshness.SOON ->
        if (isSystemInDarkTheme()) Color(0xFF553E05) to Color(0xFFFFE0A0) else Color(0xFFFFE3A3) to Color(0xFF573D00)
    Freshness.FRESH -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    Freshness.UNDATED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

private val emoji = mapOf(
    "Dairy & eggs" to "🥛", "Meat & seafood" to "🍗", "Fruit & veg" to "🥕", "Bakery" to "🍞",
    "Canned & jarred" to "🥫", "Pasta, rice & grains" to "🍝", "Snacks" to "🍪", "Sauces & spices" to "🧂",
    "Baking" to "🧁", "Frozen" to "🧊", "Drinks" to "🧃",
)
fun categoryEmoji(category: String): String = emoji[category] ?: "📦"
