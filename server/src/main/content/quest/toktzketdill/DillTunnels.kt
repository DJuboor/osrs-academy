package content.quest.toktzketdill

import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_KILLED
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_REPAIRED
import content.quest.toktzketdill.TokTzKetDill.Companion.CHAMBER
import content.quest.toktzketdill.TokTzKetDill.Companion.CHAMBER_ARRIVE
import content.quest.toktzketdill.TokTzKetDill.Companion.CITY_CRACK_OUTSIDE
import content.quest.toktzketdill.TokTzKetDill.Companion.DILL
import content.quest.toktzketdill.TokTzKetDill.Companion.DILL_BROKEN
import content.quest.toktzketdill.TokTzKetDill.Companion.FIRE_MONSTER
import content.quest.toktzketdill.TokTzKetDill.Companion.HUR_BREKT
import content.quest.toktzketdill.TokTzKetDill.Companion.KILLED
import content.quest.toktzketdill.TokTzKetDill.Companion.LAVA_MONSTER
import content.quest.toktzketdill.TokTzKetDill.Companion.PILLAR
import content.quest.toktzketdill.TokTzKetDill.Companion.TREATED_PLANK
import content.quest.toktzketdill.TokTzKetDill.Companion.TUNNEL_1
import content.quest.toktzketdill.TokTzKetDill.Companion.TUNNEL_2
import content.quest.toktzketdill.TokTzKetDill.Companion.TUNNEL_3
import content.quest.toktzketdill.TokTzKetDill.Companion.stage
import content.data.skill.SkillingTool
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/**
 * The tunnels under TzHaar City: map square 8280 (2048-2111 x 5632-5695), one tunnel on each of planes 0, 1 and 2. The
 * map holds every cave-in already damaged and nothing repaired, so each visit is the player's own copy of the square
 * (rule M3: a pillar one player places never blocks another). What a player has repaired is kept by source tile in
 * [ATTR_REPAIRED] and put back into each new copy, so leaving to bank loses nothing.
 *
 * Damage comes in three grades for walls (31241 not too bad, 31243 bad, 31245 very bad) and three for floor cave-ins
 * (31251 not too bad, 31253 bad, 31254 very bad); Ket-Grol's rule is that cramped spaces (walls) take a pillar only
 * when very bad and open spaces (floors) take planks only when the damage is light. Each wall tile takes one plank or
 * a pair of tiles one pillar; a light cave-in takes two planks. That gives the walkthrough's counts exactly: 6 planks
 * and 4 pillars, 6 and 6, 2 and 7. The wrong material costs 4-10 life points (2009 snapshot); so does mining a
 * collapsed tunnel before its tunnel is shored up.
 *
 * The second tunnel's fire monster and the third's two lava monsters and fire monster wait across lava streams: the
 * stepping stones refuse while one lives. Fire monsters take only magic, lava monsters only ranged (2009 snapshot),
 * and both attack with magic.
 */
object DillTunnels {
    const val REGION = 8280
    private val SOURCE_BASE: Location = Location.create(2048, 5632, 0)
    const val LOGOUT = "toktz-tunnels"
    const val ATTR_RUN = "toktz:run"
    const val ATTR_OWNER = "toktz:owner"
    const val ATTR_ARMOUR = "toktz:armour"
    const val ATTR_ROCK = "/save:toktz:rock-pushed"
    /** What the tunnel the player is in wants next, for the quest guide: [NEXT_ROCK] to [NEXT_MINE]. */
    const val ATTR_NEXT = "toktz:next"
    const val NEXT_ROCK = 1; const val NEXT_REPAIR = 2; const val NEXT_FIRE = 3; const val NEXT_LAVA = 4; const val NEXT_STONES = 5; const val NEXT_MINE = 6
    const val NEXT_HIDDEN = 7     // the lava monster only the side tunnel reaches, before the gap's pillar shuts that off

