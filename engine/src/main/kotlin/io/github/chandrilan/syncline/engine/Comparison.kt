package io.github.chandrilan.syncline.engine

import java.io.IOException
import java.nio.file.InvalidPathException
import java.time.Instant
import kotlin.io.path.getLastModifiedTime

/**
 * What [SyncEngine.compare] found.
 *
 * @property files how many files there are on both sides together, the same name counts once
 * @property differing files that are missing on one side or differ, relative to the synced folder
 */
public data class Comparison(val files: Int, val differing: Set<String>) {
    internal companion object {
        /** @param output see [SyncCommands.oneWay] */
        fun of(output: List<String>, task: SyncTask, since: Instant): Comparison {
            val lines = output.filter { it.length > 2 && it[1] == ' ' && it[0] in "=+*-!" }
            val differing = lines.filter { line ->
                when (line[0]) {
                    '=' -> false
                    // More files on the target are what a task without deletions is for.
                    '-' -> task.mode.mayDelete
                    else -> true
                }
            }.map { it.drop(2) }.filterNot { changedSince(task, it, since) }
            return Comparison(lines.size, differing.toSet())
        }

        private fun changedSince(task: SyncTask, path: String, since: Instant): Boolean = try {
            // Some storages only keep whole seconds, so in doubt it counts as changed.
            LocalNames.resolve(task.local, path).getLastModifiedTime().toInstant() >= since.minusSeconds(1)
        } catch (_: IOException) {
            false
        } catch (_: InvalidPathException) {
            false
        }
    }
}
