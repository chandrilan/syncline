package io.github.chandrilan.syncline.ui.parts

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The symbols of the app, drawn with one round line like the icon. */
object Icons {
    val Up = icon("M12 19V5M6 11l6-6 6 6")
    val Down = icon("M12 5v14M6 13l6 6 6-6")
    val Both = icon("M8 19V5M4 9l4-4 4 4M16 5v14M12 15l4 4 4-4")
    val Back = icon("M19 12H5M11 6l-6 6 6 6", mirrored = true)
    val Settings = icon("M4 7h10M18 7h2M4 17h2M10 17h10M16 4.5v5M8 14.5v5")
    val Rock = icon("M3 7q9 9 18 0M3 13q9 9 18 0")
    val Clock = icon("M12 7v5l3 2M12 3a9 9 0 1 0 0.01 0")
    val Cloud = icon("M7 18h10a4 4 0 0 0 0.5 -8A6 6 0 0 0 6 10.5A3.8 3.8 0 0 0 7 18z")
    val Plus = icon("M12 5v14M5 12h14")
    val Check = icon("M5 12.5l4.5 4.5L19 7.5")
    val Alert = icon("M12 7v6M12 17v0.01M12 3a9 9 0 1 0 0.01 0")
    val Expand = icon("M6 9l6 6 6-6")
    val Next = icon("M9 6l6 6-6 6", mirrored = true)
    val Play = icon("M8 5l11 7-11 7z")
    val Stop = icon("M7 7h10v10H7z")
    val Pause = icon("M9 6v12M15 6v12")
    val Eye = icon("M3 12q9-11 18 0q-9 11-18 0M12 10.5a1.5 1.5 0 1 0 0.01 0")
    val Shield = icon("M12 3l8 3v6q0 6-8 9q-8-3-8-9V6z")
    val Phone = icon("M8.5 3h7a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-7a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2zM11.5 17.8h1")
    val Close = icon("M7 7l10 10M17 7L7 17")
    val Drive = icon("M4 14h16v5H4zM6 14l2-9h8l2 9M16 16.5v0.01")
    val Folder = icon("M3 7q0-2 2-2h4l2 2h8q2 0 2 2v8q0 2-2 2H5q-2 0-2-2z")
    val Edit = icon("M5 19l1-4L16 5l3 3L9 18z")
    val Bell = icon("M6 16V11a6 6 0 0 1 12 0v5l2 2H4zM10 21h4")
    val Bolt = icon("M13 3L6 13h5l-1 8 7-11h-5z")
    val Document = icon("M6 3h8l4 4v14H6zM9 12h6M9 16h6")
    val Delete = icon("M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13")

    private fun icon(path: String, mirrored: Boolean = false): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = mirrored)
            .addPath(
                pathData = addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            ).build()
}
