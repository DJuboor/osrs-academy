package core.rl

import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.io.File

/**
 * KernelGoldenTest's forced-roll fights for the God Wars generals past Graardor (boss_zilyana, boss_kreearra, boss_kril:
 * platform.rl.Boss's boss_gwd space, research/rl/kernel/src/gwd.rs), in a class of their own: each general's chambers are play-area
 * copies, which would move where the other golden fights' copies (Jad's cave) land in one world. The same files and
 * switches as KernelGoldenTest's (-Dkernel.regen, -Dkernel.golden), its helpers.
 */
@Suppress("UNCHECKED_CAST")
class KernelGwdGoldenTest {
    companion object {
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private val dir = File(System.getProperty("kernel.golden") ?: "src/test/kernel-golden")
        private val regen = System.getProperty("kernel.regen") != null
    }

    /** KernelGoldenTest's helpers (its companion's setup with them). */
    private val gt = KernelGoldenTest()


    /** The God Wars space's columns, by entry. */
    private val GWD_COLS: Map<String, List<String>> by lazy { (platform.rl.Boss.GWD_LAYOUT.contract()["observation"] as List<Map<String, Any?>>).associate { it["name"] as String to it["columns"] as List<String> } }
    /** Each general's players as Graardor's: the plan's share of heads drawn instead and its way ("guards": each bodyguard first). */
    private val GWD_NOISE = listOf(0.0, 0.1, 0.3, 1.0, 0.0, 0.2, 0.0)
    private val GWD_PLAN = listOf("", "", "", "", "guards", "moves", "bare")
    private val GWD_STEPS = 700

    /** A general's act: GwdTest's baseline (the overhead the general's main threat asks, Kree'arra's missiles, the others'
     *  melee; the kit's boost; the special on the target while it is open, else the main set; a shark under 55% hitpoints
     *  and a karambwan with it under 35%, a brew under 35% with no food, a prayer potion under 25 prayer, the antipoison
     *  when poisoned, a restore when drained, the boosting potions while they raise something), [plan] "guards": each
     *  bodyguard first, the boss last; "moves": a move now and then; "bare": no prayer, food or potion; each head now and
     *  then a legal draw instead, at [noise]. */
    private fun gwdAct(g: platform.rl.Boss.General, r: Map<String, Any?>, rng: java.util.Random, noise: Double, plan: String, k: Int): List<Int> {
        val obs = r["obs"] as Map<String, List<Double>>; val m = r["mask"] as Map<String, List<Int>>
        fun s(c: String) = obs["self"]!![GWD_COLS["self"]!!.indexOf(c)]
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        val a = HashMap<String, Int>()
        if (plan != "bare") {
            val overhead = if (g === platform.rl.Boss.KREEARRA) 2 else 3
            if (s(listOf("", "protect_magic", "protect_missiles", "protect_melee")[overhead]) == 0.0 && ok("prayer", overhead)) a["prayer"] = overhead
            if (s("boost_on") == 0.0 && ok("boost", 1)) a["boost"] = 1
            val hp = s("hitpoints") / s("max_hitpoints")
            if (hp < 0.55 && ok("food", 1)) a["food"] = if (hp < 0.35 && ok("food", 3)) 3 else 1
            a["potion"] = listOf(4 to (s("prayer") * 99 < 25), 5 to (hp < 0.35 && !ok("food", 1)), 8 to (s("poisoned") == 1.0),
                6 to (s("attack_boost") < 0 || s("strength_boost") < 0 || s("ranged_boost") < 0), 1 to true, 2 to true, 3 to true, 7 to true)
                .firstOrNull { (i, w) -> w && ok("potion", i) }?.first ?: 0
        }
        val target = if (plan == "guards") listOf(2, 3, 4, 1).firstOrNull { ok("target", it) } ?: 0 else 1
        if (target > 0 && ok("target", target)) { a["attack"] = if (ok("attack", 2)) 2 else 1; a["target"] = target }
        if (plan == "moves" && k % 13 == 5) (1 + (k / 13) % 4).let { mv -> if (ok("move", mv)) a["move"] = mv }
        return platform.rl.Boss.GWD_LAYOUT.heads.keys.map { h ->
            val open = m[h]!!.withIndex().filter { it.value == 1 }.map { it.index }
            if (rng.nextDouble() < noise) (if (rng.nextInt(2) == 0) 0 else open[rng.nextInt(open.size)]) else a[h] ?: 0
        }
    }

