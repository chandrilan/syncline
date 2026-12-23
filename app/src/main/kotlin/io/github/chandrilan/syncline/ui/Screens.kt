package io.github.chandrilan.syncline.ui

import androidx.navigation3.runtime.NavKey
import io.github.chandrilan.syncline.engine.Conflicts
import io.github.chandrilan.syncline.state.TaskDraft
import kotlinx.serialization.Serializable

/** Every place in the app. Stored as text, so Android can close the app and bring it back. */
@Serializable
sealed interface Screen : NavKey {
    /** One of the pages with the bar at the bottom. */
    @Serializable data class Main(val tab: Tab = Tab.Folders, val history: Long? = null) : Screen
    @Serializable data class Folder(val id: Long) : Screen
    @Serializable data class Edit(val id: Long) : Screen
    @Serializable data class Delete(val id: Long) : Screen
    @Serializable data class Details(val id: Long, val run: Long? = null) : Screen
    @Serializable data class Run(val id: Long) : Screen
    @Serializable data class Preview(val task: Long, val run: Long) : Screen
    @Serializable data class Conflict(val task: Long) : Screen
    @Serializable data object NewSync : Screen
    @Serializable data object Providers : Screen

    /**
     * @property type of rclone, or null for a Nextcloud
     * @property replaces the storage that gets a new login
     * @property thenNew go on with a new sync
     */
    @Serializable data class Connect(val type: String? = null, val replaces: String? = null, val thenNew: Boolean = false) : Screen
    @Serializable data class Storage(val name: String) : Screen
    @Serializable data object Settings : Screen
    @Serializable data object About : Screen
    @Serializable data object SelfTest : Screen
    @Serializable data object Reliability : Screen
    @Serializable data class Report(val task: Long? = null) : Screen
    @Serializable data object Welcome : Screen
}

@Serializable
enum class Tab { Folders, History, Storages }

/** What the interface can ask the app to do. Does nothing by default, which is all that pictures need. */
interface Actions {
    fun sync(task: Long) {}
    fun stop(task: Long) {}
    fun setPaused(task: Long, paused: Boolean) {}

    /** Starts a preview and returns the id of its run. */
    suspend fun preview(task: Long): Long = 0

    /** The user agrees to a preview. Starts the sync. */
    fun approve(preview: Long) {}

    /** Lets the next run delete what [run] wanted to, and starts it. */
    fun allowDeletes(run: Long) {}

    /** Merges both sides again, right away. */
    fun bringBack(task: Long) {}

    /** The same, but the user wants to see it first. Returns the id of the preview. */
    suspend fun mergeAgain(task: Long): Long = 0

    /** @param keep null keeps all versions */
    fun solve(task: Long, path: String, keep: Conflicts.Version?) {}
    fun open(version: Conflicts.Version) {}

    /** Stores a new task that waits for its preview. Returns its id. */
    suspend fun create(draft: TaskDraft): Long = 0

    /**
     * The user agrees to the preview of a new task.
     *
     * @param allowDeletes the preview was refused because of its deletions, and the user wants them
     */
    fun begin(task: Long, preview: Long, draft: TaskDraft, allowDeletes: Boolean = false) {}

    /** Stores a changed task. Returns the id of a new preview if the old one does not hold any more. */
    suspend fun save(task: Long, draft: TaskDraft): Long? = null
    fun delete(task: Long) {}
}
