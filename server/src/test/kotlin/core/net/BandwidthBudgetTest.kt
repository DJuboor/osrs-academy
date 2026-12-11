package core.net

import MockSession
import TestUtils
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.NPCRenderer
import core.game.world.update.PlayerRenderer
import core.game.world.update.RenderPass
import core.game.world.update.UpdateMasks
import core.game.world.update.flag.EFlagType
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.EntityFlags
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.ChatMessage
import core.game.world.update.flag.context.HitMark
import core.net.packet.IoBuffer
import core.net.packet.PacketHeader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.DataOutputStream
import java.io.File
import java.util.IdentityHashMap
import kotlin.random.Random

/**
 * What each player receives a tick, by kind, with 250, 1,000, 2,000 and 3,000 players in RenderBenchTest's town (the
 * same crowd: a third step or run each tick, some talk, fight and animate): every bit of the player and NPC updates
 * accounted to movement, adds and removes, and each update block's flags (checked against the packet's length), and
 * every other packet by opcode with its framing. Printed as BUDGET lines (and `server/target/bench.txt`); the sampled
 * observers' whole streams, as their client would read them a tick at a time, go to `server/target/streams/<crowd>/`
 * (each tick: its length as 4 bytes, then its packets framed as GameWriteEvent frames them) for measuring compression.
 * Run it alone: `deploy/ship/host-test.sh BandwidthBudgetTest`.
 */
class BandwidthBudgetTest {
    companion object {
        init { if (askedFor()) TestUtils.preTestSetup() }
        fun askedFor() = core.rl.LockstepBenchTest.askedFor("BandwidthBudgetTest")
        private const val SAMPLE = 100
        private const val TICKS = 150
    }

    private val town = Location.create(3190, 3405, 0)
    private fun say(line: String) { println("BUDGET $line"); File("target/bench.txt").appendText("BUDGET $line\n") }

    /** Bits and bytes by kind, summed over every observer and tick. */
    private class Tally {
        val bits = HashMap<String, Long>()
        val bytes = HashMap<String, Long>()
        fun bits(k: String, n: Int) { bits.merge(k, n.toLong(), Long::plus) }
        fun bytes(k: String, n: Int) { bytes.merge(k, n.toLong(), Long::plus) }
        fun total(): Map<String, Double> {
            val all = HashMap<String, Double>()
            bits.forEach { (k, v) -> all.merge(k, v / 8.0, Double::plus) }
            bytes.forEach { (k, v) -> all.merge(k, v.toDouble(), Double::plus) }
            return all
        }
    }

    @Test fun budget() {
        org.junit.jupiter.api.Assumptions.assumeTrue(askedFor(), "run alone, by name")
        val rnd = Random(1)
        val ps = ArrayList<Player>()
        val ns = (0 until 60).map { NPC(listOf(1, 2, 3, 41)[it % 4], town.transform(rnd.nextInt(48), rnd.nextInt(48), 0)).also { n -> n.init() } }
        for (crowd in listOf(250, 1_000, 2_000, 3_000)) {
            while (ps.size < crowd) ps += TestUtils.getMockPlayer("budget${ps.size}").also { it.location = town.transform(rnd.nextInt(48), rnd.nextInt(48), 0); dress(rnd, it, all = true); client(rnd, it) }
            repeat(60) { tick(rnd, ps, ns, null, emptyMap()) } // views fill and the first sights pass
            val dir = File("target/streams/$crowd").apply { deleteRecursively(); mkdirs() }
            val sampled = (0 until SAMPLE).map { ps[it * crowd / SAMPLE] }
            val outs = IdentityHashMap<Player, DataOutputStream>().apply { sampled.forEachIndexed { i, p -> put(p, DataOutputStream(File(dir, "o$i.bin").outputStream().buffered())) } }
            val tally = Tally()
            repeat(TICKS) { tick(rnd, ps, ns, tally, outs) }
            outs.values.forEach { it.close() }
            val per = ps.size.toDouble() * TICKS
            val rows = tally.total().entries.sortedByDescending { it.value }
            val sum = rows.sumOf { it.value }
            say("clients' capabilities \"$CAPS\"")
            say("$crowd players in a town: ${"%.1f".format(sum / per)} B a player a tick (${"%.0f".format(sum / per * 2.5)} B/s at Express's 400 ms), views ${ps.sumOf { it.renderInfo.localPlayers.size } / ps.size} players, ${ps.sumOf { it.renderInfo.localNPCs.size } / ps.size} NPCs")
            for ((k, v) in rows) say("$crowd | $k | ${"%.2f".format(v / per)} B a tick | ${"%.1f".format(100 * v / sum)}%")
        }
    }

