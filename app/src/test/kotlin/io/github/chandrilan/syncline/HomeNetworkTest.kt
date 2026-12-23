package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.ui.isAtHome
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The app asks for the home network before it connects, so looking up a name must never hold it up for long. */
class HomeNetworkTest {
    private val home = arrayOf(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 1, 2)))

    @Test
    fun `a server at home may have a public address`() = runBlocking {
        val public = InetAddress.getByName("2001:db8::2")
        val both = arrayOf(InetAddress.getByName("203.0.113.1"), public)
        assertTrue(isAtHome("cloud.example", isNear = { it == public }) { both })
        assertFalse(isAtHome("cloud.example") { both })
    }

    @Test
    fun `a lookup that hangs is asked again and then given up`() = runBlocking {
        val gate = CountDownLatch(1)
        try {
            val asked = AtomicInteger()
            withTimeout(5.seconds) {
                assertTrue(isAtHome("cloud.example", 100.milliseconds) { if (asked.incrementAndGet() == 1) gate.await(); home })
                assertFalse(isAtHome("cloud.example", 100.milliseconds) { gate.await(); home })
            }
        } finally {
            gate.countDown()
        }
    }
}
