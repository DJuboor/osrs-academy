package content.system

import core.api.addDialogueAction
import core.api.removeItem
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.zone.impl.WildernessZone
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.RewardMoves
import content.skill.slayer.TypedStore
import org.rs09.consts.Items

/** The collectors' options, and coal, gems and loot used on their items. */
class CollectorListeners : InteractionListener {
    override fun defineListeners() {

        // The mining bag: OSRS's coal bag, and its gem bag once upgraded
        on(CollectorItems.MINING_BAG, IntType.ITEM, "fill") { player, _ ->
            val c = Collectors.of(player)
            val moved = RewardMoves.fill(player, c.coal) + RewardMoves.fill(player, c.gems)
            if (moved == 0) sendMessage(player, if (c.gemBag) "You have no coal or uncut gems that fit in the bag." else "You have no coal that fits in the bag.")
            checkMiningBag(player)
            true
        }
        on(CollectorItems.MINING_BAG, IntType.ITEM, "check") { player, _ -> checkMiningBag(player); true }
        on(CollectorItems.MINING_BAG, IntType.ITEM, "empty") { player, _ ->
            val c = Collectors.of(player)
            if (c.coal.contents.isEmpty() && c.gems.contents.isEmpty()) sendMessage(player, "The bag is empty.")
            else if (player.bank.isOpen) bankOrSay(player, c.coal, c.gems)
            else if (RewardMoves.empty(player, c.coal) + Collectors.GEMS.sumOf { RewardMoves.withdraw(player, c.gems, it, c.gems.amount(it)) } == 0) {
                sendMessage(player, "You don't have enough inventory space.")
            }
            true
        }
        onUseWith(IntType.ITEM, (listOf(Items.COAL_453) + Collectors.GEMS).toIntArray(), CollectorItems.MINING_BAG) { player, used, _ ->
            val c = Collectors.of(player)
            val store = if (used.id == Items.COAL_453) c.coal else c.gems
            if (RewardMoves.deposit(player, store, used.id, player.inventory.getAmount(used.id)) == 0) {
                sendMessage(player, if (store === c.gems && !c.gemBag) "The bag needs its gem upgrade to hold gems." else "The bag can't hold any more of those.")
            }
            true
        }

        // The bonecrusher: OSRS's Activity turns it on and off; at its necklace tier it's worn in the amulet slot and crushes from there
        onEquip(CollectorItems.BONECRUSHER) { player, _ ->
            val necklace = GearTiers.tier(player, Gear.BONECRUSHER) >= 3
            if (!necklace) sendMessage(player, "Your bonecrusher needs its necklace upgrade to be worn.")
            necklace
        }
        on(CollectorItems.BONECRUSHER, IntType.ITEM, "check") { player, _ ->
            val c = Collectors.of(player)
            val what = if (c.ashes) "bones and demons' ashes" else "bones"
            sendMessage(player, if (c.crushing) "Your bonecrusher is crushing the $what of the monsters you kill." else "Your bonecrusher is switched off.")
            true
        }
        on(CollectorItems.BONECRUSHER, IntType.ITEM, "activity") { player, _ ->
            val c = Collectors.of(player)
            c.crushing = !c.crushing
            sendMessage(player, c.activityMessage())
            true
        }

        // The charm collector: RS's charming imp, with the bonecrusher's two options; Check also sets what it does with charms
        on(CollectorItems.CHARM_COLLECTOR, IntType.ITEM, "check") { player, _ -> checkCharmCollector(player); true }
        on(CollectorItems.CHARM_COLLECTOR, IntType.ITEM, "empty") { player, _ ->
            val charms = Collectors.of(player).charms
            if (charms.contents.isEmpty()) sendMessage(player, "Your charm collector holds no charms.")
            else if (player.bank.isOpen) bankOrSay(player, charms)
            else if (RewardMoves.empty(player, charms) == 0) sendMessage(player, "You don't have enough inventory space.")
            true
        }

        // The looting bag: OSRS's
        on(LootingBag.IDS, IntType.ITEM, "open", "close") { player, node -> LootingBag.toggle(player, node.asItem()); true }
        on(LootingBag.IDS, IntType.ITEM, "check") { player, _ -> LootingBagInterface.open(player); true }
        on(LootingBag.IDS, IntType.ITEM, "deposit") { player, _ -> LootingBag.openDeposit(player); true }
        onUseAnyWith(IntType.ITEM, *LootingBag.IDS) { player, used, _ ->
            val refusal = LootingBag.refusal(player, used.asItem())
            if (refusal != null) sendMessage(player, refusal)
            else if (LootingBag.deposit(player, used.id, used.asItem().slot) == 0) sendMessage(player, "The bag is full.")
            else LootingBagInterface.refresh(player)
            true
        }
        on(LootingBag.IDS, IntType.ITEM, "destroy") { player, node ->
            player.dialogueInterpreter.sendDestroyItem(node.id, "The bag and everything in it will be lost.")
            addDialogueAction(player) { p, button ->
                if (button == 3 && removeItem(p, node.asItem())) {
                    // OSRS: in the Wilderness the contents drop for anyone to take; elsewhere they're gone
                    val items = LootingBag.takeAll(p)
                    if (WildernessZone.isInZone(p)) items.forEach { GroundItemManager.create(it, p.location, p) }
                }
            }
            true
        }
    }

    private fun checkMiningBag(player: Player) {
        val c = Collectors.of(player)
        val coal = c.coal.amount(Items.COAL_453)
        sendMessage(player, "The bag contains ${if (coal == 0) "no" else coal.toString()} piece${if (coal == 1) "" else "s"} of coal.")
        if (c.gemBag) {
            val held = Collectors.GEMS.filter { c.gems.amount(it) > 0 }
            sendMessage(player, if (held.isEmpty()) "It holds no uncut gems."
                else held.joinToString(" / ") { "${Item(it).name.removePrefix("Uncut ").replaceFirstChar { ch -> ch.uppercase() }}: ${c.gems.amount(it)}" })
        }
    }

    /** The charms held; once the collector can turn them into XP, a choice of storing or converting them. */
    private fun checkCharmCollector(player: Player) {
        val c = Collectors.of(player)
        sendMessage(player, if (c.charms.contents.isEmpty()) "Your charm collector holds no charms." else "Your charm collector holds ${RewardMoves.describe(c.charms)}.")
        if (!c.charmXp) return
        if (!Collectors.summoning(player)) {
            sendMessage(player, "It will turn charms into Summoning experience once you've completed Wolf Whistle; until then it stores them.")
            return
        }
        sendDialogueOptions(player, "Your charm collector ${if (c.convertCharms) "turns charms into Summoning experience" else "stores the charms it collects"}.",
            "Store the charms.", "Turn charms into Summoning experience.")
        addDialogueAction(player) { p, button ->
            if (button == 2 || button == 3) {
                c.convertCharms = button == 3
                sendMessage(p, if (c.convertCharms) "Your charm collector will turn charms into Summoning experience." else "Your charm collector will store the charms it collects.")
            }
        }
    }

    /** Empties [stores] into the open bank, or says why some is left. */
    private fun bankOrSay(player: Player, vararg stores: TypedStore) {
        stores.forEach { RewardMoves.bank(player, it) }
        if (stores.any { it.contents.isNotEmpty() }) sendMessage(player, "Your bank is too full.")
    }
}

class LootingBagInterfaceListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(LootingBagInterface.IFACE) { player, _, _, button, _, _ ->
            LootingBagInterface.click(player, button)
            true
        }
    }
}
