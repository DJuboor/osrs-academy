package tests

import MockPlayer
import MockSession
import PitCollapse
import TestUtils
import content.quest.dwarfcannon.CannonTimer
import content.quest.dwarfcannon.DMCHandler
import content.skill.hunter.HunterManager
import content.skill.hunter.Traps
import content.system.groupfinder.GroupFinder
import core.auth.AuthResponse
import core.auth.UserAccountInfo
import core.api.registerTimer
import core.api.spawnTimer
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.PlayerDetails
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.system.timer.TimerRegistry
import core.game.system.timer.impl.PoisonImmunity
import core.game.system.timer.impl.Skulled
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.game.world.update.MapChunkRenderer
import core.game.world.update.NPCRenderer
import core.game.world.update.PlayerRenderer
import core.net.packet.PacketWriteQueue
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Login
import core.net.packet.`in`.LoginInfo
import core.net.packet.`in`.Packet
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.agent.Mcp
import platform.live.Access
import platform.live.Handover
import platform.live.Watch
import platform.relay.Crossing
import platform.relay.Passage

/** A player goes from one server to another while they play (platform.relay.Passage); here both are this one. */
class PassageTest {
    companion object { init { TestUtils.preTestSetup(); for (t in listOf(Skulled(), PoisonImmunity(), CannonTimer())) if (TimerRegistry.getTimerInstance(t.identifier) == null) TimerRegistry.registerTimer(t) } }

    private val here = ArrayList<Player>()
    private val npcs = ArrayList<NPC>()
    private fun player(name: String, at: Location = Location.create(3222, 3218, 0)): Player =
        TestUtils.getMockPlayer(name).also { it.location = at; it.details.saveParsed = true; here += it; TestUtils.advanceTicks(4, false) }

    /** [ps] packed, gone and arrived, by way of the text that goes between the servers. */
    private fun move(vararg ps: Player): List<Player> {
        val texts = ps.map { Passage.pack(it).toJSONString() }
        ps.forEach { Passage.gone(it); here -= it }
        return Passage.arrive(texts.map { JSONParser().parse(it) as JSONObject }) { MockSession() }.also { here += it }
    }

    private fun save(p: Player) = JSONParser().parse(PlayerSaver(p).populate().toJSONString()) as JSONObject
    private fun sent(p: Player): List<Int> { PacketWriteQueue.flush(); return (p.session as MockSession).receivedPackets.map { it.opcode } }

    @AfterEach fun after() {
        here.forEach { p -> if (p is MockPlayer) p.close() else { p.details.saveParsed = false; Passage.gone(p) } }
        npcs.forEach { it.clear() }
    }

    @Test fun whatASaveHoldsIsTheSameThereAndTheOldServerWritesItNoMore() {
        val p = player("pass_save").also { (it as MockPlayer).relog() } // in the world as a login leaves one: the music of where they stand, unlocked
        p.inventory.add(Item(995, 12_345)); p.inventory.add(Item(4151)); p.bank.add(Item(379, 77))
        p.skills.addExperience(Skills.MINING, 5_000.0)
        val before = save(p)
        val (q) = move(p)
        val after = save(q)
        fun plain(v: Any?) = if (v is List<*>) v.map { "$it" }.sorted() else v // a set's order is its own
        for (k in before.keys) assertEquals(plain(before[k]), plain(after[k]), "$k")
        assertEquals(before.keys, after.keys)
        assertNull(PlayerSaver(p).render(), "the one who left has no save here")
        assertSame(q, Repository.getPlayerByName("pass_save"))
        assertEquals(1, Repository.players.count { it.name == "pass_save" })
    }

    @Test fun aCharacterAnAiPlaysIsOutAndSavedAtOnceWhateverItIsIn() {
        core.auth.Auth.storageProvider = core.storage.InMemoryStorageProvider()
        val p = player("pass_ai"); here -= p
        p.inventory.add(Item(995, 777)); p.properties.combatPulse.lastReceivedAttack = GameWorld.ticks; p.lock(50)
        Repository.disconnectionQueue.now(p)
        assertNull(Repository.getPlayerByName("pass_ai"))
        assertFalse("pass_ai" in Repository.disconnectionQueue || "pass_ai" in Repository.disconnectionQueue.pendingSaves)
        assertTrue("\"777\"" in java.io.File(core.ServerConstants.PLAYER_SAVE_PATH + "pass_ai.json").readText())
    }

    @Test fun whatASaveLeavesOutComesToo() {
        val p = player("pass_live")
        p.skills.setStaticLevel(Skills.PRAYER, 99); p.skills.prayerPoints = 61.5
        assertTrue(p.prayer.toggle(PrayerType.PROTECT_FROM_MELEE))
        registerTimer(p, spawnTimer("skulled", 500)); TestUtils.advanceTicks(2, false)
        p.setAttribute("some:tick", GameWorld.ticks + 9); p.setAttribute("some:place", Location.create(1, 2, 0))
        p.clocks[3] = GameWorld.ticks + 5
        p.bankPinManager.javaClass.getDeclaredField("pin").also { it.isAccessible = true }.set(p.bankPinManager, "1234"); p.bankPinManager.isUnlocked = true
        p.settings.runEnergy = 41.25; p.settings.isSpecialToggled = true
        val prayer = p.skills.prayerPoints // it has drained since
        registerTimer(p, spawnTimer("poison:immunity", 40)) // this tick's: its first run is not set yet
        val timers = p.timers.activeTimers.map { it.identifier to it.nextExecution }
        val (q) = move(p)
        assertEquals(p.index, q.index)
        assertEquals(listOf(PrayerType.PROTECT_FROM_MELEE), q.prayer.active.toList())
        assertEquals(p.appearance.headIcon, q.appearance.headIcon); assertEquals(p.appearance.skullIcon, q.appearance.skullIcon)
        assertEquals(prayer, q.skills.prayerPoints); assertEquals(41.25, q.settings.runEnergy); assertTrue(q.settings.isSpecialToggled)
        assertTrue(timers.any { it.first == "skulled" })
        assertEquals(p.timers.newTimers.map { it.identifier }, q.timers.newTimers.map { it.identifier }); assertEquals(1, q.timers.newTimers.size)
        assertEquals(timers.toSet(), q.timers.activeTimers.map { it.identifier to it.nextExecution }.toSet())
        assertEquals(p.getAttribute("some:tick", 0), q.getAttribute("some:tick", 1)); assertEquals(Location.create(1, 2, 0), q.getAttribute("some:place", null))
        assertArrayEquals(p.clocks, q.clocks)
        assertTrue(q.bankPinManager.hasPin() && q.bankPinManager.isUnlocked, "no PIN asked twice")
        assertEquals(p.varpMap, q.varpMap)
    }

