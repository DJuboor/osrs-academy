package core.bots

import MockPlayer
import TestUtils
import content.area.tzhaar.TzhaarFightPitsPlugin
import content.minigame.clanwars.ClanWarsFreeForAll
import core.game.activity.ActivityManager
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.*
import platform.bots.minigames.clanwars.FfaBots
import platform.bots.minigames.fightpits.FightPitsBots

/** The TzHaar Fight Pit's and the free-for-all arenas' bots: near the level of whoever comes, and how they fight there ([Tactics]). */
class OpenFightBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            core.game.ge.GEDB.init("ge_test.db")
            for (t in listOf(core.game.system.timer.impl.Frozen(), core.game.system.timer.impl.FrozenImmunity())) core.game.system.timer.TimerRegistry.registerTimer(t)
            for (s in listOf(content.skill.magic.IceSpells(), content.skill.magic.BloodSpells(), content.skill.magic.FireSpell(), content.skill.magic.WaterSpell(), content.skill.magic.AirSpell(), content.skill.magic.EarthSpell(), content.skill.magic.SmokeSpells(), content.skill.magic.ShadowSpells())) s.newInstance(null)
            for (c in listOf(ClanWarsFreeForAll(), content.area.tzhaar.TzhaarListeners(), MinigameBotsTicker())) ClassScanner.loadContentInterface(c)
            if (ActivityManager.getActivity("fight pits") == null) ActivityManager.register(TzhaarFightPitsPlugin())
        }
    }

    @AfterEach fun off() {
        MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear()
        FfaBots.clear(); FightPitsBots.clear()
        TestUtils.advanceTicks(3, false)
    }

    private fun only(key: String, n: Int) {
        platform.rl.Seed.seed(1)
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
        for (k in listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride[key] = n
    }

    private fun person(name: String, level: Int): MockPlayer = TestUtils.getMockPlayer(name).also { p ->
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, level); p.skills.setLevel(s, level) }
        p.skills.updateCombatLevel()
    }

    private fun Player.combat() = properties.currentCombatLevel

    @Test fun a_level_fifty_persons_fight_pit_is_near_their_level_and_the_round_has_a_winner() {
        only("sc", 0)
        person("pit-mid", 42).use { me ->
            me.setAttribute("fight_pits", true)
            me.location = Location(2399, 5172, 0)
            var waited = 0
            while (!TzhaarFightPitsPlugin.fighting() && waited++ < 1500) { FightPitsBots.tick(); TestUtils.advanceTicks(1, false) }
            val round = TzhaarFightPitsPlugin.battle().toList()
            assertEquals(1 + FightPitsBots.DEFAULT, round.size, "in the round: ${round.map { it.username }}")
            val off = (round - me).map { it.combat() - me.combat() }
            assertEquals(5, off.count { Math.abs(it) <= 15 }, "a level ${me.combat()} meets ${round.map { it.combat() }}")
            assertEquals(1, off.count { it > 20 }, "one well above them: $off")
            // the person stands there: the bots play it out among themselves and with them
            var fought = 0
            while (TzhaarFightPitsPlugin.fighting() && fought++ < 1500) { FightPitsBots.tick(); TestUtils.advanceTicks(1, false) }
            assertTrue(fought in 1 until 1500, "no winner after $fought ticks: ${TzhaarFightPitsPlugin.battle().map { it.username }}")
        }
    }

    @Test fun a_free_for_all_arena_is_mostly_near_the_person_at_its_door_and_still_mixed() {
        only("ffa", 45)
        person("ffa-mid", 42).use { me ->
            me.location = Location(3271, 3690, 0)
            TestUtils.advanceTicks(250, false)
            val safe = FfaBots.bots.filter { ClanWarsFreeForAll.SAFE.arena.insideBorder(it.player.location) }
            val near = safe.count { Math.abs(it.player.combat() - me.combat()) <= 20 }
            assertTrue(near >= safe.size / 2, "$near of ${safe.size} near level ${me.combat()}: ${safe.map { it.player.combat() }}")
            assertTrue(safe.any { it.player.combat() >= Levels.MAXED }, "nobody maxed in the arena: ${safe.map { it.player.combat() }}")
        }
    }

    private fun fighter(able: Competence, ranged: Boolean, at: Location): MinigameBot {
        val levels = Levels.combat(70, 0)
        return FfaBots.spawn(at).also { FfaBots.refit(it, BotProfile("${if (ranged) "ranged" else "melee"}:safe", levels, Levels.tierFor(70, 70), 0.7, able)); it.player.location = at }
    }

    @Test fun the_skilled_finish_the_hurt_and_answer_a_call_and_a_novice_hits_the_nearest() {
        only("sc", 0)
        val at = Location(2815, 5530, 0)
        person("tac-near", 70).use { near -> person("tac-hurt", 70).use { hurt ->
            near.location = at.transform(1, 0, 0); hurt.location = at.transform(4, 0, 0)
            hurt.skills.lifepoints = 10
            val foes = listOf<Player>(near, hurt)
            assertSame(near, Tactics.choose(fighter(Competence.NOVICE, false, at), foes))
            val skilled = fighter(Competence.SKILLED, false, at)
            assertSame(hurt, Tactics.choose(skilled, foes))
            hurt.fullRestore()
            assertSame(near, Tactics.choose(skilled, foes))
            assertSame(hurt, Tactics.choose(skilled, foes, called = hurt))
        } }
    }

    @Test fun a_skilled_ranger_steps_away_from_a_frozen_fighter_and_a_novice_stands() {
        only("sc", 0)
        val at = Location(2815, 5530, 0)
        person("tac-frozen", 70).use { foe ->
            foe.location = at.transform(1, 0, 0)
            core.api.registerTimer(foe, core.api.spawnTimer<core.game.system.timer.impl.Frozen>(20, true))
            val archer = fighter(Competence.SKILLED, true, at); val novice = fighter(Competence.NOVICE, true, at)
            for (b in listOf(archer, novice)) {
                foe.properties.combatPulse.attack(b.player)
                assertEquals(b === archer, Tactics.footwork(b, listOf(foe)) { true }, "${b.profile.competence}")
            }
            TestUtils.advanceTicks(4, false)
            assertTrue(maxOf(Math.abs(archer.player.location.x - foe.location.x), Math.abs(archer.player.location.y - foe.location.y)) >= 2, "still beside it")
        }
    }
}
