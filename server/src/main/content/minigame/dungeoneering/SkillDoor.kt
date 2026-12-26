package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.cache.def.impl.AnimationDefinition
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import kotlin.random.Random

/** The blows of the hammer on the bent key, by client tick: 634's sounds, 601's seq is silent. */
private val HAMMER = listOf(38 to 3790, 61 to 3790, 79 to 3790, 97 to 3790)

/**
 * What plays as a skill door is tried, by 601's ids (634's for 14566 on; 530's own below [OLD_SEQ]): the player's seq as it opens
 * and as it fails, the door's ([lag] ticks after), a spot on the player, and the sounds only 634's copies of the door's or
 * player's seq carry, by client tick. A failed door goes back to its idle seq. (README's Doors row: what is Jagex's and what a guess.)
 */
class Moves(
    val open: Int, val fail: Int, val doorOpen: Int = -1, val doorFail: Int = -1, val spot: Int = -1, val failSpot: Int = -1,
    val lag: Int = 0, val sounds: List<Pair<Int, Int>> = emptyList(), val failSounds: List<Pair<Int, Int>> = emptyList(),
) {
    companion object {
        /** 530's last seq and spot; an id past it is ported. */
        const val OLD_SEQ = 12000
        const val OLD_SPOT = 2000
        fun seq(id: Int) = if (id < OLD_SEQ) id else Dg.seq(id)
        fun spot(id: Int) = if (id < OLD_SPOT) id else Dg.spot(id)
        /** The ticks our seq [id] takes, whole. */
        fun ticks(id: Int) = (AnimationDefinition.forId(id).duration + 599) / 600
    }
}

/**
 * Skill doors, as the 2010-2011 wiki's Dungeoneering/Skills page names them (README): what examining one says (the wiki's
 * Doors page, 2011-05), the obstacle's Frozen loc ([closed], 601's), the door it leaves ([opened], or none where the obstacle stands in front of a plain door and goes
 * when cleared), the tool it needs (by name), the line on failing and what plays ([Moves]).
 */
enum class SkillDoor(val skill: Int, private val examine: String, val closed: Int, val opened: Int?, val tool: String?, val fail: String, val moves: Moves) {
    RUNED_DOOR(Skills.RUNECRAFTING, "One of the runes is blank.", 50278, null, null, "You imbue the door with the wrong type of rune energy, and it reacts explosively.", Moves(791, 791, 13554, 13553, spot = 186, lag = 3)),
    BARRED_DOOR(Skills.STRENGTH, "The bar is rusted into place.", 50272, 50275, null, "You pull a muscle while attempting to move the plank.", Moves(13564, 13568, 13566)),
    PILE_OF_ROCKS(Skills.MINING, "A pile of rocks is blocking the way.", 50305, null, "pickaxe", "You fail to mine the obstruction, and are harmed by falling debris.", Moves(13085, 13096, 13559, failSpot = 2420, sounds = listOf(50 to 7270, 86 to 7270))),
    FLAMMABLE_DEBRIS(Skills.FIREMAKING, "A pile of flammable debris is blocking the way.", 50314, null, "tinderbox", "The pile of debris fails to ignite. The same cannot be said for your clothes.", Moves(733, 733, 13562, 13563, lag = 2)),
    MAGICAL_BARRIER(Skills.MAGIC, "A magical barrier is blocking your path.", 50329, null, null, "You fail to dispel the barrier and take a surge of magical energy to the face.", Moves(4411, 4411, 13551, 13550, lag = 1)),
    DARK_SPIRIT(Skills.PRAYER, "A dark spirit is blocking your path.", 50332, null, null, "The gods snub your prayer, and the dark spirit attacks you.", Moves(645, 645, 13557, 13556)),
    WOODEN_BARRICADE(Skills.WOODCUTTING, "A wooden barricade is blocking the way.", 50317, 50320, "hatchet", "You swing the axe against the grain and are showered with sharp splinters of wood.", Moves(13129, 13140, 13582)),
    BROKEN_KEY_DOOR(Skills.SMITHING, "The large key hanging by the door is badly bent.", 50308, 50311, "hammer", "You hit your hand with the hammer. Needless to say, the key is still broken.", Moves(13759, 13759, sounds = HAMMER, failSounds = HAMMER)),
    BROKEN_PULLEY_DOOR(Skills.CRAFTING, "The rope for the pulley has snapped.", 50299, 50302, null, "The rope snaps again as you attempt to fix it, and you crush your hands in the mechanism.", Moves(13547, 13548)),
    // the members' doors, named by Abandoned's locs (Frozen has none)
    LOCKED_DOOR(Skills.AGILITY, "The chain above it looks suspicious.", 50288, 50291, null, "You miss the chain, and set off the trap.", Moves(13543, 13544, 13545, 13588, spot = 2411, failSpot = 2412, sounds = listOf(33 to 2387, 129 to 2419))),
    PADLOCKED_DOOR(Skills.THIEVING, "There is a huge padlock on the door.", 50294, 50297, null, "You activate a trap in the lock, and fail to pick it.", Moves(14568, 14569, 13574)),
    RAMOKEE_EXILE(Skills.SUMMONING, "A traitor of the gorajo.", 50327, null, null, "You fail to dismiss the rogue familiar, and it punches you in anger.", Moves(725, 725, 13208, 13207, spot = 1207)),
    LIQUID_LOCK_DOOR(Skills.HERBLORE, "There is a complex liquid-based locking mechanism on the door.", 50336, 50339, "vial", "You incorrectly mix the ingrediants, making it explode.", Moves(13755, 13756, 13578, 13581)),
    VINE_COVERED_DOOR(Skills.FARMING, "There are thorn-covered vines all over the door.", 50324, null, "knife", "You hurt your hands on the vicious thorns covering the vines.", Moves(13573, 13573, 13572)),
    COLLAPSING_DOORFRAME(Skills.CONSTRUCTION, "Structurally unstable.", 50282, 50285, "hammer", "You dislodge some debris while attempting to fix the door, and it falls on you.", Moves(14566, 14567));

