package io.github.chandrilan.syncline.workmanager

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
import android.net.wifi.WifiManager
import android.os.Build
import android.system.Os
import android.system.OsConstants
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.preference.PreferenceManager
import androidx.work.ForegroundInfo
import androidx.work.Worker
import androidx.work.WorkerParameters
import io.github.chandrilan.syncline.database.DatabaseHandler
import io.github.chandrilan.syncline.items.BisyncMode
import io.github.chandrilan.syncline.items.RemoteItem
import io.github.chandrilan.syncline.items.SyncDirectionObject
import io.github.chandrilan.syncline.items.Task
import io.github.chandrilan.syncline.Log2File
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.Rclone
import io.github.chandrilan.syncline.notifications.GenericSyncNotification
import io.github.chandrilan.syncline.notifications.ReportNotifications
import io.github.chandrilan.syncline.notifications.SyncServiceNotifications
import io.github.chandrilan.syncline.notifications.SyncServiceNotifications.Companion.GROUP_ID
import io.github.chandrilan.syncline.notifications.support.StatusObject
import io.github.chandrilan.syncline.util.BisyncErrorInterpreter
import io.github.chandrilan.syncline.util.BisyncIssue
import io.github.chandrilan.syncline.util.BisyncPreflight
import io.github.chandrilan.syncline.util.BisyncProblem
import io.github.chandrilan.syncline.util.FLog
import io.github.chandrilan.syncline.util.PermissionManager
import io.github.chandrilan.syncline.util.SyncLog
import io.github.chandrilan.syncline.util.WifiConnectivitiyUtil
import kotlinx.serialization.json.Json
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.InterruptedIOException
import java.util.Random

class SyncWorker (private var mContext: Context, workerParams: WorkerParameters): Worker(mContext, workerParams) {

    companion object {
        const val TASK_ID = "TASK_ID"
        const val TASK_EPHEMERAL = "TASK_EPHEMERAL"
        const val TASK_BISYNC_MODE = "TASK_BISYNC_MODE"
        private const val MAX_DRY_RUN_LINES = 500
        private const val GRACEFUL_STOP_WAIT_SECONDS = 8L
        private const val TAG = "SyncWorker"

        //those Extras do not follow the above schema, because they are exposed to external applications
        //That means shorter values make it easier to use. There is no other technical reason
        const val TASK_SYNC_ACTION = "START_TASK"
        const val TASK_CANCEL_ACTION = "CANCEL_TASK"
        const val EXTRA_TASK_ID = "task"

        // Todo: Allow SyncWorker to run in silent mode, or remove this!
        const val EXTRA_TASK_SILENT = "notification"
    }



    internal enum class FAILURE_REASON {
        NO_FAILURE, NO_UNMETERED, NO_CONNECTION, RCLONE_ERROR, CONNECTIVITY_CHANGED, CANCELLED, NO_TASK, BISYNC_PRECHECK
    }

    // Objects
    private var mRclone = Rclone(mContext)
    private var mDatabase = DatabaseHandler(mContext)
    private var mNotificationManager = SyncServiceNotifications(mContext)
    private val mPreferences = PreferenceManager.getDefaultSharedPreferences(mContext)


    private var log2File: Log2File? = null



    // States
    private val sIsLoggingEnabled = mPreferences.getBoolean(getString(R.string.pref_key_logs), false)
    private var sConnectivityChanged = false

    private var sRcloneProcess: Process? = null
    private val statusObject = StatusObject(mContext)
    private var failureReason = FAILURE_REASON.NO_FAILURE
    private var endNotificationAlreadyPosted = false
    private var silentRun = false
    private var receiverRegistered = false

    // Bisync
    private var bisyncMode = BisyncMode.NORMAL
    private var bisyncProblem: BisyncProblem? = null
    private val rcloneErrorMessages = ArrayList<String>()
    private val dryRunLines = ArrayList<String>()
    private val ongoingNotificationID = Random().nextInt()


    // Task
    private lateinit var mTask: Task
    private var taskLoaded = false
    private var mTitle: String = mContext.getString(R.string.sync_service_notification_startingsync)



