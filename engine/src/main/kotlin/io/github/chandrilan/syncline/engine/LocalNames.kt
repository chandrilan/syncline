package io.github.chandrilan.syncline.engine

import java.nio.file.Path

/**
 * File names on the shared storage of a phone. Android refuses to create a file with one of the characters that
 * Windows does not allow either, but most storages have such files. rclone then writes them with a similar
 * character instead and turns it back on the way to the storage.
 */
public object LocalNames {
    /** For rclone's option `--local-encoding`, or RCLONE_LOCAL_ENCODING. Must fit [encode]. */
    public const val ENCODING: String = "Slash,LtGt,DoubleQuote,Colon,Question,Asterisk,Pipe,BackSlash,Ctl,Del,Dot"

    private const val REFUSED = "<>\":?*|\\"
    private const val QUOTE = '\u201B'

    /** The name on the phone for [path] as rclone reports it. */
    public fun encode(path: String): String = buildString {
        for (char in path) when (char) {
            in REFUSED -> append(char + FULL_WIDTH)
            in '\u0001'..'\u001F' -> append(char + CONTROL_PICTURES)
            '\u007F' -> append('\u2421')
            // A name that really holds one of the replacements is marked, or it would be turned back as well.
            QUOTE, '\u2421', in '\u2401'..'\u241F' -> append(QUOTE).append(char)
            else -> {
                if (char - FULL_WIDTH in REFUSED) append(QUOTE)
                append(char)
            }
        }
    }

    /** Where the file [path] lies that rclone reported for the synced [folder]. */
    internal fun resolve(folder: Path, path: String): Path =
        folder.resolve(if (folder.startsWith("/storage")) encode(path) else path)

    private const val FULL_WIDTH = 0xFEE0
    private const val CONTROL_PICTURES = 0x2400
}
