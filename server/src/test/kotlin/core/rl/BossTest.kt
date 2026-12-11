package core.rl

import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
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
import kotlin.math.abs

/**
 * boss_graardor: a scripted bossing run (pray melee, Piety, the godsword's special, then the whip on the boss, eat and
 * drink by thresholds) enters the chamber, fights the boss's own AI and ends in a kill or a death with the reward its
 * terms add up to; a reset in place puts the boss and its sergeants back at full health, once each; the masks hold. In a
 * gwd-bandos play-area world each agent fights in its own copy of the chamber, and a seeded fight there ends tick for
 * tick as in the real chamber.
 */
@Suppress("UNCHECKED_CAST")
class BossTest {
    companion object {
        init {
            DuelMacroTest // its setup: ReplayTest's accounts and listeners, the equip handler, specials
            content.area.trollheim.GodwarsBossNPC().newInstance(null)
            content.area.trollheim.GodWarsMinionNPC().newInstance(null)
            content.item.WarstrikeSpecialHandler().newInstance(null)
            // the startup listener's zones (ZoneBuilder): the God Wars Dungeon is multi-combat
            core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance())
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "rlbossa"
        private val NAMES = listOf("rlbossa", "rlbossb", "rlbossc")
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(): Player = Agents.get(NAME)!!.player!!
    private fun act(vararg h: Pair<String, Int>) = Boss.HEADS.keys.map { h.toMap()[it] ?: 0 }
    private fun step(a: List<Int>) = tool("env_step", "player" to NAME, "act" to a, "ticks" to 1)
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)[Boss.SPACE]!! }
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }
    private fun fight(n: String = NAME) = Env.episode(n)!!.fight!!
    /** The boss and sergeants in [n]'s chamber (its copy's), each with its hitpoints. */
    private fun chamber(n: String = NAME) = Lockstep.onGame { val c = fight(n).chamber
        Repository.npcs.filter { c.insideBorder(it.location) && (it.id == Boss.BOSS || it.id in Boss.MINIONS) }
        .map { "${it.id}:${it.skills.lifepoints}/${it.skills.maximumLifepoints}" }.sorted() }.get()
    private fun remove(n: core.game.node.entity.npc.NPC) { n.isRespawn = false; n.clear(); Repository.npcs.remove(n); Repository.removeRenderableNPC(n) }
    private fun steps(names: List<String>, acts: List<List<Int>?>) = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>

    /** A lean lockstep world holding only the chamber. */
    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = listOf(Boss.PLAY_AREA)
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    /** The world's generator's state (RandomFunction.RANDOM), so a trace shows the tick two runs' draws part. */
    private fun generator(): Long = java.util.Random::class.java.getDeclaredField("seed").let { it.isAccessible = true; (it.get(core.tools.RandomFunction.RANDOM) as java.util.concurrent.atomic.AtomicLong).get() }

    /**
     * The baseline's seeded fight, a line a step from its chamber's reset: the tick, the generator, the player's
     * hitpoints, prayer and tile, each NPC's hitpoints, tile, whom it fights and its last swing, every tile from the
     * chamber's south-west corner. A full world makes the dungeon's followers around the chamber, which tick and draw
     * beside a player in the real chamber and stand still far from a copy, so after the reset they go (every NPC outside
     * the chamber), the generators are seeded again and the fight starts over in place (a null act: its chamber reset).
     */
    private fun trace(seed: Long): Pair<List<String>, Location> {
        tool("env_reset", "player" to NAME, "task" to Boss.TASK, "seed" to seed)
        val c0 = fight().chamber
        Lockstep.onGame { for (n in Repository.npcs.toTypedArray()) if (!c0.insideBorder(n.location)) remove(n); platform.rl.Seed.seed(seed) }.get()
        var r = steps(listOf(NAME), listOf(null))[0]
        val f = fight(); val x0 = f.chamber.southWestX; val y0 = f.chamber.southWestY
        val t0 = core.game.world.GameWorld.ticks
        fun at(l: Location) = "${l.x - x0},${l.y - y0},${l.z}"
        val out = arrayListOf("reset generator ${generator()} ${chamber()}")
        for (i in 0 until Boss.BUDGET) {
            r = steps(listOf(NAME), listOf(plan(r)))[0]
            val info = r["info"] as Map<String, Any?>
            val me = p()
            out.add("$i t${core.game.world.GameWorld.ticks - t0} gen ${generator()} hp ${me.skills.lifepoints} pr ${me.skills.prayerPoints} at ${at(me.location)} " +
                "dealt ${info["dealt"]} taken ${info["taken"]} did ${info["did"]} npcs " + f.npcs.joinToString(" ") { n -> n?.let {
                    "${it.id}:${it.skills.lifepoints}@${at(it.location)}>${it.properties.combatPulse.getVictim()?.let { v -> if (v === me) "me" else "other" }}" +
                        (it.getAttribute<Boss.Swing?>("rl:boss-swing", null)?.let { s -> "/${s.tick - t0}s${s.style}d${s.damage}" } ?: "") } ?: "-" } +
                if (r["terminated"] == true || r["truncated"] == true) " end ${info["fight"]}" else "")
            if (r["terminated"] == true || r["truncated"] == true) break
        }
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
        return out to f.start
    }

    /** The scripted baseline (rs_rl.boss.BossBaseline's rules): protect from melee and Piety on, the godsword's special
     *  on the boss while the bar is full, then the whip on it; a shark under 55% hitpoints and a karambwan with it under
     *  35%, a brew under 35% with no food left, a prayer potion under 25 prayer, a restore when drained, the super
     *  potions while they raise something. */
    private fun plan(r: Map<String, Any?>): List<Int> {
        val s = cols(r, "self"); val m = mask(r)
        fun ok(h: String, k: Int) = m[h]!![k] == 1
        val a = HashMap<String, Int>()
        if (s["protect_melee"] == 0.0 && ok("prayer", 3)) a["prayer"] = 3
        if (s["piety_on"] == 0.0 && ok("boost", 1)) a["boost"] = 1
        val hp = s["hitpoints"]!! / s["max_hitpoints"]!!
        if (hp < 0.55 && ok("food", 1)) a["food"] = if (hp < 0.35 && ok("food", 3)) 3 else 1
        a["potion"] = listOf(4 to (s["prayer"]!! * 99 < 25), 5 to (hp < 0.35 && !ok("food", 1)), 6 to (s["attack_boost"]!! < 0 || s["strength_boost"]!! < 0),
            1 to true, 2 to true, 3 to true).firstOrNull { (k, want) -> want && ok("potion", k) }?.first ?: 0
        if (ok("target", 1)) { a["attack"] = if (ok("attack", 2)) 2 else 1; a["target"] = 1 }
        return Boss.HEADS.keys.map { a[it] ?: 0 }
    }

    @Test fun aScriptedBossingRunEntersFightsAndEndsInAKillOrADeathWithItsRewardsTermsAddingUp() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TASK, "seed" to 5L)
        assertEquals(fight().start.x to fight().start.y, p().location.x to p().location.y, "at the door")
        assertTrue(fight().start != Boss.START, "in a copy of the chamber: ${fight().start}")
        assertTrue(p().properties.isMultiZone, "the dungeon is multi-combat, the copy too: the sergeants and the boss fight together")
        val n = cols(r, "npcs")
        for (k in listOf("boss", "strongstack", "steelwill", "grimspike")) assertEquals(1.0, n["${k}_alive"]!!, "$k alive at the start")
        assertEquals(listOf("6260:255/255", "6261:128/128", "6263:127/127", "6265:146/146"), chamber())
        var rewards = 0.0; var damage = 0.0; var time = 0.0; var supplies = 0.0; var ticks = 0; var last = r; var prayed = 0.0
        val seen = HashMap<String, Int>(); var incoming = 0 // the swings the player saw go out, by who and style; steps with a hit on its way
        val by = HashMap<String, IntArray>() // info.taken_by over the fight: hit and swings by source, style and overhead
        val t0 = System.nanoTime()
        for (i in 0 until Boss.BUDGET) {
            r = step(plan(r)); ticks++
            prayed += ((r["info"] as Map<String, Any?>)["shape"] as Map<String, Double>)["protected"]!!
            for ((k, v) in (r["info"] as Map<String, Any?>)["taken_by"] as Map<String, List<Int>>? ?: emptyMap())
                by.getOrPut(k) { IntArray(2) }.let { it[0] += v[0]; it[1] += v[1] }
            val parts = (r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>
            rewards += r["reward"] as Double; damage += parts["damage"]!!; time += parts["time"]!!; supplies += parts["supplies"]!!
            last = r
            val npcs = cols(r, "npcs")
            for ((k, v) in npcs) if (k.endsWith("_swung") && v == 1.0) {
                val who = k.removeSuffix("_swung"); val style = listOf("melee", "ranged", "magic").maxByOrNull { npcs["${who}_swing_$it"]!! }!!
                seen["$who $style"] = (seen["$who $style"] ?: 0) + 1 }
            if (cols(r, "self")["incoming_ticks"]!! > 0) incoming++
            if (r["terminated"] == true || r["truncated"] == true) break
        }
        val ms = (System.nanoTime() - t0) / 1e6 / ticks
        val info = last["info"] as Map<String, Any?>
        val fight = info["fight"] as Map<String, Any?>
        println("BENCH boss_graardor baseline: $fight in $ticks steps, ${"%.3f".format(ms)} ms a step, return ${info["return"]}; swings seen $seen, $incoming steps with a hit incoming")
        assertEquals(true, last["terminated"], "a kill or a death, not the budget: $fight")
        assertTrue(fight["killed"] == true || fight["died"] == true, "$fight")
        assertTrue((fight["dealt_boss"] as Int) > 0 && (fight["taken"] as Int) > 0, "both sides fought: $fight")
        // each sergeant's own style and the boss's two, seen as they go out
        assertTrue(listOf("strongstack melee", "steelwill magic", "grimspike ranged", "boss melee", "boss ranged").all { (seen[it] ?: 0) > 0 }, "swings seen: $seen")
        assertTrue(incoming > ticks / 4, "hits on their way: $incoming of $ticks steps")
        val parts = info["parts"] as Map<String, Double>
        if (fight["killed"] == true) assertEquals(Boss.KILL, parts["kill"]) else assertEquals(Boss.DEATH, parts["death"])
        assertEquals(Boss.DAMAGE * (fight["dealt_boss"] as Int) / 255.0, damage, 1e-9)
        assertEquals(Boss.TIME * ticks, time, 1e-9)
        assertEquals(Boss.SUPPLY * ((fight["food_used"] as Int) + (fight["doses_used"] as Int)), supplies, 1e-9)
        assertEquals(info["return"] as Double, rewards, 1e-9)
        assertEquals(rewards, (if (fight["killed"] == true) Boss.KILL else Boss.DEATH) + damage + time + supplies, 1e-9)
        // praying melee: the boss's melee and Strongstack's met right, the rest (the slams that reach the walk in from the
        // door, 2009's, and the other sergeants') met wrong, by max hit: a share between
        val right = fight["prayed_right"] as Double
        assertTrue(right > 0.3 && right < 1.0, "prayer correctness: step sum $prayed, share right $right")
        // the damage taken split by source, style and overhead: the boss's melee met by protect from melee takes nothing; every
        // hit that landed was a swing's
        val split = by.mapValues { it.value.toList() }
        assertTrue((by["graardor:melee:prayed"]?.get(1) ?: 0) > 0 && by["graardor:melee:prayed"]!![0] == 0, "$split")
        assertTrue(listOf("sergeant_steelwill:magic:unprayed", "sergeant_grimspike:ranged:unprayed").all { (by[it]?.get(1) ?: 0) > 0 }, "$split")
        assertTrue(by.values.sumOf { it[0] } >= fight["taken"] as Int, "$split against taken ${fight["taken"]}")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aCurriculumsStartLowersTheBossLeavesSergeantsOutScalesHitsAndHoldsOverRestarts() = world {
        val easy = mapOf("boss_hp" to 0.25, "sergeants" to listOf(false, true, false), "hit_scale" to 0.0)
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TASK, "seed" to 17L, "boss" to easy)
        assertEquals(listOf("6260:64/255", "6263:127/127"), chamber(), "the boss at a quarter, Steelwill alone")
        var n = cols(r, "npcs")
        assertEquals(0.25, n["boss_hitpoints"]!!, 0.01); assertEquals(0.0, n["strongstack_alive"]); assertEquals(1.0, n["steelwill_alive"]); assertEquals(0.0, n["grimspike_alive"])
        assertEquals(listOf(1, 1, 0, 1, 0), mask(r)["target"], "only the boss and Steelwill to attack")
        // no prayer, standing at the door (no retaliation: the boss's slams reach it, 2009's, and an answer would walk in): every
        // swing is met wrong and every hit lands as 0
        var prayed = 0.0; var swings = 0
        p().properties.isRetaliating = false
        repeat(60) { r = step(act()); prayed += ((r["info"] as Map<String, Any?>)["shape"] as Map<String, Double>)["protected"]!!
            swings += cols(r, "npcs").filterKeys { it.endsWith("_swung") }.values.count { it == 1.0 } }
        assertTrue(swings > 3 && prayed < 0.0, "swings $swings met wrong: $prayed")
        assertEquals(99, p().skills.lifepoints, "hit scale 0: no damage")
        // a restart in place starts the same way
        r = steps(listOf(NAME), listOf(null))[0]
        assertEquals(listOf("6260:64/255", "6263:127/127"), chamber())
        assertEquals(0.0, cols(r, "npcs")["grimspike_alive"])
        // the godsword's special and the whip on the boss kill him at a quarter
        var end: Map<String, Any?>? = null
        for (i in 0 until 300) { r = steps(listOf(NAME), listOf(act("attack" to if (mask(r)["attack"]!![2] == 1) 2 else 1, "target" to 1)))[0]
            if (r["terminated"] == true) { end = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>; break } }
        assertEquals(true, end?.get("killed"), "killed: $end")
        assertEquals(64, end!!["dealt_boss"], "dealt what he had: $end")
        // a reset without it is the real fight
        tool("env_reset", "player" to NAME, "task" to Boss.TASK, "seed" to 17L)
        assertEquals(listOf("6260:255/255", "6261:128/128", "6263:127/127", "6265:146/146"), chamber())
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aResetInPlacePutsTheBossAndItsSergeantsBackAtFullHealthOnceEach() = world {
        tool("env_reset", "player" to NAME, "task" to Boss.TASK, "seed" to 9L)
        val full = chamber()
        // the boss and a sergeant hurt, the player hurt and its kit spent
        Lockstep.onGame {
            val npcs = Repository.npcs.filter { fight().chamber.insideBorder(it.location) }
            npcs.first { it.id == 6260 }.skills.lifepoints = 40
            npcs.first { it.id == 6261 }.skills.lifepoints = 5
            p().skills.lifepoints = 10; p().inventory.remove(Item(Items.SHARK_385, 5))
        }.get()
        Lockstep.step(10)
        assertTrue(chamber() != full, "the chamber changed: ${chamber()}")
        // a batched step's null act starts the episode over in place, the world as it is
        val back = (tool("env_step", "players" to listOf(NAME), "acts" to listOf(null), "ticks" to 2)["agents"] as List<Map<String, Any?>>)[0]
        assertEquals(true, (back["info"] as Map<String, Any?>)["reset"])
        assertEquals(full, chamber(), "the boss and three sergeants, each once and at full health")
        assertEquals(99, p().skills.lifepoints); assertEquals(10, p().inventory.getAmount(Item(Items.SHARK_385)))
        assertEquals(fight().start.x to fight().start.y, p().location.x to p().location.y)
        val n = cols(back, "npcs")
        assertEquals(1.0, n["boss_hitpoints"]!!); assertEquals(1.0, n["strongstack_alive"]!!)
        // and a full reset likewise
        tool("env_reset", "player" to NAME, "task" to Boss.TASK, "seed" to 9L)
        assertEquals(full, chamber())
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun theMasksOpenWhatTheKitAndTheChamberAllowAndTheSpecialGoesOutWithTheGodsword() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.TASK, "seed" to 11L)
        var m = mask(r)
        assertEquals(listOf(1, 1, 1), m["attack"], "the whip, and the godsword's special at 100%")
        assertEquals(listOf(1, 1, 1, 1, 1), m["target"], "every one of the four alive")
        assertEquals(listOf(1, 1, 1, 1, 0), m["prayer"], "no overhead on to put off")
        assertEquals(listOf(1, 0, 0, 0), m["food"], "full hitpoints: nothing to eat")
        assertEquals(listOf(1, 1, 1, 1, 0, 0, 0), m["potion"], "the super potions raise something; prayer, brew and restore do not")
        assertEquals(0, m["move"]!![4], "already at the door")
        // protect from melee and the special on the boss
        r = step(act("prayer" to 3, "boost" to 1, "attack" to 2, "target" to 1))
        m = mask(r)
        assertEquals(listOf(1, 1, 1, 0, 1), m["prayer"]); assertEquals(listOf(1, 0, 1), m["boost"])
        assertTrue(p().prayer.get(PrayerType.PROTECT_FROM_MELEE) && p().prayer.get(PrayerType.PIETY))
        assertEquals(Items.BANDOS_GODSWORD_11696, p().equipment[3]?.id); assertTrue(p().inventory.containsItem(Item(Items.RUNE_DEFENDER_8850)), "the defender came off")
        val energy = p().settings.specialEnergy
        for (i in 0 until 12) { r = step(act()); if (p().settings.specialEnergy < energy) break }
        assertTrue(p().settings.specialEnergy < energy, "the special went out: ${p().settings.specialEnergy}; bar ${p().settings.isSpecialToggled}, " +
            "attacking ${p().properties.combatPulse.isAttacking} ${p().properties.combatPulse.getVictim()}, at ${p().location}, weapon ${p().equipment[3]?.id}, " +
            "npcs ${cols(r, "npcs").filterKeys { it.startsWith("boss_") }}, did ${(r["info"] as Map<*, *>)["did"]}")
        assertEquals(0, mask(r)["attack"]!![2], "no energy for another")
        assertEquals(1.0, cols(r, "self")["target_boss"])
        // back to the whip and the defender, still on the boss
        r = step(act("attack" to 1, "target" to 1)); step(act())
        assertEquals(Items.ABYSSAL_WHIP_4151, p().equipment[3]?.id); assertEquals(Items.RUNE_DEFENDER_8850, p().equipment[5]?.id)
        assertTrue(p().properties.combatPulse.let { it.isAttacking && it.getVictim()?.id == 6260 }, "attacking the boss again after the switch")
        // a move to the chamber's corner breaks the attack off and walks there
        val corner = Boss.destination(p(), Env.episode(NAME)!!.fight!!, 1)!!
        fun off() = maxOf(abs(p().location.x - corner.x), abs(p().location.y - corner.y))
        val before = off()
        r = step(act("move" to 1, "attack" to 1, "target" to 1))
        repeat(8) { r = step(act()) }
        assertTrue(off() < before, "walked toward the corner $corner: ${p().location}")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun aSeededBaselineFightInACopyOfTheChamberEndsTickForTickAsInTheRealChamber() = world {
        PlayArea.forced = emptyList() // a full world: the real chamber
        val (real, realAt) = trace(23L)
        println("TRACE boss real chamber: ${real.size} lines, hash ${real.hashCode()}; last ${real.last()}")
        PlayArea.forced = listOf(Boss.PLAY_AREA)
        val (copy, copyAt) = trace(23L)
        assertEquals(Boss.START, realAt)
        assertTrue(copyAt != Boss.START, "fought in a copy: $copyAt")
        assertTrue(real.last().contains("end"), "the fight ended: ${real.last()}")
        assertTrue(real.any { Regex("6260:[0-9]+@[^ ]*>me/[0-9]+s1d").containsMatchIn(it) }, "the boss's ranged slam reached the player (its chamber's borders)")
        assertTrue(listOf(6261, 6263, 6265).all { id -> real.any { it.contains(Regex("$id:[0-9]+@[^ ]*>me")) } }, "each sergeant took the player on (their aggression's borders)")
        for (i in real.indices) assertEquals(real[i], copy.getOrNull(i), "line $i")
        assertEquals(real.size, copy.size)
    }

    @Test fun eachAgentFightsInItsOwnCopyAndAResetInPlaceStartsOnlyItsOwnChamberOver() = world {
        var rs = tool("env_reset", "players" to NAMES, "task" to Boss.TASK, "seed" to 13L)["agents"] as List<Map<String, Any?>>
        val starts = NAMES.map { fight(it).start }
        assertEquals(NAMES.size, starts.toSet().size, "a copy each: $starts")
        val full = chamber(NAMES[0])
        for (n in NAMES) {
            assertEquals(full, chamber(n), "$n's copy holds the boss and his three sergeants at full health")
            assertTrue(Agents.get(n)!!.player!!.properties.isMultiZone, "$n's copy is multi-combat")
        }
        // every one fights its own boss: whoever fights it stands in its own chamber
        repeat(40) { rs = steps(NAMES, rs.map { plan(it) }) }
        for ((i, n) in NAMES.withIndex()) {
            val c = fight(n).chamber
            val attackers = Lockstep.onGame { Repository.npcs.filter { it.properties.combatPulse.getVictim() === Agents.get(n)!!.player }.map { it.location } }.get()
            assertTrue(attackers.isNotEmpty() && attackers.all { c.insideBorder(it) }, "$n is fought from its own chamber only: $attackers")
            assertTrue(cols(rs[i], "npcs")["boss_hitpoints"]!! < 1.0, "$n hurt its boss: ${chamber(n)}")
        }
        // the second agent's fight starts over: its copy is full again, the others' fights go on as they were
        val others = listOf(NAMES[0], NAMES[2]).associateWith { chamber(it) }
        rs = steps(NAMES, listOf(plan(rs[0]), null, plan(rs[2])))
        assertEquals(true, (rs[1]["info"] as Map<String, Any?>)["reset"])
        assertEquals(full, chamber(NAMES[1]), "its copy at full health, each once")
        for ((n, before) in others) assertTrue(chamber(n) != full, "$n's chamber left as it was: $before -> ${chamber(n)}")
        tool("env_logout", "players" to NAMES); Lockstep.step(5)
    }
}
