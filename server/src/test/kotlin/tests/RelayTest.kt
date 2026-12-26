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

    @AfterEach fun stop() { relay.stop(); running.join(); open.forEach { it.close() } }

    /** Every socket of a test: one nothing holds on to is closed once it is collected. */
    private val open = ArrayList<Socket>()

    /** The relay answers nothing on a control line: what it has read of one shows in its own fields. */
    private fun Any.has(field: String): Any? = javaClass.getDeclaredField(field).also { it.isAccessible = true }.get(this)
    private fun servers(on: Relay = relay) = (on.has("servers") as Set<*>).map { it!!.has("port") }
    private fun until(done: () -> Boolean) { while (!try { done() } catch (_: ConcurrentModificationException) { false }) Thread.sleep(5) } // to the class's own limit

    /** A server: what the relay connects to it, as they come, and its control line. */
    private inner class Server {
        private val listening = ServerSocket(0)
        val port = listening.localPort
        private val control = Socket("127.0.0.1", relay.controlPort)
        /** Says [line], and waits till the relay has done as it says. */
        fun say(line: String) {
            control.getOutputStream().write("$line\n".toByteArray()); control.getOutputStream().flush()
            val words = line.split(' ')
            fun link(id: String) = (relay.has("links") as Map<*, *>)[id.toLong()]
            until { when (words[0]) {
                "HELLO" -> words[1].toInt() in servers()
                "TAKE" -> relay.has("active")?.has("port") == port
                "NAME" -> link(words[1])?.has("name") != null
                else -> link(words[2])?.has("movingTo") == words[1].toInt()
            } }
        }
        fun next(): Link { listening.soTimeout = 5_000; return Link(listening.accept().also { open += it }) }
        fun gone() { control.close(); until { port !in servers() } }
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

    private fun client() = Socket("127.0.0.1", relay.gamePort).also { open += it }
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

    @Test fun itRunsWithTheWorldsConfigAndNothingElseOfTheWorld() {
        val dir = java.nio.file.Files.createTempDirectory("relay").toFile()
        java.io.File(dir, "worldprops").mkdir()
        java.io.File(dir, "worldprops/default.conf").writeText("[server]\nwebsocket_enabled = true\nwebsocket_port = 0\n[world]\nworld_id = \"9000\"\ntrusted_proxies = \"127.0.0.0/8\"\n") // its game port: 52594
        val control = ServerSocket(0).use { it.localPort }
        val paths = (System.getProperty("surefire.test.class.path") ?: System.getProperty("java.class.path")).split(java.io.File.pathSeparator).joinToString(java.io.File.pathSeparator) { java.io.File(it).absolutePath }
        val p = ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp", paths, "platform.relay.Relay", "$control").directory(dir).redirectErrorStream(true).start()
        try {
            val said = p.inputStream.bufferedReader().lineSequence().first { it.startsWith("relay: game") || "Exception" in it }
            assertEquals("relay: game 52594, browser 62594, control $control", said)
            // a browser comes by the site's proxy, and is known here by its own address
            ServerSocket(0).use { server ->
                server.soTimeout = 500
                val line = Socket("127.0.0.1", control); line.getOutputStream().write("HELLO ${server.localPort}\n".toByteArray())
                fun browser() = object : WebSocketClient(URI("ws://127.0.0.1:62594"), mapOf("X-Forwarded-For" to "203.0.113.9")) {
                    override fun onOpen(h: ServerHandshake) {}
                    override fun onMessage(m: String) {}
                    override fun onClose(code: Int, reason: String?, remote: Boolean) {}
                    override fun onError(e: Exception) {}
                }
                // one that comes before the relay has read of the server is refused: another then
                val came = generateSequence {
                    val b = browser().apply { assertTrue(connectBlocking(5, TimeUnit.SECONDS)) }
                    listOf(try { server.accept() } catch (_: java.net.SocketTimeoutException) { null } to b)
                }.map { it.single() }.first { it.first != null }
                val input = DataInputStream(came.first!!.getInputStream()); val head = ByteArray(11).also { input.readFully(it) }
                assertEquals("203.0.113.9", String(ByteArray(head[10].toInt()).also { input.readFully(it) }))
                came.second.closeBlocking(); line.close()
            }
        } finally { p.destroyForcibly(); dir.deleteRecursively() }
    }

    @Test fun aRelayStartedAgainHearsOfItsServerAgain() {
        val first = Relay(0, 0, 0); val one = Thread(first).apply { start() }
        ServerSocket(0).use { server ->
            server.soTimeout = 5_000
            platform.relay.RelayLine.hello(server.localPort, first.controlPort)
            until { server.localPort in servers(first) }
            first.stop(); one.join()
            val again = Relay(0, 0, first.controlPort); val two = Thread(again).apply { start() }
            try {
                until { server.localPort in servers(again) }
                Socket("127.0.0.1", again.gamePort).use { server.accept().close() }
            } finally { again.stop(); two.join() }
        }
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

    /** The end of a connection somebody plays on is one line that says who ended it; strangers' connections end unsaid. */
    @Test fun theEndOfAPlayersConnectionSaysWhoEndedIt() {
        val said = java.io.ByteArrayOutputStream(); val was = System.out
        System.setOut(java.io.PrintStream(said, true))
        try {
            val server = Server().apply { say("HELLO $port") }
            fun page() = object : WebSocketClient(URI("ws://127.0.0.1:${relay.webPort}")) {
                override fun onOpen(h: ServerHandshake) {}
                override fun onMessage(m: String) {}
                override fun onClose(code: Int, reason: String?, remote: Boolean) {}
                override fun onError(e: Exception) {}
            }.apply { assertTrue(connectBlocking()) }
            val left = page(); val one = server.next(); server.say("NAME ${one.hello.id} left the_tab")
            val desktop = client(); val two = server.next(); server.say("NAME ${two.hello.id} dropped")
            val stranger = client(); val third = server.next(); stranger.close(); assertEquals(-1, third.input.read())
            left.closeConnection(1001, "") ; left.close(); one.input.read()
            two.socket.close(); assertEquals(-1, desktop.getInputStream().read()) // the relay says it, then closes
        } finally { System.setOut(was) }
        val lines = said.toString().lines().filter { it.startsWith("relay: ") }
        assertEquals(2, lines.size, "$lines")
        assertTrue(Regex("relay: left the_tab's browser connection \\d+ ended after \\d+ s: .*").matches(lines[0]), lines[0])
        assertTrue(Regex("relay: dropped's client connection \\d+ ended after \\d+ s: the world closed it").matches(lines[1]), lines[1])
    }

    /** Two of the server's own reactors: a session with its cipher, a packet half read and a line half sent goes from one to the other. */
    @Test fun aServersSessionGoesToAnotherServerWithWhatWasHalfReadAndQueued() {
        val old = core.net.NioReactor.behindRelay().apply { start() }; val next = core.net.NioReactor.behindRelay().apply { start() }
        try {
            val seen = LinkedBlockingQueue<Pair<core.net.IoSession, String>>()
            class Reader : core.net.EventProducer { // reads three bytes at a time, as a packet
                override fun produceReader(s: core.net.IoSession, b: ByteBuffer) = object : core.net.IoReadEvent(s, b) {
                    override fun read(s: core.net.IoSession, b: ByteBuffer) {
                        while (b.remaining() >= 3) seen += s to String(ByteArray(3).also { b.get(it) })
                        if (b.hasRemaining()) queueBuffer()
                    }
                }
                override fun produceWriter(s: core.net.IoSession, o: Any) = throw UnsupportedOperationException()
            }
            platform.relay.RelayLine.hello(old.port(), relay.controlPort)
            until { old.port() in servers() } // the first to say so has the new connections
            Server().say("HELLO ${next.port()}")
            val client = client()
            val first = sessionAt(old).apply { setProducer(Reader()) }
            client.getOutputStream().write("onetwoth".toByteArray())
            assertEquals("one", seen.poll(5, TimeUnit.SECONDS)!!.second); assertEquals("two", seen.poll(5, TimeUnit.SECONDS)!!.second)
            platform.relay.RelayLine.move(listOf(first), next.port())
            while (!first.isAllRead) Thread.sleep(5) // what comes before the relay has read the move is still the first's
            client.getOutputStream().write("reefou".toByteArray())
            assertTrue(first.isActive, "no disconnect")
            val second = core.net.IoSession.awaited(first.relayId, first.address).apply { setProducer(Reader()); setReadingQueue(first.readingQueue) }
            platform.relay.RelayLine.expect(second)
            second.queue(ByteBuffer.wrap("new".toByteArray())) // written before its connection is here
            first.queue(ByteBuffer.wrap("old".toByteArray()))
            first.leave()
            assertEquals(second to "thr", seen.poll(5, TimeUnit.SECONDS)); assertEquals(second to "eef", seen.poll(5, TimeUnit.SECONDS))
            assertEquals("oldnew", String(client.read(6)))
            client.getOutputStream().write("r".toByteArray())
            assertEquals(second to "our", seen.poll(5, TimeUnit.SECONDS))
        } finally { old.terminate(); next.terminate() }
    }

    private fun sessionAt(reactor: core.net.NioReactor): core.net.IoSession {
        repeat(500) {
            reactor.sessions().firstOrNull { it.relayId != 0L }?.let { return it }
            Thread.sleep(10)
        }
        throw AssertionError("no session")
    }
}