    @Test fun theirClientIsSentNothingOfALoginAndHoldsWhoItHeld() {
        val at = Location.create(3222, 3218, 0)
        val p = player("pass_one", at); val o = player("pass_two", at.transform(1, 0, 0))
        val n = NPC.create(1, at.transform(0, 2, 0)).also { it.init(); it.isActive = true; it.walkRadius = 0; npcs += it }
        for (x in listOf(p, o)) MapChunkRenderer.render(x, false) // a mock has drawn no map
        repeat(2) { PlayerRenderer.build(p); NPCRenderer.build(p) }
        assertTrue(o in p.renderInfo.localPlayers && n in p.renderInfo.localNPCs)
        val held = p.renderInfo.localPlayers.map { it.index } to p.renderInfo.localNPCs.map { it.index }
        val (q, r) = move(p, o)
        assertEquals(emptyList<Int>(), sent(q), "nothing of a login, and no chunk drawn again")
        assertEquals(held, q.renderInfo.localPlayers.map { it.index } to q.renderInfo.localNPCs.map { it.index })
        assertTrue(r in q.renderInfo.localPlayers && n in q.renderInfo.localNPCs)
        // the update after: nobody new, nobody gone, no look sent again
        assertEquals((1 + 8 + q.renderInfo.localPlayers.size + 7) shr 3, PlayerRenderer.build(q).readableBytes(), "an update with nothing in it")
        TestUtils.advanceTicks(12, false)
        println("sent in the ticks after: ${sent(q)}")
    }

    /** A connection a watch reads as it does a real one's. */
    private class Client : MockSession() {
        override fun write(context: Any, instant: Boolean) { if (!Watch.intercept(this, context)) super.write(context, instant) }
    }

    @Test fun whatTheirClientShowsIsKnownThereForTheNextClient() {
        val p = player("pass_shown")
        p.details.session = Client().also { it.clientInfo = p.session.clientInfo }
        p.packetDispatch.sendString("as it is now", 182, 0)
        val was = Watch.carried(p)
        assertTrue(was.any { it[5] == 182 && "as it is now" in String(java.util.Base64.getDecoder().decode(it[3] as String)) })
        val text = Passage.pack(p).toJSONString()
        Passage.gone(p); here -= p
        val (q) = Passage.arrive(listOf(JSONParser().parse(text) as JSONObject)) { Client() }.also { here += it }
        // each text carries the count of its sender's packets, which nothing reads: not its bytes, but which and how long
        fun what(v: List<List<Any?>>) = v.map { listOf(it[0], it[1], it[2], (it[3] as String).length, it[4], it[5]) }
        val now = Watch.carried(q)
        assertEquals(what(was), what(now))
        assertTrue(now.any { it[5] == 182 && "as it is now" in String(java.util.Base64.getDecoder().decode(it[3] as String)) })
    }

    @Test fun oneWhoIsNotHereIsGoneFromTheClientsListAtTheNextUpdate() {
        val at = Location.create(3222, 3218, 0)
        val p = player("pass_alone", at); val o = player("pass_stays", at.transform(1, 0, 0))
        repeat(2) { PlayerRenderer.build(p) }
        val text = Passage.pack(p).toJSONString()
        Passage.gone(p); here -= p
        o.isActive = false; Repository.players.remove(o)
        val (q) = Passage.arrive(listOf(JSONParser().parse(text) as JSONObject)) { MockSession() }.also { here += it }
        assertEquals(listOf(o.index), q.renderInfo.localPlayers.map { it.index }, "the client counts them")
        PlayerRenderer.build(q)
        assertTrue(q.renderInfo.localPlayers.isEmpty())
    }

    /** The numbers [p]'s client lets go of and takes in by its next update. */
    private fun next(p: Player): Pair<List<Int>, List<Int>> = PlayerRenderer.view(p).let { v -> p.renderInfo.localPlayers.filter { v.isGone(it) }.map { it.index } to v.adds.map { it.index } }

    @Test fun oneOnTheOtherServerStandsInViewUntilTheyAreHere() {
        val (p, near, far) = listOf("pass_seer", "pass_near", "pass_far").map { player(it) }
        val stays = player("pass_stays")
        val at = p.location
        listOf(near, far, stays).forEachIndexed { i, o -> o.location = at.transform(i + 1, 0, 0) }
        repeat(2) { PlayerRenderer.build(p); PlayerRenderer.build(stays) }
        val held = listOf(near, far).map { it.index }
        assertTrue(p.renderInfo.localPlayers.map { it.index }.containsAll(held))
        val (nearThere, farThere) = listOf(near, far).map { Passage.pack(it).toJSONString() }
        // the old server: whoever stays still sees those who went, standing, and is told so when they click them
        listOf(near, far).forEach { Passage.gone(it); here -= it }
        assertEquals(emptyList<Int>() to emptyList<Int>(), next(stays))
        TestUtils.advanceTicks(2, false); PlayerRenderer.build(stays)
        assertTrue(stays.renderInfo.localPlayers.map { it.index }.containsAll(held))
        PacketProcessor.enqueue(Packet.PlayerAction(stays, 0, near.index)); TestUtils.advanceTicks(1, false)
        assertTrue((stays.session as MockSession).getPacketsWithOpcode(70).any { "busy" in String(it, Charsets.ISO_8859_1) })
        TestUtils.advanceTicks(core.tools.secondsToTicks(20), false); PlayerRenderer.build(stays)
        assertFalse(stays.renderInfo.localPlayers.any { it.index in held }, "but not for ever")
        // the next server: they come after the one who has them in view
        val text = Passage.pack(p.also { q -> q.renderInfo.localPlayers.clear(); listOf(near, far).forEach { q.renderInfo.localPlayers.add(it) } }).toJSONString()
        Passage.gone(p); here -= p
        fun come(t: String) = Passage.arrive(listOf(JSONParser().parse(t) as JSONObject)) { MockSession() }.single().also { here += it }
        Repository.players.reserved = held.toSet()
        val q = try { come(text) } finally { Repository.players.reserved = emptySet() }
        assertEquals(emptyList<Int>(), next(q).first)
        val n = come(nearThere); val f = come(farThere)
        f.location = f.location.transform(3, 0, 0)
        assertEquals(listOf(far.index) to listOf(far.index), next(q).let { (gone, new) -> gone to new.filter { it in held } }, "one who stands where they stood is them, one who has moved steps there")
        assertTrue(q.renderInfo.localPlayers.contains(n))
        PlayerRenderer.build(q)
        assertTrue(q.renderInfo.localPlayers.containsAll(listOf(n, f)))
        assertTrue(q.renderInfo.localPlayers.all { it.isActive })
    }

    /** The same number, but not who the client drew there, or not where: its client is told, not left with one out of place. */
    @Test fun anotherUnderTheSameNumberIsNotTakenForThem() {
        val at = Location.create(3222, 3218, 0)
        val p = player("pass_sees", at); val o = player("pass_stands", at.transform(1, 0, 0))
        repeat(2) { PlayerRenderer.build(p) }
        for (sent in listOf(true, false)) {
            val st = JSONParser().parse(Passage.pack(here.first { it.name == "pass_sees" }).toJSONString()) as JSONObject
            if (!sent) (st["sees"] as JSONObject).remove("stand") // an older server's
            here.first { it.name == "pass_sees" }.let { Passage.gone(it); here -= it }
            o.location = at.transform(3, 0, 0)
            val (q) = Passage.arrive(listOf(st)) { MockSession() }.also { here += it }
            assertEquals(listOf(o.index), q.renderInfo.localPlayers.map { it.index }, "the client counts them")
            assertEquals(!sent, o in q.renderInfo.localPlayers)
            repeat(2) { PlayerRenderer.build(q) }
        }
    }

