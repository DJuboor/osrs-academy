package content.quest.lairoftarn

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import core.tools.secondsToTicks

/**
 * The lair's traps, read from the map: which wall or floor is where, its rotation and its forms come from the 530 cache
 * (named by OSRS's gameval: LOTR_TRAP_*, the same objects 332 ids lower). Damage and the log switch's reset are the
 * 2009 wiki's Lair of Tarn Razorlor (dungeon) page and OSRS's guide to the miniquest; what has no source is said where it
 * is decided.
 *
 * - Floor spikes (X-marked floor): 7-8 damage and the spikes' animation (LOTR_FLOOR_SPIKE_ACTIVATE). Searching one
 *   disarms it for that player (the last one searched, as before) on a Thieving roll of OSRS's trap chart (60 at level 1,
 *   300 at 99, in 256); a failed search springs it beside you: "You triggered a floor trap, but fortunately weren't
 *   standing on it!"
 * - Spear walls: the tile a wall guards is its own for rotations 0 and 3, north of it for 1 and east of it for 2 (where
 *   the map lets you stand); 7-10 damage, and the wall shows its sprung form for [SPRUNG_TICKS] (no source for how long).
 * - Hanging logs over three pillars: 15-20 damage and the swing (LOTR_LOG_SWING). A flagstone near each disarms it for
 *   everyone for 10-15 seconds, shown pressed meanwhile.
 * - Receding walls on the narrow ledges: each shoots out every [PUSH_PERIOD] ticks (no source for the rhythm; staggered by
 *   tile) and pushes whoever stands in front of it a tile on, off the ledge to the floor below. No damage: no source gives one.
 * - Trapdoors: 8 damage on spikes a floor down. The 530 map has no tile to stand on under any trapdoor, so the fall lands
 *   on the nearest one a floor down (no source for where).
 */
object LairOfTarnTraps {
    const val SPIKES_ANIM = 5632
    const val LOG_SWING_ANIM = 5588
    const val SPRUNG_TICKS = 5
    const val PUSH_PERIOD = 6
    const val ATTR_FLOOR_DISARMED = "tarn:floor-disarmed"

    /** Floor spike traps, one id a floor. */
    val SPIKES = intArrayOf(20915, 20916, 20917, 20918)

    /** Armed spear walls to their sprung forms. */
    val SPEAR_SPRUNG = mapOf(
        20920 to 20932, 20922 to 20934, 20924 to 20936, 20925 to 20938,
        20926 to 20933, 20928 to 20935, 20930 to 20937, 20931 to 20939
    )

    /** Receding walls to their forms that shoot out (the loc's own animation, LOTR_WALL_PUSH). */
    val PUSH_OUT = mapOf(20940 to 20942, 20941 to 20943, 20944 to 20946, 20945 to 20947, 20948 to 20950, 20949 to 20951)

    /** Every receding wall in the lair. */
    val PUSH_WALLS = listOf(
        Location(3162, 4600, 1), Location(3164, 4600, 1), Location(3165, 4559, 1), Location(3165, 4571, 1),
        Location(3171, 4600, 1), Location(3173, 4600, 1),
        Location(3137, 4556, 2), Location(3137, 4558, 2), Location(3144, 4556, 2), Location(3144, 4558, 2),
        Location(3145, 4551, 2), Location(3153, 4573, 2)
    )

    /** Closed trapdoors to open ones. */
    val TRAPDOORS = mapOf(20956 to 20957, 20958 to 20959, 20960 to 20961, 20962 to 20963)

    /** Flagstones to their pressed forms. */
    val FLAGSTONES = mapOf(20964 to 20965, 20966 to 20967, 20968 to 20969, 20970 to 20971)

    /** A pillar with a log over it: the log, the flagstones that disarm it, where its swing knocks you. */
    class LogTrap(val log: Location, val flagstones: List<Location>, val fall: Location)

