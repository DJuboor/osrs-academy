package content.minigame.stealingcreation

import content.minigame.stealingcreation.StealingCreation.Kind
import content.minigame.stealingcreation.StealingCreationGame.Team
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction

/**
 * Barriers, as in 2009: four clay barriers of one class wall in a deposit or kiln. The template ringing each of them
 * (6x6 tiles, walls on the inner edges) holds a base at every edge: [CORNER] at the four corners and the tile either
 * side, [DOOR_A] and [DOOR_B] at the two middle tiles of each side. Built, the corners become solid clay pillars
 * and the middle tiles magic barrier doors in the builder's colour that only the builder's team can go through.
 *
 * The cache has every face of it: pillars 39619 + 4(class - 1) + damage state with Repair, the same models with
 * Attack 50 ids on (39669..39688); doors blue 39649 and red 39659 + 2(class - 1) (+1 the mirrored half) with
 * Go-through and Repair, and with Attack 50 ids on. The builder's face is the one the world holds; the other team is
 * shown, and clicks, the Attack face ([faceFor], [clicked]).
 */
object StealingCreationBarriers {
    const val PIECES = 4
    const val STATES = 4
    const val CORNER = org.rs09.consts.Scenery.BARRIER_39615
    const val DOOR_A = org.rs09.consts.Scenery.BARRIER_39616
    const val DOOR_B = org.rs09.consts.Scenery.BARRIER_39617
    val BASES = intArrayOf(CORNER, DOOR_A, DOOR_B)
    const val PILLAR = org.rs09.consts.Scenery.BARRIER_39619
    const val BLUE_DOOR = org.rs09.consts.Scenery.BARRIER_DOOR_39649
    const val RED_DOOR = org.rs09.consts.Scenery.BARRIER_DOOR_39659
    const val ENEMY_FACE = 50
    val PILLARS = PILLAR until PILLAR + 5 * STATES                  // 39619..39638
    val DOORS = BLUE_DOOR until RED_DOOR + 10                        // 39649..39668
    val OWN_FACES = PILLAR until RED_DOOR + 10
    val ENEMY_FACES = (PILLAR + ENEMY_FACE) until (RED_DOOR + 10 + ENEMY_FACE)
    private const val BUILD_ANIM = 3676

    fun pillarId(clazz: Int, state: Int) = PILLAR + STATES * (clazz - 1) + state
    fun doorId(team: Team, clazz: Int, mirrored: Boolean) = (if (team == Team.BLUE) BLUE_DOOR else RED_DOOR) + 2 * (clazz - 1) + (if (mirrored) 1 else 0)
    /** A barrier's hit points: forty a class. */
    fun maxHp(clazz: Int) = 40 * clazz
    /** The damage state shown: 0 whole, 3 nearly down; a quarter of its hit points each. */
    fun stateOf(hp: Int, max: Int) = when { hp * 4 > max * 3 -> 0; hp * 2 > max -> 1; hp * 4 > max -> 2; else -> 3 }

    /** One built barrier: [pieces] maps each edge's location to its base, the scenery it puts back when it falls. */
    class Barrier(val team: Team, val clazz: Int, val origin: Location, val pieces: Map<Location, Scenery>) {
        var hp = maxHp(clazz)
        var state = 0
        /** bumped on each repair, which stops the attacks under way */
        var repairs = 0
        /**
         * The id a piece shows its own team now. A side's two door halves pair in id order as the bases do (39616 the
         * plain half, 39617 the mirrored one), which puts each half's post against the pillars and leaves one glowing
         * entry across the middle; crossed, the posts met in the middle and split it in two.
         */
        fun idOf(base: Scenery) = if (base.id == CORNER) pillarId(clazz, state) else doorId(team, clazz, base.id == DOOR_B)
        /** Whether [loc] is inside the ring (the 4x4 tiles the walls enclose). */
        fun encloses(loc: Location) = loc.z == origin.z && loc.x in origin.x + 2..origin.x + 5 && loc.y in origin.y + 2..origin.y + 5
    }

    /** The ring a base belongs to: the template puts one in each 8x8 chunk, so the chunk's corner names it. */
    private fun originOf(loc: Location) = Location(loc.x and 7.inv(), loc.y and 7.inv(), loc.z)

    private fun basesOf(origin: Location): List<Scenery> {
        val out = ArrayList<Scenery>()
        for (x in 0..7) for (y in 0..7) for (id in BASES) RegionManager.getObject(origin.x + x, origin.y + y, origin.z, id, -1)?.let { out.add(it) }
        return out
    }