    @Test fun aWalkGoesOnThere() {
        val p = player("pass_walk")
        content.skill.hunter.HunterManager().login(p) // as every login leaves one: no trap is laid
        val to = p.location.transform(0, 6, 0)
        PacketProcessor.enqueue(Packet.WorldspaceWalk(p, to.x, to.y, false)); TestUtils.advanceTicks(2, false)
        assertTrue(p.pulseManager.hasPulseRunning()); assertNotEquals(to, p.location)
        assertNull(Passage.busy(p, Passage.held()))
        val from = p.location
        val (q) = move(p)
        assertEquals(from, q.location)
        TestUtils.advanceTicks(8, false)
        assertEquals(to, q.location); assertFalse(q.pulseManager.hasPulseRunning()); assertEquals(from, p.location)
    }

    @Test fun oneInTheMiddleOfSomethingWaits() {
        val p = player("pass_busy")
        fun why() = Passage.busy(p, Passage.held())
        TestUtils.advanceTicks(10, false)
        assertNull(why())
        GameWorld.Pulser.submit(object : Pulse(2) { override fun pulse(): Boolean { p.sendMessage("done"); return true } })
        assertTrue(why()!!.startsWith("a pulse: tests."), "one that only took them along")
        TestUtils.advanceTicks(3, false); assertNull(why())
        p.setAttribute("half:done", ArrayList<Int>()); assertNull(why(), "nothing in it"); p.removeAttribute("half:done")
        p.setAttribute("half:done", ArrayList<Int>().also { it += 1 }); assertEquals("the attribute half:done", why()); p.removeAttribute("half:done")
        p.interfaceManager.openComponent(762); assertEquals("a window or a talk: 762", why()); p.interfaceManager.close()
        p.dialogueInterpreter.open(object : core.game.dialogue.DialogueFile() { override fun handle(componentID: Int, buttonID: Int) { npcl("Yes?") } }, NPC(1))
        p.interfaceManager.openComponent(762); p.interfaceManager.closeChatbox(); p.interfaceManager.close(); assertNull(why(), "a talk whose box the bank closed")
        p.properties.combatPulse.attack(NPC.create(1, p.location.transform(1, 0, 0)).also { it.init(); npcs += it }); assertEquals("a fight", why())
    }

    @Test fun aPlannedRouteKeepsNobodyWaiting() {
        val p = player("pass_routed")
        TestUtils.advanceTicks(10, false)
        content.quest.myths.LandOfSnow.safe(p)
        assertNull(Passage.busy(p, Passage.held()))
    }

    @Test fun aPulseThatRunsAsLongAsTheyPlayHoldsOneForFiveMinutes() {
        val p = player("pass_timer")
        TestUtils.advanceTicks(10, false)
        class Timer : Pulse(1) { val whose = p; override fun pulse() = false }
        val timer = Timer(); val step = Timer()
        fun ask(ticks: Int, vararg running: Pulse): String? { var why: String? = null; repeat(ticks) { why = Passage.busy(p, Passage.held(arrayOf(*running))); GameWorld.ticks++ }; return why }
        assertEquals("a pulse: ${timer.javaClass.name}", ask(Passage.LONG, timer))
        assertNull(ask(1, timer))
        assertNotNull(ask(1, timer, step), "a step of what they do now")
        assertNull(ask(1, timer))
        ask(1); assertNotNull(ask(1, timer), "it stopped and began again")
    }

    @Test fun nothingButAnAttributeHoldsOneForTwoMinutes() {
        val p = player("pass_marked")
        TestUtils.advanceTicks(10, false)
        p.setAttribute("a:mark", Any())
        fun ask(ticks: Int): String? { var why: String? = null; repeat(ticks) { why = Passage.busy(p, emptyMap()); core.game.world.GameWorld.ticks++ }; return why }
        assertEquals("the attribute a:mark", ask(Passage.PATIENCE))
        p.locks.lockMovement(2)
        assertEquals("locked", Passage.busy(p, emptyMap()))
        p.locks.unlockMovement()
        assertEquals("the attribute a:mark", ask(Passage.PATIENCE), "counted from when they were free")
        assertNull(ask(1))
        assertNull(move(p).single().getAttribute<Any?>("a:mark", null))
    }