    val WALLS = intArrayOf(31241, 31243, 31245)
    val CAVE_INS = intArrayOf(31251, 31253, 31254)
    const val STONE_PILLAR = 31248
    const val COLLAPSED_1 = 31238
    const val COLLAPSED_2 = 31239
    const val COLLAPSED_3 = 31240
    const val BACK_2 = 31288
    const val BACK_3 = 31290
    const val CRACK = 9358
    val STEPPING_STONES = intArrayOf(31214, 31215, 31216)
    const val ROCK = 31255
    private val ROCK_AT: Location = Location.create(2078, 5662, 0)

    /** Where each tunnel is entered, by source tile. */
    val ARRIVE = arrayOf(Location.create(2078, 5674, 0), Location.create(2064, 5663, 1), Location.create(2091, 5650, 2))
    /** Beside each tunnel's collapsed far end, where the way back from the next one leads. */
    val BESIDE_EXIT = arrayOf(Location.create(2093, 5662, 0), Location.create(2076, 5680, 1), Location.create(2057, 5677, 2))

    class Spot(val z: Int, val id: Int, vararg val tiles: Location) {
        val wall get() = id in WALLS
        /** Pillars for very bad walls and for bad or very bad cave-ins. */
        val pillar get() = id == 31245 || id == 31253 || id == 31254
        val key get() = tiles.joinToString(",") { key(it) }
    }

    private fun t(x: Int, y: Int, z: Int) = Location.create(x, y, z)
    fun key(l: Location) = "${l.z}:${l.x}:${l.y}"

    /** Every damaged place, as the map has it: walls in pairs of tiles two apart, cave-ins one object each. */
    val SPOTS = listOf(
        Spot(0, 31241, t(2077, 5673, 0), t(2079, 5673, 0)), Spot(0, 31243, t(2066, 5658, 0), t(2068, 5658, 0)),
        Spot(0, 31245, t(2083, 5650, 0), t(2083, 5652, 0)), Spot(0, 31245, t(2089, 5658, 0), t(2091, 5658, 0)),
        Spot(0, 31251, t(2089, 5651, 0)), Spot(0, 31253, t(2074, 5664, 0)), Spot(0, 31254, t(2076, 5658, 0)),
        Spot(1, 31243, t(2080, 5644, 1), t(2080, 5646, 1)), Spot(1, 31243, t(2087, 5671, 1), t(2087, 5673, 1)),
        Spot(1, 31245, t(2073, 5650, 1), t(2075, 5650, 1)), Spot(1, 31245, t(2083, 5650, 1), t(2085, 5650, 1)),
        Spot(1, 31245, t(2084, 5676, 1), t(2084, 5678, 1)),
        Spot(1, 31251, t(2076, 5659, 1)), Spot(1, 31253, t(2071, 5673, 1)), Spot(1, 31254, t(2072, 5677, 1)), Spot(1, 31254, t(2084, 5672, 1)),
        Spot(2, 31245, t(2055, 5658, 2), t(2057, 5658, 2)), Spot(2, 31245, t(2059, 5649, 2), t(2061, 5649, 2)),
        Spot(2, 31245, t(2068, 5661, 2), t(2070, 5661, 2)), Spot(2, 31245, t(2069, 5640, 2), t(2069, 5642, 2)),
        Spot(2, 31245, t(2071, 5645, 2), t(2073, 5645, 2)), Spot(2, 31245, t(2083, 5650, 2), t(2083, 5652, 2)),
        Spot(2, 31251, t(2059, 5663, 2)), Spot(2, 31254, t(2072, 5653, 2))
    )

    /**
     * The monsters across the lava, by bit in [ATTR_KILLED]: tunnel (plane), id and source tile. No source gives their
     * tiles; each is chosen at the lava's edge, within a bow's seven tiles of where a player can stand.
     */
    class Guard(val bit: Int, val z: Int, val id: Int, val at: Location)
    val GUARDS = listOf(
        Guard(0, 1, FIRE_MONSTER, t(2074, 5671, 1)),
        Guard(1, 2, LAVA_MONSTER, t(2078, 5672, 2)),
        Guard(2, 2, FIRE_MONSTER, t(2081, 5673, 2)),
        Guard(3, 2, LAVA_MONSTER, t(2069, 5671, 2)) // behind the rock, reached from the dead-end side tunnel
    )
    /** The lava monster behind the rock, by its bit. */
    const val HIDDEN = 3
    /** Each tunnel's stepping stones: the line of stones and the two banks. */
    class Crossing(val z: Int, val near: Location, val far: Location)
    val CROSSINGS = listOf(Crossing(1, t(2074, 5665, 1), t(2074, 5669, 1)), Crossing(2, t(2079, 5666, 2), t(2079, 5670, 2)))

