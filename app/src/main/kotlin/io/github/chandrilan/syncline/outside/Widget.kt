package io.github.chandrilan.syncline.outside

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Icon
import android.os.Bundle
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import io.github.chandrilan.syncline.MainActivity
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.RetryActivity
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.Settings
import io.github.chandrilan.syncline.state.Statuses
import io.github.chandrilan.syncline.ui.parts.headlineTitle
import io.github.chandrilan.syncline.ui.theme.Brightness
import io.github.chandrilan.syncline.ui.theme.Rock
import io.github.chandrilan.syncline.ui.theme.RockColors
import io.github.chandrilan.syncline.ui.theme.rockColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * The layers of the start page on the home screen. A tap opens the app, or starts the sync if the widget shows
 * only one folder.
 */
class Widget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = later(context) { draw(context, manager, ids) }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = later(context) { draw(context, manager, intArrayOf(id)) }

    override fun onDeleted(context: Context, ids: IntArray) = choices(context).edit { ids.forEach { remove("$it") } }

    private fun later(context: Context, block: suspend () -> Unit) {
        val pending = goAsync()
        (context.applicationContext as SynclineApp).background.launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private fun choices(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

        /** Makes the widget show one folder, or all for null. */
        fun choose(context: Context, id: Int, folder: Long?) = choices(context).edit { if (folder == null) remove("$id") else putLong("$id", folder) }

        /** Draws all of them again. */
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, Widget::class.java))
            if (ids.isNotEmpty()) draw(context, manager, ids)
        }

        private suspend fun draw(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val app = context.applicationContext as SynclineApp
            val all = app.overview.folders.first()
            val settings = app.settings.settings.value
            for (id in ids) {
                val chosen = choices(context).getLong("$id", 0)
                val shown = if (chosen == 0L) all else all.filter { it.task.id == chosen }
                val options = manager.getAppWidgetOptions(id)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).coerceIn(80, 600)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).coerceIn(60, 600)
                manager.updateAppWidget(id, views(context, shown, settings, width, height, id))
            }
        }

        private fun views(context: Context, folders: List<Folder>, settings: Settings, width: Int, height: Int, id: Int): RemoteViews {
            fun colors(night: Boolean) = rockColors(
                context, dark = if (settings.brightness == Brightness.System) night else settings.brightness == Brightness.Dark, settings.systemColors,
            )
            val (day, night) = colors(false) to colors(true)
            val single = folders.singleOrNull()
            val views = RemoteViews(context.packageName, R.layout.widget)
            views.setIcon(
                R.id.widget_rock, "setImageIcon", Icon.createWithBitmap(rock(folders, day, width, height)), Icon.createWithBitmap(rock(folders, night, width, height)),
            )
            val headline = Statuses.headline(folders.map { it.status })
            views.setTextViewText(R.id.widget_text, if (single != null && single.status is FolderStatus.UpToDate) single.task.name else headlineTitle(context.resources, headline, folders))
            views.setColorInt(R.id.widget_text, "setTextColor", day.onSky.toArgb(), night.onSky.toArgb())
            val intent: Intent = when {
                single == null -> MainActivity.intent(context)
                single.status.isYourTurn -> MainActivity.intent(context, single.task.id)
                else -> RetryActivity.intent(context, single.task.id)
            }
            views.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return views
        }

        /** So many pixels per picture. From Android 17 on, both together must not take more memory than one and a half screens, or drawing the widget ends the app. */
        private const val MOST_PIXELS = 600_000f

        /** The picture. Half of the size in pixels is enough for soft curves and keeps it small for the launcher. */
        internal fun rock(folders: List<Folder>, colors: RockColors, width: Int, height: Int): Bitmap {
            val unit = minOf(1.5f, sqrt(MOST_PIXELS / (width * height)))
            val bitmap = createBitmap((width * unit).toInt(), (height * unit).toInt())
            val canvas = Canvas(bitmap)
            canvas.drawColor(colors.sky.toArgb())
            val count = folders.size.coerceIn(1, MOST_LAYERS)
            // Those that need the user must not be the ones that find no room.
            val sorted = folders.sortedByDescending { it.status.isYourTurn }
            val top = bitmap.height * .5f
            val layer = (bitmap.height - top) / count
            val rock = Rock(bitmap.width.toFloat(), unit)
            val depth = minOf(Rock.depth(bitmap.height * .5f, unit), 26 * unit)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (i in 0 until count) {
                val turn = sorted.getOrNull(i)?.status?.isYourTurn == true
                val path = Path()
                path.moveTo(0f, bitmap.height.toFloat())
                for (x in rock.stops(turn)) path.lineTo(x, top + i * layer + rock.edge(x, i, depth, fault = turn))
                path.lineTo(bitmap.width.toFloat(), bitmap.height.toFloat())
                path.close()
                paint.color = (if (turn) colors.turn else colors.layers[i % colors.layers.size]).toArgb()
                canvas.drawPath(path, paint)
            }
            return bitmap
        }

        private const val MOST_LAYERS = 5
    }
}
