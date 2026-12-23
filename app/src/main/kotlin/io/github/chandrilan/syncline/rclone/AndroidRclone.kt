package io.github.chandrilan.syncline.rclone

import android.content.Context
import io.github.chandrilan.syncline.engine.LocalNames
import io.github.chandrilan.syncline.engine.rclone.ProcessSignals
import io.github.chandrilan.syncline.engine.rclone.RcloneProcess
import java.io.File
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

/** rclone as it is packed into the app. Android only starts programs from the library folder. */
object AndroidRclone {
    /**
     * bisync lets running transfers finish for 30 seconds after a stop request and only then tidies up and
     * removes its lock. Killed earlier, the task stays locked for two minutes.
     */
    private val STOP_PATIENCE = 45.seconds

    fun program(context: Context): Path = File(context.applicationInfo.nativeLibraryDir, "librclone.so").toPath()

    /** @param environment further variables for rclone */
    fun create(
        context: Context, config: File, environment: Map<String, String> = emptyMap(),
        signals: ProcessSignals = AndroidProcessSignals,
    ): RcloneProcess {
        val temp = File(context.cacheDir, "rclone").apply { mkdirs() }
        return RcloneProcess(
            program = program(context),
            config = config.toPath(),
            tempDir = temp.toPath(),
            // Without it rclone looks for a home folder, which an app does not have.
            environment = mapOf("XDG_CACHE_HOME" to temp.path, "RCLONE_LOCAL_ENCODING" to LocalNames.ENCODING) + environment,
            stopPatience = STOP_PATIENCE,
            signals = signals,
        )
    }
}
