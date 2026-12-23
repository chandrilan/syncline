package io.github.chandrilan.syncline.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.chandrilan.syncline.SynclineApp
import kotlinx.coroutines.launch

/** Looks after the runs while one is at work, see [SyncScheduler.check]. */
class GuardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SynclineApp
        val pending = goAsync()
        app.background.launch {
            try {
                app.scheduler.check()
            } finally {
                pending.finish()
            }
        }
    }
}
