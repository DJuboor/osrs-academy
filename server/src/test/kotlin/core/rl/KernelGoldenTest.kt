package core.rl

import core.cache.def.impl.ItemDefinition
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.SwingHandlerFlag
import core.game.node.entity.combat.equipment.Ammunition
import core.game.node.entity.combat.equipment.RangeWeapon
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Duel
import platform.rl.DuelMacro
import java.io.File

/**
 * The engine's side of the fast combat kernel's parity checks (research/rl/kernel): forced-roll duels (env_reset's
 * `rolls`, platform.rl.Rolls) and a table of hit chances and max hits, played and computed on the real engine and held
 * against the golden files pinned in the server's own tree (src/test/kernel-golden), which the kernel builds from and its
 * own tests replay (research/rl/kernel/tests/golden links to them). A combat change in the engine turns this red until
 * the files are made again (-Dkernel.regen=1, which also writes the kernel's item table), and the kernel's tests red
 * until the kernel follows (`just research test`). The files' folder is -Dkernel.golden, or src/test/kernel-golden.
 */
@Suppress("UNCHECKED_CAST")
class KernelGoldenTest {
    companion object {
        init {
            ReplayTest // its setup: accounts in memory, the agent layer's tick, the consumable listener
            content.item.PunctureSpecialHandler().newInstance(null)
            content.item.JudgementSpecialHandler().newInstance(null); content.item.SliceAndDiceSpecialHandler().newInstance(null)
            content.item.QuickSmashSpecialHandler().newInstance(null)
            core.game.global.action.EquipHandler().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
            content.skill.magic.IceSpells().newInstance(null); content.skill.magic.BloodSpells().newInstance(null)
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.SkillRestore()) // a world's own: stats and special energy come back
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.HealOverTime()) // a world's own: the enhanced Excalibur's heal
            // what only the scripted bots' kits reach: six more specials, the standard book's spells, Barrows pieces that wear
            content.item.CleaveSpecialHandler().newInstance(null); content.item.WarstrikeSpecialHandler().newInstance(null)
            content.item.HealingBladeSpecialHandler().newInstance(null); content.item.SnapshotSpecialHandler().newInstance(null)
            content.item.DescentOfDarknessSpecialHandler().newInstance(null)
            // a bot whose special's weapon it cannot wield turns the bar on with its own in hand: the whip's, the dragon scimitar's, the dragon mace's
            content.item.EnergyDrainSpecialHandler().newInstance(null); content.item.SeverSpecialHandler().newInstance(null); content.item.ShatterSpecialHandler().newInstance(null)
            content.skill.magic.FireSpell().newInstance(null); content.skill.magic.WaterSpell().newInstance(null)
            // the arms: the rest of the standard book's combat spells the mage head casts
            content.skill.magic.AirSpell().newInstance(null); content.skill.magic.EarthSpell().newInstance(null); content.skill.magic.BindSpell().newInstance(null)
            content.item.BarrowsEquipmentRegister().newInstance(null)
            // every other special a world has (its class scan's), each by one of its weapons, so any kit fights as on a world
            for ((id, make) in listOf<Pair<Int, () -> core.plugin.Plugin<Any>>>(
                8872 to { content.item.BackstabSpecialHandler() }, 805 to { content.item.ChainhitSpecialHandler() }, 8880 to { content.item.SnipeSpecialHandler() },
                3204 to { content.item.SweepSpecialHandler() }, 13902 to { content.item.SmashSpecialHandler() }, 13879 to { content.item.PhantomStrikeSpecialHandler() },
                35 to { content.item.ExcaliburSpecialHandler() }, 11061 to { content.item.AncientMaceSpecialHandler() }, 7158 to { content.item.PowerstabSpecialHandler() },
                859 to { content.item.PowershotSpecialHandler() }, 13899 to { content.item.FeintSpecialHandler() }, 3101 to { content.item.ImpaleSpecialHandler() },
                1377 to { content.item.RampageSpecialHandler() }, 1249 to { content.item.ShoveSpecialHandler() }, 11700 to { content.item.IceCleaveSpecialHandler() },
                13883 to { content.item.HamstringSpecialHandler() }, 11037 to { content.item.LiquefySpecialHandler() }, 6739 to { content.item.ClobberSpecialHandler() },
                6724 to { content.item.SeercullSpecialHandler() }, 13905 to { content.item.SpearWallSpecialHandler() }, 6746 to { content.item.WeakenSpecialHandler() },
                11730 to { content.item.SaradominsLightningHandler() }, 16590 to { content.item.KorasiSword() }, 16329 to { content.item.tier90.StaffOfLight() },
                10887 to { content.boss.SunderSpecialHandler() }, 16015 to { content.boss.nex.AncientGodswordSpecial() }, 16012 to { content.boss.nex.ZaryteCrossbowSpecial() },
                13117 to { content.quest.legacyofseergaze.RetainerSpecialHandler() },
            )) if (CombatStyle.MELEE.swingHandler.getSpecial(id) == null && CombatStyle.RANGE.swingHandler.getSpecial(id) == null) make().newInstance(null)
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        internal val dir = File(System.getProperty("kernel.golden") ?: "src/test/kernel-golden")
        /** [q]'s walking queue from a cave's [base], a point left where he stood before he came in (off the cave's square) aside: it
         *  says where the world laid his last copy, not how he fights. */
        internal fun steps(q: Player, base: Location): String = q.walkingQueue.queue.filter { it.x - base.x in 0..63 && it.y - base.y in 0..63 }
            .joinToString(";") { "${it.x - base.x},${it.y - base.y}" }.ifEmpty { "-" }