    /** RenderBenchTest's tick of the town, then the render, its accounting into [tally] (none while views fill) and the
     *  [outs]' streams. */
    private fun tick(rnd: Random, ps: List<Player>, ns: List<NPC>, tally: Tally?, outs: Map<Player, DataOutputStream>) {
        for (p in ps) {
            p.walkingQueue.reset()
            if (rnd.nextInt(3) == 0) { p.walkingQueue.setRunning(rnd.nextBoolean()); p.walkingQueue.addPath(clamp(p.location.x + rnd.nextInt(-2, 3), town.x), clamp(p.location.y + rnd.nextInt(-2, 3), town.y)) }
            p.walkingQueue.update()
            if (rnd.nextInt(20) == 0) p.updateMasks.register(EntityFlag.Chat, ChatMessage(p, (0 until rnd.nextInt(2, 8)).joinToString(" ") { WORDS.random(rnd) }, 0, 0))
            if (rnd.nextInt(10) == 0) p.updateMasks.register(EntityFlag.Animate, Animation(rnd.nextInt(800, 900), 0))
            if (rnd.nextInt(20) == 0) p.updateMasks.register(EntityFlag.PrimaryHit, HitMark(rnd.nextInt(10), 1, p))
            if (rnd.nextInt(100) == 0) dress(rnd, p, all = false)
        }
        for (n in ns) {
            n.walkingQueue.reset()
            if (rnd.nextInt(4) == 0) n.walkingQueue.addPath(clamp(n.location.x + rnd.nextInt(-2, 3), town.x), clamp(n.location.y + rnd.nextInt(-2, 3), town.y))
            n.walkingQueue.update()
        }
        for (p in ps) if (p.playerFlags.isUpdateSceneGraph) p.updateSceneGraph(false) // Player.update's
        val before = if (tally == null) null else ps.map { p ->
            val stamps = IdentityHashMap<Player, Long>()
            for (o in RegionManager.getLocalPlayers(p.location, 17)) stamps[o] = p.renderInfo.getAppearanceStamp(o.index)
            Before(ArrayList(p.renderInfo.localPlayers), ArrayList(p.renderInfo.localNPCs), stamps)
        }
        RenderPass.begin()
        ps.forEach { RenderPass.add(it, false) }
        RenderPass.end()
        if (tally != null) {
            val blocks = HashMap<Pair<Entity, Int>, Map<String, Int>>()
            ps.forEachIndexed { i, p -> account(p, before!![i], tally, blocks) }
        }
        ps.forEach { it.reset() }
        ns.forEach { it.reset() }
        for (p in ps) {
            val session = p.session as MockSession
            if (tally != null) for (pk in session.receivedPackets) {
                tally.bytes("packet framing (opcode, length)", frame(pk))
                if (pk.opcode != 225 && pk.opcode != 32) tally.bytes("other packets: opcode ${pk.opcode}", pk.payload.size)
            }
            outs[p]?.let { out ->
                val bytes = java.io.ByteArrayOutputStream()
                for (pk in session.receivedPackets) {
                    if (pk.opcode != -1) {
                        bytes.write(pk.opcode)
                        when (pk.header) {
                            PacketHeader.BYTE -> bytes.write(pk.payload.size)
                            PacketHeader.SHORT -> { bytes.write(pk.payload.size shr 8); bytes.write(pk.payload.size) }
                            else -> {}
                        }
                    }
                    bytes.write(pk.payload)
                }
                out.writeInt(bytes.size())
                bytes.writeTo(out)
            }
            session.clear()
        }
    }

    private class Before(val players: List<Player>, val npcs: List<NPC>, val stamps: Map<Player, Long>)

    private fun frame(pk: MockSession.Packet) = if (pk.opcode == -1) 0 else 1 + when (pk.header) { PacketHeader.BYTE -> 1; PacketHeader.SHORT -> 2; else -> 0 }

