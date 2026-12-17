package io.github.chandrilan.syncline.items

/**
 * How a bidirectional sync (rclone bisync) is run.
 */
enum class BisyncMode(val key: String) {
    /** The normal run. It resyncs on its own only when there is no usable baseline yet. */
    NORMAL("normal"),

    /** Shows what would change and changes nothing, not even the stored baseline. */
    DRY_RUN("dry-run"),

    /** Forgets the stored baseline and merges both sides. Nothing is deleted. */
    RESET("reset"),

    /** A normal run that ignores the deletion limit. */
    FORCE("force");

    companion object {
        fun fromKey(key: String?): BisyncMode = values().firstOrNull { it.key == key } ?: NORMAL
    }
}
