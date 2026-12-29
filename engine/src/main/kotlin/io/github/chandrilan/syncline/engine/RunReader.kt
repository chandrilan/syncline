package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Change.Kind
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage

/**
 * Turns the messages of one run into a [SyncReport]. The wording is that of rclone 1.76.1. The tests against
 * a real rclone compare the result with what really changed, so a new wording shows up there.
 */
internal class RunReader(private val task: SyncTask, private val dryRun: Boolean, private val firstRun: Boolean = false) {
    private val twoWay = task.mode is SyncMode.TwoWay

    /** The side that a one-way run writes to. */
    private val target = if (task.mode is SyncMode.Upload) Side.Remote else Side.Local

    private val changes = mutableMapOf<Pair<Side, String>, Kind>()
    private val conflicts = mutableSetOf<String>()

    /** What bisync found on each side since the last run. */
    private val news = mutableMapOf<Pair<Side, String>, String>()

    /** Old versions that went to the backup folder to make room for a new one. */
    private val movedAway = mutableSetOf<Pair<Side, String>>()

    private val failed = mutableMapOf<String, Side>()
    private val leftOut = mutableMapOf<String, Side>()

    val errors = mutableListOf<String>()

    fun read(message: RcloneMessage) {
        val text = message.text
        if (message.level == RcloneMessage.Level.Error || text.startsWith("Failed to ")) errors += text
        if (twoWay) readBisync(message)

        val file = message.file ?: return
        val side = when {
            !twoWay -> target
            message.fileType == LOCAL_FILE -> Side.Local
            else -> Side.Remote
        }
        // A copy names the file it reads, everything else the file it touches.
        val written = if (twoWay) side.other else target
        if (message.level == RcloneMessage.Level.Error && text.startsWith("Failed to copy")) failed[file] = written
        DUPLICATE.find(text)?.let { leftOut[file] = holding(it.groupValues[2]) }
        if (dryRun) {
            // Without a common state bisync prints no plan, only what it left out.
            if (twoWay && !firstRun) return
            when (message.skipped) {
                "copy" -> if (twoWay) copied(written, file)
                "move" -> movedAway += side to file
                "delete", "move into backup dir" -> if (twoWay) changes[side to file] = Kind.Deleted
                "update modification time" -> changes[written to file] = Kind.Updated
            }
            return
        }
        when {
            text.startsWith("Copied (server-side copy)") -> Unit // On its way to the backup folder.
            text.startsWith("Copied (") || text.startsWith("Multi-thread Copied (") ->
                copied(written, file, replaced = "replaced existing" in text)
            // Like every other new name: one file less and one more. Folders are left out, as always.
            text.startsWith(NEW_CASE) && message.fileType?.endsWith(".Object") == true -> {
                changes[side to file] = Kind.Deleted
                changes[side to text.removePrefix(NEW_CASE)] = Kind.Created
            }
            text == "Moved (server-side)" -> movedAway += side to file
            text == "Moved into backup dir" -> changes[side to file] = Kind.Deleted
            text == "Deleted" && hasBackup(side) -> {
                // Storages that cannot move copy to the backup folder and delete, which is no change yet.
                if (twoWay) changes.remove(side.other to file)
                movedAway += side to file
            }
            text == "Deleted" -> changes[side to file] = Kind.Deleted
            text.startsWith("Updated modification time") -> changes[written to file] = Kind.Updated
        }
    }

    /** The side of rclone's "source" or "destination". The source of bisync is its first path, the phone. */
    private fun holding(end: String): Side {
        val source = if (task.mode is SyncMode.Download) Side.Remote else Side.Local
        return if (end == "source") source else source.other
    }

    private fun copied(side: Side, file: String, replaced: Boolean = false) {
        // It may just have got its name, see NEW_CASE.
        if (replaced && changes[side to file] == Kind.Created) return
        changes[side to file] = if (replaced || side to file in movedAway) Kind.Updated else Kind.Created
    }

    private fun hasBackup(side: Side) = when (val mode = task.mode) {
        is SyncMode.Upload -> side == Side.Remote && mode.backup != null
        is SyncMode.Download -> side == Side.Local && mode.backup != null
        is SyncMode.TwoWay -> true
    }