    /** The other worlds forget who was on this one as it starts (GlobalChannel.tell): each who comes over is told of again. */
    @Test fun theOtherWorldsAreToldWhoCameOverInGlobal() {
        val was = core.ServerConstants.DEFAULT_CLAN
        core.ServerConstants.DEFAULT_CLAN = "Pass Global"
        val owner = platform.live.GlobalChannel.owner
        val global = core.game.system.communication.ClanRepository(owner).also { it.joinRequirement = core.game.system.communication.ClanRank.NONE; core.game.system.communication.ClanRepository.getClans()[owner] = it }
        val db = java.io.File.createTempFile("passglobal", ".db").also { it.deleteOnExit() }
        val connect = { java.sql.DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        val told = mutableListOf<com.google.protobuf.Message>()
        val there = platform.accounts.GroupEvents(9, connect) { told += it }
        val group = platform.accounts.GroupEvents.instance
        try {
            val p = player("pass_global")
            global.enter(p); p.communication.clan = global
            val here = platform.accounts.GroupEvents(6, connect) { }
            here.step(); there.step()
            platform.accounts.GroupEvents.instance = here
            move(p)
            here.step(); there.step()
            assertEquals(listOf("pass_global"), told.filterIsInstance<proto.management.ClanJoinNotification>().map { it.username })
        } finally {
            platform.accounts.GroupEvents.instance = group
            core.game.system.communication.ClanRepository.getClans().remove(owner)
            core.ServerConstants.DEFAULT_CLAN = was
        }
    }

    @Test fun aPartyIsStillOneWhereItGoesOneByOne() {
        val (a, b) = listOf("pass_lead", "pass_mate").map { player(it) }
        try {
            val dg = content.system.groupfinder.Activities.get("dg")!!
            val g = GroupFinder.create(a, dg, size = 5, first = -1)!!
            assertNull(GroupFinder.join(b, g))
            assertNull(content.minigame.dungeoneering.Parties.choose(a, 1, 1))
            fun pack(p: Player) = Passage.pack(p).toJSONString().also { Passage.gone(p); here -= p }
            val texts = listOf(pack(a), pack(b))
            assertNull(GroupFinder.groupOf(b), "none is left behind")
            fun come(t: String) = Passage.arrive(listOf(JSONParser().parse(t) as JSONObject)) { MockSession() }.single().also { here += it }
            val mate = come(texts[1]); GroupFinder.tick()
            val lead = come(texts[0]); GroupFinder.tick()
            val now = GroupFinder.groupOf(mate)!!
            assertSame(now, GroupFinder.groupOf(lead))
            assertEquals("pass_lead", now.leader)
            assertEquals(1 to 1, content.minigame.dungeoneering.Parties.picked(lead))
            assertSame(now.clan, lead.communication.clan)
            assertEquals(2, now.clan.players.size)
        } finally { GroupFinder.clear() }
    }

    @Test fun theBotsOfAPartyAreInItThereWhereTheySat() {
        val bots = platform.bots.minigames.daemonheim.DaemonheimBots
        platform.bots.minigames.MinigameBots.enabledOverride = true; bots.clear()
        val (a, b) = listOf("pass_ring", "pass_kin").map { player(it) }
        try {
            val g = GroupFinder.create(a, content.system.groupfinder.Activities.get("dg")!!, size = 5, first = -1, kinds = GroupFinder.Kind.PEOPLE.bit or GroupFinder.Kind.BOT.bit)!!
            val one = bots.spawn(); assertNull(GroupFinder.join(one.player, g)); assertNull(GroupFinder.join(b, g))
            val two = bots.spawn(); assertNull(GroupFinder.join(two.player, g))
            val seats = g.members.map { listOf(it.player!!.username, it.role, it.kind) }
            fun along() = JSONParser().parse(JSONObject(mapOf(*platform.bots.Along.written())).toJSONString()) as JSONObject
            val crowd = along()
            fun pack(p: Player) = Passage.pack(p).toJSONString().also { Passage.gone(p); here -= p }
            val texts = listOf(pack(a), pack(b))
            GroupFinder.clear(); bots.clear()
            platform.bots.Along.carryOn(crowd)
            val there = bots.bots.associateBy { it.name }
            assertEquals(setOf(one.name, two.name), there.keys)
            GroupFinder.create(there[two.name]!!.player, g.activity, size = 5, first = -1) // it did not wait
            fun come(t: String) = Passage.arrive(listOf(JSONParser().parse(t) as JSONObject)) { MockSession() }.single().also { here += it }
            val mate = come(texts[1])
            assertEquals(3, GroupFinder.groupOf(mate)!!.members.size)
            val now = GroupFinder.groupOf(come(texts[0]))!!; GroupFinder.tick()
            assertEquals(seats, now.members.map { listOf(it.player!!.username, it.role, it.kind) })
            assertEquals(a.name, now.leader)
            assertEquals(setOf(now), GroupFinder.groups.values.toSet())
            assertEquals(4, now.clan.players.size)
        } finally { GroupFinder.clear(); bots.clear(); platform.bots.minigames.MinigameBots.enabledOverride = null }
    }

    /** While an update has a party on two servers each part of it keeps the other's last known bars, till they are together. */
    @Test fun aPartyOnTwoServersKeepsEachOthersBars() {
        val (a, b) = listOf("pass_gone", "pass_floor").map { player(it) }
        val theirs = Crossing::class.java.getDeclaredField("theirs").also { it.isAccessible = true }
        fun bars(p: Player) = ((JSONParser().parse(content.system.groupfinder.PartyStatus.answer(p.name)) as JSONObject)["members"] as List<*>)
            .associate { m -> (m as Map<*, *>).let { (it["name"] as String) to Triple((it["hp"] as Number).toInt(), it["where"], it["x"] != null) } }
        try {
            val g = GroupFinder.create(a, content.system.groupfinder.Activities.get("dg")!!, size = 5, first = -1)!!
            assertNull(GroupFinder.join(b, g))
            a.skills.lifepoints = 6; b.skills.lifepoints = 4
            // the server left: one goes, the other has a floor to finish
            Crossing.state = Crossing.State.MOVING
            val text = Passage.pack(a).toJSONString(); Passage.gone(a); here -= a
            GroupFinder.tick()
            assertEquals(mapOf("Pass Floor" to Triple(4, "here", true), "Pass Gone" to Triple(6, "away", false)), bars(b))
            val later = Passage.pack(b).toJSONString(); Passage.gone(b); here -= b
            // the server they go to
            Crossing.state = Crossing.State.NONE; Crossing.coming = true; theirs.set(Crossing, mapOf("pass_floor" to b.index))
            fun come(t: String) = Passage.arrive(listOf(JSONParser().parse(t) as JSONObject)) { MockSession() }.single().also { here += it }
            val first = come(text); GroupFinder.tick()
            assertEquals(mapOf("Pass Gone" to Triple(6, "here", true), "Pass Floor" to Triple(4, "away", false)), bars(first))
            theirs.set(Crossing, emptyMap<String, Int>())
            val last = come(later); last.skills.lifepoints = 5; GroupFinder.tick()
            assertEquals(mapOf("Pass Gone" to 6, "Pass Floor" to 5), bars(first).mapValues { it.value.first }, "once each, as they are now")
            // one leaves the group; at the update after this one they are none of it
            Crossing.coming = false; GroupFinder.tick()
            GroupFinder.groupOf(last)!!.let { GroupFinder.leave(it, it.member(last)!!) }
            Crossing.state = Crossing.State.BOOTING; GroupFinder.tick()
            assertEquals(setOf("Pass Gone"), bars(first).keys)
        } finally { Crossing.state = Crossing.State.NONE; Crossing.coming = false; theirs.set(Crossing, emptyMap<String, Int>()); GroupFinder.clear() }
    }

    /** The agents' port is the next server's from the first move on: what a client asks of one still on the one before is answered by that one. */
    @Test fun whatTheClientOfOneStillOnTheOldServerAsksIsAnsweredByThatOne() {
        val b = player("pass_behind")
        val (wasFile, wasOpen) = Access.file to Access.open
        val token = java.io.File.createTempFile("pass", ".token")
        /** Who answers [name]'s panel: the port it was asked at last, or the status. */
        fun panel(name: String, key: String, how: String = "GET", at: String = "/api/pass/panel?player="): Int {
            val c = java.net.URL("http://127.0.0.1:${Mcp.port}$at$name&quest=a%20b").openConnection() as java.net.HttpURLConnection
            c.requestMethod = how; c.setRequestProperty(Access.KEY_HEADER, key)
            return if (c.responseCode != 200) c.responseCode else ((JSONParser().parse(c.inputStream.reader()) as JSONObject)["at"] as Number).toInt()
        }
        try {
            Access.file = { token }; Access.open = { false }
            for (path in listOf("/api/pass/panel", "/api/player/pass")) Mcp.context(path) { ex -> val q = platform.live.Http.query(ex); if (Access.requirePlayer(ex, q["player"] ?: q["name"]!!)) platform.live.Http.json(ex, mapOf("at" to if (q["quest"] == "a b") ex.localAddress.port else 0)) }
            Mcp.start(0)
            val key = Access.issue(b); val there = Mcp.aside()
            assertNotEquals(there, Mcp.port)
            assertEquals(Mcp.port, panel("Pass%20Behind", key))
            Crossing.coming = true; set("theirs", mapOf("pass_behind" to b.index)); Crossing.pages = there
            assertEquals(there, panel("Pass%20Behind", key))
            assertEquals(there, panel("Pass%20Behind", key, at = "/api/player/pass?name="), "their settings and what is new to them")
            assertEquals(401, panel("Pass%20Behind", "0123456789abcdef"), "theirs alone")
            assertEquals(Mcp.port, panel("Pass%20Behind", key, "POST"), "what is written is the next server's")
            Crossing.pages = 0
            assertEquals(Mcp.port, panel("Pass%20Behind", key), "an older server answers nothing")
        } finally {
            Crossing.coming = false; Crossing.pages = 0; set("theirs", emptyMap<String, Int>())
            Mcp.stop(); Access.file = wasFile; Access.open = wasOpen; token.delete()
        }
    }
    private fun set(field: String, v: Any?) = Crossing::class.java.getDeclaredField(field).also { it.isAccessible = true }.set(Crossing, v)

    /** To and from a server that does not know [Crossing.pages], what groups are told goes over the line. */
    @Test fun thePanelOfOneStillOnAnOlderServerIsAnsweredByTheNext() {
        val (a, b) = listOf("pass_ahead", "pass_behind").map { player(it) }
        fun field(name: String) = Crossing::class.java.getDeclaredField(name).also { it.isAccessible = true }
        val line = Class.forName("platform.relay.Crossing\$Line").getDeclaredConstructor(java.net.Socket::class.java).also { it.isAccessible = true }
        val (wasFile, wasOpen) = Access.file to Access.open
        val token = java.io.File.createTempFile("pass", ".token")
        val at = java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())
        val old = java.net.Socket(at.inetAddress, at.localPort); val new = at.accept()
        fun panel(name: String, key: String): Any {
            val c = java.net.URL("http://127.0.0.1:${Mcp.port}/api/client/party?player=$name").openConnection() as java.net.HttpURLConnection
            c.setRequestProperty(Access.KEY_HEADER, key)
            return if (c.responseCode != 200) c.responseCode else ((JSONParser().parse(c.inputStream.reader()) as JSONObject)["members"] as List<*>)
                .associate { m -> (m as Map<*, *>).let { (it["name"] as String) to (it["hp"] as Number).toInt() } }
        }
        try {
            Access.file = { token }; Access.open = { false }
            Mcp.context("/api/client/party") { content.system.groupfinder.PartyStatus.handle(it) }; Mcp.start(0)
            val key = Access.issue(b)
            val g = GroupFinder.create(a, content.system.groupfinder.Activities.get("dg")!!, size = 5, first = -1)!!
            assertNull(GroupFinder.join(b, g))
            a.skills.lifepoints = 6; b.skills.lifepoints = 4
            // the server left: the first is gone and the port with them, the other can't go yet
            Crossing.state = Crossing.State.MOVING; field("line").set(Crossing, line.newInstance(old)); Crossing.handed = true; field("ais").set(Crossing, true)
            val text = Passage.pack(a).toJSONString(); Passage.gone(a); here -= a
            b.locks.lockMovement(100)
            GroupFinder.tick(); Crossing.tickEnd()
            b.skills.lifepoints = 3; GroupFinder.tick(); Crossing.tickEnd()
            assertEquals(Crossing.State.MOVING, Crossing.state, Crossing.why)
            val later = Passage.pack(b).toJSONString(); Passage.gone(b); here -= b
            // the server they go to
            Crossing.state = Crossing.State.NONE; Crossing.handed = false
            Crossing.coming = true; field("theirs").set(Crossing, mapOf("pass_behind" to b.index)); field("up").set(Crossing, true); field("from").set(Crossing, line.newInstance(new))
            fun come(t: String) = Passage.arrive(listOf(JSONParser().parse(t) as JSONObject)) { MockSession() }.single().also { here += it }
            come(text); GroupFinder.tick(); Crossing.tickStart()
            assertEquals(mapOf("Pass Behind" to 3, "Pass Ahead" to 6), panel("Pass%20Behind", key))
            assertEquals(401, panel("Pass%20Behind", "0123456789abcdef"), "theirs alone")
            field("theirs").set(Crossing, emptyMap<String, Int>())
            assertEquals(401, panel("Pass%20Behind", key), "one who logged out there")
            come(later).skills.lifepoints = 5; GroupFinder.tick()
            assertEquals(mapOf("Pass Ahead" to 6, "Pass Behind" to 5), panel("Pass%20Behind", key), "here, as they are now")
        } finally {
            Crossing.state = Crossing.State.NONE; Crossing.coming = false; Crossing.handed = false
            field("theirs").set(Crossing, emptyMap<String, Int>()); for (f in listOf("ais", "up")) field(f).set(Crossing, false); for (f in listOf("line", "from")) field(f).set(Crossing, null)
            Mcp.stop(); Access.file = wasFile; Access.open = wasOpen; token.delete()
            listOf(old, new, at).forEach { it.close() }; GroupFinder.clear()
        }
    }

