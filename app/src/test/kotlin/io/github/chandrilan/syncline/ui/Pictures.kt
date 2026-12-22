package io.github.chandrilan.syncline.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.chandrilan.syncline.ui.parts.LocalNow
import io.github.chandrilan.syncline.ui.theme.Brightness
import io.github.chandrilan.syncline.ui.theme.SynclineTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

/** The same moment for every picture. */
const val NOW = 1_797_928_080_000L

/**
 * Draws screens on the computer and compares them with the pictures in app/src/test/pictures.
 * New ones: `./gradlew :app:recordRoborazziDebug`
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = PHONE)
abstract class Pictures {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** @param look see [Look] */
    fun picture(name: String, look: Look = Look(), content: @Composable () -> Unit) {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        RuntimeEnvironment.setQualifiers("+" + look.language + (if (look.size == null) "" else "-" + look.size))
        RuntimeEnvironment.setFontScale(look.fontScale)
        compose.activityRule.scenario.recreate()
        compose.setContent {
            CompositionLocalProvider(LocalNow provides { NOW }) {
                // Without movement every picture is the same each time.
                SynclineTheme(if (look.dark) Brightness.Dark else Brightness.Light, systemColors = look.systemColors, still = true, content = content)
            }
        }
        compose.onRoot().captureRoboImage(
            "src/test/pictures/$name.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = .005f), recordOptions = RoborazziOptions.RecordOptions(resizeScale = .5)),
        )
    }
}

data class Look(val dark: Boolean = false, val systemColors: Boolean = false, val language: String = "de", val fontScale: Float = 1f, val size: String? = null)

const val PHONE = "w390dp-h844dp-420dpi"
