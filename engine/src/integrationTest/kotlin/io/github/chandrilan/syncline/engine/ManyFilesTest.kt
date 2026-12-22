package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Side.Local
import io.github.chandrilan.syncline.engine.Side.Remote
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.measureTimedValue

/** Measures how long runs take with `SYNCLINE_MANY_FILES` small files, for example 10000. */
@EnabledIfEnvironmentVariable(named = "SYNCLINE_MANY_FILES", matches = "[0-9]+")
class ManyFilesTest {
    private val count = System.getenv("SYNCLINE_MANY_FILES")?.toInt() ?: 0

    @Test
    @Timeout(60, unit = TimeUnit.MINUTES)
    fun `runs with many files`() = World().use { world ->
        world.put(Local, (0 until count).associate { "folder ${it / 100}/file $it.txt" to "content $it ".repeat(20).toByteArray() })

        fun measure(what: String, mode: SyncMode, changes: Int) {
            val (outcome, time) = measureTimedValue { world.syncUnchecked(world.task(mode)) }
            assertEquals(changes, (outcome as? SyncOutcome.Done)?.report?.changes?.size) { "$what: ${world.log().takeLast(3000)}" }
            println("MEASURED $count files, $what: ${time.pretty()}")
        }
        measure("two-way, first run, uploads all", world.twoWay, count)
        measure("two-way, no change", world.twoWay, 0)
        world.put(Local, *Array(50) { "folder $it/file ${it * 100}.txt" to "changed" })
        world.put(Remote, *Array(50) { "folder $it/file ${it * 100 + 1}.txt" to "changed" })
        measure("two-way, 100 changes", world.twoWay, 100)
        measure("upload, no change", SyncMode.Upload(delete = true), 0)
        measure("download, no change", SyncMode.Download(delete = true), 0)
        assertEquals(count, world.assertSame().size)
    }

    private fun Duration.pretty() = toString(DurationUnit.SECONDS, decimals = 1)
}