    fun hasTool(p: Player): Boolean = tool == null ||
        (p.inventory.toArray() + p.equipment.toArray()).any { it != null && it.name.lowercase().endsWith(tool) }

    companion object {
        /** A failed try hurts, and says so, this many ticks in. */
        private const val HURT = 2

        /** What examining our loc [id] tells [p] on a floor: a skill door's line, and the level it asks where one bars a way out of their room. */
        @JvmStatic fun examine(p: Player, id: Int): String? {
            val d = Dungeon.of(p) ?: return null
            val kind = values().firstOrNull { id in Dg.locs(it.closed) } ?: return null
            val room = d.map.roomAt(p.location) ?: return kind.examine
            // of two alike in a room, the nearer: a client's examine says which loc, not where
            val level = Side.values().map { it to d.layout.neighbour(room, it) }
                .filter { (_, beyond) -> beyond >= 0 && d.layout.parent[beyond] == room && beyond !in d.unlocked && (d.layout.doors[beyond] as? Door.Skill)?.skill == kind.skill }
                .minByOrNull { (side, _) -> d.front(room, side).getDistance(p.location) }
                ?.let { (_, beyond) -> (d.layout.doors[beyond] as Door.Skill).level }
            return kind.examine + if (level == null) "" else " (${Skills.SKILL_NAME[kind.skill]} level $level)"
        }

        fun of(skill: Int): SkillDoor? = values().firstOrNull { it.skill == skill }

        /**
         * [p] tries [door] (its obstacle [obstacle]): below the level they are told it, and for a door at their level
         * or above the attempt can still fail, hurting them; the chance is ours (the wiki says only that it can): 20%
         * at the level, 2% less a level above. Opened, it gives the level times five XP (2010's Doors page). Failing the dark
         * spirit costs "roughly 1/3 of your hitpoints" (its page, 2010-10), any other a tenth (ours). [busy] is told the
         * ticks the door is moving for, either way: only then is its obstacle gone, or still again.
         */
        fun open(p: Player, door: Door.Skill, obstacle: Scenery, rnd: Random = Random, busy: (Int) -> Unit = {}): Boolean {
            val kind = of(door.skill) ?: return true
            val level = getDynLevel(p, door.skill)
            if (level < door.level) { sendMessage(p, "You need a ${Skills.SKILL_NAME[door.skill].lowercase()} level of ${door.level} to do that."); return false }
            // carried or worn: no toolbelt works on a floor
            if (!kind.hasTool(p)) {
                sendMessage(p, "You need a ${kind.tool} to do that."); return false
            }
            val failed = rnd.nextInt(100) < (20 - 2 * (level - door.level)).coerceAtLeast(0)
            val ticks = play(p, kind, obstacle, failed)
            busy(ticks)
            if (failed) {
                runWorldTask(HURT) {
                    if (p.isActive && p.skills.lifepoints > 0 && Dungeon.of(p) != null) {
                        sendMessage(p, kind.fail)
                        KinshipClasses.failDamage(p, (p.skills.maximumLifepoints / if (kind == DARK_SPIRIT) 3 else 10).coerceAtLeast(1)).takeIf { it > 0 }?.let { impact(p, it) }
                    }
                }
                val idle = obstacle.definition.animationId
                if (kind.moves.doorFail != -1 && idle != -1) runWorldTask(ticks) { if (stands(obstacle)) animateScenery(obstacle, idle) }
                return false
            }
            SharedXp.reward(p, door.skill, door.level * 5.0, door.level)
            if (kind == DARK_SPIRIT) sendMessage(p, "You exorcise the dark spirit.")
            runWorldTask(ticks) {
                if (stands(obstacle)) {
                    if (kind.opened != null) SceneryBuilder.replace(obstacle, obstacle.transform(Dg.like(obstacle.id, kind.opened))) else SceneryBuilder.remove(obstacle)
                }
            }
            return true
        }

        /** [kind]'s [Moves] on [p], held still for their own, and on [obstacle]: the ticks till both are done. */
        private fun play(p: Player, kind: SkillDoor, obstacle: Scenery, failed: Boolean): Int {
            val m = kind.moves
            val (dx, dy) = facing(p.location, obstacle)
            p.faceLocation(p.location.transform(dx, dy, 0))
            val base = if (failed) m.fail else m.open
            val seq = Moves.seq(when (kind) {
                PILE_OF_ROCKS -> base + (GatherTool.PICKAXE.best(p) ?: 0)
                WOODEN_BARRICADE -> base + (GatherTool.HATCHET.best(p) ?: 0)
                // the bar is taken at the middle of the door, on the player's left or right: the next seq is the other hand's
                BARRED_DOOR -> if (middleOnLeft(p.location, obstacle, dx, dy)) base else base + 1
                else -> base
            })
            val spot = if (failed) m.failSpot else m.spot
            if (spot == -1) p.animate(Animation(seq)) else p.visualize(Animation(seq), Graphics(Moves.spot(spot)))
            val own = Moves.ticks(seq)
            lock(p, own)
            for ((at, sound) in if (failed) m.failSounds else m.sounds) playGlobalAudio(obstacle.location, sound, at)
            val door = (if (failed) m.doorFail else m.doorOpen).takeIf { it != -1 }?.let { Moves.seq(it) } ?: return own
            if (m.lag == 0) animateScenery(obstacle, door) else runWorldTask(m.lag) { if (stands(obstacle)) animateScenery(obstacle, door) }
            return maxOf(own, m.lag + Moves.ticks(door))
        }

        /** Whether [obstacle] is still there: its floor may have gone, or the party opened it. */
        private fun stands(obstacle: Scenery) = obstacle.location.let { RegionManager.getObject(it.x, it.y, it.z, -1, 10) }?.id == obstacle.id

        /** The way from [at] straight to [obstacle], which lies along a wall: one of four. */
        fun facing(at: Location, obstacle: Scenery): Pair<Int, Int> {
            val o = obstacle.location
            val w = if (obstacle.rotation and 1 == 0) obstacle.definition.sizeX else obstacle.definition.sizeY
            val h = if (obstacle.rotation and 1 == 0) obstacle.definition.sizeY else obstacle.definition.sizeX
            return when {
                at.x < o.x -> 1 to 0
                at.x >= o.x + w -> -1 to 0
                at.y < o.y -> 0 to 1
                at.y >= o.y + h -> 0 to -1
                // on its tile: the way it is turned
                else -> when (obstacle.rotation and 3) { 0 -> -1 to 0; 1 -> 0 to 1; 2 -> 1 to 0; else -> 0 to -1 }
            }
        }

        /** Whether the middle of [obstacle] is on the left of one at [at] facing ([dx], [dy]). */
        fun middleOnLeft(at: Location, obstacle: Scenery, dx: Int, dy: Int): Boolean {
            val o = obstacle.location
            val w = if (obstacle.rotation and 1 == 0) obstacle.definition.sizeX else obstacle.definition.sizeY
            val h = if (obstacle.rotation and 1 == 0) obstacle.definition.sizeY else obstacle.definition.sizeX
            // the left of (dx, dy) is (-dy, dx); all doubled, as a middle can be between two tiles
            return (2 * o.x + w - 1 - 2 * at.x) * -dy + (2 * o.y + h - 1 - 2 * at.y) * dx > 0
        }
    }
}
