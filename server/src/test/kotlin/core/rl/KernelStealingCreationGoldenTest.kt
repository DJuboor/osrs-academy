package core.rl

import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreationGame
import content.minigame.stealingcreation.StealingCreationLayout
import content.minigame.stealingcreation.StealingCreationBarriers
import content.minigame.stealingcreation.StealingCreationFamiliars
import content.minigame.stealingcreation.ClayFamiliar
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Duel
import platform.rl.Sc
import java.io.File

/**
 * Stealing Creation's golden files: server/src/test/kernel-golden/stealingcreation.txt (forced-roll games in the
 * `stealingcreation` space, each tick's state of each player and of the game) and sc_data.txt (the clay items, and the
 * arena's pieces as two catalogue arenas built from the template show them: their clip flags and objects), with
 * sc_arena.txt (each golden game's arena as built, which the kernel's own arenas are held to). -Dkernel.regen=1 writes them.
 */
class KernelStealingCreationGoldenTest {
    companion object {
        init { KernelGoldenTest }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        /** Each game's players, its clock in ticks, the share of heads drawn at random (the rest by [plan]) and each seat's
         *  role (null: none); [draw] the game's rolls and plan generator past their bases (its index unless given). */
        private data class G(val players: Int, val ticks: Int, val noise: Double, val roles: List<String?>? = null, val draw: Int? = null)
        /** test_kernel.SC_PLACES: each place's role, job and style. */
        private val PLACES = listOf(Triple("miner", 0, 0), Triple("woodcutter", 5, 1), Triple("crafter", 4, 2), Triple("fighter", 6, 0),
            Triple("thief", 2, 1), Triple("builder", 1, 2), Triple("runner", 3, 0))
        private val GAMES = listOf(G(4, 500, 0.1), G(20, 300, 0.2), G(2, 300, 0.05), G(40, 150, 0.15), G(6, 700, 0.08), G(4, 400, 0.03),
            // every role on each team in its levels, the seats in its role (a token in each row)
            Sc.ROLES.roles.map { it.name }.let { rs -> G(2 * rs.size, 400, 0.1, rs + rs) },
            // the clay familiars: summoners on both teams (pouches, scrolls, their loads sent home) among fighters and raiders
            G(8, 700, 0.06),
            // the world-and-kernel games' shape (test_kernel's SC_PLACES): their roles, jobs and styles on both teams, the
            // whole clock, with no noise and with that test's 0.3
            PLACES.map { it.first }.let { rs -> G(2 * rs.size, 600, 0.0, rs + rs) },
            PLACES.map { it.first }.let { rs -> G(2 * rs.size, 600, 0.3, rs + rs) },
            // that shape at 0.3 where a runner walking on queues a fifth crossing behind four that wait for it to stand
            PLACES.map { it.first }.let { rs -> G(2 * rs.size, 600, 0.3, rs + rs, draw = 1031) })
        /** Seat [i]'s place in a game of [players] in PLACES' roles: its team's first half blue, the places in turn. */
        private fun place(i: Int, players: Int) = PLACES[i % (players / 2) % PLACES.size]
        /** Game 6's jobs by role: the gatherers the plan's own, the crafter 4, the runner the scout 3, the fighter 0, the thief
         *  the raider 2, the builder 1. */
        private val ROLE_JOBS = mapOf("crafter" to 4, "runner" to 3, "thief" to 2, "builder" to 1)
        private const val ROLLS = 20261215L
        /** The catalogue's two arenas: each piece once on the even cells, blue's base at 0,0 and red's at 7,7, open ground between. */
        val PIECES: List<Pair<Int, Int>> = listOf(StealingCreationLayout.FRAGMENTS, StealingCreationLayout.KILN, StealingCreationLayout.ALTAR, StealingCreationLayout.FOG,
            StealingCreationLayout.RIFT, StealingCreationLayout.WALL, StealingCreationLayout.BOULDER) + (2..5).flatMap { c -> (0..3).map { StealingCreationLayout.plot(c, it) } }
        /** the even cells clear of the arena's edge and of red's base, so each piece's walls reach their neighbours as anywhere */
        val CELLS: List<Pair<Int, Int>> = (1..3).flatMap { a -> (1..3).map { b -> 2 * a to 2 * b } }
    }

