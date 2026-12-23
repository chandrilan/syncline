package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.sync.Notifications
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationIdsTest {
    @Test
    fun `only what speaks of a task that is gone is tidied up`() {
        val shown = listOf(1, 2, Notifications.NOTES + 1, Notifications.NOTES + 2, Notifications.SELF_TEST, Notifications.progressId(2))
        assertEquals(listOf(2, Notifications.NOTES + 2), shown.filter { Notifications.isLeftover(it, tasks = setOf(1)) })
    }
}
