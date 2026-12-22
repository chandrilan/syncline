package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.sync.FollowUps
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FollowUpsTest {
    private fun task(id: Long, next: Long? = null) =
        TaskEntity(id = id, name = "$id", localPath = "/$id", remote = "cloud", remotePath = "$id", direction = Direction.Upload, followUp = next)

    @Test
    fun `a chain may grow`() {
        assertTrue(FollowUps.isAllowed(1, 2, listOf(task(1), task(2, next = 3), task(3))))
    }

    @Test
    fun `nothing may lead back to where it started`() {
        assertFalse(FollowUps.isAllowed(1, 1, listOf(task(1))))
        assertFalse(FollowUps.isAllowed(1, 2, listOf(task(1), task(2, next = 1))))
        assertFalse(FollowUps.isAllowed(1, 2, listOf(task(1), task(2, next = 3), task(3, next = 1))))
    }

    @Test
    fun `a loop that is already there does not hang`() {
        assertFalse(FollowUps.isAllowed(1, 2, listOf(task(1), task(2, next = 3), task(3, next = 2))))
    }
}