    @Test fun oneWhoseGroupDidNotComeIsShownNone() {
        val p = player("pass_alone")
        try {
            GroupFinder.create(p, content.system.groupfinder.Activities.get("dg")!!, size = 5, first = -1)!!
            val st = JSONParser().parse(Passage.pack(p).toJSONString()) as JSONObject
            (st as MutableMap<String, Any?>)["clan"] = GroupFinder.groupOf(p)!!.clan.owner; st.remove("group")
            Passage.gone(p); here -= p
            val q = Passage.arrive(listOf(st)) { MockSession() }.single().also { here += it }
            assertEquals(0, core.api.getVarp(q, GroupFinder.VARP_STATE))
            assertFalse(q.communication.clan?.owner?.startsWith("group ") == true)
        } finally { GroupFinder.clear() }
    }

    @Test fun aFamiliarGoesAlongAndKeepsNobodyWaiting() {
        val p = player("pass_familiar")
        p.skills.setStaticLevel(Skills.SUMMONING, 99); p.skills.setLevel(Skills.SUMMONING, 99);
        content.skill.summoning.PackYakNPC().newInstance(null)
        p.inventory.add(Item(12093)); p.familiarManager.summon(Item(12093), false)
        TestUtils.advanceTicks(10, false)
        val yak = p.familiarManager.familiar
        assertTrue(yak.pulseManager.hasPulseRunning(), "it follows them")
        assertNull(Passage.busy(p, Passage.held()))
        val (index, at) = yak.index to yak.location
        val (q) = move(p)
        val there = q.familiarManager.familiar
        assertEquals(yak.id, there.id); assertEquals(index, there.index); assertEquals(at, there.location)
        assertNull(Passage.busy(q, Passage.held()))
    }

    /** One in the cows' field with a cannon standing and 40 cannonballs. */
    private fun cannoneer(name: String) = player(name, Location.create(3258, 3272, 0)).also { p ->
        for (part in listOf(6, 8, 10, 12)) p.inventory.add(Item(part))
        p.inventory.add(Item(2, 40))
        DMCHandler.construct(p); TestUtils.advanceTicks(12, false)
    }

    @Test fun aCannonStandsThereAsItDidHere() {
        val p = cannoneer("pass_cannon")
        val was = p.getAttribute<DMCHandler>("dmc"); was.startFiring()
        fun timer(p: Player) = p.timers.activeTimers.filterIsInstance<CannonTimer>().single()
        val at = was.cannon.location; val left = timer(p).ticksUntilDecay
        assertNull(Passage.busy(p, Passage.held()))

        val (q) = move(p)
        val now = q.getAttribute<DMCHandler>("dmc")
        assertEquals(at, now.cannon.location); assertSame(now.cannon, RegionManager.getObject(at)); assertEquals(30, now.cannonballs)
        assertTrue(timer(q).isFiring); assertEquals(left, timer(q).ticksUntilDecay)
        TestUtils.advanceTicks(5, false)
        assertTrue(timer(q).ticksUntilDecay < left, "it goes on there")
        val balls = now.cannonballs
        now.clear(true)
        assertEquals(listOf(1, 1, 1, 1, 10 + balls), listOf(6, 8, 10, 12, 2).map { q.inventory.getAmount(it) }); assertNotSame(now.cannon, RegionManager.getObject(at))
        assertFalse(q.savedData.activityData.isLostCannon)
    }

    @Test fun aCannonLeftOnAServerThatCarriesNoneIsNulodions() {
        val p = cannoneer("pass_older")
        val state = JSONParser().parse(Passage.pack(p).toJSONString()) as JSONObject
        state.remove("cannon"); Passage.gone(p); here -= p
        val (q) = Passage.arrive(listOf(state)) { MockSession() }.also { here += it }
        TestUtils.advanceTicks(5, false)
        assertTrue(q.savedData.activityData.isLostCannon); assertNull(q.getAttribute<DMCHandler?>("dmc", null)); assertTrue(q.timers.activeTimers.none { it is CannonTimer })
    }