    /** The third tunnel's cave-in in a passage one tile wide, the only way to its west: a pillar there shuts it. */
    val GAP: Location = t(2072, 5653, 2)
    /** Whether [src] is in the part of the third tunnel the gap shuts off: all of its west, up to the lava. */
    fun beyondGap(src: Location) = src.z == GAP.z && src.y < 5667 && (src.x < 2071 && src.y >= 5648 || src.x < 2075 && src.y > GAP.y)

    /** The lair: no map square in the cache holds it, so the fight is in the player's copy of the third tunnel's east end. */
    val LAIR_ARRIVE: Location = t(2091, 5650, 2)
    val LAIR_DILL: Location = t(2086, 5655, 2)
    val LAIR_EXIT: Location = Location.create(2509, 5212, 0)

    class Run(val base: Location, val borders: ZoneBorders) {
        val npcs = ArrayList<NPC>()
        var dill: NPC? = null
        var lair = false
        fun local(source: Location): Location = base.transform(source.x - SOURCE_BASE.x, source.y - SOURCE_BASE.y, source.z)
        fun source(local: Location): Location = Location.create(local.x - base.x + SOURCE_BASE.x, local.y - base.y + SOURCE_BASE.y, local.z)
    }

    fun current(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)
    fun repaired(player: Player): MutableSet<String> = getAttribute(player, ATTR_REPAIRED, "").split(';').filter { it.isNotEmpty() }.toMutableSet()
    private fun saveRepaired(player: Player, set: Set<String>) = setAttribute(player, ATTR_REPAIRED, set.joinToString(";"))
    fun killed(player: Player, bit: Int) = getAttribute(player, ATTR_KILLED, 0) and (1 shl bit) != 0

    private var zoneConfigured = false

