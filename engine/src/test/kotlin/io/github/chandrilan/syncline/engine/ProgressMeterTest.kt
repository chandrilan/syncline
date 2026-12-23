package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.RcloneMessage
import io.github.chandrilan.syncline.engine.rclone.RcloneStats
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ProgressMeterTest {
    private fun say(text: String) = RcloneMessage(RcloneMessage.Level.Info, text)
    private fun stats(bytes: Long, total: Long, vararg names: String) =
        RcloneMessage(RcloneMessage.Level.Notice, "", stats = RcloneStats(bytes, total, eta = 9.0, transferring = names.map { RcloneStats.Transfer(it) }))

    private fun ProgressMeter.share(bytes: Long, total: Long) = read(stats(bytes, total))!!.share!!

    @Test
    fun `both directions of a two-way run share one progress`() {
        val meter = ProgressMeter(twoWay = true)
        repeat(3) { meter.read(say("- Path1    Queue copy to Path2       - cloud:Docs/l$it")) }
        meter.read(say("- Path2    Queue copy to Path1       - /docs/r"))
        meter.read(say("- Path2    Do queued copies to                - Path1"))
        assertEquals(.125, meter.share(50, 100))
        val first = meter.read(stats(100, 100))!!
        assertEquals(4, first.totalFiles)
        assertEquals(Side.Local, first.to)
        assertNull(first.secondsLeft)

        meter.read(say("- Path1    Do queued copies to                - Path2"))
        assertEquals(.125, meter.share(100, 400))
        assertEquals(.5625, meter.share(250, 400))
        val second = meter.read(stats(300, 400))!!
        assertEquals(Side.Remote, second.to)
        assertEquals(9.0, second.secondsLeft)
    }

    @Test
    fun `the first two-way run keeps room for the second direction`() {
        val meter = ProgressMeter(twoWay = true)
        meter.read(say("- Path2    Resync is copying files to         - Path1"))
        assertEquals(.45, meter.share(90, 100), .001)
        meter.read(say("- Path1    Resync is copying files to         - Path2"))
        assertEquals(.725, meter.share(145, 200), .001)
    }

    @Test
    fun `files that are found later do not push the progress back`() {
        val meter = ProgressMeter(twoWay = false)
        assertEquals(.5, meter.share(50, 100))
        assertEquals(.5, meter.share(50, 1050))
        assertEquals(.75, meter.share(550, 1050))
    }

    @Test
    fun `is not done just because everything found so far is`() {
        val meter = ProgressMeter(twoWay = false)
        assertEquals(0.0, meter.share(10, 10))
        assertEquals(.5, meter.share(510, 1010))
    }

    @Test
    fun `names one file until it has arrived`() {
        val meter = ProgressMeter(twoWay = false)
        val seen = listOf(stats(1, 9, "a", "b"), stats(2, 9, "b", "a"), stats(3, 9, "b", "c"), stats(4, 9)).map { meter.read(it)!!.current }
        assertEquals(listOf("a", "a", "b", "b"), seen)
    }
}