    val LOGS = mapOf(
        org.rs09.consts.Scenery.PILLAR_20879 to LogTrap(Location(3141, 4596, 1), listOf(Location(3138, 4595, 1), Location(3143, 4602, 1)), Location(3145, 4597, 0)),
        org.rs09.consts.Scenery.PILLAR_20872 to LogTrap(Location(3181, 4560, 1), listOf(Location(3183, 4557, 1), Location(3185, 4565, 1)), Location(3185, 4560, 0)),
        org.rs09.consts.Scenery.PILLAR_20889 to LogTrap(Location(3141, 4573, 2), listOf(Location(3142, 4571, 2), Location(3146, 4577, 2)), Location(3145, 4574, 1))
    )

    private fun type10(l: Location) = RegionManager.getObject(l.x, l.y, l.z, -1, 10)
    private fun type22(l: Location) = RegionManager.getObject(l.x, l.y, l.z, -1, 22)

    /** The spike floor at [l], if one is there. */
    fun spikes(l: Location): Scenery? = type22(l)?.takeIf { it.id in SPIKES }

    /** The armed spear wall guarding [l], if one does. */
    fun spearWall(l: Location): Scenery? {
        type10(l)?.let { if (it.id in SPEAR_SPRUNG && (it.rotation == 0 || it.rotation == 3)) return it }
        type10(l.transform(0, -1, 0))?.let { if (it.id in SPEAR_SPRUNG && it.rotation == 1) return it }
        type10(l.transform(-1, 0, 0))?.let { if (it.id in SPEAR_SPRUNG && it.rotation == 2) return it }
        return null
    }

    /** The closed trapdoor at [l], if one is there. */
    fun trapdoor(l: Location): Scenery? = type22(l)?.takeIf { it.id in TRAPDOORS }

    /** A receding wall's own tile for rotations 0 and 3, the tile east of it for 2, north of it for 1: where it pushes from. */
    fun pushFrom(wall: Scenery): Location = when (wall.rotation) {
        1 -> wall.location.transform(0, 1, 0)
        2 -> wall.location.transform(1, 0, 0)
        else -> wall.location
    }

    /** Where a receding wall pushes to: west for rotation 0, north for 1, east for 2, south for 3. */
    fun pushTo(wall: Scenery): Location = pushFrom(wall).transform(
        when (wall.rotation) { 0 -> -1; 2 -> 1; else -> 0 },
        when (wall.rotation) { 1 -> 1; 3 -> -1; else -> 0 }, 0
    )

    /** The nearest tile a floor below [l] that can be stood on. */
    fun below(l: Location): Location {
        val down = Location(l.x, l.y, l.z - 1)
        if (RegionManager.isTeleportPermitted(down)) return down
        return (-12..12).flatMap { dx -> (-12..12).map { dy -> down.transform(dx, dy, 0) } }
            .filter { RegionManager.isTeleportPermitted(it) }
            .minByOrNull { it.getDistance(down) } ?: down
    }

    /** A player stepped on [l]: springs whatever trap is there. */
    fun step(player: Player, l: Location) {
        spikes(l)?.let { floor ->
            if (getAttribute<Location?>(player, ATTR_FLOOR_DISARMED, null) == l) return
            animateScenery(floor, SPIKES_ANIM)
            sendMessage(player, "You triggered a floor trap!")
            impact(player, RandomFunction.random(7, 9))
            sendChat(player, "Ouch!")
            return
        }
        spearWall(l)?.let { wall ->
            SceneryBuilder.replace(wall, wall.transform(SPEAR_SPRUNG.getValue(wall.id)), SPRUNG_TICKS)
            lockInteractions(player, 4)
            player.walkingQueue.walkBack()
            sendMessage(player, "You activate a spear trap, but quickly escape.")
            impact(player, RandomFunction.random(7, 11))
            sendChat(player, "Ouch!")
            return
        }
        trapdoor(l)?.let { fall(player, it) }
    }