    private fun open(player: Player): Run {
        end(player, null)
        val region = DynamicRegion.create(REGION)
        if (!zoneConfigured) { ZoneBuilder.configure(TunnelZone); zoneConfigured = true }
        TunnelZone.registerRegion(region.id)
        val run = Run(region.baseLocation, region.borders)
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, LOGOUT) { p -> end(p, null); p.location = CITY_CRACK_OUTSIDE }
        val done = repaired(player)
        for (spot in SPOTS) for (tile in spot.tiles) if (key(tile) in done) showRepair(run, spot, tile)
        if (getAttribute(player, ATTR_ROCK, 0) != 0) getScenery(run.local(ROCK_AT))?.let { removeScenery(it) }
        return run
    }

    /** Through the crack: straight to the furthest tunnel reached. */
    fun enterFromCity(player: Player) {
        val cave = when (stage(player)) { TUNNEL_1 -> 0; TUNNEL_2 -> 1; else -> 2 }
        val run = open(player)
        TokTzKetDill.unlockMusic(player, "Dillo-gence is Key")
        enterCave(player, run, cave, ARRIVE[cave])
    }

    private fun enterCave(player: Player, run: Run, cave: Int, at: Location) {
        for (npc in run.npcs) if (npc.isActive) npc.clear()
        run.npcs.clear()
        for (g in GUARDS) if (g.z == cave && !killed(player, g.bit)) run.npcs.add(spawn(player, g.id, run.local(g.at)))
        teleport(player, run.local(at))
        runWorldTask(2) { mark(player) }
    }

    private fun spawn(player: Player, id: Int, at: Location): NPC {
        val npc = NPC(id, at)
        npc.isWalks = false
        npc.isRespawn = false
        npc.init()
        setAttribute(npc, ATTR_OWNER, player.username)
        return npc
    }

    fun end(player: Player, to: Location?) {
        val run = current(player)
        if (run != null) {
            removeAttribute(player, ATTR_RUN)
            clearLogoutListener(player, LOGOUT)
            for (npc in run.npcs) if (npc.isActive) npc.clear()
            run.dill?.let { if (it.isActive) it.clear() }
        }
        if (to != null) teleport(player, to)
    }

    /** The rock across the first tunnel, just inside the crack: pushed aside once, it stays aside. */
    fun pushRock(player: Player, rock: Scenery): Boolean {
        if (current(player) == null) return false
        animate(player, 3065)
        setAttribute(player, ATTR_ROCK, 1)
        removeScenery(rock)
        sendMessage(player, "You push the rock out of your way.")
        mark(player)
        return true
    }

    private fun across(src: Location): Boolean = CROSSINGS.any { it.z == src.z && src.y >= it.far.y }

    /** The damage still to repair on the player's side of the lava. */
    fun here(player: Player, run: Run): List<Spot> {
        val src = run.source(player.location); val done = repaired(player)
        return SPOTS.filter { s -> s.z == src.z && across(s.tiles[0]) == across(src) && s.tiles.any { key(it) !in done } }
    }

    private fun mark(player: Player) {
        val run = current(player) ?: return
        val src = run.source(player.location)
        val alive = run.npcs.filter { it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) }
        setAttribute(player, ATTR_NEXT, when {
            src.z == 0 && getAttribute(player, ATTR_ROCK, 0) == 0 -> NEXT_ROCK
            src.z == GAP.z && !across(src) && !killed(player, HIDDEN) && here(player, run).all { GAP in it.tiles } -> NEXT_HIDDEN
            here(player, run).isNotEmpty() -> NEXT_REPAIR
            across(src) || CROSSINGS.none { it.z == src.z } -> NEXT_MINE
            alive.any { it.id == FIRE_MONSTER } -> NEXT_FIRE
            alive.isNotEmpty() -> NEXT_LAVA
            else -> NEXT_STONES
        })
    }

    private fun spotAt(source: Location): Spot? = SPOTS.firstOrNull { s -> s.tiles.any { it == source } }

    private fun showRepair(run: Run, spot: Spot, tile: Location) {
        val obj = getScenery(run.local(tile)) ?: return
        when {
            spot.pillar -> replaceScenery(obj, STONE_PILLAR, -1)
            spot.wall -> replaceScenery(obj, if (spot.id == 31241) 31242 else 31244, -1)
            else -> removeScenery(obj)
        }
    }

    /** A plank or pillar used on damage: the right material shores it up, the wrong one brings rubble down. */
    fun repair(player: Player, used: Item, target: Scenery): Boolean {
        val run = current(player) ?: return false
        val src = run.source(target.location)
        val spot = spotAt(src) ?: return false
        val pillar = used.id == PILLAR
        if (pillar != spot.pillar) {
            sendMessage(player, "That was the wrong material for this damage! Rubble falls from above.")
            impact(player, RandomFunction.random(4, 11))
            return true
        }
        if (pillar && spot.tiles.any { run.local(it) == player.location }) {
            sendMessage(player, "You can't put a pillar where you are standing.")
            return true
        }
        val planks = if (!spot.wall) 2 else 1
        if (!pillar && amountInInventory(player, TREATED_PLANK) < planks) {
            sendMessage(player, "You need $planks treated planks to shore up this cave-in.")
            return true
        }
        if (!removeItem(player, Item(used.id, if (pillar) 1 else planks))) return true
        animate(player, 898)
        val done = repaired(player)
        // a pillar holds the whole stretch; a plank the one tile it is used on
        val tiles = if (pillar || !spot.wall) spot.tiles.toList() else listOf(src)
        for (tile in tiles) { done.add(key(tile)); showRepair(run, spot, tile) }
        saveRepaired(player, done)
        sendMessage(player, if (pillar) "You put a stone pillar in place to hold up the ${if (spot.wall) "wall" else "roof"}." else "You fix the treated planks in place.")
        if (caveDone(player, spot.z)) sendMessage(player, "This tunnel looks stable now.")
        mark(player)
        return true
    }

    /** Pushing a pillar over loses it for good, and the damage is back. */
    fun pushOver(player: Player, pillar: Scenery): Boolean {
        val run = current(player) ?: return false
        val spot = spotAt(run.source(pillar.location)) ?: return false
        val done = repaired(player)
        for (tile in spot.tiles) {
            done.remove(key(tile))
            getScenery(run.local(tile))?.let { replaceScenery(it, spot.id, -1) }
        }
        saveRepaired(player, done)
        sendMessage(player, "You push the pillar over and it shatters.")
        mark(player)
        return true
    }

    fun caveDone(player: Player, z: Int): Boolean {
        val done = repaired(player)
        return SPOTS.filter { it.z == z }.all { s -> s.tiles.all { key(it) in done } }
    }

    /** A tunnel's collapsed far end: mined through once the tunnel is safe. */
    fun mineThrough(player: Player, obj: Scenery): Boolean {
        val run = current(player) ?: return false
        val z = run.source(obj.location).z
        if (SkillingTool.getPickaxe(player) == null) { sendMessage(player, "You need a pickaxe to mine through the collapse."); return true }
        if (!caveDone(player, z)) {
            sendMessage(player, "The tunnel shakes and rocks fall around you! You should shore it up first.")
            impact(player, RandomFunction.random(4, 11))
            return true
        }
        animate(player, SkillingTool.getPickaxe(player)!!.getAnimation())
        lock(player, 3)
        runTask(player, 3) {
            when (z) {
                0 -> { TokTzKetDill.setStage(player, TUNNEL_2); enterCave(player, run, 1, ARRIVE[1]) }
                1 -> { TokTzKetDill.setStage(player, TUNNEL_3); enterCave(player, run, 2, ARRIVE[2]) }
                else -> {
                    TokTzKetDill.setStage(player, CHAMBER)
                    end(player, CHAMBER_ARRIVE)
                    sendMessage(player, "You break through into a cave full of TzHaar-Hur.")
                }
            }
        }
        return true
    }

    /** The tunnels back the way you came. */
    fun goBack(player: Player, obj: Scenery): Boolean {
        val run = current(player) ?: return false
        if (run.lair) { end(player, LAIR_EXIT); return true }
        when (obj.id) {
            BACK_2 -> enterCave(player, run, 0, BESIDE_EXIT[0])
            BACK_3 -> enterCave(player, run, 1, BESIDE_EXIT[1])
            else -> end(player, CITY_CRACK_OUTSIDE)
        }
        return true
    }

    fun jumpStones(player: Player): Boolean {
        val run = current(player) ?: return false
        val here = run.source(player.location)
        val crossing = CROSSINGS.firstOrNull { it.z == here.z } ?: return false
        if (run.npcs.any { it.isActive && it.skills.lifepoints > 0 }) {
            sendMessage(player, "You don't want to step across molten hot stepping stones with a monster waiting at the other side.")
            return true
        }
        val to = if (here.y <= crossing.near.y) crossing.far else crossing.near
        animate(player, 769)
        lock(player, 3)
        runTask(player, 2) { teleport(player, run.local(to)); runWorldTask(2) { mark(player) } }
        return true
    }

    /** Over an unrepaired cave-in to its far side. */
    fun jumpCaveIn(player: Player, obj: Scenery): Boolean {
        val dx = Integer.signum(obj.location.x - player.location.x)
        val dy = Integer.signum(obj.location.y - player.location.y)
        val to = obj.location.transform(dx, dy, 0)
        animate(player, 769)
        lock(player, 3)
        runTask(player, 2) { teleport(player, to) }
        return true
    }

    fun guardFell(player: Player, npc: NPC) {
        val run = current(player) ?: return
        val src = run.source(npc.location)
        val g = GUARDS.minByOrNull { it.at.getDistance(src) } ?: return
        setAttribute(player, ATTR_KILLED, getAttribute(player, ATTR_KILLED, 0) or (1 shl g.bit))
        run.npcs.remove(npc)
        mark(player)
    }

    // ---- the TokTz-Ket-Dill ----

    fun enterLair(player: Player) {
        val run = open(player)
        run.lair = true
        TokTzKetDill.unlockMusic(player, "Arma Gonna Get You")
        teleport(player, run.local(LAIR_ARRIVE))
        val dill = NPC(DILL, run.local(LAIR_DILL))
        dill.isRespawn = false
        dill.init()
        setAttribute(dill, ATTR_OWNER, player.username)
        setAttribute(dill, ATTR_ARMOUR, 0)
        run.dill = dill
        runTask(player, 2) { if (dill.isActive) dill.attack(player) }
    }

    /** The quest helper's next blow: the weapon of [weapons] (armour, broken) the TokTz-Ket-Dill's stone armour or its flesh asks for. */
    fun nextBlow(player: Player, weapons: Map<*, *>): Map<String, Any>? {
        val dill = current(player)?.dill?.takeIf { it.isActive } ?: return null
        val weapon = weapons[if (dill.id == DILL) "armour" else "broken"] ?: return null
        return mapOf("npc" to dill.name, "wield" to weapon, "switch" to true)
    }

    fun dillFell(player: Player, dill: NPC) {
        produceGroundItem(player, 6529, 1000, dill.location)
        produceGroundItem(player, 532, 1, dill.location)
        TokTzKetDill.setStage(player, KILLED)
        sendMessage(player, "The TokTz-Ket-Dill is dead. You should tell the TzHaar by the collapsed tunnel.")
    }

    /** Every copy of the tunnels and the lair: a death here is safe and leaves the player in the city. */
    object TunnelZone : MapZone("toktz-ket-dill tunnels", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS, ZoneRestriction.GRAVES) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            val run = current(player) ?: return false
            val to = if (run.lair) LAIR_EXIT else CITY_CRACK_OUTSIDE
            end(player, null)
            player.properties.teleportLocation = to
            sendMessage(player, "You wake up outside the tunnels.")
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            if (!logout) runTask(player, 1) { if (current(player) === run && !run.borders.insideBorder(player.location)) end(player, null) }
            return true
        }
    }
}