    /**
     * What the ring at [origin] guards, as a clay class: a kiln 5 (every class is worked there), an altar 2, a deposit
     * its clay's class while it has clay (the fragments 1), and 0 for a spent deposit or a ring with nothing in it.
     */
    fun siteClass(game: StealingCreationGame, origin: Location): Int {
        var best = 0
        for (x in 0..7) for (y in 0..7) {
            val o = RegionManager.getObject(origin.x + x, origin.y + y, origin.z, -1, 10) ?: continue
            val c = when (o.id) {
                StealingCreation.KILN -> 5
                StealingCreation.ALTAR -> 2
                else -> if ((game.stock[o.location] ?: 0) > 0) StealingCreation.depositClass(o.id) else 0
            }
            best = maxOf(best, c)
        }
        return best
    }

    /** Whether one of the other team stands within the ring at [origin] or on it: no barrier goes up round them. */
    fun enemyInside(game: StealingCreationGame, origin: Location, team: Team): Boolean = game.players.any {
        val l = it.location
        game.teamOf(it) != team && l.z == origin.z && l.x in origin.x + 1..origin.x + 6 && l.y in origin.y + 1..origin.y + 6
    }

    /**
     * The class of barrier to put round a site of [site] class from the [buildable] ones: the strongest that isn't
     * above the site's worth (no class 5 wall round the fragments), else the weakest there is.
     */
    fun classFor(site: Int, buildable: List<Int>): Int? = buildable.filter { it <= site }.maxOrNull() ?: buildable.minOrNull()

    /**
     * Where a class [clazz] barrier is best spent: a free ring whose site is worth at least [clazz], the closest worth
     * first (a class 2 barrier takes a class 2 deposit before a class 5 one, which waits for a stronger wall), then the
     * nearest to [from]; none an enemy of [team] stands in. Returns a base to Build on, or null when no site is worth the barrier. The bots' builders
     * choose by this (platform.bots.minigames.stealingcreation.ScBrains).
     */
    fun bestSite(game: StealingCreationGame, clazz: Int, from: Location, team: Team): Scenery? {
        val origins = LinkedHashMap<Location, Scenery>()
        for (r in game.regions) for (o in r.assembleObjectList(0)) {
            if (o.id !in BASES || !game.borders.insideBorder(o.location)) continue
            val origin = originOf(o.location)
            if (origin !in game.barriers) origins.putIfAbsent(origin, o)
        }
        return origins.entries.map { (origin, base) -> Triple(siteClass(game, origin), origin, base) }
            .filter { it.first >= clazz && !enemyInside(game, it.second, team) }
            .minWithOrNull(compareBy<Triple<Int, Location, Scenery>> { it.first - clazz }.thenBy { it.second.getDistance(from) })?.third
    }

    /**
     * Builds a barrier round the ring of [base], of the class [classFor] picks for what it guards from those [player]
     * has four of and the Construction for.
     */
    fun build(player: Player, game: StealingCreationGame, base: Scenery): Barrier? {
        val team = game.teamOf(player) ?: return null
        val origin = originOf(base.location)
        if (game.barriers.containsKey(origin)) { sendMessage(player, "There is already a barrier here."); return null }
        if (enemyInside(game, origin, team)) { sendMessage(player, "You can't build a barrier with an enemy inside it."); return null }
        val level = getStatLevel(player, Skills.CONSTRUCTION)
        val held = (5 downTo 1).filter { player.inventory.getAmount(Kind.BARRIER.item(it)) > 0 }
        val clazz = classFor(siteClass(game, origin), held.filter { player.inventory.getAmount(Kind.BARRIER.item(it)) >= PIECES && level >= StealingCreation.levelFor(it) })
        if (clazz == null) {
            sendMessage(player, when {
                held.isEmpty() -> "You need four clay barriers of one class to build here."
                held.none { level >= StealingCreation.levelFor(it) } -> "You need a Construction level of ${StealingCreation.levelFor(held.last())} to build a class ${held.last()} barrier."
                else -> "You need four class ${held.first { level >= StealingCreation.levelFor(it) }} barriers to build a barrier."
            })
            return null
        }
        val bases = basesOf(origin)
        if (bases.isEmpty()) return null
        if (!player.inventory.remove(Item(Kind.BARRIER.item(clazz), PIECES))) return null
        val barrier = Barrier(team, clazz, origin, bases.associateBy { it.location })
        game.barriers[origin] = barrier
        for (b in bases) {
            SceneryBuilder.replace(b, Scenery(barrier.idOf(b), b.location, b.type, b.rotation))
            game.barrierPieces[b.location] = barrier
        }
        animate(player, BUILD_ANIM)
        sendMessage(player, "You build a class $clazz barrier.")
        return barrier
    }

    /** Takes [amount] hit points off [barrier]: its pillars crack at each quarter, and at none it falls. */
    fun damage(game: StealingCreationGame, barrier: Barrier, amount: Int) {
        if (game.barriers[barrier.origin] !== barrier) return
        barrier.hp -= amount
        if (barrier.hp <= 0) return destroy(game, barrier)
        show(barrier, stateOf(barrier.hp, maxHp(barrier.clazz)))
    }