    /** [p]'s player and NPC updates this tick, bit by bit as PlayerRenderer and NPCRenderer wrote them. */
    private fun account(p: Player, before: Before, tally: Tally, cache: HashMap<Pair<Entity, Int>, Map<String, Int>>) {
        val session = p.session as MockSession
        // the player update
        var bits = 0
        var blockBytes = 0
        fun bits(k: String, n: Int) { tally.bits("players: $k", n); bits += n }
        fun block(e: Entity, variant: Int) {
            for ((k, v) in blocks(e, variant, p, cache)) { tally.bytes("players: $k", v); blockBytes += v }
        }
        if (p.playerFlags.isUpdateSceneGraph || p.properties.isTeleporting) bits("own movement", 21) else bits("own movement", moveBits(p))
        if (p.updateMasks.isUpdateRequired) block(p, UpdateMasks.NORMAL)
        bits("list length", 8)
        var kept = 0
        val holds = java.util.Collections.newSetFromMap(IdentityHashMap<Player, Boolean>()).apply { addAll(p.renderInfo.localPlayers) }
        for (o in before.players) {
            if (PlayerRenderer.drops(p, o) || o !in holds) { bits("removes", 3); continue } // dropped, or gave way to someone nearer
            kept++
            bits("movement", moveBits(o, options(p, o, before)))
            val options = options(p, o, before)
            if (o.updateMasks.isUpdateRequired(options)) block(o, UpdateMasks.NORMAL or options)
        }
        val now = p.renderInfo.localPlayers
        for (o in now.subList(kept, now.size)) {
            bits("adds", 29)
            val appearance = (before.stamps[o] ?: 0L) != o.updateMasks.appearanceStamp
            val options = options(p, o, before)
            if (appearance || o.updateMasks.isUpdateRequired(options) || o.updateMasks.hasSynced()) block(o, (if (appearance) UpdateMasks.SYNCED else UpdateMasks.SYNCED_NO_APPEARANCE) or options)
        }
        if (blockBytes > 0) bits("list end and padding", 14)
        tally.bits("players: list end and padding", (8 - bits % 8) % 8)
        assertEquals(session.getPacketsWithOpcode(225).single().size, (bits + 7) / 8 + blockBytes, "${p.name}'s player update, accounted")
        // the NPC update
        bits = 0
        blockBytes = 0
        fun nbits(k: String, n: Int) { tally.bits("NPCs: $k", n); bits += n }
        fun nblock(e: Entity, variant: Int) {
            for ((k, v) in blocks(e, variant, p, cache)) { tally.bytes("NPCs: $k", v); blockBytes += v }
        }
        nbits("list length", 8)
        kept = 0
        for (n in before.npcs) {
            if (NPCRenderer.drops(p, n)) { nbits("removes", 3); continue }
            kept++
            nbits("movement", moveBits(n))
            if (n.updateMasks.isUpdateRequired) nblock(n, UpdateMasks.NORMAL)
        }
        val nowN = p.renderInfo.localNPCs
        for (n in nowN.subList(kept, nowN.size)) {
            nbits("adds", 44)
            if (n.updateMasks.isUpdateRequired || n.updateMasks.hasSynced()) nblock(n, UpdateMasks.SYNCED)
        }
        if (blockBytes > 0) nbits("list end and padding", 15)
        tally.bits("NPCs: list end and padding", (8 - bits % 8) % 8)
        assertEquals(session.getPacketsWithOpcode(32).single().size, (bits + 7) / 8 + blockBytes, "${p.name}'s NPC update, accounted")
    }

    /** PlayerRenderer's options for [o]'s blocks to [p]: without the chat [p]'s filter hides. */
    private fun options(p: Player, o: Player, before: Before) = PlayerRenderer.lookOptions(p, o, before.stamps[o] ?: 0L) or if (p !== o && core.game.world.update.ChatFilter.hides(p, o)) UpdateMasks.NO_CHAT else 0

    private fun moveBits(e: Entity, options: Int = 0) = when {
        e.walkingQueue.runDir != -1 -> 11
        e.walkingQueue.walkDir != -1 -> 7
        e.updateMasks.isUpdateRequired(options) -> 3
        else -> 1
    }

    private val scratch = IoBuffer(-1, PacketHeader.NORMAL)

    /** [e]'s [variant] block as [observer] got it, by kind: each flag's bytes, the appearance an add carries, and the
     *  rest (the mask header; on an add, the face it keeps). */
    private fun blocks(e: Entity, variant: Int, observer: Player, cache: HashMap<Pair<Entity, Int>, Map<String, Int>>): Map<String, Int> =
        cache.getOrPut(e to variant) {
            fun size(v: Int): Int { scratch.clear(); e.updateMasks.writeShared(observer, scratch, v); return scratch.readableBytes() }
            val total = size(variant)
            val parts = HashMap<String, Int>()
            val flags = e.updateMasks.academyFlags()
            for ((flag, context) in flags) {
                if (flag == EntityFlag.Chat && variant and UpdateMasks.NO_CHAT != 0) continue
                scratch.clear()
                EntityFlags.getFlagFor(EFlagType.of(e), flag)!!.writeToDynamic(scratch, context, observer)
                var n = scratch.readableBytes()
                if (flag == EntityFlag.Appearance && variant and UpdateMasks.LOOK_PATCH != 0) n += size(variant) - size(variant xor UpdateMasks.LOOK_PATCH) // as a patch
                parts.merge(kind(flag), n, Int::plus)
            }
            if (variant and 3 == UpdateMasks.SYNCED && e is Player && flags.none { it.first == EntityFlag.Appearance }) parts.merge("appearance", total - size(UpdateMasks.SYNCED_NO_APPEARANCE or (variant and UpdateMasks.NO_CHAT)), Int::plus) // a patch's, with LOOK_PATCH
            val rest = total - parts.values.sum()
            if (variant and 3 == UpdateMasks.NORMAL) assert(rest in 1..2) { "a block's header is a byte or two, not $rest" }
            parts.merge(if (variant and 3 == UpdateMasks.NORMAL) "block headers" else "add: block header, kept face", rest, Int::plus)
            parts
        }

