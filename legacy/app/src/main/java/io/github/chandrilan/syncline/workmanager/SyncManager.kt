package io.github.chandrilan.syncline.workmanager

import android.content.Context
import android.util.Log
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkRequest
import io.github.chandrilan.syncline.database.DatabaseHandler
import io.github.chandrilan.syncline.items.BisyncMode
import io.github.chandrilan.syncline.items.SyncDirectionObject
import io.github.chandrilan.syncline.items.Task
import io.github.chandrilan.syncline.items.Trigger
import java.util.Random

class SyncManager(private var mContext: Context) {


    fun queue(trigger: Trigger) {
        queue(trigger.triggerTarget)
    }

    fun queue(task: Task) {
        queue(task.id)
    }

    fun queue(task: Task, mode: BisyncMode) {
        queue(task.id, mode)
    }

    fun queue(taskID: Long) {
        queue(taskID, BisyncMode.NORMAL)
    }

    fun queue(taskID: Long, mode: BisyncMode) {
        val uploadWorkRequest = OneTimeWorkRequestBuilder<SyncWorker>()

        val data = Data.Builder()
        data.putLong(SyncWorker.TASK_ID, taskID)
        data.putString(SyncWorker.TASK_BISYNC_MODE, mode.key)

        uploadWorkRequest.setInputData(data.build())
        uploadWorkRequest.addTag(taskID.toString())
        // Expedited work may run in the foreground even when it is started from the background (for
        // example by a schedule). Without it Android ends a normal worker after about ten minutes.
        uploadWorkRequest.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)

        val isBisync = DatabaseHandler(mContext).getTask(taskID)?.direction == SyncDirectionObject.SYNC_BIDIRECTIONAL
        if (isBisync) {
            // Two bisync runs of the same task at once would fight over the same baseline. A second
            // start while one is queued or running is ignored.
            WorkManager.getInstance(mContext)
                .enqueueUniqueWork("bisync-$taskID", ExistingWorkPolicy.KEEP, uploadWorkRequest.build())
        } else {
            work(uploadWorkRequest.build())
        }
    }

    fun queueEphemeral(task: Task) {

        task.id = Random().nextLong()
        val uploadWorkRequest = OneTimeWorkRequestBuilder<SyncWorker>()

        val data = Data.Builder()
        data.putString(SyncWorker.TASK_EPHEMERAL, task.asJSON().toString())

        uploadWorkRequest.setInputData(data.build())
        uploadWorkRequest.addTag(task.id.toString())
        work(uploadWorkRequest.build())
    }

    private fun work(request: WorkRequest) {
        WorkManager.getInstance(mContext)
            .enqueue(request)
    }

    fun cancel() {
        WorkManager.getInstance(mContext)
            .cancelAllWork()
    }
    fun cancel(tag: String) {

        //Intent syncIntent = new Intent(context, SyncService.class);
        //syncIntent.setAction(TASK_CANCEL_ACTION);
        //syncIntent.putExtra(EXTRA_TASK_ID, intent.getLongExtra(EXTRA_TASK_ID, -1));
        //context.startService(syncIntent);
        Log.e("TAG", "CANCEL"+tag)
        WorkManager
            .getInstance(mContext)
            .cancelAllWorkByTag(tag)
    }
}