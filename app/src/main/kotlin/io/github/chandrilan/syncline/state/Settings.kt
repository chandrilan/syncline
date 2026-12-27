package io.github.chandrilan.syncline.state

import android.content.Context
import androidx.core.content.edit
import io.github.chandrilan.syncline.ui.theme.Brightness
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Settings(
    val brightness: Brightness = Brightness.System,
    val systemColors: Boolean = true,
    val still: Boolean = false,
    val vibrate: Boolean = true,
    val tellSuccess: Boolean = true,
    /** Whether the first start is done. */
    val welcomed: Boolean = false,
)

/** What the user chose for the app as a whole. Everything about a folder is in the database. */
class SettingsStore(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        Settings().let { d ->
            Settings(
                brightness = Brightness.entries.firstOrNull { it.name == store.getString("brightness", null) } ?: d.brightness,
                systemColors = store.getBoolean("systemColors", d.systemColors),
                still = store.getBoolean("still", d.still),
                vibrate = store.getBoolean("vibrate", d.vibrate),
                tellSuccess = store.getBoolean("tellSuccess", d.tellSuccess),
                welcomed = store.getBoolean("welcomed", d.welcomed),
            )
        },
    )
    val settings: StateFlow<Settings> get() = state

    /** The backup folder of a storage, or null before anybody decided, see `BackupPlaces`. */
    fun backupPlace(remote: String): String? = store.getString("backup:$remote", null)

    fun setBackupPlace(remote: String, place: String?) {
        store.edit { putString("backup:$remote", place) }
        changes.value++
    }

    /** Backup folders of a storage whose content still has to move to the current one. */
    fun moves(remote: String): Set<String> = store.getStringSet("moves:$remote", null)?.toSet().orEmpty()

    fun setMoves(remote: String, places: Set<String>) = store.edit { putStringSet("moves:$remote", places) }

    /** Counts changes of the backup folders, for whoever shows them. */
    val places: StateFlow<Int> get() = changes
    private val changes = MutableStateFlow(0)

    fun update(change: (Settings) -> Settings) {
        val new = change(state.value)
        state.value = new
        store.edit {
            putString("brightness", new.brightness.name)
            putBoolean("systemColors", new.systemColors)
            putBoolean("still", new.still)
            putBoolean("vibrate", new.vibrate)
            putBoolean("tellSuccess", new.tellSuccess)
            putBoolean("welcomed", new.welcomed)
        }
    }
}