        internal val regen = System.getProperty("kernel.regen") != null
        /** Each pair's two sides: a kit (null: drawn each episode). */
        private val PAIRS = listOf("nh" to "nh", "main" to "tribrid", "pure" to "main", null to null)
        private const val STEPS = 136 // every feature appears by step 60; each pair's first fight and its restart end by 136
        internal const val ROLLS = 20261128L
        /** The scripted samples, each rolls|steps|pairs (kit:entry;...), one after another with "/" between: together they play every
         *  mechanic the bots' kits reach (research/rl/kernel's a_sample_that_plays_every_mechanic finds them; its replay holds the file to it). */
        private const val SCRIPTED_SAMPLES = "48207|220|pure:role=main,maxed=true;-:role=main,maxed=true;main:role=main,maxed=true;-:role=pure;-:role=tank;-:role=ranger;-:role=ranger;-:role=mage;tribrid:role=mage;-:true" +
            "/126117|100|-:role=main;-:role=main;-:role=main;-:role=main;-:role=tank;-:role=main" + "/2|60|-:role=mage;-:role=mage" +
            // these two play what the three above do not reach
            "/32|160|-:role=main;-:role=main;-:role=main;-:role=main;-:role=tank;-:role=main;-:role=mage;-:role=mage;-:role=tank;-:role=pure" +
            "/1|160|-:role=main;-:role=main;-:role=tank;-:role=tank;-:role=pure;-:role=pure;-:true;-:true;-:true;-:true" +
            // a cast's runes draw nothing from the fight's rolls; this one gains a level
            "/21|160|-:role=main;-:role=main;-:role=tank;-:role=tank;-:role=pure;-:role=pure;-:true;-:true" +
            // Karil's crossbow
            "/3|80|-:role=ranger"
        /** Jad's players, each its plan's share of heads drawn instead (CavesTest's plan; 1: every head drawn) and its way with the
         *  healers and Jad ("": each healer hit once, Jad from range; "kill": each healer until it dies; "melee": Jad from beside
         *  him, where he swings melee too), its steps and rolls. */
        private val JAD_NOISE = listOf(0.0, 0.05, 0.2, 1.0, 0.0, 0.2)
        private val JAD_PLAN = listOf("", "", "", "", "kill", "melee")
        private const val JAD_STEPS = 600
        private const val JAD_ROLLS = 20261129L
        /** Graardor's players, each its plan's share of heads drawn instead (BossTest's plan; 1: every head drawn) and its way
         *  ("": the boss; "sergeants": each sergeant first; "moves": a move now and then; "bare": no prayer, food or potion). */
        private val BOSS_NOISE = listOf(0.0, 0.1, 0.3, 1.0, 0.0, 0.2, 0.0)
        private val BOSS_PLAN = listOf("", "", "", "", "sergeants", "moves", "bare")
        private const val BOSS_STEPS = 700
        private const val BOSS_ROLLS = 20261130L
        private val S = intArrayOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS, Skills.RANGE, Skills.PRAYER, Skills.MAGIC)
    }

    internal fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    internal fun p(n: String): Player = Agents.get(n)!!.player!!

    /** The file as it should be, against the one committed; or written, with -Dkernel.regen. */
    internal fun hold(name: String, text: String) {
        val f = File(dir, name)
        if (regen) { dir.mkdirs(); f.writeText(text); return }
        assumeTrue(f.exists(), "no golden file $f in this copy of the server")
        val want = f.readText().lines(); val got = text.lines()
        val at = (0 until minOf(want.size, got.size)).firstOrNull { want[it] != got[it] }
        assertEquals(want.getOrNull(at ?: minOf(want.size, got.size)), got.getOrNull(at ?: minOf(want.size, got.size)), "$name line ${(at ?: minOf(want.size, got.size)) + 1}: the engine's fight moved; -Dkernel.regen=1 makes the files again, then the kernel follows")
        assertEquals(want.size, got.size, "$name's length")
    }

    private fun fnv(h0: Long, bits: Int): Long { var h = h0; for (k in 0 until 4) h = (h xor ((bits ushr (8 * k)) and 0xff).toLong()) * 0x100000001b3L; return h }
    internal fun hash(xs: Iterable<Double>): String { var h = -0x340d631b7bdddcdbL; for (x in xs) h = fnv(h, java.lang.Float.floatToIntBits(x.toFloat())); return java.lang.Long.toHexString(h) }

    /** A pvm_survival step's row hash and masks; a run recorded without the tile head as they were before it: no
     *  terrain entry, no tile head; one recorded without [clock] (caves-fast-4) without fight's last column, wave_ticks; one
     *  without [kits] without the loadout and build entries and the heads after the tile head. */
    internal fun survival(r: Map<String, Any?>, tiles: Boolean = false, clock: Boolean = false, kits: Boolean = false): List<String> {
        val obs = r["obs"] as Map<String, List<Double>>; val mask = r["mask"] as Map<String, List<Int>>
        val held = obs.filterKeys { (tiles || it != "terrain") && (kits || it !in LOADOUT) }.map { (k, v) -> if (k == "fight" && !clock) v.dropLast(1) else v }
        return listOf(hash(held.flatten() + (r["privileged"] as List<Double>)),
            mask.filterKeys { (tiles || it != "tile") && (kits || it !in LOADOUT) }.values.flatten().joinToString(""))
    }

    /** What a loadout alone opens or a file of the task's own kit leaves out: its entries, the heads after the tile head. */
    internal val LOADOUT = platform.rl.LoadoutHeads.HEADS.keys + setOf("special", platform.rl.LoadoutHeads.ENTRY, platform.rl.BuildView.ENTRY)

    /** pvm_survival's heads a plan acts on: the tile head only when its run opens it, the heads after it only with [kits], so a
     *  run without them acts and draws as before. */
    internal fun survivalHeads(tiles: Boolean, kits: Boolean = false) = platform.rl.Caves.HEADS.keys.filter { (tiles || it != "tile") && (kits || it !in LOADOUT) }

    /** A legal action, drawn: mostly a fight (a style, its kind, an overhead), now and then food, a potion, a move; with
     *  [venge] Vengeance a third of the times it is open, else no venge head (a run without it acts as before). */
    internal fun draw(m: Map<String, List<Int>>, rng: java.util.Random, venge: Boolean = false): List<Int> {
        fun open(h: String) = m[h]!!.withIndex().filter { it.index > 0 && it.value == 1 }.map { it.index }
        fun any(l: List<Int>) = l[rng.nextInt(l.size)]
        val a = HashMap<String, Int>()
        val styles = open("attack")
        if (styles.isNotEmpty() && (m["attack"]!![0] == 0 || rng.nextInt(10) < 7)) {
            var s = any(styles)
            if (s == 3 && open("melee").isEmpty() || s == 1 && open("mage").isEmpty()) s = 0
            a["attack"] = s
            if (s == 3) a["melee"] = if (rng.nextInt(2) == 0) any(open("melee")) else open("melee")[0]
            if (s == 1) a["mage"] = any(open("mage"))
        }
        if (open("potion").isNotEmpty() && rng.nextInt(6) == 0) a["potion"] = any(open("potion"))
        if (open("food").isNotEmpty() && rng.nextInt(3) == 0) a["food"] = 1
        if (open("karambwan").isNotEmpty() && rng.nextInt(5) == 0) a["karambwan"] = 1
        if (open("move").isNotEmpty() && rng.nextInt(5) == 0) {
            val mv = any(open("move"))
            if (mv != 3) a["move"] = mv else if (open("farcast").isNotEmpty()) { a["move"] = 3; a["farcast"] = any(open("farcast")) }
        }
        val pr = open("prayer")
        a["prayer"] = if (pr.isEmpty()) 0 else if (rng.nextInt(3) == 0) any(pr) else pr[0]
        if (venge && open("venge").isNotEmpty() && rng.nextInt(3) == 0) a["venge"] = 1
        return DuelMacro.HEADS.keys.filter { venge || it != "venge" }.map { a[it] ?: 0 }
    }

    /** A duel step's line; a run recorded without the wide options ([wide] false) with its masks as they were before them,
     *  one without the venge head as it was before it: no venge entry, no venge head; one without [gear] without the gear and build entries;
     *  one without [arms] with its masks as they were before the arms' options (DuelMacro.narrow), one with them whole. */
    internal fun line(i: Int, r: Map<String, Any?>, act: List<Int>?, q: Player, at: core.game.world.map.Location, wide: Boolean = false, venge: Boolean = false, clicks: Boolean = false,
                      gear: Boolean = false, arms: Boolean = false): String {
        val info = r["info"] as? Map<String, Any?> ?: emptyMap()
        val obs = (r["obs"] as Map<String, List<Double>>).filterKeys { (venge || it != "venge") && (clicks || it != "clicks") && (gear || it != "gear" && it != "build") }
        val mask = (r["mask"] as Map<String, List<Int>>).let { if (arms) it else DuelMacro.narrow(it) }.let { if (wide || arms) it else DuelMacro.legacy(it) }.filterKeys { venge || it != "venge" }
        val shape = info["shape"] as? Map<String, Any?>
        return listOf("A", i, act?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false,
            info["dealt"] ?: 0, info["taken"] ?: 0, info["success"] ?: false, info["died"] ?: false, info["left"] ?: 0.0, info["food_left"] ?: 0.0,
            (info["hits"] as? List<*>)?.joinToString(",")?.ifEmpty { "-" } ?: "-",
            shape?.let { "${it["protected"]},${it["hit_off"]},${it["frozen_me"]},${it["frozen_opp"]},${it["no_prayer"]}" } ?: "-",
            q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.location.x - at.x, q.location.y - at.y, q.equipment[3]?.id ?: 0,
            hash(obs.values.flatten() + (r["privileged"] as List<Double>)), mask.values.flatten().joinToString("")).joinToString(" ")
    }

    /** Forced-roll fights in the macro space, each tick's state of each side. */
    @Test fun theDuelsTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            val names = PAIRS.indices.flatMap { listOf("kg${it}a", "kg${it}b") }
            val kits = PAIRS.flatMap { listOf(it.first, it.second) }
            var rs = tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "engage" to true, "attack_speed" to 2.0, "rolls" to ROLLS, "kits" to kits)["agents"] as List<Map<String, Any?>>
            try {
                val out = StringBuilder(); val full = StringBuilder()
                val rng = java.util.Random(4242L)
                val anchors = names.map { n -> p(n).let { q -> q.getAttribute("rl:duel-anchor", Duel.ANCHOR) } }
                out.append("duel_macro_mixed pairs ${PAIRS.size} steps $STEPS rolls $ROLLS attack_speed 2 engage 1 kits ${kits.joinToString(",") { it ?: "-" }}\n")
                // what a world's login leaves running: each side's restore counters (stats, special energy) at the first observation
                for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${p(names[i]).index}\n")
                fun emit(acts: List<List<Int>?>) { for ((i, n) in names.withIndex()) { out.append(line(i, rs[i], acts[i], p(n), anchors[i])).append('\n')
                    full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') } }
                emit(names.map { null })
                var done = BooleanArray(names.size)
                repeat(STEPS) {
                    val acts = names.indices.map { i -> if (done[i]) null else draw(rs[i]["mask"] as Map<String, List<Int>>, rng) }
                    rs = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    val ended = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                    done = BooleanArray(names.size) { i -> ended[i] || ended[i xor 1] } // a pair starts over together (the vector env's rule)
                    emit(acts)
                }
                if (regen) { dir.mkdirs(); File(dir, "duel_full.txt").writeText(full.toString()) } // every row whole, for finding where a port parts (not committed)
                hold("duel.txt", out.toString())
                formulas(p(names[0]), p(names[1]))
            } finally { tool("env_logout", "players" to names) } // a failure must not leave players for the next test
        }
    }

    // ---- the scripted opponents (platform.rl.Scripted: the Duel Arena bots and the maxed main) ----

    /** A sample's scripted pairs: each one's learner's kit (null: drawn) and env_reset's `scripted` entry for its other side. */
    private fun pairs(spec: String): List<Pair<String?, Any>> = spec.split(";").map { e ->
        val t = e.split(":"); val kit = t[0].takeIf { it != "-" }
        kit to (if (t[1] == "true") true else t[1].split(",").associate { kv -> kv.substringBefore('=') to (kv.substringAfter('=').let { if (it == "true") true else it } as Any) })
    }

    private val EPISODES = platform.rl.Env::class.java.getDeclaredField("episodes").apply { isAccessible = true }.get(platform.rl.Env) as Map<String, Any?>
    private fun worn(q: Player) = (0 until 14).joinToString(",") { s -> q.equipment[s]?.let { "${it.id}x${it.amount}" } ?: "0" }
    private fun carried(q: Player) = (0 until 28).joinToString(",") { s -> q.inventory[s]?.let { "${it.id}x${it.amount}" } ?: "0" }

    /** A scripted side's draw as its episode starts: role, competence, tier, levels, what it wears and carries, its weapons. */
    private fun drawn(i: Int, name: String, q: Player): String {
        val s = (EPISODES[name] as? platform.rl.Episodes.Episode)?.fighter?.info() ?: emptyMap()
        return "S $i ${s["role"]} ${s["competence"]} ${s["tier"]} ${S.joinToString(",") { q.skills.getStaticLevel(it).toString() }} ${worn(q)} ${carried(q)} ${q.getAttribute("bot:main", 0)} ${q.getAttribute("bot:spec", 0)}"
    }

    /** What a line leaves out, for finding where a port parts (not committed): bar, prayers, run energy, swing clock, levels, items. */
    internal fun more(q: Player): String = listOf(if (q.settings.isSpecialToggled) 1 else 0, q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }, q.settings.runEnergy,
        q.properties.combatPulse.getNextAttack() - core.game.world.GameWorld.ticks, S.joinToString(",") { q.skills.getStaticLevel(it).toString() }, S.joinToString(",") { q.skills.getLevel(it).toString() },
        worn(q), carried(q), if (q.properties.combatPulse.isAttacking) 1 else 0, q.getAttribute("magic-delay", 0) - core.game.world.GameWorld.ticks,
        "idx${q.index}", "vic${if (q.properties.combatPulse.getVictim() != null) 1 else 0}", "run${if (q.properties.combatPulse.isRunning) 1 else 0}", "mov${if (q.walkingQueue.isMoving) 1 else 0}",
        "sty${q.properties.combatPulse.style.ordinal}", "stop${q.getAttribute("combat-stop", 0) - core.game.world.GameWorld.ticks}", "sent${q.properties.combatPulse.lastSentAttack - core.game.world.GameWorld.ticks}",
        "runs${if (q.settings.isRunToggled) 1 else 0}", "book${q.spellBookManager.spellBook}").joinToString(" ")

    /** Forced-roll fights of a drawn policy against each scripted kind, each tick's state of each side. */
    @Test fun theScriptedDuelsTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            // the world empty first (the other test's players leave over the next ticks): a side's place among the world's
            // players, which says who attacks from a shared tile, then follows the logins alone
            repeat(200) { if (!core.game.world.repository.Repository.players.isEmpty()) platform.rl.Lockstep.step(1) }
            val out = StringBuilder(); val full = StringBuilder(); val dbg = StringBuilder()
            var names = emptyList<String>()
            try {
                for (sample in (System.getProperty("kernel.scripted") ?: SCRIPTED_SAMPLES).split("/")) {
                    val (rollsOf, stepsOf, spec) = sample.split("|")
                    val scriptedPairs = pairs(spec); val steps = stepsOf.toInt(); val rolls = rollsOf.toLong()
                    names = scriptedPairs.indices.flatMap { listOf("ks${it}a", "ks${it}b") }
                    val kits = scriptedPairs.flatMap { listOf(it.first, null) }
                    val scripted = scriptedPairs.flatMap { listOf(null, it.second) }
                    var rs = tool("env_reset", "players" to names, "task" to "duel_macro_mixed", "seed" to 7L, "engage" to true, "attack_speed" to 2.0, "rolls" to rolls, "kits" to kits, "scripted" to scripted)["agents"] as List<Map<String, Any?>>
                    val rng = java.util.Random(4343L)
                    val anchors = names.map { n -> p(n).let { q -> q.getAttribute("rl:duel-anchor", Duel.ANCHOR) } }
                    out.append("duel_macro_mixed pairs ${scriptedPairs.size} steps $steps rolls $rolls attack_speed 2 engage 1 xp ${S.joinToString(",") { (p(names[1]).skills.experienceMultiplier * core.ServerConstants.XP_MULTIPLIER * platform.scaling.Scaling.skillXp(it)).toString() }} curve ${core.ServerConstants.XP_CURVE_DIVISOR} tutorial ${if (p(names[1]).getAttribute("tutorial:complete", false)) 1 else 0} ")
                        .append("scripted $spec\n")
                    // with each side's restore counters its place among the world's players: on one tile the lower attacks, and it ticks first
                    for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${p(names[i]).index}\n")
                    fun emit(acts: List<List<Int>?>, fresh: BooleanArray) { for ((i, n) in names.withIndex()) {
                        if (fresh[i] && i % 2 == 1) out.append(drawn(i, n, p(n))).append('\n')
                        // (a scripted side's row and masks are none of the kernel's: nothing reads them)
                        out.append(line(i, rs[i], acts[i], p(n), anchors[i]).let { l -> if (i % 2 == 1) l.substringBeforeLast(' ').substringBeforeLast(' ') + " - -" else l }).append('\n'); dbg.append(more(p(n))).append(" did:").append(((rs[i]["info"] as? Map<String, Any?>)?.get("did") ?: "-").toString().replace(' ', '_')).append('\n')
                        full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') } }
                    emit(names.map { null }, BooleanArray(names.size) { true })
                    var done = BooleanArray(names.size)
                    val idle = List(DuelMacro.HEADS.size - 1) { 0 } // no venge head: the file as before it
                    repeat(steps) {
                        val acts = names.indices.map { i -> if (done[i]) null else if (i % 2 == 1) idle else draw(rs[i]["mask"] as Map<String, List<Int>>, rng) }
                        rs = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                        val ended = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                        emit(acts, done)
                        done = BooleanArray(names.size) { i -> ended[i] || ended[i xor 1] }
                    }
                }
                if (regen) { dir.mkdirs(); File(dir, "scripted_full.txt").writeText(full.toString()); File(dir, "scripted_dbg.txt").writeText(dbg.toString()) } // whole rows and what a line leaves out (not committed)
                hold("scripted.txt", out.toString())
                scriptedFormulas(p(names[0]), p(names[1]))
                monsterFormulas(p(names[0]))
            } finally { tool("env_logout", "players" to names) } // a failure must not leave players for the next test
        }
    }

    // ---- TzTok-Jad (pvm_survival's jad: platform.rl.Caves) ----

    private fun cave(q: Player): content.area.tzhaar.TzhaarFightCavesPlugin? = q.getAttribute(content.area.tzhaar.TzhaarFightCavesPlugin.CAVE, null)
    private fun npcLine(n: core.game.node.entity.npc.NPC, base: core.game.world.map.Location): String =
        "${n.id}:${n.skills.lifepoints}:${n.location.x - base.x}:${n.location.y - base.y}:${if ((n as? content.area.tzhaar.TzhaarFightCaveNPC)?.distracted() == true) 1 else 0}"

    /** A Jad act: CavesTest's plan (the overhead off the telegraph, Eagle Eye, supplies by thresholds, each healer hit
     *  once, then Jad; [plan] "kill": each healer until it dies, "melee": a walk to Jad's south side first, then Jad from
     *  there), each head now and then a legal draw instead, at [noise]. */
    private fun jadAct(r: Map<String, Any?>, rng: java.util.Random, noise: Double, plan: String = ""): List<Int> {
        val obs = r["obs"] as Map<String, List<Double>>; val m = r["mask"] as Map<String, List<Int>>
        fun col(e: String, c: String) = obs[e]!![platform.rl.Caves.OBS.first { it.name == e }.columns.indexOf(c)]
        val a = HashMap<String, Int>()
        val want = if (col("telegraph", "jad_ranged") == 1.0) 2 else if (col("telegraph", "jad_magic") == 1.0) 3 else if (col("telegraph", "jad_melee") == 1.0) 1 else 0
        if (want > 0 && col("self", listOf("", "protect_melee", "protect_missiles", "protect_magic")[want]) == 0.0 && m["prayer"]!![want] == 1) a["prayer"] = want
        if (col("self", "boost_on") == 0.0 && m["boost"]!![1] == 1) a["boost"] = 1
        val hp = col("self", "hitpoints")
        a["consume"] = listOf(2 to (hp < 0.5), 3 to (col("self", "prayer") < 0.3 || col("self", "ranged") < 0.95), 4 to (col("self", "ranged") * 99 < 100))
            .firstOrNull { (k, w) -> w && m["consume"]!![k] == 1 }?.first ?: 0
        val slots = platform.rl.Caves.SLOTS
        val healer = (1..slots).firstOrNull { col("npcs", "npc${it}_present") == 1.0 && col("npcs", "npc${it}_yt_hurkot") == 1.0 && (plan == "kill" || col("npcs", "npc${it}_distracted") == 0.0) }
        val jad = (1..slots).firstOrNull { col("npcs", "npc${it}_jad") == 1.0 }
        val target = healer ?: jad ?: 0
        // "melee": the player's tile from Jad's south-west corner; beside him (not on a corner) he can swing melee
        val rx = jad?.let { -Math.round(col("npcs", "npc${it}_dx") * 16).toInt() }; val ry = jad?.let { -Math.round(col("npcs", "npc${it}_dy") * 16).toInt() }
        val beside = rx != null && ry != null && ((rx in 0..4 && (ry == -1 || ry == 5)) || (ry in 0..4 && (rx == -1 || rx == 5)))
        if (plan == "melee" && healer == null && rx != null && ry != null && !beside) {
            val k = listOf(0 to 1, 1 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to -1, -1 to 0, -1 to 1).indexOf(Integer.signum(2 - rx) to Integer.signum(-1 - ry)) + 1
            if (k > 0 && m["move"]!![k] == 1) a["move"] = k
        } else if (target > 0 && m["attack"]!![target] == 1) a["attack"] = target
        return survivalHeads(false).map { h ->
            val open = m[h]!!.withIndex().filter { it.value == 1 }.map { it.index }
            if (rng.nextDouble() < noise) (if (rng.nextInt(2) == 0) 0 else open[rng.nextInt(open.size)]) else a[h] ?: 0
        }
    }

    /** Forced-roll Jad fights (each player its own cave and generators: Rolls.pair, which a monster's swing at it draws
     *  from too), each step's state; the cave's ground, the kit's items and its rolls against Jad and his healers. */
    @Test fun theJadFightsTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        core.game.activity.ActivityManager.register(content.area.tzhaar.TzhaarFightCavesPlugin())
        LockstepTest.lockstep {
            repeat(200) { if (!core.game.world.repository.Repository.players.isEmpty()) platform.rl.Lockstep.step(1) }
            val names = JAD_NOISE.indices.map { "kj$it" }
            var rs = tool("env_reset", "players" to names, "task" to platform.rl.Caves.JAD_TASK, "seed" to 7L)["agents"] as List<Map<String, Any?>>
            try {
                val out = StringBuilder(); val dbg = StringBuilder(); val full = StringBuilder()
                val rng = java.util.Random(4444L)
                // the plans after CavesTest's draw from their own generators, so the first four caves play as they did without them
                val rngs = names.indices.map { i -> if (JAD_PLAN[i].isEmpty()) rng else java.util.Random(4444L + i) }
                out.append("jad players ${names.size} steps $JAD_STEPS rolls $JAD_ROLLS noise ${JAD_NOISE.joinToString(",")} plans ${JAD_PLAN.joinToString(",") { it.ifEmpty { "-" } }}\n")
                // an episode's start: its generators, its place in the spawn cycle (drawn here: the cave draws it off any pair's rolls), what it starts with
                fun start(i: Int) = platform.rl.Lockstep.onGame {
                    val q = p(names[i]); platform.rl.Rolls.pair(q, q, JAD_ROLLS + i, 0)
                    val rot = rngs[i].nextInt(15); q.setAttribute("/save:fc_rotation", rot)
                    val c = cave(q)!!
                    out.append("R $i $rot ${q.location.x - c.base.x} ${q.location.y - c.base.y} ${S.joinToString(",") { q.skills.getLevel(it).toString() }} ${q.skills.prayerPoints} ${worn(q)} ${carried(q)} ")
                        .append("${q.properties.attackStyle.style} ${if (q.properties.isRetaliating) 1 else 0} ${if (q.settings.isRunToggled) 1 else 0} ${q.settings.runEnergy} ")
                        .append("${steps(q, c.base)} ${q.locks.isMovementLocked} ${q.locks.isInteractionLocked} ${core.game.world.GameWorld.ticks} ")
                        .append("${q.properties.bonuses.joinToString(",")} ${platform.rl.Rolls.counters(q)[0]}\n")
                }.get()
                fun emit(acts: List<List<Int>?>) = platform.rl.Lockstep.onGame { for ((i, n) in names.withIndex()) {
                    val q = p(n); val r = rs[i]; val c = cave(q); val base = c?.base ?: q.location
                    val info = r["info"] as? Map<String, Any?> ?: emptyMap()
                    // a cave monster left idle (the player died that tick) may take a random walk off the world's generator, which no
                    // pair's rolls reach and the kernel does not play: here they stay put
                    c?.activeNPCs?.forEach { it.isWalks = false }
                    val npcs = c?.activeNPCs?.joinToString(";") { npcLine(it, base) }?.ifEmpty { "-" } ?: "-"
                    out.append(listOf("J", i, acts[i]?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false, info["dealt"] ?: 0, info["taken"] ?: 0,
                        info["success"] ?: false, q.skills.lifepoints, q.skills.prayerPoints, q.location.x - base.x, q.location.y - base.y, npcs,
                        *survival(r).toTypedArray()).joinToString(" ")).append('\n')
                    full.append((r["obs"] as Map<String, List<Double>>).values.flatten().plus(r["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n')
                    val t = core.game.world.GameWorld.ticks
                    dbg.append("$i t$t ${more(q)} q${q.walkingQueue.queue.joinToString(";") { "${it.x - base.x},${it.y - base.y}" }} did:${info["did"].toString().replace(' ', '_')} |")
                    for (npc in c?.activeNPCs ?: emptyList()) { val np = npc.properties.combatPulse
                        dbg.append(" ${npc.id}@${npc.location.x - base.x},${npc.location.y - base.y} v${np.getVictim()?.id ?: -1} run${if (np.isRunning) 1 else 0} na${np.getNextAttack() - t} ")
                            .append("q${npc.walkingQueue.queue.joinToString(";") { "${it.x - base.x},${it.y - base.y}" }} sw${npc.getAttribute<IntArray?>(content.area.tzhaar.TzhaarFightCaveNPC.SWING, null)?.joinToString(",") ?: "-"}") }
                    dbg.append(" pv${q.properties.combatPulse.getVictim()?.id ?: -1}\n")
                } }.get()
                for (i in names.indices) start(i)
                emit(names.map { null })
                var done = BooleanArray(names.size)
                repeat(JAD_STEPS) {
                    val acts = names.indices.map { i -> if (done[i]) null else jadAct(rs[i], rngs[i], JAD_NOISE[i], JAD_PLAN[i]) }
                    rs = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    for (i in names.indices) if (done[i]) start(i)
                    emit(acts)
                    done = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                }
                if (regen) { dir.mkdirs(); File(dir, "jad_dbg.txt").writeText(dbg.toString()); File(dir, "jad_full.txt").writeText(full.toString()) } // what a line leaves out (not committed)
                hold("jad.txt", out.toString())
                platform.rl.Lockstep.onGame { jadData(p(names[0])) }.get()
            } finally { tool("env_logout", "players" to names) } // a failure must not leave players for the next test
        }
    }

    /** jad_data.txt: the cave's ground (from its corner), the kit's items; and the kit's rolls against TzTok-Jad and a
     *  Yt-HurKot at drawn boosts and prayers (each style's accuracy and defence either way, the top hits). */
    private fun jadData(q: Player) {
        val out = StringBuilder()
        val c = cave(q)!!; val b = c.base
        for (x in -16 until 80) {
            var y = -16
            while (y < 80) {
                val cf = RegionManager.getClippingFlag(0, b.x + x, b.y + y); val pf = RegionManager.getProjectileFlag(0, b.x + x, b.y + y)
                var end = y
                while (end < 79 && RegionManager.getClippingFlag(0, b.x + x, b.y + end + 1) == cf && RegionManager.getProjectileFlag(0, b.x + x, b.y + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("cave $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        val ids = ((0 until 14).mapNotNull { q.equipment[it]?.id } + (0 until 28).mapNotNull { q.inventory[it]?.id } + listOf(229)).distinct().sorted()
        for (id in ids) out.append(itemLine(id)).append('\n')
        val rng = java.util.Random(105L)
        val range = CombatStyle.RANGE.swingHandler; val melee = CombatStyle.MELEE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
        val jad = c.activeNPCs.firstOrNull { it.id == 2745 } ?: monster(2745)
        val healer = monster(2746)
        repeat(24) { k ->
            val n = if (k % 3 == 2) healer else jad
            q.prayer.reset()
            q.skills.setLevel(Skills.RANGE, 99 + rng.nextInt(14)); q.skills.setLevel(Skills.DEFENCE, 80 + rng.nextInt(20))
            for (pr in listOf(PrayerType.EAGLE_EYE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)) if (rng.nextInt(2) == 0) pr.toggle(q, true)
            out.append("F ${n.id} ${q.skills.getLevel(Skills.RANGE)} ${q.skills.getLevel(Skills.DEFENCE)} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }} | ")
                .append(listOf(range.calculateAccuracy(q), range.calculateDefence(n, q), range.calculateHit(q, n, 1.0), range.calculateHit(q, n, 1.15),
                    melee.calculateAccuracy(n), range.calculateAccuracy(n), magic.calculateAccuracy(n), melee.calculateDefence(q, n), range.calculateDefence(q, n), magic.calculateDefence(q, n)).joinToString(" ")).append('\n')
        }
        q.prayer.reset()
        hold("jad_data.txt", out.toString())
    }

    // ---- General Graardor (boss_graardor: platform.rl.Boss) ----

    /** The boss space's columns, by entry. */
    private val BOSS_COLS: Map<String, List<String>> by lazy { (platform.rl.Boss.contract()["observation"] as List<Map<String, Any?>>).associate { it["name"] as String to it["columns"] as List<String> } }

    /** A Graardor act: BossTest's plan (protect from melee and Piety on, the godsword's special on the boss while the bar
     *  is full, then the whip; a shark under 55% hitpoints and a karambwan with it under 35%, a brew under 35% with no food,
     *  a prayer potion under 25 prayer, a restore when drained, the super potions while they raise something), [plan]
     *  "sergeants": each sergeant first, the boss last; "moves": a move now and then; "bare": no prayer, food or potion;
     *  each head now and then a legal draw instead, at [noise]. */
    private fun bossAct(r: Map<String, Any?>, rng: java.util.Random, noise: Double, plan: String, k: Int): List<Int> {
        val obs = r["obs"] as Map<String, List<Double>>; val m = r["mask"] as Map<String, List<Int>>
        fun s(c: String) = obs["self"]!![BOSS_COLS["self"]!!.indexOf(c)]
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        val a = HashMap<String, Int>()
        if (plan != "bare") {
            if (s("protect_melee") == 0.0 && ok("prayer", 3)) a["prayer"] = 3
            if (s("piety_on") == 0.0 && ok("boost", 1)) a["boost"] = 1
            val hp = s("hitpoints") / s("max_hitpoints")
            if (hp < 0.55 && ok("food", 1)) a["food"] = if (hp < 0.35 && ok("food", 3)) 3 else 1
            a["potion"] = listOf(4 to (s("prayer") * 99 < 25), 5 to (hp < 0.35 && !ok("food", 1)), 6 to (s("attack_boost") < 0 || s("strength_boost") < 0),
                1 to true, 2 to true, 3 to true).firstOrNull { (i, w) -> w && ok("potion", i) }?.first ?: 0
        }
        val target = if (plan == "sergeants") listOf(2, 3, 4, 1).firstOrNull { ok("target", it) } ?: 0 else 1
        if (target > 0 && ok("target", target)) { a["attack"] = if (ok("attack", 2)) 2 else 1; a["target"] = target }
        if (plan == "moves" && k % 13 == 5) (1 + (k / 13) % 4).let { mv -> if (ok("move", mv)) a["move"] = mv }
        return platform.rl.Boss.HEADS.keys.map { h ->
            val open = m[h]!!.withIndex().filter { it.value == 1 }.map { it.index }
            if (rng.nextDouble() < noise) (if (rng.nextInt(2) == 0) 0 else open[rng.nextInt(open.size)]) else a[h] ?: 0
        }
    }

    internal fun bossFight(n: String) = platform.rl.Env.episode(n)?.fight
    /** The NPCs of a fight's chamber (its copy's region), in the order the world ticks them. */
    internal fun chamberNpcs(f: platform.rl.Boss.Fight): List<core.game.node.entity.npc.NPC> { val rs = f.chamber.getRegionIds().toSet()
        return core.game.world.repository.Repository.renderableNpcs.filter { it.location.regionId in rs } }

    /** Forced-roll Graardor fights (each player its own copy of the chamber and generators: Rolls.pair, which the chamber's
     *  NPCs draw from too, in their ticks as in their swings: Rolls.area), each step's state; the chamber's ground, the
     *  kit's items and its rolls against the boss and his sergeants. An episode's generators are installed before the step
     *  that starts it (the first: a step of null acts right after env_reset), so its restart draws from them too. */
    @Test fun theBossFightsTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        content.area.trollheim.GodwarsBossNPC().newInstance(null); content.area.trollheim.GodWarsMinionNPC().newInstance(null)
        core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance()) // the God Wars Dungeon is multi-combat
        platform.rl.Lean.forced = true; platform.rl.PlayArea.forced = listOf(platform.rl.Boss.PLAY_AREA)
        val names = BOSS_NOISE.indices.map { "kb$it" }
        try { LockstepTest.lockstep {
            repeat(200) { if (!core.game.world.repository.Repository.players.isEmpty()) platform.rl.Lockstep.step(1) }
            var rs = tool("env_reset", "players" to names, "task" to platform.rl.Boss.TASK, "seed" to 7L)["agents"] as List<Map<String, Any?>>
            try {
                val out = StringBuilder(); val dbg = StringBuilder(); val full = StringBuilder()
                val rngs = names.indices.map { java.util.Random(4545L + it) }
                val episode = IntArray(names.size)
                out.append("boss players ${names.size} steps $BOSS_STEPS rolls $BOSS_ROLLS noise ${BOSS_NOISE.joinToString(",")} plans ${BOSS_PLAN.joinToString(",") { it.ifEmpty { "-" } }}\n")
                // an episode's generators, from the step that starts it to its end: the player's and its chamber's NPCs'
                fun install(i: Int) = platform.rl.Lockstep.onGame {
                    val q = p(names[i]); val f = bossFight(names[i])!!
                    val seed = BOSS_ROLLS + 1000L * i + episode[i]++
                    platform.rl.Rolls.pair(q, q, seed, 0); platform.rl.Rolls.area(f.chamber.getRegionIds(), q)
                    out.append("R $i $seed ${platform.rl.Rolls.counters(q).joinToString(" ")}\n")
                }.get()
                fun emit(acts: List<List<Int>?>) = platform.rl.Lockstep.onGame { for ((i, n) in names.withIndex()) {
                    val q = p(n); val r = rs[i]; val f = bossFight(n)!!; val sw = f.chamber.southWestX; val sy = f.chamber.southWestY
                    val info = r["info"] as? Map<String, Any?> ?: emptyMap()
                    val npcs = f.npcs.joinToString(";") { it?.let { x -> "${x.id}:${x.skills.lifepoints}:${x.location.x - sw}:${x.location.y - sy}:${if (x.isActive && !core.game.node.entity.combat.DeathTask.isDead(x) && x.respawnTick <= core.game.world.GameWorld.ticks) 1 else 0}" } ?: "-" }
                    out.append(listOf("G", i, acts[i]?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false, info["dealt"] ?: 0, info["taken"] ?: 0,
                        info["success"] ?: false, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.location.x - sw, q.location.y - sy, npcs,
                        hash((r["obs"] as Map<String, List<Double>>).values.flatten() + (r["privileged"] as List<Double>)), (r["mask"] as Map<String, List<Int>>).values.flatten().joinToString("")).joinToString(" ")).append('\n')
                    full.append((r["obs"] as Map<String, List<Double>>).values.flatten().plus(r["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n')
                    val t = core.game.world.GameWorld.ticks
                    dbg.append("$i t$t ${more(q)} q${q.walkingQueue.queue.joinToString(";") { "${it.x - sw},${it.y - sy}" }} did:${info["did"].toString().replace(' ', '_')} |")
                    for (npc in chamberNpcs(f)) { val np = npc.properties.combatPulse
                        dbg.append(" ${npc.id}#${npc.index}@${npc.location.x - sw},${npc.location.y - sy} hp${npc.skills.lifepoints} d${npc.skills.getLevel(Skills.DEFENCE)} v${np.getVictim()?.let { v -> if (v === q) "me" else v.name } ?: "-"} at${if (np.isAttacking) 1 else 0} run${if (np.isRunning) 1 else 0} na${np.getNextAttack() - t} ")
                            .append("rs${npc.respawnTick - t} nw${npc.nextWalk - t} wr${npc.walkRadius} ic${if (np.isInCombat) 1 else 0} w${if (npc.isWalks) 1 else 0} ag${if (npc.isAggressive) 1 else 0} q${npc.walkingQueue.queue.joinToString(";") { "${it.x - sw},${it.y - sy}" }} sw${npc.getAttribute<platform.rl.Boss.Swing?>("rl:boss-swing", null)?.let { s -> "${s.tick - t}/${s.style}/${s.lands - t}/${s.damage}" } ?: "-"}") }
                    dbg.append(" pv${q.properties.combatPulse.getVictim()?.name ?: "-"} gr${platform.rl.Rolls.of(q)?.r?.s} gm${platform.rl.Rolls.of(q)?.m?.s}\n")
                } }.get()
                var done = BooleanArray(names.size) { true }
                repeat(BOSS_STEPS + 1) { k ->
                    for (i in names.indices) if (done[i]) install(i)
                    val acts = names.indices.map { i -> if (done[i]) null else bossAct(rs[i], rngs[i], BOSS_NOISE[i], BOSS_PLAN[i], k) }
                    rs = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    emit(acts)
                    done = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                }
                if (regen) { dir.mkdirs(); File(dir, "boss_dbg.txt").writeText(dbg.toString()); File(dir, "boss_full.txt").writeText(full.toString()) } // what a line leaves out (not committed)
                hold("boss.txt", out.toString())
                platform.rl.Lockstep.onGame { bossData(p(names[0]), bossFight(names[0])!!) }.get()
            } finally { platform.rl.Rolls.clearAreas(); tool("env_logout", "players" to names) } // a failure here must not leave players for the next test
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** boss_data.txt: the chamber's ground (from its south-west corner), the kit's items; and the kit's rolls at General
     *  Graardor and each sergeant and theirs at the player, at drawn levels, prayers, weapons, styles and drains (each
     *  style's accuracy and defence either way, the top hits, the godsword's special's). */
    private fun bossData(q: Player, f: platform.rl.Boss.Fight) {
        val out = StringBuilder()
        val b = f.chamber
        for (x in -48 until 48) {
            var y = -40
            while (y < 56) {
                val cf = RegionManager.getClippingFlag(2, b.southWestX + x, b.southWestY + y); val pf = RegionManager.getProjectileFlag(2, b.southWestX + x, b.southWestY + y)
                var end = y
                while (end < 55 && RegionManager.getClippingFlag(2, b.southWestX + x, b.southWestY + end + 1) == cf && RegionManager.getProjectileFlag(2, b.southWestX + x, b.southWestY + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("chamber $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        val ids = ((0 until 14).mapNotNull { q.equipment[it]?.id } + (0 until 28).mapNotNull { q.inventory[it]?.id } + platform.rl.Boss.BANDOS.worn + listOf(229, 11696, 4151, 8850)).distinct().sorted()
        for (id in ids) out.append(itemLine(id)).append('\n')
        val rng = java.util.Random(107L)
        val melee = CombatStyle.MELEE.swingHandler; val range = CombatStyle.RANGE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
        val npcs = listOf(6260, 6261, 6263, 6265).map { monster(it) }
        val worn = (0 until 14).map { q.equipment[it] }
        val style = q.properties.attackStyle
        repeat(48) { k ->
            val n = npcs[k % 4]
            q.prayer.reset()
            for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) q.skills.setLevel(s, 80 + rng.nextInt(40))
            for (pr in listOf(PrayerType.PIETY, PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)) if (rng.nextInt(2) == 0) pr.toggle(q, true)
            val bgs = rng.nextInt(3) == 0
            if (bgs) { q.equipment.replace(Item(11696), 3); q.equipment.replace(null, 5) } else { q.equipment.replace(Item(4151), 3); q.equipment.replace(Item(8850), 5) }
            q.properties.attackStyle = WeaponInterface.getWeaponInterface(q.equipment[3]).attackStyles[rng.nextInt(if (bgs) 4 else 3)]
            n.skills.setLevel(Skills.DEFENCE, if (rng.nextInt(3) == 0) rng.nextInt(n.skills.getStaticLevel(Skills.DEFENCE) + 1) else n.skills.getStaticLevel(Skills.DEFENCE))
            q.properties.armourSet = null
            out.append("F ${n.id} ${q.skills.getLevel(Skills.ATTACK)} ${q.skills.getLevel(Skills.STRENGTH)} ${q.skills.getLevel(Skills.DEFENCE)} ${q.equipment[3].id} ${q.properties.attackStyle.style} ${q.properties.attackStyle.bonusType} ")
                .append("${n.skills.getLevel(Skills.DEFENCE)} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }} | ")
                .append(listOf(melee.calculateAccuracy(q), melee.calculateDefence(n, q), melee.calculateHit(q, n, 1.0), (melee.calculateHit(q, n, 1.1) * 1.1).toInt(),
                    melee.calculateAccuracy(n), range.calculateAccuracy(n), magic.calculateAccuracy(n), melee.calculateDefence(q, n), range.calculateDefence(q, n), magic.calculateDefence(q, n),
                    melee.calculateHit(n, q, 1.0), range.calculateHit(n, q, 1.0), magic.calculateHit(n, q, (n.properties.autocastSpell?.getMaximumImpact(n, q, BattleState(n, q)) ?: 0).toDouble())).joinToString(" ")).append('\n')
            n.skills.setLevel(Skills.DEFENCE, n.skills.getStaticLevel(Skills.DEFENCE))
        }
        for (s in 0 until 14) q.equipment.replace(worn[s], s)
        q.properties.attackStyle = style
        q.prayer.reset()
        hold("boss_data.txt", out.toString())
    }

    // ---- the boss_pvm lairs (platform.rl.Boss's boss_pvm tasks: research/rl/kernel's pvm.rs, a Lair a boss) ----

    /** boss_pvm's columns, by entry. */
    private val PVM_COLS: Map<String, List<String>> by lazy { (platform.rl.Boss.layout(platform.rl.Boss.PVM_SPACE).contract()["observation"] as List<Map<String, Any?>>)
        .associate { it["name"] as String to it["columns"] as List<String> } }

    /** A lair player's scripted way (BossTest's plan in boss_pvm's heads): the overhead it keeps on (1 magic, 2 missiles, 3
     *  melee), the npc slots it attacks (target head 1-5), the first open of them; [moves] a move now and then; [bare] no
     *  prayer, food or potion; each head a legal draw instead at [noise]. */
    class LairPlan(val noise: Double, val overhead: Int, val targets: List<Int>, val moves: Boolean = false, val bare: Boolean = false) {
        override fun toString() = "$noise/$overhead/${targets.joinToString(",")}${if (moves) "/moves" else ""}${if (bare) "/bare" else ""}"
    }

    /** One lair act: Piety and the plan's overhead on, the special weapon's special while the bar is full, else the main
     *  set, on the plan's first open target; a shark under 55% hitpoints and a karambwan with it under 35%, a brew under 35%
     *  with no food, a prayer potion under 25 prayer, a restore when drained, an antipoison when poisoned, the super
     *  potions while they raise something. */
    private fun lairAct(r: Map<String, Any?>, rng: java.util.Random, plan: LairPlan, k: Int): List<Int> {
        val obs = r["obs"] as Map<String, List<Double>>; val m = r["mask"] as Map<String, List<Int>>
        fun s(c: String) = obs["self"]!![PVM_COLS["self"]!!.indexOf(c)]
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        val a = HashMap<String, Int>()
        if (!plan.bare) {
            if (s(listOf("protect_magic", "protect_missiles", "protect_melee")[plan.overhead - 1]) == 0.0 && ok("prayer", plan.overhead)) a["prayer"] = plan.overhead
            if (s("boost_on") == 0.0 && ok("boost", 1)) a["boost"] = 1
            val hp = s("hitpoints") / s("max_hitpoints")
            if (hp < 0.55 && ok("food", 1)) a["food"] = if (hp < 0.35 && ok("food", 3)) 3 else 1
            a["potion"] = listOf(4 to (s("prayer") * 99 < 25), 5 to (hp < 0.35 && !ok("food", 1)), 6 to (s("attack_boost") < 0 || s("strength_boost") < 0),
                8 to (s("poisoned") > 0), 1 to true, 2 to true, 3 to true).firstOrNull { (i, w) -> w && ok("potion", i) }?.first ?: 0
        }
        val target = plan.targets.firstOrNull { ok("target", it) } ?: 0
        if (target > 0) { a["attack"] = if (ok("attack", 2)) 2 else 1; a["target"] = target }
        if (plan.moves && k % 13 == 5) (1 + (k / 13) % 4).let { mv -> if (ok("move", mv)) a["move"] = mv }
        return platform.rl.Boss.layout(platform.rl.Boss.PVM_SPACE).heads.keys.map { h ->
            val open = m[h]!!.withIndex().filter { it.value == 1 }.map { it.index }
            if (rng.nextDouble() < plan.noise) (if (rng.nextInt(2) == 0) 0 else open[rng.nextInt(open.size)]) else a[h] ?: 0
        }
    }

    /** A phase of a lair's golden file: its players' plans, env_reset's `boss` start (null: the real fight), its steps. */
    class LairPhase(val plans: List<LairPlan>, val start: Map<String, Any?>?, val steps: Int)

    /**
     * [file] (server/src/test/kernel-golden) for [task], a boss_pvm task: forced-roll fights, each player in its own copy of the lair
     * with its own generators (Rolls.pair, which every NPC of its lair draws from too: Rolls.area), [phases] one after
     * another (each its players logged in, env_reset from seed 7, stepped, logged out). Per phase a P line; per episode an R
     * line (player, seed, restore counters); per step and player a G line: the act, reward, ends, dealt, taken, success,
     * hitpoints, prayer, special energy, the player's tile from the chamber's south-west corner, every NPC of its lair in the
     * world's tick order (id:hp:x:y:alive), the hash of the observation and privileged block, the masks. [dbg] adds a lair's
     * own state to the debug lines (not committed: a regen writes <file>_dbg.txt and <file>_full.txt). [ground]: the data
     * file's ground window from the chamber's south-west corner (x from, x to, y from, y to; the ends excluded).
     */
    internal fun lairGolden(file: String, task: String, rolls: Long, phases: List<LairPhase>, ground: IntArray = intArrayOf(-16, 64, -16, 56),
                           dbg: (core.game.node.entity.npc.NPC) -> String = { "" }) {
        val out = StringBuilder(); val debug = StringBuilder(); val full = StringBuilder()
        out.append("lair $task rolls $rolls phases ${phases.size}\n")
        for ((ph, phase) in phases.withIndex()) {
            val names = phase.plans.indices.map { "kl${ph}x$it" }
            LockstepTest.lockstep {
                repeat(200) { if (!core.game.world.repository.Repository.players.isEmpty()) platform.rl.Lockstep.step(1) }
                var rs = tool("env_reset", *listOfNotNull("players" to names, "task" to task, "seed" to 7L, phase.start?.let { "boss" to it }).toTypedArray())["agents"] as List<Map<String, Any?>>
                try {
                    out.append("P $ph players ${names.size} steps ${phase.steps} start ${phase.start?.entries?.joinToString(",") { "${it.key}=${it.value}" } ?: "-"} plans ${phase.plans.joinToString(" ")}\n")
                    val rngs = names.indices.map { java.util.Random(4545L + 100L * ph + it) }
                    val episode = IntArray(names.size)
                    fun install(i: Int) = platform.rl.Lockstep.onGame {
                        val q = p(names[i]); val f = bossFight(names[i])!!
                        val seed = rolls + 1000L * (ph * 16 + i) + episode[i]++
                        platform.rl.Rolls.pair(q, q, seed, 0); platform.rl.Rolls.area(f.chamber.getRegionIds(), q)
                        out.append("R $i $seed ${platform.rl.Rolls.counters(q).joinToString(" ")}\n")
                    }.get()
                    fun emit(acts: List<List<Int>?>) = platform.rl.Lockstep.onGame { for ((i, n) in names.withIndex()) {
                        val q = p(n); val r = rs[i]; val f = bossFight(n)!!; val sw = f.chamber.southWestX; val sy = f.chamber.southWestY
                        val info = r["info"] as? Map<String, Any?> ?: emptyMap()
                        val t = core.game.world.GameWorld.ticks
                        val npcs = chamberNpcs(f).joinToString(";") { x -> "${x.id}:${x.skills.lifepoints}:${x.location.x - sw}:${x.location.y - sy}:${if (x.isActive && !core.game.node.entity.combat.DeathTask.isDead(x) && x.respawnTick <= t) 1 else 0}" }
                        out.append(listOf("G", i, acts[i]?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false, info["dealt"] ?: 0, info["taken"] ?: 0,
                            info["success"] ?: false, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.location.x - sw, q.location.y - sy, npcs.ifEmpty { "-" },
                            hash((r["obs"] as Map<String, List<Double>>).values.flatten() + (r["privileged"] as List<Double>)), (r["mask"] as Map<String, List<Int>>).values.flatten().joinToString("")).joinToString(" ")).append('\n')
                        full.append((r["obs"] as Map<String, List<Double>>).values.flatten().plus(r["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n')
                        debug.append("$ph $i t$t ${more(q)} q${q.walkingQueue.queue.joinToString(";") { "${it.x - sw},${it.y - sy}" }} did:${info["did"].toString().replace(' ', '_')} |")
                        for (npc in chamberNpcs(f)) { val np = npc.properties.combatPulse
                            debug.append(" ${npc.id}#${npc.index}@${npc.location.x - sw},${npc.location.y - sy} hp${npc.skills.lifepoints} d${npc.skills.getLevel(Skills.DEFENCE)} v${np.getVictim()?.let { v -> if (v === q) "me" else v.name } ?: "-"} at${if (np.isAttacking) 1 else 0} run${if (np.isRunning) 1 else 0} na${np.getNextAttack() - t} ")
                                .append("rs${npc.respawnTick - t} nw${npc.nextWalk - t} ic${if (np.isInCombat) 1 else 0} q${npc.walkingQueue.queue.joinToString(";") { "${it.x - sw},${it.y - sy}" }} sw${npc.getAttribute<platform.rl.Boss.Swing?>("rl:boss-swing", null)?.let { s -> "${s.tick - t}/${s.style}/${s.lands - t}/${s.damage}" } ?: "-"} ${dbg(npc)}") }
                        debug.append(" pv${q.properties.combatPulse.getVictim()?.name ?: "-"} gr${platform.rl.Rolls.of(q)?.r?.s} gm${platform.rl.Rolls.of(q)?.m?.s}\n")
                    } }.get()
                    var done = BooleanArray(names.size) { true }
                    repeat(phase.steps + 1) { k ->
                        for (i in names.indices) if (done[i]) install(i)
                        val acts = names.indices.map { i -> if (done[i]) null else lairAct(rs[i], rngs[i], phase.plans[i], k) }
                        rs = tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                        emit(acts)
                        done = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                    }
                    if (ph == 0) platform.rl.Lockstep.onGame { lairData(file, p(names[0]), bossFight(names[0])!!, ground) }.get()
                } finally { platform.rl.Rolls.clearAreas(); tool("env_logout", "players" to names) } // a failure here must not leave players for the next test
            }
        }
        if (regen) { dir.mkdirs(); File(dir, "${file}_dbg.txt").writeText(debug.toString()); File(dir, "${file}_full.txt").writeText(full.toString()) } // not committed
        hold("$file.txt", out.toString())
    }

    /** <file>_data.txt: the lair's ground from the chamber's south-west corner over [ground] (x from, x to, y from, y to), the
     *  kit's items, and the kit's rolls at each NPC of the fight (its `all` and forms) and theirs at the player, at drawn
     *  levels, prayers, weapons, styles and drains, as boss_data.txt's F lines. */
    private fun lairData(file: String, q: Player, f: platform.rl.Boss.Fight, ground: IntArray) {
        val out = StringBuilder()
        val b = f.chamber; val z = f.start.z
        for (x in ground[0] until ground[1]) {
            var y = ground[2]
            while (y < ground[3]) {
                val cf = RegionManager.getClippingFlag(z, b.southWestX + x, b.southWestY + y); val pf = RegionManager.getProjectileFlag(z, b.southWestX + x, b.southWestY + y)
                var end = y
                while (end < ground[3] - 1 && RegionManager.getClippingFlag(z, b.southWestX + x, b.southWestY + end + 1) == cf && RegionManager.getProjectileFlag(z, b.southWestX + x, b.southWestY + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("chamber $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        val kit = f.kit
        val ids = ((0 until 14).mapNotNull { q.equipment[it]?.id } + (0 until 28).mapNotNull { q.inventory[it]?.id } + kit.worn + kit.main + kit.special + listOf(229)).distinct().sorted()
        for (id in ids) out.append(itemLine(id)).append('\n')
        // every monster of the lair (its spawns, the boss's forms, what it sends out) as npc_data.txt's lines
        for (id in (chamberNpcs(f).map { it.id } + f.g.all + f.g.forms).distinct().sorted()) out.append(npcData(monster(id)))
        val rng = java.util.Random(107L)
        val melee = CombatStyle.MELEE.swingHandler; val range = CombatStyle.RANGE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
        val npcs = (f.g.all + f.g.forms).distinct().map { monster(it) }
        val worn = (0 until 14).map { q.equipment[it] }
        // the kit's worn set, as the fight began (a fight can end with less on: the Chaos Elemental's Madness)
        for (s in 0 until 14) q.equipment.replace(null, s)
        fun slot(id: Int) = core.cache.def.impl.ItemDefinition.forId(id).getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1)
        for (id in kit.worn) q.equipment.replace(Item(id), slot(id))
        kit.ammo?.let { (id, n) -> q.equipment.replace(Item(id, n), slot(id)) }
        // and its Magic and Ranged as the fight began (the Corporeal Beast's draining magic takes Magic off)
        for (s in listOf(Skills.MAGIC, Skills.RANGE)) q.skills.setLevel(s, q.skills.getStaticLevel(s))
        val style = q.properties.attackStyle
        repeat(16 * npcs.size) { k ->
            val n = npcs[k % npcs.size]
            q.prayer.reset()
            for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) q.skills.setLevel(s, 80 + rng.nextInt(40))
            for (pr in listOf(PrayerType.PIETY, PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)) if (rng.nextInt(2) == 0) pr.toggle(q, true)
            val spec = rng.nextInt(3) == 0
            if (spec) { q.equipment.replace(Item(kit.special[0]), 3); q.equipment.replace(null, 5) } else { q.equipment.replace(Item(kit.main[0]), 3); q.equipment.replace(kit.main.getOrNull(1)?.let { Item(it) }, 5) }
            val styles = WeaponInterface.getWeaponInterface(q.equipment[3]).attackStyles
            q.properties.attackStyle = styles[rng.nextInt(styles.size)]
            n.skills.setLevel(Skills.DEFENCE, if (rng.nextInt(3) == 0) rng.nextInt(n.skills.getStaticLevel(Skills.DEFENCE) + 1) else n.skills.getStaticLevel(Skills.DEFENCE))
            q.properties.armourSet = null
            out.append("F ${n.id} ${q.skills.getLevel(Skills.ATTACK)} ${q.skills.getLevel(Skills.STRENGTH)} ${q.skills.getLevel(Skills.DEFENCE)} ${q.equipment[3].id} ${q.properties.attackStyle.style} ${q.properties.attackStyle.bonusType} ")
                .append("${n.skills.getLevel(Skills.DEFENCE)} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }} | ")
                .append(listOf(melee.calculateAccuracy(q), melee.calculateDefence(n, q), melee.calculateHit(q, n, 1.0), (melee.calculateHit(q, n, 1.1) * 1.1).toInt(),
                    melee.calculateAccuracy(n), range.calculateAccuracy(n), magic.calculateAccuracy(n), melee.calculateDefence(q, n), range.calculateDefence(q, n), magic.calculateDefence(q, n),
                    melee.calculateHit(n, q, 1.0), range.calculateHit(n, q, 1.0), magic.calculateHit(n, q, (n.properties.autocastSpell?.getMaximumImpact(n, q, BattleState(n, q)) ?: 0).toDouble())).joinToString(" ")).append('\n')
            n.skills.setLevel(Skills.DEFENCE, n.skills.getStaticLevel(Skills.DEFENCE))
        }
        for (s in 0 until 14) q.equipment.replace(worn[s], s)
        q.properties.attackStyle = style
        q.prayer.reset()
        hold("${file}_data.txt", out.toString())
    }

    /** The monsters of the fights the kernel ports next (TzTok-Jad and his healers; the five single bosses with their
     *  bodyguards and guardians), for their tables and rolls. */
    private val MONSTERS = listOf(2745, 2746, 6260, 6261, 6263, 6265, 6247, 6248, 6250, 6252, 6222, 6223, 6225, 6227, 6203, 6204, 6206, 6208, 1158, 1160, 1157)

    /** A monster as a world's spawn configures it (its levels, bonuses and attack style), in no world. */
    internal fun monster(id: Int): core.game.node.entity.npc.NPC = core.game.node.entity.npc.NPC.create(id, Duel.ANCHOR).also { it.initConfig(); it.configure() }

    /** A monster's npc_data.txt line: size, hitpoints, levels, bonuses, speed, attack style, combat style, a Fight Cave top hit,
     *  aggressive, poisonous, name. */
    internal fun npcData(n: core.game.node.entity.npc.NPC): String =
        "npc ${n.id} ${n.size()} ${n.skills.maximumLifepoints} ${S.joinToString(" ") { n.skills.getLevel(it).toString() }} ${(0 until 15).joinToString(" ") { n.properties.bonuses.getOrElse(it) { 0 }.toString() }} " +
            "${n.properties.attackSpeed} ${n.properties.attackStyle.style} ${n.properties.attackStyle.bonusType} ${n.properties.combatPulse.style.ordinal} ${content.area.tzhaar.TzhaarFightCaveNPC.maxHit(n.id)} " +
            "${if (n.isAggressive) 1 else 0} ${if (n.isPoisonous) 1 else 0} ${n.name.replace(' ', '_')}\n"

    /** The rolls between a player and a monster (npc_formulas.txt) and the monsters' table (npc_data.txt): each style's
     *  accuracy, defence and top hit either way, the player in the kits' gear at drawn levels. */
    private fun monsterFormulas(a: Player) {
        val rng = java.util.Random(103L)
        val pool = (kitItems() + GEAR + listOf(Items.VERACS_HELM_4753, Items.VERACS_PLATESKIRT_4759)).distinct().filter { Duel.slot(it) >= 0 }.groupBy { Duel.slot(it) }.toSortedMap()
        val melee = CombatStyle.MELEE.swingHandler; val range = CombatStyle.RANGE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
        val out = StringBuilder(); val data = StringBuilder()
        val all = MONSTERS.map { monster(it) }
        for (n in all) data.append(npcData(n))
        repeat(120) { k ->
            val n = all[k % all.size]
            a.prayer.reset(); a.equipment.clear()
            val levels = S.map { s ->
                val st = if (rng.nextInt(6) == 0) 1 else 40 + rng.nextInt(60)
                val dyn = if (s == Skills.HITPOINTS || s == Skills.PRAYER) st else (st + rng.nextInt(25) - 8).coerceAtLeast(0)
                a.skills.setStaticLevel(s, st); a.skills.setLevel(s, dyn); st to dyn
            }
            a.skills.setPrayerPoints(99.0)
            val worn = ArrayList<Pair<Int, Int>>()
            for ((slot, ids) in pool) if (rng.nextInt(4) > 0) worn.add(ids[rng.nextInt(ids.size)] to slot)
            val w = worn.firstOrNull { it.second == 3 }?.first
            if (w != null && Duel.def(w).getConfiguration(ItemConfigParser.TWO_HANDED, false) == true) worn.removeAll { it.second == 5 }
            for ((id, slot) in worn) a.equipment.replace(Item(id, if (slot == 13) 100 else 1), slot)
            for (pr in PRAYERS.filter { rng.nextInt(4) == 0 }) pr.toggle(a, true)
            a.properties.armourSet = null
            val rw = a.equipment[3]?.let { RangeWeapon.get(it.id) }
            val st = a.properties.attackStyle
            out.append("${n.id} | ${levels.joinToString(",") { "${it.first}/${it.second}" }} ${worn.joinToString(",") { it.first.toString() }.ifEmpty { "-" }} ${a.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }} | ${st.style} ${st.bonusType} | ")
                // the monster at the player: its accuracy by style, the player's defence against each, its top hits by the level formula
                .append(listOf(melee.calculateAccuracy(n), range.calculateAccuracy(n), magic.calculateAccuracy(n), melee.calculateDefence(a, n), range.calculateDefence(a, n), magic.calculateDefence(a, n),
                    melee.calculateHit(n, a, 1.0), range.calculateHit(n, a, 1.0),
                    // the player at the monster: its accuracy by style, the monster's defence against each, its top hits
                    melee.calculateAccuracy(a), range.calculateAccuracy(a), magic.calculateAccuracy(a), melee.calculateDefence(n, a), range.calculateDefence(n, a), magic.calculateDefence(n, a),
                    melee.calculateHit(a, n, 1.0), if (rw != null) range.calculateHit(a, n, 1.0) else 0).joinToString(" ")).append('\n')
        }
        hold("npc_formulas.txt", out.toString())
        if (regen) File(dir, "npc_data.txt").writeText(data.toString())
    }

    /** What Gear dresses the bots in, with what a fight turns it into (a Barrows piece's worn states) and what they carry. */
    private val GEAR: List<Int> = (listOf(1323, 1293, 1325, 1295, 1329, 1299, 1331, 1301, 1333, 1303, 1115, 1119, 1121, 1123, 1127, 1067, 1069, 1071, 1073, 1079, 1191, 1193, 1197, 1199, 1201,
        1153, 1157, 1159, 1161, 1163, 4121, 4123, 4127, 4129, 4131, 841, 849, 853, 861, 884, 886, 888, 890, 892, 1129, 1095, 1135, 1099, 2503, 2497, 3749, 1169, 2491, 10499, 2577, 1063,
        4151, 5698, 1215, 1305, 4587, 1434, 4153, 14484, 11694, 11696, 11698, 11700, 11235, 4734, 8850, content.item.Defenders.DRAGON, content.item.Defenders.AVERNIC, 11732, 6585, 1712,
        6570, 2412, 2413, 2414, 6568, 1052, 1019, 10828, 3751, 1149, 1059, 1725, 3140, 4087, 1187, 3105, 1731, 7460, 7461, 7462, 6735, 6737, 11724, 10551, 11726, 11212, 4740, 4736, 4738, 4732, 6733,
        1387, 1381, 1383, 579, 577, 1011, 1727, 1393, 1401, 4675, 4089, 4091, 4093, 4095, 4097, 6889, 4710, 4708, 4712, 4714, 6731, 556, 555, 557, 554, 562, 560, 565, 333, 379, 373, 385, 558, 561) + // mind and nature runes, the arms' strikes and binds
        (4716..4759).filter { content.item.BarrowsEquipment.isBarrowsItem(it) }).distinct()
    /** The top pieces only the wide gear draw (research/rl/kernel duel::gear) reaches: the spirit shields, Nex's gear, the dragon
     *  platebody, and the tier-90 drygores, off-hands, kiteshields and malevolent armour; in the item table, not
     *  in the bots' dress (GEAR, whose rolls scripted_formulas.txt holds). */
    private val DRAWS = listOf(13736, 13738, 13740, 13742, 13744, 14479, 16006, 16007, 16008, 16009, 16010, 16011, 16012, 16013, 16015) +
        (content.item.tier90.Tier90.RAPIER..content.item.tier90.Tier90.GREAVES)
    private val WORN: List<List<Int>> get() = content.item.EquipmentDegrader.setList.filter { set -> set.any { it in GEAR } }
    /** The bots' spells (Pvp.ANCIENT, Pvp.MODERN), best first as they try them. */
    private val BOT_SPELLS = listOf(SpellBookManager.SpellBook.ANCIENT to listOf(3, 7, 1, 5, 2, 6, 0, 4), SpellBookManager.SpellBook.MODERN to listOf(55, 48, 38, 27, 20, 14, 8, 4))
    /** The arms: the mage head's other standard spells (DuelMacro.CASTS), after the bots' sixteen in the kernel's
     *  table: earth and wind strike, bolt, blast, wave; bind, snare, entangle. */
    private val MACRO_SPELLS = SpellBookManager.SpellBook.MODERN to listOf(6, 1, 17, 10, 33, 24, 52, 45, 12, 30, 56)
    private val CAST_TABLE = BOT_SPELLS + MACRO_SPELLS

    internal fun itemLine(id: Int): String {
        val d = ItemDefinition.forId(id)
        val wi = WeaponInterface.getWeaponInterface(Item(id)).attackStyles[0]
        val rw = RangeWeapon.get(id); val am = Ammunition.get(id)
        val req = d.getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS, null) ?: emptyMap()
        return "item $id ${Duel.slot(id)} ${d.getConfiguration(ItemConfigParser.ATTACK_SPEED, 4)} ${if (d.getConfiguration(ItemConfigParser.TWO_HANDED, false) == true) 1 else 0} ${if (d.isStackable) 1 else 0} " +
            "${wi.style} ${wi.bonusType} ${rw?.ammunitionSlot ?: -1} ${rw?.weaponType?.ordinal ?: -1} ${if (rw?.isDropAmmo == true) 1 else 0} ${am?.poisonDamage ?: 0} ${am?.effect?.ordinal ?: -1} " +
            S.joinToString(" ") { (req[it] ?: 0).toString() } + " " + Duel.bonuses(id).joinToString(" ") + " " + d.name.replace(' ', '_')
    }

    /** The kernel's tables for the scripted kits, beside duel_data.txt: the items it has not, each one's weight and (a
     *  ranged weapon's) ammunition, the worn states, the bots' spells, the staves that stand in for runes. */
    private fun scriptedData(): String {
        val out = StringBuilder()
        val known = (kitItems() + listOf(Items.SHARK_385, Items.COOKED_KARAMBWAN_3144) + Duel.MIXED.flatMap { b -> b.potions.flatMap { it.first } + b.runes.map { it.first } }).toSet()
        val ids = (GEAR + DRAWS + WORN.flatten()).distinct().sorted()
        for (id in ids) if (id !in known) out.append(itemLine(id)).append('\n')
        for (id in (ids + known).distinct().sorted()) {
            val rw = RangeWeapon.get(id)
            out.append("more $id ${ItemDefinition.forId(id).getConfiguration(ItemConfigParser.WEIGHT, 0.0)} ${rw?.ammunition?.joinToString(",")?.ifEmpty { "-" } ?: "-"} ${WeaponInterface.getWeaponInterface(Item(id)).interfaceId} ${if (ItemDefinition.forId(id).getConfiguration(ItemConfigParser.HAS_SPECIAL, false)) 1 else 0} ${ItemDefinition.forId(id).maleWornModelId1}\n")
        }
        for (set in WORN) out.append("worn ${content.item.EquipmentDegrader.itemCharges[set[0]]} ${set.joinToString(" ")}\n")
        val a = Agents.get("ks0a")!!.player!!
        for ((book, list) in CAST_TABLE) for (k in list) { val s = book.getSpell(k) as CombatSpell
            out.append("cast ${if (book == SpellBookManager.SpellBook.ANCIENT) 1 else 0} $k ${s.level} ${s.type.ordinal} ${s.getMaximumImpact(a, a, BattleState(a, a))} ${s.castRunes.joinToString(",") { "${it.id}:${it.amount}" }} ${s.javaClass.simpleName} ${s.experience}\n") }
        for (m in core.game.node.entity.combat.spell.MagicStaff.values()) out.append("staff ${m.runeId} ${m.staves.joinToString(" ")}\n")
        return out.toString()
    }

    /** The rolls of the bots' kits: metal to Barrows (a set's effect on the roll), bows with their arrows, the six specials, each spell's top hit. */
    private fun scriptedFormulas(a: Player, b: Player) {
        val rng = java.util.Random(101L)
        val pool = GEAR.filter { Duel.slot(it) >= 0 }.groupBy { Duel.slot(it) }.toSortedMap()
        val sets = listOf(listOf(4716, 4718, 4720, 4722), listOf(4753, 4755, 4757, 4759), listOf(4745, 4747, 4749, 4751), listOf(4724, 4726, 4728, 4730), listOf(4732, 4734, 4736, 4738), listOf(4708, 4710, 4712, 4714))
        val out = StringBuilder()
        val melee = CombatStyle.MELEE.swingHandler; val range = CombatStyle.RANGE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
        fun dress(q: Player): String {
            q.prayer.reset(); q.equipment.clear()
            val levels = S.map { s ->
                val st = if (rng.nextInt(6) == 0) 1 else 20 + rng.nextInt(80)
                val dyn = if (s == Skills.PRAYER) st else (st + rng.nextInt(25) - 8).coerceAtLeast(0)
                q.skills.setStaticLevel(s, st)
                if (s == Skills.HITPOINTS) q.skills.lifepoints = maxOf(1, minOf(st, dyn - 8)) else q.skills.setLevel(s, dyn)
                st to (if (s == Skills.HITPOINTS) q.skills.lifepoints else dyn)
            }
            q.skills.setPrayerPoints(99.0)
            val worn = ArrayList<Pair<Int, Int>>()
            for ((slot, ids) in pool) if (rng.nextInt(4) > 0) worn.add(ids[rng.nextInt(ids.size)] to slot)
            if (rng.nextInt(3) == 0) for (id in sets[rng.nextInt(sets.size)]) { worn.removeAll { it.second == Duel.slot(id) }; worn.add(id to Duel.slot(id)) }
            val w = worn.firstOrNull { it.second == 3 }?.first
            if (w != null && Duel.def(w).getConfiguration(ItemConfigParser.TWO_HANDED, false) == true) worn.removeAll { it.second == 5 }
            for ((id, slot) in worn) q.equipment.replace(Item(id, if (slot == 13) 100 else 1), slot)
            val on = PRAYERS.filter { rng.nextInt(4) == 0 }
            for (pr in on) pr.toggle(q, true)
            return "${levels.joinToString(",") { "${it.first}/${it.second}" }} ${worn.joinToString(",") { it.first.toString() }.ifEmpty { "-" }} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }}"
        }
        repeat(160) {
            val sa = dress(a); val sb = dress(b)
            val st = a.properties.attackStyle
            val rw = a.equipment[3]?.let { RangeWeapon.get(it.id) }
            a.properties.armourSet = melee.getArmourSet(a)
            val m = listOf(melee.calculateAccuracy(a), melee.calculateDefence(b, a), melee.calculateHit(a, b, 1.0), melee.calculateHit(a, b, 1.25), (melee.calculateHit(a, b, 1.1) * 1.1).toInt(), melee.calculateHit(a, b, 1.1))
            a.properties.armourSet = range.getArmourSet(a)
            val snap = range.getSpecial(861)!!
            val r = listOf(range.calculateAccuracy(a), range.calculateDefence(b, a)) + (if (rw != null) listOf(range.calculateHit(a, b, 1.0), range.calculateHit(a, b, 1.3), range.calculateHit(a, b, 1.5), snap.calculateHit(a, b, 1.0)) else listOf(0, 0, 0, 0))
            a.properties.armourSet = null
            val spells = CAST_TABLE.flatMap { (book, list) -> list.map { k -> (book.getSpell(k) as CombatSpell).let { magic.calculateHit(a, b, it.getMaximumImpact(a, b, BattleState(a, b)).toDouble()) } } }
            out.append("$sa | $sb | ${st.style} ${st.bonusType} ${a.properties.attackSpeed} | ").append((m + r + listOf(magic.calculateAccuracy(a), magic.calculateDefence(b, a)) + spells).joinToString(" ")).append('\n')
        }
        hold("scripted_formulas.txt", out.toString())
        if (regen) File(dir, "scripted_data.txt").writeText(scriptedData())
    }

    // ---- the table of rolls ----

    private val WEAPONS = listOf(Items.ABYSSAL_WHIP_4151, Items.DRAGON_DAGGERP_PLUS_PLUS_5698, Items.ARMADYL_GODSWORD_11694, Items.DRAGON_CLAWS_14484, Items.GRANITE_MAUL_4153,
        Items.DRAGON_SCIMITAR_4587, Items.ANCIENT_STAFF_4675, Items.RUNE_CROSSBOW_9185)
    private val PRAYERS = listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.INCREDIBLE_REFLEXES, PrayerType.PIETY, PrayerType.EAGLE_EYE, PrayerType.MYSTIC_MIGHT,
        PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC, PrayerType.SMITE, PrayerType.STEEL_SKIN)
    private fun kitItems(): List<Int> = (Duel.MIXED.flatMap { b -> b.sets.flatten() + b.items + listOfNotNull(b.ammo?.first) } + Duel.TIER_DOWN.values).distinct().sorted()

    /** One side of a case, set straight on the player: levels, what it wears, its prayers. */
    private fun dress(q: Player, rng: java.util.Random, pool: Map<Int, List<Int>>): String {
        q.prayer.reset(); q.equipment.clear()
        val levels = S.map { s ->
            val st = if (rng.nextInt(6) == 0) 1 else 40 + rng.nextInt(60)
            val dyn = if (s == Skills.HITPOINTS || s == Skills.PRAYER) st else (st + rng.nextInt(25) - 8).coerceAtLeast(0)
            q.skills.setStaticLevel(s, st); q.skills.setLevel(s, dyn); st to dyn
        }
        q.skills.setPrayerPoints(99.0)
        val worn = ArrayList<Int>()
        val w = WEAPONS[rng.nextInt(WEAPONS.size)]
        for ((slot, ids) in pool) {
            if (slot == 3) continue
            if (slot == 5 && Duel.def(w).getConfiguration(ItemConfigParser.TWO_HANDED, false) == true) continue
            if (rng.nextInt(4) > 0) worn.add(ids[rng.nextInt(ids.size)])
        }
        for (id in worn) q.equipment.replace(Item(id, if (Duel.slot(id) == 13) 100 else 1), Duel.slot(id))
        q.equipment.replace(Item(w), 3); worn.add(w)
        val on = PRAYERS.filter { rng.nextInt(4) == 0 }
        for (pr in on) pr.toggle(q, true) // the book's own conflicts
        return "${levels.joinToString(",") { "${it.first}/${it.second}" }} ${worn.joinToString(",")} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }}"
    }

    private fun formulas(a: Player, b: Player) {
        val rng = java.util.Random(99L)
        val pool = kitItems().groupBy { Duel.slot(it) }.toSortedMap()
        val out = StringBuilder()
        repeat(160) {
            val sa = dress(a, rng, pool); val sb = dress(b, rng, pool)
            out.append(rolls(a, b, sa, sb))
        }
        hold("formulas.txt", out.toString())
        if (regen) File(dir, "duel_data.txt").writeText(data())
    }

    /** A formulas line: [a]'s rolls against [b] as each is dressed ([sa], [sb]: levels, what it wears, its prayers). */
    internal fun rolls(a: Player, b: Player, sa: String, sb: String): String {
        val melee = CombatStyle.MELEE.swingHandler; val range = CombatStyle.RANGE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
        val st = a.properties.attackStyle
        val isRanged = RangeWeapon.get(a.equipment[3].id) != null
        range.flags.add(SwingHandlerFlag.IGNORE_STAT_REDUCTION) // a diamond bolt's piercing shot
        val pierce = if (isRanged) (range.calculateHit(a, b, 1.0) * 1.15).toInt() else 0
        range.flags.remove(SwingHandlerFlag.IGNORE_STAT_REDUCTION)
        val spells = Duel.SPELLS.map { k -> (SpellBookManager.SpellBook.ANCIENT.getSpell(k) as CombatSpell).let { magic.calculateHit(a, b, it.getMaximumImpact(a, b, BattleState(a, b)).toDouble()) } }
        return "$sa | $sb | ${st.style} ${st.bonusType} ${a.properties.attackSpeed} | " +
            listOf(melee.calculateAccuracy(a), melee.calculateDefence(b, a), melee.calculateHit(a, b, 1.0), melee.calculateHit(a, b, 1.15), (melee.calculateHit(a, b, 1.1) * 1.25).toInt(),
                range.calculateAccuracy(a), range.calculateDefence(b, a), if (isRanged) range.calculateHit(a, b, 1.0) else 0, if (isRanged) pierce else 0,
                magic.calculateAccuracy(a), magic.calculateDefence(b, a)).joinToString(" ") + " " + spells.joinToString(" ") + "\n"
    }

    // ---- the PvP kits (Duel.MORE) ----

    /** [q] as kit [b] stands in loadout [set] (put on over the kit's first set, a two-handed weapon taking the shield
     *  off) with its ammunition and [prayers] (those its levels reach), at the kit's levels. */
    internal fun dressKit(q: Player, b: Duel.Build, set: List<Int>, prayers: List<PrayerType>): String {
        q.prayer.reset(); q.equipment.clear()
        val levels = S.map { s -> b.stats.entries.first { it.key.equals(Skills.SKILL_NAME[s], true) }.value }
        for ((k, s) in S.withIndex()) { q.skills.setStaticLevel(s, levels[k]); q.skills.setLevel(s, levels[k]) }
        q.skills.lifepoints = levels[3]
        q.skills.setPrayerPoints(99.0)
        val w = java.util.TreeMap<Int, Int>()
        for (id in b.sets[0] + set) {
            val sl = Duel.slot(id); if (sl < 0) continue
            w[sl] = id
            if (sl == 3 && Duel.def(id).getConfiguration(ItemConfigParser.TWO_HANDED, false) == true) w.remove(5)
        }
        b.ammo?.let { w[13] = it.first }
        for ((sl, id) in w) q.equipment.replace(Item(id, if (sl == 13) 100 else 1), sl)
        for (pr in prayers) if (levels[5] >= pr.level && levels[1] >= pr.defenceReq) pr.toggle(q, true)
        return "${levels.joinToString(",") { "$it/$it" }} ${w.values.joinToString(",")} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }}"
    }

    /** Each new kit's rolls in each loadout its macro heads put on (attack 1-3, the melee specials it carries), with that
     *  attack's prayers, against the next kit in its first set. */
    internal fun kitFormulas(a: Player, b: Player) {
        val out = StringBuilder()
        for ((j, k) in Duel.MORE.withIndex()) {
            val o = Duel.MORE[(j + 1) % Duel.MORE.size]
            val carried = (k.sets.flatten() + k.items).toSet()
            for (attack in 1..3) for (m in 1..5) {
                if (attack != 3 && m > 1) continue
                if (m > 1 && DuelMacro.SPECS[m - 2] !in carried) continue
                val set = DuelMacro.loadout(k, attack, m) ?: continue
                val sa = dressKit(a, k, set, DuelMacro.prayers(k, attack))
                val sb = dressKit(b, o, emptyList(), emptyList())
                out.append(rolls(a, b, sa, sb))
            }
        }
        hold("kits_formulas.txt", out.toString())
        if (regen) File(dir, "kits_data.txt").writeText(kitsData())
    }

    /** The kernel's table of the new kits' items: each one's item line, then its weight, ammunition and interface. */
    private fun kitsData(): String {
        val ids = Duel.MORE.flatMap { b -> b.sets.flatten() + b.items + listOfNotNull(b.ammo?.first, b.food) + b.runes.map { it.first } }.distinct().sorted()
        val out = StringBuilder()
        for (id in ids) out.append(itemLine(id)).append('\n')
        for (id in ids) { val rw = RangeWeapon.get(id)
            out.append("more $id ${ItemDefinition.forId(id).getConfiguration(ItemConfigParser.WEIGHT, 0.0)} ${rw?.ammunition?.joinToString(",")?.ifEmpty { "-" } ?: "-"} ${WeaponInterface.getWeaponInterface(Item(id)).interfaceId}\n") }
        return out.toString()
    }

    /** The kernel's tables from the cache and the engine's own enums: items, prayers, spells, and the fight zone's ground. */
    private fun data(): String {
        val out = StringBuilder()
        val ids = (kitItems() + listOf(Items.SHARK_385, Items.COOKED_KARAMBWAN_3144) + Duel.MIXED.flatMap { b -> b.potions.flatMap { it.first } + b.runes.map { it.first } }).distinct().sorted()
        for (id in ids) {
            val d = ItemDefinition.forId(id)
            val wi = WeaponInterface.getWeaponInterface(Item(id)).attackStyles[0]
            val rw = RangeWeapon.get(id); val am = Ammunition.get(id)
            val req = d.getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS, null) ?: emptyMap()
            out.append("item $id ${Duel.slot(id)} ${d.getConfiguration(ItemConfigParser.ATTACK_SPEED, 4)} ${if (d.getConfiguration(ItemConfigParser.TWO_HANDED, false) == true) 1 else 0} ${if (d.isStackable) 1 else 0} ")
                .append("${wi.style} ${wi.bonusType} ${rw?.ammunitionSlot ?: -1} ${rw?.weaponType?.ordinal ?: -1} ${if (rw?.isDropAmmo == true) 1 else 0} ${am?.poisonDamage ?: 0} ${am?.effect?.ordinal ?: -1} ")
                .append(S.joinToString(" ") { (req[it] ?: 0).toString() }).append(' ').append(Duel.bonuses(id).joinToString(" ")).append(' ').append(d.name.replace(' ', '_')).append('\n')
        }
        // a prayer with no restriction (the curses) as -1, the kernel's "none" as for the second
        for (pr in PrayerType.values()) out.append("prayer ${pr.ordinal} ${pr.level} ${pr.drain} ${pr.defenceReq} ${pr.restriction?.ordinal ?: -1} ${pr.secondRestriction?.ordinal ?: -1} ")
            .append(pr.bonuses.joinToString(" ") { "${it.skillId}:${it.bonus}" }.ifEmpty { "-" }).append(' ').append(pr.name).append('\n')
        for (k in Duel.SPELLS) { val s = SpellBookManager.SpellBook.ANCIENT.getSpell(k) as CombatSpell
            out.append("spell $k ${s.level} ${s.type.ordinal} ${s.castRunes.joinToString(",") { "${it.id}:${it.amount}" }}\n") }
        // the ground a duel walks and shoots over: the duel play area's four regions (server/data/academy/play-areas.json), each
        // run of flagged tiles up a column as x, its first and last y (from the fight zone's middle), its clip flag and its projectile flag
        for (x in 3392..3519) {
            var y = 3072
            while (y <= 3199) {
                val c = RegionManager.getClippingFlag(0, x, y); val pf = RegionManager.getProjectileFlag(0, x, y)
                var end = y
                while (end < 3199 && RegionManager.getClippingFlag(0, x, end + 1) == c && RegionManager.getProjectileFlag(0, x, end + 1) == pf) end++
                if (c != 0 || pf != 0) out.append("clip ${x - Duel.ANCHOR.x} ${y - Duel.ANCHOR.y} ${end - Duel.ANCHOR.y} ${Integer.toHexString(c)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        return out.toString()
    }
}
