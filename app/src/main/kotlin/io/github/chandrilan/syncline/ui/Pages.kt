package io.github.chandrilan.syncline.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.Reliability
import io.github.chandrilan.syncline.ui.folder.DeleteScreen
import io.github.chandrilan.syncline.ui.folder.Details
import io.github.chandrilan.syncline.ui.history.HistoryScreen
import io.github.chandrilan.syncline.ui.home.HomeScreen
import io.github.chandrilan.syncline.ui.more.Permission
import io.github.chandrilan.syncline.ui.more.WelcomeScreen
import io.github.chandrilan.syncline.ui.storage.StoragesScreen
import io.github.chandrilan.syncline.ui.theme.LocalMotion
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Connects the screens with the app. The pages themselves are extensions of this, one file for each area. */
internal class Pages(
    internal val app: SynclineApp, internal val context: Context, internal val actions: AppActions, internal val go: Navigator, internal val folders: List<Folder>,
    internal val allowed: Set<Permission>, internal val online: Boolean, internal val allow: (Permission) -> Unit,
) {
    internal fun folder(id: Long) = folders.firstOrNull { it.task.id == id }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    fun Stack(stack: List<NavKey>, sharing: SharedTransitionScope?) {
        val moves = LocalMotion.current
        val still: ContentTransform = EnterTransition.None togetherWith ExitTransition.None
        fun into(): ContentTransform = if (!moves) still else (fadeIn(SOFT) + slideInHorizontally(SLIDE) { it / 8 }) togetherWith (fadeOut(SOFT) + slideOutHorizontally(SLIDE) { -it / 12 })
        fun out(): ContentTransform = if (!moves) still else (fadeIn(SOFT) + slideInHorizontally(SLIDE) { -it / 12 }) togetherWith (fadeOut(SOFT) + slideOutHorizontally(SLIDE) { it / 8 })
        NavDisplay(
            backStack = stack, onBack = { go.back() },
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            transitionSpec = { into() }, popTransitionSpec = { out() },
            predictivePopTransitionSpec = { _: Int -> out() },
            entryProvider = entryProvider {
                entry<Screen.Main>(clazzContentKey = { "main" }) { Tabs(sharing) }
                entry<Screen.Folder> { FolderPage(it.id, sharing) }
                entry<Screen.Edit> { EditPage(it.id) }
                entry<Screen.Delete> { key ->
                    folder(key.id)?.let { DeleteScreen(it, onKeep = go::back) { actions.delete(key.id); go.closeAll() } } ?: Gone()
                }
                entry<Screen.Details> { DetailsPage(it) }
                entry<Screen.Run> { RunPage(it.id) }
                entry<Screen.Preview> { PreviewPage(it) }
                entry<Screen.Conflict> { ConflictPage(it.task) }
                entry<Screen.NewSync> { WizardPage() }
                entry<Screen.Providers> { ProvidersPage() }
                entry<Screen.Connect> { ConnectPage(it) }
                entry<Screen.Storage> { StorageDetails(it.name) }
                entry<Screen.Settings> { SettingsPage() }
                entry<Screen.About> { AboutPage() }
                entry<Screen.SelfTest> { SelfTestPage() }
                entry<Screen.Reliability> { ReliabilityPage() }
                entry<Screen.Report> { ReportPage(it.task) }
                entry<Screen.Welcome> {
                    val leave = { app.settings.update { it.copy(welcomed = true) } }
                    WelcomeScreen(allowed, allow, onLater = { leave(); go.home(Screen.Main()) }) {
                        leave()
                        go.home(Screen.Main(Tab.Storages), Screen.Connect(thenNew = true))
                    }
                }
            },
        )
    }

    /** What the page was about does not exist any more. */
    @Composable
    internal fun Gone() = LaunchedEffect(Unit) { go.closeAll() }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    internal fun Modifier.shared(sharing: SharedTransitionScope?, id: Long): Modifier {
        if (sharing == null || !LocalMotion.current) return this
        val scope = LocalNavAnimatedContentScope.current
        return with(sharing) { this@shared.sharedBounds(rememberSharedContentState("folder $id"), scope) }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    fun Tabs(sharing: SharedTransitionScope?) {
        val config by app.storages.config.collectAsStateWithLifecycle()
        val main = go.main
        val scope = rememberCoroutineScope()
        BackHandler(enabled = main.tab != Tab.Folders && go.details.isEmpty()) { go.home(Screen.Main()) }
        MainScreen(main.tab, { go.home(Screen.Main(it)) }, ::startNew) { bottom ->
            when (main.tab) {
                Tab.Folders -> HomeScreen(
                    folders, { go.home(main, Screen.Folder(it.task.id)) }, { go.home(main, Screen.Settings) }, bottomSpace = bottom, layerModifier = { Modifier.shared(sharing, it.task.id) },
                    onAction = { folder, action ->
                        // On a tablet another folder may be open.
                        if (go.details.isNotEmpty()) go.home(main)
                        scope.launch { act(folder.task.id, action) }
                    },
                )
                Tab.History -> {
                    val runs by remember { app.database.runs().observeHistory(HISTORY) }.collectAsStateWithLifecycle(emptyList())
                    val leftOut by remember { app.database.runs().observeLeftOut() }.collectAsStateWithLifecycle(emptyList())
                    HistoryScreen(runs, folders.map { it.task }, main.history, { go.home(main.copy(history = it)) }, bottom, leftOut.toSet()) { go.open(Screen.Run(it.id)) }
                }
                Tab.Storages -> {
                    val free by produceState(emptyMap(), config) {
                        for (storage in config.storages) freeSpace(storage.name)?.let { value = value + (storage.name to it) }
                    }
                    var importing by rememberSaveable { mutableStateOf(false) }
                    StoragesScreen(
                        config.storages, folders.map { it.task }, free, { go.open(Screen.Storage(it.name)) }, { go.open(Screen.Connect(it)) }, { go.open(Screen.Providers) },
                        { importing = true }, bottom,
                    )
                    if (importing) Import { importing = false }
                }
            }
        }
    }

    private suspend fun freeSpace(name: String): Long? = ((app.remotes.space(name) as? Storages.Answer.Ok)?.value?.free)?.takeIf { it >= 0 }

    private fun startNew() {
        // The first thing a sync needs is somewhere to go.
        if (app.storages.config.value.storages.isEmpty()) go.home(Screen.Main(Tab.Storages), Screen.Connect(thenNew = true)) else go.open(Screen.NewSync)
    }

    private companion object {
        const val HISTORY = 500
        val SOFT = spring<Float>(stiffness = Spring.StiffnessMediumLow)
        val SLIDE = spring<IntOffset>(dampingRatio = .85f, stiffness = Spring.StiffnessMediumLow)
    }
}
