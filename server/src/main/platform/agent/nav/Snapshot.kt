package platform.agent.nav

import content.data.Quests
import core.ServerConstants
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.CheckedOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/**
 * The travel planner's build saved to disk (the walkable map and the transport graph), so a boot whose inputs have not
 * moved loads it in a fraction of the build's seconds. The file names the [key] it was built under: a hash of all the
 * build reads (the server's jar, the cache, the data tables and the world's config and environment), so any change to
 * them builds again and saves anew. A file that is missing, of another key, cut short or damaged is a build, never a
 * failed boot.
 */
object NavSnapshot {
    private const val MAGIC = 0x4e415653 // "NAVS"
    /** The file's layout; a change to it is a new number. */
    private const val FORMAT = 1
    /** [Collision]'s planes: four for each of the 65536 regions. */
    private const val PLANES = 65536 * 4

    /** The environment's variables the key leaves out. */
    private val UNREAD = setOf("HOSTNAME", "JAVA_TOOL_OPTIONS", "STANDBY")

    class Loaded(val map: Collision, val graph: TransportGraph, val released: Int, val preloaded: Int)

    fun file(): File = File(ServerConstants.DATA_PATH ?: "data", "planner/snapshot.bin")

    /**
     * The hash of what a build reads, or null where the server does not run from a jar (a test's classes folder): there
     * the build runs every time.
     */
    fun key(): String? {
        val jar = runCatching { File(Nav::class.java.protectionDomain.codeSource.location.toURI()) }.getOrNull()?.takeIf { it.isFile } ?: return null
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(1 shl 16)
        fun text(s: String) { md.update(s.toByteArray()); md.update(0) }
        fun bytes(f: File) {
            text(f.name)
            if (!f.isFile) { text("-"); return }
            FileInputStream(f).use { i -> while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        }
        fun tree(dir: File?) { dir?.walkTopDown()?.filter { it.isFile }?.sortedBy { it.path }?.forEach { bytes(it) } }
        text("format $FORMAT")
        bytes(jar)
        tree(ServerConstants.CACHE_PATH?.let(::File))
        tree(ServerConstants.CONFIG_PATH?.let(::File))
        val academy = File(ServerConstants.DATA_PATH ?: "data", "academy")
        for (f in listOf("transports.json", "crossings.json", "presets.json", "world-preset.json")) bytes(File(academy, f))
        ServerConfigParser.confFile?.let { bytes(it) }
        text(GameWorld.settings.toString())
        // but the container's name (each container's own), the JVM's options (heap, GC log) and a ship's standby: nothing a build reads
        System.getenv().filterKeys { it !in UNREAD }.toSortedMap().forEach { (k, v) -> text("$k=$v") }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Writes [map] and [graph] under [key], whole or not at all (a temporary file moved into place). */
    fun write(file: File, key: String, map: Collision, graph: TransportGraph, released: Int, preloaded: Int) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        val crc = CRC32()
        DataOutputStream(CheckedOutputStream(DeflaterOutputStream(BufferedOutputStream(FileOutputStream(tmp), 1 shl 16), Deflater(Deflater.BEST_SPEED), 1 shl 16), crc)).use { o ->
            o.writeInt(MAGIC); o.writeInt(FORMAT); o.writeUTF(key)
            o.writeInt(released); o.writeInt(preloaded)
            val planes = map.planes
            o.writeInt(planes.size)
            o.writeInt(planes.count { it != null })
            val bb = ByteBuffer.allocate(4096 * 2)
            for ((i, p) in planes.withIndex()) {
                if (p == null) continue
                o.writeInt(i)
                bb.clear(); bb.asShortBuffer().put(p)
                o.write(bb.array())
            }
            val strings = HashMap<String, Int>()
            fun str(s: String?) {
                if (s == null) { o.writeInt(-1); return }
                val known = strings[s]
                if (known != null) { o.writeInt(known); return }
                strings[s] = strings.size
                o.writeInt(-2); o.writeUTF(s)
            }
            fun req(r: Req) {
                when (r) {
                    is Req.Skill -> { o.writeByte(0); o.writeInt(r.skill); o.writeInt(r.level) }
                    is Req.Quest -> { o.writeByte(1); str(r.quest.name); o.writeInt(r.stage) }
                    is Req.Coins -> { o.writeByte(2); o.writeInt(r.amount) }
                    is Req.Item -> { o.writeByte(3); o.writeInt(r.ids.size); r.ids.forEach { o.writeInt(it) }; str(r.text) }
                    is Req.Varbit -> { o.writeByte(4); o.writeInt(r.id); o.writeChar(r.op.code); o.writeInt(r.value) }
                    is Req.Any -> { o.writeByte(5); o.writeInt(r.of.size); r.of.forEach { req(it) } }
                    Req.Blade -> o.writeByte(6)
                    Req.NoWeapons -> o.writeByte(7)
                    Req.SwampRope -> o.writeByte(8)
                    is Req.Manual -> { o.writeByte(9); str(r.text) }
                }
            }
            o.writeInt(graph.notes.size)
            graph.notes.forEach { (k, v) -> str(k); o.writeInt(v) }
            o.writeInt(graph.edges.size)
            for (e in graph.edges) {
                require(e.teleport == null) { "a teleport edge in the graph: $e" }
                o.writeByte(e.kind.ordinal); o.writeInt(e.from); o.writeInt(e.to); o.writeInt(e.cost)
                val c = e.click
                o.writeBoolean(c.npc); o.writeInt(c.id); o.writeInt(c.x); o.writeInt(c.y); o.writeInt(c.z); str(c.option)
                str(e.name)
                o.writeInt(e.reqs.size); e.reqs.forEach { req(it) }
                str(e.answer); o.writeBoolean(e.scripted); o.writeInt(e.ticks); str(e.then)
                o.writeBoolean(e.press != null); e.press?.let { o.writeInt(it.first); o.writeInt(it.second) }
                str(e.pick)
                str(e.before?.let { b -> TransportGraph.BEFORE.entries.first { it.value === b }.key })
            }
            o.flush()
            // the sum of everything above, then the end: a file cut short or damaged reads as none
            o.writeLong(crc.value)
            o.writeInt(MAGIC)
        }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    /** The snapshot in [file] when it was saved under [key]; null when there is none, it is another key's, or it does not read whole. */
    fun read(file: File, key: String): Loaded? {
        if (!file.isFile) return null
        return try {
            val crc = CRC32()
            DataInputStream(CheckedInputStream(InflaterInputStream(BufferedInputStream(FileInputStream(file), 1 shl 16), java.util.zip.Inflater(), 1 shl 16), crc)).use { i ->
                if (i.readInt() != MAGIC || i.readInt() != FORMAT || i.readUTF() != key) return null
                // every count is checked before it sizes anything: a damaged count must not ask for gigabytes
                fun count(max: Int) = i.readInt().also { if (it !in 0..max) error("a count of $it") }
                val released = i.readInt(); val preloaded = i.readInt()
                if (i.readInt() != PLANES) error("not the map's size")
                val planes = arrayOfNulls<ShortArray>(PLANES)
                val bytes = ByteArray(4096 * 2)
                repeat(count(PLANES)) {
                    val at = count(PLANES - 1)
                    i.readFully(bytes)
                    planes[at] = ShortArray(4096).also { ByteBuffer.wrap(bytes).asShortBuffer().get(it) }
                }
                val strings = ArrayList<String>()
                fun str(): String? = when (val n = i.readInt()) {
                    -1 -> null
                    -2 -> i.readUTF().also { strings.add(it) }
                    else -> strings.getOrNull(n) ?: error("string $n")
                }
                fun req(): Req = when (val t = i.readByte().toInt()) {
                    0 -> Req.Skill(i.readInt(), i.readInt())
                    1 -> Req.Quest(Quests.valueOf(str()!!), i.readInt())
                    2 -> Req.Coins(i.readInt())
                    3 -> { val ids = LinkedHashSet<Int>(); repeat(count(1 shl 16)) { ids.add(i.readInt()) }; Req.Item(ids, str()!!) }
                    4 -> Req.Varbit(i.readInt(), i.readChar(), i.readInt())
                    5 -> Req.Any(List(count(64)) { req() })
                    6 -> Req.Blade
                    7 -> Req.NoWeapons
                    8 -> Req.SwampRope
                    9 -> Req.Manual(str()!!)
                    else -> error("requirement tag $t")
                }
                val notes = LinkedHashMap<String, Int>()
                repeat(count(1 shl 16)) { notes[str()!!] = i.readInt() }
                val kinds = EdgeKind.values()
                val n = count(1 shl 24)
                val edges = ArrayList<Edge>(n)
                repeat(n) {
                    val kind = kinds[i.readByte().toInt()]
                    val from = i.readInt(); val to = i.readInt(); val cost = i.readInt()
                    val click = Click(i.readBoolean(), i.readInt(), i.readInt(), i.readInt(), i.readInt(), str()!!)
                    val name = str()!!
                    val reqs = List(count(64)) { req() }
                    val answer = str(); val scripted = i.readBoolean(); val ticks = i.readInt(); val then = str()
                    val press = if (i.readBoolean()) Pair(i.readInt(), i.readInt()) else null
                    val pick = str()
                    val before = str()?.let { TransportGraph.BEFORE.getValue(it) }
                    edges.add(Edge(kind, from, to, cost, click, name, reqs, answer, scripted, ticks, then, press, pick, before))
                }
                val sum = crc.value
                if (i.readLong() != sum || i.readInt() != MAGIC) error("its sum does not match")
                Loaded(Collision(planes), TransportGraph(edges, notes), released, preloaded)
            }
        } catch (e: Exception) {
            core.api.log(NavSnapshot::class.java, core.tools.Log.WARN, "travel planner snapshot ${file.path} does not read ($e): building")
            null
        }
    }
}
