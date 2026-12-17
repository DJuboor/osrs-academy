package core.net

import MockPlayer
import MockSession
import TestUtils
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.RenderPass
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.ChatMessage
import core.game.world.update.flag.context.ForceMoveCtx
import core.game.world.update.flag.context.Graphics
import core.game.world.update.flag.context.HitMark
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.LinkedList
import kotlin.random.Random

/**
 * Every observer's player and NPC update packets are byte for byte what they were before a render encoded each
 * entity's blocks once and shared them (LegacyRender, the old renderers): over many ticks of a crowd that walks, runs,
 * teleports, chats, changes its look, fights, is pushed (a forced movement, drawn in each observer's own scene), turns
 * invisible and wanders in and out of view, with NPCs doing the same, and with more players in view than a list holds;
 * built on all cores (RenderPass) as a tick's render builds them.
 */
class RenderBytesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val west = Location.create(3200, 3230, 0)
    private val east = Location.create(3236, 3230, 0)

    @Test fun aCrowdThatComesAndGoes() { for (seed in 1..4) world(seed, players = 90, npcs = 25, box = 20, ticks = 50) }

    /** One square no wider than the view, nobody leaving: the views fill to 255 at ten added a tick, the rest wait. */
    @Test fun moreInViewThanAListHolds() = world(seed = 7, players = 320, npcs = 40, box = 10, ticks = 60, churn = false)

    /**
     * A crowd spread past the view's edge that stays put but for a step back and forth (the walkers and NPCs all one way
     * a tick): views fill ten a tick, and once filled nobody is dropped and added again (each add resent the player's
     * blocks): the views hold who they held, so a tick costs movement and the tick's own blocks.
     */
    @Test fun aSteadyCrowdKeepsItsViews() {
        val rnd = Random(11)
        val ps = (0 until 150).map { i -> TestUtils.getMockPlayer("st-$i").also { it.location = west.transform(rnd.nextInt(40), rnd.nextInt(40), 0) } }
        val ns = (0 until 30).map { NPC(listOf(1, 2, 3, 41)[it % 4], west.transform(rnd.nextInt(40), rnd.nextInt(40), 0)).also { n -> n.init() } }
        val walkers = ps.filterIndexed { i, _ -> i % 2 == 0 } + ns
        try {
            render(ps)
            for (p in ps) {
                val inView = ps.count { it !== p && it.location.withinDistance(p.location) }
                assertEquals(minOf(10, inView), p.renderInfo.localPlayers.size, "${p.name}'s first tick adds ten")
            }
            ps.forEach { it.reset() }
            repeat(60) { tick ->
                for (e in walkers) {
                    e.walkingQueue.reset()
                    e.walkingQueue.addPath(e.location.x + if (tick % 2 == 0) 1 else -1, e.location.y)
                    e.walkingQueue.update()
                }
                val views = ps.map { ArrayList(it.renderInfo.localPlayers) to ArrayList(it.renderInfo.localNPCs) }
                render(ps)
                if (tick >= 20) for ((i, p) in ps.withIndex()) {
                    assertEquals(views[i].first, p.renderInfo.localPlayers, "tick $tick: ${p.name}'s players")
                    assertEquals(views[i].second, p.renderInfo.localNPCs, "tick $tick: ${p.name}'s NPCs")
                }
                ps.forEach { it.reset() }
                ns.forEach { it.reset() }
            }
        } finally {
            ns.forEach { it.clear() }
            ps.forEach { it.close() }
        }
    }

    /** A player who leaves a view and comes back is added without the look its observer has (from its add or from an
     *  update in view); with it if it changed while away. */
    @Test fun aLookIsSentOnce() {
        val a = TestUtils.getMockPlayer("look-a").also { it.location = west }
        val b = TestUtils.getMockPlayer("look-b").also { it.location = west.transform(30, 0, 0) }
        fun aSees(): Int { val n = render(listOf(a, b))[0].first.size; a.reset(); b.reset(); return n }
        fun look(): Int {
            val with = core.net.packet.IoBuffer(-1, core.net.packet.PacketHeader.NORMAL)
            val without = core.net.packet.IoBuffer(-1, core.net.packet.PacketHeader.NORMAL)
            b.updateMasks.writeShared(a, with, core.game.world.update.UpdateMasks.SYNCED)
            b.updateMasks.writeShared(a, without, core.game.world.update.UpdateMasks.SYNCED_NO_APPEARANCE)
            return with.readableBytes() - without.readableBytes()
        }
        fun away() { b.location = west.transform(30, 0, 0); aSees(); assertEquals(0, a.renderInfo.localPlayers.size, "b left a's view") }
        try {
            aSees() // their own looks, out of each other's view
            b.location = west.transform(2, 0, 0)
            val first = render(listOf(a, b))[0].first.size
            val size = look()
            a.reset(); b.reset()
            assert(size > 0)
            away()
            b.location = west.transform(2, 0, 0)
            assertEquals(first - size, aSees(), "back again: added without its look")
            away()
            b.updateAppearance()
            b.reset()
            b.location = west.transform(2, 0, 0)
            assertEquals(first, aSees(), "back with a new look: added with it")
            b.updateAppearance()
            aSees() // a new look, seen in view
            away()
            b.location = west.transform(2, 0, 0)
            assertEquals(first - size, aSees(), "back after a look seen in view: added without it")
        } finally {
            a.close(); b.close()
        }
    }

    /** A full view (255) of players at its edge takes in newcomers who stand near, ten a tick, letting the farthest go. */
    @Test fun aFullViewHoldsTheNearest() {
        val rnd = Random(5)
        val me = TestUtils.getMockPlayer("near-me").also { it.location = west.transform(20, 20, 0) }
        fun ring(r: Double): Location { val a = rnd.nextDouble(0.0, 2 * Math.PI); return me.location.transform((r * Math.cos(a)).toInt(), (r * Math.sin(a)).toInt(), 0) }
        val far = (0 until 260).map { TestUtils.getMockPlayer("near-far$it").also { p -> p.location = ring(rnd.nextDouble(13.0, 14.9)) } }
        val all = ArrayList<MockPlayer>(far + me)
        try {
            repeat(30) { render(all); all.forEach { it.reset() } }
            assertEquals(255, me.renderInfo.localPlayers.size, "filled from the edge")
            val near = (0 until 20).map { TestUtils.getMockPlayer("near-near$it").also { p -> p.location = ring(rnd.nextDouble(0.0, 3.0)) } }
            all += near
            render(all); all.forEach { it.reset() }
            assertEquals(10, near.count { it in me.renderInfo.localPlayers }, "ten newcomers a tick")
            render(all); all.forEach { it.reset() }
            assert(me.renderInfo.localPlayers.containsAll(near)) { "the near ones hold places" }
            assertEquals(255, me.renderInfo.localPlayers.size)
            val view = ArrayList(me.renderInfo.localPlayers)
            repeat(3) { render(all); all.forEach { it.reset() } }
            assertEquals(view, me.renderInfo.localPlayers, "and nobody trades places after")
        } finally {
            all.forEach { it.close() }
        }
    }

    /** An NPC that comes into view is added facing what it faces, though nothing about it changed that tick. */
    @Test fun anAddedNpcKeepsItsFace() {
        val a = TestUtils.getMockPlayer("face-a").also { it.location = west.transform(30, 0, 0) }
        val plain = NPC(1, west.transform(2, 0, 0)).also { it.init() }
        val facing = NPC(1, west.transform(2, 2, 0)).also { it.init() }
        try {
            facing.faceLocation(facing.location.transform(0, 5, 0))
            render(listOf(a)); a.reset(); plain.reset(); facing.reset()
            plain.isInvisible = true
            facing.isInvisible = true
            a.location = west
            render(listOf(a)); a.reset()
            plain.isInvisible = false
            val without = render(listOf(a))[0].second.size
            a.reset()
            facing.isInvisible = false
            val with = render(listOf(a))[0].second.size
            assert(with > without + 2) { "the added NPC's update carries its face: $with bytes, $without for one without" }
        } finally {
            plain.clear(); facing.clear(); a.close()
        }
    }

    /** A player standing still keeps its viewport from render to render (MapChunkRenderer's kept view), and a ground
     *  item put down in it still reaches it as its chunk's update, once. */
    @Test fun aStillViewStillGetsItsChunksUpdates() {
        core.game.world.map.RegionChunk.dirtyListener = core.game.world.update.ChunkUpdateTracker // as a world's start sets it: a tick's end clears what it flagged
        val a = TestUtils.getMockPlayer("rbstill").also { it.location = west }
        fun areaUpdates(): Int { render(listOf(a)); a.reset(); core.game.world.update.ChunkUpdateTracker.resetAll(); return (a.session as MockSession).getPacketsWithOpcode(230).size }
        try {
            repeat(2) { areaUpdates() }
            val before = areaUpdates()
            val spot = west.transform(3, 2, 0)
            val item = core.game.node.item.GroundItem(core.game.node.item.Item(995, 10), spot)
            spot.chunk.flag(core.game.world.update.flag.chunk.ItemUpdateFlag(item, core.game.world.update.flag.chunk.ItemUpdateFlag.CONSTRUCT_TYPE))
            assertEquals(before + 1, areaUpdates(), "the item's chunk update")
            assertEquals(before, areaUpdates(), "and only once")
        } finally {
            a.close()
        }
    }

    /** In an instance at the map's corner, whose view reaches past the map's edge, nothing in view is cleared from the
     *  client as the view moves: what was put down there stays in sight. */
    @Test fun aViewPastTheMapsEdgeClearsNothingInSight() {
        val copy = core.game.world.map.build.DynamicRegion.copy(12850, Location.create(0, 0, 0))
        copy.borders = core.game.world.map.zone.ZoneBorders(0, 0, 64, 64)
        val a = TestUtils.getMockPlayer("rbedge").also { it.location = Location.create(20, 20, 0); it.renders = true }
        try {
            TestUtils.advanceTicks(2, false)
            val session = a.session as MockSession
            for (at in listOf(Location.create(20, 56, 0), Location.create(20, 20, 0), Location.create(56, 20, 0))) {
                session.clear()
                a.properties.teleportLocation = at
                TestUtils.advanceTicks(2, false)
                assertEquals(1, session.getPacketsWithOpcode(214).size, "the scene moved to $at")
                val cleared = session.getPacketsWithOpcode(112).map { (x, y) -> Location.create(at.chunkBase.x - 48 + x, at.chunkBase.y - 48 - y, 0) }
                assertEquals(emptyList<Location>(), cleared, "chunks cleared from the client, in view about $at")
            }
        } finally {
            a.close()
            copy.release()
        }
    }

    /** The first to come in sight of a sleeping region is told what its load puts up over the cache's map
     *  (object_overrides.json): the bank chest in Stealing Creation's camp, which the map has as a deposit box. */
    @Test fun theFirstToSeeASleepingRegionIsToldOfItsOverrides() {
        core.game.world.map.RegionChunk.dirtyListener = core.game.world.update.ChunkUpdateTracker
        val chest = Location.create(3138, 3628, 0)
        val a = TestUtils.getMockPlayer("rbasleep")
        try {
            assert(!chest.region.isLoaded) { "nobody has seen it yet" }
            a.location = chest.transform(-40, 0, 0) // in sight of it from the next region
            render(listOf(a))
            // LOC_ADD (179) of the chest, as ConstructScenery writes it
            val put = listOf(179, (10 shl 2 or 1) + 128, (chest.chunkOffsetX shl 4) or chest.chunkOffsetY, 4483 shr 8, (4483 and 0xff) + 128).map { it.toByte() }
            assert((a.session as MockSession).getPacketsWithOpcode(230).any { p -> p.toList().windowed(put.size).any { it == put } }) { "told of the chest as it comes in sight" }
        } finally {
            a.close()
        }
    }

    /**
     * Still views' chunk updates built on the render's threads (MapChunkRenderer.built) are the packets each player is
     * sent when its render comes to them one at a time: a crowd mostly standing, some stepping (their views rebuilt), with
     * ground items put down and taken up about them every tick, some dropped by one of them (which he alone
     * is sent). Each tick, what is built ahead for each still view is the chunk updates it is then sent, renders one by one
     * and renders that take what was built alike.
     */
    @Test fun stillViewsChunkUpdatesBuiltAheadAreTheOnesSentOneByOne() {
        core.game.world.map.RegionChunk.dirtyListener = core.game.world.update.ChunkUpdateTracker
        val rnd = Random(3)
        val ps = (0 until 40).map { i -> TestUtils.getMockPlayer("rbchunk$i").also { it.location = west.transform(rnd.nextInt(24), rnd.nextInt(24), 0) } }
        var compared = 0
        try {
            repeat(60) { tick ->
                for (p in ps) if (rnd.nextInt(10) == 0) { p.walkingQueue.reset(); p.walkingQueue.addPath(p.location.x + rnd.nextInt(-9, 10), p.location.y + rnd.nextInt(-9, 10)); p.walkingQueue.update() }
                repeat(rnd.nextInt(1, 6)) {
                    val spot = west.transform(rnd.nextInt(-20, 44), rnd.nextInt(-20, 44), 0)
                    val dropper = if (rnd.nextBoolean()) ps.random(rnd) else null
                    val item = if (dropper != null) core.game.node.item.GroundItem(core.game.node.item.Item(995, rnd.nextInt(1, 100)), spot, dropper) else core.game.node.item.GroundItem(core.game.node.item.Item(1511), spot)
                    val type = if (rnd.nextBoolean()) core.game.world.update.flag.chunk.ItemUpdateFlag.CONSTRUCT_TYPE else core.game.world.update.flag.chunk.ItemUpdateFlag.REMOVE_TYPE
                    spot.chunk.flag(core.game.world.update.flag.chunk.ItemUpdateFlag(item, type))
                }
                ps.forEach { (it.session as MockSession).clear() }
                val built = ps.map { core.game.world.update.MapChunkRenderer.built(it)?.map { b -> b.array().copyOf(b.readableBytes()).toList() } }
                core.game.world.update.MapChunkRenderer.ahead = tick % 2 == 0 // the render takes them on even ticks, builds its own on odd
                RenderPass.begin()
                ps.forEach { RenderPass.add(it, false) }
                RenderPass.end()
                core.game.world.update.MapChunkRenderer.ahead = true
                if (tick >= 5) for ((i, p) in ps.withIndex()) { // the first ticks load the regions about them, which rebuilds views
                    val want = built[i]?.takeIf { it.isNotEmpty() } ?: continue
                    assertEquals(want, (p.session as MockSession).getPacketsWithOpcode(230).map { it.toList() }, "tick $tick: ${p.name}'s chunk updates")
                    compared++
                }
                ps.forEach { it.reset() }
                core.game.world.update.ChunkUpdateTracker.resetAll()
            }
        } finally {
            ps.forEach { it.close() }
            core.game.world.update.MapChunkRenderer.ahead = true
        }
        assert(compared > 300) { "still views with chunk updates built ahead ($compared)" }
    }

    /** A tick's end, its resets on all cores (UpdateSequence.end), clears every player's and NPC's flags and sends each
     *  player whose hitpoints changed one hitpoints update. */
    @Test fun aTicksEndResetsEveryoneOnAllCores() {
        val ps = (0 until 64).map { i -> TestUtils.getMockPlayer("rbreset$i").also { it.location = west.transform(i % 8, i / 8, 0) } }
        val ns = (0 until 40).map { NPC(1, west.transform(it % 8, 10 + it / 8, 0)).also { n -> n.init() } }
        try {
            core.net.packet.PacketWriteQueue.flush() // their logins' packets out of the way
            ps.forEachIndexed { i, p ->
                (p.session as MockSession).clear()
                p.updateMasks.register(EntityFlag.Animate, Animation(808))
                p.playerFlags.isUpdateSceneGraph = true
                p.skills.isLifepointsUpdate = i % 2 == 0
            }
            ns.forEach { it.updateMasks.register(EntityFlag.Animate, Animation(808)) }
            core.game.world.update.UpdateSequence().apply { playersList = ps; npcList = ns }.end()
            core.net.packet.PacketWriteQueue.flush()
            ps.forEachIndexed { i, p ->
                assertEquals(false, p.updateMasks.isUpdateRequired, "${p.name}'s flags")
                assertEquals(false, p.playerFlags.isUpdateSceneGraph, "${p.name}'s scene flag")
                assertEquals(p.location, p.renderInfo.lastLocation, "${p.name}'s last tile")
                assertEquals(if (i % 2 == 0) 1 else 0, (p.session as MockSession).getPacketsWithOpcode(38).size, "${p.name}'s hitpoints update")
            }
            ns.forEach { assertEquals(false, it.updateMasks.isUpdateRequired, "NPC ${it.index}'s flags") }
        } finally {
            ns.forEach { it.clear() }
            ps.forEach { it.close() }
        }
    }

    /** A still view is kept while regions load elsewhere in the world (a boss room made: each rebuilt every player's
     *  view that tick) and while the clipping under it changes (a tree felled), and rebuilt when a region under it
     *  loads, unloads or has a chunk replaced. */
    @Test fun aStillViewIsKeptWhileRegionsLoadElsewhere() {
        val a = TestUtils.getMockPlayer("rbkept").also { it.location = west }
        try {
            repeat(2) { render(listOf(a)); a.reset() }
            val kept = a.playerFlags.viewRegions
            val loads = core.game.world.map.Region.loads
            core.game.world.map.build.DynamicRegion.create(9033)
            assert(core.game.world.map.Region.loads > loads) { "the room's region loaded" }
            render(listOf(a)); a.reset()
            assert(kept === a.playerFlags.viewRegions) { "a region loaded elsewhere rebuilt the view" }
            core.game.world.map.RegionManager.addClippingFlag(0, west.x + 2, west.y + 2, false, 0x100)
            core.game.world.map.RegionManager.removeClippingFlag(0, west.x + 2, west.y + 2, false, 0x100)
            render(listOf(a)); a.reset()
            assert(kept === a.playerFlags.viewRegions) { "a tile reclipped under the view rebuilt it" }
            core.game.world.map.RegionManager.regionChanged(west.regionId)
            render(listOf(a)); a.reset()
            assert(kept !== a.playerFlags.viewRegions) { "a region changed under the view left it as it was" }
        } finally {
            a.close()
        }
    }

    private fun world(seed: Int, players: Int, npcs: Int, box: Int, ticks: Int, churn: Boolean = true) {
        val rnd = Random(seed)
        fun near() = (if (churn && rnd.nextBoolean()) east else west).transform(rnd.nextInt(box), rnd.nextInt(box), 0)
        val ps = (0 until players).map { i -> TestUtils.getMockPlayer("rb$seed-$i").also { it.location = near() } }
        val ns = (0 until npcs).map { NPC(listOf(1, 2, 3, 41)[it % 4], near()).also { n -> n.init() } }
        chatFilters(rnd, ps)
        try {
            repeat(ticks) { tick ->
                act(rnd, ps, ns, ::near, churn)
                val before = ps.map { State(it) }
                val legacy = ps.map { LegacyRender.players(it) to LegacyRender.npcs(it) }
                val legacyAfter = ps.map { State(it) }
                ps.zip(before).forEach { (p, s) -> s.restore(p) }
                val now = render(ps)
                for ((i, p) in ps.withIndex()) {
                    assertArrayEquals(legacy[i].first, now[i].first, "seed $seed tick $tick: ${p.name}'s player update")
                    assertArrayEquals(legacy[i].second, now[i].second, "seed $seed tick $tick: ${p.name}'s NPC update")
                    assertEquals(legacyAfter[i], State(p), "seed $seed tick $tick: ${p.name}'s view after")
                }
                ps.forEach { it.reset() }
                ns.forEach { it.reset() }
            }
            if (players > 255) assertEquals(255, ps.maxOf { it.renderInfo.localPlayers.size }, "some views filled")
        } finally {
            ns.forEach { it.clear() }
            ps.forEach { it.close() }
        }
    }

    /** The crowd on clients old and new (taking replayed chat, look patches, both), with public filters on, friends,
     *  off and "show", some friends and some ignored: the blocks without the chat or with a patched look, shared, must
     *  be what each observer's encoding writes. */
    private fun chatFilters(rnd: Random, ps: List<Player>) {
        for (p in ps) {
            if (rnd.nextInt(5) != 0) p.details.rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER // a crown's chat always goes out
            p.session.clientInfo = core.game.node.entity.player.info.ClientInfo(0, 0, 765, 503).also { it.capabilities = listOf("", "P", "L", "PL").random(rnd) }
            p.settings.setChatSettings(rnd.nextInt(4), 0, 0)
            repeat(3) { ps.random(rnd).name.let { n -> p.communication.contacts[n] = core.game.system.communication.Contact(n) } }
            if (rnd.nextInt(4) == 0) p.communication.blocked += ps.random(rnd).name
        }
    }

    /**
     * Public chat a filter hides is not sent, and the chat box gets it back when the filter shows it: off, a friend and
     * a stranger talk (no chat in the updates); friends: the friend's lines come back, oldest first; on: the
     * stranger's. A client that cannot take them back gets every line as before.
     */
    @Test fun hiddenChatComesBackWhenShown() {
        val me = TestUtils.getMockPlayer("chat-me", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).also { it.location = west }
        val friend = TestUtils.getMockPlayer("chat-friend", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).also { it.location = west.transform(1, 0, 0) }
        val stranger = TestUtils.getMockPlayer("chat-stranger", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).also { it.location = west.transform(2, 0, 0) }
        val old = TestUtils.getMockPlayer("chat-old", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).also { it.location = west.transform(0, 1, 0) }
        val all = listOf(me, friend, stranger, old)
        fun tick(): List<Pair<ByteArray, ByteArray>> = render(all).also { all.forEach { it.reset() } }
        fun replays() = core.net.packet.PacketWriteQueue.flush().let { (me.session as MockSession).receivedPackets }.filter { it.opcode == 70 }.map { String(it.payload, Charsets.ISO_8859_1).trimEnd('\u0000') }
        try {
            me.session.clientInfo = core.game.node.entity.player.info.ClientInfo(0, 0, 765, 503).also { it.capabilities = "P" }
            me.communication.contacts[friend.name] = core.game.system.communication.Contact(friend.name)
            listOf(me, old).forEach { it.settings.setChatSettings(2, 0, 0) }
            tick()
            val quiet = tick()
            friend.updateMasks.register(EntityFlag.Chat, ChatMessage(friend, "hi from a friend", 0, 0))
            stranger.updateMasks.register(EntityFlag.Chat, ChatMessage(stranger, "hi from a stranger", 0, 0))
            val talk = tick()
            assertEquals(quiet[0].first.size, talk[0].first.size, "off: no chat in my update")
            assert(talk[3].first.size > quiet[3].first.size + 20) { "an older client gets the lines as before" }
            stranger.updateMasks.register(EntityFlag.Chat, ChatMessage(stranger, "still here", 0, 0))
            tick()
            core.net.packet.PacketWriteQueue.flush(); (me.session as MockSession).clear()
            me.settings.updateChatSettings(1, 0, 0)
            assertEquals(listOf("hi from a friend"), replays().map { it.substringAfterLast(':') }, "friends: the friend's line")
            core.net.packet.PacketWriteQueue.flush(); (me.session as MockSession).clear()
            me.settings.updateChatSettings(0, 0, 0)
            val back = replays()
            assertEquals(listOf("hi from a stranger", "still here"), back.map { it.substringAfterLast(':') }, "on: the stranger's, in order")
            assert(back.all { it.startsWith(core.game.world.update.ChatFilter.MARK) })
            assertEquals(core.tools.StringUtils.stringToLong(stranger.username).toString(), back[0].split(':')[3])
        } finally {
            all.forEach { it.close() }
        }
    }

    /**
     * A look that changes in view goes to a client that takes patches as a patch of the look it holds, a few bytes
     * where the whole look was ~45: what the patch rebuilds from the look last sent (as the client's AcademyLook.patch does) is
     * the whole look byte for byte, and an older client still gets the whole look.
     */
    @Test fun aChangedLookGoesAsAPatch() {
        val regular = core.game.node.entity.player.info.Rights.REGULAR_PLAYER
        val me = TestUtils.getMockPlayer("look-me", rights = regular).also { it.location = west }
        val old = TestUtils.getMockPlayer("look-old", rights = regular).also { it.location = west.transform(0, 2, 0) }
        val b = TestUtils.getMockPlayer("look-b", rights = regular).also { it.location = west.transform(2, 1, 0) }
        val all = listOf(me, old, b)
        fun tick() = render(all).also { all.forEach { it.reset() } }
        fun look() = b.updateMasks.lastLook!! // the look as last sent
        try {
            me.session.clientInfo = core.game.node.entity.player.info.ClientInfo(0, 0, 765, 503).also { it.capabilities = "L" }
            tick(); tick()
            for ((slot, item) in listOf(3 to 1333, 4 to 1127, 3 to 4151, 0 to 1163, 3 to -1)) {
                val held = look()
                b.equipment.replace(if (item < 0) null else core.game.node.item.Item(item), slot)
                b.updateAppearance()
                val packets = tick()
                val whole = look()
                val patch = core.game.world.update.UpdateMasks.lookPatch(held, whole)
                assertArrayEquals(whole.copyOfRange(1, whole.size), rebuild(held.copyOfRange(1, held.size), patch), "slot $slot: the patch rebuilds the look")
                assertEquals(whole.size - patch.size, packets[1].first.size - packets[0].first.size, "slot $slot: the patch went to the new client, the whole look to the old")
                assert(patch.size < 30) { "slot $slot: a patch of ${patch.size} bytes" }
            }
        } finally {
            all.forEach { it.close() }
        }
    }

    /** the client's AcademyLook.patch, as the client applies a patch to the look it holds. */
    private fun rebuild(held: ByteArray, patch: ByteArray): ByteArray {
        val start = patch[1].toInt() and 0xff
        val dropped = patch[2].toInt() and 0xff
        val put = patch[3].toInt() and 0xff
        val end = held.size - start - dropped
        return held.copyOfRange(0, start) + patch.copyOfRange(4, 4 + put) + held.copyOfRange(held.size - end, held.size)
    }

    /** The render under test, as UpdateSequence.run runs it: one frame's shared blocks, every observer's packets built
     *  on the render's threads and sent in order. */
    private fun render(ps: List<Player>): List<Pair<ByteArray, ByteArray>> {
        ps.forEach { (it.session as MockSession).clear() }
        RenderPass.begin()
        ps.forEach { RenderPass.add(it, false) }
        RenderPass.end()
        return ps.map { p -> (p.session as MockSession).let { it.getPacketsWithOpcode(225).single() to it.getPacketsWithOpcode(32).single() } }
    }

    /** A tick's doings: steps, runs, teleports and the flags a crowd raises. */
    private fun act(rnd: Random, ps: List<Player>, ns: List<NPC>, near: () -> Location, churn: Boolean) {
        for (p in ps) {
            p.walkingQueue.reset()
            when (if (churn) rnd.nextInt(20) else rnd.nextInt(6)) {
                in 0..5 -> { p.walkingQueue.setRunning(rnd.nextBoolean()); val to = if (churn) p.location.transform(rnd.nextInt(-3, 4), rnd.nextInt(-3, 4), 0) else near(); p.walkingQueue.addPath(to.x, to.y) }
                6 -> { p.location = near(); p.properties.isTeleporting = true }
                7 -> p.isInvisible = !p.isInvisible
                8 -> p.playerFlags.isUpdateSceneGraph = true
            }
            p.walkingQueue.update()
            val m = p.updateMasks
            if (rnd.nextInt(8) == 0) m.register(EntityFlag.Chat, ChatMessage(p, "hello ${rnd.nextInt(1000)} from ${p.name}", rnd.nextInt(0, 0x0b00), 0))
            if (rnd.nextInt(15) == 0) p.updateAppearance()
            if (rnd.nextInt(6) == 0) m.register(EntityFlag.Animate, Animation(rnd.nextInt(800, 900), rnd.nextInt(3)))
            if (rnd.nextInt(10) == 0) m.register(EntityFlag.SpotAnim, Graphics(rnd.nextInt(80, 90), rnd.nextInt(100), rnd.nextInt(5)))
            if (rnd.nextInt(6) == 0) m.register(EntityFlag.PrimaryHit, HitMark(rnd.nextInt(30), rnd.nextInt(3), p))
            if (rnd.nextInt(12) == 0) m.register(EntityFlag.SecondaryHit, HitMark(rnd.nextInt(30), rnd.nextInt(3), p))
            if (rnd.nextInt(10) == 0) m.register(EntityFlag.FaceEntity, if (rnd.nextBoolean()) ps.random(rnd) else ns.random(rnd))
            if (rnd.nextInt(10) == 0) m.register(EntityFlag.FaceLocation, p.location.transform(1, 1, 0))
            if (rnd.nextInt(14) == 0) m.register(EntityFlag.ForceChat, "shout ${rnd.nextInt(100)}")
            if (rnd.nextInt(20) == 0) m.register(EntityFlag.ForceMove, ForceMoveCtx(p.location, p.location.transform(2, 0, 0), 0, 30, Direction.EAST))
        }
        for (n in ns) {
            n.walkingQueue.reset()
            when (if (churn) rnd.nextInt(12) else rnd.nextInt(4)) {
                in 0..3 -> { n.walkingQueue.setRunning(rnd.nextBoolean()); val to = if (churn) n.location.transform(rnd.nextInt(-3, 4), rnd.nextInt(-3, 4), 0) else near(); n.walkingQueue.addPath(to.x, to.y) }
                4 -> n.properties.isTeleporting = true
                5 -> n.isInvisible = !n.isInvisible
            }
            n.walkingQueue.update()
            val m = n.updateMasks
            if (rnd.nextInt(6) == 0) m.register(EntityFlag.Animate, Animation(rnd.nextInt(800, 900), 0))
            if (rnd.nextInt(6) == 0) m.register(EntityFlag.PrimaryHit, HitMark(rnd.nextInt(30), rnd.nextInt(3), n))
            if (rnd.nextInt(10) == 0) m.register(EntityFlag.SpotAnim, Graphics(rnd.nextInt(80, 90), 0, 0))
            if (rnd.nextInt(10) == 0) m.register(EntityFlag.FaceEntity, ps.random(rnd))
            if (rnd.nextInt(14) == 0) m.register(EntityFlag.ForceChat, "npc ${rnd.nextInt(100)}")
        }
    }

    /** What a render changes of an observer: who it holds in view and the appearances it has. */
    private data class State(val players: List<Player>, val npcs: List<NPC>, val stamps: List<Long>) {
        constructor(p: Player) : this(ArrayList(p.renderInfo.localPlayers), ArrayList(p.renderInfo.localNPCs),
            p.renderInfo.appearanceStamps.toList().dropLastWhile { it == 0L })

        fun restore(p: Player) {
            p.renderInfo.localPlayers = LinkedList(players)
            p.renderInfo.localNPCs = LinkedList(npcs)
            for (i in p.renderInfo.appearanceStamps.indices) p.renderInfo.setAppearanceStamp(i, stamps.getOrElse(i) { 0L })
        }
    }
}
