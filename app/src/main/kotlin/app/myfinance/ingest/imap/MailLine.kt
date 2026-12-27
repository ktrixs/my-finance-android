package app.myfinance.ingest.imap

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.net.SocketException
import javax.net.SocketFactory

/**
 * The connection under one mailbox. JavaMail waits for each answer, up to its time limits, and can't be told to stop:
 * not even closing the mailbox ends that. Closing the socket does, so the sockets are made and kept here.
 */
internal class MailLine : SocketFactory() {
    private val sockets = ArrayList<Socket>()
    private var over = false

    /** Runs [block], which waits for the server, away from the screen's thread. Whoever stops waiting hangs up. */
    suspend fun <T> waitFor(block: () -> T): T {
        // Not a part of the caller's own work, which would have to see it end: looking up Gmail's address can take long
        // without a good network, and nothing stops that. With the socket closed it comes to nothing.
        val answer = CoroutineScope(Dispatchers.IO).async { runCatching(block) }
        return try {
            answer.await()
        } catch (e: CancellationException) {
            hangUp()
            throw e
        }.getOrThrow()
    }

    fun hangUp() {
        val open = synchronized(sockets) {
            over = true
            sockets.toList()
        }
        for (socket in open) {
            try {
                socket.close()
            } catch (_: IOException) {
                // Gone already.
            }
        }
    }

    /** JavaMail makes its sockets with this one, and connects them itself. */
    override fun createSocket(): Socket = synchronized(sockets) {
        if (over) throw SocketException("Nobody waits for this connection any more")
        Socket().also { sockets += it }
    }

    override fun createSocket(host: String, port: Int): Socket = unused()

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = unused()

    override fun createSocket(host: InetAddress, port: Int): Socket = unused()

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = unused()

    private fun unused(): Nothing = throw UnsupportedOperationException()
}
