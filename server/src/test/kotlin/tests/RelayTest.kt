package tests

import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import platform.relay.Relay
import java.io.DataInputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The relay between real sockets: clients on one side, stand-ins for the world's servers on the other. */
@Timeout(30)
class RelayTest {
    private val relay = Relay(0, 0, 0, setOf("https://play.test"), maxPerAddress = 3)
    private val running = thread { relay.run() }

    @AfterEach fun stop() { relay.stop(); running.join() }

    /** A server: what the relay connects to it, as they come, and its control line. */
    private inner class Server {
        private val listening = ServerSocket(0)
        val port = listening.localPort
        private val control = Socket("127.0.0.1", relay.controlPort)
        fun say(line: String) { control.getOutputStream().write("$line\n".toByteArray()); control.getOutputStream().flush(); Thread.sleep(100) }
        fun next(): Link { listening.soTimeout = 5_000; return Link(listening.accept()) }
        fun gone() { control.close(); Thread.sleep(100) }
    }

    private class Link(val socket: Socket) {
        val input = DataInputStream(socket.getInputStream())
        val hello: Relay.Companion.Preamble
        init {
            val head = ByteArray(11).also { input.readFully(it) }
            val rest = ByteArray(head[10].toInt()).also { input.readFully(it) }
            hello = Relay.preamble(ByteBuffer.wrap(head + rest))!!
        }
        fun read(n: Int) = ByteArray(n).also { input.readFully(it) }
    }

    private fun client() = Socket("127.0.0.1", relay.gamePort)
    private fun Socket.read(n: Int) = ByteArray(n).also { DataInputStream(getInputStream()).readFully(it) }

    @Test fun aConnectionMovesBetweenServersMidStreamWithNoByteLostOrRepeated() {
        val old = Server().apply { say("HELLO $port") }
        val next = Server().apply { say("HELLO $port") }
        val client = client()
        val before = old.next()
        assertFalse(before.hello.moved); assertEquals("127.0.0.1", before.hello.address)
        // the client writes numbered bytes all the while, faster than any player
        val sent = 400_000
        val writer = thread { client.getOutputStream().let { out: OutputStream -> for (i in 0 until sent step 100) out.write(ByteArray(100) { ((i + it) % 251).toByte() }) } }
        val got = java.io.ByteArrayOutputStream()
        got.write(before.read(1_000))
        old.say("MOVE ${next.port} ${before.hello.id}")
        before.input.copyTo(got) // to the end: all that is the old server's to handle
        before.socket.getOutputStream().write("old".toByteArray())
        before.socket.shutdownOutput()
        val after = next.next()
        assertTrue(after.hello.moved); assertEquals(before.hello.id, after.hello.id); assertEquals("127.0.0.1", after.hello.address)
        got.write(after.read(sent - got.size()))
        writer.join()
        assertArrayEquals(ByteArray(sent) { (it % 251).toByte() }, got.toByteArray())
        after.socket.getOutputStream().write("new".toByteArray())
        assertEquals("oldnew", String(client.read(6)), "the old server's last words come first")
    }

    @Test fun aMoveCalledOffGoesBackToTheSameServer() {
        val old = Server().apply { say("HELLO $port") }
        val client = client()
        val before = old.next()
        old.say("MOVE ${old.port} ${before.hello.id}")
        client.getOutputStream().write("kept".toByteArray())
        assertEquals(-1, before.input.read())
        before.socket.close()
        assertEquals("kept", String(old.next().read(4)))
    }

    @Test fun newConnectionsGoToTheServerThatTookOverAndNoneToOneThatIsGone() {
        val old = Server().apply { say("HELLO $port") }
        val next = Server().apply { say("HELLO $port") }
        client(); old.next()
        next.say("TAKE")
        client(); next.next()
        next.gone()
        assertEquals(-1, client().getInputStream().read(), "refused, as a world that is down does")
    }

    @Test fun eitherSidesCloseIsTheOthersAndAnAddressHasSoManyConnections() {
        val server = Server().apply { say("HELLO $port") }
        val a = client(); val atServer = server.next()
        a.close()
        assertEquals(-1, atServer.input.read())
        val b = client(); server.next().socket.close()
        assertEquals(-1, b.getInputStream().read())
        repeat(3) { client(); server.next() }
        assertEquals(-1, client().getInputStream().read(), "a fourth from one address")
    }

    @Test fun aBrowsersWebSocketIsEndedHereAndMovesToo() {
        val old = Server().apply { say("HELLO $port") }
        val next = Server().apply { say("HELLO $port") }
        val heard = LinkedBlockingQueue<String>(); val closed = LinkedBlockingQueue<Int>()
        fun browser(origin: String) = object : WebSocketClient(URI("ws://127.0.0.1:${relay.webPort}"), mapOf("Origin" to origin)) {
            override fun onOpen(h: ServerHandshake) {}
            override fun onMessage(m: String) {}
            override fun onMessage(b: ByteBuffer) { heard += String(ByteArray(b.remaining()).also { b.get(it) }) }
            override fun onClose(code: Int, reason: String?, remote: Boolean) { closed += code }
            override fun onError(e: Exception) {}
        }
        assertFalse(browser("https://elsewhere.test").connectBlocking(), "another site's page")
        closed.clear()
        val page = browser("https://play.test").apply { assertTrue(connectBlocking()) }
        val before = old.next()
        val big = ByteArray(60_000) { (it % 127).toByte() }
        page.send("hi".toByteArray()); page.send(big); page.sendPing()
        assertEquals("hi", String(before.read(2))); assertArrayEquals(big, before.read(big.size))
        old.say("MOVE ${next.port} ${before.hello.id}")
        page.send("later".toByteArray())
        assertEquals(-1, before.input.read())
        before.socket.close()
        val after = next.next()
        assertEquals("later", String(after.read(5)))
        after.socket.getOutputStream().write("still here".toByteArray())
        assertEquals("still here", heard.poll(5, TimeUnit.SECONDS))
        page.send("text is not the game's")
        assertEquals(1003, closed.poll(5, TimeUnit.SECONDS))
    }
}
