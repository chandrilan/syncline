package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Side.Local
import io.github.chandrilan.syncline.engine.Side.Remote
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.text.Normalizer
import kotlin.io.path.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.moveTo
import kotlin.random.Random

/** S8 of docs/PLAN.md: names, paths and sizes that break other tools. */
class NamesTest {
    companion object {
        private val large by lazy { Random(1).nextBytes(270_000_000) }

        val oddNames = listOf(
            "Übergrößen äöüß.txt", "  leading spaces", "trailing space ", "two  spaces", "100% #1 & more+?;=.txt", "it's \"quoted\".txt",
            "[a]{b}*.txt", "\uD83C\uDF89 party \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67.txt", "-v", "--dry-run", "+ plus", "- minus", "= same", "# hash",
            "a:b.txt", ".hidden", "file.conflict1", "no.partial", "日本語/ファイル.txt", "سلام.txt", "Path1 - Queue delete - x", "comma, dot..txt", "~tilde", "\$HOME `x`",
            "x".repeat(240), "ends with dot.", "CON", "a%2Fb", "&amp;",
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `S8 odd names survive creation, change and deletion`(mode: Mode) = World().use { world ->
        world.put(mode.source, *oddNames.map { it to "v1" }.toTypedArray())
        world.put(mode.source, *Array(oddNames.size + 5) { "plain $it" to "x" })
        world.syncDone(mode.of(world))
        assertEquals(oddNames.toSet(), world.assertSame().keys.filterNot { it.startsWith("plain ") }.toSet())
        world.put(mode.source, *oddNames.map { it to "v2" }.toTypedArray())
        world.preview(world.task(mode.of(world))).let { plan ->
            assertEquals(oddNames.toSet(), plan.report.changes.map { it.path }.toSet())
        }
        world.syncDone(mode.of(world))
        assertEquals("v2", world.assertSame()[oddNames.first()])
        world.delete(mode.source, oddNames)
        world.syncDone(mode.of(world))
        if (mode.deletes) world.assertSame()
        assertEquals(SyncReport(), world.syncDone(mode.of(world)))
    }

    @Test
    fun `S8 names that Android refuses`() = World(environment = World.likeAndroid).use { world ->
        val names = listOf("Teil 1: Was?/\"neu\" <a|b> *.txt", "tab\tand ：.txt", "a:b", "plain")
        val onPhone = listOf("Teil 1： Was？/＂neu＂ ＜a｜b＞ ＊.txt", "tab␉and ‛：.txt", "a：b", "plain")
        fun run() = world.syncUnchecked(world.task(world.twoWay)).also { assertEquals(true, it is SyncOutcome.Done) { "$it\n" + world.log() } }.report
        world.put(Remote, *names.map { it to "v1" }.toTypedArray())
        run()
        assertEquals(onPhone.toSet(), world.files(Local).keys)
        assertEquals(SyncReport(), run())

        world.put(Local, onPhone[0] to "v2")
        world.delete(Local, onPhone[2])
        assertEquals(setOf(names[0], "a:b"), run().changes.map { it.path }.toSet())
        assertEquals(mapOf(names[0] to "v2", names[1] to "v1", "plain" to "v1"), world.files(Remote))
    }

    @Test
    fun `S8 names with separately written accents`() = World().use { world ->
        // Macs write ä as a and two dots. Nextcloud joins them, which must not look like a change.
        val name = Normalizer.normalize("Bücher/Käse.txt", Normalizer.Form.NFD)
        world.put(Local, name to "v1", "a" to "a", "b" to "b")
        world.syncDone(world.twoWay)
        assertEquals(SyncReport(), world.syncDone(world.twoWay))
        world.put(Local, name to "v2")
        // rclone takes the file for a new one, so the report may say "created" instead of "updated".
        world.syncUnchecked(world.task(world.twoWay)).let { assertEquals(true, it is SyncOutcome.Done) { "$it\n" + world.log() } }
        val contents = Side.entries.map { side -> world.files(side).mapKeys { Normalizer.normalize(it.key, Normalizer.Form.NFC) } }
        assertEquals(contents[0], contents[1])
        assertEquals("v2", contents[0]["Bücher/Käse.txt"])
        assertEquals(3, contents[0].size)

        world.put(Local, name to "local")
        world.put(Remote, "Bücher/Käse.txt" to "remote")
        world.syncUnchecked(world.task(world.twoWay)).let { assertEquals(true, it is SyncOutcome.Done) { "$it\n" + world.log() } }
        for (side in Side.entries) assertEquals(emptySet<String>(), setOf("local", "remote") - world.files(side).values.toSet()) { world.log() }
    }

    @ParameterizedTest
    @EnumSource
    fun `S8 deep folders and a large file`(mode: Mode) = World().use { world ->
        val deep = List(20) { "folder level $it, a long name" }.joinToString("/") + "/file.txt"
        // Large enough for uploads in pieces and for downloads in several streams.
        world.put(mode.source, mapOf("large.bin" to large, deep to "deep".toByteArray()))
        world.syncDone(mode.of(world))
        assertEquals(setOf("large.bin", deep), world.assertSame().keys)
        assertEquals(SyncReport(), world.syncDone(mode.of(world)))
    }

    @Test
    fun `S8 renamed and moved files and folders`() = World().use { world ->
        world.put(Local, "Foto.jpg" to "1", "a/one" to "one", "a/two" to "two", "b/three" to "three", *Array(10) { "f$it" to "x" })
        world.syncDone(world.twoWay)
        fun rename(from: String, to: String) = world.local.resolve(from).moveTo(world.local.resolve(to).createParentDirectories())
        rename("Foto.jpg", "foto.jpg")
        rename("a", "ä neu")
        rename("b/three", "c/d/three")
        world.syncDone(world.twoWay)
        val files = world.assertSame()
        assertEquals(setOf("foto.jpg", "ä neu/one", "ä neu/two", "c/d/three"), files.keys.filterNot { it.startsWith("f") && it.length == 2 }.toSet())
        assertEquals("three", files["c/d/three"])
    }

    @Test
    fun `S8 a new case overwrites nothing`() = World().use { world ->
        fun run(): SyncReport {
            val before = world.allContents()
            val outcome = world.syncUnchecked(world.task(world.twoWay))
            assertEquals(true, outcome is SyncOutcome.Done) { "$outcome\n" + world.log() }
            assertEquals(emptySet<String>(), before - world.allContents()) { "lost\n" + world.log() }
            return outcome.report
        }
        world.put(Local, "Photo.jpg" to "photo 1", "Trip/a" to "a 1", "Trip/b/c" to "c 1", *Array(10) { "f$it" to "x" })
        run()
        // Left out, as the phone has no room for them.
        world.put(Remote, "photo.jpg" to "another photo", "trip/a" to "another a")
        assertEquals(mapOf("photo.jpg" to Remote, "trip" to Remote), run().leftOut)
        assertEquals(13, world.files(Local).size)

        // Now the phone takes over their names.
        world.local.resolve("Trip").moveTo(world.local.resolve("trip"))
        world.local.resolve("Photo.jpg").moveTo(world.local.resolve("photo.jpg"))
        world.put(Local, "photo.jpg" to "photo 2", "trip/a" to "a 2", "trip/b/c" to "c 2")
        run()
        run()
        assertTrue(world.files(Remote).values.containsAll(listOf("photo 2", "a 2", "c 2"))) { world.log() }
    }

    @Test
    fun `S8 files that cannot come to the phone are named`() = World(environment = World.likeAndroid).use { world ->
        fun run() = world.syncUnchecked(world.task(world.twoWay))
        world.put(Remote, "item" to "file", *Array(5) { "f$it" to "x" })
        run()
        // Twice as many bytes on the phone as in the cloud, where 240 are fine.
        val long = "a:".repeat(120)
        world.put(Remote, long to "long", "new" to "new")
        assertEquals(SyncOutcome.Failed(Problem.NameTooLong, SyncReport(setOf(Change(Local, "new", Change.Kind.Created)), failed = mapOf(long to Local))), run()) { world.log() }
        assertEquals("new", world.files(Local)["new"])

        world.delete(Remote, long, "item")
        world.put(Remote, "item/inside" to "folder")
        val outcome = run()
        assertEquals(Problem.FileAndFolder, (outcome as? SyncOutcome.Failed)?.problem) { "$outcome\n" + world.log() }
        assertEquals(mapOf("item/inside" to Local), outcome.report.failed)
        assertEquals("file", world.files(Local)["item"])
    }

    /** `SYNCLINE_CARD` is a card with vfat, at the place where Android has it. It knows only even seconds and no dots at the end. */
    @EnabledIfEnvironmentVariable(named = "SYNCLINE_CARD", matches = "/storage/.+")
    @Test
    fun `S8 an SD card`() = World(phone = Path(System.getenv("SYNCLINE_CARD"))).use { world ->
        fun run() = world.syncUnchecked(world.task(world.twoWay))
        world.put(Remote, "photo" to "1", "etc." to "dot", "etc" to "none", "Dr./a" to "in a folder")
        assertInstanceOf(SyncOutcome.Done::class.java, run()) { world.log() }
        assertEquals(mapOf("photo" to "1", "etc．" to "dot", "etc" to "none", "Dr．/a" to "in a folder"), world.files(Local))
        assertEquals(SyncReport(), run().report) { "a second run changed something\n" + world.log() }
        world.put(Local, "etc．" to "changed")
        world.put(Remote, "photo" to "2")
        assertEquals(setOf(Change(Remote, "etc.", Change.Kind.Updated), Change(Local, "photo", Change.Kind.Updated)), run().report.changes) { world.log() }
        assertEquals(mapOf("photo" to "2", "etc." to "changed", "etc" to "none", "Dr./a" to "in a folder"), world.files(Remote))
        assertEquals(SyncReport(), run().report) { world.log() }
    }

    @Test
    fun `S8 a task on deep folders`() = World().use { world ->
        // bisync names its lists after both paths. This is as long as the rules allow.
        val room = 255 - ".path1.lst-dry-old..".length - world.local.toString().length - world.remote.address.length
        val deep = "Ordner ä/" + "x".repeat(room / 2 - 11)
        val task = SyncTask(world.local.resolve(deep), world.remote.copy(path = world.remote.path + "/" + deep), world.twoWay)
        world.put(Local, "$deep/a" to "a", "$deep/b" to "b")
        for (run in 1..2) {
            val outcome = world.syncUnchecked(task)
            assertEquals(true, outcome is SyncOutcome.Done) { "run $run: $outcome\n" + world.log() }
        }
        assertEquals(2, world.assertSame().size)
        val longer = task.copy(local = task.local.resolve("12345"))
        assertEquals(SyncOutcome.Blocked(BlockReason.PathsTooLong), world.syncUnchecked(longer))
    }

    @Test
    fun `S8 backup folders inside the synced folders are left alone`() = World().use { world ->
        val mode = SyncMode.TwoWay(world.local.resolve(".old [1]"), RemoteFolder("nextcloud", world.remote.path + "/.old"))
        world.put(Local, "a" to "v1", "b" to "b", "c" to "c")
        world.syncDone(mode)
        world.put(Local, "a" to "v2")
        world.put(Remote, "b" to "v2")
        repeat(2) { world.syncUnchecked(world.task(mode)).let { assertEquals(true, it is SyncOutcome.Done) { "$it\n" + world.log() } } }
        fun visible(side: Side) = world.files(side).filterKeys { !it.startsWith(".old") }
        assertEquals(visible(Local), visible(Remote))
        assertEquals(1, world.files(Local).keys.count { it.startsWith(".old") })
        assertEquals(1, world.files(Remote).keys.count { it.startsWith(".old") })
    }
}