    /** A trapdoor opens under [player], who lands on spikes a floor down. */
    fun fall(player: Player, door: Scenery) {
        SceneryBuilder.replace(door, door.transform(TRAPDOORS.getValue(door.id)), 2)
        player.walkingQueue.reset()
        teleport(player, below(door.location))
        sendMessage(player, "A trapdoor opens beneath you and you fall onto spikes below!")
        impact(player, 8)
        sendChat(player, "Ouch!")
    }

    /** Searching a spike floor: disarmed for this player on a Thieving roll, or sprung beside them. */
    fun searchSpikes(player: Player, floor: Scenery) {
        sendMessage(player, "You try to disarm the trap...")
        animate(player, LairOfTarnListeners.HUMAN_DISARM_TRAP)
        if (RandomFunction.randomDouble(100.0) < RandomFunction.getSkillSuccessChance(60.0, 300.0, player.skills.getLevel(Skills.THIEVING))) {
            sendMessage(player, "...You hear a click.")
            setAttribute(player, ATTR_FLOOR_DISARMED, floor.location)
        } else {
            animateScenery(floor, SPIKES_ANIM)
            sendMessage(player, "You triggered a floor trap, but fortunately weren't standing on it!")
        }
    }

    /** Searching a flagstone: the log it holds is safe for everyone for 10-15 seconds. */
    fun pressFlagstone(player: Player, stone: Scenery) {
        val pressed = FLAGSTONES[stone.id]
        if (pressed == null) {
            sendMessage(player, "That flagstone has already been pressed down. You'll need to wait until it reactivates.")
            return
        }
        sendMessage(player, "You try to disarm the trap...")
        animate(player, LairOfTarnListeners.HUMAN_DISARM_TRAP)
        SceneryBuilder.replace(stone, stone.transform(pressed), secondsToTicks(RandomFunction.random(10, 16)))
        sendMessage(player, "...You hear a click.")
    }

    /** Whether the log over [trap]'s pillar is held back by a pressed flagstone. */
    fun logHeld(trap: LogTrap) = trap.flagstones.any { RegionManager.getObject(it.x, it.y, it.z, -1, 22)?.id in FLAGSTONES.values }

    /** The log over [trap]'s pillar swings at [player], who lands a floor down. */
    fun swing(player: Player, trap: LogTrap) {
        type10(trap.log)?.let { animateScenery(it, LOG_SWING_ANIM) }
        forceMove(player, player.location, trap.fall, 0, 5) {
            impact(player, RandomFunction.random(15, 21))
            sendMessage(player, "The hanging log knocks you down to the level below.")
        }
    }

    private var walls: Pulse? = null

    /** The receding walls run while anyone is in the lair. */
    fun startWalls() {
        if (walls?.isRunning == true) return
        walls = object : Pulse(1) {
            override fun pulse(): Boolean {
                var anyone = false
                for (at in PUSH_WALLS) {
                    val near = RegionManager.getLocalPlayers(at, 24)
                    if (near.isEmpty()) continue
                    anyone = true
                    if ((GameWorld.ticks + at.x + at.y) % PUSH_PERIOD == 0) shoot(at, near)
                }
                return !anyone
            }
        }
        GameWorld.Pulser.submit(walls!!)
    }

    /** The receding wall at [at] shoots out, pushing whoever stands in front of it. */
    fun shoot(at: Location, near: List<Player>) {
        val wall = type10(at) ?: return
        val out = PUSH_OUT[wall.id] ?: return
        SceneryBuilder.replace(wall, wall.transform(out), 2)
        val from = pushFrom(wall)
        val to = pushTo(wall)
        for (p in near) {
            if (p.location != from) continue
            p.walkingQueue.reset()
            sendMessage(p, "The wall pushes you off the ledge!")
            val door = trapdoor(to)
            when {
                door != null -> fall(p, door)
                RegionManager.isTeleportPermitted(to) -> p.properties.teleportLocation = to
                else -> teleport(p, below(to))
            }
        }
    }
}
