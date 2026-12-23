package io.github.chandrilan.syncline.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

/** That rclone does the same is part of NamesTest. */
class LocalNamesTest {
    @Test
    fun `replaces only what Android refuses`() {
        assertEquals("Teil 1： Was？/＂neu＂ ＜a｜b＞ ＊＼.txt", LocalNames.encode("Teil 1: Was?/\"neu\" <a|b> *\\.txt"))
        val fine = "Käse & Brot (1)/it's [a] {test} #5 100%, 日本語 🎉;=.txt"
        assertEquals(fine, LocalNames.encode(fine))
        assertEquals("‛：", LocalNames.encode("："))
    }

    @Test
    fun `only the shared storage needs it`() {
        assertEquals(Path("/storage/emulated/0/Docs/a：b"), LocalNames.resolve(Path("/storage/emulated/0/Docs"), "a:b"))
        assertEquals(Path("/data/a:b"), LocalNames.resolve(Path("/data"), "a:b"))
    }
}
