package io.github.chandrilan.syncline.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class SyncTaskTest {
    private val task = SyncTask(Path("/data/docs"), RemoteFolder("cloud", "Docs"), SyncMode.TwoWay())

    @Test
    fun `tasks with different content are not equal`() {
        // The old app compared ids only, so a reactive screen could miss an edit.
        assertEquals(task, task.copy())
        assertNotEquals(task, task.copy(mode = SyncMode.Upload(delete = false)))
        assertNotEquals(task, task.copy(filters = listOf(Filter(include = false, pattern = "*.tmp"))))
    }

    @Test
    fun `remote address is what rclone expects`() {
        assertEquals("cloud:Docs/Änderungen 2026", RemoteFolder("cloud", "Docs/Änderungen 2026").address)
        assertEquals("cloud:", RemoteFolder("cloud", "").address)
    }

    @Test
    fun `a remote name cannot smuggle in an option or a connection string`() {
        for (name in listOf("", "-v", "cloud:x", ":local")) {
            assertThrows(IllegalArgumentException::class.java) { RemoteFolder(name, "x") }
        }
    }

    @Test
    fun `a filter cannot contain a second rule`() {
        assertThrows(IllegalArgumentException::class.java) { Filter(include = true, pattern = "a\n- *") }
    }
}
