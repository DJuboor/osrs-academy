package core.rl

import core.game.node.entity.player.Player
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
 * The God Wars generals beyond Graardor (boss_zilyana, boss_kreearra, boss_kril) and boss_gwd, which draws one of the
 * four: the scripted baseline in each general's kit fights the boss and its bodyguards, each with its own AI, in a copy of
 * the chamber, and kills it; each attacker's styles are seen as they go out; the reward's terms add up; boss_gwd's draw
 * covers the four and its `general` entry names the drawn one, a restart draws again, `general` fixes one; Kree'arra's kit
 * shoots (melee does not reach him) and its dark bow's special goes out; K'ril's poison opens the antipoison.
 */
@Suppress("UNCHECKED_CAST")
class GwdTest {
    companion object {
        init {
            BossTest // its setup: the generals' and their bodyguards' NPCs, Warstrike, the dungeon's multi-combat
            content.item.DescentOfDarknessSpecialHandler().newInstance(null)
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.PoisonImmunity()) // the antipoison's (TestUtils registers the poison)
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "rlgwda"
        private val NAMES = (1..8).map { "rlgwd$it" }
        private val AREAS = Boss.GENERALS.map { it.area }
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(n: String = NAME): Player = Agents.get(n)!!.player!!
    private fun act(vararg h: Pair<String, Int>) = Boss.GWD_LAYOUT.heads.keys.map { h.toMap()[it] ?: 0 }
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)[Boss.GWD_SPACE]!! }
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }
    private fun steps(names: List<String>, acts: List<List<Int>?>) = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
    private fun fight(n: String = NAME) = Env.episode(n)!!.fight!!

    /** A lean lockstep world holding the four chambers. */
    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = AREAS
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    /** The scripted baseline in the God Wars space (rs_rl.boss.BossBaseline's rules): the overhead the general's main
     *  threat asks (Kree'arra: missiles, the rest: melee) and the kit's boost on, the special on the boss while it is open,
     *  else the main set on it; a shark under 55% hitpoints and a karambwan with it under 35%, a brew under 35% with no
     *  food left, a prayer potion under 25 prayer, the antipoison when poisoned, a restore when drained, the boosting
     *  potions while they raise something. */
    private fun plan(r: Map<String, Any?>): List<Int> {
        val s = cols(r, "self"); val g = cols(r, "general"); val m = mask(r)
        fun ok(h: String, k: Int) = m[h]!![k] == 1
        val a = HashMap<String, Int>()
        val overhead = if (g["kreearra"] == 1.0) 2 else 3
        if (s[listOf("", "protect_magic", "protect_missiles", "protect_melee")[overhead]] == 0.0 && ok("prayer", overhead)) a["prayer"] = overhead
        if (s["boost_on"] == 0.0 && ok("boost", 1)) a["boost"] = 1
        val hp = s["hitpoints"]!! / s["max_hitpoints"]!!
        if (hp < 0.55 && ok("food", 1)) a["food"] = if (hp < 0.35 && ok("food", 3)) 3 else 1
        a["potion"] = listOf(4 to (s["prayer"]!! * 99 < 25), 5 to (hp < 0.35 && !ok("food", 1)), 8 to (s["poisoned"] == 1.0),
            6 to (s["attack_boost"]!! < 0 || s["strength_boost"]!! < 0 || s["ranged_boost"]!! < 0), 1 to true, 2 to true, 3 to true, 7 to true)
            .firstOrNull { (k, want) -> want && ok("potion", k) }?.first ?: 0
        if (ok("target", 1)) { a["attack"] = if (ok("attack", 2)) 2 else 1; a["target"] = 1 }
        return Boss.GWD_LAYOUT.heads.keys.map { a[it] ?: 0 }
    }

    /** One baseline fight against [g] from [seed] to its end: its info.fight and the swings seen, by who and style. */
    private fun baseline(g: Boss.General, seed: Long, seen: MutableMap<String, Int>): Map<String, Any?> {
        var r = tool("env_reset", "player" to NAME, "task" to g.task, "seed" to seed)
        assertEquals(g, Env.episode(NAME)!!.general)
        assertTrue(fight().start != g.start, "in a copy of ${g.title}'s chamber: ${fight().start}")
        assertEquals(fight().start.x to fight().start.y, p().location.x to p().location.y, "at the door")
        assertTrue(p().properties.isMultiZone, "the copy keeps the dungeon's multi-combat")
        val n = cols(r, "npcs")
        for (k in listOf("boss", "melee_guard", "magic_guard", "ranged_guard")) assertEquals(1.0, n["${k}_alive"]!!, "${g.key} $k alive at the start")
        assertEquals(1.0, cols(r, "general")[g.key])
        var rewards = 0.0; var damage = 0.0; var time = 0.0; var supplies = 0.0; var ticks = 0; var last = r
        for (i in 0 until Boss.BUDGET) {
            r = tool("env_step", "player" to NAME, "act" to plan(r), "ticks" to 1); ticks++
            val parts = (r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>
            rewards += r["reward"] as Double; damage += parts["damage"]!!; time += parts["time"]!!; supplies += parts["supplies"]!!
            last = r
            val npcs = cols(r, "npcs")
            for ((k, v) in npcs) if (k.endsWith("_swung") && v == 1.0) {
                val who = k.removeSuffix("_swung"); val style = listOf("melee", "ranged", "magic").maxByOrNull { npcs["${who}_swing_$it"]!! }!!
                seen["${g.key} $who $style"] = (seen["${g.key} $who $style"] ?: 0) + 1 }
            if (r["terminated"] == true || r["truncated"] == true) break
        }
        val info = last["info"] as Map<String, Any?>
        val f = info["fight"] as Map<String, Any?>
        println("BENCH ${g.task} baseline seed $seed: $f in $ticks steps, return ${info["return"]}")
        assertEquals(g.key, f["general"])
        val parts = info["parts"] as Map<String, Double>
        if (f["killed"] == true) assertEquals(Boss.KILL, parts["kill"]) else if (f["died"] == true) assertEquals(Boss.DEATH, parts["death"])
        assertEquals(Boss.DAMAGE * (f["dealt_boss"] as Int) / 255.0, damage, 1e-9)
        assertEquals(Boss.TIME * ticks, time, 1e-9)
        assertEquals(Boss.SUPPLY * ((f["food_used"] as Int) + (f["doses_used"] as Int)), supplies, 1e-9)
        assertEquals(info["return"] as Double, rewards, 1e-9)
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
        return f
    }

    @Test fun eachGeneralsBaselineKillsItWithTheBodyguardsFightingInTheirOwnStyles() = world {
        val seen = HashMap<String, Int>()
        val kills = HashMap<String, Int>()
        for (g in listOf(Boss.ZILYANA, Boss.KREEARRA, Boss.KRIL)) for (seed in 1L..4L) {
            val f = baseline(g, seed * 7, seen)
            assertTrue((f["dealt_boss"] as Int) > 0 && (f["taken"] as Int) > 0, "both sides fought: $f")
            if (f["killed"] == true) kills[g.key] = (kills[g.key] ?: 0) + 1
        }
        println("BENCH gwd baseline kills of 4: $kills; swings seen $seen")
        for (g in listOf(Boss.ZILYANA, Boss.KREEARRA, Boss.KRIL)) assertTrue((kills[g.key] ?: 0) > 0, "the kit kills ${g.title}: $kills")
        // each bodyguard in its own style, and the bosses' own: Zilyana's melee and magic, Kree'arra's ranged and magic at range, K'ril's melee and magic
        val want = listOf("zilyana boss melee", "zilyana boss magic", "kreearra boss ranged", "kreearra boss magic", "kril boss melee", "kril boss magic") +
            listOf("zilyana", "kreearra", "kril").flatMap { k -> listOf("$k melee_guard melee", "$k magic_guard magic", "$k ranged_guard ranged") }
        assertTrue(want.all { (seen[it] ?: 0) > 0 }, "swings seen: $seen; missing ${want.filter { (seen[it] ?: 0) == 0 }}")
    }

    /** [g]'s fight from a player who walks 5 tiles off him (the move head's "away" for 10 steps), then stands for [ticks]
     *  at [scale] of each hit: the swings at it (each as it went out, with the general's animation then), the tiles between
     *  the player and the general's nearest tile (the most while it walked off, and at the end), and info.taken_by summed.
     *  [pray]: the prayer head's value for a step, given the swings so far (a step's act goes in the tick after). */
    private fun apart(g: Boss.General, ticks: Int, scale: Double = 0.3, pray: (List<Boss.Swing>) -> Int = { 0 }): Triple<List<Pair<Boss.Swing, Int>>, Pair<Int, Int>, Map<String, IntArray>> {
        tool("env_reset", "player" to NAME, "task" to g.task, "seed" to 9L, "boss" to mapOf("sergeants" to listOf(false, false, false), "hit_scale" to scale))
        val boss = fight().npcs[0]!!
        p().properties.isRetaliating = false // standing still: no walk back in to answer his swings
        fun gap(): Int {
            val a = p().location; val b = boss.location; val n = boss.size()
            return maxOf(maxOf(b.x - a.x, a.x - (b.x + n - 1), 0), maxOf(b.y - a.y, a.y - (b.y + n - 1), 0))
        }
        var r: Map<String, Any?> = emptyMap()
        var off = 0
        // he wanders and notices the player on the world's dice: held where he stands up, unaware, until it has walked off
        boss.properties.combatPulse.stop(); boss.aggressiveHandler.pauseTicks = 10; boss.isWalks = false
        boss.properties.teleportLocation = boss.properties.spawnLocation; steps(listOf(NAME), listOf(act()))
        for (i in 0 until 10) { r = steps(listOf(NAME), listOf(act("move" to 2)))[0]; off = maxOf(off, gap()) }
        boss.isWalks = true
        val swings = ArrayList<Pair<Boss.Swing, Int>>(); var last = boss.getAttribute<Boss.Swing?>("rl:boss-swing", null)?.tick
        val by = HashMap<String, IntArray>()
        for (i in 0 until ticks) {
            r = steps(listOf(NAME), listOf(act("prayer" to pray(swings.map { it.first }))))[0]
            assertTrue(r["terminated"] != true && r["truncated"] != true, "${g.key} fight still on: ${(r["info"] as Map<String, Any?>)["fight"]}")
            for ((k, v) in (r["info"] as Map<String, Any?>)["taken_by"] as Map<String, List<Int>>? ?: emptyMap())
                by.getOrPut(k) { IntArray(2) }.let { it[0] += v[0]; it[1] += v[1] }
            val sw = boss.getAttribute<Boss.Swing?>("rl:boss-swing", null)
            if (sw != null && sw.tick != last) { last = sw.tick; swings.add(sw to boss.animator.animation.id) }
        }
        val end = gap()
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
        return Triple(swings, off to end, by)
    }

    @Test fun outOfMeleeReachGraardorAndKrilWalkInToMeleeTheirOtherAttackAtItsRateAndZilyanaChases() = world {
        // 2009: melee is Graardor's and K'ril's main attack and they walk to the player for it. On the way
        // they roll their attack at the in-reach rate: Graardor's ranged "hits everyone in the room" (the wiki's General
        // Graardor page) at 3 in 10, a melee turn out of reach idle. His slam is seen as it goes out (animation 7063, his
        // melee 7060) and the rocks land 1 + 0.3 a tile later: protect from missiles on before they land stops them. Every
        // other slam prayed against once it went out (protect from missiles, then off once it landed). No damage (scale 0)
        val graardor = apart(Boss.GRAARDOR, 360, 0.0) { seen ->
            val slams = seen.filter { it.style == 1 }
            val s = slams.lastOrNull()
            val on = p().prayer.get(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MISSILES)
            // the rocks land on tick s.lands, after that tick's act: the overhead stays on through it
            if (s != null && slams.size % 2 == 1 && core.game.world.GameWorld.ticks <= s.lands) (if (on) 0 else 2) else if (on) 4 else 0 }
        val cycles = 360.0 / 6
        val slams = graardor.first.filter { it.first.style == 1 }
        val melee = graardor.first.filter { it.first.style == 0 }
        assertTrue(graardor.second.first >= 3 && graardor.second.second <= 1, "he walks in from 3+ tiles off: ${graardor.second}")
        assertTrue(melee.isNotEmpty() && melee.all { it.second == 7060 }, "he melees once in reach: ${graardor.first.map { it.first.style to it.second }}")
        assertTrue(slams.all { it.second == 7063 }, "the slam's own animation: ${slams.map { it.second }}")
        assertTrue(slams.size / cycles in 0.1..0.5, "slams on ${slams.size} of $cycles turns, his 3 in 10")
        assertTrue(slams.all { it.first.lands - it.first.tick >= 2 }, "the rocks land 1 + ceil(0.3 a tile) after a slam: ${slams.map { it.first.lands - it.first.tick }}")
        val by = graardor.third.mapValues { it.value.toList() }
        assertTrue((graardor.third["graardor:ranged:prayed"]?.get(1) ?: 0) > 0 && graardor.third["graardor:ranged:prayed"]!![0] == 0, "prayed after the slam, before the rocks: none land $by")
        assertTrue((graardor.third["graardor:ranged:unprayed"]?.get(1) ?: 0) > 0, "the unprayed ones scored unprayed: $by")
        // K'ril: the same with his magic (4 in 10), which reaches across his chamber
        val kril = apart(Boss.KRIL, 180, 0.0)
        val magic = kril.first.count { it.first.style == 2 }
        assertTrue(kril.second.first >= 3 && kril.second.second <= 1, "he walks in from 3+ tiles off: ${kril.second}")
        assertTrue(kril.first.any { it.first.style == 0 }, "he melees once in reach: ${kril.first.map { it.first.style }}")
        assertTrue(magic / (180.0 / 6) in 0.2..0.6, "magic on $magic of ${180 / 6} turns, his 4 in 10")
        // Zilyana: 2009's hit-and-run ("she chases you from corner to corner"): she comes to the player and swings there
        val zilyana = apart(Boss.ZILYANA, 40)
        assertTrue(zilyana.second.second <= 1 && zilyana.first.isNotEmpty(), "she chases and swings: ${zilyana.second}, ${zilyana.first.size}")
    }

    @Test fun bossGwdDrawsEachGeneralNamesItAndARestartDrawsAgain() = world {
        var rs = tool("env_reset", "players" to NAMES, "task" to Boss.GWD_TASK, "seed" to 3L)["agents"] as List<Map<String, Any?>>
        val drawn = HashMap<String, Int>()
        fun check(n: String, r: Map<String, Any?>) {
            val g = Env.episode(n)!!.general!!
            drawn[g.key] = (drawn[g.key] ?: 0) + 1
            assertEquals(Boss.GENERALS.map { if (it === g) 1.0 else 0.0 }, Boss.GENERALS.map { cols(r, "general")[it.key] }, "$n's general entry names ${g.key}")
            assertEquals(if (g.kit.ranged) 1.0 else 0.0, cols(r, "general")["kit_ranged"])
            assertEquals(1.0, cols(r, "npcs")["boss_alive"], "$n's ${g.title} stands")
            val c = fight(n).chamber
            assertTrue(c.insideBorder(p(n).location), "$n stands in its copy of ${g.title}'s chamber")
            val ids = Lockstep.onGame { Repository.npcs.filter { c.insideBorder(it.location) && it.id in g.all }.map { it.id }.sorted() }.get()
            assertEquals(g.all.sorted(), ids, "$n's chamber holds ${g.title} and the three, each once")
            assertTrue(p(n).equipment.containsItem(core.game.node.item.Item(g.kit.main[0])), "$n wears ${g.key}'s kit")
        }
        for ((i, n) in NAMES.withIndex()) check(n, rs[i])
        // each restart in place draws again, and a fight in another general's chamber is no leaving of the play area
        repeat(4) {
            rs = steps(NAMES, NAMES.map { null })
            for ((i, n) in NAMES.withIndex()) { assertEquals(true, (rs[i]["info"] as Map<String, Any?>)["reset"]); check(n, rs[i]) }
            repeat(3) { rs = steps(NAMES, NAMES.map { act() }) }
            for ((i, n) in NAMES.withIndex()) assertTrue(rs[i]["terminated"] == false && (rs[i]["info"] as Map<String, Any?>)["left_area"] == null, "$n fights on: ${rs[i]["info"]}")
        }
        assertEquals(Boss.GENERALS.map { it.key }.toSet(), drawn.keys, "every general drawn over 40 fights: $drawn")
        // general fixes it, over restarts too
        rs = tool("env_reset", "players" to NAMES.take(2), "task" to Boss.GWD_TASK, "seed" to 3L, "general" to "kril")["agents"] as List<Map<String, Any?>>
        repeat(3) { rs = steps(NAMES.take(2), listOf(null, null)); for (n in NAMES.take(2)) assertEquals(Boss.KRIL, Env.episode(n)!!.general) }
        tool("env_logout", "players" to NAMES); Lockstep.step(5)
    }

    @Test fun kreeArrasKitShootsAndItsDarkBowSpecialGoesOut() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.KREEARRA.task, "seed" to 5L)
        val m = mask(r)
        assertEquals(listOf(1, 1, 1), m["attack"], "the crossbow, and the dark bow's special at 100%")
        assertEquals(listOf(1, 0, 0, 1, 0, 0, 0, 1, 0), m["potion"], "super defence and ranging raise something; prayer, brew, restore do not; no attack, strength or antipoison carried")
        assertEquals(0.0, cols(r, "general")["boss_meleeable"])
        r = tool("env_step", "player" to NAME, "act" to act("prayer" to 2, "boost" to 1, "attack" to 2, "target" to 1), "ticks" to 1)
        assertEquals(Items.DARK_BOW_11235, p().equipment[3]?.id); assertEquals(Items.DRAGON_ARROW_11212, p().equipment[13]?.id, "the arrows in the ammo slot")
        assertTrue(p().inventory.containsItem(core.game.node.item.Item(Items.DRAGONFIRE_SHIELD_11283)) && p().inventory.containsItem(core.game.node.item.Item(Items.DIAMOND_BOLTS_E_9243)), "the shield and bolts came off")
        val energy = p().settings.specialEnergy
        for (i in 0 until 20) { r = tool("env_step", "player" to NAME, "act" to act(), "ticks" to 1); if (p().settings.specialEnergy < energy) break }
        assertTrue(p().settings.specialEnergy < energy, "the special went out: ${p().settings.specialEnergy}, bar ${p().settings.isSpecialToggled}, at ${p().location}")
        assertEquals(0, mask(r)["attack"]!![2], "no energy for another")
        // back to the crossbow, its bolts and the shield
        tool("env_step", "player" to NAME, "act" to act("attack" to 1, "target" to 1), "ticks" to 1); tool("env_step", "player" to NAME, "act" to act(), "ticks" to 1)
        assertEquals(listOf(Items.RUNE_CROSSBOW_9185, Items.DRAGONFIRE_SHIELD_11283, Items.DIAMOND_BOLTS_E_9243), listOf(p().equipment[3]?.id, p().equipment[5]?.id, p().equipment[13]?.id))
        assertTrue(p().properties.combatPulse.let { it.isAttacking && it.getVictim()?.id == Boss.KREEARRA.boss }, "shooting Kree'arra again")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun krilsPoisonOpensTheAntipoisonWhichCuresIt() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.KRIL.task, "seed" to 5L)
        assertEquals(0, mask(r)["potion"]!![8], "not poisoned: no antipoison")
        Lockstep.onGame { core.api.applyPoison(p(), p(), 40) }.get()
        r = tool("env_step", "player" to NAME, "act" to act(), "ticks" to 1)
        assertEquals(1.0, cols(r, "self")["poisoned"]); assertEquals(1, mask(r)["potion"]!![8])
        tool("env_step", "player" to NAME, "act" to act("potion" to 8), "ticks" to 1)
        r = tool("env_step", "player" to NAME, "act" to act(), "ticks" to 1)
        assertEquals(0.0, cols(r, "self")["poisoned"], "cured")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }
}