/** The fire and lava monsters across the lava streams: they hold their place, and only one kind of attack hurts each. */
class TunnelMonsterBehavior : NPCBehavior(TokTzKetDill.FIRE_MONSTER, TokTzKetDill.LAVA_MONSTER) {
    private fun swing(anim: Int) = MultiSwingHandler(true, SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(anim, Priority.HIGH)))
    private val fire = swing(9341)
    private val lava = swing(9337)

    private fun owner(self: NPC): Player? = Repository.getPlayerByName(getAttribute(self, DillTunnels.ATTR_OWNER, ""))

    override fun tick(self: NPC): Boolean {
        val player = owner(self)
        if (getAttribute(self, DillTunnels.ATTR_OWNER, "").isNotEmpty() && (player == null || !player.isActive || DillTunnels.current(player) == null)) { self.clear(); return true }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val needed = if (self.id == TokTzKetDill.FIRE_MONSTER) CombatStyle.MAGIC else CombatStyle.RANGE
        if (style != needed) {
            if (shouldSendMessage && attacker is Player) sendMessage(attacker, if (needed == CombatStyle.MAGIC) "Only magic will harm the fire monster." else "Only ranged attacks will harm the lava monster.")
            return false
        }
        return true
    }

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = if (self.id == TokTzKetDill.FIRE_MONSTER) fire else lava

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: killer as? Player ?: return
        DillTunnels.guardFell(player, self)
    }
}

