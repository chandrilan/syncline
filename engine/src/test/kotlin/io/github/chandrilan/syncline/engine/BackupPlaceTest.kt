package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.FakeRclone
import io.github.chandrilan.syncline.engine.rclone.FakeRclone.Answer
import io.github.chandrilan.syncline.engine.storage.Storages
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class BackupPlaceTest {
    private fun folders(vararg names: String) = Answer(output = listOf(names.joinToString(",", "[", "]") { """{"Name":"$it","IsDir":true}""" }))

    private fun suggest(vararg answers: Answer) = runBlocking { BackupPlace.suggest(Storages(FakeRclone(*answers)), "cloud") }

    @Test
    fun `the name is visible in a chosen folder and hidden at the top`() {
        assertEquals("Apps/Syncline-Backup", BackupPlace.inside("/Apps/"))
        assertEquals(".syncline", BackupPlace.inside(""))
    }

    @Test
    fun `a chosen backup folder is taken itself`() {
        assertEquals("Apps/Syncline-Backup", BackupPlace.inside("Apps/Syncline-Backup"))
        assertEquals("Apps/Syncline-Backup", BackupPlace.inside("Apps/Syncline-Backup/7"))
        assertEquals(".syncline-backup", BackupPlace.inside(".syncline-backup"))
    }

    @Test
    fun `backups come out of a place nested in the new one`() {
        val rclone = FakeRclone(folders("Syncline-Backup"), folders("7"), folders("2026-12-01_10-00-00"), Answer(), Answer(), Answer())
        val moved = runBlocking { BackupPlace.move(Storages(rclone), "cloud", "a/Syncline-Backup/Syncline-Backup", "a/Syncline-Backup") }
        assertEquals(Storages.Answer.Ok(Unit), moved)
        assertEquals("cloud:a/Syncline-Backup/7/2026-12-01_10-00-00", rclone.commands[3].arguments[2])
    }

    @Test
    fun `a folder for apps is preferred, without one the top`() {
        assertEquals(Storages.Answer.Ok("Apps/Syncline-Backup"), suggest(folders("Photos", "Apps"), folders()))
        assertEquals(Storages.Answer.Ok("NextcloudApps/Syncline-Backup"), suggest(folders("NextcloudApps"), folders()))
        assertEquals(Storages.Answer.Ok(".syncline"), suggest(folders("Photos")))
    }

    @Test
    fun `a place that is there already is taken`() {
        assertEquals(
            Storages.Answer.Ok("NextcloudApps/Syncline-Backup"),
            suggest(folders("Apps", "NextcloudApps"), folders(), folders("Syncline-Backup")),
        )
        assertEquals(Storages.Answer.Ok(".syncline"), suggest(folders("Apps", ".syncline"), folders()))
    }

    @Test
    fun `only the folders of runs move, and nothing is replaced`() {
        val rclone = FakeRclone(folders(".syncline-backup"), folders("7"), folders("2026-12-01_10-00-00", "Fotos"), Answer(), Answer(), Answer())
        val moved = runBlocking { BackupPlace.move(Storages(rclone), "cloud", ".syncline-backup", "Apps/Syncline-Backup") }
        assertEquals(Storages.Answer.Ok(Unit), moved)
        val move = rclone.commands[3].arguments
        assertEquals(
            listOf("move", "cloud:.syncline-backup/7/2026-12-01_10-00-00", "cloud:Apps/Syncline-Backup/7/2026-12-01_10-00-00", "--ignore-existing"),
            move.take(4),
        )
        assertEquals(listOf("rmdir", "rmdir"), rclone.commands.drop(4).map { it.arguments.first() })
    }

    @Test
    fun `nothing to move is fine, a failure is told and leaves the rest`() {
        assertEquals(Storages.Answer.Ok(Unit), runBlocking { BackupPlace.move(Storages(FakeRclone(folders())), "cloud", ".syncline", "a/Syncline-Backup") })
        val rclone = FakeRclone(folders(".syncline"), folders("7"), folders("2026-12-01_10-00-00"), Answer(code = 1))
        val moved = runBlocking { BackupPlace.move(Storages(rclone), "cloud", ".syncline", "a/Syncline-Backup") }
        assert(moved is Storages.Answer.Failed)
        assertEquals(4, rclone.commands.size)
    }

    @Test
    fun `a place cannot move into itself`() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { BackupPlace.move(Storages(FakeRclone()), "cloud", ".syncline", ".syncline/Syncline-Backup") }
        }
    }
}