    override fun doWork(): Result {

        prepareNotifications()
        registerBroadcastReceivers()

        updateForegroundNotification(mNotificationManager.updateSyncNotification(
            mTitle,
            mTitle,
            ArrayList(),
            0,
            ongoingNotificationID
        ))


        var ephemeralTask: Task? = null

        if(inputData.keyValueMap.containsKey(TASK_ID)){
            val id = inputData.getLong(TASK_ID, -1)
            ephemeralTask = mDatabase.getTask(id)
        }

        if(inputData.keyValueMap.containsKey(TASK_EPHEMERAL)){
            val taskString = inputData.getString(TASK_EPHEMERAL) ?: ""
            if(taskString.isNotEmpty()) {
                try {
                    ephemeralTask = Json.decodeFromString<Task>(taskString)
                } catch (e: Exception) {
                    log("Could not deserialize")
                }
            }
        }

        if (ephemeralTask != null) {
            mTask = ephemeralTask
            taskLoaded = true
            bisyncMode = BisyncMode.fromKey(inputData.getString(TASK_BISYNC_MODE))
            handleTask()
            postSync()
        } else {
            failureReason = FAILURE_REASON.NO_TASK
            postSync()
            return Result.failure()
        }

        unregisterBroadcastReceivers()
        // Keep the result of WorkManager consistent with the result the user sees.
        return if (failureReason == FAILURE_REASON.NO_FAILURE) Result.success() else Result.failure()
    }

