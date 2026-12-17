package core.rl

import core.cache.def.impl.ItemDefinition
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The engine's side of the kernel's seat episodes (research/rl/kernel/src/seat.rs): boss_seat's trips and boss_seat_hour's hours
 * at General Graardor, and the trips of each general the kernel's seat draws, on forced rolls, held against
 * server/src/test/kernel-golden/seat.txt, seat_<general>.txt and seat_data.txt as
 * KernelGoldenTest holds the fights (its helpers, its regen and golden folder). Its own class, so its own JVM on the
 * host's test runs: the play-area copies and logins it makes would shift the lines KernelGoldenTest's other fights record.
 */
@Suppress("UNCHECKED_CAST")
class KernelEpisodeGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: the agent layer, the listeners and handlers the fights reach
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** Each run's steps and rolls. */
        private const val SEAT_STEPS = 1500
        private const val SEAT_ROLLS = 20261201L
        /** The safespot check's tiles, from the chamber's corner: where a chase from about the boss's spawn sticks short of
         *  its reach and the player's ranged shot reaches it (research/rl/kernel/tests/safespot.rs finds them): the Chaos Elemental
         *  sticks at (66, 11) north of a rock, its shot from there clipped where the player's is not; Dagannoth Rex at (33-34,
         *  15-16), a rock between him and the player. */
        val SPOTS = mapOf("chaos" to (66 to 6), "dks" to (33 to 20))
    }

    private val g = KernelGoldenTest()


    /** A seat act: [bossAct]'s plan in the seat's heads (its target 1-4 the boss and sergeants, its potions the kit's six),
     *  [plan] "leave": the leave head once the boss is down (a trip's teleport, an hour's way back to the bank), and on
     *  every 40th step a dropped vial where one is carried. */
    internal fun seatAct(r: Map<String, Any?>, rng: java.util.Random, noise: Double, plan: String, k: Int, space: String, tiles: Boolean = false, general: String = "",
                        switch: Boolean = false): List<Int> {
        val obs = r["obs"] as Map<String, List<Double>>; val m = r["mask"] as Map<String, List<Int>>
        val cols = (platform.rl.Boss.layout(space).contract()["observation"] as List<Map<String, Any?>>).associate { it["name"] as String to it["columns"] as List<String> }
        fun s(c: String) = obs["self"]!![cols["self"]!!.indexOf(c)]
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        val a = HashMap<String, Int>()
        if (plan != "bare") {
            if (s("protect_melee") == 0.0 && ok("prayer", 3)) a["prayer"] = 3
            if (s("boost_on") == 0.0 && ok("boost", 1)) a["boost"] = 1
            val hp = s("hitpoints") / s("max_hitpoints")
            if (hp < 0.55 && ok("food", 1)) a["food"] = if (hp < 0.35 && ok("food", 3)) 3 else 1
            a["potion"] = listOf(4 to (s("prayer") * 99 < 25), 5 to (hp < 0.35 && !ok("food", 1)), 6 to (s("attack_boost") < 0 || s("strength_boost") < 0),
                1 to true, 2 to true, 3 to true).firstOrNull { (i, w) -> w && ok("potion", i) }?.first ?: 0
        }
        if (ok("target", 1)) { a["attack"] = if (ok("attack", 2)) 2 else 1; a["target"] = 1 }
        else listOf(2, 3, 4).firstOrNull { ok("target", it) }?.let { a["attack"] = 1; a["target"] = it }
        if (plan == "leave" && obs["npcs"]!![0] == 0.0 && ok("leave", 1)) a["leave"] = 1
        if (k % 40 == 39 && ok("inventory", 1)) a["inventory"] = 1
        // "fam" uses the trip's familiar: its heal below three quarters of the hitpoints (a steel titan's Steel of Legends
        // and a war tortoise's Testudo whenever open), a withdrawal every fifth step, the spare pouch once it is gone
        if (plan == "fam") { val hp = s("hitpoints") / s("max_hitpoints")
            val eager = listOf("with_titan", "with_tortoise").any { obs["familiar"]!![cols["familiar"]!!.indexOf(it)] == 1.0 }
            if (ok("familiar", 1) && (hp < 0.75 || eager)) a["familiar"] = 1 else if (ok("familiar", 2)) a["familiar"] = 2
            else (3..6).firstOrNull { ok("familiar", it) && k % 5 == 2 }?.let { a["familiar"] = it } }
        // the safespot check (KernelSafespotGoldenTest): "spot" walks to its boss's safespot and holds it by the terrain
        // view; "base" is the same plan without it, the tile head open and never used. At the Kings both take Rex first.
        if ((plan == "spot" || plan == "base") && general == "dks" && ok("target", 3)) { a["attack"] = 1; a["target"] = 3 }
        if (plan == "spot") spotStep(obs, m, cols, general)?.let { a.remove("attack"); a.remove("target"); a["tile"] = it }
        if (plan == "stack" && general == "dks") stackAct(obs, m, cols, a)
        // a run that asks for the tile head steps a tile now and then; one that does not leaves the head out (its
        // actions and draws as they were before it)
        if (tiles && plan != "spot" && plan != "base" && plan != "stack" && k % 3 == 1) m["tile"]!!.withIndex().filter { it.index > 0 && it.value == 1 }.map { it.index }.takeIf { it.isNotEmpty() }?.let { a["tile"] = it[rng.nextInt(it.size)] }
        // a switch run takes the second set while the boss is in a later form (the Queen risen), the main set in
        // her first; one that does not leaves the set head out (its actions and draws as they were before it)
        if (switch) { val risen = obs["npcs"]!![cols["npcs"]!!.indexOf("boss_form")] > 0.5; if (risen && ok("set", 2)) a["set"] = 2 else if (!risen && ok("set", 1)) a["set"] = 1 }
        return platform.rl.Boss.layout(space).heads.keys.filter { (tiles || switch || it != "tile") && (switch || it != "set") }.map { h ->
            val open = m[h]!!.withIndex().filter { it.value == 1 && (h != "inventory" || it.index < 2) }.map { it.index } // never a take: see [floorless]
            if (h != "leave" && rng.nextDouble() < noise) (if (rng.nextInt(2) == 0) 0 else open[rng.nextInt(open.size)]) else a[h] ?: 0
        }
    }

    /** The safespot check's walk (research/rl/kernel/tests/safespot.rs spot_step, the same rule) at [general]'s [SPOTS] tile:
     *  with the boss standing, where its danger reaches the player (the Chaos Elemental: its projectile reaches the tile; a
     *  melee boss: it would melee there or its chase ends beside it), a step to the first tile next to it where it does not
     *  and the player's attack reaches; else, short of the tile, a step toward it; else null (the plan's attack). The tile
     *  head's option. */
    internal fun spotStep(obs: Map<String, List<Double>>, m: Map<String, List<Int>>, cols: Map<String, List<String>>, general: String): Int? {
        val spot = SPOTS[general] ?: return null
        fun s(c: String) = obs["self"]!![cols["self"]!!.indexOf(c)]
        val me = Math.round(s("x") * 16).toInt() to Math.round(s("y") * 16).toInt()
        if (general == "dks") {
            // Rex (slot 2), the walk alone (KernelBossSpecialsGoldenTest's ranged Kings hour): with Rex up and not on the
            // player, the plan's attack draws him; with him on it, to the spot, where his chase sticks south of it; there, the attack
            val npc = obs["npcs"]!!; val c = cols["npcs"]!!.size / 5
            if (npc[2 * c] < 0.5 || npc[2 * c + cols["npcs"]!!.indexOf("boss_attacking_me")] < 0.5 || me == spot) return null
            val dir = platform.rl.Terrain.COMPASS.indexOf(Integer.signum(spot.first - me.first) to Integer.signum(spot.second - me.second)) + 1
            return dir.takeIf { it > 0 && m["tile"]!![it] == 1 }
        }
        fun t(k: Int, b: Int) = obs["terrain"]!![5 * k + b] > 0.5
        fun danger(k: Int) = if (general == "chaos") t(k, 2) else t(k, 1) || t(k, 3)
        val foe = (0..8).any { k -> (1..4).any { t(k, it) } }
        if (foe && !danger(0) && t(0, 4)) return null
        if (foe) (1..8).firstOrNull { k -> m["tile"]!![k] == 1 && t(k, 0) && !danger(k) && t(k, 4) }?.let { return it }
        if (me == spot) return null
        val dir = platform.rl.Terrain.COMPASS.indexOf(Integer.signum(spot.first - me.first) to Integer.signum(spot.second - me.second)) + 1
        return dir.takeIf { it > 0 && m["tile"]!![it] == 1 }
    }

    /** The stacking plan at the Kings for the barrage (research/rl/kernel/tests/barrage.rs stack_act, the same rule): with Supreme
     *  up and the player more than a tile off his 3 x 3, a step toward the tile north of its middle (Rex, chasing, comes to
     *  the same side); there, the barrage at the king with the most kings about its south-west tile (a cast hits those within
     *  a tile of it), else Supreme. Prime and Supreme stop where their reach first holds, so this is the stack the room allows. */
    private fun stackAct(obs: Map<String, List<Double>>, m: Map<String, List<Int>>, cols: Map<String, List<String>>, a: HashMap<String, Int>) {
        fun s(c: String) = obs["self"]!![cols["self"]!!.indexOf(c)]
        val me = Math.round(s("x") * 16).toInt() to Math.round(s("y") * 16).toInt()
        val npc = obs["npcs"]!!; val c = cols["npcs"]!!.size / 5; val dx = cols["npcs"]!!.indexOf("boss_dx")
        val kings = (0 until 3).map { j -> if (npc[j * c] > 0.5) (me.first + Math.round(npc[j * c + dx] * 16).toInt()) to (me.second + Math.round(npc[j * c + dx + 1] * 16).toInt()) else null }
        var best = 0 to 0
        for ((j, x) in kings.withIndex()) if (x != null) {
            val n = kings.count { y -> y != null && Math.abs(x.first - y.first) <= 1 && Math.abs(x.second - y.second) <= 1 }
            if (n > best.first) best = n to j
        }
        var first = if (best.first >= 2) best.second + 1 else 1
        val sup = kings[1]
        if (sup != null) {
            val off = maxOf(0, me.first - (sup.first + 2), sup.first - me.first, me.second - (sup.second + 2), sup.second - me.second)
            if (off > 1) {
                val g = (sup.first + 1) to (sup.second + 3)
                var step = Int.MAX_VALUE to 0
                for ((i, d) in platform.rl.Terrain.COMPASS.withIndex()) {
                    if (m["tile"]!![i + 1] != 1) continue
                    val rx = g.first - me.first - d.first; val ry = g.second - me.second - d.second
                    val r = maxOf(Math.abs(rx), Math.abs(ry)) * 10 + Math.abs(rx) + Math.abs(ry)
                    if (r < step.first) step = r to (i + 1)
                }
                if (step.second > 0) { a.remove("attack"); a.remove("target"); a["tile"] = step.second; return }
            }
            if (best.first < 2) first = 2
        }
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        if (ok("target", first)) { a["attack"] = if (first == 1 && ok("attack", 2)) 2 else 1; a["target"] = first }
    }

    /** A seat row and its masks without what the floor holds: the familiar entry's floor columns (supplies and loot lying
     *  there, what was taken), and the inventory head's takes. The drops are rolled by the world's own generator, not the
     *  episode's (an NPC's death is finalised outside its tick's scope), so no forced roll decides them; the kernel has
     *  none, and [seatAct] never takes. Nor the familiar's distance: its follow is the engine's pathfinder, which the
     *  kernel stands in for with a step to where the player stood (a passive familiar's tile touches nothing else). A run
     *  that brings neither a war tortoise nor a bunyip hashes its familiar entry without their one-hots ([wide]), as it was
     *  before they came. */
    internal fun floorless(space: String, obs: Map<String, List<Double>>, priv: List<Double>, mask: Map<String, List<Int>>, tiles: Boolean = false, switch: Boolean = false,
                           wide: Boolean = false, loadouts: Boolean = false): Pair<List<Double>, String> {
        val fc = platform.rl.Boss.layout(space).familiarCols
        val floor = listOf("distance", "floor_supplies", "supply_dx", "supply_dy", "supply_distance", "floor_loot", "loot_value", "loot_distance", "loot_carried").map { fc.indexOf(it) }.toSet()
        val late = if (wide) emptySet() else listOf("with_tortoise", "with_bunyip").map { fc.indexOf(it) }.toSet()
        // a run recorded without the tile head hashes its row and masks as they were before it (no terrain, no tile);
        // one without the switch its masks without the set head
        val whole = tiles || switch
        // and one without the players' own loadouts the row as it was before the teammates and the build
        val row = obs.filterKeys { (whole || it != "terrain") && (loadouts || it != "mates" && it != platform.rl.BuildView.ENTRY) }.flatMap { (e, v) -> if (e == "familiar") v.mapIndexedNotNull { i, x -> if (i in late) null else if (i in floor) 0.0 else x } else v } + priv
        return row to mask.filterKeys { (whole || it != "tile") && (switch || it != "set") }.flatMap { (h, v) -> if (h == "inventory") v.mapIndexed { i, x -> if (i >= 2) 0 else x } else v }.joinToString("")
    }

    /** The seat's trips (boss_seat, env_reset's trip) and hours (boss_seat_hour, short legs so an hour's restocks, deaths
     *  and end come inside the steps) at General Graardor, no familiar, forced rolls as the boss fights have them: each
     *  step's state (seat.txt, the hash over the whole row but the floor's columns: [floorless]), and the tables the kernel prices a death and a leg by
     *  (seat_data.txt: each kit item's high alchemy, which DeathTask keeps the most valuable by, and guide price; the
     *  boss's mean drop; the legs; the player's Summoning). */
    @Test fun theSeatEpisodesTicksAreTheGoldenFiles() {
        setup()
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        // each file's boss and runs: General Graardor's trips and hours (seat.txt), then each boss that joins the
        // kernel's seat (seat_<key>.txt: its trips; Kree'arra's hour too, whose ammunition a death costs spares of; the
        // hour's later bosses, whom boss_seat does not name, in hours)
        val runs = listOf(Run("graardor", trip, "seat.txt"), Run("graardor", hour, "seat.txt"), Run("zilyana", trip, "seat_zilyana.txt"),
            Run("kreearra", trip, "seat_kreearra.txt"), Run("kreearra", hour, "seat_kreearra.txt"), Run("kq", trip, "seat_kq.txt"),
            Run("mole", hour, "seat_mole.txt"), Run("chaos", hour, "seat_chaos.txt"), Run("kbd", hour, "seat_kbd.txt"),
            Run("corp", hour, "seat_corp.txt"), Run("kril", trip, "seat_kril.txt"), Run("kril", hour, "seat_kril.txt"), Run("dks", hour, "seat_dks.txt"))
        try { LockstepTest.lockstep {
            play(runs, SEAT_STEPS, SEAT_ROLLS, out, full, dbg)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "seat_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "seat_dbg.txt").writeText(dbg.toString()) } // every row whole and what a line leaves out (not committed)
            for ((file, text) in out) g.hold(file, text.toString())
            g.hold("seat_data.txt", seatData())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** One run: its boss, its task (boss_seat or the hour) with env_reset's arguments and each player's plan, the file
     *  it goes to, env_reset's boss_kit (null: the boss's own kit), and a special weapon in place of the kit's
     *  (Boss.forcedSpecial; null the kit's own), and the boss whose boss_kit tier it is (the ranged Kings: Boss.forcedKitOf;
     *  null its own), and the name of the account whose own kit it plays (env_reset's account in the run's arguments;
     *  null none). */
    internal class Run(val general: String, val what: Triple<String, Map<String, Any>, List<Pair<String, Double>>>, val file: String, val kit: String? = null,
                       val special: Int? = null, val kitOf: String? = null, val own: String? = null)

    internal val legs = mapOf("inbound" to 1500, "out" to 32, "bank" to 27, "death" to 72, "kits" to 3, "spares" to 1)
    internal val trip = Triple(platform.rl.Boss.SEAT_TASK, mapOf<String, Any>("trip" to true), listOf("" to 0.0, "bare" to 0.0, "leave" to 0.1, "" to 0.3))
    internal val hour = Triple(platform.rl.Boss.SEAT_HOUR_TASK, mapOf<String, Any>("legs" to legs), listOf("" to 0.0, "bare" to 0.0, "leave" to 0.1))

    /** The world the seat's bosses fight in: their handlers (a lean world's class scan does not find them) and a copy of
     *  each boss's room a player. The caller puts Lean.forced and PlayArea.forced back. */
    internal fun setup() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        content.area.trollheim.GodwarsBossNPC().newInstance(null); content.area.trollheim.GodWarsMinionNPC().newInstance(null)
        // the lairs' handlers (KernelPvmGoldenTest's): a lean world's class scan does not find them
        content.area.desert.KalphiteQueenNPC().newInstance(null); content.area.wilderness.KingBlackDragonNPC().newInstance(null)
        content.area.falador.GiantMoleNPC().newInstance(null); content.area.wilderness.ChaosElementalNPC().newInstance(null)
        content.area.wilderness.DarkEnergyCoreNPC().newInstance(null); core.plugin.ClassScanner.loadContentInterface(content.area.wilderness.CorporealBeastNPC())
        content.area.waterbirth.DagannothKingNPC().newInstance(null); content.area.waterbirth.SpinolypNPC().newInstance(null)
        content.skill.magic.WaterSpell().newInstance(null) // Prime's water wave and the Spinolyps' water bolt (NPC.init reads the spell book)
        core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.PoisonImmunity()) // a super antipoison's cure
        core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance())
        // a set of more than one player wants a copy of each of its task's bosses' rooms a player (the hour's ten)
        platform.rl.Lean.forced = true; platform.rl.PlayArea.forced = platform.rl.Boss.ALL.map { it.area }.distinct()
    }

    /** [runs] played in a lockstep world (forced rolls from [rolls], [steps] a run), each step's line into [out] by file,
     *  every row whole into [full] and what a line leaves out into [dbg]; [after] with each run's index once it is over. */
    internal fun play(runs: List<Run>, steps: Int, rolls: Long, out: LinkedHashMap<String, StringBuilder>, full: StringBuilder, dbg: StringBuilder,
                      after: (Int) -> Unit = {}) {
            repeat(200) { if (!core.game.world.repository.Repository.players.isEmpty()) platform.rl.Lockstep.step(1) }
            for ((run, spec) in runs.withIndex()) {
                val general = spec.general; val file = spec.file
                val (task, params, plans) = spec.what
                val o = out.getOrPut(file) { StringBuilder() }
                val space = if (task == platform.rl.Boss.SEAT_TASK) platform.rl.Boss.SEAT_SPACE else platform.rl.Boss.SEAT_HOUR_SPACE
                val names = plans.indices.map { "ks$run$it" }
                val tiles = params["tiles"] == true; val switch = params["switch"] == true
                val kit = listOfNotNull(spec.kit?.let { "boss_kit" to it })
                platform.rl.Boss.forcedSpecial = spec.special; platform.rl.Boss.forcedKitOf = spec.kitOf
                var rs = g.tool("env_reset", *(arrayOf("players" to names, "task" to task, "seed" to 7L, "general" to general, "familiar" to "none") + params.toList() + kit))["agents"] as List<Map<String, Any?>>
                try {
                    val rngs = names.indices.map { java.util.Random(4646L + it) }
                    val episode = IntArray(names.size)
                    o.append("seat $task players ${names.size} steps $steps ${if (general == "graardor") "" else "general $general "}${spec.kit?.let { "kit $it " } ?: ""}${spec.special?.let { "special $it " } ?: ""}${spec.kitOf?.let { "kit_of $it " } ?: ""}${spec.own?.let { "own $it " } ?: ""}${if (tiles) "tiles " else ""}${if (switch) "switch " else ""}${params["familiar"]?.let { "familiar $it " } ?: ""}${params["attack_speed"]?.let { "attack_speed $it " } ?: ""}${platform.scaling.Preset.double("rune_saving").takeIf { it > 0.0 }?.let { "rune_saving $it " } ?: ""}plans ${plans.joinToString(",") { "${it.first.ifEmpty { "-" }}:${it.second}" }} legs ${legs.values.joinToString(",")}\n")
                    // env_reset's kits: each player's loadout
                    (params["kits"] as? List<*>)?.forEachIndexed { i, t -> o.append("L $i $t\n") }
                    fun install(i: Int) = platform.rl.Lockstep.onGame {
                        val q = g.p(names[i]); val f = g.bossFight(names[i])!!
                        val seed = rolls + 1000L * (10 * run + i) + episode[i]++
                        platform.rl.Rolls.pair(q, q, seed, 0); platform.rl.Rolls.area(f.chamber.getRegionIds(), q)
                        o.append("R $i $seed ${platform.rl.Rolls.counters(q).joinToString(" ")}\n")
                    }.get()
                    fun emit(acts: List<List<Int>?>) = platform.rl.Lockstep.onGame { for ((i, n) in names.withIndex()) {
                        val q = g.p(n); val r = rs[i]; val f = g.bossFight(n)!!; val sw = f.chamber.southWestX; val sy = f.chamber.southWestY
                        val info = r["info"] as? Map<String, Any?> ?: emptyMap()
                        val npcs = f.npcs.joinToString(";") { it?.let { x -> "${x.id}:${x.skills.lifepoints}:${x.location.x - sw}:${x.location.y - sy}:${if (x.isActive && !core.game.node.entity.combat.DeathTask.isDead(x) && x.respawnTick <= core.game.world.GameWorld.ticks) 1 else 0}" } ?: "-" }
                        val (obs, mask) = floorless(space, r["obs"] as Map<String, List<Double>>, r["privileged"] as List<Double>, r["mask"] as Map<String, List<Int>>, tiles, switch,
                            params["familiar"] in listOf("tortoise", "bunyip") || params["kits"] != null, params["kits"] != null)
                        // the reward to 9 places: a death's price is over the boss's mean drop, whose sum's last digits move with its table's order
                        o.append(listOf("E", i, acts[i]?.joinToString(",") ?: "-", String.format(java.util.Locale.ROOT, "%.9f", (r["reward"] as? Number)?.toDouble() ?: 0.0), r["terminated"] ?: false, r["truncated"] ?: false, info["dealt"] ?: 0, info["taken"] ?: 0,
                            info["success"] ?: false, info["ticks"] ?: 0, f.kills, f.deaths, f.leaves, f.trips, f.kitsLeft, f.gpLost, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy,
                            q.location.x - sw, q.location.y - sy, npcs, g.hash(obs), mask).joinToString(" ")).append('\n')
                        full.append(obs.joinToString(" ") { it.toFloat().toString() }).append('\n')
                        // what a line leaves out, for finding where a port parts (regen only, not committed): each NPC's
                        // walking (moved this tick), its combat pulse (running, its victim), the player's own
                        if (KernelGoldenTest.regen) dbg.append("$file $run $i ${core.game.world.GameWorld.ticks} p:${q.walkingQueue.isMoving}:${q.properties.combatPulse.isAttacking}:${q.properties.combatPulse.getVictim()?.id}:${q.properties.combatPulse.getNextAttack()}:w${q.equipment[3]?.id}:a${q.equipment[13]?.amount}:s${q.equipment[5]?.id}:spec${q.settings.isSpecialToggled} r${platform.rl.Rolls.of(q)?.r?.s} m${platform.rl.Rolls.of(q)?.m?.s} hp${q.skills.lifepoints} q${q.walkingQueue.queue.size}:fz${core.api.hasTimerActive<core.game.system.timer.impl.Frozen>(q)}:st${q.getAttribute("combat-stop", -1)} " +
                            f.npcs.joinToString(" ") { n -> n?.let { "${it.id}:${it.walkingQueue.isMoving}:${it.properties.combatPulse.isAttacking}:${it.properties.combatPulse.getVictim()?.let { v -> if (v === q) "me" else v.name }}:${it.properties.combatPulse.getNextAttack()}:q${it.walkingQueue.queue.size}" } ?: "-" } +
                            // the familiar's own (a steel titan's fight): id, hitpoints, tile, walking, attacking, its victim, next attack
                            (q.familiarManager.takeIf { it.hasFamiliar() }?.familiar?.let { t -> " fam:${t.id}:${t.skills.lifepoints}:${t.location.x - sw}:${t.location.y - sy}:${t.walkingQueue.isMoving}:${t.properties.combatPulse.isAttacking}:${t.properties.combatPulse.getVictim()?.name}:${t.properties.combatPulse.getNextAttack()}:${t.isInvisible}" } ?: "") + "\n")
                    } }.get()
                    var done = BooleanArray(names.size) { true }
                    repeat(steps + 1) { k ->
                        for (i in names.indices) if (done[i]) install(i)
                        val acts = names.indices.map { i -> if (done[i]) null else seatAct(rs[i], rngs[i], plans[i].second, plans[i].first, k, space, tiles, general, switch) }
                        rs = g.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                        emit(acts)
                        done = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
                    }
                } finally {
                    platform.rl.Boss.forcedSpecial = null; platform.rl.Boss.forcedKitOf = null
                    platform.rl.Rolls.clearAreas(); g.tool("env_logout", "players" to names)
                    // the next run's players take these players' chamber copies: these gone from the world first (a logout
                    // waits out its combat; a lingering one was the next run's monsters' target, which the kernel cannot be)
                    repeat(500) { if (core.game.world.repository.Repository.players.any { p -> p.name in names }) platform.rl.Lockstep.step(1) }
                    after(run)
                }
            }
    }

    /** seat_data.txt: what the kernel prices with (Boss's own rules over the test world's tables): each kit item's high
     *  alchemy and guide price (every boss's kit: worn, carried, its ammunition, each potion kind's four doses), the ones
     *  always kept, each boss's mean drop, legs, kit gear (Boss.gear: what a death costs the bank a spare of) and respawn. */
    private fun seatData(): String {
        val out = StringBuilder()
        val bosses = platform.rl.Boss.ALL
        val kits = bosses.map { it.kit }
        val potions = listOf(2436, 145, 147, 149, 2440, 157, 159, 161, 2442, 163, 165, 167, 2434, 139, 141, 143, 6685, 6687, 6689, 6691, 3024, 3026, 3028, 3030,
            2444, 169, 171, 173, 2448, 181, 183, 185)
        val ids = (kits.flatMap { k -> k.worn + k.main + k.special + listOfNotNull(k.ammo?.first) + k.packed.map { it.first } } + listOf(385, 3144, 391, 229) + potions).distinct().sorted()
        for (id in ids) out.append("I $id ${ItemDefinition.forId(id).getAlchemyValue(true)} ${platform.rl.Boss.guide(id)}\n")
        for (id in ids) if (content.item.KeptOnDeath.isAlwaysKept(id)) out.append("K $id\n") // kept on a death outside PvP, past the three
        for (b in bosses) out.append("D ${b.key} ${"%.6f".format(platform.rl.Boss.dropValue(b.key))}\n") // its sum's last digits move with the table's order
        for ((b, l) in platform.rl.Boss.LEGS) out.append("L $b ${l.inbound} ${l.out} ${l.bank} ${l.death} ${l.kits} ${l.spares}\n")
        for (b in bosses) out.append("G ${b.key} ${(b.kit.worn + b.kit.main + b.kit.special).toSet().joinToString(" ")}\n")
        // a trip's boss stands again after his last form's delay (NPC.finalizeDeath reads the definition it died in: the
        // Kalphite Queen's second form's), each killing form or king after its death sequence (DeathTask: its death
        // animation's length, 6 past 1-30; NPC.init keeps Properties' default where the definition names none)
        for (b in bosses) out.append("P respawn ${b.key} ${platform.scaling.Scaling.respawn(core.cache.def.impl.NPCDefinition.forId(b.forms.last()).getConfiguration(core.game.system.config.NPCConfigParser.RESPAWN_DELAY, 17))}\n")
        for (b in bosses) for (id in b.killIds) {
            val anim = core.cache.def.impl.NPCDefinition.forId(id).getCombatAnimation(4) ?: core.game.world.update.flag.context.Animation(9055)
            out.append("P death ${b.key} $id ${anim.duration.let { if (it < 1 || it > 30) 6 else it }}\n")
        }
        // the league's prices (what the kernel trains with): a world with its Grand Exchange applies the remapped item
        // values (Values.apply, GrandExchange's init) and prices an untraded tradeable item's guide at its value
        // (Values.ensureGuides, resetGuides), as the pool worlds' fresh exchanges do; the test world has no exchange, so
        // the lines above are the golden files' (guide = high alchemy). Applied here, after every run was recorded.
        if (platform.market.Values.version == null) platform.market.Values.apply()
        fun league(id: Int): Long {
            val def = ItemDefinition.forId(id); val u = if (def.isUnnoted) id else def.noteId
            val d = ItemDefinition.forId(u)
            return if (u == 995) 1L else if (d.isTradeable && d.value >= 1) d.value.toLong() else 0L
        }
        for (id in ids) out.append("V $id ${ItemDefinition.forId(id).getAlchemyValue(true)} ${league(id)}\n")
        for (b in bosses) out.append("DV ${b.key} ${"%.6f".format((listOf(b.boss) + b.minions.take(b.kings - 1)).sumOf { id ->
            val t = core.cache.def.impl.NPCDefinition.forId(id).dropTables.table
            fun worth(w: core.api.utils.WeightedItem) = (w.minAmt + w.maxAmt) / 2.0 * league(w.id)
            t.guaranteedItems.sumOf { worth(it) } + t.sumOf { it.weight / t.totalWeight * worth(it) }
        })}\n")
        return out.toString()
    }

}