    private fun readBisync(message: RcloneMessage) {
        val text = message.text
        if (text.startsWith("Files are equal")) {
            // Both sides made the same change, so there is nothing to solve.
            conflicts -= message.file ?: unquote(text.substringAfter(": ", ""))
            return
        }
        FOUND.matchEntire(text)?.let { (path, what, file) ->
            news[side(path) to unquote(file)] = what
            return
        }
        CONFLICT.matchEntire(text)?.let { (file) ->
            conflicts += unquote(file)
            return
        }
        if (!dryRun) return
        QUEUED_COPY.matchEntire(text)?.let { (path, address) ->
            val side = side(path)
            val file = relative(side, unquote(address))
            val changed = news[side.other to file]?.startsWith("changed") == true
            val replaces = changed && news[side to file] != "was deleted" && file !in conflicts
            changes[side to file] = if (replaces) Kind.Updated else Kind.Created
            return
        }
        QUEUED_DELETE.matchEntire(text)?.let { (path, address) ->
            changes[side(path) to relative(side(path), unquote(address))] = Kind.Deleted
        }
    }

    private fun side(path: String) = if (path == "1") Side.Local else Side.Remote

    private fun relative(side: Side, address: String): String {
        val folder = if (side == Side.Local) task.local.toString() else task.remote.address
        return address.removePrefix(folder).removePrefix("/")
    }

    /** @param output of a one-way run, see [SyncCommands.oneWay] */
    fun report(output: List<String> = emptyList()): SyncReport {
        val planned = if (!dryRun || twoWay) emptyMap() else output.mapNotNull { line ->
            val kind = when (line.take(2)) {
                "+ " -> Kind.Created
                "* " -> Kind.Updated
                // A run without deletions leaves these files alone, but rclone lists them all the same.
                "- " -> if (task.mode.mayDelete) Kind.Deleted else return@mapNotNull null
                else -> return@mapNotNull null
            }
            (target to line.drop(2)) to kind
        }.toMap()
        val all = (changes + planned).filterKeys { (_, path) -> path != PLACEHOLDER }
        return SyncReport(all.mapTo(mutableSetOf()) { (key, kind) -> Change(key.first, key.second, kind) }, conflicts - PLACEHOLDER, failedFiles(), leftOut)
    }

    /** Without a connection or with a full storage it is not up to the files. The next run brings them. */
    private fun failedFiles(): Map<String, Side> = if (failed.isEmpty()) failed else when (problem()) {
        Problem.NameTooLong, Problem.FileTooLarge, Problem.FileAndFolder, Problem.PermissionDenied, is Problem.Other -> failed
        else -> emptyMap()
    }

    /** The reason if bisync refused to run, which it always does before it changes anything. */
    fun refusal(limitPercent: Int): BlockReason? {
        for (text in errors) {
            TOO_MANY.find(text)?.let { (deletes, total, path) ->
                // Files that vanished on one side would be deleted on the other.
                return BlockReason.TooManyDeletes(side(path).other, deletes.toInt(), total.toInt(), limitPercent)
            }
            ALL_CHANGED.find(text)?.let { (path) -> return BlockReason.EverythingChanged(side(path)) }
            EMPTY.find(text)?.let { (path) -> return BlockReason.FolderEmpty(side(path)) }
            when {
                "prior lock file found" in text -> return BlockReason.Locked
                "Overlapping paths" in text || "mustn't overlap" in text -> return BlockReason.FoldersOverlap
                "error reading source root directory: directory not found" in text -> return BlockReason.FolderMissing(target.other)
            }
        }
        return null
    }

