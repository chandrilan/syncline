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

        // The others have broken sync apps before, or come close to a limit.
        val names = listOf(
            "Part 1: What?/\"new\" <a|b> *.txt", "plain.txt", "ends with dot.", "ends with space ", " starts with space", "...", "CON", "line\nbreak",
            "\u2764\uFE0F \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67.txt", "ä".repeat(120), "x".repeat(250), ".nomedia",
        )
        for (name in names) cloud(name, name)
        val task = task()
        val engine = phone.engine()
        val first = engine.sync(task)
        assertTrue(first.toString(), first is SyncOutcome.Done)
        assertEquals(names.toSet(), onPhone().values.toSet())
        assertEquals(emptySet<Any>(), engine.sync(task).report.changes)
        // The name that lists had before rclone replaced anything. With another one, earlier runs would be forgotten.
        assertTrue(phone.state.walk().any { it.name.startsWith("storage_emulated_0_") && it.name.endsWith(".path1.lst") })
    }

    /** For the phone these are one file each, for most storages two. Without care one deletes the other. */
    @Test
    fun keepsFilesWhoseNamesDifferOnlyInCase() = runBlocking {
        val pairs = listOf("photo.jpg" to "Photo.jpg", "Straße" to "STRASSE", "\u00E4" to "A\u0308", "\u2764\uFE0F" to "\u2764")
        val same = pairs.map { (one, other) ->
            File(phone.local, one).writeText("x")
            File(phone.local, other).exists().also { File(phone.local, one).delete() }
        }
        assertEquals("the phone tells them apart: ${pairs.map { it.first }}", listOf(true, true, true, true), same)

        val task = task()
        val engine = phone.engine()
        suspend fun sync() = engine.sync(task).also { assertTrue(it.toString(), it is SyncOutcome.Done) }
        for ((name) in pairs) cloud(name, name)
        cloud("trip/a", "a")
        // Without them, so many new names would look like too many deletions.
        repeat(30) { cloud("plain $it", "plain") }
        sync()

        // A new case in the cloud, for some together with a new content or a new neighbor.
        val remote = File(phone.remote, "sync")
        for ((old, new) in pairs) assertTrue(File(remote, old).renameTo(File(remote, new)))
        cloud("Photo.jpg", "edited photo")
        assertTrue(File(remote, "trip").renameTo(File(remote, "Trip")))
        cloud("Trip/b", "b")
        sync()
        val expected = inCloud()
        assertEquals(36, expected.size)
        assertEquals(expected, onPhone())
        assertEquals(emptySet<Any>(), sync().report.changes)
        assertEquals(expected, inCloud())

        // A new case on the phone.
        assertTrue(File(phone.local, "Photo.jpg").renameTo(File(phone.local, "between")))
        assertTrue(File(phone.local, "between").renameTo(File(phone.local, "PHOTO.jpg")))
        sync()
        assertEquals(expected - "Photo.jpg" + ("PHOTO.jpg" to "edited photo"), inCloud())

        // Two of them at once. The phone has room for one, and the cloud keeps both.
        cloud("photo.JPG", "another one")
        val both = inCloud()
        repeat(3) {
            sync()
            assertEquals(both, inCloud())
        }
        assertEquals(36, onPhone().size)
    }

    private fun task() = SyncTask(
        phone.local.toPath(), RemoteFolder("cloud", "sync"),
        SyncMode.TwoWay(File(phone.state.parentFile, "backup").toPath(), RemoteFolder("cloud", "backup")),
    )

    private var time = System.currentTimeMillis() / 1000 * 1000 - 1_000_000

    private fun cloud(name: String, content: String) {
        time += 2000
        File(phone.remote, "sync/$name").apply { parentFile!!.mkdirs() }.also { it.writeText(content) }.setLastModified(time)
    }

    private fun inCloud() = read(File(phone.remote, "sync"))
    private fun onPhone() = read(phone.local)
    private fun read(folder: File) = folder.walk().filter { it.isFile }.associate { it.relativeTo(folder).path to it.readText() }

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