    // Required for expedited work. Android below 12 calls it to show the notification of the run.
    override fun getForegroundInfo(): ForegroundInfo {
        prepareNotifications()
        val notification = mNotificationManager.updateSyncNotification(
            mTitle,
            mTitle,
            ArrayList(),
            0,
            ongoingNotificationID
        ) ?: NotificationCompat.Builder(mContext, SyncServiceNotifications.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_twotone_rounded_cloud_sync_24)
            .setContentTitle(mTitle)
            .setOngoing(true)
            .build()
        return ForegroundInfo(ongoingNotificationID, notification, FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    override fun onStopped() {
        super.onStopped()
        SyncLog.info(mContext, mTitle, mContext.getString(R.string.operation_sync_cancelled))
        SyncLog.info(mContext, mTitle, statusObject.toString())
        failureReason = FAILURE_REASON.CANCELLED
        finishWork()
    }

    private fun finishWork() {
        sRcloneProcess?.let { stopRclone(it) }
        unregisterBroadcastReceivers()
        postSync()
    }

    /**
     * Asks rclone to stop and gives it a moment to finish. A bisync that is killed outright can leave
     * a lock file and half written listings behind, which a graceful stop avoids.
     */
    private fun stopRclone(process: Process) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                // Process.pid() exists since Android 13. Reflection keeps this compiling against every JDK stub.
                val pid = (Process::class.java.getMethod("pid").invoke(process) as Long).toInt()
                Os.kill(pid, OsConstants.SIGTERM)
                if (process.waitFor(GRACEFUL_STOP_WAIT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)) {
                    return
                }
            } catch (e: Exception) {
                FLog.e(TAG, "stopRclone: graceful stop failed", e)
            }
        }
        process.destroy()
    }

    private fun handleTask() {
        mTitle = mTask.title
        mNotificationManager.setCancelId(id)
        val remoteItem = RemoteItem(mTask.remoteId, mTask.remoteType, "")

        if (mTask.title == "") {
            mTitle = mTask.remotePath
        }
        if(arePreconditionsMet()) {
            val filterId = mTask.filterId
            val taskFilter = if (filterId != null && filterId > 0) mDatabase.getFilter(filterId) else null
            val taskFilterList = taskFilter?.getFilters() ?: ArrayList()
            if (mTask.direction == SyncDirectionObject.SYNC_BIDIRECTIONAL) {
                val problem = checkBisyncPreconditions(remoteItem)
                if (problem != null) {
                    bisyncProblem = problem
                    failureReason = FAILURE_REASON.BISYNC_PRECHECK
                    return
                }
                sRcloneProcess = mRclone.bisync(
                    remoteItem,
                    mTask.localPath,
                    mTask.remotePath,
                    taskFilterList,
                    mTask,
                    bisyncMode
                )
            } else {
                sRcloneProcess = mRclone.sync(
                    remoteItem,
                    mTask.localPath,
                    mTask.remotePath,
                    mTask.direction,
                    mTask.md5sum,
                    taskFilterList,
                    mTask.deleteExcluded,
                    mTask.id
                )
            }
            handleSync(mTitle)
            sendUploadFinishedBroadcast(remoteItem.name, mTask.remotePath)
        }
    }

    /**
     * Bisync is only safe when the local folder is really available and both sides provide
     * modification times. Anything else would look like an empty folder or hide changes.
     */
    private fun checkBisyncPreconditions(remoteItem: RemoteItem): BisyncProblem? {
        val localProblem = BisyncPreflight.checkLocalFolder(
            mTask.localPath,
            PermissionManager(mContext).grantedStorage(),
            mContext.packageName
        )
        if (localProblem != null) {
            return localProblem
        }
        val precision = mRclone.getRemoteTimePrecision(remoteItem, mTask.remotePath)
        if (precision >= 0 && !BisyncPreflight.supportsModTime(precision)) {
            return BisyncProblem(R.string.bisync_precheck_no_modtime, mTask.remoteId)
        }
        return null
    }

    private fun handleSync(title: String) {
        SyncLog.info(mContext, mTitle, mContext.getString(R.string.operation_start_sync))
        if (sRcloneProcess != null) {
            val localProcessReference = sRcloneProcess!!
            try {
                val reader = BufferedReader(InputStreamReader(localProcessReference.errorStream))
                val iterator = reader.lineSequence().iterator()
                while(iterator.hasNext()) {
                    val line = iterator.next()
                    try {
                        val logline = JSONObject(line)
                        //todo: migrate this to StatusObject, so that we can handle everything properly.
                        if (logline.getString("level") == "error") {
                            if (sIsLoggingEnabled) {
                                log2File?.log(line)
                            }
                            // rclone often puts the telling part ("Safety abort") into the object field.
                            rcloneErrorMessages.add(logline.optString("object", "") + " " + logline.optString("msg", ""))
                            statusObject.parseLoglineToStatusObject(logline)
                        } else if (logline.getString("level") == "warning") {
                            collectDryRunLine(logline)
                            statusObject.parseLoglineToStatusObject(logline)
                        }

                        updateForegroundNotification(mNotificationManager.updateSyncNotification(
                            title,
                            statusObject.notificationContent,
                            statusObject.notificationBigText,
                            statusObject.notificationPercent,
                            ongoingNotificationID
                        ))
                    } catch (e: JSONException) {
                        FLog.e(TAG, "SyncService-Error: the offending line: $line")
                        //FLog.e(TAG, "onHandleIntent: error reading json", e)
                    }
                }
            } catch (e: InterruptedIOException) {
                FLog.e(TAG, "onHandleIntent: I/O interrupted, stream closed", e)
            } catch (e: IOException) {
                FLog.e(TAG, "onHandleIntent: error reading stdout", e)
            }
            try {
                val exitCode = localProcessReference.waitFor()
                // A failed run must not be reported as successful, whatever the direction.
                if (exitCode != 0 && failureReason == FAILURE_REASON.NO_FAILURE) {
                    failureReason = FAILURE_REASON.RCLONE_ERROR
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                FLog.e(TAG, "onHandleIntent: error waiting for process", e)
                if (failureReason == FAILURE_REASON.NO_FAILURE) {
                    failureReason = FAILURE_REASON.RCLONE_ERROR
                }
            }
        } else {
            log("Sync: No Rclone Process!")
            if (failureReason == FAILURE_REASON.NO_FAILURE) {
                failureReason = FAILURE_REASON.RCLONE_ERROR
            }
        }
        mNotificationManager.cancelSyncNotification(ongoingNotificationID)
    }

    // In a dry run rclone reports what it would do as notices. They are the result of the run.
    private fun collectDryRunLine(logline: JSONObject) {
        if (bisyncMode != BisyncMode.DRY_RUN || logline.has("stats") || !logline.has("msg")) {
            return
        }
        if (dryRunLines.size < MAX_DRY_RUN_LINES) {
            val obj = logline.optString("object", "")
            val msg = logline.optString("msg", "")
            dryRunLines.add(if (obj.isEmpty()) msg else "$obj: $msg")
        }
    }

    private fun bisyncIssueText(): String? {
        if (mTask.direction != SyncDirectionObject.SYNC_BIDIRECTIONAL) {
            return null
        }
        val issue = BisyncErrorInterpreter.interpret(rcloneErrorMessages) ?: return null
        return if (issue == BisyncIssue.TOO_MANY_DELETES) {
            mContext.getString(issue.messageRes, mTask.bisyncMaxDelete)
        } else {
            mContext.getString(issue.messageRes)
        }
    }

    private fun postSync() {
        if (!taskLoaded) {
            // No task, so there is nothing to report on or to follow up.
            return
        }
        if (endNotificationAlreadyPosted) {
            return
        }
        if (silentRun) {
            return
        }

        val notificationId = System.currentTimeMillis().toInt()

        var content = mContext.getString(R.string.operation_failed_unknown, mTitle)
        when (failureReason) {
            FAILURE_REASON.NO_FAILURE -> {
                showSuccessNotification(notificationId)
                // A dry run changes nothing, so it must not start the tasks that follow a real run.
                if (bisyncMode != BisyncMode.DRY_RUN) {
                    followupTask(mTask.onSuccessFollowup)
                }
                return
            }
            FAILURE_REASON.CANCELLED -> {
                showCancelledNotification(notificationId)
                endNotificationAlreadyPosted = true
                return
            }
            FAILURE_REASON.NO_TASK -> {
                content = getString(R.string.operation_failed_notask)
            }
            FAILURE_REASON.CONNECTIVITY_CHANGED -> {
                content = mContext.getString(R.string.operation_failed_data_change, mTitle)
            }
            FAILURE_REASON.NO_UNMETERED -> {
                content = mContext.getString(R.string.operation_failed_no_unmetered, mTitle)
            }
            FAILURE_REASON.NO_CONNECTION -> {
                content = mContext.getString(R.string.operation_failed_no_connection, mTitle)
            }
            FAILURE_REASON.RCLONE_ERROR -> {
                content = mContext.getString(R.string.operation_failed_unknown_rclone_error, mTitle)
                bisyncIssueText()?.let { content += "\n\n" + it }
            }
            FAILURE_REASON.BISYNC_PRECHECK -> {
                val problem = bisyncProblem
                content = if (problem != null) {
                    mContext.getString(problem.messageRes, problem.argument)
                } else {
                    mContext.getString(R.string.operation_failed_unknown_rclone_error, mTitle)
                }
            }
        }
        if (bisyncMode != BisyncMode.DRY_RUN) {
            followupTask(mTask.onFailFollowup)
        }
        showFailNotification(notificationId, content)
        endNotificationAlreadyPosted = true
        finishWork()
    }

    private fun showCancelledNotification(notificationId: Int) {
        SyncLog.info(mContext, mTitle, mContext.getString(R.string.operation_failed_cancelled))
        mNotificationManager.showCancelledNotificationOrReport(
            mTitle,
            notificationId,
            mTask.id
        )
    }

    private fun showSuccessNotification(notificationId: Int) {
        //Todo: Show sync-errors in notification. Also see line 169

        if (bisyncMode == BisyncMode.DRY_RUN) {
            showDryRunNotification(notificationId)
            return
        }
        var message = generateSuccessMessage(statusObject)
        mNotificationManager.showSuccessNotificationOrReport(
            mTitle,
            message,
            notificationId
        )

        message += """
                        
        Est. Speed: ${statusObject.getEstimatedAverageSpeed()}
        Avg. Speed: ${statusObject.getLastItemAverageSpeed()}
                        """.trimIndent()
        SyncLog.info(mContext, mContext.getString(R.string.operation_success, mTitle), message)
    }

    private fun showDryRunNotification(notificationId: Int) {
        val title = mContext.getString(R.string.bisync_dry_run_title, mTitle)
        val message = if (dryRunLines.isEmpty()) {
            mContext.getString(R.string.bisync_dry_run_nothing)
        } else {
            mContext.getString(R.string.bisync_dry_run_result, dryRunLines.size)
        }
        mNotificationManager.showSuccessNotificationOrReport(title, message, notificationId)
        SyncLog.info(mContext, title, if (dryRunLines.isEmpty()) message else message + "\n\n" + dryRunLines.joinToString("\n"))
    }

    // this is currently only a useless mapper. It is supposed to keep this worker in sync with the ephemeral one.
    // when they are merged eventually, this can be easily extracted.
    private fun generateSuccessMessage(statusObject: StatusObject): String {
        var message = mContext.resources.getQuantityString(
                R.plurals.operation_success_description,
                statusObject.getTotalTransfers(),
                mTitle,
                statusObject.getTotalSize(),
                statusObject.getTotalTransfers()
        )
        if (statusObject.getTotalTransfers() == 0) {
            message = mContext.resources.getString(R.string.operation_success_description_zero)
        }
        if (statusObject.getDeletions() > 0) {
            message += """
                        
                        ${
                mContext.getString(
                        R.string.operation_success_description_deletions_prefix,
                        statusObject.getDeletions()
                )
            }
                        """.trimIndent()
        }
        return message
    }

    private fun showFailNotification(notificationId: Int, content: String, wasCancelled: Boolean = false) {
        var text = content
        //Todo: check if we should also add errors on success
        statusObject.printErrors()
        val errors = statusObject.getAllErrorMessages()
        if (errors.isNotEmpty()) {
            text += """
                        
                        
                        
                        ${statusObject.getAllErrorMessages()}
                        """.trimIndent()
        }

        var notifyTitle = mContext.getString(R.string.operation_failed)
        if (wasCancelled) {
            notifyTitle = mContext.getString(R.string.operation_failed_cancelled)
        }
        SyncLog.error(mContext, notifyTitle, "$mTitle: $text")
        mNotificationManager.showFailedNotificationOrReport(
            mTitle,
            text,
            notificationId,
            mTask.id
        )
    }

    private fun arePreconditionsMet(): Boolean {
        val connection = WifiConnectivitiyUtil.dataConnection(this.applicationContext)
        if (mTask.wifionly && connection === WifiConnectivitiyUtil.Connection.METERED) {
            failureReason = FAILURE_REASON.NO_UNMETERED
            return false
        } else if (connection === WifiConnectivitiyUtil.Connection.DISCONNECTED || connection === WifiConnectivitiyUtil.Connection.NOT_AVAILABLE) {
            failureReason = FAILURE_REASON.NO_CONNECTION
            return false
        }

        return true
    }

    private fun prepareNotifications() {

        GenericSyncNotification(mContext).setNotificationChannel(
                SyncServiceNotifications.CHANNEL_ID,
                getString(R.string.sync_service_notification_channel_title),
                getString(R.string.sync_service_notification_channel_description),
                GROUP_ID,
                getString(R.string.sync_service_notification_group)
        )
        GenericSyncNotification(mContext).setNotificationChannel(
            SyncServiceNotifications.CHANNEL_SUCCESS_ID,
            getString(R.string.sync_service_notification_channel_success_title),
            getString(R.string.sync_service_notification_channel_success_description),
                GROUP_ID,
                getString(R.string.sync_service_notification_group)
        )
        GenericSyncNotification(mContext).setNotificationChannel(
            SyncServiceNotifications.CHANNEL_FAIL_ID,
            getString(R.string.sync_service_notification_channel_fail_title),
            getString(R.string.sync_service_notification_channel_fail_description),
                GROUP_ID,
                getString(R.string.sync_service_notification_group)
        )
        GenericSyncNotification(mContext).setNotificationChannel(
            ReportNotifications.CHANNEL_REPORT_ID,
            getString(R.string.sync_service_notification_channel_report_title),
            getString(R.string.sync_service_notification_channel_report_description),
                GROUP_ID,
                getString(R.string.sync_service_notification_group)
        )

    }

    private fun sendUploadFinishedBroadcast(remote: String, path: String?) {
        val intent = Intent()
        intent.action = getString(R.string.background_service_broadcast)
        intent.putExtra(getString(R.string.background_service_broadcast_data_remote), remote)
        intent.putExtra(getString(R.string.background_service_broadcast_data_path), path)
        LocalBroadcastManager.getInstance(mContext).sendBroadcast(intent)
    }

    // Creates an instance of ForegroundInfo which can be used to update the
    // ongoing notification.
    private fun updateForegroundNotification(notification: Notification?) {
        notification?.let {
            setForegroundAsync(ForegroundInfo(ongoingNotificationID, it, FOREGROUND_SERVICE_TYPE_DATA_SYNC))
        }
    }


    private fun log(message: String) {
        FLog.e(TAG, "SyncWorker: $message")
    }

    private fun getString(@StringRes resId: Int): String {
        return mContext.getString(resId)
    }

    private fun registerBroadcastReceivers() {
        val intentFilter = IntentFilter()
        intentFilter.addAction(WifiManager.SUPPLICANT_CONNECTION_CHANGE_ACTION)
        ContextCompat.registerReceiver(
            mContext,
            connectivityChangeBroadcastReceiver,
            intentFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true
    }

    // Unregistering twice or without registering throws, and a receiver that stays registered leaks.
    @Synchronized
    private fun unregisterBroadcastReceivers() {
        if (!receiverRegistered) {
            return
        }
        receiverRegistered = false
        try {
            mContext.unregisterReceiver(connectivityChangeBroadcastReceiver)
        } catch (e: IllegalArgumentException) {
            FLog.e(TAG, "unregisterBroadcastReceivers: receiver was not registered", e)
        }
    }

    private val connectivityChangeBroadcastReceiver: BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if(endNotificationAlreadyPosted){
                    return
                }
                sConnectivityChanged = true
                failureReason = FAILURE_REASON.CONNECTIVITY_CHANGED
            }
        }

    private fun followupTask(followUpTaskID: Long?) {
        if (followUpTaskID == null || followUpTaskID <= 0L) {
            return
        }
        Thread.sleep(1000)
        SyncManager(mContext).queue(followUpTaskID)
    }
}
