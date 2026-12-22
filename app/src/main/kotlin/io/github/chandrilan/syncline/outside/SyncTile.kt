package io.github.chandrilan.syncline.outside

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.RetryActivity
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.state.Headline
import io.github.chandrilan.syncline.state.Statuses
import io.github.chandrilan.syncline.ui.parts.headlineTitle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** In the quick settings: says whether everything is safe, and starts all syncs with a tap. */
class SyncTile : TileService() {
    override fun onStartListening() {
        val app = application as SynclineApp
        app.background.launch {
            val folders = app.overview.folders.first()
            val headline = Statuses.headline(folders.map { it.status })
            val tile = qsTile ?: return@launch
            tile.label = getString(R.string.app_name)
            tile.subtitle = headlineTitle(resources, headline, folders)
            tile.state = if (headline is Headline.Running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }

    override fun onClick() = if (isLocked) unlockAndRun(::start) else start()

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun start() {
        val intent = RetryActivity.intent(this, RetryActivity.ALL)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun refresh(context: Context) = requestListeningState(context, ComponentName(context, SyncTile::class.java))
    }
}
