package io.github.chandrilan.syncline

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chandrilan.syncline.engine.SyncEngine
import io.github.chandrilan.syncline.engine.rclone.ProcessSignals
import io.github.chandrilan.syncline.rclone.AndroidProcessSignals
import io.github.chandrilan.syncline.rclone.AndroidRclone
import java.io.File
import java.util.UUID

/**
 * A folder on the phone and a "remote" that rclone sees as cloud storage but that is a folder of the app,
 * so no server is needed.
 */
class Phone(local: File? = null) {
    val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "test-${UUID.randomUUID()}")
    val local: File = (local ?: File(root, "local")).apply { mkdirs() }
    val remote: File = File(root, "remote").apply { mkdirs() }
    val state: File = File(root, "state")
    /** Takes any name and tells `a` from `A`, unlike the phone. */
    private val config = File(root, "rclone.conf").apply { writeText("[cloud]\ntype = alias\nremote = :local,case_sensitive,encoding=\"Slash,Dot\":${remote.path}\n") }

    fun engine(environment: Map<String, String> = emptyMap()) =
        SyncEngine(AndroidRclone.create(context, config, environment), state.toPath())

    fun rclone(environment: Map<String, String> = emptyMap(), signals: ProcessSignals = AndroidProcessSignals) =
        AndroidRclone.create(context, config, environment, signals)

    fun locks(): List<File> = state.walk().filter { it.name.endsWith(".lck") }.toList()

    fun delete() {
        root.deleteRecursively()
    }

    companion object {
        /** Runs a command as the user "shell", which may grant what the app itself cannot. */
        fun shell(command: String): String {
            val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().readText()
        }
    }
}

/** rclone gets no chance to tidy up, as when Android kills the app. */
class KillOnly(private val real: ProcessSignals) : ProcessSignals by real {
    override fun terminate(process: Process) = real.kill(process)
}
