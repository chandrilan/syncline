package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.Cause
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.EventEntity
import io.github.chandrilan.syncline.data.EventKind
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.rclone.RunLogs
import io.github.chandrilan.syncline.report.Redactor
import io.github.chandrilan.syncline.report.Report
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneOffset
import kotlin.random.Random

class ReportTest {
    private val storage = Storage(
        "familie", mapOf(
            "type" to "webdav", "url" to "https://wolke.mustermann.example:8443/remote.php/dav/files/erika.m", "vendor" to "nextcloud",
            "user" to "erika@mustermann.example", "pass" to "GEHEIMobscured_x1", Storage.TITLE to "Erikas Wolke",
        ),
    )

    private fun report(task: TaskEntity, files: List<String>, log: List<RunLogs.Line>, message: String? = null, command: String? = null, events: List<EventEntity> = emptyList(), selfTest: List<Pair<String, String>> = emptyList()) = Report(
        facts = listOf("App" to "0.5.0"), storages = listOf(storage),
        tasks = listOf(
            Report.Task(
                task, emptyList(), command, "Usable, 4 files",
                listOf(Report.Run(RunEntity(1, 1, Trigger.Manual, state = RunState.Failed, startedAt = 0, message = message), files, log)), events,
            ),
        ),
        now = Instant.ofEpochSecond(1_797_928_080), zone = ZoneOffset.UTC, selfTest = selfTest,
    ).text()

    private val task = TaskEntity(1, "Arztbriefe", "/storage/emulated/0/Documents/Krankenkasse", "familie", "Privat/Krankenkasse", Direction.TwoWay, filters = "- Scheidung/**\n- *.tmp")

    @Test
    fun `nothing slips through`() {
        val text = report(
            task,
            files = listOf("2026/Befund Dr. Huber.pdf", "Lohn.xlsx.conflict1"),
            log = listOf(
                RunLogs.Line("10:00:00", "", "", "$ rclone bisync /storage/emulated/0/Documents/Krankenkasse familie:Privat/Krankenkasse --filter '- Scheidung/**'"),
                RunLogs.Line("10:00:01", "ERROR", "2026/Rezept Hautarzt.pdf", "Failed to copy: Put \"https://wolke.mustermann.example:8443/remote.php/dav/files/erika.m/Privat/Rezept%20Hautarzt.pdf\": dial tcp 203.0.113.77:8443: connect: connection refused"),
                RunLogs.Line("10:00:02", "NOTICE", "", "erika@mustermann.example says GeheimerOrdner/unbekannt.docx token=abcDEF123456 1A2B-3C4D"),
            ),
            message = "couldn't list Schuldnerberatung: 401 Unauthorized",
            command = "rclone bisync /storage/emulated/0/Documents/Krankenkasse 'familie:Privat/Krankenkasse'",
        )
        val secrets = listOf(
            "familie", "wolke", "mustermann", "erika", "GEHEIM", "Arztbriefe", "Krankenkasse", "Privat", "Scheidung", "Befund", "Huber", "Lohn", "Rezept", "Hautarzt",
            "GeheimerOrdner", "unbekannt", "abcDEF", "123456", "203.0.113", "Schuldnerberatung", "1A2B", "3C4D",
        )
        for (secret in secrets) assertFalse(text.contains(secret, ignoreCase = true), "$secret in\n$text")
        // What helps to find the error is still there.
        for (useful in listOf("connection refused", "401 Unauthorized", "Failed to copy", "rclone bisync", "vendor nextcloud", "TwoWay", ".pdf", "folder-3/file-3.pdf: Failed")) {
            assertTrue(useful in text, "$useful in\n$text")
        }
    }

    @Test
    fun `reliability is told without names`() {
        val event = EventEntity(taskId = 1, kind = EventKind.Comparison, at = 0, files = 9, differing = 1, paths = "Lohn/Januar.pdf")
        val text = report(task, emptyList(), emptyList(), events = listOf(event, EventEntity(taskId = 1, kind = EventKind.Start, at = 0, dueAt = 0, cause = Cause.Battery)))
        assertTrue("0 of 1 starts in time, 1 comparisons" in text && "1 of 9 files differ" in text && "Battery" in text, text)
        assertFalse("Lohn" in text || "Januar" in text, text)
    }

    @Test
    fun `the self-test keeps its results but no names`() {
        val text = report(task, emptyList(), emptyList(), selfTest = listOf("Interruption on volume 1: Failed" to "mkdir: dial tcp wolke.mustermann.example: Geheimnis"))
        assertTrue("Interruption on volume 1: Failed, mkdir" in text, text)
        assertFalse("mustermann" in text || "Geheimnis" in text, text)
    }

    @Test
    fun `the same name has the same placeholder everywhere`() {
        val redactor = Redactor()
        val path = redactor.path("Reise/Plan Rom.md")
        assertEquals("folder-1/file-1.md", path)
        assertEquals("folder-1/file-2.md", redactor.path("Reise/Kosten.md"))
        assertEquals("folder-1/file-1.md.conflict2", redactor.path("Reise/Plan Rom.md.conflict2"))
        assertEquals("cannot copy \"folder-1/file-1\": not found", redactor.text("cannot copy \"Reise/Plan Rom.md\": not found"))
    }

    @Test
    fun `random words never survive`() {
        val random = Random(7)
        repeat(200) {
            val redactor = Redactor()
            val word = List(random.nextInt(5, 14)) { ("abcdefghijklmnopqrstuvwxyzäöüß" + "ABCDEFGHIJKLMNOPQRSTUVWXYZ").random(random) }.joinToString("")
            for (text in listOf("Failed to open $word: denied", "\"$word\"", "$word.txt", "/a/$word/b", "x-$word-y", "${word}_copy", "copy_$word", "$word@server", "%20$word%20")) {
                assertFalse(word in redactor.text(text), text)
            }
            assertFalse(word in redactor.path("one/$word/two") + redactor.path("$word.pdf"))
        }
    }

    @Test
    fun `numbers stay as long as they say nothing`() {
        assertEquals("409 of 12345 in 1m30s, 10MiB", Redactor().text("409 of 12345 in 1m30s, 10MiB"))
        assertEquals("server-1 #", Redactor().text("192.168.1.20 01715551234"))
        assertEquals("at 10:00:01 on path1:12:3", Redactor().text("at 10:00:01 on path1:12:3"))
    }

    @Test
    fun `no device can be found again`() {
        for (address in listOf("2001:4860:4860::8888", "2001:1234:5678:9012:3456:7890:1234:5678", "fe80::1", "2a02:8109:b6::12", "::ffff:192.168.1.20", "12:34:56:78:90:12")) {
            assertEquals("dial tcp [server-1]:443: connection refused", Redactor().text("dial tcp [$address]:443: connection refused"), address)
        }
        val redactor = Redactor()
        assertEquals("/storage/folder-1/DCIM/file-1.jpg", redactor.path("/storage/1234-5678/DCIM/a.jpg"))
        assertEquals("copy /storage/folder-1/DCIM", redactor.text("copy /storage/1234-5678/DCIM"))
        assertEquals("/storage/emulated/0/folder-2/", redactor.path("/storage/emulated/0/Notes/"))
    }
}
