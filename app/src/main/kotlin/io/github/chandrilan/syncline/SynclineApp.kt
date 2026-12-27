package io.github.chandrilan.syncline

import android.app.Application
import android.os.Build
import android.os.Environment
import android.provider.Settings
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.AndroidPaths
import io.github.chandrilan.syncline.engine.Backups
import io.github.chandrilan.syncline.engine.SyncEngine
import io.github.chandrilan.syncline.engine.rclone.PinnedServers
import io.github.chandrilan.syncline.engine.storage.NextcloudLogin
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.outside.SyncTile
import io.github.chandrilan.syncline.outside.Widget
import io.github.chandrilan.syncline.rclone.AndroidRclone
import io.github.chandrilan.syncline.rclone.RunLogs
import io.github.chandrilan.syncline.report.Reports
import io.github.chandrilan.syncline.selftest.SelfTests
import io.github.chandrilan.syncline.state.Overview
import io.github.chandrilan.syncline.state.SettingsStore
import io.github.chandrilan.syncline.state.conditions
import io.github.chandrilan.syncline.storage.ConfigStore
import io.github.chandrilan.syncline.storage.Connector
import io.github.chandrilan.syncline.storage.Logins
import io.github.chandrilan.syncline.storage.Transfer
import io.github.chandrilan.syncline.storage.Vault
import io.github.chandrilan.syncline.sync.Notifications
import io.github.chandrilan.syncline.sync.BackupPlaces
import io.github.chandrilan.syncline.sync.SyncRunner
import io.github.chandrilan.syncline.sync.LateNotes
import io.github.chandrilan.syncline.sync.SyncScheduler
import io.github.chandrilan.syncline.sync.Watcher
import io.github.chandrilan.syncline.sync.phoneState
import io.github.chandrilan.syncline.sync.toSyncTask
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class SynclineApp : Application() {
    /** For work that outlives whatever started it. */
    val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: SyncDatabase by lazy { SyncDatabase.open(this) }
    val notifications: Notifications by lazy { Notifications(this) { settings.settings.value.tellSuccess } }
    val scheduler: SyncScheduler by lazy {
        SyncScheduler(this, database, runner, notifications, storages::text, watcher, backupPlaces)
    }
    val runner by lazy { SyncRunner(database, engine, runLogs, watcher, needsLogin = { storages.config.value[it]?.needsLogin == true }, onSuccess = ::tidyBackups) }

    /** Notes how reliable the app is. */
    val watcher: Watcher by lazy { Watcher(database, { phoneState(this) }, { conditions(this).first() }, LateNotes(this, notifications)) }
    val selfTests: SelfTests by lazy { SelfTests(this, rclone) }

    val runLogs: RunLogs by lazy { RunLogs(File(filesDir, "logs")) }
    private val rclone by lazy {
        PinnedServers(AndroidRclone.create(this, config, mapOf("RCLONE_CONFIG_PASS" to password())), { storages.config.value }) { storages.adopt(it, PinnedServers.KEYS) }
    }
    /** Of rclone.conf. Opened first, as that may lead to a new password. */
    private fun password(): String {
        storages.config
        return vault.password
    }
    private val config by lazy { File(filesDir, "rclone.conf") }
    private val vault by lazy { Vault(File(filesDir, "rclone.key")) }

    /** The storages that are set up. */
    val storages: ConfigStore by lazy { ConfigStore(config, vault) }

    /** Asks a storage something, apart from runs. */
    val remotes: Storages by lazy { Storages(rclone) }
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val backupPlaces: BackupPlaces by lazy { BackupPlaces(settings, database, remotes, storages::text) }
    val overview: Overview by lazy { Overview(database, conditions(this), runner.live) }

    private val connector by lazy { Connector(storages, remotes::list) { old, sameAccount ->
        loginChanged(old.name, sameAccount)
        // A run that is still going on uses the old password. It would fail, and stop all others.
        if (!database.runs().isAnyRunning()) nextcloud.revoke(old)
    } }
    private val nextcloud by lazy { NextcloudLogin("Syncline (${Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL})", note = loginSteps::add) }

    /** How long it took to reach a Nextcloud while connecting it, for the error report. */
    val loginSteps = CopyOnWriteArrayList<String>()
    val logins: Logins by lazy {
        Logins(background, storages, connector, nextcloud) { host ->
            val usual = getString(R.string.my_nextcloud)
            if (storages.config.value.storages.none { it.title == usual }) usual else getString(R.string.nextcloud_named, host.orEmpty()).trim()
        }
    }
    val transfer: Transfer by lazy { Transfer(storages, database, scheduler, remotes::providers) }
    val reports: Reports by lazy { Reports(this) }

    /**
     * Removes a storage and the app password that was made for it.
     *
     * @return false if the server still accepts that password
     */
    suspend fun removeStorage(name: String): Boolean {
        val storage = storages.config.value[name] ?: return true
        // Not if a sync was added in the meantime.
        if (database.tasks().all().any { it.remote == name }) return true
        storages.update { it.without(name) }
        backupPlaces.forget(name)
        return nextcloud.revoke(storage)
    }

    /** Tasks that waited for the new login go on at once. */
    internal suspend fun loginChanged(remote: String, sameAccount: Boolean) {
        val tasks = database.tasks().all().filter { it.remote == remote }
        database.tasks().setLoginRejected(remote, false)
        // Other files than before: compared with the last common state, all of them would count as deleted.
        if (!sameAccount) for (task in tasks) scheduler.mergeAgain(task.id, askFirst = true)
        val schedules = database.schedules().all()
        for (task in tasks.filter { it.loginRejected && !it.paused }) {
            val schedule = schedules.firstOrNull { it.taskId == task.id }
            scheduler.request(
                task.id, Trigger.Schedule, wifiOnly = schedule?.wifiOnly ?: task.watchWifiOnly, chargingOnly = schedule?.chargingOnly ?: task.watchChargingOnly,
            )
        }
    }

    private val tidied = ConcurrentHashMap<Long, LocalDate>()

    /** Once a day for each task, and not as part of the run: it neither fails nor takes longer because of this. */
    private fun tidyBackups(task: TaskEntity) {
        val today = LocalDate.now()
        if (tidied.put(task.id, today) == today) return
        background.launch {
            backupPlaces.finish(task.remote)
            Backups.tidy(task.toSyncTask(), remotes, today)
        }
    }

    /** The widget and the tile show what the database says, but only hear of it from here. */
    private suspend fun keepOutsideUpToDate() {
        val runs = database.runs().observeCurrent().map { runs -> runs.map { it.id to it.state } }
        combine(runs.distinctUntilChanged(), database.tasks().observe(), settings.settings) { _, _, _ -> }.collectLatest {
            // Several changes come at once.
            delay(300.milliseconds)
            Widget.refresh(this)
            SyncTile.refresh(this)
        }
    }

    override fun onCreate() {
        super.onCreate()
        notifications.createChannels()
        background.launch {
            for (storage in storages.config.value.storages) if (storage.needsLogin) database.tasks().setLoginRejected(storage.name, true)
            scheduler.reconcile()
        }
        background.launch { keepOutsideUpToDate() }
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
