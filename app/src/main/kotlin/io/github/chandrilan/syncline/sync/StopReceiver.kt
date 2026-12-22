package io.github.chandrilan.syncline.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.chandrilan.syncline.SynclineApp
import kotlinx.coroutines.launch

/** The stop button of the notification. The next run goes on where this one ended. */
class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SynclineApp
        val pending = goAsync()
        app.background.launch {
            try {
                app.scheduler.stop(intent.getLongExtra(TASK, 0))
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val TASK = "task"
    }
}
