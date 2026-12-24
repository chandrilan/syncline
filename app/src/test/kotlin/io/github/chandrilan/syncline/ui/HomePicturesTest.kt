package io.github.chandrilan.syncline.ui

import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.ui.home.HomeScreen
import org.junit.Test

class HomePicturesTest : Pictures() {
    private fun home(name: String, folders: List<Folder>, look: Look = Look()) = picture("home-$name", look) { HomeScreen(folders, {}, {}) }

    @Test fun safe() = home("safe", Examples.safe)
    @Test fun dark() = home("dark", Examples.safe, Look(dark = true))
    @Test fun systemColors() = home("system-colors", Examples.safe, Look(systemColors = true))
    @Test fun running() = home("running", listOf(Examples.running, Examples.documents, Examples.runningBothWays))
    @Test fun runningDark() = home("running-dark", listOf(Examples.running, Examples.music), Look(dark = true, systemColors = true))
    @Test fun conflict() = home("conflict", listOf(Examples.camera, Examples.conflict, Examples.notes, Examples.music))
    @Test fun many() = home("many", Examples.many)
    @Test fun empty() = home("empty", emptyList())
    @Test fun runningLargeType() = home("running-large-type", listOf(Examples.running, Examples.documents), Look(fontScale = 2f))
    /** The head scrolls along, so that something is left for the folders. */
    @Test fun landscape() = home("landscape", Examples.safe, Look(size = "w700dp-h360dp-land"))
    @Test fun largeType() = home("large-type", Examples.safe, Look(fontScale = 1.8f, language = "en"))
}
