package core.rl

import content.skill.summoning.BurdenBeast
import content.skill.summoning.Familiar
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.repository.Repository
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
 * boss_trip: boss_pvm1's trips with a 2009 tripper's familiar and the pack's upkeep. The pack yak comes
 * summoned and loaded and gives its supplies up one at a time; the unicorn stallion's Healing Aura heals 15% for a scroll
 * and 20 special points; empty vials drop; what lies on the room's floor is seen and taken; a familiar never outlives its
 * episode.
 */
@Suppress("UNCHECKED_CAST")
class TripTest {
    companion object {
        init {
            PvmTest // its setup: the generals, the Queen, the dungeon's multi-combat
            content.skill.summoning.PackYakNPC().newInstance(null)
            content.skill.summoning.UnicornStallionNPC().newInstance(null)
            content.item.PickupPlugin().newInstance(null) // a ground item's Take and an item's Drop (a pool world's class scan has them)
            core.game.global.action.DropListener().defineListeners()
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "rltripa"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(): Player = Agents.get(NAME)!!.player!!
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private val spaces: Map<String, Map<String, Any?>> by lazy { tool("env_contract")["spaces"] as Map<String, Map<String, Any?>> }
    /** The space of [NAME]'s episode: boss_trip's, or boss_seat's for the tests that play it. */
    private fun spaceName() = Env.episode(NAME)?.task?.space ?: Boss.TRIP_SPACE
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (spaces[spaceName()]!!["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        assertEquals((c["columns"] as List<String>).size, v.size, "$entry's columns")
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }
    private fun act(vararg a: Pair<String, Int>) = Boss.layout(spaceName()).heads.keys.map { h -> a.firstOrNull { it.first == h }?.second ?: 0 }
    private fun step(a: List<Int>) = tool("env_step", "player" to NAME, "act" to a, "ticks" to 1)

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = Boss.BOSSES.map { it.area }
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    private fun mine(): List<Familiar> = Repository.npcs.filterIsInstance<Familiar>().filter { it.owner === p() && it.isActive }

    /** rs_rl.boss.BossBaseline's trip with its upkeep: protect from melee and Piety, the special then the whip on the boss, food
     *  and potions by thresholds; the unicorn's heal under 70%, a pack yak's supplies as they run low with two slots free,
     *  empty vials dropped, the floor's supplies taken between kills. */
    private fun plan(r: Map<String, Any?>): List<Int> {
        val s = cols(r, "self"); val fm = cols(r, "familiar"); val n = cols(r, "npcs"); val m = mask(r)
        fun ok(h: String, k: Int) = m[h]!![k] == 1
        val a = HashMap<String, Int>()
        val idle = n["boss_alive"] == 0.0
        if (!idle && s["protect_melee"] == 0.0 && ok("prayer", 3)) a["prayer"] = 3
        if (!idle && s["boost_on"] == 0.0 && ok("boost", 1)) a["boost"] = 1
        val hp = s["hitpoints"]!! / s["max_hitpoints"]!!
        if (hp < 0.55 && ok("food", 1)) a["food"] = if (hp < 0.35 && ok("food", 3)) 3 else 1
        a["potion"] = listOf(4 to (s["prayer"]!! * 99 < 25), 5 to (hp < 0.35 && !ok("food", 1)), 6 to (s["attack_boost"]!! < 0 || s["strength_boost"]!! < 0), 1 to true, 2 to true, 3 to true)
            .firstOrNull { (k, want) -> want && ok("potion", k) }?.first ?: 0
        val free = s["free_slots"]!! * 28
        a["familiar"] = when {
            ok("familiar", 1) && hp < 0.7 -> 1
            ok("familiar", 2) -> 2
            free >= 2 -> listOf("food" to 0.5, "prayer_doses" to 0.4, "brew_doses" to 0.4, "restore_doses" to 0.4).withIndex()
                .firstOrNull { (k, c) -> s[c.first]!! < c.second && ok("familiar", 3 + k) }?.let { 3 + it.index } ?: 0
            else -> 0
        }
        a["inventory"] = if (ok("inventory", 1)) 1 else if (idle && free >= 2 && ok("inventory", 2)) 2 else 0
        if (ok("target", 1)) { a["attack"] = if (ok("attack", 2)) 2 else 1; a["target"] = 1 }
        assertTrue(fm.keys.containsAll(listOf("with_yak", "with_unicorn")))
        return Boss.layout(spaceName()).heads.keys.map { a[it] ?: 0 }
    }

    /** A trip with [familiar] against Graardor under [plan]: its info.fight, and what it saw on the way. */
    private fun trip(familiar: String, seed: Long, seen: MutableMap<String, Int>): Map<String, Any?> {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TRIP_TASK, "seed" to seed, "general" to "graardor", "trip" to true, "familiar" to familiar)
        fun count(k: String) { seen[k] = (seen[k] ?: 0) + 1 }
        for (i in 0 until Boss.TRIP) {
            r = step(plan(r))
            val did = (r["info"] as Map<String, Any?>)["did"].toString()
            for (k in listOf("withdraw", "drop vial", "take", "special", "summon")) if (did.contains(k)) count(k)
            val fm = cols(r, "familiar")
            if (fm["floor_supplies"]!! > 0) count("floor supplies")
            if (fm["floor_loot"]!! > 0) count("floor loot")
            if (fm["took"]!! > 0) count("took")
            if (r["terminated"] == true || r["truncated"] == true) break
        }
        val f = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        println("BENCH boss_trip $familiar seed $seed: $f seen $seen")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
        return f
    }

    @Test fun thePackYakComesLoadedAndGivesItsSuppliesUpOneAtATime() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TRIP_TASK, "seed" to 3L, "general" to "graardor", "trip" to true, "familiar" to "yak")
        val fm = cols(r, "familiar")
        assertEquals(1.0, fm["with_yak"]); assertEquals(1.0, fm["out"]); assertEquals(1.0, fm["pouches"], "a spare pouch")
        for (k in listOf("bob_shark", "bob_prayer", "bob_brew", "bob_restore")) assertEquals(1.0, fm[k], k)
        assertEquals((99 - Boss.YAK.summonCost) / 99.0, fm["summoning_points"]!!, 1e-9, "the summon's points spent")
        assertEquals(9, p().inventory.getAmount(Items.SHARK_385), "a shark given up for the spare pouch")
        assertEquals(1, mine().size)
        val bob = mine()[0] as BurdenBeast
        assertEquals(30, bob.container.itemCount())
        // the kit leaves one slot free: withdrawing a shark takes it, and then no withdrawal is open
        assertEquals(listOf(1, 0, 0, 1, 1, 1, 1), mask(r)["familiar"], "the scroll (Winter Storage) and a summon closed; every withdrawal open")
        r = step(act("familiar" to 3))
        assertEquals(10, p().inventory.getAmount(Items.SHARK_385))
        assertEquals(11 / 12.0, cols(r, "familiar")["bob_shark"]!!, 1e-9)
        assertEquals(1.0, cols(r, "familiar")["withdrew"])
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 0), mask(r)["familiar"], "no slot free")
        // eating it frees the slot, and the eat counts as one shark, the withdrawal none
        p().skills.lifepoints = 50
        r = step(act("food" to 1))
        assertEquals(1, (r["obs"] as Map<String, List<Double>>)["events"]!![4].toInt(), "one shark eaten")
        assertEquals(1, mask(r)["familiar"]!![3])
        // a restart in place leaves one familiar, the new one's
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
        assertTrue(Repository.npcs.none { it is Familiar && it.isActive && it.name.contains("yak", true) && (it as Familiar).owner.name == NAME }, "the familiar leaves with its player")
    }

    @Test fun theUnicornsHealingAuraHealsFifteenPercentForAScroll() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TRIP_TASK, "seed" to 4L, "general" to "graardor", "trip" to true, "familiar" to "unicorn")
        assertEquals(1.0, cols(r, "familiar")["with_unicorn"]); assertEquals(1.0, cols(r, "familiar")["scrolls"])
        assertEquals(8, p().inventory.getAmount(Items.SHARK_385), "two sharks given up: the spare pouch and the scrolls")
        assertEquals(0, mask(r)["familiar"]!![1], "no heal at full hitpoints")
        p().skills.lifepoints = 50
        r = step(act())
        assertEquals(1, mask(r)["familiar"]!![1])
        r = step(act("familiar" to 1))
        assertEquals(50 + 14, p().skills.lifepoints, "15% of 99")
        assertEquals(49.0 / 50, cols(r, "familiar")["scrolls"]!!, 1e-9)
        assertEquals(40.0 / 60, cols(r, "familiar")["special_points"]!!, 1e-9)
        assertEquals(14 / 20.0, cols(r, "familiar")["healed"]!!, 1e-9)
        assertEquals(-0.005, ((r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>)["supplies"]!!, 1e-12, "a scroll is a supply")
        // three casts spend the 60 points
        p().skills.lifepoints = 20
        r = step(act("familiar" to 1)); r = step(act("familiar" to 1))
        assertEquals(0, mask(r)["familiar"]!![1], "out of special points")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun theFloorsSuppliesAreSeenAndTakenAndVialsDropped() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TRIP_TASK, "seed" to 5L, "general" to "graardor", "trip" to true, "familiar" to "yak")
        val at = p().location.transform(2, 0, 0)
        GroundItemManager.create(Item(Items.SUPER_RESTORE3_3026), at, p())
        GroundItemManager.create(Item(Items.RUNE_PLATEBODY_1127), at.transform(0, 1, 0), p())
        r = step(act())
        val fm = cols(r, "familiar")
        assertEquals(1 / 8.0, fm["floor_supplies"]); assertEquals(1 / 8.0, fm["floor_loot"]); assertEquals(2 / 16.0, fm["supply_distance"])
        assertEquals(listOf(1, 0, 1, 1), mask(r)["inventory"], "no vial yet; a supply and loot to take")
        r = step(act("inventory" to 2))
        repeat(4) { r = step(act()) }
        assertEquals(1, p().inventory.getAmount(Items.SUPER_RESTORE3_3026), "the restore taken")
        assertEquals(0.0, cols(r, "familiar")["floor_supplies"])
        // an empty vial (what a potion's last dose leaves) in a shark's place: dropped
        p().inventory.remove(Item(Items.SHARK_385)); p().inventory.add(Item(Items.VIAL_229))
        r = step(act())
        assertEquals(1, mask(r)["inventory"]!![1])
        r = step(act("inventory" to 1)); r = step(act())
        assertEquals(0, p().inventory.getAmount(Items.VIAL_229), "the vial dropped")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun anAccountSetsTheLevelsTheGearAndTheSupplies() = world {
        tool("env_reset", "player" to NAME, "task" to Boss.TRIP_TASK, "seed" to 6L, "general" to "graardor", "trip" to true, "familiar" to "none",
            "account" to mapOf("stats" to mapOf("Attack" to 70, "Strength" to 75, "Prayer" to 70), "gear" to "rune", "supplies" to 0.5))
        val sk = p().skills
        assertEquals(listOf(70, 75, 99, 70), listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.PRAYER).map { sk.getStaticLevel(it) })
        assertEquals(70.0, sk.prayerPoints, 1e-9)
        for (id in listOf(Items.ABYSSAL_WHIP_4151, Items.RUNE_DEFENDER_8850, Items.RUNE_PLATEBODY_1127, Items.RUNE_PLATELEGS_1079, Items.OBSIDIAN_CAPE_6568))
            assertTrue(p().equipment.contains(id, 1), "$id worn: the main set kept, the armour a mid-level account's")
        assertTrue(!p().equipment.contains(Items.BANDOS_CHESTPLATE_11724, 1) && !p().equipment.contains(Items.BERSERKER_RING_6737, 1))
        assertEquals(5, p().inventory.getAmount(Items.SHARK_385)); assertEquals(3, p().inventory.getAmount(Items.PRAYER_POTION4_2434), "half of five, rounded")
        assertEquals(1, p().inventory.getAmount(Items.BANDOS_GODSWORD_11696), "the special's weapon kept")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun anAccountsOwnGearAndPackAreTheFightsKitAsASeatReadsIt() = world {
        // Given a seat-like character: its own worn gear, lobsters and a regular attack potion, at the live world's attack speed
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TRIP_TASK, "seed" to 7L, "general" to "graardor", "trip" to true,
            "familiar" to "none=1,yak=0", "attack_speed" to 2.0, "account" to mapOf(
                "worn" to listOf(Items.ABYSSAL_WHIP_4151, Items.RUNE_DEFENDER_8850, Items.RUNE_PLATEBODY_1127, Items.RUNE_PLATELEGS_1079, Items.DRAGON_BOOTS_11732)
                    .map { mapOf("id" to it) },
                "inventory" to listOf(mapOf("id" to Items.BANDOS_GODSWORD_11696), mapOf("id" to Items.LOBSTER_379, "count" to 10),
                    mapOf("id" to Items.ATTACK_POTION4_2428, "count" to 1), mapOf("id" to Items.PRAYER_POTION4_2434, "count" to 2))))
        assertTrue(p().equipment.contains(Items.RUNE_PLATEBODY_1127, 1) && p().inventory.getAmount(Items.LOBSTER_379) == 10, "the given gear and pack")
        assertTrue(mine().isEmpty(), "no familiar: the weights give none")
        assertEquals(2.0, p().getAttribute(platform.scaling.Scaling.ATTACK_SPEED, 0.0), "the set's attack speed on the player")
        // When the food head eats
        r = step(act("food" to 1))
        // Then a lobster goes: the kit is the character's own, not the trained sharks
        assertEquals(9, p().inventory.getAmount(Items.LOBSTER_379))
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aTripsDeathReportsTheCoinsItLostAndAKillsMeanDrop() = world {
        // Given a trip on the kit with no familiar
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TRIP_TASK, "seed" to 8L, "general" to "graardor", "trip" to true, "familiar" to "none")
        r = step(act())
        // When the character dies
        p().impactHandler.manualHit(p(), p().skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        for (i in 0 until 20) { r = step(act()); if (r["terminated"] == true) break }
        // Then the trip's result has what the death lost (what DeathTask does not keep) and the boss's mean drop, in guide coins
        val fight = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        assertEquals(true, fight["died"])
        assertTrue((fight["gp_lost"] as Number).toLong() > 0 && (fight["drop_gp"] as Number).toLong() > 0, "$fight")
        // and the reward's death part charges those coins as kills of the mean drop (Boss.lostPrice) on top of the death
        val lost = Boss.lostPrice((fight["gp_lost"] as Number).toDouble() / (fight["drop_gp"] as Number).toDouble())
        assertEquals(Boss.DEATH - Boss.KILL * lost, ((r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>)["death"]!!, 1e-3) // drop_gp is reported rounded to the coin
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aDearKitSeesItsRiskAndADeathOnItPaysPastTheOldCap() = world {
        // Given a trip on a character's own gear and pack (a seat's account), worth far more than the old cap's 5 kills
        var r = tool("env_reset", "player" to NAME, "task" to Boss.SEAT_TASK, "seed" to 8L, "general" to "graardor", "trip" to true, "familiar" to "none",
            "account" to mapOf("worn" to listOf(Items.BANDOS_CHESTPLATE_11724, Items.BANDOS_TASSETS_11726, Items.ABYSSAL_WHIP_4151, Items.DRAGON_BOOTS_11732,
                Items.AMULET_OF_FURY_6585, Items.DRAGONFIRE_SHIELD_11283).map { mapOf("id" to it) },
                "inventory" to listOf(mapOf("id" to Items.BANDOS_GODSWORD_11696), mapOf("id" to Items.SHARK_385, "count" to 10))))
        r = step(act())
        val risk = cols(r, "risk")["at_risk"]!!
        // When the character dies
        p().impactHandler.manualHit(p(), p().skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        for (i in 0 until 20) { r = step(act()); if (r["terminated"] == true) break }
        // Then the risk entry showed what it lost (log10(1 + kills) / 2), and the death part charges it past the old cap
        val fight = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        val lost = (fight["gp_lost"] as Number).toDouble() / (fight["drop_gp"] as Number).toDouble()
        assertTrue(lost > Boss.LOST_CAP, "lost $lost kills: $fight")
        assertEquals(kotlin.math.log10(1 + lost) / 2, risk, 0.05, "the risk shown before the death")
        assertEquals(Boss.DEATH - Boss.KILL * Boss.lostPrice(lost), ((r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>)["death"]!!, 1e-3) // drop_gp is reported rounded to the coin
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aTripsLeaveHeadTeleportsOutAfterTheCastEndingTheTripWithNoDeath() = world {
        // Given a trip under way
        var r = tool("env_reset", "player" to NAME, "task" to Boss.SEAT_TASK, "seed" to 8L, "general" to "graardor", "trip" to true, "familiar" to "none")
        assertEquals(1, mask(r)["leave"]!![1], "the teleport open")
        // When the leave head casts it
        r = step(act("leave" to 1))
        // Then the trip goes on for the cast (nothing else done, the teleport shut), and ends TELEPORT_TICKS after it with no death
        var steps = 1
        while (r["terminated"] != true && steps < 10) { assertEquals(0, mask(r)["leave"]!![1]); r = step(act("food" to 1)); steps++ }
        val fight = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        assertEquals(Boss.TELEPORT_TICKS, steps, "out on the cast's third tick: $fight")
        assertEquals(true, fight["teleported"]); assertEquals(false, fight["died"])
        assertEquals(0, fight["food_used"], "nothing eaten while it went off")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aSeatLikeCharactersOverloadIsDrunkOnTheSuperAttacksHead() = world {
        // Given a character's own pack with an overload(4) and no super attack
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TRIP_TASK, "seed" to 9L, "general" to "graardor", "trip" to true, "familiar" to "none",
            "account" to mapOf("worn" to listOf(mapOf("id" to Items.ABYSSAL_WHIP_4151)),
                "inventory" to listOf(mapOf("id" to Items.BANDOS_GODSWORD_11696), mapOf("id" to 14713, "count" to 1), mapOf("id" to Items.SHARK_385, "count" to 5))))
        assertEquals(1, mask(r)["potion"]!![1], "the super attack's option open on the overload")
        // When the potion head drinks the super attack's kind
        r = step(act("potion" to 1))
        // Then the overload goes down a dose
        assertEquals(0, p().inventory.getAmount(14713)); assertEquals(1, p().inventory.getAmount(14714), "overload(3)")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aDrawnAccountIsANewCharacterEachEpisode() = world {
        // Given drawn accounts over several resets
        val seen = HashSet<List<Any>>()
        repeat(6) { i ->
            tool("env_reset", "player" to NAME, "task" to Boss.TRIP_TASK, "seed" to 10L + i, "general" to "graardor", "trip" to true, "familiar" to "none",
                "account" to mapOf("draw" to true))
            val sk = p().skills
            val food = listOf(Items.SHARK_385, Items.LOBSTER_379, Items.SWORDFISH_373, Items.MONKFISH_7946, Items.MANTA_RAY_391).first { p().inventory.getAmount(it) > 0 }
            assertTrue(sk.getStaticLevel(Skills.ATTACK) >= 75 && sk.getStaticLevel(Skills.PRAYER) >= 43, "the godsword's Attack and a protection prayer")
            assertEquals(1, p().inventory.getAmount(Items.BANDOS_GODSWORD_11696))
            seen.add(listOf(sk.getStaticLevel(Skills.ATTACK), sk.getStaticLevel(Skills.DEFENCE), food, p().equipment.contains(Items.RUNE_PLATEBODY_1127, 1)))
        }
        // Then the characters differ
        assertTrue(seen.size >= 4, "drawn characters: $seen")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aTripsKillsDropLootAndTheUpkeepKeepsItGoing() = world {
        val seen = HashMap<String, Int>()
        var kills = 0
        for ((i, fam) in listOf("yak", "unicorn").withIndex()) {
            val f = trip(fam, 7L + i, seen)
            assertEquals(fam, f["familiar"]); kills += f["kills"] as Int
            assertTrue(f["died"] == true || f["timeout"] == true)
        }
        assertTrue(kills >= 1, "a kill: $seen")
        assertTrue((seen["floor loot"] ?: 0) + (seen["floor supplies"] ?: 0) > 0, "a kill's drop on the floor (drop tables on in trips): $seen")
        assertTrue((seen["withdraw"] ?: 0) > 0 && (seen["special"] ?: 0) > 0, "the yak's supplies withdrawn and the unicorn's heal cast: $seen")
    }

    /** Rooms: env_reset's room puts each room's players in one chamber, their fights counting their own damage. */
    @Test fun aRoomsPlayersShareOneChamber() = world {
        val names = listOf("rlrooma", "rlroomb", "rlroomc", "rlroomd")
        assertTrue(runCatching { tool("env_reset", "players" to names.take(3), "task" to Boss.TRIP_TASK, "seed" to 9L, "general" to "graardor", "trip" to true, "familiar" to "none", "room" to 2) }.isFailure,
            "a room count that does not divide the players")
        tool("env_reset", "players" to names, "task" to Boss.TRIP_TASK, "seed" to 9L, "general" to "graardor", "trip" to true, "familiar" to "none", "room" to 2)
        val e = names.map { Env.episode(it)!! }
        assertEquals(e[0].anchor, e[1].anchor); assertEquals(e[2].anchor, e[3].anchor)
        assertTrue(e[0].anchor != e[2].anchor, "the next room is the next chamber")
        assertTrue(e.all { it.fight!!.shared })
        tool("env_logout", "players" to names); Lockstep.step(5)
    }
}
