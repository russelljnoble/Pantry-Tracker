package app.pantrytracker

import android.app.Application
import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "xhdpi")
class AppearanceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun contrast(a: Color, b: Color): Float {
        val (dim, bright) = listOf(a.luminance(), b.luminance()).sorted()
        return (bright + 0.05f) / (dim + 0.05f)
    }

    @Test fun `text is readable in every palette`() {
        for (palette in Palette.entries) for (dark in listOf(false, true)) palette.scheme(dark).run {
            listOf(
                onPrimary to primary, onPrimaryContainer to primaryContainer, onSurface to surface,
                onSurfaceVariant to surface, onSurfaceVariant to surfaceContainerLowest, onSurfaceVariant to surfaceVariant,
                primary to surface, primary to surfaceContainer, onErrorContainer to errorContainer, error to surface,
            ).forEachIndexed { i, (text, back) ->
                val ratio = contrast(text, back)
                assertTrue("$palette dark=$dark pair $i: $ratio", ratio >= 4.5f)
            }
        }
        for (colour in WidgetColour.entries) assertTrue(contrast(colour.content, colour.background) >= 4.5f)
    }

    /** Draws the widget as a launcher would. */
    private fun widget(name: String): Pair<View, Bitmap> {
        val view = AddFoodWidget.views(context, 64, 80).apply(context, FrameLayout(context))
        view.measure(View.MeasureSpec.makeMeasureSpec(128, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(160, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 128, 160)
        val bitmap = Bitmap.createBitmap(128, 160, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/screenshots").mkdirs()
        File("build/screenshots/widget-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return view to bitmap
    }

    @Test fun `widget follows the app or its own settings`() {
        val store = AppearanceStore.get(context)
        store.save(Appearance(lightPalette = Palette.OCEAN, widgetRoundness = 0))
        val (view, square) = widget("ocean")
        assertEquals(Palette.OCEAN.scheme(false).primary.toArgb(), square.getPixel(0, 0))
        view.performClick()
        assertEquals(ACTION_ADD, shadowOf(context).nextStartedActivity.action)

        store.save(
            store.appearance.value.copy(
                widgetFollowsApp = false, widgetColour = WidgetColour.WHITE, widgetOpacity = 50,
                widgetRoundness = 100, widgetTap = WidgetTap.SCAN,
            ),
        )
        val (own, round) = widget("white")
        assertEquals(0, round.getPixel(0, 0))
        assertEquals(127, android.graphics.Color.alpha(round.getPixel(64, 10)))
        assertEquals(WidgetColour.WHITE.content.toArgb(), own.findViewById<TextView>(R.id.widget_label).currentTextColor)
        own.performClick()
        assertEquals(ACTION_SCAN, shadowOf(context).nextStartedActivity.action)
    }

    @Test @Config(qualifiers = "+night") fun `widget uses the dark palette at night`() {
        AppearanceStore.get(context).save(Appearance(darkPalette = Palette.CLAY, widgetRoundness = 0))
        assertEquals(Palette.CLAY.scheme(true).primary.toArgb(), widget("night").second.getPixel(0, 0))
    }

    @Test fun `placed widgets are updated`() {
        val manager = shadowOf(AppWidgetManager.getInstance(context))
        val id = manager.createWidget(AddFoodWidget::class.java, R.layout.widget_add_food)
        AppearanceStore.get(context).save(Appearance(widgetFollowsApp = false, widgetColour = WidgetColour.WHITE))
        val label = manager.getViewFor(id).findViewById<TextView>(R.id.widget_label)
        assertEquals("Add food", label.text)
        assertEquals(WidgetColour.WHITE.content.toArgb(), label.currentTextColor)
    }
}
