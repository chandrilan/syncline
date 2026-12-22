package io.github.chandrilan.syncline.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.annotation.ColorRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/** Whether the interface is dark. */
enum class Brightness { System, Light, Dark }

/**
 * The colors that Material does not know: the layers of rock and the one color that says "it is your turn".
 * That color is used for nothing else.
 */
@Immutable
data class RockColors(
    val sky: Color,
    val onSky: Color,
    val layers: List<Color>,
    val onLayer: Color,
    val turn: Color,
    val onTurn: Color,
)

val LocalRock = staticCompositionLocalOf { staticRock(dark = false) }

/** Whether things may move. Off if the user or Android's "remove animations" says so. */
val LocalMotion = staticCompositionLocalOf { true }

/** The blue of the icon, for whoever does not want the colors of the wallpaper. */
private val Ink = Color(0xFF0E2238)
private val Light = lightColorScheme(
    primary = Color(0xFF1F4D7A), onPrimary = Color.White, primaryContainer = Color(0xFF8FC6FF), onPrimaryContainer = Ink,
    secondary = Color(0xFF3F5F80), onSecondary = Color.White, secondaryContainer = Color(0xFFDCECFD), onSecondaryContainer = Ink,
    background = Color(0xFFF4F9FF), onBackground = Ink, surface = Color(0xFFF4F9FF), onSurface = Ink,
    surfaceVariant = Color(0xFFDCECFD), onSurfaceVariant = Color(0xFF4A5D72),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFE9F3FE),
    surfaceContainerHigh = Color(0xFFE2EFFD), surfaceContainerHighest = Color(0xFFDCECFD),
    outline = Color(0xFF6F8296), outlineVariant = Color(0xFFD3E2F0), inverseSurface = Ink, inverseOnSurface = Color(0xFFEAF4FF),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8FC6FF), onPrimary = Ink, primaryContainer = Color(0xFF1F4D7A), onPrimaryContainer = Color(0xFFEAF4FF),
    secondary = Color(0xFFA9C1D8), onSecondary = Ink, secondaryContainer = Color(0xFF1D3B59), onSecondaryContainer = Color(0xFFEAF4FF),
    background = Color(0xFF0A1929), onBackground = Color(0xFFEAF4FF), surface = Color(0xFF0A1929), onSurface = Color(0xFFEAF4FF),
    surfaceVariant = Color(0xFF1D3B59), onSurfaceVariant = Color(0xFFA9C1D8),
    surfaceContainerLowest = Color(0xFF14293F), surfaceContainerLow = Color(0xFF14293F), surfaceContainer = Color(0xFF172E46),
    surfaceContainerHigh = Color(0xFF1A344F), surfaceContainerHighest = Color(0xFF1D3B59),
    outline = Color(0xFF7F97AE), outlineVariant = Color(0xFF2B4A68), inverseSurface = Color(0xFFEAF4FF), inverseOnSurface = Ink,
)

fun rockColors(context: Context, dark: Boolean, systemColors: Boolean): RockColors = if (systemColors) systemRock(context, dark) else staticRock(dark)

private fun staticRock(dark: Boolean) =
    if (dark) rock(sky = Color(0xFF0A1929), layers = listOf(0xFF1F4D7A, 0xFF183D63, 0xFF265A8D, 0xFF1B466F).map(::Color), onLayer = Color(0xFFEAF4FF))
    else rock(sky = Color(0xFFD5E9FF), layers = listOf(0xFF8FC6FF, 0xFF6EAEEF, 0xFFA6D2FF, 0xFF7EBAF7).map(::Color), onLayer = Ink)

private fun rock(sky: Color, layers: List<Color>, onLayer: Color): RockColors {
    // On a warm wallpaper orange would drown among the layers.
    val warm = isWarm(layers[1])
    return RockColors(
        sky = sky, onSky = onLayer, layers = layers, onLayer = onLayer,
        turn = if (warm) Color(0xFFFF7F86) else Color(0xFFFFB347), onTurn = Ink,
    )
}

/** Red to yellow, where [RockColors.turn] would not stand out. Grays never are. */
internal fun isWarm(color: Color): Boolean {
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(color.toArgb(), it) }
    return hsv[1] > 0.12f && hsv[0] in 14f..58f
}

/** Android's own tones of the wallpaper, so the layers fit every other app. */
private fun systemRock(context: Context, dark: Boolean): RockColors {
    fun tone(@ColorRes id: Int) = Color(context.getColor(id))
    return if (dark) {
        val (light, middle, deep) = listOf(android.R.color.system_accent1_600, android.R.color.system_accent1_700, android.R.color.system_accent1_800).map(::tone)
        rock(
            sky = tone(android.R.color.system_neutral1_900),
            layers = listOf(middle, lerp(middle, deep, .55f), lerp(middle, light, .4f), lerp(middle, deep, .25f)),
            onLayer = tone(android.R.color.system_accent1_50),
        )
    } else {
        val (light, middle, deep) = listOf(android.R.color.system_accent1_100, android.R.color.system_accent1_200, android.R.color.system_accent1_300).map(::tone)
        rock(
            sky = lerp(tone(android.R.color.system_accent1_50), light, .35f),
            layers = listOf(middle, lerp(middle, deep, .7f), lerp(middle, light, .45f), lerp(middle, deep, .35f)),
            onLayer = tone(android.R.color.system_accent1_900),
        )
    }
}

private val Corners = Shapes(
    small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(22.dp), large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(36.dp),
)

/**
 * @param systemColors take the colors from the wallpaper, as Android offers them
 * @param still keep everything in place, on top of what Android's own setting says
 */
@Composable
fun SynclineTheme(brightness: Brightness = Brightness.System, systemColors: Boolean = true, still: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (brightness) {
        Brightness.System -> isSystemInDarkTheme()
        Brightness.Light -> false
        Brightness.Dark -> true
    }
    val context = LocalContext.current
    val scheme: ColorScheme = when {
        // Android's darkest tone would make cards look like holes.
        systemColors && dark -> dynamicDarkColorScheme(context).run { copy(surfaceContainerLowest = surfaceContainer) }
        systemColors -> dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    val rock = remember(scheme, dark, systemColors) { rockColors(context, dark, systemColors) }
    val androidMoves = remember(context) { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    val window = LocalActivity.current?.window
    SideEffect {
        // The icons of the status bar follow the app, which may be dark while the phone is light.
        if (window != null) WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalRock provides rock, LocalMotion provides (androidMoves && !still)) {
        MaterialTheme(colorScheme = scheme, typography = SynclineTypography, shapes = Corners) {
            // Text that lies on no card would be black, in the dark as well.
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
        }
    }
}
