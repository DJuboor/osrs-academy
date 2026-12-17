package tests

import MockSession
import TestUtils
import content.boss.instances.BossInstances
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.item.Item
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Private boss instances (content.boss.instances): bought at the door, shared with the team, gone after the last leaves. */
class BossInstancesTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val made = ArrayList<Player>()

    @AfterEach fun after() {
        for (i in BossInstances.live.toList()) BossInstances.end(i)
        made.forEach { (it as AutoCloseable).close() }
    }

    private fun person(name: String, at: Location = BossInstances.room("kbd").outside) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also {
        made.add(it); it.location = at
    }

    /** The door's question answered with option [i] (0 the public room, 1 a new instance, 2 on a join), as the client's
     *  ContinueOption runs a dialogue action; the way in landed. */
    private fun answer(p: Player, i: Int) {
        p.dialogueInterpreter.actions.removeFirstOrNull()!!.handle(p, 2 + i)
        landed(p)
    }

    private fun landed(p: Player) { p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null } }

    private fun npcsIn(inst: BossInstances.Instance, id: Int) = Repository.npcs.count { it.id == id && it.isActive && it.location.regionId in inst.regions }

    private fun team(vararg ps: Player) {
        val c = ClanRepository(ps[0].username).also { it.name = "Team"; it.joinRequirement = ClanRank.NONE; ClanRepository.getClans()[it.owner] = it }
        for (p in ps) { c.enter(p); p.communication.clan = c }
    }

    @Test fun aDoorsQuestionClosedByAHitLeavesNoAnswerForTheNextDoor() {
        val p = person("door_hit", BossInstances.room("kq").outside)
        var kq = false; var corp = false
        BossInstances.door(p, BossInstances.room("kq")) { kq = true }
        p.interfaceManager.closeChatbox() // a Kalphite's hit closes the question, as CombatPulse does
        p.location = BossInstances.room("corp").outside
        BossInstances.door(p, BossInstances.room("corp")) { corp = true }
        answer(p, 0)
        assertTrue(corp, "the public room of the door asked last")
        assertFalse(kq, "not the Kalphite Queen's, whose question the hit closed")
        assertTrue(p.dialogueInterpreter.actions.isEmpty())
    }

    @Test fun anInstanceIsBoughtAtTheDoorWithItsBossInsideAndChargedOnce() {
        val room = BossInstances.room("kbd")
        val owner = person("inst_owner")
        owner.inventory.add(Item(BossInstances.COINS, 120_000))
        var public = false
        BossInstances.door(owner, room) { public = true }
        answer(owner, 1)
        assertFalse(public)
        assertEquals(70_000, owner.inventory.getAmount(BossInstances.COINS), "OSRS's 50,000 for the King Black Dragon, once")
        val inst = BossInstances.of(owner)
        assertNotNull(inst, "in an instance")
        assertTrue(inst!!.inRoom(owner.location) && inst.dx != 0, "on the copy's floor, not the real lair's: ${owner.location}")
        assertEquals(inst.at(room.inside), owner.location)
        assertEquals(1, npcsIn(inst, 50), "the King Black Dragon spawned in it")
        // a team-mate joins free; the owner rejoins free; nothing more is charged
        val mate = person("inst_mate")
        team(owner, mate)
        BossInstances.door(mate, room) { public = true }
        answer(mate, 2)
        assertSame(inst, BossInstances.of(mate))
        assertEquals(0, mate.inventory.getAmount(BossInstances.COINS))
        assertEquals(70_000, owner.inventory.getAmount(BossInstances.COINS))
        assertEquals(1, BossInstances.live.size, "one instance")
    }

    /** The King Black Dragon's lever: a person's Pull starts the lair's teleport at once, with no question for a poison
     *  spider's hit to close (2009's Pull, and OSRS's); its own Private option asks for an instance, without the public room. */
    @Test fun theKbdLeversPullGoesInAtOnceAndItsPrivateOptionAsksForAnInstance() {
        content.area.wilderness.WildernessPlugin.KBDPlugin().newInstance(null)
        val def = core.cache.def.impl.SceneryDefinition.forId(1816)
        assertEquals("Private", def.options[1], "the lever's Private beside Pull: ${def.options.toList()}")
        val p = person("inst_lever", Location.create(3067, 10253, 0))
        val lever = core.game.node.scenery.Scenery(1816, Location.create(3067, 10252, 0))
        (def.handlers["option:pull"] as core.game.interaction.OptionHandler).handle(p, lever, "pull")
        assertTrue(p.dialogueInterpreter.actions.isEmpty(), "no question on Pull")
        assertNotNull(p.teleporter.currentTeleport, "the lair's teleport under way")
        val q = person("inst_lever2", Location.create(3067, 10253, 0))
        q.inventory.add(Item(BossInstances.COINS, 50_000))
        (def.handlers["option:private"] as core.game.interaction.OptionHandler).handle(q, lever, "private")
        answer(q, 0)
        val inst = BossInstances.of(q)
        assertNotNull(inst, "the first answer is a new instance")
        assertEquals(inst!!.at(BossInstances.room("kbd").inside), q.location)
    }

    @Test fun anEmptyInstanceKeepsItsBossThroughTheGrace() {
        // a dev-world walk: the buyer died, and a team-mate joining a few seconds later found the room empty: the
        // copy's regions unloaded with nobody viewing them and took the boss along
        val room = BossInstances.room("kbd")
        val owner = person("inst_empty")
        owner.inventory.add(Item(BossInstances.COINS, 60_000))
        BossInstances.door(owner, room) { }
        answer(owner, 1)
        val inst = BossInstances.of(owner)!!
        assertTrue(inst.regions.all { (core.game.world.map.RegionManager.forId(it) as core.game.world.map.build.DynamicRegion).isPermanent },
            "the copy stays loaded while the instance lives")
        assertEquals(1, npcsIn(inst, 50))
    }

    @Test fun theFeeComesFromTheBankWhenNotCarriedAndIsRefusedWhenNeitherHoldsIt() {
        val room = BossInstances.room("graardor")
        val p = person("inst_bank")
        p.bank.add(Item(BossInstances.COINS, 200_000))
        assertNotNull(BossInstances.open(p, room).also { landed(p) })
        assertEquals(50_000, p.bank.getAmount(BossInstances.COINS), "OSRS's 150,000 for a God Wars general")
        assertEquals(1, npcsIn(BossInstances.of(p)!!, 6260), "General Graardor")
        val poor = person("inst_poor")
        assertNull(BossInstances.open(poor, room), "no coins, no instance")
        assertEquals(1, BossInstances.live.size)
    }

    @Test fun anOutsiderCannotJoinAndThePublicRoomStaysTheDoorsFirstWay() {
        val room = BossInstances.room("kq")
        val owner = person("inst_kq_owner"); val outsider = person("inst_kq_out")
        owner.inventory.add(Item(BossInstances.COINS, 50_000))
        val inst = BossInstances.open(owner, room)!!.also { landed(owner) }
        assertTrue(BossInstances.joinable(outsider, room).isEmpty(), "not their team's")
        assertFalse(BossInstances.join(outsider, inst))
        assertNull(BossInstances.of(outsider))
        var public = false
        BossInstances.door(outsider, room) { public = true }
        answer(outsider, 0)
        assertTrue(public, "option 1 is the public room")
    }

    @Test fun anInstanceEndsAGraceAfterItsLastPlayerLeaves() {
        val room = BossInstances.room("dks")
        val p = person("inst_end")
        p.inventory.add(Item(BossInstances.COINS, 50_000))
        val inst = BossInstances.open(p, room)!!.also { landed(p) }
        val regions = inst.regions
        assertTrue(npcsIn(inst, 2882) == 1, "Dagannoth Prime in it")
        repeat(BossInstances.GRACE + 5) { BossInstances.tick() }
        assertTrue(inst in BossInstances.live, "it stands while its player is in")
        BossInstances.leave(p); landed(p)
        assertEquals(room.outside, p.location, "out to the room's way in")
        repeat(BossInstances.GRACE - 1) { BossInstances.tick() }
        assertTrue(inst in BossInstances.live, "the grace not yet over")
        BossInstances.tick()
        assertFalse(inst in BossInstances.live, "gone")
        assertEquals(0, Repository.npcs.count { it.isActive && it.location.regionId in regions }, "its NPCs with it")
        assertTrue(regions.none { RegionManager.regionCache[it] is core.game.world.map.build.DynamicRegion }, "its copies freed")
        assertFalse(BossInstances.join(p, inst), "and nobody joins it again")
    }

    /** Who goes out of an instance with a drop of worth on its floor is told: the floor goes with the copy. */
    @Test fun leavingADropOnAnInstancesFloorIsSaid() {
        val p = person("inst_drop")
        p.inventory.add(Item(BossInstances.COINS, 50_000))
        val inst = BossInstances.open(p, BossInstances.room("kbd"))!!.also { landed(p) }
        core.game.node.item.GroundItemManager.create(Item(org.rs09.consts.Items.DRACONIC_VISAGE_11286), p.location, p)
        core.net.packet.PacketWriteQueue.flush()
        p.properties.teleportLocation = inst.room.outside
        BossInstances.Fence.leave(p, false); landed(p)
        core.net.packet.PacketWriteQueue.flush()
        val said = (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) }
        assertTrue(said.any { "Draconic visage lies on the floor of your instance" in it }, "told of the visage left behind")
    }

    /** A death in a private instance leaves its grave outside the room's way in, where its player can come back to it:
     *  the instance's floor is gone once it ends. */
    @Test fun aDeathInAPrivateInstanceLeavesItsGraveOutsideTheDoor() {
        val room = BossInstances.room("kq")
        val p = person("inst_dies", room.outside)
        p.inventory.add(Item(BossInstances.COINS, 50_000))
        val inst = BossInstances.open(p, room)!!.also { landed(p) }
        assertTrue(inst.inRoom(p.location), "in the instance: ${p.location}")
        repeat(4) { p.inventory.add(Item(org.rs09.consts.Items.ABYSSAL_WHIP_4151)) }
        p.finalizeDeath(core.game.node.entity.npc.NPC(1, p.location))
        val grave = core.game.node.entity.combat.graves.GraveController.activeGraves[p.details.uid]
        assertNotNull(grave, "a grave stands")
        assertEquals(room.outside, grave!!.location, "outside the Kalphite Queen's way in, not on the instance's floor")
        assertTrue(core.game.node.item.GroundItemManager.getItems().any { it.id == org.rs09.consts.Items.ABYSSAL_WHIP_4151 && it.location == room.outside && it.droppedBy(p) }, "with what was lost in it")
    }

    @Test fun agentsAndBotsGoWhereTheirTeamIsWithoutTheQuestion() {
        val room = BossInstances.room("corp")
        val owner = person("inst_corp_owner")
        owner.inventory.add(Item(BossInstances.COINS, 200_000))
        val inst = BossInstances.open(owner, room)!!.also { landed(owner) }
        val bot = TestUtils.getMockPlayer("inst_corp_bot", rights = Rights.REGULAR_PLAYER, isBot = true).also { made.add(it) }
        val alone = TestUtils.getMockPlayer("inst_corp_alone", rights = Rights.REGULAR_PLAYER, isBot = true).also { made.add(it) }
        team(owner, bot)
        var public = 0
        BossInstances.door(bot, room) { public++ }; landed(bot)
        assertSame(inst, BossInstances.of(bot), "a bot of the owner's team: into the instance, no fee, no question")
        BossInstances.door(alone, room) { public++ }
        assertEquals(1, public, "a bot of no team's: the public room, as before")
    }
}
