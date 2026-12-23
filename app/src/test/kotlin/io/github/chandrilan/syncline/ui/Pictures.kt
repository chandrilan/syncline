package io.github.chandrilan.syncline.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityViewCheckResult
import com.google.android.apps.common.testing.accessibility.framework.checks.TextContrastCheck
import com.google.android.apps.common.testing.accessibility.framework.uielement.ViewHierarchyElement
import io.github.chandrilan.syncline.ui.parts.LocalNow
import io.github.chandrilan.syncline.ui.theme.Brightness
import io.github.chandrilan.syncline.ui.theme.SynclineTheme
import org.hamcrest.Description
import org.hamcrest.TypeSafeMatcher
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

    @OptIn(ExperimentalRoborazziApi::class)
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
        // Google's own checks: names for screen readers, size of what can be touched, contrast.
        compose.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(RoborazziATFAccessibilityChecker(AccessibilityCheckPreset.LATEST, WrongContrast), RoborazziATFAccessibilityChecker.CheckLevel.Warning), RoborazziOptions(),
        )
    }
}

/** Where the check of the contrast is wrong, and nothing else. */
private object WrongContrast : TypeSafeMatcher<AccessibilityViewCheckResult>() {
    override fun describeTo(description: Description) = Unit

    override fun matchesSafely(result: AccessibilityViewCheckResult): Boolean {
        if (result.accessibilityHierarchyCheck != TextContrastCheck::class.java) return false
        val element: ViewHierarchyElement = result.element ?: return false
        val data = result.metadata ?: return false
        // What cannot be used may be pale, says WCAG 1.4.3.
        val disabled = isDisabled(element)
        // At the end of the picture only the upper edge of the letters is left.
        val cut = data.getBoolean(TextContrastCheck.KEY_IS_AGAINST_SCROLLABLE_EDGE, false)
        // In a text field it measures the frame, which needs 3:1 like every drawing.
        val frame = element.className == "android.widget.EditText" && data.getDouble(TextContrastCheck.KEY_CONTRAST_RATIO, 0.0) >= 3
        return disabled || cut || frame
    }

    private fun isDisabled(element: ViewHierarchyElement?): Boolean = element != null && (!element.isEnabled || isDisabled(element.parentView))
}

data class Look(val dark: Boolean = false, val systemColors: Boolean = false, val language: String = "de", val fontScale: Float = 1f, val size: String? = null)

const val PHONE = "w390dp-h844dp-420dpi"
