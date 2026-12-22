package io.github.chandrilan.syncline.ui

import androidx.navigation3.runtime.NavKey

/** Moves through the app. The lowest entry of the [stack] is always the page with the tabs. */
class Navigator(private val stack: MutableList<NavKey>) {
    val main: Screen.Main get() = stack.first() as? Screen.Main ?: Screen.Main()
    val details: List<NavKey> get() = stack.drop(1)

    fun open(screen: Screen) {
        if (stack.last() != screen) stack.add(screen)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    /** The next page takes the place of this one. */
    fun replace(screen: Screen) {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        open(screen)
    }

    /** Back to the tabs, with [screens] on top. */
    fun home(tab: Screen.Main = main, vararg screens: Screen) {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        stack[0] = tab
        stack.addAll(screens)
    }

    /** For a folder that was deleted or similar: leaves every page about it. */
    fun closeAll() = home()
}
