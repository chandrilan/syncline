package io.github.chandrilan.syncline

import android.app.Application
import android.os.Environment
import io.github.chandrilan.syncline.engine.AndroidPaths
import io.github.chandrilan.syncline.engine.SyncEngine
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.rclone.AndroidRclone
import io.github.chandrilan.syncline.rclone.RunLogs
import io.github.chandrilan.syncline.sync.Notifications
import io.github.chandrilan.syncline.sync.SyncRunner
import io.github.chandrilan.syncline.sync.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class SynclineApp : Application() {
    /** For work that outlives whatever started it. */
    val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: SyncDatabase by lazy { SyncDatabase.open(this) }
    val notifications: Notifications by lazy { Notifications(this) }
    val scheduler: SyncScheduler by lazy {
        SyncScheduler(this, database, SyncRunner(database, engine, runLogs), notifications) { if (config.exists()) config.readText() else "" }
    }

    val runLogs: RunLogs by lazy { RunLogs(File(filesDir, "logs")) }
    private val rclone by lazy { AndroidRclone.create(this, config) }
    private val config by lazy { File(filesDir, "rclone.conf") }

    override fun onCreate() {
        super.onCreate()
        notifications.createChannels()
        background.launch { scheduler.reconcile() }
    }

    /** The only one in the app, or it could not prevent two runs on the same folder. */
    val engine: SyncEngine by lazy {
        SyncEngine(
            rclone = runLogs.wrap(rclone),
            // Not in the cache: without the last common state two-way tasks would have to merge again.
            stateDir = File(filesDir, "sync-state").toPath(),
            hasStorageAccess = { !AndroidPaths.needsAllFilesAccess(it, packageName) || Environment.isExternalStorageManager() },
        )
    }
}
