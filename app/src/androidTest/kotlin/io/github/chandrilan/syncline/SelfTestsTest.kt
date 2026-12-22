package io.github.chandrilan.syncline

import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chandrilan.syncline.engine.SelfTest.Verdict
import io.github.chandrilan.syncline.selftest.SelfTestReport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** The self-test on a virtual phone: with its shared storage, and started by Android itself. */
@RunWith(AndroidJUnit4::class)
class SelfTestsTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SynclineApp
    private val remote = File(app.cacheDir, "remote-${UUID.randomUUID()}")

    @Before
    fun setUp() {
        Phone.shell("appops set --uid ${app.packageName} MANAGE_EXTERNAL_STORAGE allow")
        remote.mkdirs()
        File(app.filesDir, "rclone.conf").writeText("[cloud]\ntype = alias\nremote = ${remote.path}\n")
    }

    @After
    fun tidyUp() {
        runBlocking { app.selfTests.stop() }
        remote.deleteRecursively()
    }

    private suspend fun await(minutes: Int, condition: (SelfTestReport) -> Boolean) =
        withTimeout(minutes * 60_000L) { app.selfTests.report.first { it != null && condition(it) }!! }

    @Test
    fun passesAlsoInTheBackground() = runBlocking {
        app.selfTests.start("cloud", "")
        val watched = await(5) { it.done != null }
        // A folder as storage is so fast that the transfer may be over before it can be stopped.
        val wrong = watched.results.filter { it.verdict != Verdict.Passed && !(it.check == "Interruption" && it.verdict == Verdict.Skipped) }
        assertEquals("${watched.results}", emptyList<SelfTestReport.Result>(), wrong)

        // Nobody has the app open, so this is how it goes on a phone that was put away.
        val background = await(8) { it.background?.verdict != null }.background!!
        assertEquals("$background", Verdict.Passed, background.verdict)
        for (folder in listOf(Environment.getExternalStorageDirectory(), remote)) {
            assertEquals(emptyList<File>(), File(folder, ".syncline-backup").listFiles().orEmpty().filter { it.name.startsWith("self-test-") })
        }
    }
}
