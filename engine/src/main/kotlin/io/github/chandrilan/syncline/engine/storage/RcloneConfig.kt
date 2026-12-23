package io.github.chandrilan.syncline.engine.storage

/** One storage of rclone.conf. [options] are in rclone's own words, passwords obscured as rclone wants them. */
public data class Storage(val name: String, val options: Map<String, String>) {
    init {
        require(isValidName(name)) { "invalid storage name: $name" }
        require(options.all { (key, value) -> '\n' !in key + value && '\r' !in key + value && '=' !in key }) { "invalid option" }
    }

    val type: String get() = options["type"].orEmpty()

    /** What the user calls it. Kept as an option that rclone ignores, so a new title does not touch any task. */
    val title: String get() = options[TITLE]?.ifBlank { null } ?: name

    /** Whether the phone lost its login, see [forgotten]. */
    val needsLogin: Boolean get() = FORGOTTEN in options

    /** Whether the password was made for this app on this phone alone, so that nothing else breaks when it is taken back. */
    val hasOwnPassword: Boolean get() = OWN_PASSWORD in options

    /** For a login that another phone now has as well. */
    public fun shared(): Storage = copy(options = options - OWN_PASSWORD)

    /** What is known about a storage without its login. Nothing in it is secret. */
    public fun forgotten(): Storage = Storage(name, options.filterKeys { it == "type" || it == "vendor" || it == TITLE } + (FORGOTTEN to "true"))

    public fun titled(title: String): Storage = copy(options = options + (TITLE to title.replace(Regex("[\r\n]"), " ").trim()))

    public companion object {
        public const val TITLE: String = "syncline_title"
        /** Kept as an option that rclone ignores, like the title. */
        public const val FORGOTTEN: String = "syncline_forgotten"
        public const val OWN_PASSWORD: String = "syncline_own_password"
        private val VALID = Regex("""[\p{L}\p{N}_.+@][\p{L}\p{N}_.+@ -]*""")

        /** rclone's rule for names. */
        public fun isValidName(name: String): Boolean = VALID.matches(name) && !name.endsWith(" ")
    }
}

/** The content of rclone.conf. */
public data class RcloneConfig(val storages: List<Storage> = emptyList()) {
    public operator fun get(name: String): Storage? = storages.firstOrNull { it.name == name }

    /** Adds [storage] or replaces the one of the same name. */
    public fun with(storage: Storage): RcloneConfig =
        if (get(storage.name) == null) RcloneConfig(storages + storage)
        else RcloneConfig(storages.map { if (it.name == storage.name) storage else it })

    public fun without(name: String): RcloneConfig = RcloneConfig(storages.filter { it.name != name })

    /** A name like [wish] that is still free and that rclone accepts. */
    public fun freeName(wish: String): String {
        val base = wish.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "storage" }
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }.first { get(it) == null }
    }

    public fun format(): String = storages.joinToString("\n") { storage ->
        "[${storage.name}]\n" + storage.options.entries.joinToString("") { (key, value) -> "$key = $value\n" }
    }

    public companion object {
        /** Reads the text of an rclone.conf. Leaves out what rclone would not accept either. */
        public fun parse(text: String): RcloneConfig {
            val sections = LinkedHashMap<String, MutableMap<String, String>>()
            var current: MutableMap<String, String>? = null
            for (line in text.lineSequence().map(String::trim)) {
                if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
                if (line.startsWith("[") && line.endsWith("]")) {
                    current = sections.getOrPut(line.substring(1, line.length - 1)) { LinkedHashMap() }
                } else if ('=' in line) {
                    current?.put(line.substringBefore('=').trim(), line.substringAfter('=').trim())
                }
            }
            return RcloneConfig(sections.filterKeys(Storage::isValidName).map { (name, options) -> Storage(name, options) })
        }
    }
}
