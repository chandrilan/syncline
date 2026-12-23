package io.github.chandrilan.syncline.engine

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Passes connections on to a local port until it is told to lose them. */
class Proxy(private val targetPort: Int) : AutoCloseable {
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val open = ConcurrentHashMap.newKeySet<Socket>()

    val nextcloud = "http://127.0.0.1:${server.localPort}/remote.php/dav/files/tester"

    @Volatile
    var connected = true
        set(value) {
            field = value
            if (!value) open.forEach { it.close() }
        }

    /** Requests whose first line contains this text lose their connection. */
    @Volatile
    var refused: String? = null

    /** The next move is carried out, but answered with an error. Nextcloud does that sometimes. */
    val liesAboutMove = AtomicBoolean()

    init {
        thread(isDaemon = true) {
            try {
                while (true) serve(server.accept())
            } catch (_: IOException) {
                // Closed.
            }
        }
    }

    private fun serve(client: Socket) {
        if (!connected) return client.close()
        val target = Socket(InetAddress.getLoopbackAddress(), targetPort)
        open += client
        open += target
        if (!connected) return listOf(client, target).forEach { it.close() }
        val lie = AtomicBoolean()
        pipe(client, target) { data ->
            val request = data.toString(Charsets.ISO_8859_1).substringBefore("\r\n")
            if (request.startsWith("MOVE ") && liesAboutMove.compareAndSet(true, false)) lie.set(true)
            data.takeUnless { refused?.let { it in request } == true }
        }
        pipe(target, client) { data ->
            if (!lie.compareAndSet(true, false)) data
            else data.toString(Charsets.ISO_8859_1).replaceFirst(Regex("^HTTP/1.1 20\\d [^\r]*"), "HTTP/1.1 500 Internal Server Error").toByteArray(Charsets.ISO_8859_1)
        }
    }

    private fun pipe(from: Socket, to: Socket, change: (ByteArray) -> ByteArray?) = thread(isDaemon = true) {
        try {
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val size = from.getInputStream().read(buffer)
                if (size < 0) break
                to.getOutputStream().write(change(buffer.copyOf(size)) ?: break)
            }
        } catch (_: IOException) {
            // One of the two is gone, so the other one has to go as well.
        } finally {
            from.close()
            to.close()
            open -= from
            open -= to
        }
    }

    override fun close() {
        connected = false
        server.close()
    }
}
