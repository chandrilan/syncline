package io.github.chandrilan.syncline.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.ui.theme.LocalRock

/** Longer lines are hard to read, on tablets the content stays in the middle. */
val ContentWidth: Dp = 600.dp

/**
 * A page below the start page: a colored head with the most important thing, then the rest.
 *
 * @param onBack null if there is nothing to go back to
 * @param turn whether the user has to do something here
 * @param head goes below the title, in the head
 * @param items the rest, as items of a list
 */
@Composable
fun Page(
    title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, headModifier: Modifier = Modifier, subtitle: String? = null, turn: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}, head: (@Composable ColumnScope.() -> Unit)? = null, items: LazyListScope.() -> Unit,
) {
    val rock = LocalRock.current
    val bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()
    LazyColumn(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentPadding = PaddingValues(bottom = bottom + 32.dp)) {
        item(key = "head") {
            CompositionLocalProvider(LocalContentColor provides if (turn) rock.onTurn else rock.onLayer) {
                Column(
                    headModifier.fillMaxWidth().background(if (turn) rock.turn else rock.layers[0], RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (onBack != null) BackButton(onBack, stringResource(R.string.back))
                        Spacer(Modifier.weight(1f))
                        actions()
                    }
                    Column(Modifier.widthIn(max = ContentWidth).fillMaxWidth()) {
                        Text(title, Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                        if (subtitle != null) Text(subtitle, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge)
                        head?.invoke(this)
                    }
                }
            }
        }
        items()
    }
}

/** The margins of everything on a page. For a list with many short rows, where [part] would leave too much room. */
@Composable
fun Modifier.inPage(): Modifier = fillMaxWidth().wrapContentWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    .padding(horizontal = 20.dp).widthIn(max = ContentWidth).fillMaxWidth()

/** An item of a [Page] or another list, with the usual margins. */
fun LazyListScope.part(key: Any? = null, content: @Composable ColumnScope.() -> Unit) = item(key) {
    Column(Modifier.inPage().padding(top = 12.dp), Arrangement.spacedBy(8.dp), content = content)
}

/** A page without a colored head, for forms and the tabs. */
@Composable
fun PlainPage(title: String, modifier: Modifier = Modifier, bar: (@Composable RowScope.() -> Unit)? = null, bottomSpace: Dp = 32.dp, items: LazyListScope.() -> Unit) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    LazyColumn(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(top = insets.calculateTopPadding() + 6.dp, bottom = insets.calculateBottomPadding() + bottomSpace),
    ) {
        part("title") {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                if (bar != null) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, content = bar)
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            }
        }
        items()
    }
}
