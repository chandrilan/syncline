package io.github.chandrilan.syncline.selftest

import android.os.Environment
import android.os.storage.StorageManager
import android.util.AtomicFile
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.engine.BACKUP_FOLDER
import io.github.chandrilan.syncline.engine.AndroidPaths
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.Scratch
import io.github.chandrilan.syncline.engine.SelfTest
import io.github.chandrilan.syncline.engine.SelfTest.Check
import io.github.chandrilan.syncline.engine.SelfTest.Verdict
import io.github.chandrilan.syncline.engine.rclone.RcloneClient
import io.github.chandrilan.syncline.sync.GuardReceiver
import io.github.chandrilan.syncline.sync.Notifications
import io.github.chandrilan.syncline.sync.Safety
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Paths
import java.util.concurrent.TimeUnit

/** Runs the self-test on this phone, see [SelfTest], and keeps its latest report. */
class SelfTests(private val app: SynclineApp, private val rclone: RcloneClient) {
    private val file = AtomicFile(File(app.filesDir, "self-test.json"))
    private val state = MutableStateFlow(read())
    private val work get() = WorkManager.getInstance(app)

    /** Only one at a time, also if Android starts the work again while the old one still tidies up. */
    private val busy = Mutex()

    /** The latest one, or null if there was none. */
    val report: StateFlow<SelfTestReport?> get() = state

    private fun read(): SelfTestReport? = try {
        Json.decodeFromString(file.readFully().decodeToString())
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        // Of another version of the app.
        null
    }

    private fun update(change: (SelfTestReport) -> SelfTestReport) = synchronized(this) {
        val new = change(state.value ?: return@synchronized)
        store(new)
    }

    private fun store(report: SelfTestReport) {
        state.value = report
        val out = file.startWrite()
        try {
            out.write(Json.encodeToString(report).toByteArray())
            file.finishWrite(out)
        } catch (_: IOException) {
            file.failWrite(out)
        }
    }

    /**
     * The share or bucket to test in, empty if the storage has none.
     *
     * @return null if it has shares but no sync that would tell which one
     */
    suspend fun share(storage: String): String? {
        if (!Safety.hasShares(app.storages.text(), storage)) return ""
        return app.database.tasks().all().firstOrNull { it.remote == storage }?.remotePath?.trim('/')?.substringBefore('/')?.ifEmpty { null }
    }

    /** Starts a new test. Android lets it finish when the app is closed. */
    suspend fun start(storage: String, share: String) = withContext(Dispatchers.IO) {
        work.cancelUniqueWork(BACKGROUND).await()
        work.cancelUniqueWork(MAIN).await()
        synchronized(this@SelfTests) {
            store(SelfTestReport(System.currentTimeMillis(), storage, share, Scratch.newKey(), volumes()))
        }
        val request = OneTimeWorkRequestBuilder<SelfTestWorker>().setConstraints(ONLINE).build()
        work.enqueueUniqueWork(MAIN, ExistingWorkPolicy.REPLACE, request).await()
    }

    suspend fun stop() = withContext(Dispatchers.IO) {
        update { it.copy(stopped = true) }
        work.cancelUniqueWork(MAIN).await()
        work.cancelUniqueWork(BACKGROUND).await()
    }

    private fun volumes(): List<SelfTestReport.Volume> =
        app.getSystemService(StorageManager::class.java).storageVolumes.filter { it.state == Environment.MEDIA_MOUNTED }
            .sortedByDescending { it.isPrimary }.mapNotNull { volume -> volume.directory?.let { SelfTestReport.Volume(it.path, volume.isRemovable) } }

    private fun test(report: SelfTestReport, volume: Int) = SelfTest(
        rclone,
        Scratch(
            Paths.get(report.volumes[volume].path), RemoteFolder(report.storage, report.share), report.key,
            if (report.share.isEmpty()) app.backupPlaces.current(report.storage) else BACKUP_FOLDER,
        ),
        File(app.noBackupFilesDir, "self-test").toPath(),
        hasStorageAccess = { !AndroidPaths.needsAllFilesAccess(it, app.packageName) || Environment.isExternalStorageManager() },
    )

