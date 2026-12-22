package io.github.chandrilan.syncline.rclone

import android.content.Context
import io.github.chandrilan.syncline.engine.rclone.RcloneProcess
import java.io.File
import java.nio.file.Path

/** rclone as it is packed into the app. Android only starts programs from the library folder. */
object AndroidRclone {
    fun program(context: Context): Path = File(context.applicationInfo.nativeLibraryDir, "librclone.so").toPath()

    /** @param environment further variables for rclone */
    fun create(context: Context, config: File, environment: Map<String, String> = emptyMap()): RcloneProcess {
        val temp = File(context.cacheDir, "rclone").apply { mkdirs() }
        return RcloneProcess(
            program = program(context),
            config = config.toPath(),
            tempDir = temp.toPath(),
            // Without it rclone looks for a home folder, which an app does not have.
            environment = mapOf("XDG_CACHE_HOME" to temp.path) + environment,
            signals = AndroidProcessSignals,
        )
    }
}