    /** The server that has the world takes the logins; one on its way in here as the world went, and told to the next server with it, ends here. */
    @Test fun aLoginIsForTheServerThatHasTheWorld() {
        class Asking : MockSession() {
            val answers = ArrayList<AuthResponse>()
            override fun write(context: Any, instant: Boolean) { if (context is AuthResponse) answers += context else super.write(context, instant) }
        }
        var uid = 950_000
        fun login(name: String) = Asking().also { s ->
            Login.proceedWith(s, PlayerDetails(name).also { it.accountInfo = UserAccountInfo.createDefault().also { i -> i.username = name; i.uid = ++uid } }, 16)
        }
        val told = Crossing::class.java.getDeclaredField("here").also { it.isAccessible = true }
        try {
            val before = login("pass_early"); val during = login("pass_during")
            told.set(Crossing, mapOf("pass_early" to 1)); Crossing.handed = true
            val after = login("pass_later")
            TestUtils.advanceTicks(5, false)
            assertEquals(listOf(AuthResponse.Success), before.answers); assertTrue(Repository.getPlayerByName("pass_early")!!.isPlaying)
            for ((s, name) in listOf(during to "pass_during", after to "pass_later")) { assertEquals(listOf(AuthResponse.Updating), s.answers, name); assertNull(Repository.getPlayerByName(name), name) }
        } finally {
            Crossing.handed = false; told.set(Crossing, emptyMap<String, Int>())
            Repository.getPlayerByName("pass_early")?.let { here += it }
        }
    }

    @Test fun oneWhoLoggedOutIsTheNextServersOnceTheirSaveIsWritten() {
        val saving = Repository.disconnectionQueue.pendingSaves
        saving += "pass_saving"
        try { assertFalse(Crossing.out("pass_saving")) } finally { saving -= "pass_saving" }
        assertTrue(Crossing.out("pass_saving"))
        assertFalse(Crossing.out(player("pass_playing").name))
    }

    @Test fun aLaidTrapIsOnTheGroundForThemWhenTheyGo() {
        val p = player("pass_trapper"); HunterManager().login(p)
        val at = p.location.transform(1, 0, 0)
        HunterManager.getInstance(p).register(Traps.BIRD_SNARE, null, SceneryBuilder.add(Scenery(19175, at)))
        Passage.leave(p)
        assertEquals(0, HunterManager.getInstance(p).trapAmount)
        assertEquals(p.details.uid, GroundItemManager.get(10006, at, p)?.dropperUid)
        assertNotEquals(19175, RegionManager.getObject(at)?.id)
    }

    @Test fun aStrayDogAtTheirHeelsKeepsNobodyWaiting() {
        val p = player("pass_dog")
        val dog = content.area.varrock.StrayDogNPC().construct(5918, p.location.transform(1, 0, 0)) as content.area.varrock.StrayDogNPC
        dog.init(); npcs += dog
        dog.pulseManager.run(dog.getFollowPulse(p))
        TestUtils.advanceTicks(3, false)
        assertTrue(dog.pulseManager.hasPulseRunning(), "it follows them")
        assertNull(Passage.busy(p, Passage.held()))
    }

    @Test fun aMessengerOnHisWayComesToThemThere() {
        val p = player("pass_letter")
        core.api.setQuestStage(p, content.data.Quests.DESERT_TREASURE, 100)
        content.boss.nex.FrozenDoor.scheduleMessenger(p)
        val login = content.boss.nex.FrozenDoor.Login().also { core.game.world.GameWorld.loginListeners += it } // a test's world has none
        val (q) = try { move(p) } finally { core.game.world.GameWorld.loginListeners -= login }
        TestUtils.advanceTicks(60, false)
        assertEquals(1, q.inventory.getAmount(content.boss.nex.NexIds.LETTER)); assertEquals(0, p.inventory.getAmount(content.boss.nex.NexIds.LETTER))
    }

    /** [p] is free to go with what they are in the middle of, and goes. */
    private fun goes(p: Player): Player {
        assertNull(Passage.busy(p, Passage.held()))
        Passage.leave(p)
        return move(p).single()
    }

    @Test fun whoChopsATreeChopsOnThere() {
        content.skill.woodcutting.WoodcuttingListener().defineListeners()
        val near = Location.create(3222, 3240, 0)
        val tree = (-40..40).flatMap { x -> (-40..40).map { y -> near.transform(x, y, 0) } }.firstNotNullOf { at -> RegionManager.getObject(at)?.takeIf { it.definition.name == "Oak" && it.definition.hasAction("chop down") && it !is core.game.node.scenery.Constructed } }
        val p = player("pass_chop", listOf(-1 to 0, 2 to 0, 0 to -1, 0 to 2).map { (x, y) -> tree.location.transform(x, y, 0) }.first { !RegionManager.isClipped(it) })
        TestUtils.advanceTicks(10, false)
        p.inventory.add(Item(1351)); p.skills.setStaticLevel(Skills.WOODCUTTING, 15); p.skills.setLevel(Skills.WOODCUTTING, 15)
        p.clocks[core.game.interaction.Clocks.SKILLING] = GameWorld.ticks + 9 // no log before they go: an oak may fall with one
        assertTrue(core.game.interaction.InteractionListeners.run(tree.id, core.game.interaction.IntType.SCENERY, "chop down", p, tree))
        TestUtils.advanceTicks(8, false)
        val (_, was) = p.scripts.gathering()!!; val logs = p.inventory.getAmount(1521); val xp = p.skills.getExperience(Skills.WOODCUTTING)
        val q = goes(p)
        val (what, script) = q.scripts.gathering()!!
        assertEquals(tree.location, what.location); assertEquals(was.state, script.state); assertEquals(was.nextExecution, script.nextExecution)
        for (t in 0 until 400) if (q.inventory.getAmount(1521) == logs) TestUtils.advanceTicks(1, false)
        assertTrue(q.inventory.getAmount(1521) > logs); assertEquals(logs, p.inventory.getAmount(1521))
        assertTrue(q.skills.getExperience(Skills.WOODCUTTING) > xp)
    }

    @Test fun whoFishesASpotFishesOnThere() {
        content.skill.fishing.FishingListener().defineListeners()
        val p = player("pass_fish"); TestUtils.advanceTicks(10, false)
        val spot = NPC.create(320, p.location.transform(1, 0, 0)).also { it.init(); it.isActive = true; it.walkRadius = 0; npcs += it }
        p.inventory.add(Item(303)); p.skills.setStaticLevel(Skills.FISHING, 15); p.skills.setLevel(Skills.FISHING, 15)
        assertTrue(core.game.interaction.InteractionListeners.run(320, core.game.interaction.IntType.NPC, "net", p, spot))
        TestUtils.advanceTicks(6, false)
        p.scripts.gathering()!!.second.nextExecution = GameWorld.ticks + 1 // as the tick after a catch leaves it: nothing to do yet
        val state = p.scripts.gathering()!!.second.state; val had = p.inventory.freeSlots()
        val q = goes(p)
        assertSame(spot, q.scripts.gathering()!!.first); assertEquals(state, q.scripts.gathering()!!.second.state)
        for (t in 0 until 400) if (q.inventory.freeSlots() == had) TestUtils.advanceTicks(1, false)
        assertTrue(q.inventory.freeSlots() < had); assertEquals(had, p.inventory.freeSlots())
    }