    private val k = KernelGoldenTest()

    /** A step's acts for one seat: gather the best deposit it can work, shape a weapon, armour and supplies in its
     *  [style] at a kiln, put them on, bank the rest at home through its force field, fight the enemy near it, eat when
     *  hurt; [noise] of the time every head drawn from what is open. */
    private fun plan(r: Map<String, Any?>, rng: java.util.Random, noise: Double, style: Int, job: Int): List<Int> {
        @Suppress("UNCHECKED_CAST") val m = r["mask"] as Map<String, List<Int>>
        @Suppress("UNCHECKED_CAST") val o = (r["obs"] as Map<String, List<Double>>).values.flatten()
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        fun open(h: String) = m[h]!!.withIndex().filter { it.index > 0 && it.value == 1 }.map { it.index }
        fun c(n: String) = o[Sc.COLS.indexOf(n)]
        val a = HashMap<String, Int>()
        if (rng.nextDouble() < noise) {
            for (h in Sc.HEADS.keys) open(h).takeIf { it.isNotEmpty() && rng.nextInt(3) > 0 }?.let { a[h] = it[rng.nextInt(it.size)] }
            return Sc.HEADS.keys.map { a[it] ?: 0 }
        }
        val clay = (1..5).sumOf { c("clay$it") } * 28
        val carried = 28 - c("free") * 28
        val armed = c("weapon_class") > 0
        if (rng.nextInt(20) == 0) open("target").takeIf { it.isNotEmpty() }?.let { a["target"] = it[rng.nextInt(it.size)] }
        if (rng.nextInt(25) == 0) open("prayer").takeIf { it.isNotEmpty() }?.let { a["prayer"] = it[rng.nextInt(it.size)] }
        if (job > 0 && jobPlan(a, job, rng, ::ok, ::c, clay, o)) return Sc.HEADS.keys.map { a[it] ?: 0 }
        when {
            ok("act", 4) && c("hitpoints") < 0.6 -> a["act"] = 4
            ok("act", 5) && c("prayer") * 99 < 20 && rng.nextInt(4) == 0 -> a["act"] = 5
            ok("act", 6) -> a["act"] = 6
            ok("act", 7) -> a["act"] = 7
            armed && ok("fight", 1) && c("p0_present") >= 0 && focusNear(o) -> a["fight"] = if (style == 2 && ok("fight", 2)) 2 else 1
            c("at_kiln") > 0 && clay > 0 && !armed -> a["make"] = listOf(1, 4, 6)[style]
            c("at_kiln") > 0 && clay > 0 && style == 1 && c("arrows") * 300 < 30 && ok("make", 5) -> a["make"] = 5
            c("at_kiln") > 0 && clay > 0 && style == 2 && c("elemental") * 300 < 40 && ok("make", 7) -> a["make"] = 7
            c("at_kiln") > 0 && clay > 0 && style == 2 && c("catalytic") * 300 < 15 && ok("make", 8) -> a["make"] = 8
            c("at_kiln") > 0 && clay > 0 && c("food") * 28 < 2 && ok("make", 18) -> a["make"] = 18
            c("at_kiln") > 0 && clay > 0 && c("potions") * 28 < 1 && rng.nextInt(3) == 0 && ok("make", 19) -> a["make"] = 19
            c("at_kiln") > 0 && clay > 0 && c("armour") * 15 < 3 -> a["make"] = listOf(10, 13, 16)[style]
            c("at_kiln") > 0 && clay > 0 && c("food") * 28 < 3 && ok("make", 18) -> a["make"] = 18
            c("gathering") > 0 && carried < 26 -> {}
            ok("act", 1) && carried < 20 -> a["act"] = 1
            clay >= 4 && !armed -> a["go"] = 15
            carried >= 8 || (carried >= 4 && c("time_left") < 0.3) -> when {
                c("at_table") > 0 -> a["act"] = 2
                c("in_base") == 0.0 && ok("act", 8) -> a["act"] = 8
                c("in_base") > 0 -> a["go"] = 16
                else -> a["go"] = 17
            }
            c("in_base") > 0 -> if (ok("act", 8)) a["act"] = 8 else a["go"] = 17
            ok("go", 18) && rng.nextInt(4) == 0 -> a["go"] = 18
            else -> (5 downTo 1).firstOrNull { ok("go", 9 + it) }?.let { a["go"] = 9 + it }
        }
        if (rng.nextInt(15) == 0 && ok("go", 1)) a["go"] = 1 + rng.nextInt(8)
        return Sc.HEADS.keys.map { a[it] ?: 0 }
    }

