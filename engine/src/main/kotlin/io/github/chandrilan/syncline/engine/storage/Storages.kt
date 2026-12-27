package io.github.chandrilan.syncline.engine.storage

import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.RunReader
import io.github.chandrilan.syncline.engine.SyncMode
import io.github.chandrilan.syncline.engine.SyncTask
import io.github.chandrilan.syncline.engine.rclone.RcloneClient
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Paths

/** What setting up a task needs to know about storages. */
public class Storages(private val rclone: RcloneClient) {
    public sealed interface Answer<out T> {
        public data class Ok<T>(val value: T) : Answer<T>
        public data class Failed(val problem: Problem) : Answer<Nothing>
    }

    /** Everything rclone can connect to. */
    public suspend fun providers(): List<Provider> = Provider.parse(rclone.run(RcloneCommand(listOf("config", "providers"))).output.joinToString("\n"))

    /** For example "rclone v1.76.1", or null if rclone does not start. */
    public suspend fun version(): String? = try {
        rclone.run(RcloneCommand(listOf("version"))).output.firstOrNull()
    } catch (_: IOException) {
        null
    }

    /** What is in [folder], sorted by name. Also the test whether a login works. */
    public suspend fun list(folder: RemoteFolder): Answer<List<Entry>> =
        // Servers send files and folders in one answer, so asking for folders alone would not be faster.
        ask(folder, "lsjson", "--no-modtime", "--no-mimetype") { text ->
            json.decodeFromString<List<Entry>>(text).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }

    public suspend fun create(folder: RemoteFolder): Answer<Unit> = ask(folder, "mkdir") { }

    /** Moves what is in [from] to [to] on the same storage, without replacing anything there. */
    internal suspend fun move(from: RemoteFolder, to: RemoteFolder): Answer<Unit> {
        require(from.remote == to.remote && from.path.isNotEmpty() && to.path.isNotEmpty())
        // No time limit for the whole: a storage may move file by file.
        return ask(from, "move", to.address, "--ignore-existing", "--delete-empty-src-dirs") { }
    }

    /** Removes [folder] if nothing is in it. */
    internal suspend fun removeEmpty(folder: RemoteFolder): Answer<Unit> {
        require(folder.path.isNotEmpty()) { "never the whole storage" }
        return ask(folder, "rmdir") { }
    }

    /** Deletes [folder] with everything in it. */
    internal suspend fun delete(folder: RemoteFolder): Answer<Unit> {
        require(folder.path.isNotEmpty()) { "never the whole storage" }
        return ask(folder, "purge") { }
    }

    /** Free and total space, as far as the storage tells. */
    public suspend fun space(remote: String): Answer<Space> = ask(RemoteFolder(remote, ""), "about", "--json") { json.decodeFromString(it) }

    @Serializable
    public data class Space(val total: Long? = null, val used: Long? = null, val free: Long? = null)

    /** @property size in bytes, negative if the storage does not know it */
    @Serializable
    public data class Entry(
        @SerialName("Name") val name: String, @SerialName("IsDir") val isFolder: Boolean = false, @SerialName("Size") val size: Long = -1,
    )

    private suspend fun <T> ask(folder: RemoteFolder, command: String, vararg options: String, read: (String) -> T): Answer<T> {
        // Only for its knowledge of rclone's messages, there is no such task.
        val reader = RunReader(SyncTask(Paths.get("/"), folder, SyncMode.Download(delete = false)), dryRun = false)
        return try {
            val exit = rclone.run(RcloneCommand(listOf(command, folder.address) + options + QUICK), reader::read)
            if (exit.ok) Answer.Ok(read(exit.output.joinToString("\n"))) else Answer.Failed(reader.problem())
        } catch (_: IOException) {
            Answer.Failed(Problem.RcloneNotStarted)
        } catch (e: SerializationException) {
            Answer.Failed(Problem.Other(e.message.orEmpty()))
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        /** Somebody is waiting for the answer. */
        val QUICK = listOf("--use-json-log", "--retries", "1", "--low-level-retries", "1", "--contimeout", "15s", "--timeout", "30s")
    }
}