    @Test fun theZilyanaFightsTicksAreTheGoldenFiles() = generalFights(platform.rl.Boss.ZILYANA, 20261201L)
    @Test fun theKreearraFightsTicksAreTheGoldenFiles() = generalFights(platform.rl.Boss.KREEARRA, 20261202L)
    @Test fun theKrilFightsTicksAreTheGoldenFiles() = generalFights(platform.rl.Boss.KRIL, 20261203L)

    /** Forced-roll fights with general [g] (<key>.txt), as Graardor's: each player its own copy of the chamber and
     *  generators (Rolls.pair, Rolls.area), each step's state; the chamber's ground, the kit's items and its rolls against
     *  the boss and bodyguards (<key>_data.txt). */
    private fun generalFights(g: platform.rl.Boss.General, rolls: Long) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        content.area.trollheim.GodwarsBossNPC().newInstance(null); content.area.trollheim.GodWarsMinionNPC().newInstance(null)
        core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance()) // the God Wars Dungeon is multi-combat
        if (core.game.system.timer.TimerRegistry.getTimerInstance("poison:immunity") == null) core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.PoisonImmunity()) // the antipoison's
        platform.rl.Lean.forced = true; platform.rl.PlayArea.forced = listOf(g.area)
        val names = GWD_NOISE.indices.map { "k${g.key.take(3)}$it" }
        try { LockstepTest.lockstep {
            repeat(200) { if (!core.game.world.repository.Repository.players.isEmpty()) platform.rl.Lockstep.step(1) }
            var rs = gt.tool("env_reset", "players" to names, "task" to g.task, "seed" to 7L)["agents"] as List<Map<String, Any?>>
            try {
                val out = StringBuilder(); val dbg = StringBuilder(); val full = StringBuilder()
                val rngs = names.indices.map { java.util.Random(4545L + it) }
                val episode = IntArray(names.size)
                out.append("${g.key} players ${names.size} steps $GWD_STEPS rolls $rolls noise ${GWD_NOISE.joinToString(",")} plans ${GWD_PLAN.joinToString(",") { it.ifEmpty { "-" } }}\n")
                fun install(i: Int) = platform.rl.Lockstep.onGame {
                    val q = gt.p(names[i]); val f = gt.bossFight(names[i])!!
                    val seed = rolls + 1000L * i + episode[i]++
                    platform.rl.Rolls.pair(q, q, seed, 0); platform.rl.Rolls.area(f.chamber.getRegionIds(), q)
                    out.append("R $i $seed ${platform.rl.Rolls.counters(q).joinToString(" ")}\n")
                }.get()
                fun emit(acts: List<List<Int>?>) = platform.rl.Lockstep.onGame { for ((i, n) in names.withIndex()) {
                    val q = gt.p(n); val r = rs[i]; val f = gt.bossFight(n)!!; val sw = f.chamber.southWestX; val sy = f.chamber.southWestY
                    val info = r["info"] as? Map<String, Any?> ?: emptyMap()
                    val npcs = f.npcs.joinToString(";") { it?.let { x -> "${x.id}:${x.skills.lifepoints}:${x.location.x - sw}:${x.location.y - sy}:${if (x.isActive && !core.game.node.entity.combat.DeathTask.isDead(x) && x.respawnTick <= core.game.world.GameWorld.ticks) 1 else 0}" } ?: "-" }
                    out.append(listOf("G", i, acts[i]?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false, info["dealt"] ?: 0, info["taken"] ?: 0,
                        info["success"] ?: false, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.location.x - sw, q.location.y - sy, npcs,
                        gt.hash((r["obs"] as Map<String, List<Double>>).values.flatten() + (r["privileged"] as List<Double>)), (r["mask"] as Map<String, List<Int>>).values.flatten().joinToString("")).joinToString(" ")).append('\n')
                    full.append((r["obs"] as Map<String, List<Double>>).values.flatten().plus(r["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n')
                    val t = core.game.world.GameWorld.ticks
                    val poison = q.timers.getTimer("poison") as? core.game.system.timer.impl.Poison
                    val immune = q.timers.getTimer("poison:immunity") as? core.game.system.timer.impl.PoisonImmunity
                    dbg.append("$i t$t ${gt.more(q)} q${q.walkingQueue.queue.joinToString(";") { "${it.x - sw},${it.y - sy}" }} ps${poison?.let { "${it.severity}/${it.nextExecution - t}" } ?: "-"} pi${immune?.ticksRemaining ?: "-"} ")
                        .append("did:${info["did"].toString().replace(' ', '_')} by:${(info["taken_by"] as? Map<String, List<Int>>)?.entries?.joinToString(",") { "${it.key}=${it.value.joinToString("/")}" } ?: "-"} |")
                    for (npc in gt.chamberNpcs(f)) { val np = npc.properties.combatPulse
                        dbg.append(" ${npc.id}#${npc.index}@${npc.location.x - sw},${npc.location.y - sy} hp${npc.skills.lifepoints} d${npc.skills.getLevel(Skills.DEFENCE)} v${np.getVictim()?.let { v -> if (v === q) "me" else v.name } ?: "-"} at${if (np.isAttacking) 1 else 0} run${if (np.isRunning) 1 else 0} na${np.getNextAttack() - t} ")
                            .append("rs${npc.respawnTick - t} nw${npc.nextWalk - t} wr${npc.walkRadius} ic${if (np.isInCombat) 1 else 0} w${if (npc.isWalks) 1 else 0} ag${if (npc.isAggressive) 1 else 0} q${npc.walkingQueue.queue.joinToString(";") { "${it.x - sw},${it.y - sy}" }} sw${npc.getAttribute<platform.rl.Boss.Swing?>("rl:boss-swing", null)?.let { s -> "${s.tick - t}/${s.style}/${s.lands - t}/${s.damage}" } ?: "-"}") }
                    dbg.append(" pv${q.properties.combatPulse.getVictim()?.name ?: "-"} gr${platform.rl.Rolls.of(q)?.r?.s} gm${platform.rl.Rolls.of(q)?.m?.s}\n")
                } }.get()
                var done = BooleanArray(names.size) { true }
                repeat(GWD_STEPS + 1) { k ->
                    for (i in names.indices) if (done[i]) install(i)
                    val acts = names.indices.map { i -> if (done[i]) null else gwdAct(g, rs[i], rngs[i], GWD_NOISE[i], GWD_PLAN[i], k) }
                    rs = gt.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    emit(acts)
                    done = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                }
                if (regen) { dir.mkdirs(); File(dir, "${g.key}_dbg.txt").writeText(dbg.toString()); File(dir, "${g.key}_full.txt").writeText(full.toString()) } // what a line leaves out (not committed)
                gt.hold("${g.key}.txt", out.toString())
                platform.rl.Lockstep.onGame { generalData(g, gt.p(names[0]), gt.bossFight(names[0])!!) }.get()
            } finally { platform.rl.Rolls.clearAreas(); gt.tool("env_logout", "players" to names) } // a failure here must not leave players for the next test
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** <key>_data.txt: [g]'s chamber's ground (from its south-west corner), the kit's items, and the kit's rolls at the boss
     *  and each bodyguard and theirs at the player at drawn levels, prayers, weapons, styles and drains: the main attack's
     *  accuracy, the NPC's defence against it and the top hits (melee: the whip's or godsword's and Warstrike's; ranged:
     *  the crossbow's or dark bow's, a diamond bolt's pierce, Descent of Darkness's with dragon arrows), each style's
     *  accuracy of the NPC, the player's defence against each and the NPC's top hit in each. */
    private fun generalData(g: platform.rl.Boss.General, q: Player, f: platform.rl.Boss.Fight) {
        val out = StringBuilder()
        val b = f.chamber; val z = g.start.z
        for (x in -48 until 48) {
            var y = -40
            while (y < 56) {
                val cf = RegionManager.getClippingFlag(z, b.southWestX + x, b.southWestY + y); val pf = RegionManager.getProjectileFlag(z, b.southWestX + x, b.southWestY + y)
                var end = y
                while (end < 55 && RegionManager.getClippingFlag(z, b.southWestX + x, b.southWestY + end + 1) == cf && RegionManager.getProjectileFlag(z, b.southWestX + x, b.southWestY + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("chamber $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        val kit = g.kit
        val ids = ((0 until 14).mapNotNull { q.equipment[it]?.id } + (0 until 28).mapNotNull { q.inventory[it]?.id } + kit.worn + kit.main + kit.special + listOf(229)).distinct().sorted()
        for (id in ids) out.append(gt.itemLine(id)).append('\n')
        val rng = java.util.Random(109L)
        val melee = CombatStyle.MELEE.swingHandler; val range = CombatStyle.RANGE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
        val npcs = g.all.map { gt.monster(it) }
        val worn = (0 until 14).map { q.equipment[it] }
        val style = q.properties.attackStyle
        repeat(48) { k ->
            val n = npcs[k % 4]
            q.prayer.reset()
            val special = rng.nextInt(3) == 0
            if (kit.ranged) {
                q.skills.setLevel(Skills.RANGE, 99 + rng.nextInt(14)); q.skills.setLevel(Skills.DEFENCE, 80 + rng.nextInt(40))
                for (pr in listOf(PrayerType.EAGLE_EYE, PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)) if (rng.nextInt(2) == 0) pr.toggle(q, true)
                if (special) { q.equipment.replace(Item(Items.DARK_BOW_11235), 3); q.equipment.replace(null, 5); q.equipment.replace(Item(Items.DRAGON_ARROW_11212, 60), 13) }
                else { q.equipment.replace(Item(Items.RUNE_CROSSBOW_9185), 3); q.equipment.replace(Item(Items.DRAGONFIRE_SHIELD_11283), 5); q.equipment.replace(Item(Items.DIAMOND_BOLTS_E_9243, 300), 13) }
            } else {
                for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) q.skills.setLevel(s, 80 + rng.nextInt(40))
                for (pr in listOf(PrayerType.PIETY, PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)) if (rng.nextInt(2) == 0) pr.toggle(q, true)
                if (special) { q.equipment.replace(Item(11696), 3); q.equipment.replace(null, 5) } else { q.equipment.replace(Item(4151), 3); q.equipment.replace(Item(8850), 5) }
            }
            q.properties.attackStyle = WeaponInterface.getWeaponInterface(q.equipment[3]).attackStyles[rng.nextInt(if (special && !kit.ranged) 4 else 3)]
            n.skills.setLevel(Skills.DEFENCE, if (rng.nextInt(3) == 0) rng.nextInt(n.skills.getStaticLevel(Skills.DEFENCE) + 1) else n.skills.getStaticLevel(Skills.DEFENCE))
            q.properties.armourSet = null
            val mine = if (kit.ranged) listOf(range.calculateAccuracy(q), range.calculateDefence(n, q), range.calculateHit(q, n, 1.0), (range.calculateHit(q, n, 1.0) * 1.15).toInt(), range.calculateHit(q, n, 1.5))
                else listOf(melee.calculateAccuracy(q), melee.calculateDefence(n, q), melee.calculateHit(q, n, 1.0), (melee.calculateHit(q, n, 1.1) * 1.1).toInt(), 0)
            out.append("F ${n.id} ${q.skills.getLevel(Skills.ATTACK)} ${q.skills.getLevel(Skills.STRENGTH)} ${q.skills.getLevel(Skills.DEFENCE)} ${q.skills.getLevel(Skills.RANGE)} ${q.equipment[3].id} ${q.properties.attackStyle.style} ${q.properties.attackStyle.bonusType} ")
                .append("${n.skills.getLevel(Skills.DEFENCE)} ${q.prayer.active.joinToString(",") { it.ordinal.toString() }.ifEmpty { "-" }} | ")
                .append((mine + listOf(melee.calculateAccuracy(n), range.calculateAccuracy(n), magic.calculateAccuracy(n), melee.calculateDefence(q, n), range.calculateDefence(q, n), magic.calculateDefence(q, n),
                    melee.calculateHit(n, q, 1.0), range.calculateHit(n, q, 1.0), magic.calculateHit(n, q, 1.0))).joinToString(" ")).append('\n')
            n.skills.setLevel(Skills.DEFENCE, n.skills.getStaticLevel(Skills.DEFENCE))
        }
        // each NPC's death sequence in ticks (DeathTask: its death animation's length, 6 past 1-30)
        for (n in npcs) out.append("death ${n.id} ${n.properties.deathAnimation.duration.let { if (it < 1 || it > 30) 6 else it }}\n")
        for (s in 0 until 14) q.equipment.replace(worn[s], s)
        q.properties.attackStyle = style
        q.prayer.reset()
        gt.hold("${g.key}_data.txt", out.toString())
    }
}
