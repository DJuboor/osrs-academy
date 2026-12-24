package content.skill.construction

import content.data.Quests
import content.skill.construction.BuildingUtils
import content.skill.construction.Decoration
import content.skill.construction.Hotspot
import core.api.getDynLevel
import core.api.hasRequirement
import core.api.inInventory
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery

/**
 * Building OSRS's POH pieces that 530's build menu can't show: an Upgrade in place, and the requirements beyond level
 * and materials that BuildingUtils asks of every piece (the quests that stand in for OSRS's signets and fairy
 * enchantment, and the spirit tree's Farming).
 */
object PohBuild {
    @JvmStatic fun canBuild(player: Player, deco: Decoration): Boolean = when (deco) {
        Decoration.SPIRIT_TREE -> farming(player)
        Decoration.FAIRY_RING -> content.quest.fairytale.FairytaleII.houseRingUnlocked(player)
        Decoration.SPIRIT_TREE_FAIRY_RING -> farming(player) && content.quest.fairytale.FairytaleII.houseRingUnlocked(player)
        Decoration.ANCIENT_ALTAR -> hasRequirement(player, Quests.DESERT_TREASURE)
        Decoration.LUNAR_ALTAR -> hasRequirement(player, Quests.LUNAR_DIPLOMACY)
        Decoration.OCCULT_ALTAR -> hasRequirement(player, Quests.DESERT_TREASURE) && hasRequirement(player, Quests.LUNAR_DIPLOMACY)
        else -> true
    }

    private fun farming(player: Player): Boolean {
        if (getDynLevel(player, Skills.FARMING) >= 83) return true
        sendMessage(player, "You need a Farming level of 83 to plant this.")
        return false
    }

    /** What the build menu checks before building [deco]: Construction level, [cost] and the tools (a watering can with water in it counting). */
    fun hasLevelAndMaterials(player: Player, deco: Decoration, cost: Array<Item> = deco.items): Boolean {
        if (getDynLevel(player, Skills.CONSTRUCTION) < deco.level) {
            sendMessage(player, "You need to have a Construction level of ${deco.level} to build that.")
            return false
        }
        if (!platform.scaling.Scaling.freeConstruction && !player.inventory.containsItems(*cost)) { // academy: free_construction
            if (cost.none { platform.scaling.Batching.refuse(player, it.id) }) sendMessage(player, "You don't have the right materials.") // academy: planks held only as notes
            return false
        }
        for (tool in deco.tools) {
            if (tool == BuildingUtils.WATERING_CAN) {
                if ((0..8).none { inInventory(player, tool - it) }) {
                    sendMessage(player, "You need a watering can to plant this.")
                    return false
                }
            } else if (!inInventory(player, tool)) {
                sendMessage(player, "You need a ${Item(tool).name.lowercase()} to build this.")
                return false
            }
        }
        return true
    }

    /** The hotspot [built] stands on: HouseManager.getHotspot finds a hotspot only by its empty space's id. */
    fun builtAt(player: Player, built: Scenery): Hotspot? {
        val room = player.houseManager.getRoom(built.location) ?: return null
        val x = built.location.chunkOffsetX
        val y = built.location.chunkOffsetY
        return room.hotspots.firstOrNull {
            it.decorationIndex >= 0 && it.currentX == x && it.currentY == y &&
                it.hotspot.decorations[it.decorationIndex].getObjectId(player.houseManager.style) == built.id
        }
    }

    /**
     * OSRS's Upgrade: [built], a piece standing on its hotspot in the player's own house, becomes [to] in place, for
     * [cost] (by default [to]'s materials) and [xp] (by default [to]'s). Only in building mode, as Remove.
     */
    fun upgrade(player: Player, built: Scenery, to: Decoration, cost: Array<Item> = to.items, xp: Double = to.experience.toDouble()) {
        val house = player.houseManager
        if (!house.isBuildingMode || !house.isInHouse(player)) {
            sendMessage(player, "You have to be in building mode to do this.")
            return
        }
        val hotspot = builtAt(player, built) ?: return
        if (!hasLevelAndMaterials(player, to, cost) || !canBuild(player, to)) return
        if (!player.isAdmin && !platform.scaling.Scaling.freeConstruction && !player.inventory.remove(*cost)) return
        BuildingUtils.buildDecoration(player, hotspot, to, built, true, true)
        player.skills.addExperience(Skills.CONSTRUCTION, xp, true)
    }
}
