package io.github.chandrilan.syncline

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.state.FolderStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Starts syncs from outside of the app: a notification, the widget or the quick settings. It is a screen without
 * content because Android only lets a visible app start a data transfer.
 */
class RetryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SynclineApp
        val task = intent.getLongExtra(TASK, 0)
        lifecycleScope.launch {
            withContext(Dispatchers.Default) {
                if (task == ALL) {
                    // Those that need the user would only stop again.
                    app.overview.folders.first().filter { it.status != FolderStatus.Paused && !it.status.isYourTurn }.forEach { app.scheduler.request(it.task.id, Trigger.Manual) }
                } else if (app.database.tasks().get(task) != null) app.scheduler.request(task, Trigger.Manual)
            }
            if (task != ALL) getSystemService(NotificationManager::class.java).cancel(task.toInt())
            finish()
        }
    }

    companion object {
        const val TASK = "task"
        const val ALL = -1L

        fun intent(context: Context, task: Long): Intent = Intent(context, RetryActivity::class.java).putExtra(TASK, task).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