/**
 * The TokTz-Ket-Dill (level 100): its stone armour turns every blow until a pickaxe has cracked through it (rune, or
 * better on this world), and then only crushing melee hurts it. While the armour holds it slams its tail, and the
 * falling ceiling punishes anyone praying (2009 snapshot: "repeating damages of 15's"). Melee and ranged, never over 23.
 */
class DillBehavior : NPCBehavior(TokTzKetDill.DILL, TokTzKetDill.DILL_BROKEN) {
    companion object {
        const val ARMOUR_HITS = 12
        const val MAX_HIT = 23
        const val ANIM_MELEE = 9332
        const val ANIM_RANGED = 9331
        const val ANIM_SLAM = 9336
        val PICKAXES = intArrayOf(1275, content.item.DragonPickaxe.ID, 14107, 14099)
    }

    private val attacks = MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(ANIM_MELEE, Priority.HIGH)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(ANIM_RANGED, Priority.HIGH)))

    private fun owner(self: NPC): Player? = Repository.getPlayerByName(getAttribute(self, DillTunnels.ATTR_OWNER, ""))

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = attacks

    override fun tick(self: NPC): Boolean {
        val player = owner(self)
        if (player == null || !player.isActive || DillTunnels.current(player) == null) { self.clear(); return true }
        if (self.skills.lifepoints <= 0) return true
        if (!self.properties.combatPulse.isAttacking && !self.inCombat()) self.attack(player)
        if (self.id == DILL && getWorldTicks() % 10 == 0) {
            animate(self, ANIM_SLAM)
            sendMessage(player, "The TokTz-Ket-Dill slams its tail against the ground.")
            if (player.prayer.active.isNotEmpty()) runTask(player, 1) { if (self.isActive) impact(player, 15) }
        }
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val player = attacker as? Player ?: return
        if (self.id == DILL) {
            state.estimatedHit = 0
            state.secondaryHit = -1
            val weapon = player.equipment.get(core.game.container.impl.EquipmentContainer.SLOT_WEAPON)?.id ?: -1
            if (state.style == CombatStyle.MELEE && weapon in PICKAXES) {
                val n = getAttribute(self, DillTunnels.ATTR_ARMOUR, 0) + 1
                setAttribute(self, DillTunnels.ATTR_ARMOUR, n)
                if (n >= ARMOUR_HITS) {
                    sendMessage(player, "Your pickaxe finally breaks the TokTz-Ket-Dill's thick armour!")
                    self.transform(DILL_BROKEN)
                } else sendMessage(player, "Your pickaxe slowly cracks its way through the TokTz-Ket-Dill's armour.")
            }
            return
        }
        val crush = state.style == CombatStyle.MELEE && player.properties.attackStyle.bonusType == WeaponInterface.BONUS_CRUSH
        if (!crush) { state.estimatedHit = 0; state.secondaryHit = -1 }
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (state.estimatedHit > MAX_HIT) state.estimatedHit = MAX_HIT
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: killer as? Player ?: return
        DillTunnels.dillFell(player, self)
    }
}