    /** A seat's job past fighting (1 a builder of barriers, 2 a raider of barriers and pockets, 3 a scout of the fog, rifts,
     *  walls and altars, 4 a crafter who banks and takes from the tables, 5 a ranger); false where it leaves the step to the
     *  fighter's plan. */
    private fun jobPlan(a: HashMap<String, Int>, job: Int, rng: java.util.Random, ok: (String, Int) -> Boolean, c: (String) -> Double, clay: Double, o: List<Double>): Boolean {
        val carried = 28 - c("free") * 28
        val F = Sc.FOG
        fun act(k: Int) = ok("act", k).also { if (it) a["act"] = k }
        fun go(k: Int) = ok("go", k).also { if (it) a["go"] = k }
        when (job) {
            1 -> {
                val held = c("barriers") * 28
                if (rng.nextInt(8) == 0 && act(F + 5)) return true
                if (act(F + 4) || act(F + 3)) return true
                if (c("at_kiln") > 0 && clay > 0 && held < 4) { a["make"] = if (rng.nextInt(10) == 0 && ok("make", 25)) 25 else if (rng.nextInt(10) == 0 && ok("make", 26)) 26 else 24; return ok("make", a["make"]!!) }
                if (held >= 4) return go(22)
                if (clay >= 4 - held) return go(15)
                if (act(1)) return true
                return go(10) || (5 downTo 2).any { go(9 + it) }
            }
            2 -> {
                if (rng.nextInt(2) == 0 && act(Sc.SUMMON + 3)) return true
                if (act(F + 7)) return true
                if (c("bashing") > 0) return true
                if (act(F + 6)) return true
                if (c("other_barriers") > 0 && rng.nextInt(3) > 0 && go(23)) return true
                return focusNear(o) && rng.nextInt(2) == 0 && go(9)
            }
            3 -> {
                if (rng.nextInt(2) == 0 && act(F)) return true
                if (act(F + 1) || act(F + 2)) return true
                if (c("in_fog") > 0 && rng.nextInt(3) == 0) return go(1 + rng.nextInt(8))
                return when (((1 - c("time_left")) * 30).toInt() % 3) { 0 -> go(19); 1 -> go(20); else -> go(21) }
            }
            4 -> {
                // a crafter: shapes whatever the kiln makes and banks it (the clay and spare tools apart), and takes from any
                // table its team's store holds something at
                val made = 28 - c("free") * 28 - clay
                if (c("at_table") > 0 && (act(9) || act(10) || act(3))) return true
                val takes = (0 until Sc.TABLES.size).map { Sc.TAKE + it }.filter { ok("act", it) }
                if (takes.isNotEmpty() && rng.nextInt(4) == 0) { a["act"] = takes[rng.nextInt(takes.size)]; return true }
                if (made >= 5 || (made >= 1 && clay == 0.0 && rng.nextInt(3) == 0)) return if (c("in_base") > 0) go(16) else act(8) || go(17)
                if (c("at_kiln") > 0 && clay > 0) { a["make"] = 1 + rng.nextInt(24); return ok("make", a["make"]!!) }
                if (clay >= 6) return go(15)
                return act(1) || go(10)
            }
            5 -> {
                // a ranger: a bow and arrows from the kiln, then shooting the focus (its arrows fall about its victims)
                val bow = c("weapon_ranged") > 0
                if (act(7) || act(6)) return true
                if (bow && c("arrows") * 300 > 0) return if (focusNear(o) && ok("fight", 1)) { a["fight"] = 1; true } else go(9)
                if (c("at_kiln") > 0 && clay > 0) { a["make"] = if (bow) 5 else 4; return ok("make", a["make"]!!) }
                if (bow && rng.nextInt(3) == 0 && go(18)) return true
                if (clay >= 4) return go(15)
                return act(1) || go(10)
            }
            6 -> {
                // a summoner: a pouch and scrolls from the kiln, its familiar summoned, its clay stored in it and sent home by
                // scroll (or taken back out when it has none), the other team's familiars attacked; armed, it fights as the plan does once it has nothing to send
                val S = Sc.SUMMON
                val fam = c("familiar") > 0
                if (rng.nextInt(3) == 0 && act(S + 3)) return true
                if (act(S)) return true
                if (fam && c("familiar_load") * 24 >= 2 && act(S + 2)) return true
                // out of scrolls, its load taken back now and then to shape more at the kiln
                if (fam && c("scrolls") == 0.0 && rng.nextInt(3) == 0 && act(S + 4)) return true
                if (fam && act(S + 1)) return true
                if (c("at_kiln") > 0 && clay > 0) {
                    val m = if (!fam && c("pouch") == 0.0) 25 else if (c("scrolls") == 0.0) 26 else 0
                    if (m > 0 && ok("make", m)) { a["make"] = m; return true }
                }
                if (clay >= 2 && ((!fam && c("pouch") == 0.0) || c("scrolls") == 0.0)) return go(15)
                if (fam && c("familiar_load") * 24 < 6 && carried < 20) return act(1) || go(10) || go(11)
                return false
            }
        }
        return false
    }

