package io.github.chandrilan.syncline.engine.storage

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class NextcloudLoginTest {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val url = "http://127.0.0.1:${server.address.port}"
    private val login = NextcloudLogin("Syncline test", pause = 5.milliseconds)

    @AfterEach
    fun stop() = server.stop(0)

    private fun answer(path: String, text: (body: String) -> String?) {
        server.createContext(path) { exchange ->
            val body = text(exchange.requestBody.readBytes().decodeToString())
            exchange.sendResponseHeaders(if (body == null) 404 else 200, body?.toByteArray()?.size?.toLong() ?: -1)
            body?.let { exchange.responseBody.write(it.toByteArray()) }
            exchange.close()
        }
    }

    @Test
    fun `waits for the user and finds out the real user id`() = runBlocking {
        val polls = AtomicInteger()
        answer("/index.php/login/v2") { """{"poll":{"token":"a b","endpoint":"$url/poll"},"login":"$url/page"}""" }
        answer("/poll") { body ->
            assertEquals("token=a%20b", body)
            if (polls.incrementAndGet() < 3) null else """{"server":"$url/","loginName":"me@example.org","appPassword":"secret"}"""
        }
        answer("/ocs/v2.php/cloud/user") { """{"ocs":{"meta":{},"data":{"id":"me 1","email":null}}}""" }

        val started = login.start("$url/apps/files/?dir=/")
        assertEquals("$url/page", started.page)
        val account = login.await(started)
        assertEquals(3, polls.get())
        val storage = NextcloudLogin.storage("cloud", account)
        assertEquals("$url/remote.php/dav/files/me%201", storage.options["url"])
        assertEquals("me@example.org", storage.options["user"])
        assertEquals("secret", Obscure.reveal(storage.options.getValue("pass")))
    }

    @Test
    fun `a connection that hangs does not hold up the login`() = runBlocking {
        val asked = AtomicInteger()
        val gate = CountDownLatch(1)
        val notes = CopyOnWriteArrayList<String>()
        val slow = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = Executors.newCachedThreadPool(); start() }
        try {
            slow.createContext("/index.php/login/v2") { exchange ->
                if (asked.incrementAndGet() == 1) gate.await()
                val body = """{"poll":{"token":"a","endpoint":"$url/poll"},"login":"$url/page"}""".toByteArray()
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            val login = NextcloudLogin("Syncline test", patience = 200.milliseconds, note = notes::add)
            assertEquals("$url/page", withTimeout(5.seconds) { login.start("http://127.0.0.1:${slow.address.port}") }.page)
            assertEquals(2, asked.get())
            assertTrue(notes.single().matches(Regex("attempt 2, 0 IPv6 and 1 IPv4 addresses after \\d+ ms, connected after \\d+ ms, HTTP 200 after \\d+ ms")), notes.toString())
        } finally {
            gate.countDown()
            slow.stop(0)
        }
    }

    @Test
    fun `something else than a Nextcloud is refused`() {
        answer("/index.php/login/v2") { "<html>" }
        assertThrows(IOException::class.java) { runBlocking { login.start(url) } }
    }

    @Test
    fun `the login never leaves for an unencrypted place`() {
        answer("/index.php/login/v2") { """{"poll":{"token":"a","endpoint":"http://evil.example/poll"},"login":"$url/page"}""" }
        assertThrows(IOException::class.java) { runBlocking { login.start(url) } }
    }

    @Test
    fun `the login does not follow to another server`() = runBlocking {
        val asked = AtomicInteger()
        val other = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
        try {
            other.createContext("/") { exchange ->
                asked.incrementAndGet()
                val body = """{"ocs":{"data":{"id":"someone else"}}}""".toByteArray()
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.write(body)
                exchange.close()
            }
            answer("/index.php/login/v2") { """{"poll":{"token":"a","endpoint":"$url/poll"},"login":"$url/page"}""" }
            answer("/poll") { """{"server":"$url","loginName":"me","appPassword":"secret"}""" }
            server.createContext("/ocs/v2.php/cloud/user") { exchange ->
                exchange.responseHeaders.add("Location", "http://127.0.0.1:${other.address.port}/ocs")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            assertEquals("me", login.await(login.start(url)).userId)
            assertEquals(0, asked.get())
        } finally {
            other.stop(0)
        }
    }

    @Test
    fun `takes back only a password of its own`() = runBlocking {
        val asked = mutableListOf<String>()
        var code = 200
        server.createContext("/ocs/v2.php/core/apppassword") { exchange ->
            asked += exchange.requestMethod + " " + Base64.getDecoder().decode(exchange.requestHeaders.getFirst("Authorization").removePrefix("Basic ")).decodeToString()
            exchange.sendResponseHeaders(code, -1)
            exchange.close()
        }
        val own = NextcloudLogin.storage("cloud", NextcloudLogin.Account(url, "me@example.org", "secret", "me"))
        assertTrue(login.revoke(own))
        assertEquals(listOf("DELETE me@example.org:secret"), asked)
        // One that the user typed, or that another phone got with an export, may be in use elsewhere.
        assertTrue(login.revoke(own.shared()))
        assertEquals(1, asked.size)
        code = 500
        assertFalse(login.revoke(own))
    }

    @Test
    fun `accepts addresses the way people copy them`() {
        for (typed in listOf("cloud.example/nc", "http://cloud.example/nc", "https://https://cloud.example/nc", " https://cloud.example/nc/ ", "https://cloud.example/nc/index.php/apps/files?dir=/", "https://cloud.example/nc/login")) {
            assertEquals("https://cloud.example/nc", NextcloudLogin.normalize(typed))
        }
        for (typed in listOf("", "https://", "two words")) assertThrows(IOException::class.java) { NextcloudLogin.normalize(typed) }
    }
}
