package io.github.chandrilan.syncline.engine

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.time.Instant
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo
import kotlin.io.path.name

/**
 * Finds and solves conflicts in the local folder. After a run both sides hold every version, under names such as
 * `a.txt.conflict1`. So it is enough to tidy up here, the next run carries it over.
 */
public object Conflicts {
    /**
     * One of several versions of a file.
     *
     * @property side where it was made, if that is certain
     */
    public data class Version(val file: Path, val side: Side?, val changed: Instant, val size: Long)

    /**
     * The versions of the file [path], relative to [folder]. Fewer than two mean that nothing is to be solved.
     */
    public fun versions(folder: Path, path: String): List<Version> {
        val original = locate(folder, path) ?: return emptyList()
        val parent = original.parent
        if (!parent.isDirectory()) return emptyList()
        val numbered = try {
            parent.listDirectoryEntries().mapNotNull { file -> number(original.name, file.name)?.let { it to file } }
        } catch (_: IOException) {
            return emptyList()
        }.filter { (_, file) -> file.isRegularFile() }.sortedBy { it.first }
        if (numbered.isEmpty()) return emptyList()
        val hasOriginal = original.isRegularFile()
        // rclone numbers the local version first, unless one of both kept its name.
        val pairs = !hasOriginal && numbered.size % 2 == 0 && numbered.withIndex().all { (i, it) -> it.first == i + 1 }
        return listOfNotNull(original.takeIf { hasOriginal }?.let { version(it, null) }) +
            numbered.map { (n, file) -> version(file, if (!pairs) null else if (n % 2 == 1) Side.Local else Side.Remote) }
    }

    /**
     * Gives [keep] the name of the file and moves all other versions to [backup].
     *
     * @param backup a folder on the same storage as [folder] that does not exist yet
     * @return how many file names are gone. The next run deletes as many on the storage, which must not count as
     *   suspicious, see [SyncOptions.approvedDeletes].
     */
    public fun keep(folder: Path, path: String, keep: Version, backup: Path): Int {
        val original = requireNotNull(locate(folder, path))
        val versions = versions(folder, path)
        require(versions.any { it.file == keep.file }) { "the version is gone" }
        for (other in versions.filter { it.file != keep.file }) {
            val target = backup.resolve(folder.relativize(other.file).toString())
            target.parent.createDirectories()
            other.file.moveTo(free(target))
        }
        if (keep.file != original) keep.file.moveTo(original)
        return versions.count { it.file != original }
    }

    /** Keeps every version, under names that do not look like a conflict any more: `a.txt`, `a (2).txt`. Returns the same as [keep]. */
    public fun keepAll(folder: Path, path: String): Int {
        val original = requireNotNull(locate(folder, path))
        val renamed = versions(folder, path).filter { it.file != original }
        for (version in renamed) version.file.moveTo(free(original))
        return renamed.size
    }

    private fun version(file: Path, side: Side?) = Version(file, side, file.getLastModifiedTime().toInstant(), file.fileSize())

    /** Null for a path that leads out of the folder. */
    private fun locate(folder: Path, path: String): Path? = LocalNames.resolve(folder, path).normalize().takeIf { it != folder && it.startsWith(folder) }

    /** rclone puts the number last, or before an ending that it knows: `a.conflict1.txt`. */
    private fun number(original: String, name: String): Int? {
        val start = original.commonPrefixWith(name)
        for (dot in listOf(original.length) + original.indices.filter { original[it] == '.' }) {
            if (dot > start.length) continue
            val rest = name.drop(dot)
            val ending = original.drop(dot)
            if (!rest.startsWith(MARK) || !rest.endsWith(ending) || rest.length <= MARK.length + ending.length) continue
            rest.substring(MARK.length, rest.length - ending.length).toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun free(wish: Path): Path {
        if (!wish.exists(LinkOption.NOFOLLOW_LINKS)) return wish
        val dot = wish.name.lastIndexOf('.').takeIf { it > 0 } ?: wish.name.length
        return generateSequence(2) { it + 1 }
            .map { wish.resolveSibling(wish.name.take(dot) + " ($it)" + wish.name.drop(dot)) }
            .first { !Files.exists(it) }
    }

    private const val MARK = ".conflict"
}
