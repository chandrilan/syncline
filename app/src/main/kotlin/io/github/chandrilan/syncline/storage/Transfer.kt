package io.github.chandrilan.syncline.storage

import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.engine.storage.ConfigCipher
import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.engine.storage.RcloneConfig
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.sync.SyncScheduler
import java.security.GeneralSecurityException

/** Moves the setup out of the app and back in. */
class Transfer(
    private val store: ConfigStore, private val database: SyncDatabase, private val scheduler: SyncScheduler, private val providers: suspend () -> List<Provider>,
) {
    sealed interface Result {
        /** @property skipped storages that the app does not support yet */
        data class Done(val storages: Int, val tasks: Int, val skipped: List<String> = emptyList()) : Result
        data object NeedsPassword : Result
        data object WrongPassword : Result
        data object Unknown : Result
    }

    private suspend fun drafts(): List<Export.Task> {
        val schedules = database.schedules().all().groupBy { it.taskId }
        return database.tasks().all().map { Export.Task(it.id, TaskDraft.of(Folder(it, schedules[it.id].orEmpty(), FolderStatus.New))) }
    }

    suspend fun export(password: String): ByteArray {
        // From now on another phone may use the same logins. Removing a storage here must not lock it out.
        store.update { config -> RcloneConfig(config.storages.map(Storage::shared)) }
        return Export(storages = store.text(), tasks = drafts()).encrypt(password)
    }

    /** Reads an export of the app or an rclone.conf. */
    suspend fun import(bytes: ByteArray, password: String?): Result {
        if (Export.isExport(bytes)) {
            if (password == null) return Result.NeedsPassword
            val export = try {
                Export.decrypt(bytes, password)
            } catch (_: GeneralSecurityException) {
                return Result.WrongPassword
            }
            return add(export)
        }
        val text = bytes.toString(Charsets.UTF_8)
        val plain = when {
            !ConfigCipher.isEncrypted(text) -> text
            password == null -> return Result.NeedsPassword
            else -> try {
                ConfigCipher.decrypt(text, password)
            } catch (_: GeneralSecurityException) {
                return Result.WrongPassword
            }
        }
        val config = RcloneConfig.parse(plain)
        if (config.storages.none { it.type.isNotEmpty() }) return Result.Unknown
        return add(Export(storages = config.format(), tasks = emptyList()))
    }

    /** New tasks are paused: the old phone may still sync the same folders, and the user should have a look first. */
    private suspend fun add(export: Export): Result.Done {
        val before = store.config.value.storages.size
        val all = RcloneConfig.parse(export.storages)
        val good = Provider.accept(all, providers())
        val plan = export.copy(storages = good.format()).into(store.config.value, drafts().map { it.draft })
        store.update { plan.storages }
        val ids = plan.tasks.associate { task ->
            val id = scheduler.add(task.draft.copy(followUp = null).toTask().copy(paused = true), task.draft.keepBackups)
            task.draft.toSchedule(id)?.let { scheduler.save(it) }
            task.id to id
        }
        for (task in plan.tasks) {
            val next = task.draft.followUp?.let(ids::get) ?: continue
            database.tasks().get(ids.getValue(task.id))?.let { database.tasks().update(it.copy(followUp = next)) }
        }
        return Result.Done(plan.storages.storages.size - before, plan.tasks.size, all.storages.filter { good[it.name] == null }.map { it.name })
    }
}
