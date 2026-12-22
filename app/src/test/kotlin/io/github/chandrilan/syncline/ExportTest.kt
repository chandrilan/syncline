package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.engine.storage.RcloneConfig
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.state.Start
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.storage.Export
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.security.GeneralSecurityException

class ExportTest {
    private val cloud = Storage("cloud", mapOf("type" to "webdav", "url" to "https://c.example", "user" to "me", "pass" to "abc"))
    private val draft = TaskDraft("Notes", "/storage/emulated/0/Notes", "cloud", "Notes", Direction.TwoWay, start = Start.Daily)
    private val export = Export(
        storages = RcloneConfig(listOf(cloud)).format(),
        tasks = listOf(Export.Task(3, draft.copy(followUp = 5)), Export.Task(5, draft.copy(name = "Music", localPath = "/storage/emulated/0/Music", followUp = 9))),
    )

    @Test
    fun `comes back with the right password only`() {
        val bytes = export.encrypt("correct horse")
        assertEquals(export, Export.decrypt(bytes, "correct horse"))
        assertThrows(GeneralSecurityException::class.java) { Export.decrypt(bytes, "wrong") }
        assertFalse(bytes.toString(Charsets.ISO_8859_1).contains("c.example"))
        bytes[bytes.lastIndex - 3] = (bytes[bytes.lastIndex - 3] + 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { Export.decrypt(bytes, "correct horse") }
        assertThrows(GeneralSecurityException::class.java) { Export.decrypt(ByteArray(3), "x") }
    }

    @Test
    fun `goes into an empty app as it was`() {
        val plan = export.into(RcloneConfig(), emptyList())
        assertEquals(listOf(cloud), plan.storages.storages)
        assertEquals(listOf(5L, null), plan.tasks.map { it.draft.followUp })
    }

    @Test
    fun `keeps what is there and adds nothing twice`() {
        val same = cloud.copy(name = "mine", options = cloud.options + ("pass" to "other"))
        val plan = export.into(RcloneConfig(listOf(same)), listOf(draft.copy(remote = "mine", name = "Other name")))
        assertEquals(listOf(same), plan.storages.storages)
        assertEquals(listOf("Music" to "mine"), plan.tasks.map { it.draft.name to it.draft.remote })
    }

    @Test
    fun `another storage of the same name is not mixed up`() {
        val other = cloud.copy(options = cloud.options + ("url" to "https://other.example"))
        val plan = export.into(RcloneConfig(listOf(other)), emptyList())
        assertEquals(listOf("cloud", "cloud-2"), plan.storages.storages.map { it.name })
        assertEquals(setOf("cloud-2"), plan.tasks.map { it.draft.remote }.toSet())
    }
}