    fun problem(): Problem {
        fun any(vararg parts: String) = errors.any { text -> parts.any { text.contains(it, ignoreCase = true) } }
        return when {
            any("host key mismatch", "no key is pinned") -> Problem.ServerChanged
            any("429 Too Many Requests") -> Problem.TooManyRequests
            any("401 Unauthorized", "Username or password was incorrect", "unable to authenticate", "InvalidAccessKeyId", "SignatureDoesNotMatch") -> Problem.LoginRejected
            any("no space left on device") -> Problem.LocalStorageFull
            any("507 Insufficient Storage", "InsufficientStorage", "quota exceeded") -> Problem.RemoteStorageFull
            any("--max-delete threshold reached", "source file is being updated") -> Problem.ChangedMeanwhile
            any("chtimes", "failed to set modification time") -> Problem.ChangeTimeRejected
            // Not a wrong login: Nextcloud answers like this when a shared folder is read-only.
            any("permission denied", "403 Forbidden") -> Problem.PermissionDenied
            any(*NETWORK) -> Problem.Network
            any("file name too long") -> Problem.NameTooLong
            any(": file too large") -> Problem.FileTooLarge
            any("can't overwrite file with directory", "can't overwrite directory with file", ": not a directory", ": is a directory") -> Problem.FileAndFolder
            else -> Problem.Other(errors.firstOrNull().orEmpty())
        }
    }

    /**
     * Whether bisync found no last common state and therefore did not start. "Must run --resync" does not mean
     * that: bisync says so after any error in the middle of a run, and [SyncState.recover] then goes back to the
     * state from before that run.
     */
    fun baselineLost() = errors.any { "cannot find prior Path1 or Path2 listings" in it }

    private companion object {
        const val NEW_CASE = "Fixed case by renaming to: "
        val DUPLICATE = Regex("^Duplicate (object|directory) found in (source|destination)")
        const val LOCAL_FILE = "*local.Object"
        val FOUND = Regex("""- Path([12]) +File (is new|was deleted|changed: .*?) +- (.*)""", RegexOption.DOT_MATCHES_ALL)
        val CONFLICT = Regex("""- WARNING +New or changed in both paths +- (.*)""", RegexOption.DOT_MATCHES_ALL)
        val QUEUED_COPY = Regex("""- Path[12] +Queue copy to Path([12]) +- (.*)""", RegexOption.DOT_MATCHES_ALL)
        val QUEUED_DELETE = Regex("""- Path([12]) +Queue delete +- (.*)""", RegexOption.DOT_MATCHES_ALL)
        val TOO_MANY = Regex("""too many deletes \(>\d+%, (\d+) of (\d+).*?\) on Path([12])""")
        val ALL_CHANGED = Regex("""all files were changed on Path([12])""")
        val EMPTY = Regex("""Empty current Path([12]) listing""")
        val NETWORK = arrayOf(
            "connection refused", "connection reset", "use of closed network connection", "no such host", "i/o timeout", "network is unreachable", "no route to host",
            // Android ends connections like this when it changes between Wi-Fi and mobile data.
            "software caused connection abort", "connection timed out", "network is down", "host is down",
            "server closed idle connection", "client connection lost", "client connection force closed", "transport connection broken",
            "broken pipe", "unexpected EOF", ": EOF", "TLS handshake timeout", "deadline exceeded", "dial tcp",
            "502 Bad Gateway", "503 Service Unavailable", "504 Gateway",
        )

        operator fun MatchResult?.component1() = this!!.groupValues[1]
        operator fun MatchResult?.component2() = this!!.groupValues[2]
        operator fun MatchResult?.component3() = this!!.groupValues[3]

        /** bisync writes names with special characters the way Go quotes strings. */
        fun unquote(name: String): String {
            if (name.length < 2 || !name.startsWith('"') || !name.endsWith('"')) return name
            return ESCAPE.replace(name.substring(1, name.length - 1)) { match ->
                val code = match.value.drop(1)
                val char = when (code[0]) {
                    'x', 'u', 'U' -> String(Character.toChars(code.drop(1).toInt(16)))
                    'a' -> "\u0007"
                    'b' -> "\b"
                    'f' -> "\u000C"
                    'n' -> "\n"
                    'r' -> "\r"
                    't' -> "\t"
                    'v' -> "\u000B"
                    else -> code
                }
                char
            }
        }

        val ESCAPE = Regex("""\\(?:x[0-9a-f]{2}|u[0-9a-f]{4}|U[0-9a-f]{8}|.)""")
    }
}