    /** The focus is in the game and within ten tiles. */
    private fun focusNear(o: List<Double>): Boolean {
        for (s in 0 until Sc.SLOTS) {
            val at = Sc.GLOBAL.size + Sc.SITES.size + s * Sc.SLOT.size
            if (o[at + 2] > 0 && o[at + 5] * Sc.SPAN <= 10) return true
        }
        return false
    }

    private fun line(i: Int, r: Map<String, Any?>, act: List<Int>?, q: Player, seats: List<Player>, g: StealingCreationGame): String {
        @Suppress("UNCHECKED_CAST") val info = r["info"] as? Map<String, Any?> ?: emptyMap()
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        @Suppress("UNCHECKED_CAST") val mask = r["mask"] as Map<String, List<Int>>
        val pc = q.properties.combatPulse
        return listOf("A", i, act?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false,
            info["dealt"] ?: 0, info["taken"] ?: 0, q.skills.lifepoints, q.skills.prayerPoints, q.settings.runEnergy,
            q.location.x - g.base.x, q.location.y - g.base.y, q.equipment[3]?.id ?: 0, seats.indexOf(Duel.partner(q)), if (pc.isAttacking) seats.indexOf(pc.getVictim()) else -1,
            g.scores[q] ?: 0, k.hash(obs.values.flatten() + (r["privileged"] as List<Double>)), mask.values.flatten().joinToString(""),
            k.hash((q.inventory.toArray().toList() + q.equipment.toArray().toList()).flatMap { listOf((it?.id ?: 0).toDouble(), (it?.amount ?: 0).toDouble()) }),
            "${q.properties.attackStyle.style}/${q.properties.attackStyle.bonusType}").joinToString(" ")
    }

