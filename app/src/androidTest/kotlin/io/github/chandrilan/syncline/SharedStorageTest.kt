package io.github.chandrilan.syncline

import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.engine.SyncMode
import io.github.chandrilan.syncline.engine.SyncOutcome
import io.github.chandrilan.syncline.engine.SyncTask
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID

/** The shared storage, `/sdcard`, is not an ordinary Linux folder and may treat change times differently. */
@RunWith(AndroidJUnit4::class)
class SharedStorageTest {
    private lateinit var folder: File
    private lateinit var phone: Phone

    @Before
    fun allowAllFiles() {
        val name = Phone().context.packageName
        Phone.shell("appops set --uid $name MANAGE_EXTERNAL_STORAGE allow")
        assertTrue(Environment.isExternalStorageManager())
        folder = File(Environment.getExternalStorageDirectory(), "syncline-test-${UUID.randomUUID()}")
        phone = Phone(local = File(folder, "local"))
    }

    @After
    fun tidyUp() {
        phone.delete()
        folder.deleteRecursively()
    }

    @Test
    fun seesAChangeOfTheSameSizeWhenUploading() =
        seesAChangeOfTheSameSize(SyncMode.Upload(delete = true))

    @Test
    fun seesAChangeOfTheSameSizeInBothDirections() = seesAChangeOfTheSameSize(
        SyncMode.TwoWay(File(phone.state.parentFile, "backup").toPath(), RemoteFolder("cloud", "backup")),
    )

    /** Android refuses some characters in names, which most storages allow. */
    @Test
    fun takesOverNamesThatAndroidRefuses() = runBlocking {
        phone.local.mkdirs()
        val refused = "\"*:<>?\\|\t".filter { char ->
            try {
                File(phone.local, "a${char}b").let { it.writeText("x"); it.delete() }
                false
            } catch (_: IOException) {
                true
            }
        }
        assertEquals("\"*:<>?\\|\t", refused)

        val names = listOf("Part 1: What?/\"new\" <a|b> *.txt", "plain.txt")
        for (name in names) File(phone.remote, "sync/$name").apply { parentFile!!.mkdirs() }.writeText(name)
        val task = SyncTask(
            phone.local.toPath(), RemoteFolder("cloud", "sync"),
            SyncMode.TwoWay(File(phone.state.parentFile, "backup").toPath(), RemoteFolder("cloud", "backup")),
        )
        val engine = phone.engine()
        val first = engine.sync(task)
        assertTrue(first.toString(), first is SyncOutcome.Done)
        assertEquals(names.toSet(), phone.local.walk().filter { it.isFile }.map { it.readText() }.toSet())
        assertEquals(emptySet<Any>(), engine.sync(task).report.changes)
        // The name that lists had before rclone replaced anything. With another one, earlier runs would be forgotten.
        assertTrue(phone.state.walk().any { it.name.startsWith("storage_emulated_0_") && it.name.endsWith(".path1.lst") })
    }

    private fun seesAChangeOfTheSameSize(mode: SyncMode) = runBlocking {
        val task = SyncTask(phone.local.toPath(), RemoteFolder("cloud", "sync"), mode)
        val engine = phone.engine()
        val file = File(phone.local, "note.txt")
        file.writeText("first")
        val first = engine.sync(task)
        assertTrue(first.toString(), first is SyncOutcome.Done)

        Thread.sleep(1_100)
        file.writeText("other")
        val second = engine.sync(task)

        assertTrue(second.toString(), second is SyncOutcome.Done)
        // Not the kind of the change: rclone sees the pretend storage as a local folder, which confuses the report.
        assertEquals(listOf(Side.Remote to "note.txt"), second.report.changes.map { it.side to it.path })
        assertEquals("other", File(phone.remote, "sync/note.txt").readText())
    }
}
