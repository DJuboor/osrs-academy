package core.bots

import TestUtils
import content.bots.Adventurer
import core.game.bots.AIPlayer
import core.game.bots.CombatBotAssembler
import core.game.bots.FightProgress
import core.game.bots.GeneralBotCreator
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs
import platform.bots.BotLog
import platform.bots.world.WorldBots

/**
 * A bot lets go of a target it can't get to. An adventurer had walked to and fro by Lumbridge's church for 14 minutes
 * (a player's report): the giant rat it fought was in the swamp, and its script decides nothing while a fight runs.
 */
class BotFightTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            core.game.ge.GEDB.init(java.io.File.createTempFile("botfight", ".db").apply { deleteOnExit() }.absolutePath)
        }
        /** Lumbridge castle's yard, and the swamp behind its wall: where the reported bot picked its fight. */
        private val YARD = Location(3204, 3202, 0)
        private val SWAMP = Location(3204, 3195, 0)
        private val FIELD = Location(2972, 3530, 0)
    }

    private val npcs = ArrayList<NPC>()
    private val bots = ArrayList<AIPlayer>()
    private val scripts = ArrayList<Adventurer>()

    @AfterEach
    fun tidy() {
        scripts.forEach { it.running = false; it.bot.pulseManager.clear() }
        bots.forEach { AIPlayer.deregister(it.uid) }
        npcs.forEach { it.clear() }
        WorldBots.clear()
    }

    private fun npc(id: Int, at: Location) = NPC.create(id, at).also { it.isNeverWalks = true; it.init(); it.isRespawn = false; npcs.add(it) }

    private fun adventurer(at: Location): Adventurer {
        val bot = CombatBotAssembler().assembleRangedBot(CombatBotAssembler.Tier.MED, at, crossbow = true).also { bots.add(it) }
        return Adventurer(CombatStyle.RANGE).also { GeneralBotCreator(it, bot); scripts.add(it) }
    }

    /** A tick of the world, with [p]'s surroundings and its target's awake as a person nearby keeps them. */
    private fun tick(p: Player) {
        for (at in listOfNotNull(p.location, p.properties.combatPulse.getVictim()?.location)) RegionManager.forId(at.regionId).flagActive()
        GeneralBotCreator.botPulsesTriggeredThisTick = 0 // the world's GBCTick resets it; no tick listeners run here
        TestUtils.advanceTicks(1, false)
    }

    /** Ticks [p] stays in its fight, at most [max]. */
    private fun fights(p: Player, max: Int): Int {
        for (i in 0 until max) {
            if (!p.properties.combatPulse.isAttacking) return i
            tick(p)
        }
        return max
    }

    @Test
    fun a_scripted_bot_lets_go_of_a_monster_it_cannot_get_to_and_decides_again() {
        val s = adventurer(YARD)
        s.bot.attack(npc(NPCs.GIANT_RAT_86, SWAMP))
        assertTrue(s.bot.properties.combatPulse.isAttacking)
        val ticks = fights(s.bot, 300)
        assertTrue(ticks in FightProgress.PACING..FightProgress.LIMIT + 1, "in the fight for $ticks ticks")
        assertFalse(s.bot.pulseManager.hasPulseRunning() && s.bot.pulseManager.current === s.bot.properties.combatPulse)
        val log = requireNotNull(BotLog.of(s.bot))
        assertTrue(log.all().any { it.kind == "gave up" && "Giant rat" in it.text }, "its log: ${log.all().map { it.text }}")
        val before = log.decided
        repeat(120) { tick(s.bot) }
        assertTrue(log.decided > before, "its script decides again")
    }

    @Test
    fun a_long_fight_goes_on_as_long_as_the_bot_swings() {
        val s = adventurer(FIELD)
        val cow = npc(NPCs.COW_81, FIELD.transform(3, 0, 0))
        cow.skills.setStaticLevel(Skills.HITPOINTS, 5000); cow.skills.lifepoints = 5000
        s.bot.attack(cow)
        assertEquals(200, fights(s.bot, 200))
    }

    @Test
    fun a_long_way_round_is_walked_to_its_end() {
        val s = adventurer(YARD)
        val rat = npc(NPCs.GIANT_RAT_86, Location(3208, 3188, 0))
        s.bot.attack(rat)
        assertTrue(fights(s.bot, 200) > 30)
        assertTrue(rat.skills.lifepoints <= 0, "it got there and killed it")
    }

    @Test
    fun a_chase_that_never_paces_ends_after_a_minute() {
        val s = adventurer(FIELD)
        s.bot.attack(npc(NPCs.GIANT_RAT_86, SWAMP))
        val fight = FightProgress()
        var ticks = 0
        while (ticks < 300 && !fight.giveUp(s.bot)) { s.bot.location = FIELD.transform(ticks++ % 5, 0, 0); core.game.world.GameWorld.ticks++ }
        assertEquals(FightProgress.LIMIT, ticks)
    }

    @Test
    fun a_persons_chase_is_left_alone() {
        TestUtils.getMockPlayer("botfight-person").use { p ->
            p.location = YARD
            p.attack(npc(NPCs.GIANT_RAT_86, SWAMP))
            // a person's own script pulse (the ::script command) is no bot either
            val s = Adventurer(CombatStyle.MELEE)
            GeneralBotCreator(s, p, true)
            try { assertEquals(120, fights(p, 120)) } finally { s.running = false; p.pulseManager.clear() }
        }
    }

    @Test
    fun a_resident_in_training_lets_go_too() {
        val home = WorldBots.HOMES.first { h -> h.trips.any { it.skill == Skills.ATTACK } }
        val trip = home.trips.first { it.skill == Skills.ATTACK }
        val bot = WorldBots.spawn(trip.at).also { it.profile = it.profile.copy(role = WorldBots.Role.SKILLER.name) }
        bot.memory["w:home"] = home; bot.memory["w:trip"] = trip; bot.memory["w:leg"] = "work"
        TestUtils.getMockPlayer("botfight-watcher").use { watcher -> // residents stand still with nobody about
            watcher.location = home.crowd.centre
            bot.player.location = YARD
            val rat = npc(NPCs.GIANT_RAT_86, SWAMP)
            bot.player.attack(rat)
            var ticks = 0
            while (ticks < 300 && bot.player.properties.combatPulse.getVictim() === rat) { ticks++; WorldBots.organise(); WorldBots.think(bot); tick(bot.player) }
            assertTrue(ticks in FightProgress.PACING..FightProgress.LIMIT + 1, "after $ticks ticks")
        }
    }
}