    /** The game's own state: its clock, the clay left in its deposits (a hash, in tile order), the clay on the ground (not the
     *  bases' tables, which show their stores), the game's rolls. */
    private fun gameLine(g: StealingCreationGame, q: Player): String = gameLine(g) + platform.rl.Rolls.of(q)!!.let { " R ${it.r.s} ${it.m.s} ${java.lang.Long.toUnsignedString(it.t)}" }

    private fun gameLine(g: StealingCreationGame): String {
        val stock = g.stock.entries.sortedWith(compareBy({ it.key.x }, { it.key.y })).flatMap { listOf((it.key.x - g.base.x).toDouble(), (it.key.y - g.base.y).toDouble(), it.value.toDouble()) }
        val ground = GroundItemManager.getItems().filter { g.borders.insideBorder(it.location) && it.isActive && !it.isRemoved && g.tableTeam(it) == null }.sortedWith(compareBy({ it.location.x }, { it.location.y }, { it.id }))
        return "G ${g.ticksLeft} ${g.active} ${k.hash(stock)} " + (ground.joinToString(";") { "${it.id}:${it.amount}@${it.location.x - g.base.x},${it.location.y - g.base.y}:${it.decayTime}" }.ifEmpty { "-" })
    }

    /** Each seat's clay familiar (its death too): seat, hitpoints, tile, what it carries, the seat it attacks (-1 none). */
    private fun familiars(g: StealingCreationGame, seats: List<Player>): String = " F " + seats.withIndex().mapNotNull { (i, s) ->
        (s.familiarManager.familiar as? ClayFamiliar)?.let { f ->
            val pc = f.properties.combatPulse
            "$i:${f.skills.lifepoints}@${f.location.x - g.base.x},${f.location.y - g.base.y}:${f.container.toArray().count { it != null }}:${if (pc.isAttacking) seats.indexOf(pc.getVictim()) else -1}"
        }
    }.joinToString(";").ifEmpty { "-" }

