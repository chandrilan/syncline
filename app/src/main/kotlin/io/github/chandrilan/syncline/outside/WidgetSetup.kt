package io.github.chandrilan.syncline.outside

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.PlainPage
import io.github.chandrilan.syncline.ui.parts.directionIcon
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.theme.SynclineTheme
import kotlinx.coroutines.launch

/** Asks which folder a new widget shows. Android opens it when the widget is put on the home screen. */
class WidgetSetup : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as SynclineApp
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        setContent {
            val settings by app.settings.settings.collectAsStateWithLifecycle()
            val tasks by app.database.tasks().observe().collectAsStateWithLifecycle(emptyList())
            SynclineTheme(settings.brightness, settings.systemColors, settings.still) {
                PlainPage(stringResource(R.string.widget_choose)) {
                    part { Item(Icons.Rock, stringResource(R.string.widget_all), null) { done(app, id, null) } }
                    for (task in tasks) part(task.id) { Item(directionIcon(task.direction), task.name, null) { done(app, id, task.id) } }
                }
            }
        }
    }

    private fun done(app: SynclineApp, id: Int, folder: Long?) {
        Widget.choose(this, id, folder)
        lifecycleScope.launch {
            Widget.refresh(app)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            finish()
        }
    }
}
