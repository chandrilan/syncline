package io.github.chandrilan.syncline.rclone

import android.annotation.SuppressLint
import android.os.Build
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.chandrilan.syncline.engine.rclone.ProcessSignals

/**
 * Android has no [ProcessHandle], and [Process.destroy] also closes the pipes, so rclone would die before it
 * removes its lock. The signal therefore goes straight to the process id.
 */
object AndroidProcessSignals : ProcessSignals {
    override fun terminate(process: Process) = send(process, OsConstants.SIGTERM)

    override fun kill(process: Process) = send(process, OsConstants.SIGKILL)

    private fun send(process: Process, signal: Int) {
        val pid = pidOf(process)
        if (pid == null) {
            process.destroy()
            return
        }
        try {
            Os.kill(pid, signal)
        } catch (_: ErrnoException) {
            // It has just ended.
        }
    }

    /**
     * [Process.pid] only exists since Android 17 QPR2. Older versions name the id in the description of the
     * process, or else have it in a field. The tests on the virtual phones check this for every version.
     */
    @SuppressLint("DiscouragedPrivateApi")
    internal fun pidOf(process: Process): Int? {
        if (Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2) return process.pid().toInt()
        PID.find(process.toString())?.let { return it.groupValues[1].toInt() }
        return try {
            process.javaClass.getDeclaredField("pid").apply { isAccessible = true }.getInt(process)
        } catch (_: ReflectiveOperationException) {
            null
        }
    }

    private val PID = Regex("""\bpid=(\d+)""")
}
