package platform.relay

import core.api.log
import core.net.IoSession
import core.tools.Log
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService

/**
 * This server's side of the world's [Relay]: on with RELAY_PORT, the relay's control port. The game port is then the relay's:
 * this server listens on a loopback port of its own choosing, tells the relay which, and each connection it takes begins with the
 * relay's preamble. Off, a server listens on its game port itself.
 *
 * To hand connections on, [move] tells the relay; each session is then sent all its client had written ([IoSession.isAllRead])
 * and, once its state is with the other server, [IoSession.leave] ends it here. There, the session [expect]ed under the same id
 * becomes the connection as the relay makes it.
 */
object RelayLine {
    private val controlPort = System.getenv("RELAY_PORT")?.toIntOrNull() ?: 0
    @JvmStatic val on = controlPort != 0
    /** The loopback port this server's connections come to. */
    @Volatile var port = 0; private set
    @Volatile private var control: Socket? = null
    private val expected = ConcurrentHashMap<Long, IoSession>()

    /** Tells the relay at [relay] where this server takes connections; the first one a relay hears of is active at once. */
    @JvmStatic @JvmOverloads @Synchronized fun hello(port: Int, relay: Int = controlPort) {
        val line = Socket(InetAddress.getLoopbackAddress(), relay)
        control = line
        this.port = port
        say("HELLO $port")
        if (taken) say("TAKE")
        // the relay says nothing on this line, so a read ends only when it stops: started again, it must hear of this server again
        Thread({
            try { while (line.getInputStream().read() >= 0) { } } catch (_: IOException) { }
            log(RelayLine::class.java, Log.ERR, "relay: its line closed; saying hello until it is back")
            while (control === line) { try { Thread.sleep(AGAIN_MS); hello(port, relay) } catch (_: IOException) { } }
        }, "relay-line").apply { isDaemon = true }.start()
        log(RelayLine::class.java, Log.INFO, "relay: this server's connections come to $port")
    }

    /** New connections come here from now on. */
    fun take() { taken = true; say("TAKE") }
    /** The next server takes them now, also from a relay started again. */
    fun give() { taken = false }
    @Volatile private var taken = false
    private const val AGAIN_MS = 1000L

    /** [sessions] go to the server at [port] (this one's own calls a move off): their clients' input stops here at once. */
    fun move(sessions: Collection<IoSession>, port: Int) {
        sessions.forEach { it.setMoving() }
        if (sessions.isNotEmpty()) say("MOVE $port " + sessions.joinToString(" ") { it.relayId.toString() })
    }

    /** [name] plays on the connection [id]: for the relay's log (one that knows no such word passes over it). */
    @JvmStatic fun named(id: Long, name: String) { try { say("NAME $id $name") } catch (_: IOException) { } }

    @Synchronized private fun say(line: String) {
        val out = (control ?: throw IOException("no relay")).getOutputStream()
        out.write("$line\n".toByteArray()); out.flush()
    }

    /** [session], its state set, is the connection [IoSession.relayId] once the relay makes it; what it is sent meanwhile waits. */
    fun expect(session: IoSession) { expected[session.relayId] = session }

    /** One that will not come after all. */
    fun forget(id: Long) { expected.remove(id) }

    /** A connection just taken from the relay, until its preamble is whole. */
    class Greeting { private var read = ByteBuffer.allocate(0)
        /** The session of the connection at [key] and the bytes after the preamble; null while more must come. A moved one nobody expects throws. */
        fun read(key: SelectionKey, service: ExecutorService, more: ByteBuffer): Pair<IoSession, ByteBuffer>? {
            read = ByteBuffer.allocate(read.remaining() + more.remaining()).put(read).put(more).flip() as ByteBuffer
            val hello = Relay.preamble(read) ?: return null
            val session = if (hello.moved) expected.remove(hello.id) ?: throw IOException("relay: a move nobody expects")
                else IoSession(key, service, hello.address + ":0").also { it.relayId = hello.id } // it takes a port off the end
            if (hello.moved) session.arrive(key, service)
            return session to read
        }
    }
}