    private fun kind(flag: EntityFlag) = when (flag) {
        EntityFlag.PrimaryHit, EntityFlag.SecondaryHit -> "hits"
        EntityFlag.FaceEntity, EntityFlag.FaceLocation -> "face"
        EntityFlag.Animate -> "anim"
        EntityFlag.SpotAnim -> "gfx"
        EntityFlag.Appearance -> "appearance"
        EntityFlag.Chat -> "chat"
        EntityFlag.ForceChat -> "forced chat"
        else -> flag.name
    }

    /** Gear from the common tiers in each worn slot (or, after the first, a swap of one) and random clothes' colours, so
     *  the looks differ as a real crowd's do (a mock's default look, the same for all, compresses unrealistically). */
    private fun dress(rnd: Random, p: Player, all: Boolean) {
        val slots = if (all) GEAR.keys else listOf(GEAR.keys.random(rnd))
        for (slot in slots) p.equipment.replace(if (rnd.nextInt(5) == 0) null else core.game.node.item.Item(GEAR[slot]!!.random(rnd)), slot)
        if (all) listOf(p.appearance.hair, p.appearance.torso, p.appearance.legs, p.appearance.feet, p.appearance.skin).forEach { it.changeColor(rnd.nextInt(8)) }
        p.updateAppearance()
    }

    private val GEAR = mapOf(
        0 to listOf(1153, 1155, 1157, 1159, 1161, 1163, 1169, 579, 1017, 4089, 10828, 3751),  // hats and helms
        1 to listOf(1007, 1019, 1021, 1023, 1052, 6570, 9747, 9753),                         // capes
        2 to listOf(1704, 1712, 1725, 1727, 1731, 1478),                                      // amulets
        3 to listOf(1323, 1325, 1329, 1331, 1333, 4151, 1381, 1383, 861, 841, 1305, 4587),     // weapons
        4 to listOf(1115, 1119, 1121, 1123, 1127, 1129, 1131, 577, 4091, 2503, 10551),         // bodies
        5 to listOf(1191, 1193, 1197, 1199, 1201, 1540, 3842),                                // shields
        7 to listOf(1067, 1069, 1071, 1073, 1079, 1095, 1099, 4093, 2497),                    // legs
        9 to listOf(1059, 1063, 1065, 2491, 7462),                                            // gloves
        10 to listOf(1061, 4119, 4121, 4123, 4127, 4131, 3105),                               // boots
    )

    private val WORDS = listOf("selling", "buying", "lobbies", "sharks", "rune", "pl8", "ty", "lol", "anyone", "doing",
        "barrows", "gwd", "trade", "me", "wildy", "is", "dead", "gf", "nice", "drop", "lvl", "99", "wc", "yews", "where",
        "how", "do", "i", "get", "to", "varrock", "bank", "hi", "world", "go", "follow", "cheap", "k", "m", "gp", "ea")

    /** The clients' capabilities (-Dbudget.caps, default every one: P replayed chat, L look patches; "" an older client). */
    private val CAPS = System.getProperty("budget.caps", "PL")

    /** A client with [CAPS], public chat on for most, friends-only
     *  for one in five and off for one in ten (a guess: no live numbers yet), and a few friends in the crowd. */
    private fun client(rnd: Random, p: Player) {
        p.details.rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER // a mock is an admin, whose chat always goes out
        p.session.clientInfo = core.game.node.entity.player.info.ClientInfo(0, 0, 765, 503).also { it.capabilities = CAPS }
        val r = rnd.nextInt(10)
        p.settings.setChatSettings(if (r == 0) 2 else if (r <= 2) 1 else 0, 0, 0)
        repeat(5) { val n = "budget${rnd.nextInt(3000)}"; p.communication.contacts[n] = core.game.system.communication.Contact(n) }
    }

    private fun clamp(v: Int, lo: Int) = v.coerceIn(lo, lo + 47)
}
