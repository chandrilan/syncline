package io.github.chandrilan.syncline.engine

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.useLines
import kotlin.io.path.writeText

/**
 * What the engine remembers about a pair of folders between runs. It depends on both paths and the filters:
 * with other ones the old common state would describe files that are not meant any more.
 *
 * @param root must survive cache cleaning
 */
internal class SyncState(root: Path, task: SyncTask) {
    private val dir = root.resolve(id(task))

    /** Belongs to bisync. */
    val workDir: Path = dir.resolve("bisync")
    private val unfinishedMark = dir.resolve("unfinished")

    enum class Baseline {
        /** There was no successful run yet. */
        None,

        /** One side had no file, which bisync cannot continue from. A new merge deletes nothing. */
        Empty,
        Usable,

        /** bisync gave up. Merging again is safe but revives deleted files, so the user decides. */
        Unusable,
    }

    fun baseline(): Baseline {
        val files = if (workDir.isDirectory()) workDir.listDirectoryEntries() else emptyList()
        val listings = files.filter { it.name.endsWith(".lst") }
        return when {
            files.any { it.name.endsWith(".lst-err") } -> Baseline.Unusable
            // bisync itself falls back to the "-old" lists after an interrupted run.
            listings.isEmpty() && files.none { it.name.endsWith(".lst-old") && !it.name.endsWith(".lst-dry-old") } -> Baseline.None
            listings.any { !hasEntries(it) } -> Baseline.Empty
            else -> Baseline.Usable
        }
    }

    private fun hasEntries(listing: Path) = listing.useLines { lines -> lines.any { it.isNotEmpty() && !it.startsWith("#") } }

    @OptIn(ExperimentalPathApi::class)
    fun forgetBaseline() = workDir.deleteRecursively()

    /** Stays behind if the app is killed during a run. */
    var unfinished: Boolean
        get() = unfinishedMark.exists()
        set(value) {
            if (value) {
                dir.createDirectories()
                unfinishedMark.writeText("")
            } else {
                unfinishedMark.deleteIfExists()
            }
        }

    companion object {
        fun id(task: SyncTask): String {
            val key = buildString {
                append("v1\n${task.local}\n${task.remote.address}")
                for (filter in task.filters) append("\n${if (filter.include) '+' else '-'} ${filter.pattern}")
            }
            val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            return hash.take(16).joinToString("") { "%02x".format(it) }
        }

        private val partial = Regex(""".*\.[0-9a-f]{8}""" + Regex.escape(SyncCommands.PARTIAL_SUFFIX))

        /** Removes downloads that a killed run left unfinished. */
        fun deletePartialFiles(folder: Path) {
            folder.toFile().walk().filter { partial.matches(it.name) && Files.isRegularFile(it.toPath()) }.forEach { it.delete() }
        }
    }
}
