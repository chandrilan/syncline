package io.github.chandrilan.syncline

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import io.github.chandrilan.syncline.data.Trigger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The retry button of a notification. It is a screen without content because Android only lets a visible
 * app start a data transfer.
 */
class RetryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SynclineApp
        val task = intent.getLongExtra(TASK, 0)
        lifecycleScope.launch {
            withContext(Dispatchers.Default) {
                if (app.database.tasks().get(task) != null) app.scheduler.request(task, Trigger.Manual)
            }
            getSystemService(android.app.NotificationManager::class.java).cancel(task.toInt())
            finish()
        }
    }

    companion object {
        const val TASK = "task"
    }
}
