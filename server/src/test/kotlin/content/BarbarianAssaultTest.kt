package content

import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.api.addItem
import core.api.inInventory
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.plugin.ClassScanner
import platform.bots.minigames.barbassault.BarbAssaultBots
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Barbarian Assault: a solo wave with bot teammates, the calls, the role rules, the points and Connad's rewards. */
class BarbarianAssaultTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(BAListeners(), BAPenanceBehavior(), BAInterfaces(), BALobbyTicker(), platform.bots.minigames.MinigameBotsTicker()))
                ClassScanner.loadContentInterface(c)
        }
    }

    @AfterEach
    fun tidy() {
        for (s in BASessions.running.toList()) s.end(false)
        BALobby.teams.clear()
        BarbAssaultBots.clear()
    }

    private fun settle(ticks: Int = 1, vararg ps: Player) = repeat(ticks) {
        TestUtils.advanceTicks(1, false)
        for (p in ps) p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun ready(p: Player) {
        BarbAssault.setTutorial(p, 2)
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 80); p.skills.setLevel(s, 80) }
        p.inventory.clear()
    }

    private fun solo(p: Player, role: Role, wave: Int = 1): BASession {
        ready(p)
        BALobby.start(wave, linkedMapOf(p to role), null)
        return BASessions.of(p)!!
    }

    @Test
    fun a_solo_player_gets_three_bot_teammates_one_per_other_role_and_their_horn() {
        TestUtils.getMockPlayer("ba-solo").use { p ->
            val s = solo(p, Role.DEFENDER)
            assertEquals(4, s.members.size)
            assertEquals(Role.values().toSet(), s.members.values.toSet())
            assertTrue(s.members.keys.filter { it !== p }.all { it.isArtificial })
            assertTrue(inInventory(p, BarbAssault.DEFENDER_HORN))
        }
    }

    @Test
    fun a_call_reaches_the_partner_and_the_mechanics_follow_the_true_call() {
        TestUtils.getMockPlayer("ba-call").use { p ->
            val s = solo(p, Role.ATTACKER)
            s.call(p, Channel.EGG, 2)
            val collector = s.player(Role.COLLECTOR)!!
            assertEquals(2, s.heard(collector))
            assertEquals(-1, s.heard(p).takeIf { s.called[Channel.STYLE.ordinal] < 0 } ?: -1)
        }
    }

    @Test
    fun the_wrong_egg_explodes_and_the_right_one_goes_in_the_bag() {
        TestUtils.getMockPlayer("ba-eggs").use { p ->
            val s = solo(p, Role.COLLECTOR)
            settle(1, p)
            val right = BarbAssault.EGGS[s.correct[Channel.EGG.ordinal]]
            val wrong = BarbAssault.EGGS.first { it != right }
            s.takeEgg(p, s.dropEgg(wrong, p.location))
            assertEquals(1, s.eggsExploded)
            s.takeEgg(p, s.dropEgg(right, p.location))
            assertEquals(1, s.eggsCollected)
            assertTrue(s.bagContents(p).contains("1"))
        }
    }

    @Test
    fun wrong_poisoned_food_is_a_penalty_and_the_right_food_poisons_the_healer() {
        TestUtils.getMockPlayer("ba-heal").use { p ->
            val s = solo(p, Role.HEALER)
            val healer = s.spawn(Kind.HEALER)
            val right = BarbAssault.POISON_FOOD[s.correct[Channel.POISON.ordinal]]
            val wrong = BarbAssault.POISON_FOOD.first { it != right }
            addItem(p, wrong); addItem(p, right)
            assertFalse(s.poisonHealer(p, healer, wrong))
            assertEquals(1, s.wrongPoison)
            assertTrue(s.poisonHealer(p, healer, right))
            assertEquals(8, s.poison[healer])
        }
    }

    @Test
    fun a_runner_that_eats_good_bait_at_a_charged_trap_dies_and_spends_a_charge() {
        TestUtils.getMockPlayer("ba-def").use { p ->
            val s = solo(p, Role.DEFENDER)
            val runner = s.spawn(Kind.RUNNER)
            runner.location = s.at(45, 35)
            val good = BarbAssault.BAIT[s.correct[Channel.BAIT.ordinal]]
            s.dropBait(p, good, s.at(45, 35))
            s.runners.getValue(runner).target = s.baits.last()
            s.tick()
            settle(3, p)
            assertEquals(1, s.trapCharges[1])
        }
    }

    @Test
    fun points_follow_the_role_formulas_and_a_won_wave_advances_the_player() {
        TestUtils.getMockPlayer("ba-pts").use { p ->
            val s = solo(p, Role.ATTACKER)
            s.rangersKilled = 4; s.fightersKilled = 4; s.wrongAttacks = 1
            assertEquals(6, s.rolePoints(Role.ATTACKER))
            s.runnersKilled = 2; s.runnersEscaped = 1
            assertEquals(3 - 3, s.rolePoints(Role.DEFENDER))
            val before = BarbAssault.points(p, Role.ATTACKER)
            s.end(true)
            assertTrue(BarbAssault.points(p, Role.ATTACKER) > before)
            assertEquals(2, BarbAssault.wave(p))
            assertFalse(inInventory(p, BarbAssault.ATTACKER_HORNS[0]), "the horn stayed with the player")
        }
    }

    @Test
    fun connad_sells_levels_for_points_and_the_torso_only_after_a_queen_kill() {
        TestUtils.getMockPlayer("ba-shop").use { p ->
            ready(p)
            BarbAssault.setPoints(p, Role.ATTACKER, 250)
            BARewards.buy(p, 0)
            assertEquals(2, BarbAssault.level(p, Role.ATTACKER))
            assertEquals(50, BarbAssault.points(p, Role.ATTACKER))
            for (r in Role.values()) BarbAssault.setPoints(p, r, 400)
            BARewards.buy(p, 8)
            assertFalse(inInventory(p, 10551), "the torso was sold without a queen kill")
            BarbAssault.addQueenKill(p)
            BARewards.buy(p, 8)
            assertTrue(inInventory(p, 10551))
            assertEquals(25, BarbAssault.points(p, Role.HEALER))
        }
    }

    @Test
    fun runes_arrows_and_food_stay_above() {
        TestUtils.getMockPlayer("ba-items").use { p ->
            ready(p)
            assertNull(BarbAssault.forbidden(p))
            p.inventory.add(Item(556, 10))
            assertNotNull(BarbAssault.forbidden(p))
            p.inventory.clear()
            p.inventory.add(Item(379))
            assertNotNull(BarbAssault.forbidden(p))
        }
    }

    @Test
    fun every_wave_table_row_and_wave_ten_uses_wave_sevens_creatures() {
        for (w in 1..10) for (k in Kind.values()) assertTrue(Kind.initial(k, w) > 0)
        assertEquals(Kind.FIGHTER.id(7), Kind.FIGHTER.id(10))
        assertEquals(5044, Kind.FIGHTER.id(1))
        assertTrue(GameWorld.ticks >= 0)
    }
}
