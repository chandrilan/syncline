package io.github.chandrilan.syncline.engine.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Nextcloud's login in the browser ("Login Flow v2"). The app gets a password of its own that the user can take
 * back, and never sees the real one.
 *
 * @param deviceName the name of the new password in the settings of the Nextcloud
 * @param patience how long a server may take before it is asked once more
 * @param note gets how long each step took to reach the server, in English and without its name
 */
public class NextcloudLogin(
    private val deviceName: String, private val pause: Duration = 2.seconds, private val patience: Duration = 4.seconds, private val note: (String) -> Unit = {},
) {
    /** A login that waits for the user. [page] is to be opened in the browser. */
    public class Started internal constructor(public val page: String, internal val token: String, internal val endpoint: String)

    public data class Account(val server: String, val user: String, val password: String, val userId: String)

    /**
     * @param address as the user typed it, with or without `https://` or a path
     * @throws IOException if there is no Nextcloud at this address
     */
    public suspend fun start(address: String): Started = withContext(Dispatchers.IO) {
        val answer = normalize(address).let { url -> insist(patience) { attempt -> search("$url/index.php/login/v2", attempt) } }
        if (answer.code != 200) throw IOException("HTTP ${answer.code}")
        val flow = decode<Flow>(answer.text)
        // The server may use another name than the user typed, but nothing travels unencrypted.
        requireSafe(flow.login)
        requireSafe(flow.poll.endpoint)
        Started(flow.login, flow.poll.token, flow.poll.endpoint)
    }

    private fun search(url: String, attempt: Int): Answer {
        val began = System.nanoTime()
        val steps = StringBuilder("attempt ${attempt + 1}")
        fun step(what: String) { steps.append(", $what after ${(System.nanoTime() - began) / 1_000_000} ms") }
        try {
            // The connection looks the name up as well, and then finds it in the memory of the phone.
            val (six, four) = InetAddress.getAllByName(URI(url).host.trim('[', ']')).partition { it is Inet6Address }
            step("${six.size} IPv6 and ${four.size} IPv4 addresses")
            return request(url, body = "", connect = CONNECT[attempt]) { step("connected") }.also { step("HTTP ${it.code}") }
        } catch (e: IOException) {
            step(e.javaClass.simpleName)
            throw e
        } finally {
            note(steps.toString())
        }
    }

    /**
     * Waits until the user has agreed in the browser. Nextcloud gives up after 20 minutes.
     *
     * @param ready returns once the app has the network for itself. Nextcloud hands out the password only once, so it is
     * lost if Android cuts the connection of an app in the background right then.
     */
    public suspend fun await(login: Started, ready: suspend () -> Unit = {}): Account = withContext(Dispatchers.IO) {
        while (true) {
            ready()
            val answer = try {
                request(login.endpoint, body = "token=" + encode(login.token), timeout = POLL_TIMEOUT)
            } catch (_: IOException) {
                // The network may be gone for a while.
                null
            }
            if (answer?.code == 200) {
                val result = decode<Result>(answer.text)
                val server = result.server.trimEnd('/')
                requireSafe(server)
                return@withContext Account(server, result.loginName, result.appPassword, userId(server, result))
            }
            delay(pause)
        }
        @Suppress("UNREACHABLE_CODE") error("never reached")
    }

    /** People may log in with their mail address, but the folder is named after the id. */
    private fun userId(server: String, result: Result): String = try {
        val login = Base64.getEncoder().encodeToString("${result.loginName}:${result.appPassword}".toByteArray())
        val answer = request("$server/ocs/v2.php/cloud/user?format=json", mapOf("Authorization" to "Basic $login", "OCS-APIRequest" to "true"))
        if (answer.code == 200) decode<User>(answer.text).ocs.data.id else result.loginName
    } catch (_: IOException) {
        result.loginName
    }

    /**
     * Has the Nextcloud forget the app password of [storage], if it is one that [await] got.
     *
     * @return false if it is still valid there
     */
    public suspend fun revoke(storage: Storage): Boolean = withContext(Dispatchers.IO) {
        if (!storage.hasOwnPassword) return@withContext true
        val server = storage.options["url"].orEmpty().substringBefore("/remote.php")
        try {
            requireSafe(server)
            val login = "${storage.options["user"]}:${Obscure.reveal(storage.options["pass"].orEmpty())}"
            val headers = mapOf("Authorization" to "Basic " + Base64.getEncoder().encodeToString(login.toByteArray()), "OCS-APIRequest" to "true")
            // 401: somebody was faster.
            request("$server/ocs/v2.php/core/apppassword", headers, method = "DELETE").code in setOf(200, 401)
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private class Answer(val code: Int, val text: String)

    private fun request(
        url: String, headers: Map<String, String> = emptyMap(), body: String? = null, method: String = "GET", timeout: Int = TIMEOUT, connect: Int = 15_000,
        onConnected: () -> Unit = {},
    ): Answer {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = minOf(timeout, connect)
            connection.readTimeout = timeout
            // A kept connection may be dead after a while in the background, and nobody would notice until the timeout.
            connection.setRequestProperty("Connection", "close")
            // The address was checked, the one that it points to was not. And a password only goes to its own server.
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.setRequestProperty("User-Agent", deviceName)
            headers.forEach(connection::setRequestProperty)
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
            }
            connection.connect()
            onConnected()
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code < 400) connection.inputStream else connection.errorStream
            return Answer(code, stream?.use { it.readNBytes(MAX_ANSWER).toString(Charsets.UTF_8) }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    @Serializable private data class Flow(val poll: Poll, val login: String)
    @Serializable private data class Poll(val token: String, val endpoint: String)
    @Serializable private data class Result(val server: String, val loginName: String, val appPassword: String)
    @Serializable private data class User(val ocs: Ocs)
    @Serializable private data class Ocs(val data: Data)
    @Serializable private data class Data(val id: String)

    public companion object {
        private const val MAX_ANSWER = 100_000
        private const val TIMEOUT = 30_000

        /**
         * Android tries one address of a server after the other, and each may take this long. Where IPv6 leads nowhere, all
         * attempts would wait for it, so the first ones turn to the next address soon.
         */
        private val CONNECT = listOf(1_500, 4_000, 15_000)
        private const val POLL_TIMEOUT = 10_000
        private val LOCAL = setOf("localhost", "127.0.0.1")
        private val json = Json { ignoreUnknownKeys = true }

        private inline fun <reified T> decode(text: String): T = try {
            json.decodeFromString<T>(text)
        } catch (e: SerializationException) {
            throw IOException("not a Nextcloud", e)
        }

        private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

        /** Passwords only travel encrypted. Tests talk to this computer. */
        private fun requireSafe(url: String) {
            val uri = try { URI(url) } catch (e: URISyntaxException) { throw IOException(e) }
            if (uri.scheme != "https" && !(uri.scheme == "http" && uri.host in LOCAL)) throw IOException("not encrypted: ${uri.scheme}")
        }

        /** @throws IOException if it is no address that can be used */
        public fun normalize(address: String): String {
            val typed = address.trim()
            // Whoever types http gets https as well. Only a server on this computer, as in tests, may do without.
            val rest = typed.substringAfterLast("://")
            val local = typed.startsWith("http://") && rest.substringBefore('/').substringBefore(':') in LOCAL
            val url = ((if (local) "http://" else "https://") + rest).substringBefore('?').substringBefore('#')
                .replace(Regex("/(index\\.php|apps|login|remote\\.php)(/.*)?$"), "").trimEnd('/')
            requireSafe(url)
            if (URI(url).host == null) throw IOException("no server in the address")
            return url
        }

        /** The storage for rclone. */
        public fun storage(name: String, account: Account): Storage = Storage(
            name,
            mapOf(
                "type" to "webdav",
                "url" to "${account.server}/remote.php/dav/files/${encode(account.userId)}",
                "vendor" to "nextcloud",
                "user" to account.user,
                "pass" to Obscure.obscure(account.password),
                Storage.OWN_PASSWORD to "true",
            ),
        )
    }
}
