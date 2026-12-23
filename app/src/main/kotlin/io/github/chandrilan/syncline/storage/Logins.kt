package io.github.chandrilan.syncline.storage

import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.storage.NextcloudLogin
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.state.StorageForm
import io.github.chandrilan.syncline.sync.asReason
import io.github.chandrilan.syncline.ui.storage.Connecting
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The login that is going on. Lives longer than the screen, because the browser is in front of it for a while. */
class Logins(
    private val scope: CoroutineScope, private val store: ConfigStore, private val connector: Connector, private val login: NextcloudLogin,
    /** What a Nextcloud is called, by its server. */
    private val title: (host: String?) -> String,
) {
    private val current = MutableStateFlow<Connecting>(Connecting.Idle)
    val state: StateFlow<Connecting> get() = current
    private var job: Job? = null
    private var page: String? = null

    /** Whether the user sees the app. While the browser covers it, Android may take its network away. */
    val visible = MutableStateFlow(true)

    fun reset() {
        job?.cancel()
        page = null
        current.value = Connecting.Idle
    }

    /** Shows at once that something happens, while Android looks up the server. */
    fun search() {
        if (current.value == Connecting.Browser) return
        reset()
        current.value = Connecting.Searching
    }

    /**
     * @param open opens an address in the browser, or returns false if there is none
     * @param replaces the storage that gets a new login
     */
    fun nextcloud(address: String, replaces: String?, open: (String) -> Boolean) {
        // The user came back without having agreed.
        page?.takeIf { current.value == Connecting.Browser }?.let { open(it); return }
        search()
        job = scope.launch {
            val started = try {
                login.start(address)
            } catch (_: IOException) {
                // An attempt that was given up must not speak for the next one.
                ensureActive()
                current.value = Connecting.NoNextcloud
                return@launch
            }
            page = started.page
            current.value = Connecting.Browser
            if (!open(started.page)) {
                current.value = Connecting.NoBrowser
                return@launch
            }
            val fresh = try {
                NextcloudLogin.storage("new", login.await(started) { visible.first { it } })
            } catch (_: IOException) {
                current.value = Connecting.NoNextcloud
                return@launch
            } catch (_: IllegalArgumentException) {
                // Names that no Nextcloud has, such as one with a line break.
                current.value = Connecting.NoNextcloud
                return@launch
            }
            store(fresh, replaces, title(StorageForm.host(fresh.options)))
        }
    }

    fun form(storage: Storage, replaces: String?) {
        search()
        job = scope.launch { store(storage, replaces, StorageForm.host(storage.options)) }
    }

    /** @param title for a new storage. One that is replaced keeps its name and title. */
    private suspend fun store(login: Storage, replaces: String?, title: String?) {
        current.value = Connecting.Testing
        val old = replaces?.let { store.config.value[it] }
        val wish = title ?: login.type
        val storage = login.copy(name = old?.name ?: store.config.value.freeName(wish)).titled(old?.title ?: wish)
        val problem = connector.connect(storage, StorageForm::isSameAccount)
        current.value = when (problem) {
            null -> Connecting.Done(storage.name)
            else -> Connecting.Failed(problem.asReason(), (problem as? Problem.Other)?.message?.ifBlank { null })
        }
    }
}
