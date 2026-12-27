package io.github.chandrilan.syncline.report

/**
 * Replaces everything that could tell something about a person. The same name always becomes the same placeholder,
 * so one can still follow what happened.
 *
 * It does not look for secrets, because one that it does not recognize would slip through. It is the other way
 * around: only words that rclone itself uses stay, see words.txt. Whatever else there is becomes a placeholder.
 */
class Redactor(private val words: Set<String> = WORDS) {
    enum class Kind(val label: String) { Folder("folder"), File("file"), Storage("storage"), Server("server"), User("user"), Sync("sync"), Text("text") }

    private val known = LinkedHashMap<String, String>()
    private val counts = mutableMapOf<Kind, Int>()
    private var finder: Regex? = null

    /** The placeholder for [name]. */
    fun name(kind: Kind, name: String): String = known.getOrPut(name) {
        finder = null
        val next = (counts[kind] ?: 0) + 1
        counts[kind] = next
        "${kind.label}-$next"
    }

    /** Another name for something that already has a [placeholder]. */
    fun known(name: String, placeholder: String) {
        finder = null
        known.putIfAbsent(name, placeholder)
    }

    /** A path. Keeps how deep it is, what a file ends in and rclone's mark for conflicts. A storage card has a number of its own, which goes as well. */
    fun path(path: String, isFolder: Boolean = false): String {
        val start = START.find(path)?.value.orEmpty()
        val names = path.removePrefix(start).split('/')
        return start + names.withIndex().joinToString("/") { (i, name) ->
            if (name.isEmpty() || name in KEPT) name else if (isFolder || i < names.lastIndex) name(Kind.Folder, name) else file(name)
        }
    }

    private fun file(name: String): String {
        val mark = CONFLICT.find(name)?.value.orEmpty()
        val plain = name.replace(mark, "")
        val ending = plain.substringAfterLast('.', "").lowercase()
        return name(Kind.File, plain) + (if (ending in ENDINGS) ".$ending" else "") + mark
    }

    /** Any text, for example a message of rclone. Known names first, then every word that is not one of rclone's. */
    fun text(text: String): String {
        val find = finder ?: known.keys.filter { it.isNotEmpty() }.sortedByDescending { it.length }
            .joinToString("|", "(?<![\\p{L}\\p{N}])(?:", ")(?![\\p{L}\\p{N}])") { Regex.escape(it) }.toRegex().also { finder = it }
        if (known.isEmpty()) return words(text)
        val result = StringBuilder()
        var at = 0
        for (match in find.findAll(text)) {
            result.append(words(text.substring(at, match.range.first))).append(known[match.value])
            at = match.range.last + 1
        }
        return result.append(words(text.substring(at))).toString()
    }

    private fun words(text: String): String = WORD.replace(text) { match ->
        val word = match.value
        when {
            isAddress(word) -> name(Kind.Server, word)
            // A time, for example.
            word.contains(':') -> word.split(':').joinToString(":", transform = ::words)
            word.all { it in '0'..'9' } -> if (word.length <= LONGEST_NUMBER) word else "#"
            word.lowercase() in words -> word
            word.lowercase().trimEnd { it in '0'..'9' }.let { it.isNotEmpty() && it in words && word.length - it.length <= 1 } -> word
            // "12s", "1h30m", "5.2Mi"
            AMOUNT.matches(word) -> word
            else -> name(Kind.Text, word)
        }
    }

    companion object {
        val WORDS: Set<String> by lazy {
            // The whole path, because the release build gives this class another package.
            requireNotNull(Redactor::class.java.getResourceAsStream("/io/github/chandrilan/syncline/report/words.txt")).bufferedReader().readLines().filterTo(HashSet()) { it.isNotEmpty() }
        }

        /** Whether what [WORD] found is the address of a device: `192.0.2.7`, `2001:db8::7` or that of its network card. */
        private fun isAddress(word: String) = '.' in word || "::" in word || word.count { it == ':' } >= 5

        /** Something that may be an address, or anything made of letters and digits. */
        private val WORD = Regex("""(?<![\p{L}\p{N}:])[0-9A-Fa-f]{0,4}(?::[0-9A-Fa-f]{0,4}){2,7}(?:\.\d{1,3}){0,3}(?![\p{L}\p{N}])|\d{1,3}(?:\.\d{1,3}){3}|[\p{L}\p{N}\p{M}]+""")
        private val AMOUNT = Regex("""(\d{1,4}(ms|[hms]|[KMGT]i?B?|B|x))+""")
        private const val LONGEST_NUMBER = 6
        private val CONFLICT = Regex("""\.conflict\d+""")
        private val START = Regex("""^/storage/(emulated/0(/|$))?""")
        private val KEPT = setOf(".", "..", "Safety abort", ".syncline-backup", "Syncline-Backup", ".syncline", "DCIM", "Camera", "Documents", "Download", "Music", "Pictures", "Movies")
        private val ENDINGS = setOf(
            "jpg", "jpeg", "png", "gif", "heic", "webp", "dng", "mp4", "mov", "mkv", "mp3", "m4a", "flac", "ogg", "opus", "wav", "pdf", "txt", "md", "doc", "docx", "xls",
            "xlsx", "odt", "ods", "ppt", "pptx", "csv", "json", "xml", "html", "zip", "7z", "gz", "tar", "epub", "apk", "kdbx", "db", "tmp", "partial",
        )
    }
}