    /** One barrier of its class restores a quarter of its hit points, as building onto it did. */
    fun repair(player: Player, game: StealingCreationGame, barrier: Barrier): Boolean {
        if (game.teamOf(player) != barrier.team) return false
        val max = maxHp(barrier.clazz)
        if (barrier.hp >= max) { sendMessage(player, "The barrier is undamaged."); return false }
        if (!player.inventory.remove(Item(Kind.BARRIER.item(barrier.clazz)))) { sendMessage(player, "You need a class ${barrier.clazz} barrier to repair it."); return false }
        barrier.hp = (barrier.hp + max / PIECES).coerceAtMost(max)
        barrier.repairs++
        animate(player, BUILD_ANIM)
        show(barrier, stateOf(barrier.hp, max))
        sendMessage(player, "You repair the barrier.")
        return true
    }

    private fun show(barrier: Barrier, state: Int) {
        if (state == barrier.state) return
        val before = barrier.pieces.values.filter { it.id == CORNER }.associateWith { barrier.idOf(it) }
        barrier.state = state
        for ((base, oldId) in before) {
            val now = RegionManager.getObject(base.location.x, base.location.y, base.location.z, oldId, -1) ?: continue
            SceneryBuilder.replace(now, Scenery(barrier.idOf(base), base.location, base.type, base.rotation))
        }
    }

    private fun destroy(game: StealingCreationGame, barrier: Barrier) {
        for ((loc, base) in barrier.pieces) {
            val now = RegionManager.getObject(loc.x, loc.y, loc.z, barrier.idOf(base), -1)
            if (now != null) SceneryBuilder.replace(now, Scenery(base.id, loc, base.type, base.rotation))
            game.barrierPieces.remove(loc)
        }
        game.barriers.remove(barrier.origin)
        for (p in game.players) if (barrier.encloses(p.location) || barrier.pieces.keys.any { it.withinDistance(p.location, 8) }) sendMessage(p, "The ${barrier.team.label} team's barrier falls.")
    }

    /** Hits [barrier] every four ticks with a melee swing until it falls, is repaired, or [player] stops. */
    fun attack(player: Player, game: StealingCreationGame, barrier: Barrier, face: Scenery) {
        if (game.teamOf(player) == barrier.team) return
        val repairs = barrier.repairs
        player.pulseManager.run(object : Pulse(4, player, face) {
            override fun pulse(): Boolean {
                if (game.barriers[barrier.origin] !== barrier || barrier.repairs != repairs) return true
                player.faceLocation(face.location)
                animate(player, player.properties.attackAnimation)
                damage(game, barrier, platform.rl.Rolls.with(player) { RandomFunction.random(1, 2 + getStatLevel(player, Skills.STRENGTH) / 10) }) // academy: an RL game's own rolls (platform.rl.Sc)
                return game.barriers[barrier.origin] !== barrier
            }
        })
    }

    /** Takes [player] through a door of their own team's barrier, to the other side. */
    fun goThrough(player: Player, game: StealingCreationGame, barrier: Barrier, door: Scenery): Boolean {
        if (game.teamOf(player) != barrier.team) { sendMessage(player, "The barrier lets only the ${barrier.team.label} team through."); return false }
        val dir = when (door.rotation) { 0 -> Direction.WEST; 1 -> Direction.NORTH; 2 -> Direction.EAST; else -> Direction.SOUTH }
        val inside = door.location.transform(dir.stepX, dir.stepY, 0)
        val dest = if (barrier.encloses(player.location)) door.location else inside
        player.properties.teleportLocation = dest
        return true
    }

    /** What [obj] looks like to [player]: the Attack face of the other team's barrier, else itself. */
    @JvmStatic
    fun faceFor(obj: Scenery, player: Player): Scenery {
        if (obj.id !in OWN_FACES) return obj
        val game = StealingCreationGame.of(player) ?: return obj
        val barrier = game.barrierPieces[obj.location] ?: return obj
        if (game.teamOf(player) == barrier.team) return obj
        return Scenery(obj.id + ENEMY_FACE, obj.location, obj.type, obj.rotation)
    }

    /** The Attack face [player] clicked at [x], [y], [z] as [id], or null when it is not one they are shown. */
    @JvmStatic
    fun clicked(player: Player, x: Int, y: Int, z: Int, id: Int): Scenery? {
        if (id !in ENEMY_FACES) return null
        val real = RegionManager.getObject(x, y, z, id - ENEMY_FACE, -1) ?: return null
        return faceFor(real, player).takeIf { it.id == id }
    }
}
