package platform.relay

import core.ServerConstants
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.ArrayDeque

/**
 * Holds every player's connection to a world, in a process of its own that outlives the world's servers, so the server
 * behind a connection can change between two ticks and the client's socket never does. It knows nothing of the game: bytes
 * go both ways in order, with a browser's WebSocket ended here (a server sees the same plain stream from every client).
 *
 * A server connects to the [control] port and says, a line at a time:
 * - `HELLO <port>`: its players' connections are taken at 127.0.0.1:port. The first server to say so is the active one.
 * - `TAKE`: it is the active one from now on: new connections go to it.
 * - `MOVE <port> <id> <id> ...`: those connections go over to the server at that port.
 * - `NAME <id> <character>`: who plays on that connection: its end is a line in the log. The others, scanners' too, end unsaid.
 * A connection to a server begins with a preamble ([preamble]): its id, whether it is new or moved, and the client's address.
 *
 * A move loses and repeats no byte, by the two halves of a TCP connection. The relay keeps what the client sends from then on
 * and closes its half: the server reading the end has had everything. The server writes its last bytes and closes its own
 * half: the relay, reading that end, connects to the other server and gives it what it kept. Nothing on the client's side
 * closes. A move back to the same server is how one is called off.
 */
class Relay(gamePort: Int, webPort: Int?, controlPort: Int, private val origins: Set<String> = emptySet(), private val maxPerAddress: Int = 30) : Runnable {
    private val selector = Selector.open()
    private val game = listen(InetSocketAddress(gamePort), Kind.GAME)
    private val web = webPort?.let { listen(InetSocketAddress(it), Kind.WEB) }
    private val control = listen(InetSocketAddress(InetAddress.getLoopbackAddress(), controlPort), Kind.CONTROL)
    val gamePort = port(game); val webPort = web?.let(::port); val controlPort = port(control)

    private enum class Kind { GAME, WEB, CONTROL }

    private val links = HashMap<Long, Link>()
    private val servers = LinkedHashSet<Server>()
    private var active: Server? = null
    private val leaving = HashMap<End, Long>()
    private var lastId = System.currentTimeMillis() shl 16 // no id of an earlier relay comes again
    private val readBuffer = ByteBuffer.allocateDirect(64 * 1024)
    @Volatile private var running = true

    private fun listen(at: InetSocketAddress, kind: Kind): ServerSocketChannel {
        val ch = ServerSocketChannel.open()
        ch.setOption(StandardSocketOptions.SO_REUSEADDR, true)
        ch.bind(at, 1024).configureBlocking(false)
        ch.register(selector, SelectionKey.OP_ACCEPT, kind)
        return ch
    }

    private fun port(ch: ServerSocketChannel) = (ch.localAddress as InetSocketAddress).port

    /** One socket: what waits to be written to it, and what to do once that is out. */
    private inner class End(val ch: SocketChannel, val owner: Any, connecting: Boolean) {
        val out = ArrayDeque<ByteBuffer>()
        var waiting = 0L
        var reading = true
        var ended = false // our half closed, once [out] is written
        var closing = false
        val key: SelectionKey = ch.register(selector, if (connecting) SelectionKey.OP_CONNECT else SelectionKey.OP_READ, this)

        fun send(b: ByteBuffer) {
            if (!b.hasRemaining() || ended || closing) return
            out.add(b); waiting += b.remaining()
            if (!ch.isConnectionPending) flush()
        }

        fun flush() {
            while (out.isNotEmpty()) {
                val n = ch.write(out.toTypedArray())
                waiting -= n
                while (out.isNotEmpty() && !out.first().hasRemaining()) out.removeFirst()
                if (n == 0L) break
            }
            if (out.isEmpty()) {
                if (closing) return shut(ch)
                if (ended && !ch.socket().isOutputShutdown) ch.shutdownOutput()
            }
            interest()
        }

        fun end() { ended = true; if (!ch.isConnectionPending) flush() }

        /** Closed once what waits is out, or at the sweep after [LEAVING_MS] with a peer that takes none of it. */
        fun closeAfter() {
            closing = true; reading = false
            if (ch.isConnectionPending) return shut(ch)
            try { flush() } catch (e: IOException) { shut(ch) }
            if (ch.isOpen) leaving[this] = System.currentTimeMillis()
        }

        fun interest() {
            if (!key.isValid || ch.isConnectionPending) return
            val ops = (if (reading) SelectionKey.OP_READ else 0) or (if (out.isNotEmpty()) SelectionKey.OP_WRITE else 0)
            if (key.interestOps() != ops) key.interestOps(ops)
        }
    }

    /** A server's control connection. */
    private inner class Server(ch: SocketChannel) {
        val end = End(ch, this, false)
        var port = 0
        val line = StringBuilder()
    }

