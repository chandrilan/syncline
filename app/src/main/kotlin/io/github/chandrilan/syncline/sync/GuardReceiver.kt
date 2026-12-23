package io.github.chandrilan.syncline.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.chandrilan.syncline.SynclineApp
import kotlinx.coroutines.launch

/** Wakes the app to look after what Android may have forgotten, see [SyncScheduler.check]. */
class GuardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SynclineApp
        val pending = goAsync()
        app.background.launch {
            try {
                app.selfTests.startIfForgotten()
                app.scheduler.check()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** While a run is at work. */
        const val RUN = 0
        const val SCHEDULE = 1
        const val SELF_TEST = 2

        /** Android itself comes first. */
        private const val LATER_MILLIS = 5 * 60_000L

        /** The shortest that needs no permission for exact alarms. */
        private const val WINDOW_MILLIS = 10 * 60_000L

        fun intent(context: Context, what: Int): PendingIntent =
            PendingIntent.getBroadcast(context, what, Intent(context, GuardReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)

        /** Wakes the app 5 to 15 minutes after [due], but not from deep sleep. Replaces the last such alarm for [what]. */
        fun wake(context: Context, what: Int, due: Long) = context.getSystemService(AlarmManager::class.java)
            .setWindow(AlarmManager.RTC_WAKEUP, maxOf(due, System.currentTimeMillis()) + LATER_MILLIS, WINDOW_MILLIS, intent(context, what))

        fun forget(context: Context, what: Int) = context.getSystemService(AlarmManager::class.java).cancel(intent(context, what))
    }
}