    @Test fun whoMakesThingsMakesTheRestOfThemThere() {
        val p = player("pass_fletch"); val g = player("pass_gems"); val c = player("pass_tips"); TestUtils.advanceTicks(10, false)
        p.inventory.add(Item(1511, 5))
        content.skill.fletching.CraftItemWithLogScript(p, content.skill.fletching.LogCraftInfo.ARROW_SHAFT, 4).invoke()
        g.skills.setStaticLevel(Skills.CRAFTING, 99); g.skills.setLevel(Skills.CRAFTING, 99)
        g.inventory.add(Item(1755)); g.inventory.add(Item(1623, 5))
        c.skills.setStaticLevel(Skills.FLETCHING, 99); c.skills.setLevel(Skills.FLETCHING, 99)
        c.inventory.add(Item(1755)); c.inventory.add(Item(1607, 5))
        content.skill.fletching.CutGemsIntoBoltTipsScript(c, content.skill.fletching.GemBoltsCraftInfo.SAPPHIRE, 4).invoke()
        TestUtils.advanceTicks(5, false)
        g.pulseManager.run(content.skill.crafting.GemCutPulse(g, Item(1623), 4, content.skill.crafting.Gems.SAPPHIRE))
        TestUtils.advanceTicks(2, false)
        assertEquals(listOf(true, true, true), listOf(p to 1511, g to 1623, c to 1607).map { (w, id) -> w.inventory.getAmount(id) in 2..4 }, "each made some")
        val (q, h, d) = listOf(p, g, c).map { goes(it) }
        TestUtils.advanceTicks(40, false)
        assertEquals(1, q.inventory.getAmount(1511)); assertEquals(60, q.inventory.getAmount(52)); assertEquals(20.0, q.skills.getExperience(Skills.FLETCHING), 0.01)
        assertEquals(1, h.inventory.getAmount(1623)); assertEquals(4, h.inventory.getAmount(1607))
        assertEquals(1, d.inventory.getAmount(1607)); assertEquals(48, d.inventory.getAmount(9189))
        assertTrue(p.inventory.getAmount(1511) > 1 && g.inventory.getAmount(1623) > 1, "the ones left behind made no more")
    }

    @Test fun whoGoesAsTheLastIsMadeMakesNoMoreThere() {
        val c = player("pass_last"); TestUtils.advanceTicks(10, false)
        c.skills.setStaticLevel(Skills.FLETCHING, 99); c.skills.setLevel(Skills.FLETCHING, 99)
        c.inventory.add(Item(1755)); c.inventory.add(Item(1607, 6))
        content.skill.fletching.CutGemsIntoBoltTipsScript(c, content.skill.fletching.GemBoltsCraftInfo.SAPPHIRE, 4).invoke()
        for (t in 0 until 60) if (c.inventory.getAmount(1607) > 2) TestUtils.advanceTicks(1, false)
        assertTrue(c.scripts.busy(), "the hands still move")
        val xp = c.skills.getExperience(Skills.FLETCHING)
        val d = goes(c)
        TestUtils.advanceTicks(20, false)
        assertEquals(2, d.inventory.getAmount(1607)); assertEquals(48, d.inventory.getAmount(9189)); assertEquals(xp, d.skills.getExperience(Skills.FLETCHING), 0.01)
        assertFalse(d.scripts.busy())
    }

    @Test fun oneInTheMiddleWaitsForAServerThatCanMakeItAgain() {
        val p = player("pass_older"); TestUtils.advanceTicks(10, false)
        p.inventory.add(Item(1511, 5))
        content.skill.fletching.CraftItemWithLogScript(p, content.skill.fletching.LogCraftInfo.ARROW_SHAFT, 4).invoke()
        try { platform.relay.Doing.known = false; assertEquals("a script", Passage.busy(p, Passage.held())) } finally { platform.relay.Doing.known = true }
        assertNull(Passage.busy(p, Passage.held()))
    }

    @Test fun aPotionAndADreamGoOnThere() {
        val p = player("pass_potion"); val d = player("pass_dream"); TestUtils.advanceTicks(10, false)
        core.api.setQuestStage(p, content.data.Quests.DRUIDIC_RITUAL, 100)
        p.skills.setStaticLevel(Skills.HERBLORE, 9); p.skills.setLevel(Skills.HERBLORE, 9)
        p.inventory.add(Item(227, 5)); p.inventory.add(Item(249, 5))
        val potion = content.skill.herblore.GenericPotion.transform(content.skill.herblore.UnfinishedPotion.GUAM)
        p.pulseManager.run(content.skill.herblore.HerblorePulse(p, potion.base, 4, potion)); for (t in 0..9) if (p.inventory.getAmount(227) == 5) TestUtils.advanceTicks(1, false)
        val had = p.inventory.getAmount(227); assertTrue(had in 2..4, "$had")
        TimerRegistry.registerTimer(core.game.system.timer.impl.SkillRestore())
        d.skills.setStaticLevel(Skills.HITPOINTS, 60); d.skills.setLevel(Skills.HITPOINTS, 60); d.skills.lifepoints = 30
        content.skill.magic.LunarListeners::class.java.getDeclaredMethod("dream", Player::class.java).also { it.isAccessible = true }.invoke(content.skill.magic.LunarListeners(), d)
        TestUtils.advanceTicks(30, false)
        val (q, e) = listOf(p, d).map { goes(it) }
        val hp = e.skills.lifepoints
        TestUtils.advanceTicks(110, false)
        assertEquals(1, q.inventory.getAmount(227)); assertEquals(4, q.inventory.getAmount(91))
        assertTrue(e.skills.lifepoints >= hp + 2, "it dreams on: $hp, ${e.skills.lifepoints}"); assertEquals("a script", platform.relay.Doing.run { known = false; Passage.busy(e, Passage.held()).also { known = true } })
    }

    @Test fun aPlantedPatchKeepsNobodyWaitingAndGrowsWhenItWasTo() {
        val p = player("pass_patch"); TestUtils.advanceTicks(10, false)
        core.api.setVarbit(p, content.quest.rumdeal.RumDeal.VARBIT_PATCH, 4, true)
        p.setAttribute(content.quest.rumdeal.RumDeal.ATTR_PLANTED_AT, platform.clock.GameClock.millis())
        val login = object : core.api.LoginListener { override fun login(player: Player) = content.quest.rumdeal.RumDealListeners.growLater(player) }
        content.quest.rumdeal.RumDealListeners.growLater(p)
        GameWorld.loginListeners += login
        val q = try { goes(p) } finally { GameWorld.loginListeners -= login }
        TestUtils.advanceTicks(core.tools.secondsToTicks(300) - 5, false); assertEquals(4, core.api.getVarbit(q, content.quest.rumdeal.RumDeal.VARBIT_PATCH))
        TestUtils.advanceTicks(12, false); assertEquals(5, core.api.getVarbit(q, content.quest.rumdeal.RumDeal.VARBIT_PATCH))
    }

    @Test fun aCursesBoostAndAnOverloadGoOnThere() {
        val p = player("pass_curse"); TestUtils.advanceTicks(10, false)
        val c = content.skill.prayer.AncientCurses.state(p); c.boost[0] = 7; c.drain[99L] = 3; c.renewed[99L] = GameWorld.ticks
        TimerRegistry.registerTimer(content.skill.herblore.Overload.Active())
        registerTimer(p, content.skill.herblore.Overload.Active()); TestUtils.advanceTicks(2, false)
        val q = goes(p); val there = content.skill.prayer.AncientCurses.state(q)
        assertEquals(7, there.boost[0]); assertEquals(3, there.drain[99L]); assertEquals(c.renewed[99L], there.renewed[99L])
        assertEquals(1, q.timers.activeTimers.count { it is content.skill.herblore.Overload.Active })
        assertEquals(listOf(content.skill.herblore.Overload.TIMER), q.logoutListeners.keys.toList(), "a logout there ends it")
        assertFalse((p.session as MockSession).receivedPackets.isEmpty())
    }

