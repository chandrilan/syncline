package io.github.chandrilan.syncline.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText

class ConflictsTest {
    @TempDir
    lateinit var dir: Path
    private val folder get() = dir.resolve("folder")
    private val backup get() = dir.resolve("backup")

    @BeforeEach
    fun prepare() {
        folder.createDirectories()
    }

    private fun put(vararg names: String) = names.forEach { folder.resolve(it).apply { parent.createDirectories(); writeText(it) } }

    private fun files(of: Path) = of.toFile().walk().filter { it.isFile }.associate { it.relativeTo(of.toFile()).path to it.toPath().readText() }

    @Test
    fun `finds both versions and where they come from`() {
        put("a.txt.conflict1", "a.txt.conflict2", "a.txt.conflictx", "b.txt.conflict1", "a.txt.conflict")
        assertEquals(listOf(Side.Local, Side.Remote), Conflicts.versions(folder, "a.txt").map { it.side })
    }

    @Test
    fun `knows both places that rclone puts the number`() {
        put("sub/a.conflict1.txt", "sub/a.conflict2.txt", "b.tar.gz.conflict1", "b.tar.gz.conflict2", "c.tar.conflict1.gz", "c.tar.conflict2.gz", "d.conflict1", "d.conflict2")
        for (path in listOf("sub/a.txt", "b.tar.gz", "c.tar.gz", "d")) assertEquals(2, Conflicts.versions(folder, path).size) { path }
    }

    @Test
    fun `does not guess the side when one version kept the name`() {
        put("a.txt", "a.txt.conflict1")
        assertEquals(listOf(null, null), Conflicts.versions(folder, "a.txt").map { it.side })
    }

    @Test
    fun `the chosen version gets the name, the others stay in the backup`() {
        put("sub/a.txt.conflict1", "sub/a.txt.conflict2", "other")
        Conflicts.keep(folder, "sub/a.txt", Conflicts.versions(folder, "sub/a.txt")[1], backup)
        assertEquals(mapOf("sub/a.txt" to "sub/a.txt.conflict2", "other" to "other"), files(folder))
        assertEquals(mapOf("sub/a.txt.conflict1" to "sub/a.txt.conflict1"), files(backup))
        assertEquals(emptyList<Any>(), Conflicts.versions(folder, "sub/a.txt"))
    }

    @Test
    fun `a version that kept the name can lose as well`() {
        put("a.txt", "a.txt.conflict1")
        Conflicts.keep(folder, "a.txt", Conflicts.versions(folder, "a.txt")[1], backup)
        assertEquals(mapOf("a.txt" to "a.txt.conflict1"), files(folder))
        assertEquals(mapOf("a.txt" to "a.txt"), files(backup))
    }

    @Test
    fun `keeping all loses nothing and overwrites nothing`() {
        put("a.txt.conflict1", "a.txt.conflict2", "a (2).txt")
        Conflicts.keepAll(folder, "a.txt")
        assertEquals(mapOf("a.txt" to "a.txt.conflict1", "a (2).txt" to "a (2).txt", "a (3).txt" to "a.txt.conflict2"), files(folder))
    }

    @Test
    fun `never looks outside of the folder`() {
        dir.resolve("x.conflict1").writeText("")
        assertEquals(emptyList<Any>(), Conflicts.versions(folder, "../x"))
        assertEquals(emptyList<Any>(), Conflicts.versions(folder, "missing/x"))
    }
}
