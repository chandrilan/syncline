package io.github.chandrilan.syncline.engine

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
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
        pipe(client, target)
        pipe(target, client)
    }

    private fun pipe(from: Socket, to: Socket) = thread(isDaemon = true) {
        try {
            from.getInputStream().copyTo(to.getOutputStream())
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
