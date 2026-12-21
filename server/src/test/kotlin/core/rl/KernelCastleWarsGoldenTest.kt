package core.rl

import content.minigame.castlewars.CastleWars
import content.minigame.castlewars.CastleWarsGame
import content.minigame.castlewars.CastleWarsListeners
import content.minigame.castlewars.CastleWarsTeam
import core.game.global.action.ClimbActionHandler
import core.game.global.action.DoorActionHandler
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test
import platform.rl.Castle
import platform.rl.Duel
import java.io.File

/**
 * Castle Wars' golden files: server/src/test/kernel-golden/castlewars.txt (forced-roll games in the `castlewars` space,
 * each tick's state of each player and of the game) and castlewars_data.txt (the arena's ground on its four floors, what
 * each door's opening changes of it and what one shut again leaves, the stairs' fronts and landings, the arena's
 * items), in a JVM of their own. The data's door trial happens at the first game's start, so every game here plays on a
 * world whose doors have each been opened and shut once (the header's `scarred`).
 * -Dkernel.regen=1 writes them.
 */
class KernelCastleWarsGoldenTest {
    companion object {
        init {
            KernelGoldenTest
            core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance()) // the arena is multi-combat
        }
        @AfterAll @JvmStatic fun restore() { CastleWarsGame.gameTicks = CastleWars.gameTimeMinutes * core.tools.ticksPerMinute; ReplayTest.restore() }
        /** Each game's kits (null: drawn), the share of heads drawn at random, its clock in ticks and its steps; what each seat
         *  brings besides its kit (item ids joined by +, put in its pack after the reset's rows: the header's `carry`). */
        private data class G(val kits: List<String?>, val noise: Double, val ticks: Int, val steps: Int, val carry: List<String>? = null, val roles: List<String?>? = null)
        private val GAMES = listOf(G(listOf("main", "nh"), 0.05, 650, 700), G(listOf("tribrid", "pure", "main", "nh"), 0.1, 2000, 650), G(listOf(null, null, null, null, null, null), 0.2, 2000, 450),
            G(List(40) { null }, 0.1, 2000, 2000), // 20 v 20, the Bench's game to its clock's end: crowds at the doors and on the stairs
            G(listOf("main", "main", "nh", "nh"), 0.05, 2000, 650), // the castles' tools: a breaker at Zamorak's door, its mender, a gunner, a sapper at its catapult
            G(listOf("main", "tribrid", "main", "nh"), 0.0, 2000, 400), // a barricade in the field's middle with its setter on it, Zamorak's mage at them
            G(listOf("main", "nh", "main", "nh"), 0.0, 2000, 500), // the tunnels: a pickaxe on the north mouth, explosive potions on the south one, cave walls
            G(listOf("main", "nh", "main", "nh"), 0.0, 2000, 500, listOf("590", "1929", "4049+4049+4049+4049", "-")), // the tools: a tinderbox on the catapult and a barricade, buckets, the floors' tinderbox and bucket, bandages on a teammate, a barricade attacked, a standard and a potion dropped, the stepping stones
            // every role on each team in its kit, the seats in its role (a token in each row)
            Castle.ROLES.roles.flatMap { listOf(it, it) }.let { rs -> G(rs.map { it.kit.name }, 0.1, 2000, 400, roles = rs.map { it.name }) })
        /** Game 4's seats: Saradomin's breaker (role 3) and sapper (6), Zamorak's mender (4) and gunner (5); every other game's seat by its role. */
        private fun role(n: Int, i: Int, size: Int) = if (n == 4) listOf(3, 4, 6, 5)[i] else if (n == 5) listOf(7, 8, 0, 9)[i] else if (n == 6) listOf(10, 11, 0, 1)[i] else if (n == 7) 12 + i else (i + size) % 3
        /** Game 7's seats' phase (a burner's: 0 at the catapult, 1 the crossing, 2 the standard; a medic's: 0 a barricade, 1 by it, 2 a potion). */
        private val phase = HashMap<Int, Int>()
        private const val ROLLS = 20261211L
        /** The arena's box on each floor in the data file: x and the real y; a floor's kernel y is y + 128 z. The tunnels' band
         *  (TY0 and 63 rows on, plane 0) is at kernel y - TSHIFT, after floor 3's box. */
        const val X0 = 2352; const val X1 = 2464; const val Y0 = 3040; const val Y1 = 3168; const val TY0 = 9472; const val TSHIFT = 5920
    }

    private val k = KernelGoldenTest()

    /** A step's acts for one seat: the standard when it can (take, capture, pick up), food and bandages when hurt, a fight
     *  with its focus when it is close on its floor, else the runner's go for the enemy's standard (home with it) or the
     *  defender's for its own; now and then a new focus, a door, the table; [noise] of the time every head drawn. */
    private fun plan(r: Map<String, Any?>, rng: java.util.Random, noise: Double, style: Int, role: Int): List<Int> {
        val runner = role == 0; val hunter = role == 2
        @Suppress("UNCHECKED_CAST") val m = r["mask"] as Map<String, List<Int>>
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        fun ok(h: String, i: Int) = m[h]!![i] == 1
        fun open(h: String) = m[h]!!.withIndex().filter { it.index > 0 && it.value == 1 }.map { it.index }
        val a = HashMap<String, Int>()
        if (rng.nextDouble() < noise) {
            for (h in Castle.HEADS.keys) open(h).takeIf { it.isNotEmpty() && rng.nextInt(3) > 0 }?.let { a[h] = it[rng.nextInt(it.size)] }
        } else {
            val hp = obs["self"]!![0] / obs["self"]!![1].coerceAtLeast(0.01)
            val cw = obs["castlewars"]!!
            val focusDist = (0 until Castle.SLOTS).firstOrNull { cw[Castle.GLOBAL.size + it * Castle.SLOT.size + 2] > 0.5 }?.let { cw[Castle.GLOBAL.size + it * Castle.SLOT.size + 6] * Castle.SPAN } ?: 99.0
            if (rng.nextInt(30) == 0) open("target").takeIf { it.isNotEmpty() }?.let { a["target"] = it[rng.nextInt(it.size)] }
            // game 6's tunnellers: Saradomin's (role 10) takes a pickaxe, goes down the field's north trapdoor and mines the north
            // mouth's rocks, then brings them down again from a cave wall by it (and mines them again); Zamorak's (role 11) takes an
            // explosive potion at a time down the south trapdoor onto the south mouth's rocks (loosened, then cleared), then one
            // on a cave wall by it, up its ladder for each next one. Tiles as the entry reads them (the tunnels' y - 6400).
            // game 7's tools brought (roles 12-15): Saradomin's burner sets Zamorak's catapult alight till it breaks, crosses the field's
            // stepping stones and runs for the standard, dropping it now and then; Zamorak's fireman douses its catapult once and
            // later fills its bucket at the tap; Saradomin's medic bandages a teammate beside it, sets a barricade up in the
            // field's middle and douses it, then drops an explosive potion there; Zamorak's arsonist sets the barricade alight.
            if (role in 12..15) {
                fun c(name: String) = cw[Castle.GLOBAL.indexOf(name)]
                val x = 2400 + kotlin.math.round(cw[14] * Castle.SPAN).toInt(); val y = 3104 + kotlin.math.round(cw[15] * Castle.SPAN).toInt()
                fun step(t: Pair<Int, Int>): Int { val dx = t.first - x; val dy = t.second - y
                    val sx = if (kotlin.math.abs(dx) <= 1 && kotlin.math.abs(dy) >= 2) 0 else Integer.signum(dx); val sy = if (kotlin.math.abs(dy) <= 1 && kotlin.math.abs(dx) >= 2) 0 else Integer.signum(dy)
                    return listOf(0 to 1, 1 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to -1, -1 to 0, -1 to 1).indexOf(sx to sy) + 1 }
                fun go(t: Pair<Int, Int>) { val s = step(t); if (s > 0 && ok("walk", s)) a["walk"] = s }
                val ph = phase.getOrDefault(role, 0)
                val middle = kotlin.math.abs(cw[14]) < 0.05 && kotlin.math.abs(cw[15]) < 0.05
                when (role) {
                    12 -> when (ph) {
                        0 -> if (c("their_catapult_broken") > 0.5) phase[role] = 1 else if (ok("act", 12)) a["act"] = 12 else if (ok("walk", 18)) a["walk"] = 18
                        1 -> { val on = Castle.CROSSINGS.flatten().contains(x to y)
                            when {
                                ok("act", 17) -> a["act"] = 17
                                on && y <= 3085 -> { if (ok("walk", 5)) a["walk"] = 5 }
                                on -> { if (ok("walk", 1)) a["walk"] = 1 }
                                (y <= 3083 || y >= 3089) && kotlin.math.abs(x - 2378) <= 2 && c("time_left") < 0.95 -> phase[role] = 2
                                else -> go(if (y > 3086) 2377 to 3089 else 2378 to 3083)
                            } }
                        else -> if (ok("act", 1)) a["act"] = 1 else if (c("carrying_theirs") > 0.5 && rng.nextInt(10) == 0 && ok("act", 15)) a["act"] = 15 else if (ok("walk", 11)) a["walk"] = 11
                    }
                    13 -> when {
                        ok("act", 13) -> a["act"] = 13
                        c("buckets") > 0 && c("time_left") < 0.93 -> if (c("floor") == 0.0 && kotlin.math.abs(x - 2371) <= 3 && kotlin.math.abs(y - 3131) <= 3) go(2369 to 3130) else if (ok("walk", 15)) a["walk"] = 15
                        ok("walk", 18) -> a["walk"] = 18
                    }
                    14 -> if (ok("act", 14) && rng.nextInt(2) == 0) a["act"] = 14 else when (ph) {
                        0 -> { val carried = c("barricades") > 0; val inside = c("floor") == 0.0 && x in 2420..2431 && y in 3072..3082
                            when {
                                // a bucket off its castle's floor, filled at the tap, before the barricade
                                c("buckets_of_water") == 0.0 && c("buckets") == 0.0 -> if (inside && ok("act", 18)) a["act"] = 18 else if (inside) go(2427 to 3080) else if (ok("walk", 15)) a["walk"] = 15
                                c("buckets_of_water") == 0.0 -> if (ok("act", 13)) a["act"] = 13 else go(2430 to 3077)
                                carried && middle && ok("act", 9) -> { a["act"] = 9; phase[role] = 1 }
                                carried && ok("walk", 14) -> a["walk"] = 14
                                !carried && ok("act", 9) -> a["act"] = 9
                                !carried && ok("walk", 15) -> a["walk"] = 15
                            } }
                        1 -> if (ok("act", 13)) a["act"] = 13 else if (c("time_left") < 0.85) phase[role] = 2
                        2 -> if (c("explosive_potions") > 0) { if (middle && ok("act", 16)) { a["act"] = 16; phase[role] = 3 } else if (ok("walk", 14)) a["walk"] = 14 }
                            else if (ok("act", 7)) a["act"] = 7 else if (ok("walk", 15)) a["walk"] = 15
                    }
                    15 -> if (c("tinderboxes") == 0.0) { if (c("floor") == 0.0 && kotlin.math.abs(x - 2370) <= 3 && kotlin.math.abs(y - 3133) <= 3) { if (ok("act", 18)) a["act"] = 18 else go(2369 to 3134) } else if (ok("walk", 15)) a["walk"] = 15 }
                        else if (ok("act", 12)) a["act"] = 12 else if (ok("act", 19)) { if (rng.nextInt(6) == 0) a["act"] = 19 } else if (ok("walk", 14)) a["walk"] = 14
                }
                if (hp < 0.4 && ok("food", 1)) a["food"] = 1
                return Castle.HEADS.keys.map { a[it] ?: 0 }
            }
            if (role == 10 || role == 11) {
                fun c(name: String) = cw[Castle.GLOBAL.indexOf(name)]
                val x = 2400 + kotlin.math.round(cw[14] * Castle.SPAN).toInt(); val y = 3104 + kotlin.math.round(cw[15] * Castle.SPAN).toInt()
                val sapper = role == 11
                val tunnels = c("in_tunnels") > 0.5; val rocks = c(if (sapper) "rocks_1" else "rocks_3")
                val have = c(if (sapper) "explosive_potions" else "pickaxes") > 0
                val trapdoor = if (sapper) 2399 to 3099 else 2400 to 3108 // the field's, and in the tunnels its ladder up lies under it
                val stand = if (sapper) 2401 to 3096 else 2400 to 3111 // by the mouth's rocks and a cave wall
                fun near(t: Pair<Int, Int>, d: Int) = kotlin.math.abs(t.first - x) <= d && kotlin.math.abs(t.second - y) <= d
                // a two-tile step toward a tile: straight along one way while the other is a tile or none off
                fun step(t: Pair<Int, Int>): Int { val dx = t.first - x; val dy = t.second - y
                    val sx = if (kotlin.math.abs(dx) <= 1 && kotlin.math.abs(dy) >= 2) 0 else Integer.signum(dx); val sy = if (kotlin.math.abs(dy) <= 1 && kotlin.math.abs(dx) >= 2) 0 else Integer.signum(dy)
                    return listOf(0 to 1, 1 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to -1, -1 to 0, -1 to 1).indexOf(sx to sy) + 1 }
                val take = if (sapper) 7 else 11
                when {
                    tunnels && have && rocks > 0 && sapper && ok("act", 7) -> a["act"] = 7
                    // a Mine and a collapse run on unclicked (a click starts them over)
                    tunnels && have && rocks > 0 && !sapper && ok("act", 11) -> { if (rng.nextInt(12) == 0) a["act"] = 11 }
                    tunnels && have && rocks == 0.0 && ok("act", 11) -> { if (rng.nextInt(6) == 0) a["act"] = 11 }
                    tunnels && have && !near(stand, 0) && step(stand) > 0 && ok("walk", step(stand)) -> a["walk"] = step(stand)
                    tunnels && !have && near(trapdoor, 1) && ok("act", 10) -> a["act"] = 10
                    tunnels && !have && step(trapdoor) > 0 && ok("walk", step(trapdoor)) -> a["walk"] = step(trapdoor)
                    !tunnels && !have && ok("act", take) -> a["act"] = take
                    !tunnels && !have && ok("walk", 15) -> a["walk"] = 15
                    !tunnels && have && near(trapdoor, 1) && c("floor") == 0.0 && ok("act", 10) -> a["act"] = 10
                    // the trapdoors stand in rails: from the field's middle straight north (Saradomin's) or south (Zamorak's)
                    !tunnels && have && x == 2400 && kotlin.math.abs(y - 3104) <= 4 && ok("walk", if (sapper) 5 else 1) -> a["walk"] = if (sapper) 5 else 1
                    !tunnels && have && ok("walk", 14) -> a["walk"] = 14
                }
                if (hp < 0.4 && ok("food", 1)) a["food"] = 1
                return Castle.HEADS.keys.map { a[it] ?: 0 }
            }
            // game 5's caster (role 8): the field's middle till an enemy stands by an enemy barricade (a slot within a tile of
            // the nearest one), then that one its focus and its area spells at it (the last mage option open), else a walk at it
            if (role == 8) {
                val g1 = Castle.GLOBAL.indexOf("barricade_dx"); val bdx = cw[g1]; val bdy = cw[g1 + 1]
                val k = if (bdx != 0.0 || bdy != 0.0) (0 until Castle.SLOTS).firstOrNull { k -> val o = Castle.GLOBAL.size + k * Castle.SLOT.size
                    cw[o] > 0.5 && cw[o + 1] < 0.5 && kotlin.math.abs(cw[o + 3] - bdx) < 1.5 / Castle.SPAN && kotlin.math.abs(cw[o + 4] - bdy) < 1.5 / Castle.SPAN } else null
                if (k != null) {
                    val o = Castle.GLOBAL.size + k * Castle.SLOT.size
                    if (cw[o + 2] < 0.5 && ok("target", k + 1)) a["target"] = k + 1
                    else if (cw[o + 6] * Castle.SPAN <= 8 && ok("attack", 1) && open("mage").isNotEmpty()) { a["attack"] = 1; a["mage"] = open("mage").last() }
                    else if (ok("walk", 9)) a["walk"] = 9
                } else if (ok("walk", 14)) a["walk"] = 14
                if (hp < 0.4 && ok("food", 1)) a["food"] = 1
                return Castle.HEADS.keys.map { a[it] ?: 0 }
            }
            // game 5's sapper (role 9): late on, an explosive potion from the supply room on the enemy barricade in the middle
            if (role == 9 && cw[3] < 0.93) {
                val g1 = Castle.GLOBAL.indexOf("barricade_dx"); val potion = cw[Castle.GLOBAL.indexOf("explosive_potions")] > 0
                val bdx = cw[g1]; val bdy = cw[g1 + 1]
                val sx = if (bdx > 0.02) 1 else if (bdx < -0.02) -1 else 0; val sy = if (bdy > 0.02) 1 else if (bdy < -0.02) -1 else 0
                val step = listOf(0 to 1, 1 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to -1, -1 to 0, -1 to 1).indexOf(sx to sy) + 1
                when {
                    ok("act", 7) -> a["act"] = 7
                    !potion && ok("walk", 15) -> a["walk"] = 15
                    potion && step > 0 && kotlin.math.abs(bdx) < 0.13 && kotlin.math.abs(bdy) < 0.13 && ok("walk", step) -> a["walk"] = step
                    potion && ok("walk", 14) -> a["walk"] = 14
                }
                if (hp < 0.4 && ok("food", 1)) a["food"] = 1
                return Castle.HEADS.keys.map { a[it] ?: 0 }
            }
            val g0 = Castle.GLOBAL.indexOf("own_door_broken") // then theirs, toolkits, rocks, potions, each catapult broken
            // the breaker: to Zamorak's door and at it (a click now and then, which starts its hits again); out of the fight
            if (role == 3) {
                // a barricade first: one from the supply room on the way out, set up where it stands at Zamorak's door
                val g1 = Castle.GLOBAL.indexOf("barricades"); val carried = cw[g1] > 0; val set = phase.getOrDefault(role, 0) > 0
                if (!carried && !set && ok("act", 9)) a["act"] = 9
                else if (!carried && !set && ok("walk", 15)) a["walk"] = 15
                else if (carried && ok("act", 4) && ok("act", 9)) { a["act"] = 9; phase[role] = 1 }
                else if (ok("act", 4)) { if (rng.nextInt(10) == 0) a["act"] = 4 } else if (ok("act", 1)) a["act"] = 1 else if (cw[27] < 0.5 && ok("walk", 16)) a["walk"] = 16 else if (ok("walk", 11)) a["walk"] = 11 // their door open: in for the standard
                if (hp < 0.3 && ok("food", 1)) a["food"] = 1
                return Castle.HEADS.keys.map { a[it] ?: 0 }
            }
            // the gunner: rocks from the supply room fired from its catapult at its focus (and the catapult repaired once broken)
            // (a rock in hand and its catapult broken: out to fight till a meal frees a slot for a toolkit)
            if (role == 5 && !ok("act", 1) && !(cw[g0 + 5] > 0.5 && cw[g0 + 2] <= 0 && cw[g0 + 3] > 0 && !ok("act", 5) && hp > 0.9)) {
                val kit = cw[g0 + 2] > 0; val rock = cw[g0 + 3] > 0; val broken = cw[g0 + 5] > 0.5
                // a Saradomin barricade in view and no rock in hand: an explosive potion for it, then a step at it
                val bx = cw[g0 + 11]; val by = cw[g0 + 12]; val bars = (bx != 0.0 || by != 0.0) && !rock; val potion = cw[g0 + 4] > 0
                fun toward(): Int { val sx = if (bx > 0.02) 1 else if (bx < -0.02) -1 else 0; val sy = if (by > 0.02) 1 else if (by < -0.02) -1 else 0
                    return listOf(0 to 1, 1 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to -1, -1 to 0, -1 to 1).indexOf(sx to sy) + 1 }
                when {
                    bars && ok("act", 7) -> a["act"] = 7
                    bars && potion && (bx != 0.0 || by != 0.0) && toward() > 0 && ok("walk", toward()) -> a["walk"] = toward()
                    bars && potion && ok("walk", 17) -> a["walk"] = 17
                    bars && !potion && ok("walk", 15) -> a["walk"] = 15
                    ok("act", 6) -> a["act"] = 6
                    broken && ok("act", 5) -> a["act"] = 5
                    broken && !kit && ok("walk", 15) -> a["walk"] = 15
                    !broken && !rock && ok("walk", 15) -> a["walk"] = 15
                    ok("walk", 18) -> a["walk"] = 18
                }
                if (hp < 0.4 && ok("food", 1) || a["walk"] == 15 && ok("food", 1) && rng.nextInt(4) == 0) a["food"] = 1 // room for the tools
                return Castle.HEADS.keys.map { a[it] ?: 0 }
            }
            // the sapper: an explosive potion from the supply room on the enemy's catapult
            if (role == 6 && !ok("act", 1)) {
                val potion = cw[g0 + 4] > 0; val theirs = cw[g0 + 6] > 0.5
                // their catapult broken: barricades from the supply room, set up outside Zamorak's large door
                val bar = cw[g0 + 9] > 0; val atDoor = kotlin.math.abs(cw[14] + 27.0 / 32) < 0.1 && kotlin.math.abs(cw[15] - 14.0 / 32) < 0.1
                when {
                    bar && atDoor && ok("act", 9) -> a["act"] = 9
                    bar && ok("walk", 16) -> a["walk"] = 16
                    theirs && !potion && ok("act", 9) -> a["act"] = 9
                    theirs && !potion && ok("walk", 15) -> a["walk"] = 15
                    ok("act", 7) -> a["act"] = 7
                    !potion && !theirs && ok("walk", 15) -> a["walk"] = 15
                    potion && ok("walk", 18) -> a["walk"] = 18
                }
                if (a.isNotEmpty()) { if (hp < 0.4 && ok("food", 1) || a["walk"] == 15 && ok("food", 1) && rng.nextInt(4) == 0) a["food"] = 1; return Castle.HEADS.keys.map { a[it] ?: 0 } }
            }
            // game 5's barricader (role 7): a barricade from the supply room, set up in the field's middle, then stood on
            // (role 8, Zamorak's, is the hunter casting: its bursts and barrages about its focus take the barricade in)
            if (role == 7 && !ok("act", 1)) {
                val g1 = Castle.GLOBAL.indexOf("barricades"); val carried = cw[g1] > 0; val placed = phase.getOrDefault(role, 0) > 0
                when {
                    carried && kotlin.math.abs(cw[14]) < 0.05 && kotlin.math.abs(cw[15]) < 0.05 && ok("act", 9) -> { a["act"] = 9; phase[role] = 1 }
                    carried && ok("walk", 14) -> a["walk"] = 14
                    !carried && !placed && ok("act", 9) -> a["act"] = 9
                    !carried && !placed && ok("walk", 15) -> a["walk"] = 15
                }
                if (hp < 0.4 && ok("food", 1)) a["food"] = 1
                if (a.isNotEmpty() || placed) return Castle.HEADS.keys.map { a[it] ?: 0 }
            }
            // the mender: a toolkit from the supply room, then to its own door while it is broken
            if (role == 4 && !ok("act", 1)) {
                val broken = cw[g0] > 0.5; val kit = cw[g0 + 2] > 0; val catapult = cw[g0 + 5] > 0.5
                when {
                    (cw[g0 + 7] > 0 || cw[g0 + 8] > 0.5) && ok("act", 8) -> a["act"] = 8 // a rope in hand goes over first, then the climb
                    cw[g0 + 7] > 0 && cw[18] < 0.5 && ok("walk", 16) -> a["walk"] = 16
                    (broken || catapult) && ok("act", 5) -> a["act"] = 5
                    (broken || catapult) && !kit && ok("walk", 15) -> a["walk"] = 15
                    kit && broken && ok("walk", 17) -> a["walk"] = 17
                    kit && catapult && cw[g0 + 4] <= 0 && ok("walk", 18) -> a["walk"] = 18 // its catapult too
                    // nothing to mend late in the game: a rope from the supply room over Saradomin's battlements, and a climb in
                    !broken && !catapult && cw[3] < 0.8 && cw[18] < 0.5 && ok("act", 8) -> a["act"] = 8
                    !broken && !catapult && cw[3] < 0.8 && cw[18] < 0.5 && cw[g0 + 7] <= 0 && ok("walk", 15) -> a["walk"] = 15
                    !broken && !catapult && cw[3] < 0.8 && cw[18] < 0.5 && ok("walk", 16) -> a["walk"] = 16
                }
                if (a.isNotEmpty() || broken || catapult) { if (hp < 0.4 && ok("food", 1)) a["food"] = 1; return Castle.HEADS.keys.map { a[it] ?: 0 } }
            }
            when {
                ok("act", 1) -> a["act"] = 1
                ok("act", 3) && rng.nextInt(20) == 0 -> a["act"] = 3
                ok("act", 2) && (hp < 0.6 || cw[1] > 0.5 && cw[32] < 0.1) && rng.nextInt(3) == 0 -> a["act"] = 2
            }
            val fight = ok("walk", 9) && focusDist <= (if (runner) 3.0 else 8.0) && open("attack").isNotEmpty() && rng.nextInt(10) < 8
            // the hunter runs its focus down on its floor (a walk at it while it is far), else takes the castles' ways to its own standard
            if (hunter && !fight && ok("walk", 9) && rng.nextInt(10) < 8) a["walk"] = 9
            if (fight) {
                val s = if (ok("attack", style)) style else open("attack").first()
                a["attack"] = s; if (s == 3) a["melee"] = open("melee").let { if (it.size > 1 && rng.nextInt(5) == 0) it[rng.nextInt(it.size)] else it.first() }; if (s == 1) a["mage"] = open("mage").let { it[rng.nextInt(it.size)] }
                if (ok("walk", 1) && rng.nextInt(15) == 0) a["walk"] = 1 + rng.nextInt(10)
            } else {
                val go = if (runner) 11 else if (hunter || rng.nextInt(3) == 0) 13 else 12
                if (a["walk"] == null) { if (ok("walk", go)) a["walk"] = go else if (ok("walk", 14)) a["walk"] = 14 }
                if (rng.nextInt(25) == 0 && ok("walk", 1)) a["walk"] = 1 + rng.nextInt(8)
            }
            if (hp < (if (hunter) 0.2 else 0.5) && ok("food", 1)) a["food"] = 1 // the hunter eats late: it dies now and then
            if (hp < (if (hunter) 0.1 else 0.35) && ok("karambwan", 1)) a["karambwan"] = 1
            if (rng.nextInt(12) == 0) open("potion").takeIf { it.isNotEmpty() }?.let { a["potion"] = it[rng.nextInt(it.size)] }
            if (rng.nextInt(15) == 0) open("prayer").takeIf { it.isNotEmpty() }?.let { a["prayer"] = it[rng.nextInt(it.size)] }
        }
        if (a["attack"] != 3) a.remove("melee") else if (a["melee"] == null) a["melee"] = open("melee").firstOrNull() ?: 1
        if (a["attack"] != 1) a.remove("mage") else if (a["mage"] == null) a["mage"] = open("mage").firstOrNull() ?: 1
        return Castle.HEADS.keys.map { a[it] ?: 0 }
    }

    private fun line(i: Int, r: Map<String, Any?>, act: List<Int>?, q: Player, seats: List<Player>): String {
        @Suppress("UNCHECKED_CAST") val info = r["info"] as? Map<String, Any?> ?: emptyMap()
        @Suppress("UNCHECKED_CAST") val obs = r["obs"] as Map<String, List<Double>>
        @Suppress("UNCHECKED_CAST") val mask = r["mask"] as Map<String, List<Int>>
        val pc = q.properties.combatPulse
        return listOf("A", i, act?.joinToString(",") ?: "-", r["reward"] ?: 0.0, r["terminated"] ?: false, r["truncated"] ?: false,
            info["dealt"] ?: 0, info["taken"] ?: 0, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy, q.settings.runEnergy,
            q.location.x, q.location.y, q.location.z, q.equipment[3]?.id ?: 0, seats.indexOf(Duel.partner(q)), if (pc.isAttacking) seats.indexOf(pc.getVictim()) else -1,
            if (Castle.inGame(q)) 1 else 0, k.hash(obs.values.flatten() + (r["privileged"] as List<Double>)), mask.values.flatten().joinToString(""),
            k.hash((q.inventory.toArray().toList() + q.equipment.toArray().toList()).flatMap { listOf((it?.id ?: 0).toDouble(), (it?.amount ?: 0).toDouble()) })).joinToString(" ")
    }

    /** The game's own line: its clock, score, standards (state, carrier's seat, where one lies), doors, large doors' health,
     *  catapults broken, each tunnel mouth's rocks (2 whole, 1 loosened, 0 cleared). */
    private fun game(seats: List<Player>): String {
        val g = CastleWarsGame
        val flags = CastleWarsTeam.values().joinToString(" ") { t -> "${g.flagState.getValue(t).ordinal} ${g.flagCarrier[t]?.let { seats.indexOf(it) } ?: -1} ${g.droppedAt(t)?.let { "${it.x},${it.y},${it.z}" } ?: "-"}" }
        val doors = CastleWarsTeam.values().joinToString("") { if (Castle.doorOpen(it)) "1" else "0" } +
            CastleWarsTeam.values().joinToString("") { t -> if ((RegionManager.getObject(Castle.SIDE_DOORS.getValue(t))?.id ?: -1) in listOf(CastleWars.saradominSideDoor, CastleWars.zamorakSideDoor)) "0" else "1" }
        val health = CastleWarsTeam.values().joinToString(" ") { t -> "${CastleWarsListeners.doorHealth[Castle.DOORS.getValue(t)[0]] ?: 100}" }
        return "G ${if (g.running) 1 else 0} ${g.ticksLeft} ${g.score.getValue(CastleWarsTeam.SARADOMIN)} ${g.score.getValue(CastleWarsTeam.ZAMORAK)} $flags $doors $health ${CastleWarsTeam.values().joinToString("") { if (Castle.catapultBurning(it)) "2" else if (Castle.catapultBroken(it)) "1" else "0" }} ${(0 until 4).joinToString("") { "${(Castle.rocks(it) * 2).toInt()}" }}"
    }

    @Test fun theCastleWarsContractIsJson() {
        val text = org.json.simple.JSONValue.toJSONString(Castle.contract())
        org.json.simple.parser.JSONParser().parse(text)
        @Suppress("UNCHECKED_CAST") val task = (platform.rl.Space.contract()["tasks"] as List<Map<String, Any?>>).first { it["name"] == "castlewars" }
        if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "castlewars_contract.json").writeText(org.json.simple.JSONValue.toJSONString(mapOf("task" to task, "space" to Castle.contract()))) }
    }

    @Test fun theCastleWarsTicksAreTheGoldenFiles() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        Castle.ready()
        val out = StringBuilder(); // the whole rows, a regen's only, written as they come (the 20 v 20's outgrow the test's heap); not committed
        val full = if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "castlewars_full.txt").bufferedWriter() } else null
        var data = ""
        val debug = if (System.getProperty("cw.did") != null) StringBuilder() else null
        val draws = if (System.getProperty("kernel.draws") != null) StringBuilder() else null // each step's draws (platform.rl.Rolls.draws), for the kernel's KERNEL_DRAWS
        platform.rl.Rolls.draws = draws
        LockstepTest.lockstep { for ((n, game) in GAMES.withIndex()) {
            val names = game.kits.indices.map { "kc$n$it" }
            CastleWarsGame.gameTicks = game.ticks
            draws?.append("g $n 0\n")
            @Suppress("UNCHECKED_CAST")
            var rs = k.tool("env_reset", "players" to names, "task" to "castlewars", "seed" to 11L, "rolls" to ROLLS + n, "kits" to game.kits, "roles" to game.roles)["agents"] as List<Map<String, Any?>>
            if (n == 0) data = data(k.p(names[0]))
            val rng = java.util.Random(6161L + n)
            out.append("castlewars game $n players ${names.size} steps ${game.steps} rolls ${ROLLS + n} ticks ${game.ticks} scarred 1 kits ${game.kits.joinToString(",") { it ?: "-" }}${game.carry?.let { " carry ${it.joinToString(",")}" } ?: ""}${game.roles?.let { " roles ${it.joinToString(",") { r -> r ?: "-" }}" } ?: ""}\n")
            @Suppress("UNCHECKED_CAST")
            for ((i, r) in rs.withIndex()) out.append("I $i ${((r["info"] as Map<String, Any?>)["rolls"] as List<Int>).joinToString(" ")} ${k.p(names[i]).index}\n")
            val seats = names.map { k.p(it) }
            fun emit(acts: List<List<Int>?>) {
                for ((i, nm) in names.withIndex()) { out.append(line(i, rs[i], acts[i], k.p(nm), seats)).append('\n')
                    @Suppress("UNCHECKED_CAST") full?.append((rs[i]["obs"] as Map<String, List<Double>>).values.flatten().plus(rs[i]["privileged"] as List<Double>).joinToString(" ") { it.toFloat().toString() })?.append('\n') }
                out.append(game(seats)).append('\n')
            }
            emit(names.map { null })
            phase.clear()
            // each in the pack's last slots, over what was there (the kits fill their packs)
            game.carry?.forEachIndexed { i, c -> c.split("+").filter { it != "-" }.withIndex().forEach { (j, id) -> k.p(names[i]).inventory.replace(core.game.node.item.Item(id.toInt()), 27 - j) } }
            var done = false
            val styles = IntArray(names.size) { 1 + rng.nextInt(3) }
            try {
                repeat(game.steps) { step ->
                    if (step % 40 == 0) for (i in names.indices) styles[i] = 1 + rng.nextInt(3)
                    val acts = names.indices.map { i -> if (done) null else role(n, i, names.size).let { r -> plan(rs[i], rng, game.noise, if (r == 8) 1 else styles[i], r) } }
                    draws?.append("g $n ${step + 1}\n")
                    @Suppress("UNCHECKED_CAST")
                    rs = k.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                    done = rs.any { it["terminated"] == true || it["truncated"] == true }
                    @Suppress("UNCHECKED_CAST") if (debug != null) for ((i, r) in rs.withIndex()) debug.append("$n ${step + 1} $i ${(r["info"] as? Map<String, Any?>)?.get("did")}\n")
                    emit(acts)
                }
            } finally { k.tool("env_logout", "players" to names); platform.rl.Lockstep.step(2) } // the logouts land before the next war logs in: its seats take the freed indices in seat order, the kernel's tick order
        } }
        full?.close()
        debug?.let { File(KernelGoldenTest.dir, "castlewars_did.txt").writeText(it.toString()) } // what each act did (-Dcw.did), not committed
        platform.rl.Rolls.draws = null
        draws?.let { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "castlewars_draws.txt").writeText(it.toString()) } // not committed
        k.hold("castlewars.txt", out.toString())
        k.hold("castlewars_data.txt", data)
    }

    private fun flags(z: Int, x: Int, y: Int) = RegionManager.getClippingFlag(z, x, y) to RegionManager.getProjectileFlag(z, x, y)

    /** The arena's data before any game moves a door: the items, the ground, each door's change of it, the stairs. */
    private fun data(p: Player): String {
        val out = StringBuilder()
        for (id in listOf(CastleWars.saradominTeamHoodedCloak, CastleWars.zamorakTeamHoodedCloak, CastleWars.saradominTeamHood, CastleWars.zamorakTeamHood,
                CastleWars.saradominFlag, CastleWars.zamorakFlag, CastleWars.cwBandages, CastleWars.cwTicket, CastleWars.cwToolkit, CastleWars.cwRock, CastleWars.cwExplosivePotion, CastleWars.cwClimbingRope, CastleWars.cwBarricade, org.rs09.consts.Items.BRONZE_PICKAXE_1265,
                org.rs09.consts.Items.TINDERBOX_590, org.rs09.consts.Items.BUCKET_1925, org.rs09.consts.Items.BUCKET_OF_WATER_1929) +
                // the role kits' pieces the duel kits' tables lack (and theirs again: one line each is the kernel's)
                Castle.ROLES.roles.flatMap { r -> r.kit.sets.flatten() + r.kit.items + listOfNotNull(r.kit.ammo?.first) }.distinct().sorted()
                    .filter { it !in listOf(org.rs09.consts.Items.BRONZE_PICKAXE_1265, org.rs09.consts.Items.TINDERBOX_590, org.rs09.consts.Items.BUCKET_OF_WATER_1929) }) {
            out.append(k.itemLine(id)).append('\n')
            // its weight (the run's drain), as scripted_data.txt's more lines have it
            val d = core.cache.def.impl.ItemDefinition.forId(id); val rw = core.game.node.entity.combat.equipment.RangeWeapon.get(id)
            out.append("more $id ${d.getConfiguration(core.game.system.config.ItemConfigParser.WEIGHT, 0.0)} ${rw?.ammunition?.joinToString(",")?.ifEmpty { "-" } ?: "-"} " +
                "${core.game.node.entity.combat.equipment.WeaponInterface.getWeaponInterface(core.game.node.item.Item(id)).interfaceId} ${if (d.getConfiguration(core.game.system.config.ItemConfigParser.HAS_SPECIAL, false)) 1 else 0} ${d.maleWornModelId1}\n")
        }
        // each floor's box, then the tunnels' band under the field (y 9472-9535 on plane 0) at kernel y - 5920 (after floor 3's)
        val bands = (0..3).map { z -> Triple(z, Y0, 128 * z) } + Triple(0, TY0, -TSHIFT)
        for ((z, y0, dy) in bands) for (x in X0 until X1) {
            val y1 = if (y0 == TY0) TY0 + 64 else Y1
            var y = y0
            while (y < y1) {
                val f = flags(z, x, y)
                var end = y
                while (end < y1 - 1 && flags(z, x, end + 1) == f) end++
                if (f.first != 0 || f.second != 0) out.append("g $x ${y + dy} ${end + dy} ${Integer.toHexString(f.first)} ${Integer.toHexString(f.second)}\n")
                y = end + 1
            }
        }
        // the tiles with landscape (RegionManager.isLandscape: where a random walkable tile may fall), runs up each column
        for ((z, y0, dy) in bands) for (x in X0 until X1) {
            val y1 = if (y0 == TY0) TY0 + 64 else Y1
            var y = y0
            while (y < y1) {
                val land = RegionManager.isLandscape(Location(x, y, z))
                var end = y
                while (end < y1 - 1 && RegionManager.isLandscape(Location(x, end + 1, z)) == land) end++
                if (land) out.append("l $x ${y + dy} ${end + dy}\n")
                y = end + 1
            }
        }
        // each door's opening: the tiles whose flags it changes, open (large doors as the listener's handleDoor, side doors as its Unlock)
        val doors = listOf<Pair<Location, () -> Unit>>(
            Castle.DOORS.getValue(CastleWarsTeam.SARADOMIN)[0] to { DoorActionHandler.handleDoor(p, RegionManager.getObject(Castle.DOORS.getValue(CastleWarsTeam.SARADOMIN)[0])!!) },
            Castle.DOORS.getValue(CastleWarsTeam.ZAMORAK)[0] to { DoorActionHandler.handleDoor(p, RegionManager.getObject(Castle.DOORS.getValue(CastleWarsTeam.ZAMORAK)[0])!!) },
            Castle.SIDE_DOORS.getValue(CastleWarsTeam.SARADOMIN) to { CastleWarsListeners.openSideDoor(RegionManager.getObject(Castle.SIDE_DOORS.getValue(CastleWarsTeam.SARADOMIN))!!) },
            Castle.SIDE_DOORS.getValue(CastleWarsTeam.ZAMORAK) to { CastleWarsListeners.openSideDoor(RegionManager.getObject(Castle.SIDE_DOORS.getValue(CastleWarsTeam.ZAMORAK))!!) })
        for ((d, pair) in doors.withIndex()) {
            val (at, open) = pair
            val box = (-3..3).flatMap { dx -> (-3..3).map { dy -> Location(at.x + dx, at.y + dy, 0) } }
            val before = box.map { flags(0, it.x, it.y) }
            open()
            for ((j, l) in box.withIndex()) { val f = flags(0, l.x, l.y); if (f != before[j]) out.append("d $d ${l.x} ${l.y} ${Integer.toHexString(f.first)} ${Integer.toHexString(f.second)}\n") }
            CastleWarsListeners.resetScenery()
            if (d < 2) (-2..2).flatMap { dx -> (-2..2).map { dy -> at.transform(dx, dy, 0) } }.firstNotNullOfOrNull { l -> RegionManager.getObject(l)?.takeIf { it.id in CastleWars.largeDoorsOpen } }?.let { DoorActionHandler.handleDoor(p, it) }
            // shut again, a door can leave the ground changed (Zamorak's side door's lock leaves a flag behind): what it leaves
            for ((j, l) in box.withIndex()) { val f = flags(0, l.x, l.y); if (f != before[j]) out.append("e $d ${l.x} ${l.y} ${Integer.toHexString(f.first)} ${Integer.toHexString(f.second)}\n") }
        }
        // each stand emptied (CastleWarsGame.takeFlag's swap): the tiles whose flags it changes
        for (t in CastleWarsTeam.values()) {
            val at = t.standLocation
            val box = (-1..1).flatMap { dx -> (-1..1).map { dy -> Location(at.x + dx, at.y + dy, at.z) } }
            val before = box.map { flags(at.z, it.x, it.y) }
            val stand = RegionManager.getObject(at)!!
            val empty = Scenery(t.emptyStand, at, stand.type, stand.rotation).also { SceneryBuilder.replace(stand, it) }
            for ((j, l) in box.withIndex()) { val f = flags(at.z, l.x, l.y); if (f != before[j]) out.append("s ${t.ordinal} ${l.x} ${l.y + 128 * l.z} ${Integer.toHexString(f.first)} ${Integer.toHexString(f.second)}\n") }
            SceneryBuilder.replace(empty, Scenery(t.stand, at, stand.type, stand.rotation))
            // a dropped standard (CastleWarsGame.dropFlag's scenery, type 10): the flags it adds about its tile, on open ground
            val mid = Location(2400, 3104, 0)
            val near = (-1..1).flatMap { dx -> (-1..1).map { dy -> Location(mid.x + dx, mid.y + dy, 0) } }
            val clear = near.map { flags(0, it.x, it.y) }
            val dropped = SceneryBuilder.add(Scenery(t.droppedFlag, mid, 10, 0))
            for ((j, l) in near.withIndex()) { val f = flags(0, l.x, l.y); if (f != clear[j]) out.append("f ${t.ordinal} ${l.x - mid.x} ${l.y - mid.y} ${Integer.toHexString(f.first and clear[j].first.inv())} ${Integer.toHexString(f.second and clear[j].second.inv())}\n") }
            SceneryBuilder.remove(dropped)
        }
        // the castles' supply tables: the team (by the arena's half), the item a take gives, the table's tile and id
        for (z in 0..3) for (x in 2368..2431) for (y in 3072..3135) {
            val o = RegionManager.getObject(Location(x, y, z)) ?: continue
            CastleWars.cwTableItemRewardMap[o.id]?.let { out.append("table ${if (x >= 2400) 0 else 1} $it $x $y $z ${o.id}\n") }
            if (z == 0 && o.id in CastleWars.catapults) out.append("catapult ${if (x >= 2400) 0 else 1} $x $y ${o.id} ${o.sizeX} ${o.sizeY}\n")
        }
        // the battlements a rope goes over (any of the loc's types): the side, the tile (kernel y), its rotation, type and id
        for (z in 0..3) for (x in 2368..2431) for (y in 3072..3135) for (id in CastleWars.cwCastleBattlementsMap.keys)
            RegionManager.getObject(x, y, z, id)?.let { o -> out.append("battlements ${if (x >= 2400) 0 else 1} $x ${y + 128 * z} ${o.rotation} ${o.type} ${o.id}\n") }
        // a rope set over battlements (the listener's swap and its rope): the tiles whose flags it changes, if any
        for (at in listOf(Location(2413, 3080, 0), Location(2386, 3127, 0))) {
            val wall = RegionManager.getObject(at.x, at.y, 0, if (at.x >= 2400) 4446 else 4447)!!
            val box = (-1..1).flatMap { dx -> (-1..1).map { dy -> at.transform(dx, dy, 0) } }
            val before = box.map { flags(0, it.x, it.y) }
            val swapped = Scenery(CastleWars.cwCastleBattlementsMap.getValue(wall.id), wall.location, wall.type, wall.rotation).also { SceneryBuilder.replace(wall, it) }
            val rope = SceneryBuilder.add(Scenery(CastleWars.cwCastleClimbingRope, wall.location, 4, wall.direction.toInteger()))
            for ((j, l) in box.withIndex()) { val f = flags(0, l.x, l.y); if (f != before[j]) out.append("rope ${l.x} ${l.y} ${Integer.toHexString(f.first)} ${Integer.toHexString(f.second)}\n") }
            SceneryBuilder.remove(rope); SceneryBuilder.replace(swapped, Scenery(wall.id, wall.location, wall.type, wall.rotation))
        }
        // a barricade's stats (CastleWarsBarricade: an NPC): its hitpoints, magic level and magic defence bonus, its death's ticks
        run {
            val b = content.minigame.castlewars.CastleWarsBarricade.spawn(CastleWarsTeam.SARADOMIN, Location(2400, 3104, 0))
            val ticks = b.properties.deathAnimation.duration.let { if (it < 1 || it > 30) 6 else it }
            out.append("barricade ${b.skills.lifepoints} ${b.skills.getLevel(core.game.node.entity.skill.Skills.MAGIC)} ${b.properties.bonuses[core.game.node.entity.combat.equipment.WeaponInterface.BONUS_MAGIC + 5]} $ticks " +
                "${if (b.definition.hasAttackOption()) 1 else 0}\n")
            b.clear()
        }
        // the ladders and trapdoors (except the routed flag stairs): each with its options and where each climb lands, the tunnels' band
        // under the field (y 9472-9535 on plane 0) at kernel y = y - 5920
        fun ky(l: Location) = if (l.y > 9000) l.y - 5920 else l.y + 128 * l.z
        for (z in 0..3) for (x in 2368..2431) for (y in (3072..3135) + (if (z == 0) (9472..9535) else IntRange.EMPTY)) {
            val o = RegionManager.getObject(Location(x, y, z)) ?: continue
            if (Castle.STAIRS.values.any { stairs -> stairs.any { it.at == o.location } }) continue
            val opts = o.definition.options?.filterNotNull()?.map { it.lowercase() }?.filter { it.startsWith("climb") } ?: continue
            for (opt in opts) {
                val end = when (opt) { "climb-up" -> ClimbActionHandler.getLadder(o, false); "climb-down" -> ClimbActionHandler.getLadder(o, true); else -> null }
                val dest = core.game.global.action.SpecialLadders.getDestination(o.location) ?: end?.let { ClimbActionHandler.getDestination(it) }
                out.append("climb $x ${ky(o.location)} ${o.id} $opt ${dest?.let { "${it.x} ${ky(it)}" } ?: "- -"}\n")
            }
        }
        // the tunnels' mouths: each one's rocks (its loc, type and rotation), and the tiles whose flags change (absolute) when
        // they are loosened (1: an explosive potion's swap), cleared (2) or brought down by a collapse (3: the listener adds rocks
        // of type 10, rotation 0, so where the map's differ the ground does)
        for ((k, at) in CastleWars.rockSites.withIndex()) {
            val o = RegionManager.getObject(at)!!
            out.append("rock $k ${at.x} ${at.y - TSHIFT} ${o.id} ${o.type} ${o.rotation}\n")
            val box = (-2..2).flatMap { dx -> (-2..2).map { dy -> at.transform(dx, dy, 0) } }
            val before = box.map { flags(0, it.x, it.y) }
            fun changes(state: Int) { for ((j, l) in box.withIndex()) { val f = flags(0, l.x, l.y); if (f != before[j]) out.append("r $k $state ${l.x} ${l.y - TSHIFT} ${Integer.toHexString(f.first)} ${Integer.toHexString(f.second)}\n") } }
            val loose = Scenery(CastleWars.tunnelRocksWeakened, at, o.type, o.rotation).also { SceneryBuilder.replace(o, it) }
            changes(1)
            SceneryBuilder.replace(loose, Scenery(o.id, at, o.type, o.rotation))
            SceneryBuilder.remove(RegionManager.getObject(at)!!)
            changes(2)
            val down = SceneryBuilder.add(Scenery(CastleWars.tunnelRocks, at, 10, 0))
            changes(3)
            SceneryBuilder.remove(down); SceneryBuilder.add(Scenery(o.id, at, o.type, o.rotation))
            org.junit.jupiter.api.Assertions.assertEquals(before, box.map { flags(0, it.x, it.y) }, "mouth $k's rocks back as they were")
        }
        // the cave walls (Collapse): each one's tile (kernel y), type, rotation and size
        for (x in X0 until X1) for (y in TY0 until TY0 + 64) RegionManager.getObject(x, y, 0, CastleWars.caveWall)?.let { o ->
            out.append("wall $x ${y - TSHIFT} ${o.type} ${o.rotation} ${o.sizeX} ${o.sizeY}\n") }
        // the bronze pickaxe's tier (SkillingTool's ordinal, the mining roll's) and the kits' Mining
        out.append("pickaxe ${org.rs09.consts.Items.BRONZE_PICKAXE_1265} ${content.data.skill.SkillingTool.BRONZE_PICKAXE.ordinal} ${core.api.getStatLevel(p, core.game.node.entity.skill.Skills.MINING)}\n")
        // each catapult broken (an explosive potion's swap): the tiles whose flags it changes
        for (t in CastleWarsTeam.values()) {
            val c = (-3..3).flatMap { dx -> (-3..3).map { dy -> t.catapult.transform(dx, dy, 0) } }.firstNotNullOf { l -> RegionManager.getObject(l)?.takeIf { it.id in CastleWars.catapults && it.location == l } }
            val box = (-2..4).flatMap { dx -> (-2..4).map { dy -> c.location.transform(dx, dy, 0) } }
            val before = box.map { flags(0, it.x, it.y) }
            val broken = Scenery(if (c.id == 4381) 4385 else 4386, c.location, c.type, c.rotation).also { SceneryBuilder.replace(c, it) }
            for ((j, l) in box.withIndex()) { val f = flags(0, l.x, l.y); if (f != before[j]) out.append("k ${t.ordinal} ${l.x} ${l.y} ${Integer.toHexString(f.first)} ${Integer.toHexString(f.second)}\n") }
            SceneryBuilder.replace(broken, Scenery(c.id, c.location, c.type, c.rotation))
        }
        // each catapult set alight (a tinderbox's swap): the tiles whose flags it changes
        for (t in CastleWarsTeam.values()) {
            val c = RegionManager.getObject(t.catapult)!!
            val box = (-2..4).flatMap { dx -> (-2..4).map { dy -> c.location.transform(dx, dy, 0) } }
            val before = box.map { flags(0, it.x, it.y) }
            val burning = Scenery(if (c.id == 4381) 4904 else 4905, c.location, c.type, c.rotation).also { SceneryBuilder.replace(c, it) }
            for ((j, l) in box.withIndex()) { val f = flags(0, l.x, l.y); if (f != before[j]) out.append("kb ${t.ordinal} ${l.x} ${l.y} ${Integer.toHexString(f.first)} ${Integer.toHexString(f.second)}\n") }
            SceneryBuilder.replace(burning, Scenery(c.id, c.location, c.type, c.rotation))
        }
        // the castles' taps (a bucket filled) and the field's stepping stones (Jump-to): each loc's tile, type, rotation and size
        for (z in 0..3) for (x in 2368..2431) for (y in 3072..3135) for (id in listOf(CastleWars.castleWaterTap, CastleWars.cwSteppingStones))
            RegionManager.getObject(x, y, z, id)?.let { o -> out.append("${if (id == CastleWars.castleWaterTap) "tap" else "stone"} $x ${y + 128 * z} ${o.type} ${o.rotation} ${o.sizeX} ${o.sizeY}\n") }
        // the role table (Roles.lines: each role and its kit's name, the team mixes) and each role's kit as the kernel's
        // duel.rs must define it: name, levels (attack, defence, strength, hitpoints, ranged, prayer, magic), each set, the
        // carried items, food and combo food with their counts, the potion kinds' counts, the boosts' prayers, Eagle Eye,
        // Mystic Might, Smite, the ammunition (0 none), runes, the Ancient book
        out.append(platform.rl.Roles.lines(Castle.ROLES))
        for (r in Castle.ROLES.roles) {
            val b = r.kit
            fun ids(l: List<Int>) = l.joinToString(",").ifEmpty { "-" }
            val lv = listOf("Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic").joinToString(",") { "${b.stats[it]}" }
            out.append("rolekit ${b.name} $lv ${(0 until 4).joinToString(" ") { ids(b.sets.getOrElse(it) { emptyList() }) }} ${ids(b.items)} ${b.food} ${b.foods} ${b.combo} ${b.combos} " +
                "${b.potions.joinToString(",") { "${it.second}" }} ${ids(b.boosts.map { it.ordinal })} ${if (core.game.node.entity.player.link.prayer.PrayerType.EAGLE_EYE in b.styleBoosts) 1 else 0} " +
                "${if (core.game.node.entity.player.link.prayer.PrayerType.MYSTIC_MIGHT in b.styleBoosts) 1 else 0} ${if (b.smite) 1 else 0} ${b.ammo?.first ?: 0} ${if (b.runes.isEmpty()) 0 else 1} ${if (b.spellbook == "ancient") 1 else 0}\n")
        }
        // the floors' respawning items (Castle.SPAWNS' order): the item, its tile and its respawn's ticks in this world
        for (s in Castle.SPAWNS) out.append("spawn ${s.id} ${s.location.x} ${s.location.y} ${s.location.z} ${s.respawnDuration}\n")
        // each stair's candidates in ClimbActionHandler.getDestination's order (the first a teleport may land on and the way
        // out of it open wins: a dropped standard on one moves it): its tile and the way's traversal flags; the front is the
        // stair's own (where a click walks to), the landing the stair's other end (none for a special ladder's fixed one)
        val traversal = core.game.world.map.Direction::class.java.getDeclaredField("traversal").apply { isAccessible = true }
        fun candidates(kind: String, t: CastleWarsTeam, j: Int, o: Scenery) {
            var sx = o.definition.sizeX; var sy = o.definition.sizeY
            if (o.rotation % 2 != 0) sx = sy.also { sy = sx }
            var dir = core.game.world.map.Direction.forWalkFlag(o.definition.walkingFlag, o.rotation)
                ?: listOf(core.game.world.map.Direction.SOUTH, core.game.world.map.Direction.EAST, core.game.world.map.Direction.NORTH, core.game.world.map.Direction.WEST)[o.rotation]
            repeat(4) {
                val ls = if (dir.toInteger() % 2 != 0) { val x = if (dir.stepX > 0) dir.stepX * sx else dir.stepX; (0 until sy).map { y -> o.location.transform(x, y, 0) } }
                    else { val y = if (dir.stepY > 0) dir.stepY * sy else dir.stepY; (0 until sx).map { x -> o.location.transform(x, y, 0) } }
                val mask = (traversal.get(dir) as IntArray).fold(0) { m, f -> m or f }
                for (l in ls) out.append("$kind ${t.ordinal} $j ${l.x} ${l.y} ${l.z} ${Integer.toHexString(mask)}\n")
                dir = core.game.world.map.Direction.get((dir.toInteger() + 1) % 4)
            }
        }
        for (t in CastleWarsTeam.values()) for ((j, s) in Castle.STAIRS.getValue(t).withIndex()) {
            candidates("front", t, j, s.scenery()!!)
            if (core.game.global.action.SpecialLadders.getDestination(s.at) == null) candidates("land", t, j, ClimbActionHandler.getLadder(s.scenery()!!, !s.up)!!)
        }
        for (t in CastleWarsTeam.values()) for ((j, s) in Castle.STAIRS.getValue(t).withIndex()) {
            val f = s.front(); val d = s.dest()
            out.append("stair ${t.ordinal} $j ${s.at.x} ${s.at.y} ${s.at.z} ${f.x} ${f.y} ${f.z} ${d.x} ${d.y} ${d.z}\n")
        }
        for (t in CastleWarsTeam.values()) for (b in Castle.BARRIERS.getValue(t)) out.append("barrier ${t.ordinal} ${b.x} ${b.y} ${b.z} ${RegionManager.getObject(b)!!.rotation}\n")
        return out.toString()
    }
}
