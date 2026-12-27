package app.pantrytracker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb

const val ACTION_ADD = "app.pantrytracker.ADD"
const val ACTION_SCAN = "app.pantrytracker.SCAN"

/** A home screen button that opens the add form or the scanner. */
class AddFoodWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        ids.forEach { update(context, manager, it) }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        update(context, manager, id)

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            manager.getAppWidgetIds(ComponentName(context, AddFoodWidget::class.java))
                .forEach { update(context, manager, it) }
        }

        private fun update(context: Context, manager: AppWidgetManager, id: Int) {
            // In portrait a widget is as narrow and as tall as it gets.
            val options = manager.getAppWidgetOptions(id)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 64
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 64
            manager.updateAppWidget(id, views(context, width, height))
        }

        fun views(context: Context, widthDp: Int, heightDp: Int): RemoteViews {
            val look = AppearanceStore.get(context).appearance.value
            val views = RemoteViews(context.packageName, R.layout.widget_add_food)
            views.setImageViewBitmap(R.id.widget_background, shape(context, widthDp, heightDp, look.widgetRoundness))
            views.setInt(R.id.widget_background, "setImageAlpha", look.widgetOpacity * 255 / 100)

            val (dayBack, dayContent) = look.widgetColours(phoneIsDark = false)
            val (nightBack, nightContent) = look.widgetColours(phoneIsDark = true)
            if (Build.VERSION.SDK_INT >= 31) {
                // The launcher swaps these by itself when the phone's dark mode changes.
                views.setColorInt(R.id.widget_background, "setColorFilter", dayBack.toArgb(), nightBack.toArgb())
                views.setColorInt(R.id.widget_icon, "setColorFilter", dayContent.toArgb(), nightContent.toArgb())
                views.setColorInt(R.id.widget_label, "setTextColor", dayContent.toArgb(), nightContent.toArgb())
            } else {
                val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                    Configuration.UI_MODE_NIGHT_YES
                val content = (if (night) nightContent else dayContent).toArgb()
                views.setInt(R.id.widget_background, "setColorFilter", (if (night) nightBack else dayBack).toArgb())
                views.setInt(R.id.widget_icon, "setColorFilter", content)
                views.setTextColor(R.id.widget_label, content)
            }

            val open = Intent(context, MainActivity::class.java)
                .setAction(if (look.widgetTap == WidgetTap.SCAN) ACTION_SCAN else ACTION_ADD)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            views.setOnClickPendingIntent(
                android.R.id.background, PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE),
            )
            return views
        }

        /** A white rounded rectangle, tinted by the caller. Drawn, as older launchers can't round corners. */
        private fun shape(context: Context, widthDp: Int, heightDp: Int, roundness: Int): Bitmap {
            val density = context.resources.displayMetrics.density
            // Capped so that a widget stretched across the screen stays within the size limit for updates.
            val scale = minOf(density, 800f / maxOf(widthDp, heightDp))
            val width = (widthDp * scale).toInt().coerceAtLeast(1)
            val height = (heightDp * scale).toInt().coerceAtLeast(1)
            val radius = minOf(width, height) / 2f * roundness / 100
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                Canvas(it).drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
            }
        }
    }
}
