package content.skill.thieving

import core.api.*
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.Scenery as Objects

/**
 * The locked chests in Dorgesh-Kaan's houses (2009): average chests need 52 Thieving and give 200 XP, the rich chests
 * 78 and 650; both need a lockpick, and a picked chest stays empty for 90 and 300 seconds. Loot is OSRS's table with
 * 2009's extras (frog-leather boots, charms, the rich chest's coins), whose weights are guesses.
 */
class DorgeshKaanChests : InteractionListener {

    enum class Chest(val full: Int, val empty: Int, val level: Int, val xp: Double, val respawnSeconds: Int, val table: WeightBasedTable) {
        AVERAGE(Objects.CHEST_22697, Objects.CHEST_22698, 52, 200.0, 90, WeightBasedTable.create(
            WeightedItem(Items.COINS_995, 1, 250, 3.0),
            WeightedItem(Items.OIL_LANTERN_4535, 1, 1, 1.0),
            WeightedItem(Items.BULLSEYE_LANTERN_4548, 1, 1, 1.0),
            WeightedItem(Items.MINING_HELMET_5014, 1, 1, 1.0),
            WeightedItem(Items.CAVE_GOBLIN_WIRE_10981, 1, 1, 1.0),
            WeightedItem(Items.FROG_LEATHER_BOOTS_10958, 1, 1, 0.25),
            WeightedItem(Items.GOLD_CHARM_12158, 1, 1, 0.25),
            WeightedItem(Items.GREEN_CHARM_12159, 1, 1, 0.25),
            WeightedItem(Items.CRIMSON_CHARM_12160, 1, 1, 0.25),
            WeightedItem(Items.BLUE_CHARM_12163, 1, 1, 0.1)
        )),
        RICH(Objects.CHEST_22681, Objects.CHEST_22682, 78, 650.0, 300, WeightBasedTable.create(
            WeightedItem(Items.COINS_995, 500, 2500, 1.0),
            WeightedItem(Items.UNCUT_SAPPHIRE_1623, 1, 1, 1.0),
            WeightedItem(Items.UNCUT_EMERALD_1621, 1, 1, 1.0),
            WeightedItem(Items.UNCUT_RUBY_1619, 1, 1, 1.0),
            WeightedItem(Items.UNCUT_DIAMOND_1617, 1, 1, 1.0),
            WeightedItem(Items.UNCUT_OPAL_1625, 1, 1, 1.0),
            WeightedItem(Items.UNCUT_JADE_1627, 1, 1, 1.0),
            WeightedItem(Items.UNCUT_RED_TOPAZ_1629, 1, 1, 1.0),
            WeightedItem(Items.BULLSEYE_LANTERN_4548, 1, 1, 1.0),
            WeightedItem(Items.MINING_HELMET_5014, 1, 1, 1.0),
            WeightedItem(Items.FROG_LEATHER_CHAPS_10956, 1, 1, 1.0),
            WeightedItem(Items.FROG_LEATHER_BODY_10954, 1, 1, 1.0),
            WeightedItem(Items.IRON_BAR_2351, 1, 1, 1.0),
            WeightedItem(Items.CAVE_GOBLIN_WIRE_10981, 1, 1, 1.0),
            WeightedItem(Items.LIGHT_ORB_10973, 1, 1, 1.0),
            WeightedItem(Items.EMPTY_LIGHT_ORB_10980, 1, 1, 1.0),
            WeightedItem(Items.GOLD_CHARM_12158, 1, 1, 0.25),
            WeightedItem(Items.GREEN_CHARM_12159, 1, 1, 0.25),
            WeightedItem(Items.CRIMSON_CHARM_12160, 1, 1, 0.25),
            WeightedItem(Items.BLUE_CHARM_12163, 1, 1, 0.1)
        ));

        companion object {
            fun of(id: Int): Chest? = values().firstOrNull { it.full == id || it.empty == id }
        }
    }

    override fun defineListeners() {
        val ids = Chest.values().flatMap { listOf(it.full, it.empty) }.toIntArray()
        on(ids, IntType.SCENERY, "open") { player, _ ->
            sendMessage(player, "This chest is locked.")
            return@on true
        }
        on(ids, IntType.SCENERY, "pick-lock") { player, node ->
            pick(player, node as Scenery)
            return@on true
        }
    }

    private fun pick(player: Player, chest: Scenery) {
        val type = Chest.of(chest.id) ?: return
        face(player, chest)
        if (chest.id == type.empty) {
            sendMessage(player, "This chest has already been looted.")
            return
        }
        if (getStatLevel(player, Skills.THIEVING) < type.level) {
            sendMessage(player, "You need a Thieving level of ${type.level} to pick this lock.")
            return
        }
        if (!inInventory(player, Items.LOCKPICK_1523)) {
            sendMessage(player, "You need a lockpick to pick this lock.")
            return
        }
        if (player.inventory.freeSlots() == 0) {
            sendMessage(player, "You don't have enough inventory space.")
            return
        }
        lock(player, 3)
        player.animate(Animation(536))
        sendMessage(player, "You attempt to pick the lock.")
        runTask(player, 2) {
            if (!chest.isActive) return@runTask
            if (RandomFunction.random(100) >= (successChance(getStatLevel(player, Skills.THIEVING), type.level) * 100).toInt()) {
                sendMessage(player, "You fail to pick the lock.")
                return@runTask
            }
            sendMessage(player, "You manage to pick the lock.")
            replaceScenery(chest, type.empty, platform.scaling.Scaling.respawn(type.respawnSeconds * 10 / 6))
            type.table.roll(player).also { platform.market.CoinFlow.loot(player, "chests", it) }.forEach { addItemOrDrop(player, it.id, it.amount) }
            rewardXP(player, Skills.THIEVING, type.xp)
            content.system.ContainerLoot.chest(player, chest.name)
        }
    }

    companion object {
        /** Chance to pick the lock: one in two at the chest's level, rising to near-certain twenty levels above it. */
        fun successChance(level: Int, required: Int): Double = (0.5 + (level - required) * 0.025).coerceIn(0.5, 0.95)
    }
}