    /** A client and the server behind it. */
    private inner class Link(ch: SocketChannel, val web: WebSocketFrames?) {
        val id = ++lastId
        var address: String = ch.socket().inetAddress.hostAddress
        val opened = System.currentTimeMillis()
        val front = End(ch, this, false)
        var back: End? = null
        var movingTo = 0 // the port it goes to once its server has ended
        val kept = ArrayDeque<ByteBuffer>(); var keptBytes = 0L
        var name: String? = null // who plays on it

        /** The client's bytes, on to the server or kept while it changes. */
        fun toServer(b: ByteBuffer) {
            if (!b.hasRemaining()) return
            if (movingTo != 0) { kept.add(b); keptBytes += b.remaining() } else back?.send(b)
        }

        fun toClient(b: ByteBuffer) { if (web != null) web.wrap(b).forEach(front::send) else front.send(b) }

        /** Each side is read only while the other takes what it is sent. */
        fun pace() {
            val b = back
            // (a browser's pings are answered from here: one that takes no answers is not read either)
            front.reading = !front.closing && (if (movingTo != 0) keptBytes else b?.waiting ?: 0L) < HIGH && (web == null || front.waiting < 4 * HIGH); front.interest()
            if (b != null) { b.reading = !b.closing && front.waiting < HIGH; b.interest() }
        }

        /** [why]: who ended it and what for. */
        fun close(why: String) {
            if (links.remove(id) == null) return
            if (name != null) println("relay: $name's ${if (web != null) "browser" else "client"} connection $id ended after ${(System.currentTimeMillis() - opened) / 1000} s: $why")
            back?.closeAfter()
            front.closeAfter()
        }
    }

