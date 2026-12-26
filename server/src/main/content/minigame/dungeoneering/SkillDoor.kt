package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.update.flag.context.Animation
import kotlin.random.Random

/**
 * Skill doors, as the 2010-2011 wiki's Dungeoneering/Skills page names them (README): what examining one says (the wiki's
 * Doors page, 2011-05), the obstacle's Frozen loc ([closed], 601's), the door it leaves ([opened], or none where the obstacle stands in front of a plain door and goes
 * when cleared), the tool it needs (by name) and the line on failing.
 */
enum class SkillDoor(val skill: Int, private val examine: String, val closed: Int, val opened: Int?, val tool: String?, val fail: String) {
    RUNED_DOOR(Skills.RUNECRAFTING, "One of the runes is blank.", 50278, null, null, "You imbue the door with the wrong type of rune energy, and it reacts explosively."),
    BARRED_DOOR(Skills.STRENGTH, "The bar is rusted into place.", 50272, 50275, null, "You pull a muscle while attempting to move the plank."),
    PILE_OF_ROCKS(Skills.MINING, "A pile of rocks is blocking the way.", 50305, null, "pickaxe", "You fail to mine the obstruction, and are harmed by falling debris."),
    FLAMMABLE_DEBRIS(Skills.FIREMAKING, "A pile of flammable debris is blocking the way.", 50314, null, "tinderbox", "The pile of debris fails to ignite. The same cannot be said for your clothes."),
    MAGICAL_BARRIER(Skills.MAGIC, "A magical barrier is blocking your path.", 50329, null, null, "You fail to dispel the barrier and take a surge of magical energy to the face."),
    DARK_SPIRIT(Skills.PRAYER, "A dark spirit is blocking your path.", 50332, null, null, "The gods snub your prayer, and the dark spirit attacks you."),
    WOODEN_BARRICADE(Skills.WOODCUTTING, "A wooden barricade is blocking the way.", 50317, 50320, "hatchet", "You swing the axe against the grain and are showered with sharp splinters of wood."),
    BROKEN_KEY_DOOR(Skills.SMITHING, "The large key hanging by the door is badly bent.", 50308, 50311, "hammer", "You hit your hand with the hammer. Needless to say, the key is still broken."),
    BROKEN_PULLEY_DOOR(Skills.CRAFTING, "The rope for the pulley has snapped.", 50299, 50302, null, "The rope snaps again as you attempt to fix it, and you crush your hands in the mechanism."),
    // the members' doors, named by Abandoned's locs (Frozen has none)
    LOCKED_DOOR(Skills.AGILITY, "The chain above it looks suspicious.", 50288, 50291, null, "You miss the chain, and set off the trap."),
    PADLOCKED_DOOR(Skills.THIEVING, "There is a huge padlock on the door.", 50294, 50297, null, "You activate a trap in the lock, and fail to pick it."),
    RAMOKEE_EXILE(Skills.SUMMONING, "A traitor of the gorajo.", 50327, null, null, "You fail to dismiss the rogue familiar, and it punches you in anger."),
    LIQUID_LOCK_DOOR(Skills.HERBLORE, "There is a complex liquid-based locking mechanism on the door.", 50336, 50339, "vial", "You incorrectly mix the ingrediants, making it explode."),
    VINE_COVERED_DOOR(Skills.FARMING, "There are thorn-covered vines all over the door.", 50324, null, "knife", "You hurt your hands on the vicious thorns covering the vines."),
    COLLAPSING_DOORFRAME(Skills.CONSTRUCTION, "Structurally unstable.", 50282, 50285, "hammer", "You dislodge some debris while attempting to fix the door, and it falls on you.");

    fun hasTool(p: Player): Boolean = tool == null ||
        (p.inventory.toArray() + p.equipment.toArray()).any { it != null && it.name.lowercase().endsWith(tool) }

    companion object {
        /** A player praying at the dark spirit; the spirit striking back at them, and driven out ([GONE] ticks). */
        private const val PRAY = 645
        private const val STRIKES = 13556
        private const val DRIVEN_OUT = 13557
        const val GONE = 3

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
         * at the level, 2% less a level above. Opened, it gives the level times five XP (2010's Doors page). The dark spirit
         * is driven out over [GONE] ticks, and gone after them; failing it costs "roughly 1/3 of your hitpoints" (its
         * page, 2010-10), any other a tenth (ours).
         */
        fun open(p: Player, door: Door.Skill, obstacle: Scenery, rnd: Random = Random): Boolean {
            val kind = of(door.skill) ?: return true
            val level = getDynLevel(p, door.skill)
            if (level < door.level) { sendMessage(p, "You need a ${Skills.SKILL_NAME[door.skill].lowercase()} level of ${door.level} to do that."); return false }
            // carried or worn: no toolbelt works on a floor
            if (!kind.hasTool(p)) {
                sendMessage(p, "You need a ${kind.tool} to do that."); return false
            }
            val spirit = kind == DARK_SPIRIT
            if (spirit) { lock(p, GONE); face(p, obstacle); p.animate(Animation(PRAY)) }
            if (rnd.nextInt(100) < (20 - 2 * (level - door.level)).coerceAtLeast(0)) {
                sendMessage(p, kind.fail)
                if (spirit) animateScenery(obstacle, Dg.seq(STRIKES))
                KinshipClasses.failDamage(p, (p.skills.maximumLifepoints / if (spirit) 3 else 10).coerceAtLeast(1)).takeIf { it > 0 }?.let { impact(p, it) }
                return false
            }
            SharedXp.reward(p, door.skill, door.level * 5.0, door.level)
            if (spirit) {
                sendMessage(p, "You exorcise the dark spirit.")
                animateScenery(obstacle, Dg.seq(DRIVEN_OUT))
                runWorldTask(GONE) { if (obstacle.isActive) SceneryBuilder.remove(obstacle) }
            } else if (kind.opened != null) SceneryBuilder.replace(obstacle, obstacle.transform(Dg.like(obstacle.id, kind.opened))) else SceneryBuilder.remove(obstacle)
            return true
        }
    }
}
