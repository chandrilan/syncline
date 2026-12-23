package io.github.chandrilan.syncline

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.outside.SyncTile
import io.github.chandrilan.syncline.outside.Widget
import io.github.chandrilan.syncline.sync.Notifications
import io.github.chandrilan.syncline.ui.FakeKeyStore
import io.github.chandrilan.syncline.ui.theme.rockColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy

/** Rules of Android from docs/ANDROID-API-MATRIX.md that can be checked without a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AndroidRulesTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun prepare() = FakeKeyStore.install()
    }

    private val app: SynclineApp get() = ApplicationProvider.getApplicationContext()

    @Before
    fun start() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
    }

    @Test
    fun `the largest widget stays below the limit on the smallest screen`() {
        // Android 17 allows 6 bytes per pixel of the screen for the pictures by day and by night together.
        val bytes = 2 * Widget.rock(emptyList(), rockColors(app, dark = false, systemColors = false), 600, 600).allocationByteCount
        assertTrue("$bytes", bytes < 6 * 720 * 1280)
    }

    @Test
    fun `a tap on the tile starts all syncs`() {
        // Android throws if a tile hands over an intent instead of a pending one.
        val system = Class.forName("android.service.quicksettings.IQSService")
        var handedOver: PendingIntent? = null
        val tile = Robolectric.setupService(SyncTile::class.java)
        ReflectionHelpers.setField(tile, "mService", Proxy.newProxyInstance(system.classLoader, arrayOf(system)) { _, _, arguments ->
            handedOver = arguments.orEmpty().filterIsInstance<PendingIntent>().single()
            null
        })
        tile.onClick()
        val started = shadowOf(handedOver).savedIntent
        assertEquals(ComponentName(app, RetryActivity::class.java), started.component)
        assertEquals(RetryActivity.ALL, started.getLongExtra(RetryActivity.TASK, 0))
    }

    @Test
    fun `the progress of a run may become a live update`() {
        val task = TaskEntity(id = 1, name = "Notes", localPath = "/a", remote = "cloud", remotePath = "a", direction = Direction.Upload)
        val run = RunEntity(taskId = 1, trigger = Trigger.Manual, state = RunState.Running, startedAt = 0, bytes = 1, totalBytes = 2, transfers = 1, totalTransfers = 2)
        for (shown in listOf(null, run)) {
            val progress = Notifications(app).progress(task, shown)
            assertEquals(Notification.ProgressStyle::class.java.name, progress.extras.getString(Notification.EXTRA_TEMPLATE))
            assertNotEquals(0, progress.flags and Notification.FLAG_ONGOING_EVENT)
            assertEquals(0, progress.flags and Notification.FLAG_GROUP_SUMMARY)
            assertFalse(progress.extras.getCharSequence(Notification.EXTRA_TITLE).isNullOrEmpty())
            assertFalse(progress.extras.getBoolean(Notification.EXTRA_COLORIZED))
            val importance = app.getSystemService(NotificationManager::class.java).getNotificationChannel(progress.channelId).importance
            assertTrue(importance > NotificationManager.IMPORTANCE_MIN)
        }
    }
}
