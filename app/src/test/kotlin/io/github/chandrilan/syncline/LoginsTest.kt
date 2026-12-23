package io.github.chandrilan.syncline

import com.sun.net.httpserver.HttpServer
import io.github.chandrilan.syncline.engine.storage.NextcloudLogin
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.storage.ConfigStore
import io.github.chandrilan.syncline.storage.Connector
import io.github.chandrilan.syncline.storage.Logins
import io.github.chandrilan.syncline.storage.Vault
import io.github.chandrilan.syncline.ui.storage.Connecting
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.InetSocketAddress
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class LoginsTest {
    @TempDir
    lateinit var folder: File
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }
    private val url = "http://127.0.0.1:${server.address.port}"

    /** On the phone such an error ends the app. */
    private val crashes = mutableListOf<Throwable>()

    @AfterEach
    fun stop() = server.stop(0)

    private fun answer(path: String, text: String) {
        server.createContext(path) { exchange ->
            exchange.sendResponseHeaders(200, text.toByteArray().size.toLong())
            exchange.responseBody.write(text.toByteArray())
            exchange.close()
        }
    }

    private fun connect(result: String): Connecting = runBlocking {
        val store = ConfigStore(File(folder, "rclone.conf"), Vault(File(folder, "key")) { SecretKeySpec(ByteArray(32), "AES") })
        val connector = Connector(store, { Storages.Answer.Ok(emptyList()) }) { _, _ -> }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> crashes += e })
        val logins = Logins(scope, store, connector, NextcloudLogin("test", pause = 5.milliseconds)) { "Cloud" }
        answer("/index.php/login/v2", """{"poll":{"token":"a","endpoint":"$url/poll"},"login":"$url/page"}""")
        answer("/poll", result)
        logins.nextcloud(url, null) { true }
        withTimeout(5.seconds) { logins.state.first { it != Connecting.Idle && it != Connecting.Browser && it != Connecting.Testing } }
    }

    @Test
    fun `a login that works is stored`() {
        assertEquals(Connecting.Done("cloud"), connect("""{"server":"$url","loginName":"me","appPassword":"secret"}"""))
    }

    @Test
    fun `a server that answers nonsense does not end the app`() {
        for ((i, result) in listOf(
            """{"server":"http://cloud.example","loginName":"me","appPassword":"secret"}""",
            """{"server":"$url","loginName":"me\n[other]","appPassword":"secret"}""", "<html>",
        ).withIndex()) {
            if (i > 0) for (path in listOf("/index.php/login/v2", "/poll")) server.removeContext(path)
            assertEquals(Connecting.NoNextcloud, connect(result), result)
        }
        assertEquals(emptyList<Throwable>(), crashes)
    }
}