/**
 * After the quest, Hur-Brekt's "ThreeTokKul Opera": the four miners in their stage forms (7758-7766) on the stage by
 * the rock props (31272-31275) and benches (31270, 31271) in the city's north-west, the transcript's lines spoken in
 * turn, and the music track TokTz-Ket-Ek-Mack. The player watches from a bench and is returned to the mine after.
 */
object TzHaarOpera {
    private val SEAT: Location = Location.create(2399, 5210, 0)
    private val BREKT_AT = Location.create(2401, 5216, 0)
    private val XIL_AT = Location.create(2399, 5218, 0)
    private val MEJ_AT = Location.create(2403, 5218, 0)
    private val KET_AT = Location.create(2400, 5220, 0)
    private val HUR_AT = Location.create(2402, 5220, 0)

    // speaker 0 Brekt, 1 Xil-Mor, 2 Mej-Kol, 3 Ket-Jok, 4 Hur-Klag
    private val LINES = listOf(
        0 to "And the TzTok-Jad, it has teeth", 0 to "And it wears them in its face", 0 to "And TokTz-Ket-Ek-Mack, it has a TokTz-Ket-Ek",
        0 to "But the TokTz-Ket-Ek one does not see.", 0 to "On a hot fire red day", 0 to "Lies dead a weak JalYt in TzHaar city",
        0 to "And a mighty TzHaar walks around the corner", 0 to "Whom they call TokTz-Ket-Ek-Mack", 1 to "Tremble in my presence, JalYt!",
        0 to "And KetKul-Schmul stays gone", 2 to "Or so it wants them to believe!", 0 to "And so do some rich TzHaar",
        0 to "And some of its TokKul has TokTz-Ket-Ek-Mack", 2 to "But far from it all!", 0 to "On whom they cannot pin anything",
        1 to "TokTz-Ket-Ek-Mack is far too smart!", 0 to "Ket-Jenny was found", 0 to "With a TokTz-Ket-Ek in its chest",
        3 to "But completely unharmed!", 0 to "And on the solid magma walks TokTz-Ket-Ek-Mack", 0 to "Who knows nothing about all this",
        3 to "Because it is afraid of mighty Ket-Jenny!", 1 to "TokTz-Ket-Ek-Mack fears no prey!", 3 to "Ket-Jenny challenges you!",
        1 to "Ket-Jenny is dead!", 3 to "It is not!", 0 to "And then they both shut up!", 0 to "And the very old and wise Hur-Klag",
        0 to "Whose name everyone knows", 4 to "For its fine craftsmanship!", 0 to "Woke up and was not feeling its best",
        4 to "But it feels better now!", 0 to "TokTz-Ket-Ek-Mack, what was your price?", 1 to "Price for what?",
        3 to "Why does TokTz-Ket-Ek-Mack get TokKul?", 0 to "The end.", 1 to "Price for what? TokTz-Ket-Ek-Mack is no merchant!",
        3 to "Do not make Ket-Jenny club you down!", 2 to "KetKul-Schmul wants TokKul!", 4 to "There are not enough TzHaar-Hur in this play!",
        0 to "The end!"
    )

