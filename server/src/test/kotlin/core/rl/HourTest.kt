package core.rl

import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Boss
import platform.rl.Env
import platform.rl.Lockstep
import platform.rl.PlayArea

/**
 * boss_hour: a game hour of trips from a bank. The first kit and the way in are charged at the start; a
 * leave charges the way out, the bank and the way in, and the next trip starts at the door on a new kit and familiar;
 * a death charges its own way back; with no kit left a leave is closed and a death ends the hour.
 */
@Suppress("UNCHECKED_CAST")
class HourTest {
    companion object {
        init { TripTest }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "rlhoura"
        private val LEGS = mapOf("inbound" to 500, "out" to 30, "bank" to 20, "death" to 300, "kits" to 3)
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(): Player = Agents.get(NAME)!!.player!!
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private fun space(name: String) = (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)[name]!!
    private val space: Map<String, Any?> by lazy { space(Boss.HOUR_SPACE) }
    private val seatSpace: Map<String, Any?> by lazy { space(Boss.SEAT_HOUR_SPACE) }
    private fun cols(r: Map<String, Any?>, entry: String, sp: Map<String, Any?> = space): Map<String, Double> {
        val c = (sp["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        assertEquals((c["columns"] as List<String>).size, v.size, "$entry's columns")
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }
    private val heads = Boss.HOUR_LAYOUT.heads.keys.toList()
    private fun act(vararg a: Pair<String, Int>) = heads.map { h -> a.firstOrNull { it.first == h }?.second ?: 0 }
    private fun step(a: List<Int>) = tool("env_step", "player" to NAME, "act" to a, "ticks" to 1)
    private fun ticks(r: Map<String, Any?>) = ((r["info"] as Map<String, Any?>)["ticks"] as Number).toInt()

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = Boss.ALL.map { it.area }
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    @Test fun aLeaveChargesTheWayBackAndStartsTheNextTripOnANewKit() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.HOUR_TASK, "seed" to 3L, "general" to "graardor", "familiar" to "yak", "legs" to LEGS)
        assertEquals(1.0 - 520.0 / Boss.HOUR, cols(r, "hour")["hour_left"]!!, 1e-9, "the first kit and the way in charged")
        assertEquals(2.0 / 3, cols(r, "hour")["kits_left"]!!, 1e-9)
        assertEquals(listOf(1, 1), mask(r)["leave"])
        // a shark eaten, then a leave: a new kit, the hour charged the way out, the bank and the way in
        p().skills.lifepoints = 50
        r = step(act("food" to 1))
        assertEquals(8, p().inventory.getAmount(Items.SHARK_385))
        val before = ticks(r)
        r = step(act("leave" to 1))
        assertEquals(before + 1 + 30 + 20 + 500, ticks(r), "a leave's legs")
        assertEquals(Boss.TIME + Boss.HOUR_TICK * (30 + 20 + 500), ((r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>)["time"]!!, 1e-9,
            "a leave's ticks priced at the kills they could have been")
        repeat(2) { r = step(act()) }
        assertEquals(9, p().inventory.getAmount(Items.SHARK_385), "a new kit")
        assertEquals(1.0 / 3, cols(r, "hour")["kits_left"]!!, 1e-9); assertEquals(0.2, cols(r, "hour")["trips"]!!, 1e-9)
        assertEquals(1.0, cols(r, "familiar")["out"]); assertEquals(1.0, cols(r, "familiar")["bob_shark"], "a new yak, loaded")
        assertEquals(1, familiars(p()), "one familiar")
        assertEquals(1.0, cols(r, "npcs")["boss_alive"], "the room as a new arrival finds it")
        // the last kit: a leave takes it, and then no leave is open
        r = step(act("leave" to 1)); r = step(act())
        assertEquals(listOf(1, 0), mask(r)["leave"], "no kit left in the bank")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun oneTripEndsAtTheLeaveWithNoRestock() = world {
        // rooms at the hour's bosses (Corp's): one_trip makes the hour's first trip the episode
        var r = tool("env_reset", "player" to NAME, "task" to Boss.HOUR_TASK, "seed" to 3L, "general" to "graardor", "familiar" to "yak", "legs" to LEGS, "one_trip" to true)
        assertEquals(listOf(1, 1), mask(r)["leave"])
        r = step(act())
        val before = ticks(r)
        r = step(act("leave" to 1))
        assertEquals(true, r["terminated"], "the leave ends the trip")
        assertEquals(before + 1, ticks(r), "no way back charged")
        val fight = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        assertEquals(1, fight["trips"]); assertEquals(0, fight["deaths"])
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aDeathChargesItsWayBackAndWithNoKitLeftEndsTheHour() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.HOUR_TASK, "seed" to 4L, "general" to "kril", "familiar" to "unicorn",
            "legs" to LEGS + mapOf("kits" to 2))
        r = step(act())
        val before = ticks(r)
        p().impactHandler.manualHit(p(), p().skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        var died = 0
        for (i in 0 until 20) {
            r = step(act())
            val f = (r["info"] as Map<String, Any?>)
            if (((f["parts"] as Map<String, Double>)["death"] ?: 0.0) < 0) { died++; break }
        }
        assertEquals(1, died)
        assertTrue(r["terminated"] != true, "a death with a kit left is the way back, not the end")
        assertTrue(ticks(r) >= before + 300 + 20 + 500, "a death's legs: ${ticks(r)}")
        repeat(2) { r = step(act()) }
        assertEquals(p().skills.maximumLifepoints, p().skills.lifepoints, "back at the door on a new kit")
        // no kit left: the next death ends the hour
        p().impactHandler.manualHit(p(), p().skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        for (i in 0 until 20) { r = step(act()); if (r["terminated"] == true) break }
        assertEquals(true, r["terminated"], "a death with no kit left ends the hour")
        val fight = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        assertEquals(2, fight["deaths"]); assertEquals(2, fight["trips"]); assertEquals(true, fight["hour"])
        assertTrue((fight["gp_lost"] as Number).toLong() > 0, "a death loses what it does not keep: $fight")
        assertEquals(0, fight["spares_left"], "each death's lost gear came out of the two spares")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aDeathWithNoSpareOfALostPieceEndsTheHour() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.HOUR_TASK, "seed" to 5L, "general" to "graardor", "familiar" to "yak",
            "legs" to LEGS + mapOf("spares" to 0))
        r = step(act())
        assertEquals(0.0, cols(r, "bank")["gear_spares"]); assertEquals(0.0, cols(r, "bank")["gp_lost"])
        // the three most valuable kept (DeathTask's choice): the rest is lost, and the bank has no spare to refit
        p().impactHandler.manualHit(p(), p().skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        for (i in 0 until 20) { r = step(act()); if (r["terminated"] == true) break }
        assertEquals(true, r["terminated"], "no kit can be made with a lost piece and no spare, kits left or not")
        val fight = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        assertEquals(1, fight["deaths"]); assertEquals(1, fight["trips"])
        val lost = (fight["gp_lost"] as Number).toDouble()
        assertTrue(Boss.dropValue("graardor") > 0 && lost > 0, "a kill's drop and the death's loss, in guide coins")
        assertEquals(Boss.DEATH - Boss.KILL * kotlin.math.min(Boss.LOST_CAP, lost / Boss.dropValue("graardor")),
            ((r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>)["death"]!!, 1e-9, "the lost coins priced at the kills they would take, at most LOST_CAP")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aSeatHoursLeaveRestocksTheCharactersOwnKitNotTheGenerals() = world {
        // Given a seat hour on a character's own levels, gear and pack
        val seatHeads = Boss.SEAT_HOUR_LAYOUT.heads.keys.toList()
        var r = tool("env_reset", "player" to NAME, "task" to Boss.SEAT_HOUR_TASK, "seed" to 6L, "general" to "graardor", "familiar" to "none",
            "legs" to LEGS, "account" to mapOf("stats" to mapOf("Attack" to 80),
                "worn" to listOf(Items.ABYSSAL_WHIP_4151, Items.RUNE_PLATEBODY_1127).map { mapOf("id" to it) },
                "inventory" to listOf(mapOf("id" to Items.LOBSTER_379, "count" to 10))))
        r = tool("env_step", "player" to NAME, "act" to seatHeads.map { 0 }, "ticks" to 1)
        // When it eats a lobster and leaves for the bank
        r = tool("env_step", "player" to NAME, "act" to seatHeads.map { if (it == "food") 1 else 0 }, "ticks" to 1)
        r = tool("env_step", "player" to NAME, "act" to seatHeads.map { if (it == "leave") 1 else 0 }, "ticks" to 1)
        // Then the next trip starts on the character's own kit again: its gear, a full pack of its lobsters, its levels
        assertTrue(p().equipment.contains(Items.RUNE_PLATEBODY_1127, 1), "its own body, not the general's kit")
        assertEquals(10, p().inventory.getAmount(Items.LOBSTER_379), "its pack laid out again")
        assertEquals(80, p().skills.getStaticLevel(core.game.node.entity.skill.Skills.ATTACK))
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aSeatHourAtEachOfItsBossesChargesItsOwnWayInAndRestocksItsKit() = world {
        val seatHeads = Boss.SEAT_HOUR_LAYOUT.heads.keys.toList()
        for (key in listOf("zilyana", "kreearra", "kq", "dks", "mole", "chaos", "kbd", "corp")) {
            // Given a seat hour at that boss on an account in the boss's own kit, no familiar
            val l = Boss.LEGS.getValue(key)
            val weapon = Boss.general(key)!!.kit.main[0]
            var r = tool("env_reset", "player" to NAME, "task" to Boss.SEAT_HOUR_TASK, "seed" to 7L, "general" to key, "familiar" to "none",
                "account" to mapOf("stats" to mapOf("Attack" to 90), "gear" to "kit", "supplies" to 0.5))
            assertEquals(1.0, cols(r, "general", seatSpace)[key], key)
            assertEquals(1.0 - (l.bank + l.inbound).toDouble() / Boss.HOUR, cols(r, "hour")["hour_left"]!!, 1e-9, "$key: the first kit and its own way in")
            assertTrue(p().equipment.contains(weapon, 1), "$key: its kit's weapon")
            // When it leaves for the bank
            r = tool("env_step", "player" to NAME, "act" to seatHeads.map { 0 }, "ticks" to 1)
            val before = ticks(r)
            r = tool("env_step", "player" to NAME, "act" to seatHeads.map { if (it == "leave") 1 else 0 }, "ticks" to 1)
            // Then the hour is charged its way out, the bank and its way in, and the next trip starts on that kit again
            assertEquals(before + 1 + l.out + l.bank + l.inbound, ticks(r), "$key: a leave's legs")
            repeat(2) { r = tool("env_step", "player" to NAME, "act" to seatHeads.map { 0 }, "ticks" to 1) }
            assertTrue(p().equipment.contains(weapon, 1), "$key: restocked on its kit")
            assertEquals(0, familiars(p()), "$key: no familiar")
            assertEquals(1.0, cols(r, "npcs")["boss_alive"], "$key: the room as a new arrival finds it")
            tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
        }
    }

    @Test fun aSeatHourShowsItsRiskAndPricesADeathWhole() = world {
        // Given boss_seat_hour: boss_hour's hour with boss_seat's risk entry after its others, its leave the hour's
        val seat = (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)[Boss.SEAT_HOUR_SPACE]!!
        // (the late entries every seat space appends for old nets, the terrain view, the mates and the build, come after it)
        val late = setOf("terrain", "mates", "build")
        assertEquals(listOf("hour", "bank", "risk"), (seat["observation"] as List<Map<String, Any?>>).map { it["name"] }.filter { it !in late }.takeLast(3))
        val seatHeads = Boss.SEAT_HOUR_LAYOUT.heads.keys.toList()
        var r = tool("env_reset", "player" to NAME, "task" to Boss.SEAT_HOUR_TASK, "seed" to 5L, "general" to "graardor", "familiar" to "none",
            "legs" to LEGS + mapOf("spares" to 0))
        r = tool("env_step", "player" to NAME, "act" to seatHeads.map { 0 }, "ticks" to 1)
        assertTrue(((r["obs"] as Map<String, List<Double>>)["risk"]!![0]) > 0.0, "a death now would lose something")
        // When the character dies
        p().impactHandler.manualHit(p(), p().skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        for (i in 0 until 20) { r = tool("env_step", "player" to NAME, "act" to seatHeads.map { 0 }, "ticks" to 1); if (r["terminated"] == true) break }
        // Then the death costs its lost coins whole (Boss.lostPrice), not capped at the hour's LOST_CAP
        val fight = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        val lost = (fight["gp_lost"] as Number).toDouble() / Boss.dropValue("graardor")
        assertEquals(Boss.DEATH - Boss.KILL * Boss.lostPrice(lost),
            ((r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>)["death"]!!, 1e-6, "lost $lost kills")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }
}

/** The active familiars [p] owns (a restock never leaves two). */
private fun familiars(p: Player) =
    core.game.world.repository.Repository.npcs.count { it is content.skill.summoning.Familiar && it.isActive && it.owner === p }
