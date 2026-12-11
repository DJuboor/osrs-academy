package core.rl

import content.area.wilderness.CorpAreaController
import content.area.wilderness.CorporealBeastNPC
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.repository.Repository
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Boss
import platform.rl.Caves
import platform.rl.Env
import platform.rl.Lockstep
import platform.rl.PlayArea

/**
 * pvm_survival (platform.rl.Caves): TzTok-Jad, the Fight Cave's last waves and the Corporeal Beast as RL tasks. The
 * contract's columns are what the steps send; Jad's telegraph shows the style and the ticks to its landing; the scripted
 * baseline that prays on Jad's animation is paid more than the same play without the prayer (an eval baseline, tagged
 * scripted: never training data); the splash's tiles and the core show; a death in the lair ends the episode at -1.
 */
@Suppress("UNCHECKED_CAST")
class CavesTest {
    companion object {
        init {
            DuelMacroTest // its setup: ReplayTest's accounts and listeners, the equip handler, blood barrage
            core.game.activity.ActivityManager.register(content.area.tzhaar.TzhaarFightCavesPlugin())
            content.area.wilderness.DarkEnergyCoreNPC().newInstance(null)
            core.plugin.ClassScanner.loadContentInterface(CorporealBeastNPC())
            core.plugin.ClassScanner.loadContentInterface(CorpAreaController())
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "rlcavea"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(): Player = Agents.get(NAME)!!.player!!
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private val space: Map<String, Any?> by lazy { (tool("env_contract")["spaces"] as Map<String, Map<String, Any?>>)[Caves.SPACE]!! }
    private fun cols(r: Map<String, Any?>, entry: String): Map<String, Double> {
        val c = (space["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        assertEquals((c["columns"] as List<String>).size, v.size, "$entry's columns")
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }
    private fun act(vararg h: Pair<String, Int>) = Caves.HEADS.keys.map { h.toMap()[it] ?: 0 }
    private fun step(a: List<Int>) = tool("env_step", "player" to NAME, "act" to a, "ticks" to 1)
    private fun info(r: Map<String, Any?>) = r["info"] as Map<String, Any?>
    private fun parts(r: Map<String, Any?>) = info(r)["parts"] as Map<String, Double>
    private fun over(r: Map<String, Any?>) = r["terminated"] == true || r["truncated"] == true
    /** A step in brief, for a failure's message: hitpoints, slot 1's NPC and distance, attacking, what the act did, the step's damage. */
    private fun brief(r: Map<String, Any?>): String {
        val s = cols(r, "self"); val n = cols(r, "npcs")
        val kind = listOf("jad", "yt_hurkot", "ket_zek", "yt_mejkot", "tok_xil", "tz_kek", "tz_kek_small", "tz_kih", "corp", "core").firstOrNull { n["npc1_$it"] == 1.0 }
        return "hp ${Math.round(s["hitpoints"]!! * 99)} at ${p().location} npc1 $kind d ${Math.round(n["npc1_distance"]!! * 16)} attacking ${s["attacking"]} " +
            "did ${info(r)["did"]} dealt ${info(r)["dealt"]} taken ${info(r)["taken"]}"
    }
    /** The game's side, for a failure's message: the player's victim, the beast's hitpoints, the lair's players, the last messages. */
    private fun state(): String = Lockstep.onGame {
        val p = p(); val c = CorpAreaController.corpBeast
        "victim ${p.properties.combatPulse.getVictim()?.let { "${it.name}#${it.index}@${it.location}" }} corp ${c?.let { "#${it.index} ${it.skills.lifepoints} active ${it.isActive}" }} " +
            "lair ${CorpAreaController.activePlayers.map { it.username }} messages ${Agents.get(NAME)!!.log.since(0, setOf("message")).takeLast(6).map { it.data["text"] }}"
    }.get()

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = emptyList() // a full world: the cave is a copy of its own the engine makes, the lair the real one
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    /** The slot (1-8) of the first NPC of [kind], or 0. */
    private fun slot(r: Map<String, Any?>, kind: String): Int {
        val n = cols(r, "npcs")
        return (1..Caves.SLOTS).firstOrNull { n["npc${it}_present"] == 1.0 && n["npc${it}_$kind"] == 1.0 } ?: 0
    }

    /** Supplies by thresholds: a brew under half hitpoints, a restore under a third of prayer, the boost potion once. */
    private fun consume(r: Map<String, Any?>): Int {
        val s = cols(r, "self"); val m = mask(r)["consume"]!!
        return listOf(2 to (s["hitpoints"]!! < 0.5), 1 to (s["hitpoints"]!! < 0.5), 3 to (s["prayer"]!! < 0.3 || s["ranged"]!! < 0.95),
            4 to (s["ranged"]!! * 99 < 100 && s["magic"]!! > 0)).firstOrNull { (k, want) -> want && m[k] == 1 }?.first ?: 0
    }

    /**
     * The scripted Jad baseline (eval only): [pray] switches the overhead to the style of Jad's swing as its animation
     * shows (telegraph), Eagle Eye on, each healer hit once (it turns on the player and stops healing), then Jad; supplies by
     * thresholds. Without [pray] it plays the same and prays nothing.
     */
    private fun jadPlan(r: Map<String, Any?>, pray: Boolean): List<Int> {
        val t = cols(r, "telegraph"); val s = cols(r, "self"); val m = mask(r); val n = cols(r, "npcs")
        val a = HashMap<String, Int>()
        if (pray) {
            val want = if (t["jad_ranged"] == 1.0) 2 else if (t["jad_magic"] == 1.0) 3 else if (t["jad_melee"] == 1.0) 1 else 0
            if (want > 0 && s[listOf("", "protect_melee", "protect_missiles", "protect_magic")[want]] == 0.0 && m["prayer"]!![want] == 1) a["prayer"] = want
            if (s["boost_on"] == 0.0 && m["boost"]!![1] == 1) a["boost"] = 1
        }
        a["consume"] = consume(r)
        val healer = (1..Caves.SLOTS).firstOrNull { n["npc${it}_present"] == 1.0 && n["npc${it}_yt_hurkot"] == 1.0 && n["npc${it}_distracted"] == 0.0 }
        val target = healer ?: slot(r, "jad")
        if (target > 0 && m["attack"]!![target] == 1) a["attack"] = target
        return Caves.HEADS.keys.map { a[it] ?: 0 }
    }

    /** One jad episode under [jadPlan]: its info.fight; [each] sees every step's result. */
    private fun jad(seed: Long, pray: Boolean, each: ((Map<String, Any?>) -> Unit)? = null): Map<String, Any?> {
        var r = tool("env_reset", "player" to NAME, "task" to Caves.JAD_TASK, "seed" to seed)
        var ret = 0.0
        for (i in 0 until 1500) {
            r = step(jadPlan(r, pray)); ret += r["reward"] as Double
            each?.invoke(r)
            if (over(r)) break
        }
        val f = info(r)["fight"] as Map<String, Any?>
        println("BENCH ${Caves.JAD_TASK} scripted ${if (pray) "prays on the animation" else "no prayer"} seed $seed: return ${"%.3f".format(ret)} $f")
        assertEquals(ret, info(r)["return"] as Double, 1e-9)
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(15)
        // the cave's monsters go with it, whether Jad died (his death sequence done) or the player did
        assertEquals("", Lockstep.onGame { Repository.npcs.filter { it is content.area.tzhaar.TzhaarFightCaveNPC }
            .joinToString { "${it.name}@${it.location} hp ${it.skills.lifepoints} dying ${core.game.node.entity.combat.DeathTask.isDead(it)}" } }.get(), "the cave left empty")
        return f + ("return" to ret)
    }

    @Test fun theSpaceSendsTheContractsColumns() = world {
        val tasks = (tool("env_contract")["tasks"] as List<Map<String, Any?>>).filter { it["space"] == Caves.SPACE }.map { it["name"] }
        assertEquals(listOf(Caves.JAD_TASK, Caves.LATE_TASK, Caves.RUN_TASK, Caves.CORP_TASK), tasks)
        val heads = (space["actions"] as Map<String, Any?>)["heads"] as List<Map<String, Any?>>
        assertEquals(Caves.HEADS.values.toList(), heads.map { it["n"] })
        val r = tool("env_reset", "player" to NAME, "task" to Caves.JAD_TASK, "seed" to 1L)
        for (e in Caves.OBS) cols(r, e.name)
        assertEquals(Caves.sizes.first, (r["obs"] as Map<String, List<Double>>).values.sumOf { it.size } + (r["privileged"] as List<*>).size)
        assertEquals(Caves.HEADS.values.toList(), mask(r).values.map { it.size })
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(20)
        // a logout before the cave's wave came (and before the fixture's teleport into it landed) leaves no Jad behind
        assertEquals(0, Lockstep.onGame { Repository.npcs.count { it is content.area.tzhaar.TzhaarFightCaveNPC } }.get())
    }

    @Test fun twoCaveCopiesGiveTheSameColumnsForTheSamePlace() = world {
        // Given two players each in a cave copy of its own (copies at different places in the world)
        val names = listOf(NAME, "rlcaveb")
        val rs = tool("env_reset", "players" to names, "task" to Caves.JAD_TASK, "seed" to 1L)["agents"] as List<Map<String, Any?>>
        val bases = Lockstep.onGame { names.map { n -> Agents.get(n)!!.player!!.getAttribute<content.area.tzhaar.TzhaarFightCavesPlugin>(content.area.tzhaar.TzhaarFightCavesPlugin.CAVE)!!.base } }.get()
        // Then where each stands reads the same: its copy's middle, 0 and 0
        assertTrue(bases[0] != bases[1], "two copies")
        for (r in rs) assertEquals(listOf(0.0, 0.0), listOf(cols(r, "self")["dx"], cols(r, "self")["dy"]))
        tool("env_logout", "players" to names); Lockstep.step(20)
    }

    @Test fun jadsTelegraphShowsTheStyleAndPrayingOnItIsPaid() = world {
        // the telegraph: a swing first shows with its style and the ticks to its landing, which count down to it
        val firsts = ArrayList<Int>(); val melee = ArrayList<Int>(); var last = -1; var healers = 0.0
        val prayed = jad(3L, pray = true) { r ->
            val t = cols(r, "telegraph")
            val style = t["jad_ranged"]!! + t["jad_magic"]!! + t["jad_melee"]!!
            val left = Math.round(t["ticks_to_land"]!! * 8).toInt()
            // a melee swing (Jad next to the player, as his spawn by wave 62's Ket-Zek can put him) lands the tick it shows
            if (style == 1.0 && (last < 0 || left > last)) { if (t["jad_melee"] == 1.0) melee.add(left) else firsts.add(left) }
            last = if (style == 1.0) left else -1
            healers = maxOf(healers, cols(r, "healers")["alive"]!!)
        }
        val bare = jad(3L, pray = false)
        assertTrue(firsts.size >= 5, "Jad's swings seen: $firsts")
        assertTrue(firsts.all { it in 1..content.area.tzhaar.TzhaarFightCaveNPC.JAD_HIT_DELAY }, "the ticks to a ranged or magic swing's landing as it first shows: $firsts")
        assertTrue(melee.all { it <= 1 }, "a melee swing lands as it shows: $melee")
        assertEquals(1.0, healers, "the four healers came at his half health")
        assertTrue(prayed["return"] as Double > bare["return"] as Double, "praying on the animation pays more: $prayed vs $bare")
        assertTrue((prayed["taken"] as Int) < (bare["taken"] as Int), "and takes less: $prayed vs $bare")
        assertEquals(true, bare["died"], "without the prayer Jad kills: $bare")
        // the swings the right overhead met, as the fight counts them
        assertTrue(prayed["jad_swings"] as Int >= 5 && (prayed["jad_met"] as Int) * 10 >= (prayed["jad_swings"] as Int) * 8, "prayed: $prayed")
        assertEquals(0, bare["jad_met"], "unprayed: $bare")
    }

    @Test fun theLateWavesComeAndBloodBarrageCasts() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Caves.LATE_TASK, "seed" to 2L)
        assertEquals(60.0, Math.round(cols(r, "fight")["wave"]!! * 63).toDouble())
        var cast = false; var kills = 0.0; val trace = ArrayList<String>()
        fun cave() = Lockstep.onGame {
            Repository.npcs.filter { it is content.area.tzhaar.TzhaarFightCaveNPC }.joinToString { n -> "${n.name}@${n.location}" }
        }.get()
        for (i in 0 until 20) r = step(act("prayer" to 3))
        val at20 = cave()
        for (i in 0 until 40) r = step(act("prayer" to 3, "consume" to consume(r)))
        trace.add("player ${p().location}: at 20 $at20; at 60 ${cave()}")
        println("BENCH ${Caves.LATE_TASK} the wave closing in: ${trace[0]}")
        for (i in 0 until 600) {
            val m = mask(r)
            val barrage = (Caves.SLOTS + 1..2 * Caves.SLOTS).firstOrNull { m["attack"]!![it] == 1 }
            val n = cols(r, "npcs")
            val nearest = (1..Caves.SLOTS).filter { m["attack"]!![it] == 1 }.minByOrNull { n["npc${it}_distance"]!! } ?: 0
            val a = if (!cast && barrage != null) act("attack" to barrage, "prayer" to 3)
                else act("attack" to nearest, "prayer" to 3, "consume" to consume(r))
            r = step(a)
            if ("barrage" in info(r)["did"].toString()) cast = true
            kills += cols(r, "events")["kills"]!!
            trace.add(brief(r))
            if (over(r) || (cast && kills > 0)) break
        }
        assertTrue(cast, "a blood barrage went out: ${trace.takeLast(12)}")
        assertTrue(kills > 0, "a monster of wave 60 died: ${info(r)} ${trace.filterIndexed { i, _ -> i % 25 == 0 } + trace.takeLast(8)} ${state()}")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    @Test fun theBeastsSplashAndCoreShowAndADeathEndsTheEpisode() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Caves.CORP_TASK, "seed" to 4L)
        assertEquals(1.0, cols(r, "corp")["corp_present"])
        assertEquals(1.0, cols(r, "corp")["corp_hitpoints"])
        assertEquals(1, slot(r, "corp"))
        var splash = false; var core = false; val trace = ArrayList<String>()
        fun fight() = act("attack" to 1, "prayer" to 3, "boost" to 1, "consume" to consume(r))
        // below half from the start, so his swings roll the core; the player is kept up by hand, which is not what is tested here
        Lockstep.onGame { CorpAreaController.corpBeast!!.skills.lifepoints = 900 }.get()
        for (i in 0 until 400) {
            Lockstep.onGame { val p = p(); if (p.skills.lifepoints < 60) p.skills.lifepoints = 99 }.get()
            r = step(fight())
            trace.add(brief(r))
            val s = cols(r, "splash")
            if (s["tile1_active"] == 1.0) { splash = true; assertTrue(s["tile1_ticks_to_land"]!! >= 0.0) }
            if (cols(r, "corp")["core_present"] == 1.0) core = true
            if (splash && core) break
            assertTrue(!over(r), "the fight goes on: ${info(r)} ${trace.filterIndexed { i, _ -> i % 5 == 0 } + trace.takeLast(6)} ${state()}")
        }
        assertTrue(splash, "the splash's tiles showed")
        assertTrue(core, "the core showed below half")
        // a death: no food, no prayer, one hitpoint
        Lockstep.onGame { val p = p(); p.prayer.reset(); p.skills.lifepoints = 1 }.get()
        for (i in 0 until 100) { r = step(act("attack" to 1)); if (over(r)) break }
        assertEquals(true, r["terminated"])
        assertEquals(Boss.DEATH, parts(r)["death"])
        assertEquals(true, (info(r)["fight"] as Map<String, Any?>)["died"])
        assertTrue(CorpAreaController.borders.insideBorder(p().location), "no death sequence: still in the lair")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }
}