    fun start(player: Player) {
        val back = player.location
        val cast = listOf(NPC(7758, BREKT_AT), NPC(7762, XIL_AT), NPC(7764, MEJ_AT), NPC(7760, KET_AT), NPC(7766, HUR_AT))
        for (npc in cast) { npc.isWalks = false; npc.isRespawn = false; npc.init(); face(npc, SEAT) }
        teleport(player, SEAT)
        lock(player, LINES.size * 3 + 6)
        TokTzKetDill.unlockMusic(player, "TokTz-Ket-Ek-Mack")
        sendNPCDialogue(player, HUR_BREKT, "Welcome, JalYt-Ket-${player.username}, to this exclusive preview of ThreeTokKul Opera! It is written by Hur-Brekt and in the roles you will see Xil-Mor as TokTz-Ket-Ek-Mack, Mej-Kol in role of KetKul-Schmul, Ket-Jok in role of Ket-Jenny, and Hur-Klag in role of Hur-Klag. Make yourself comfortable, JalYt, and enjoy the performance.")
        LINES.forEachIndexed { i, (who, text) ->
            runWorldTask(4 + i * 3) { if (cast[who].isActive) sendChat(cast[who], text) }
        }
        runWorldTask(6 + LINES.size * 3) {
            for (npc in cast) if (npc.isActive) npc.clear()
            teleport(player, back)
            DialogueAfterOpera.open(player)
        }
    }
}

/** Hur-Brekt's questions after the performance. */
object DialogueAfterOpera {
    fun open(player: Player) {
        val brekt = findLocalNPC(player, HUR_BREKT)
        val d = object : core.game.dialogue.DialogueLabeller() {
            override fun addConversation() {
                npc(HUR_BREKT, "So what do you think, JalYt-Ket-${player!!.username}?")
                player("Um... it was different.")
                npc(HUR_BREKT, "Yes, this is TzHaar theatre. Probably different from what JalYt is used to.")
                player("Yes, definitely. How long did you say you've been rehearsing it?")
                npc(HUR_BREKT, "For very long. I wanted to get everything just right.")
                player("Oh, of course. Any less wouldn't have been acceptable.")
                npc(HUR_BREKT, "That is how Hur-Brekt always thinks when it writes plays.")
                player("And the actors were just...outstanding. Anyway, I should be going now.")
                npc(HUR_BREKT, "Goodbye, JalYt-Ket-${player!!.username}.")
            }
        }
        if (brekt != null) core.game.dialogue.DialogueLabeller.open(player, d, brekt) else openDialogue(player, d)
    }
}
