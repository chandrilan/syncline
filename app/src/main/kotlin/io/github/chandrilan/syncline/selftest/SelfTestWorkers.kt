package io.github.chandrilan.syncline.selftest

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.sync.Notifications

private fun isVisible(): Boolean {
    val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
    return process.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
}

/** The part of the self-test that starts at a tap. */
class SelfTestWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SynclineApp
        // Android refuses it to an app that is not visible, see SyncWorker. The test then has ten minutes, which is enough.
        if (isVisible()) try {
            val notification = app.notifications.selfTest(app.getString(R.string.self_test), app.getString(R.string.self_test_running), ongoing = true)
            setForeground(ForegroundInfo(Notifications.SELF_TEST, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
        } catch (_: IllegalStateException) {
            // It was closed just now.
        }
        app.selfTests.runMain()
        return Result.success()
    }
}

/** Shows that Android really starts work of the app while nobody looks. On purpose without a foreground service. */
class SelfTestBackgroundWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SynclineApp
        return if (app.selfTests.runInBackground(isVisible(), runAttemptCount)) Result.success() else Result.retry()
    }
}
