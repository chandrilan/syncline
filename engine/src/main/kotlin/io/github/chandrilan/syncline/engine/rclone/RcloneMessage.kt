package io.github.chandrilan.syncline.engine.rclone

import io.github.chandrilan.syncline.engine.Side
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** One line of rclone's JSON log. */
public data class RcloneMessage(
    val level: Level,
    val text: String,
    /** The file the message is about, relative to the synced folder. */
    val file: String? = null,
    /** rclone's type name of [file], for example `*local.Object`. */
    val fileType: String? = null,
    /** In a dry run the action that was left out, for example `copy`. */
    val skipped: String? = null,
    val stats: RcloneStats? = null,
) {
    public enum class Level { Debug, Info, Notice, Error }

    public companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val color = Regex("\u001B\\[[0-9;]*m")

        /** Never fails: a line that is not JSON, such as a crash report of Go, becomes an error message. */
        public fun parse(line: String): RcloneMessage {
            val raw = try {
                json.decodeFromString<Line>(line)
            } catch (_: SerializationException) {
                return RcloneMessage(Level.Error, line.withoutColor())
            }
            return RcloneMessage(
                level = when (raw.level) {
                    "debug" -> Level.Debug
                    "info" -> Level.Info
                    // rclone calls it "notice". "warning" is what older versions wrote.
                    "notice", "warning" -> Level.Notice
                    else -> Level.Error
                },
                text = raw.msg.withoutColor().trim('\n'),
                file = raw.file?.withoutColor(),
                fileType = raw.fileType,
                skipped = raw.skipped,
                stats = raw.stats,
            )
        }

        private fun String.withoutColor() = replace(color, "")
    }

    @Serializable
    private data class Line(
        val level: String = "error",
        val msg: String = "",
        @SerialName("object") val file: String? = null,
        @SerialName("objectType") val fileType: String? = null,
        val skipped: String? = null,
        val stats: RcloneStats? = null,
    )
}

/** The running totals that rclone reports every second. */
@Serializable
public data class RcloneStats(
    val bytes: Long = 0,
    val totalBytes: Long = 0,
    val checks: Long = 0,
    val transfers: Long = 0,
    val totalTransfers: Long = 0,
    val deletes: Long = 0,
    val errors: Long = 0,
    val transferring: List<Transfer> = emptyList(),
    /** Seconds until everything known so far is transferred, null if rclone cannot tell. */
    val eta: Double? = null,
) {
    @Serializable
    public data class Transfer(val name: String, val size: Long = 0, val bytes: Long = 0, private val dstFs: String = "") {
        /** Where the file goes, or null if rclone did not say. */
        val to: Side? get() = if (dstFs.isEmpty()) null else if (dstFs.startsWith("/")) Side.Local else Side.Remote
    }
}