    /** The part that runs right away. Starts over if Android ended the app in the middle. */
    internal suspend fun runMain(): Unit = busy.withLock {
        val report = state.value ?: return
        if (report.done != null || report.stopped) return
        if (report.results.isNotEmpty()) update { it.copy(results = emptyList()) }
        for (volume in report.volumes.indices) {
            // The storage is the same for all, so the others only need what depends on the phone.
            val checks = if (volume == 0) Check.entries else ON_OTHER_VOLUMES
            test(report, volume).run(checks) { result ->
                update { it.copy(results = it.results + SelfTestReport.Result(volume, result.check.name, result.verdict, result.detail)) }
            }
        }
        val connected = state.value?.results?.firstOrNull()?.verdict == Verdict.Passed
        val now = System.currentTimeMillis()
        val plannedAt = now + BACKGROUND_DELAY_MINUTES * 60_000
        update { it.copy(done = now, background = if (connected) SelfTestReport.Background(plannedAt) else null) }
        if (connected) {
            planBackground(BACKGROUND_DELAY_MINUTES)
            // As for a schedule, since this is to show how those fare.
            GuardReceiver.wake(app, GuardReceiver.SELF_TEST, plannedAt)
        }
    }

    private suspend fun planBackground(delayMinutes: Long) {
        val request = OneTimeWorkRequestBuilder<SelfTestBackgroundWorker>().setConstraints(ONLINE)
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES).setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES).build()
        work.enqueueUniqueWork(BACKGROUND, ExistingWorkPolicy.REPLACE, request).await()
    }

    /** Starts the background part if it is due and Android did not start it, see [GuardReceiver]. */
    internal suspend fun startIfForgotten() {
        val report = state.value ?: return
        val background = report.background ?: return
        val waits = !report.stopped && background.startedAt == null && background.verdict == null
        if (waits && background.plannedAt <= System.currentTimeMillis()) planBackground(delayMinutes = 0)
    }

    /**
     * The part that Android starts by itself.
     *
     * @param visible whether the app is on the screen, where it can do more than in the background
     * @return false to try again later
     */
    internal suspend fun runInBackground(visible: Boolean, attempt: Int): Boolean = busy.withLock {
        val report = state.value ?: return true
        if (report.stopped || report.background == null || report.background.verdict != null) return true
        if (visible) {
            if (attempt < MOST_ATTEMPTS) return false
            finish(Verdict.Skipped, "the app was open all the time")
            return true
        }
        update { it.copy(background = it.background?.copy(startedAt = System.currentTimeMillis())) }
        val results = test(report, 0).run(listOf(Check.BothWays))
        val problem = results.firstOrNull { it.verdict != Verdict.Passed }
        finish(if (problem == null) Verdict.Passed else Verdict.Failed, problem?.detail)
        true
    }

    private fun finish(verdict: Verdict, detail: String?) {
        update { it.copy(background = it.background?.copy(verdict = verdict, detail = detail)) }
        val text = if (state.value?.state == SelfTestReport.State.Passed) R.string.self_test_passed else R.string.self_test_look
        app.notifications.show(Notifications.SELF_TEST, app.notifications.selfTest(app.getString(R.string.self_test_ended), app.getString(text), ongoing = false))
    }

    private companion object {
        const val MAIN = "self-test"
        const val BACKGROUND = "self-test-background"
        const val BACKGROUND_DELAY_MINUTES = 2L
        const val MOST_ATTEMPTS = 8
        val ONLINE = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val ON_OTHER_VOLUMES = listOf(Check.Connect, Check.BothWays, Check.ChangeTimes, Check.Names)
    }
}

