package io.github.chandrilan.syncline

import android.os.StrictMode
import android.os.strictmode.Violation
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ConcurrentLinkedQueue

@RunWith(AndroidJUnit4::class)
class StartTest {
    /** Also what Android's StrictMode calls wrong: waiting for files or the network on the main thread, leaks, hidden interfaces. */
    @Test
    fun appStartsAndKeepsTheRules() {
        val found = ConcurrentLinkedQueue<Violation>()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyListener(Runnable::run, found::add).build())
        }
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder().detectActivityLeaks().detectLeakedClosableObjects().detectFileUriExposure().detectContentUriWithoutPermission()
                .detectNonSdkApiUsage().penaltyListener(Runnable::run, found::add).build(),
        )
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                assertEquals(Lifecycle.State.RESUMED, it.state)
                Thread.sleep(3_000)
                it.recreate()
                Thread.sleep(1_000)
            }
        } finally {
            instrumentation.runOnMainSync { StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.LAX) }
            StrictMode.setVmPolicy(StrictMode.VmPolicy.LAX)
        }
        // Not what Android and the libraries do on their own.
        val own = found.filter { violation -> violation.stackTrace.any { it.className.startsWith("io.github.chandrilan.syncline") && "Test" !in it.className } }
        assertEquals("", own.joinToString("\n\n") { it.stackTraceToString().lines().take(25).joinToString("\n") })
    }
}
