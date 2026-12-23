package io.github.chandrilan.syncline

import com.sun.net.httpserver.HttpServer
import io.github.chandrilan.syncline.engine.storage.NextcloudLogin
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.storage.ConfigStore
import io.github.chandrilan.syncline.storage.Connector
import io.github.chandrilan.syncline.storage.Logins
import io.github.chandrilan.syncline.ui.storage.Connecting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class LoginsTest {
    @TempDir
    lateinit var folder: File

    @Test
    fun `a search shows at once, and one that was given up says nothing any more`() = runBlocking {
        val gate = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = Executors.newCachedThreadPool() }
        val url = "http://127.0.0.1:${server.address.port}"
        fun answer(path: String, code: Int, text: () -> String) = server.createContext(path) { exchange ->
            val bytes = text().toByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        answer("/slow", 500) { gate.await(); "no" }
        answer("/good", 200) { """{"poll":{"token":"a","endpoint":"$url/poll"},"login":"$url/page"}""" }
        answer("/poll", 404) { "[]" }
        server.start()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            val store = ConfigStore(File(folder, "rclone.conf")) { "password" }
            val logins = Logins(scope, store, Connector(store, { Storages.Answer.Ok(Unit) }) { _, _ -> }, NextcloudLogin("test")) { "cloud" }
            logins.nextcloud("$url/slow", null) { true }
            assertEquals(Connecting.Searching, logins.state.value)
            logins.nextcloud("$url/good", null) { true }
            withTimeout(10.seconds) { logins.state.first { it == Connecting.Browser } }
            gate.countDown()
            delay(300.milliseconds)
            assertEquals(Connecting.Browser, logins.state.value)
        } finally {
            scope.cancel()
            server.stop(0)
        }
    }
}