    @Test fun theCyclopesTakeTheirTokensThereToo() {
        val p = player("pass_cyclops", Location.create(2850, 3540, 2)); TestUtils.advanceTicks(10, false)
        content.area.burthorpe.CyclopesRoom().newInstance(null)
        p.inventory.add(Item(8851, 100)); content.area.burthorpe.CyclopesRoom.enter(p); TestUtils.advanceTicks(30, false)
        val q = goes(p)
        TestUtils.advanceTicks(90, false)
        assertEquals(90, q.inventory.getAmount(8851), "ten a minute, counted from before the move"); assertEquals(100, p.inventory.getAmount(8851))
        assertTrue("cyclopes" in q.logoutListeners)
    }

    @Test fun aTrapAndAJobEndWhenTheyWereTo() {
        val p = player("pass_timed"); TestUtils.advanceTicks(10, false)
        val pit = Location.create(2565, 2888, 0)
        p.setAttribute("pitfall:count", 1); p.setAttribute("pitfall:timestamp:${pit.x}:${pit.y}", platform.clock.GameClock.millis()); core.api.setVarbit(p, 2967, 1)
        GameWorld.Pulser.submit(PitCollapse(p, pit))
        TestUtils.advanceTicks(150, false)
        val q = goes(p)
        assertEquals(1, core.api.getVarbit(q, 2967))
        TestUtils.advanceTicks(52, false)
        assertEquals(0, core.api.getVarbit(q, 2967)); assertEquals(0, q.getAttribute("pitfall:count", 9))
    }

    @Test fun aWindowLeftOpenForTwoMinutesClosesAsTheyGo() {
        val p = player("pass_window"); TestUtils.advanceTicks(10, false)
        p.interfaceManager.openComponent(762)
        fun ask(ticks: Int): String? { var why: String? = null; repeat(ticks) { why = Passage.busy(p, emptyMap()); GameWorld.ticks++ }; return why }
        assertEquals("a window or a talk: 762", ask(Passage.PATIENCE / 2))
        PacketProcessor.enqueue(Packet.TrackingMouseClick(p, 1, 1, false, 0)); PacketProcessor.processQueue()
        assertEquals("a window or a talk: 762", ask(Passage.PATIENCE))
        val q = goes(p)
        assertNull(p.interfaceManager.opened); assertNull(q.interfaceManager.opened)
        assertTrue(149 in sent(p), "their client is told")
    }

    @Test fun aHolidaysVisitorKeepsThemWaitingOnlyWhileItIsThere() {
        val p = player("pass_visitor")
        for (way in listOf("its time is up", "sent away", "taken out of the world")) {
            val cook = core.game.worldevents.holiday.christmas.randoms.CookHolidayRandomNPC().create(p)
            cook.spawnLocation = p.location.transform(1, 0, 0)
            cook.init(); npcs += cook; TestUtils.advanceTicks(3, false)
            assertNotNull(Passage.busy(p, Passage.held()), way)
            when (way) { "its time is up" -> cook.ticksLeft = 2; "sent away" -> cook.terminate(); else -> cook.clear() }
            TestUtils.advanceTicks(10, false)
            assertNull(Passage.busy(p, Passage.held()), way)
        }
    }

    /** The season's line is a login's, sent a tick after it: one who came from another server logged in on none. */
    @Test fun theSeasonsLineIsNotSaidAgain() {
        val season = content.event.holiday.SeasonListener(); val on = core.ServerConstants.HOLIDAY_SEASONS
        fun greeted(p: Player): Boolean { TestUtils.advanceTicks(3, false); PacketWriteQueue.flush(); return (p.session as MockSession).getPacketsWithOpcode(70).any { "Happy Holidays" in String(it, Charsets.ISO_8859_1) } }
        core.ServerConstants.HOLIDAY_SEASONS = true
        core.game.worldevents.holiday.HolidayRandoms.force(content.event.holiday.Holiday.Season.CHRISTMAS)
        GameWorld.loginListeners.add(season)
        try {
            val p = player("pass_season").also { it.setAttribute("tutorial:complete", true) }
            season.login(p)
            assertTrue(greeted(p), "a login is greeted")
            assertFalse(greeted(move(p).single()), "a move is not")
        } finally { GameWorld.loginListeners.remove(season); core.game.worldevents.holiday.HolidayRandoms.force(null); core.ServerConstants.HOLIDAY_SEASONS = on }
    }

    @Test fun aBotThereMakesRoomForTheOneWhoseNumberItHas() {
        val p = player("pass_number")
        val st = JSONParser().parse(Passage.pack(p).toJSONString()) as JSONObject
        Passage.gone(p); here -= p
        val bot = core.game.bots.AIPlayer(Location.create(3225, 3218, 0), "pass_bot")
        assertEquals(p.index, bot.index, "the lowest free number is the one just left")
        val (q) = Passage.arrive(listOf(st)) { MockSession() }.also { here += it }
        assertSame(q, Repository.players[p.index]); assertFalse(bot.isActive); assertFalse(bot in Repository.players)
    }

    @Test fun noVisitorComesWhileTheWorldsPlayersLeave() {
        val p = player("pass_novisitor")
        val holiday = core.game.worldevents.holiday.HolidayRandoms().also { it.nextRandom = core.game.worldevents.holiday.HolidayRandomEvents.values().first { e -> e.npc is core.game.worldevents.holiday.christmas.randoms.CookHolidayRandomNPC } }
        val event = core.game.system.timer.impl.AntiMacro().also { it.nextRandom = content.event.random.RandomEvents.values().first() }
        platform.relay.Crossing.state = platform.relay.Crossing.State.MOVING
        try {
            holiday.run(p); event.run(p)
            assertNull(core.game.worldevents.holiday.HolidayRandoms.getEventNpc(p)); assertNull(core.game.system.timer.impl.AntiMacro.getEventNpc(p))
        } finally { platform.relay.Crossing.state = platform.relay.Crossing.State.NONE }
        holiday.run(p)
        assertNotNull(core.game.worldevents.holiday.HolidayRandoms.getEventNpc(p)?.also { npcs += it; it.clear() }, "and one comes otherwise")
    }

    /** A ticket is known to the server that gave it alone, and the new client waits there for its snapshot: until both are done, they stay. */
    @Test fun oneWhoseClientIsBeingReplacedStays() {
        val p = player("pass_swap")
        fun why() = Passage.busy(p, Passage.held())
        TestUtils.advanceTicks(10, false)
        assertNull(why())
        val ticket = Handover.issue(p.name)
        assertEquals("another client coming", why(), "its ticket is out")
        try {
            Handover.clock = { System.currentTimeMillis() + Handover.LIFE_MS + 1 }
            assertNull(why(), "a ticket nobody used holds them no longer than it is good")
        } finally { Handover.clock = System::currentTimeMillis }
        val next = MockSession()
        Handover.login(next, LoginInfo.createDefault().apply { username = p.name; password = ticket; windowMode = 2 })
        assertNotNull(Watch.of(next), "it came")
        assertEquals("another client coming", why(), "it waits for its snapshot")
    }
}
