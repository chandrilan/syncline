package io.github.chandrilan.syncline.state

/** One line of the filters the way people would say it, instead of in rclone's patterns. */
data class FilterRule(val include: Boolean, val kind: Kind, val text: String = "") {
    enum class Kind {
        /** Endings, separated by commas. */
        Ending,
        Folder, Start, Contains, Name,

        /** Every file that no line before took. */
        Everything,

        /** Written by hand. */
        Pattern,
    }

    /** What a new rule is meant to do. */
    enum class Wish { Skip, Always, Only }

    /** rclone's pattern, or null if something is missing. */
    val pattern: String? get() {
        val name = text.trim()
        return when (kind) {
            Kind.Everything -> "*"
            Kind.Ending -> {
                // Patterns tell upper from lower case, but cameras and people do not agree on one.
                val endings = name.split(',', ';', ' ').map { it.trim().removePrefix("*").removePrefix(".").lowercase() }.filter { it.isNotEmpty() }.distinct()
                val all = endings.flatMap { listOf(it, it.uppercase()) }.distinct().map(::escape)
                if (all.isEmpty()) null else if (all.size == 1) "*." + all.single() else all.joinToString(",", "*.{", "}")
            }
            Kind.Folder -> name.trim('/').ifEmpty { null }?.let { escape(it) + "/**" }
            Kind.Start -> name.ifEmpty { null }?.let { escape(it) + "*" }
            Kind.Contains -> name.ifEmpty { null }?.let { "*" + escape(it) + "*" }
            Kind.Name -> name.ifEmpty { null }?.let(::escape)
            Kind.Pattern -> name.ifEmpty { null }
        }
    }

    val line: String? get() = pattern?.let { (if (include) "+ " else "- ") + it }

    companion object {
        private val SPECIAL = Regex("""[*?\[\]{}\\]""")
        private fun escape(name: String) = SPECIAL.replace(name) { "\\" + it.value }
        private fun unescape(pattern: String) = Regex("""\\(.)""").replace(pattern) { it.groupValues[1] }

        /** Reads a line. Whatever has no simpler name stays a pattern, so nothing is ever shown as something else. */
        fun of(line: String): FilterRule {
            val include = line.startsWith("+")
            val pattern = line.drop(2).trim()
            fun rule(kind: Kind, text: String) = FilterRule(include, kind, unescape(text))
            return sequenceOf(
                rule(Kind.Everything, ""),
                rule(Kind.Ending, pattern.removePrefix("*.").trim('{', '}').split(',').map { it.lowercase() }.distinct().joinToString(", ")),
                rule(Kind.Folder, pattern.removeSuffix("/**")),
                rule(Kind.Contains, pattern.removePrefix("*").removeSuffix("*")),
                rule(Kind.Start, pattern.removeSuffix("*")),
                rule(Kind.Name, pattern),
            ).firstOrNull { it.pattern == pattern } ?: FilterRule(include, Kind.Pattern, pattern)
        }

        private const val REST = "- *"

        /** Puts a new rule where it does what is meant: the first line that fits decides. */
        fun add(filters: String, wish: Wish, kind: Kind, text: String): String {
            val new = FilterRule(include = wish != Wish.Skip, kind, text).line ?: return filters
            val lines = filters.lines().filter { it.isNotBlank() && it.trim() != new }.toMutableList()
            when (wish) {
                Wish.Always -> lines.add(0, new)
                // Before what is taken, or a file that is taken anyway would never get to it.
                Wish.Skip -> {
                    val last = lines.indexOfLast { it.startsWith("-") && it.trim() != REST }
                    lines.add(if (last >= 0) last + 1 else if (REST in lines) 0 else lines.size, new)
                }
                Wish.Only -> {
                    if (REST !in lines) lines.add(REST)
                    lines.add(lines.indexOf(REST), new)
                }
            }
            return lines.joinToString("\n")
        }
    }
}
