package content.interfaces

import core.api.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.skill.LevelUp
import core.game.node.entity.skill.Skills
import org.rs09.consts.Components


class StatsTabInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(Components.STATS_320) { player, _, _, buttonID, _, _ ->
            val config = skillMap[buttonID] ?: return@on true

            val flashing = getAttribute(player, "levelup:${config.skillID}", false)
            if (flashing) {
                removeAttributes(player, "levelup:${config.skillID}")
                LevelUp.sendFlashingIcons(player,  -1)
            }
            if (flashing && config.skillID < ADVANCE_CONFIGS.size) { // 530's level-up guide (741) has no Dungeoneering: its skill guide opens
                setVarp(player, 1230, ADVANCE_CONFIGS[config.skillID])
                openInterface(player, 741)
            } else {
                openInterface(player, Components.SKILL_GUIDE_V2_499)
                setVarp(player, 965, config.configID)
                setAttribute(player, "skillMenu", config.configID)
            }
            return@on true
        }

        on(Components.SKILL_GUIDE_V2_499) { player, _, _, buttonID, _, _ ->
            setVarbit(player, 3288, getAttribute(player, "skillMenu", -1))
            setVarbit(player, 3289, buttonID - 10)
            return@on true
        }

        on(LEVEL_UP_INTERFACE_740) { player, component, opcode, buttonID, slot, itemID ->
            if (buttonID == 3) {
                closeInterface(player)
            }
            return@on true
        }
    }

    /** Each skill's button on the skills tab (2010's, 601's interface 320: its View) and its skill guide (varp 965). */
    enum class SkillConfig(val buttonID: Int, val configID: Int, val skillID: Int) {
        ATTACK(200, 1, Skills.ATTACK),
        STRENGTH(11, 2, Skills.STRENGTH),
        DEFENCE(28, 5, Skills.DEFENCE),
        RANGE(52, 3, Skills.RANGE),
        PRAYER(76, 7, Skills.PRAYER),
        MAGIC(93, 4, Skills.MAGIC),
        RUNECRAFT(110, 12, Skills.RUNECRAFTING),
        HITPOINTS(193, 6, Skills.HITPOINTS),
        AGILITY(19, 8, Skills.AGILITY),
        HERBLORE(36, 9, Skills.HERBLORE),
        THIEVING(60, 10, Skills.THIEVING),
        CRAFTING(84, 11, Skills.CRAFTING),
        FLETCHING(101, 19, Skills.FLETCHING),
        SLAYER(118, 20, Skills.SLAYER),
        MINING(186, 13, Skills.MINING),
        SMITHING(179, 14, Skills.SMITHING),
        FISHING(44, 15, Skills.FISHING),
        COOKING(68, 16, Skills.COOKING),
        FIREMAKING(172, 17, Skills.FIREMAKING),
        WOODCUTTING(165, 18, Skills.WOODCUTTING),
        FARMING(126, 21, Skills.FARMING),
        CONSTRUCTION(134, 22, Skills.CONSTRUCTION),
        HUNTER(142, 23, Skills.HUNTER),
        SUMMONING(150, 24, Skills.SUMMONING),
        DUNGEONEERING(158, 25, Skills.DUNGEONEERING), // 601's guide, as the cache tool's DG_GUIDE puts it into 530's
    }

    companion object {
        private const val LEVEL_UP_INTERFACE_740 = 740
        val skillMap= HashMap<Int, SkillConfig>()
        val ADVANCE_CONFIGS = intArrayOf(
            9, 40, 17, 49,
            25, 57, 33, 641,
            659, 664, 121, 649,
            89, 114, 107, 72,
            64, 80, 673, 680,
            99, 698, 689, 705
        )

        init {
            for (skill in SkillConfig.values()) {
                skillMap[skill.buttonID] = skill
            }
        }
    }
}