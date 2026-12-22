package io.github.chandrilan.syncline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch

/** Times of day mean something else after the clock or the time zone changed. */
class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIME_CHANGED && intent.action != Intent.ACTION_TIMEZONE_CHANGED) return
        val app = context.applicationContext as SynclineApp
        val pending = goAsync()
        app.background.launch {
            try {
                app.scheduler.planAgain()
            } finally {
                pending.finish()
            }
        }
    }
}
