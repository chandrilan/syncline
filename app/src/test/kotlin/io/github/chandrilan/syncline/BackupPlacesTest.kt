package io.github.chandrilan.syncline

import android.content.Context
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.rclone.FakeRclone
import io.github.chandrilan.syncline.engine.rclone.FakeRclone.Answer
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.state.SettingsStore
import io.github.chandrilan.syncline.sync.BackupPlaces
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class BackupPlacesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val database = Room.inMemoryDatabaseBuilder(context, SyncDatabase::class.java).build()
    private val settings = SettingsStore(context)

    private fun places(vararg answers: Answer) = BackupPlaces(settings, database, Storages(FakeRclone(*answers))) { "[cloud]\ntype = webdav\n" }

    private suspend fun task() = database.tasks().add(
        TaskEntity(name = "a", localPath = "/storage/emulated/0/a", remote = "cloud", remotePath = "a", direction = Direction.Upload, remoteBackup = ".syncline-backup/1"),
    )

    @Test
    fun aNewPlaceAppliesAtOnceAndAFailedMoveIsTriedAgain() = runBlocking {
        val id = task()
        assertEquals(BackupPlaces.Result.Unfinished, places(Answer(code = 1), Answer()).change("cloud", "Apps/Syncline-Backup"))
        assertEquals("Apps/Syncline-Backup/$id", database.tasks().get(id)!!.remoteBackup)
        assertEquals(setOf(".syncline-backup"), settings.moves("cloud"))
        // Nothing lies at the old place.
        assertEquals(BackupPlaces.Result.Done, places(Answer(output = listOf("[]"))).finish("cloud"))
        assertEquals(emptySet<String>(), settings.moves("cloud"))
    }

    @Test
    fun aChosenPlaceIsMadeAtOnce() = runBlocking {
        val rclone = FakeRclone(Answer(output = listOf("[]")), Answer())
        BackupPlaces(settings, database, Storages(rclone)) { "[cloud]\ntype = webdav\n" }.change("cloud", "Apps/Syncline-Backup")
        assertEquals(listOf("mkdir", "cloud:Apps/Syncline-Backup"), rclone.commands.last().arguments.take(2))
    }

    @Test
    fun skippingKeepsThePlaceOfSyncsThatAreThereAlready() = runBlocking {
        places().skip("cloud", ".syncline")
        assertEquals(".syncline", places().current("cloud"))
        places().forget("cloud")
        task()
        places().skip("cloud", ".syncline")
        assertEquals(".syncline-backup", places().current("cloud"))
    }
}
