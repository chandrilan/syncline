package io.github.chandrilan.syncline.engine

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.useLines
import kotlin.io.path.writeText

/**
 * What the engine remembers about a pair of folders between runs. It depends on both paths and the filters:
 * with other ones the old common state would describe files that are not meant any more.
 *
 * @param root must survive cache cleaning
 * @param processes where Linux lists what is running
 */
internal class SyncState(root: Path, task: SyncTask, private val processes: Path = Path("/proc")) {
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

        /** Half of it is missing. Merging again is safe but revives deleted files, so the user decides. */
        Unusable,
    }

    fun baseline(): Baseline {
        val listings = pair(LIST) ?: pair(OLD_LIST)
        return when {
            listings != null -> if (listings.all(::hasEntries)) Baseline.Usable else Baseline.Empty
            // Only a run that finished leaves old lists behind.
            files(OLD_LIST).isNotEmpty() -> Baseline.Unusable
            else -> Baseline.None
        }
    }

    private fun commonState() = pair(LIST) ?: pair(OLD_LIST)

    /** When the last common state was written. */
    fun changed(): Instant? = commonState()?.maxOf { it.getLastModifiedTime().toInstant() }

    /** How many files the last common state holds. */
    fun files(): Int? = commonState()?.first()?.useLines { lines -> lines.count { it.isNotEmpty() && !it.startsWith("#") } }

    /**
     * Makes sure that a run which is cut off can go back to the last common state, and goes back to it after such
     * a run. bisync alone would lose the state if that happens in the second run, and a preview would not find it.
     *
     * That also goes for a run that was asked to stop. bisync then stores lists that can miss files whose deletion
     * it had not carried out yet, and the next run would take them for new ones and bring them back.
     */
    fun recover(now: Instant) {
        val lock = files(LOCK).firstOrNull()
        when {
            lock != null && isValid(lock, now) -> Unit
            lock != null || unfinished -> {
                // The run did not finish, so its lists may describe changes that never happened.
                if (pair(OLD_LIST) != null) copyLists(OLD_LIST, LIST) else files(LIST).forEach { it.deleteExisting() }
                lock?.deleteExisting()
            }
            pair(LIST) != null -> copyLists(LIST, OLD_LIST)
            pair(OLD_LIST) != null -> copyLists(OLD_LIST, LIST)
        }
    }

    /** Whether another rclone may still be busy, for example one that outlived the app. */
    fun isLocked(now: Instant): Boolean = files(LOCK).any { isValid(it, now) }

    private fun isValid(lock: Path, now: Instant): Boolean {
        val text = lock.readText()
        val expires = LOCK_EXPIRES.find(text)?.groupValues?.get(1) ?: return false
        if (LOCK_PID.find(text)?.groupValues?.get(1)?.let(::isGone) == true) return false
        return try {
            OffsetDateTime.parse(expires).toInstant() > now
        } catch (_: DateTimeParseException) {
            false
        }
    }

    /**
     * Whether the rclone behind a lock is certainly dead. Only this app writes locks here, and an app sees its own
     * processes. After a restart of the phone nobody has to wait for the lock to expire then, which matters because
     * Android may let an app that is rarely used run only once a day.
     */
    private fun isGone(pid: String): Boolean {
        if (!processes.resolve("self").exists()) return false
        return try {
            // The number may belong to another program by now.
            "rclone" !in processes.resolve(pid).resolve("cmdline").readText()
        } catch (_: IOException) {
            !processes.resolve(pid).exists()
        }
    }

    private fun files(ending: String) =
        if (workDir.isDirectory()) workDir.listDirectoryEntries().filter { it.name.endsWith(ending) && !it.name.endsWith(".lst-dry-old") } else emptyList()

    /** The lists of both sides, or null if one is missing. */
    private fun pair(ending: String) = files(ending).takeIf { it.size == 2 }

    private fun copyLists(from: String, to: String) {
        for (list in files(from)) {
            val copy = list.resolveSibling(list.name + ".tmp")
            list.copyTo(copy, overwrite = true)
            copy.moveTo(list.resolveSibling(list.name.removeSuffix(from) + to), overwrite = true)
        }
    }

    private fun hasEntries(listing: Path) = listing.useLines { lines -> lines.any { it.isNotEmpty() && !it.startsWith("#") } }

    @OptIn(ExperimentalPathApi::class)
    fun forgetBaseline() = workDir.deleteRecursively()

    /** Set while a run is at work. Stays behind if it fails, is stopped or dies with the app. */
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
        private const val LIST = ".lst"
        private const val OLD_LIST = ".lst-old"
        private const val LOCK = ".lck"
        private val LOCK_PID = Regex(""""PID":\s*"(\d+)"""")
        private val LOCK_EXPIRES = Regex(""""TimeExpires":\s*"([^"]+)"""")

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