    @Test fun theStealingCreationContractIsJson() {
        val text = org.json.simple.JSONValue.toJSONString(Sc.contract())
        org.json.simple.parser.JSONParser().parse(text)
        @Suppress("UNCHECKED_CAST") val task = (platform.rl.Space.contract()["tasks"] as List<Map<String, Any?>>).first { it["name"] == Sc.SPACE }
        if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "sc_contract.json").writeText(org.json.simple.JSONValue.toJSONString(mapOf("task" to task, "space" to Sc.contract()))) }
    }

    @Test fun theGamesTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        val out = StringBuilder(); val full = StringBuilder(); val arenas = StringBuilder()
        // -Dsc.many=N: N more games of the world-and-kernel shape at 0.3 (game 9) on other rolls, written to sc_many0.txt (not
        // committed) for the kernel's replay to scan (SC_GOLDEN=sc_many0.txt), in place of the golden files; -Dsc.chain=C plays
        // each set's C games back to back, each next one started by a step of null acts (as a world's next game in the
        // world-and-kernel test)
        val many = System.getProperty("sc.many")?.toInt()
        val chain = if (many != null) System.getProperty("sc.chain")?.toInt() ?: 1 else 1
        // -Dsc.side=S: those games S a side, the places taken in turn (test_kernel's world-and-kernel test at that size)
        val side = System.getProperty("sc.side")?.toInt()
        // -Dsc.from=F: those games' rolls F on (several runs at once, each its own range), written to sc_manyF.txt
        val from = System.getProperty("sc.from")?.toInt() ?: 0
        val shape9 = side?.let { s -> List(s) { PLACES[it % PLACES.size].first }.let { rs -> G(2 * s, 600, 0.3, rs + rs) } } ?: GAMES[9]
        val games = many?.let { m -> List(m) { shape9 } } ?: GAMES
        LockstepTest.lockstep { for ((n, game) in games.withIndex()) {
            val (players, ticks, noise) = game
            val shape = if (many != null || n >= 8) 9 else n
            val draw = game.draw ?: (n + if (many != null) 1000 + from else 0)
            val rolls = ROLLS + draw
            val names = (0 until players).map { "ksc$n$it" }
            @Suppress("UNCHECKED_CAST")
            var rs = k.tool("env_reset", "players" to names, "task" to Sc.SPACE, "seed" to 11L, "rolls" to rolls, "sc_ticks" to ticks, "roles" to game.roles)["agents"] as List<Map<String, Any?>>
            val seats = names.map { k.p(it) }
            var g = StealingCreationGame.of(seats[0])!!
            val steps = ticks + 20
            fun header(id: Int, restart: Boolean) = "sc game $id players $players steps $steps rolls $rolls ticks $ticks base ${g.base.x} ${g.base.y} tickms ${core.ServerConstants.TICK_MS} size ${g.size}${game.roles?.let { " roles ${it.joinToString(",") { r -> r ?: "-" }}" } ?: ""}${if (restart) " restart" else ""}\n"
            fun planLine() = "P " + (0 until g.size).joinToString(" ") { x -> (0 until g.size).joinToString(" ") { y -> "${g.plan[x][y].first},${g.plan[x][y].second}" } } + "\n"
            out.append(header(n * chain, false))
            out.append(planLine())
            @Suppress("UNCHECKED_CAST")
            for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${seats[i].index} ${Sc.SKILLS.joinToString(",") { s -> "${seats[i].skills.getStaticLevel(s)}" }} " +
                "${(r["info"] as Map<String, Any?>)["build"]?.let { (it as Map<*, *>)["kit"] } ?: "-"}\n")
            arenas.append("arena $n base ${g.base.x} ${g.base.y} size ${g.size}\n").append(ground(g.base.x, g.base.y, maxOf(2, (g.size + 7) / 8) * 64)).append(objects(g.regions, g.base.x, g.base.y, g.size * 8))
            val rng = java.util.Random(6161L + draw)
            val styles = IntArray(players) { rng.nextInt(3) }.let { s -> if (n >= 8 || many != null) IntArray(players) { place(it, players).third } else s }
            val jobs = when (shape) { 4 -> intArrayOf(4, 1, 5, 2, 3, 4); 5 -> intArrayOf(1, 2, 1, 2); 6 -> game.roles!!.map { ROLE_JOBS[it] ?: 0 }.toIntArray(); 7 -> intArrayOf(6, 6, 0, 2, 6, 6, 0, 5); 8, 9 -> IntArray(players) { place(it, players).second }; else -> IntArray(players) { rng.nextInt(6) } }
            fun emit(acts: List<List<Int>?>) {
                out.append(gameLine(g, seats[0])).append(familiars(g, seats)).append('\n')
                for ((i, q) in seats.withIndex()) { out.append(line(i, rs[i], acts[i], q, seats, g)).append('\n')
                    if (many == null) @Suppress("UNCHECKED_CAST") full.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() }).append('\n') }
            }
            emit(names.map { null })
            try {
                for (c in 0 until chain) {
                    if (c > 0) {
                        @Suppress("UNCHECKED_CAST")
                        rs = k.tool("env_step", "players" to names, "acts" to names.map { null }, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                        g = StealingCreationGame.of(seats[0])!!
                        out.append(header(n * chain + c, true)).append(planLine())
                        emit(names.map { null })
                    }
                    var done = false
                    repeat(steps) {
                        val acts = names.indices.map { i -> if (done) null else plan(rs[i], rng, noise, styles[i], jobs[i]) }
                        if (done) return@repeat
                        @Suppress("UNCHECKED_CAST")
                        rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                        done = rs.any { it["terminated"] == true || it["truncated"] == true }
                        emit(acts)
                    }
                }
            } finally { k.tool("env_logout", "players" to names) }
            // each game as it ends, so a long run's games are read while it goes
            if (many != null) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "sc_many$from.txt").let { if (n == 0) it.writeText(out.toString()) else it.appendText(out.toString()) }; out.setLength(0) }
        } }
        if (many != null) return
        if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "sc_full.txt").writeText(full.toString()) } // not committed
        k.hold("stealingcreation.txt", out.toString())
        k.hold("sc_arena.txt", arenas.toString())
        k.hold("sc_data.txt", data())
    }

    /** An arena's clip and projectile flags from its corner, [side] x [side], as runs along y (zero runs left out). */
    private fun ground(x0: Int, y0: Int, side: Int = 64): String {
        val out = StringBuilder()
        for (x in 0 until side) {
            var y = 0
            while (y < side) {
                val cf = RegionManager.getClippingFlag(0, x0 + x, y0 + y); val pf = RegionManager.getProjectileFlag(0, x0 + x, y0 + y)
                var end = y
                while (end < side - 1 && RegionManager.getClippingFlag(0, x0 + x, y0 + end + 1) == cf && RegionManager.getProjectileFlag(0, x0 + x, y0 + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("g $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
        return out.toString()
    }

    /** An arena's scenery from its corner, in tile order: id, tile, type, rotation, size. */
    private fun objects(regions: List<core.game.world.map.build.DynamicRegion>, x0: Int, y0: Int, side: Int = 64): String =
        regions.flatMap { it.assembleObjectList(0) }.filter { it.location.x - x0 in 0 until side && it.location.y - y0 in 0 until side }
            .sortedWith(compareBy({ it.location.x }, { it.location.y }, { it.type }, { it.id }))
            .joinToString("") { o -> "o ${o.id} ${o.location.x - x0} ${o.location.y - y0} ${o.type} ${o.rotation} ${o.definition.sizeX} ${o.definition.sizeY}\n" }

    /** The clay items' lines, then the catalogue: its two arenas' plans, ground and objects. */
    private fun data(): String {
        val out = StringBuilder()
        val ids = (14094..14431).filter { ItemDefinition.forId(it).name.let { n -> n != null && n != "null" } } + listOf(StealingCreation.Kind.ELEMENTAL_RUNES.first, StealingCreation.Kind.CATALYTIC_RUNES.first)
        for (id in ids) out.append(k.itemLine(id)).append('\n')
        for (id in ids) { val rw = core.game.node.entity.combat.equipment.RangeWeapon.get(id)
            out.append("more $id ${ItemDefinition.forId(id).getConfiguration(ItemConfigParser.WEIGHT, 0.0)} ${rw?.ammunition?.joinToString(",")?.ifEmpty { "-" } ?: "-"} ${WeaponInterface.getWeaponInterface(Item(id)).interfaceId}\n") }
        // whether a death's drop of it stays its looter's (GroundItemManager.create: an untradeable item remains private)
        for (id in ids) out.append("sct $id ${if (ItemDefinition.forId(id).isTradeable) 1 else 0}\n")
        for (part in 0 until (PIECES.size + CELLS.size - 1) / CELLS.size) {
            // 9 chunks a side (two regions by two): red's base at 8,8 has room past its outer walls, which flag the tiles across
            val plan = Array(9) { Array(9) { StealingCreationLayout.EMPTY } }
            plan[0][0] = StealingCreationLayout.BASE; plan[8][8] = StealingCreationLayout.BASE
            for ((cell, piece) in CELLS.zip(PIECES.drop(part * CELLS.size))) plan[cell.first][cell.second] = piece
            val regions = StealingCreationLayout.build(9, plan)
            val base = regions[0].baseLocation
            out.append("catalogue $part " + (0 until 9).joinToString(" ") { x -> (0 until 9).joinToString(" ") { y -> "${plan[x][y].first},${plan[x][y].second}" } } + "\n")
            out.append(ground(base.x, base.y, 128)).append(objects(regions, base.x, base.y, 128))
            if (part == 0) out.append(barrierMasks(base.x, base.y))
            regions.forEach { it.flagInactive(true) }
        }
        // the role table (Roles.lines: each role and its kit's name, the team mixes) and each role's levels as the
        // kernel's must have them: its kit's name, combat (attack, defence, strength, hitpoints, ranged, prayer, magic: duel.rs's
        // order), then Sc.SKILLS' in order
        // the clay familiars' combat forms (what each summon becomes) as npc lines, and each one's death (DeathTask's ticks)
        for (c in 1..5) {
            val n = k.monster(StealingCreationFamiliars.npcFor(c) + 1)
            out.append(k.npcData(n))
            val d = n.properties.deathAnimation.duration
            out.append("scfam $c ${n.id} ${if (d < 1 || d > 30) 6 else d} ${StealingCreationFamiliars.CAPACITY[c - 1]}\n")
        }
        out.append(platform.rl.Roles.lines(Sc.ROLES))
        for (r in Sc.ROLES.roles) {
            val b = r.kit
            out.append("rolekit ${b.name} ${listOf("Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic").joinToString(",") { "${b.stats[it]}" }} " +
                "${Sc.SKILLS.joinToString(",") { "${b.stats[core.game.node.entity.skill.Skills.SKILL_NAME[it]]}" }}\n")
        }
        return out.toString()
    }

    /** What each piece the game swaps in place flags at each rotation (a ring's bases, the pillars in every class and state
     *  and the doors of both teams in every class as walls of type 0 or 1; each deposit full and spent as scenery of type
     *  10): placed alone on bare ground and taken away again, the clip and projectile flags it added about its tile ("bm id
     *  type rotation dx dy clip projectile"), so the kernel can build and break a barrier and spend a deposit as
     *  SceneryBuilder.replace does. */
    private fun barrierMasks(x0: Int, y0: Int): String {
        val out = StringBuilder()
        fun flags(x: Int, y: Int) = RegionManager.getClippingFlag(0, x, y) to RegionManager.getProjectileFlag(0, x, y)
        // a bare tile with bare ground two tiles about it
        val (bx, by) = (2 until 126).flatMap { x -> (2 until 126).map { y -> x0 + x to y0 + y } }.first { (x, y) ->
            (-2..2).all { dx -> (-2..2).all { dy -> flags(x + dx, y + dy) == (0 to 0) && RegionManager.getObject(x + dx, y + dy, 0) == null } } }
        val walls = StealingCreationBarriers.BASES.toList() + StealingCreationBarriers.PILLARS + StealingCreationBarriers.DOORS
        val plots = StealingCreation.Plot.values().flatMap { it.fullIds.toList() + it.emptyIds.toList() } + StealingCreation.FRAGMENTS + StealingCreation.FRAGMENTS_EMPTY
        for ((id, type) in walls.flatMap { listOf(it to 0, it to 1) } + plots.map { it to 10 }) for (rot in 0..3) {
            val o = core.game.node.scenery.SceneryBuilder.add(core.game.node.scenery.Scenery(id, core.game.world.map.Location(bx, by, 0), type, rot))
            for (dx in -1..1) for (dy in -1..1) { val (c, p) = flags(bx + dx, by + dy); if (c != 0 || p != 0) out.append("bm $id $type $rot $dx $dy ${Integer.toHexString(c)} ${Integer.toHexString(p)}\n") }
            core.game.node.scenery.SceneryBuilder.remove(o)
            check((-1..1).all { dx -> (-1..1).all { dy -> flags(bx + dx, by + dy) == (0 to 0) } }) { "piece $id $type $rot left flags behind" }
        }
        return out.toString()
    }
}
