package io.github.chandrilan.syncline

import android.app.Application
import android.os.Environment
import io.github.chandrilan.syncline.engine.AndroidPaths
import io.github.chandrilan.syncline.engine.SyncEngine
import io.github.chandrilan.syncline.rclone.AndroidRclone
import java.io.File

class SynclineApp : Application() {
    /** The only one in the app, or it could not prevent two runs on the same folder. */
    val engine: SyncEngine by lazy {
        SyncEngine(
            rclone = AndroidRclone.create(this, File(filesDir, "rclone.conf")),
            // Not in the cache: without the last common state two-way tasks would have to merge again.
            stateDir = File(filesDir, "sync-state").toPath(),
            hasStorageAccess = { !AndroidPaths.needsAllFilesAccess(it, packageName) || Environment.isExternalStorageManager() },
        )
    }
}
