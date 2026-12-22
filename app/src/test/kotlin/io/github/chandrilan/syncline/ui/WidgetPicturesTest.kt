package io.github.chandrilan.syncline.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.outside.Widget
import io.github.chandrilan.syncline.ui.theme.rockColors
import org.junit.Test

/** The rock behind the text of the widget. */
class WidgetPicturesTest : Pictures() {
    @Test fun widget() = picture("widget") {
        val context = LocalContext.current
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) {
            for (folders in listOf(Examples.safe, listOf(Examples.conflict, Examples.camera, Examples.notes), listOf(Examples.camera))) {
                Image(Widget.rock(folders, rockColors(context, dark = false, systemColors = false), 330, 150).asImageBitmap(), null)
            }
        }
    }
}
