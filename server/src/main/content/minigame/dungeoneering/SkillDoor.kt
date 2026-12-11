package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import kotlin.random.Random

/**
 * Skill doors, as the 2010-2011 wiki's Dungeoneering/Skills page names them (README): the obstacle's Frozen loc
 * ([closed], 601's), the door it leaves ([opened], or none where the obstacle stands in front of a plain door and goes
 * when cleared), the tool it needs (by name) and the line on failing.
 */
enum class SkillDoor(val skill: Int, val closed: Int, val opened: Int?, val tool: String?, val fail: String) {
    RUNED_DOOR(Skills.RUNECRAFTING, 50278, null, null, "You imbue the door with the wrong type of rune energy, and it reacts explosively."),
    BARRED_DOOR(Skills.STRENGTH, 50272, 50275, null, "You pull a muscle while attempting to move the plank."),
    PILE_OF_ROCKS(Skills.MINING, 50305, null, "pickaxe", "You fail to mine the obstruction, and are harmed by falling debris."),
    FLAMMABLE_DEBRIS(Skills.FIREMAKING, 50314, null, "tinderbox", "The pile of debris fails to ignite. The same cannot be said for your clothes."),
    MAGICAL_BARRIER(Skills.MAGIC, 50329, null, null, "You fail to dispel the barrier and take a surge of magical energy to the face."),
    DARK_SPIRIT(Skills.PRAYER, 50332, null, null, "The gods snub your prayer, and the dark spirit attacks you."),
    WOODEN_BARRICADE(Skills.WOODCUTTING, 50317, 50320, "hatchet", "You swing the axe against the grain and are showered with sharp splinters of wood."),
    BROKEN_KEY_DOOR(Skills.SMITHING, 50308, 50311, "hammer", "You hit your hand with the hammer. Needless to say, the key is still broken."),
    BROKEN_PULLEY_DOOR(Skills.CRAFTING, 50299, 50302, null, "The rope snaps again as you attempt to fix it, and you crush your hands in the mechanism."),
    // the members' doors, named by Abandoned's locs (Frozen has none)
    LOCKED_DOOR(Skills.AGILITY, 50288, 50291, null, "You miss the chain, and set off the trap."),
    PADLOCKED_DOOR(Skills.THIEVING, 50294, 50297, null, "You activate a trap in the lock, and fail to pick it."),
    RAMOKEE_EXILE(Skills.SUMMONING, 50327, null, null, "You fail to dismiss the rogue familiar, and it punches you in anger."),
    LIQUID_LOCK_DOOR(Skills.HERBLORE, 50336, 50339, "vial", "You incorrectly mix the ingrediants, making it explode."),
    VINE_COVERED_DOOR(Skills.FARMING, 50324, null, "knife", "You hurt your hands on the vicious thorns covering the vines."),
    COLLAPSING_DOORFRAME(Skills.CONSTRUCTION, 50282, 50285, "hammer", "You dislodge some debris while attempting to fix the door, and it falls on you.");

    companion object {
        fun of(skill: Int): SkillDoor? = values().firstOrNull { it.skill == skill }
        fun ofLoc(id601: Int): SkillDoor? = values().firstOrNull { it.closed == id601 }

        /**
         * [p] tries [door] (its obstacle [obstacle]): below the level they are told it, and for a door at their level
         * or above the attempt can still fail, hurting them; the chance is ours (the wiki says only that it can): 20%
         * at the level, 2% less a level above. Opened, it gives the level times five XP (2010's Doors page).
         */
        fun open(p: Player, door: Door.Skill, obstacle: Scenery, rnd: Random = Random): Boolean {
            val kind = of(door.skill) ?: return true
            val level = getDynLevel(p, door.skill)
            if (level < door.level) { sendMessage(p, "You need a ${Skills.SKILL_NAME[door.skill].lowercase()} level of ${door.level} to do that."); return false }
            // carried, worn, or on the toolbelt where the belt's tool stands for the floor's (Supplies.beltCovers)
            if (kind.tool != null && (p.inventory.toArray() + p.equipment.toArray()).none { it != null && it.name.lowercase().endsWith(kind.tool) } &&
                Supplies.byName.none { (name, id) -> name.lowercase().endsWith(kind.tool) && Supplies.beltCovers(p, id) }) {
                sendMessage(p, "You need a ${kind.tool} to do that."); return false
            }
            if (rnd.nextInt(100) < (20 - 2 * (level - door.level)).coerceAtLeast(0)) {
                sendMessage(p, kind.fail)
                KinshipClasses.failDamage(p, (p.skills.maximumLifepoints / 10).coerceAtLeast(1)).takeIf { it > 0 }?.let { impact(p, it) }
                return false
            }
            SharedXp.reward(p, door.skill, door.level * 5.0, door.level)
            if (kind.opened != null) SceneryBuilder.replace(obstacle, obstacle.transform(Dg.like(obstacle.id, kind.opened))) else SceneryBuilder.remove(obstacle)
            return true
        }
    }
}
