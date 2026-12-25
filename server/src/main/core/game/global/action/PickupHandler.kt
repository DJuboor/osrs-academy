package core.game.global.action

import core.game.event.PickUpEvent
import core.api.getItemName
import content.data.GodType
import core.game.node.entity.player.Player
import content.skill.runecrafting.RunePouch
import core.api.playAudio
import core.game.node.entity.player.info.LogType
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.node.entity.player.info.PlayerMonitor
import core.game.system.config.GroundSpawnLoader
import core.game.world.GameWorld
import org.rs09.consts.Sounds

/**
 * A class used to handle the picking up of ground items.
 * @author 'Vexia
 */
object PickupHandler {
    /**
     * Method used to take a ground item.
     * @param player the player.
     * @param item the item.
     * @return `True` if taken.
     */
    @JvmStatic
    fun take(player: Player, item: GroundItem): Boolean {
        if (item.location == null) {
            player.packetDispatch.sendMessage("Invalid ground item!")
            return true
        }
        if (!GroundItemManager.getItems().contains(item)) {
            player.packetDispatch.sendMessage("Too late!")
            return true
        }
        if (player.getAttribute("droppedItem:" + item.id, 0) > GameWorld.ticks) { //Splinter
            return true
        }
        if (item !is GroundSpawnLoader.GroundSpawn && item.isRemainPrivate && !item.forceVisible && !item.droppedBy(player)) { // academy: an item put down for everyone (a dungeon floor's drops and keys) is anyone's to take
            player.sendMessage("You can't take that item!")
            return true
        }
        val add = Item(item.id, item.amount, item.charge)
        val sacked = content.skill.slayer.HerbSack.takes(player, add) // academy: a carried herb sack takes grimy herbs picked up
        val collected = !sacked && content.system.Collectors.takes(player, add) // academy: a charm collector charms, an open looting bag Wilderness loot
        if (!sacked && !collected && !player.inventory.hasSpaceFor(add)) { // academy: or a collector
            player.packetDispatch.sendMessage("You don't have enough inventory space to hold that item.")
            return true
        }
        if (!canTake(player, item, 0)) {
            return true
        }
        // academy: on Questing a floor spawn is each player's own: theirs to take, and it stays for everyone else
        if (item is GroundSpawnLoader.GroundSpawn && content.minigame.questing.QuestingRules.on) {
            if (item.isActive && content.minigame.questing.QuestingRules.takeSpawn(player, item)) {
                if (!sacked && !collected) player.inventory.add(add)
                else if (sacked) content.skill.slayer.HerbSack.store(player, add) else content.system.Collectors.store(player, add)
                playAudio(player, Sounds.PICK2_2582)
                player.dispatch(PickUpEvent(item.id))
            }
            return true
        }
        if (item.isActive && (if (sacked) content.skill.slayer.HerbSack.store(player, add) else if (collected) content.system.Collectors.store(player, add) else player.inventory.add(add))) { // academy: or the herb sack or a collector
            if (item.belongings) platform.live.EconomyWatch.passed(player, add.id, add.amount.toLong()) else platform.live.EconomyWatch.found(player, add) // academy: the staff's Economy tab
            if (item.dropper is Player && item.dropper.details.uid != player.details.uid){
                PlayerMonitor.log(item.dropper, LogType.DROP_TRADE, "${getItemName(item.id)} x${item.amount} picked up by ${player.name}.")
                platform.live.GoldWatch.picked("drop", item.dropper as Player, player, listOf(add)) // academy: the staff's Gold tab (world.staff_tools)
            }
            if (!RegionManager.isTeleportPermitted(item.location)) {
                player.animate(Animation.create(535))
            }
            GroundItemManager.destroy(item)
            if (add.id == 995) platform.live.Progress.tookCoins(player, add.amount.toLong()) // academy: the coin ledger's share of dropped coins taken
            if (add.id == content.system.CollectorItems.LOOTING_BAG) content.skill.slayer.GearTiers.found(player) // academy: a dropped looting bag is the bag's first tier

            playAudio(player, Sounds.PICK2_2582)
            player.dispatch(PickUpEvent(item.id))
        }
        return true
    }

    /**
     * Checks if the player can take an item.
     * @param player the player.
     * @param item the item.
     * @param type the type (1= ground, 2=telegrab)
     * @return `True` if so.
     */
    @JvmStatic
    fun canTake(player: Player, item: GroundItem, type: Int): Boolean {
        if (item.dropper != null && !item.droppedBy(player) && player.ironmanManager.checkRestriction(item.dropper)) { // academy: a groupmate's drop is a Group Iron Man's to take
            return false
        }
        if (item.id == 8858 || item.id == 8859) {
            player.dialogueInterpreter.sendDialogues(4300, core.game.dialogue.FacialExpression.FURIOUS, "Hey! You can't take that, it's guild property. Take one", "from the pile.")
            return false
        }
        if (GodType.forCape(item) != null) {
            if (GodType.hasAny(player)) {
                player.sendMessages("You may only possess one sacred cape at a time.", "The conflicting powers of the capes drive them apart.")
                return false
            }
        }
        if (RunePouch.forItem(item) != null || item.id == content.skill.runecrafting.UltraPouch.ID) {
            if (player.hasItem(item)) {
                player.sendMessage("A mystical force prevents you from picking up the pouch.")
                return false
            }
        }
        return if (item.hasItemPlugin()) {
            item.plugin.canPickUp(player, item, type)
        } else true
    }
}