    private fun connect(link: Link, port: Int, moved: Boolean) {
        val ch = SocketChannel.open()
        ch.configureBlocking(false)
        ch.setOption(StandardSocketOptions.TCP_NODELAY, true)
        val now = ch.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port))
        val back = End(ch, link, !now)
        link.back = back
        back.send(preamble(link.id, moved, link.address))
    }

    private fun open(link: Link) {
        val to = active
        if (to == null || links.values.count { it !== link && it.address == link.address } >= maxPerAddress) return link.close("the relay refused it")
        try { connect(link, to.port, false) } catch (e: IOException) { link.close("the world did not take it") }
    }

    override fun run() {
        var swept = System.currentTimeMillis()
        while (running) {
            selector.select(1000)
            val keys = selector.selectedKeys().toList(); selector.selectedKeys().clear()
            for (key in keys) {
                val on = key.attachment()
                try {
                    if (!key.isValid) continue
                    if (on is Kind) accept(key.channel() as ServerSocketChannel, on)
                    else if (on is End) ready(key, on)
                } catch (e: IOException) {
                    if (on is End) lost(on, e.message ?: "$e")
                } catch (e: RuntimeException) { // one connection's fault is that connection's end, never the relay's
                    System.err.println("relay: $e at ${e.stackTrace.firstOrNull()}")
                    if (on is End) lost(on, "$e")
                }
            }
            val now = System.currentTimeMillis()
            if (now - swept > 5_000) {
                swept = now
                links.values.filter { it.back == null && now - it.opened > HANDSHAKE_MS }.forEach { it.close("no handshake") }
                leaving.entries.removeIf { (end, since) -> (!end.ch.isOpen || now - since > LEAVING_MS).also { if (it) shut(end.ch) } }
            }
        }
        selector.keys().toList().forEach { shut(it.channel()) }
        selector.close()
    }

    fun stop() { running = false; selector.wakeup() }

    private fun accept(from: ServerSocketChannel, kind: Kind) {
        val ch = from.accept() ?: return
        ch.configureBlocking(false)
        ch.setOption(StandardSocketOptions.TCP_NODELAY, true)
        if (kind == Kind.CONTROL) { servers += Server(ch); return }
        val link = Link(ch, if (kind == Kind.WEB) WebSocketFrames(origins) else null)
        links[link.id] = link
        if (kind == Kind.GAME) open(link) // a browser's once its handshake is done
        else if (links.values.count { it.back == null } > MAX_HANDSHAKES) link.close("too many handshakes")
    }

    private fun ready(key: SelectionKey, end: End) {
        if (key.isConnectable) { end.ch.finishConnect(); end.flush() }
        if (key.isValid && key.isWritable) end.flush()
        if (key.isValid && key.isReadable) {
            readBuffer.clear()
            val n = end.ch.read(readBuffer)
            readBuffer.flip()
            val b = ByteBuffer.allocate(readBuffer.remaining()).put(readBuffer).flip() as ByteBuffer
            when (val owner = end.owner) {
                is Server -> if (n < 0) lost(end, "closed") else lines(owner, b)
                is Link -> if (n < 0) ended(owner, end) else if (end === owner.front) fromClient(owner, b) else if (end === owner.back) owner.toClient(b)
            }
        }
        (end.owner as? Link)?.pace()
    }

    private fun fromClient(link: Link, b: ByteBuffer) {
        val web = link.web ?: return link.toServer(b)
        val opened = web.opened
        val read = web.read(b)
        read.reply.forEach(link.front::send)
        if (read.close) return link.close(web.ended)
        if (!opened && web.opened) { web.forwardedFor(link.address)?.let { link.address = it }; open(link) }
        read.data.forEach(link::toServer)
    }

    /** The other side has closed its half: a server that was told of a move has written its last; anything else is the end. */
    private fun ended(link: Link, end: End) {
        if (end !== link.back || link.movingTo == 0) return if (end === link.front) link.close("the client closed it") else if (end === link.back) link.close("the world closed it") else shut(end.ch)
        shut(end.ch)
        val port = link.movingTo
        link.movingTo = 0
        connect(link, port, true)
        while (link.kept.isNotEmpty()) link.back!!.send(link.kept.removeFirst())
        link.keptBytes = 0
    }

    private fun lost(end: End, why: String) {
        shut(end.ch)
        when (val owner = end.owner) {
            is Link -> if (end === owner.front || end === owner.back) owner.close("the ${if (end === owner.front) "client" else "world"}'s end failed: $why")
            is Server -> { servers -= owner; if (active === owner) active = null }
        }
    }

    private fun lines(server: Server, b: ByteBuffer) {
        while (b.hasRemaining()) {
            val c = b.get().toInt().toChar()
            if (c != '\n') { server.line.append(c); continue }
            val words = server.line.toString().trim().split(' ')
            server.line.setLength(0)
            when (words[0]) {
                "HELLO" -> { server.port = words[1].toInt(); if (active == null) active = server }
                "TAKE" -> active = server
                "NAME" -> links[words[1].toLong()]?.name = words.drop(2).joinToString(" ")
                "MOVE" -> {
                    val port = words[1].toInt()
                    for (id in words.drop(2)) {
                        val link = links[id.toLong()] ?: continue
                        val back = link.back ?: continue
                        if (link.movingTo == 0) back.end()
                        link.movingTo = port // told again before it has gone: the last word counts
                    }
                }
            }
        }
    }

    companion object {
        private const val HIGH = 256 * 1024L
        private const val HANDSHAKE_MS = 10_000L
        private const val LEAVING_MS = 10_000L
        private const val MAX_HANDSHAKES = 2_000
        private const val MAGIC: Byte = 0x52

        private fun shut(ch: java.nio.channels.Channel) { try { ch.close() } catch (_: IOException) {} }

        /** What a server reads first on each connection: a mark, new or moved, the id, the address with its length. */
        fun preamble(id: Long, moved: Boolean, address: String): ByteBuffer {
            val a = address.toByteArray(Charsets.US_ASCII)
            return ByteBuffer.allocate(11 + a.size).put(MAGIC).put(if (moved) 1 else 0).putLong(id).put(a.size.toByte()).put(a).flip() as ByteBuffer
        }

        class Preamble(val id: Long, val moved: Boolean, val address: String)

        /** The preamble at [b]'s start, or null until all of it has come ([b] is then as it was). */
        @JvmStatic fun preamble(b: ByteBuffer): Preamble? {
            if (b.remaining() < 11) return null
            val at = b.position()
            if (b.get(at) != MAGIC) throw IOException("not the relay")
            val size = b.get(at + 10).toInt() and 0xFF
            if (b.remaining() < 11 + size) return null
            b.position(at + 1)
            val moved = b.get().toInt() == 1
            val id = b.long
            b.get()
            return Preamble(id, moved, String(ByteArray(size).also { b.get(it) }, Charsets.US_ASCII))
        }

        /** The world's relay: its ports as the world's server would have them, from the world's own config; the control port is the argument. */
        @JvmStatic fun main(args: Array<String>) {
            val config = com.moandjiezana.toml.Toml().read(java.io.File("worldprops/default.conf"))
            core.game.system.config.ServerConfigParser.tomlData = config // whose X-Forwarded-For is believed (platform.live.Access.trustedProxies)
            core.game.system.config.ServerConfigParser.connections(config)
            val world = config.getString("world.world_id").toInt()
            val web = if (!ServerConstants.WEBSOCKET_ENABLED) null else ServerConstants.WEBSOCKET_PORT.takeIf { it > 0 } ?: 53594 + world
            val relay = Relay(43594 + world, web, args[0].toInt(), ServerConstants.WEBSOCKET_ORIGINS, core.net.IoEventHandler.maxPerAddress)
            println("relay: game ${relay.gamePort}, browser ${relay.webPort}, control ${relay.controlPort}")
            relay.run()
        }
    }
}
