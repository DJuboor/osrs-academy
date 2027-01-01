package content.area.lumbridge

import content.quest.recipefordisaster.RecipeForDisaster
import core.ServerConstants
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items
import core.game.shops.Shop
import core.game.shops.ShopItem
import core.game.world.GameWorld
import core.game.world.repository.Repository
import java.lang.Integer.min
import kotlin.collections.HashMap

class CulinomancerShop : LoginListener, TickListener {
    // academy: the chest follows Recipe for Disaster once the Cook's part is done (the quest's own varbit shows it); the
    // quest-point fallback below stays for players who haven't got that far, so nobody loses a chest they use today.
    override fun login(player: Player) {
        if(tier(player) > 0){
            if (!RecipeForDisaster.chestUnlocked(player)) setVarbit(player, 1850, 5)
            setAttribute(player, "culino-tier", tier(player)) //Set this, so we can check if the player has gained a tier during server runtime
        }
    }

    // academy: each online player's chest, on the ticks Shop.restock moves stock (its one rate, ShopItem.restockRate); a pulse
    // of the player's own kept them from an update's next server (platform.relay.Passage.held)
    override fun tick() {
        if (GameWorld.ticks % 100 != 0) return
        for (p in Repository.players) if (p != null && !p.isArtificial && getAttribute(p, "culino-tier", 0) > 0) for (food in listOf(false, true)) getShop(p, food).restock()
    }

    companion object {
        // Our shop mappings - shops are individualized due to the differing items based on player's QP.
        // Maps player UID -> shop
        private val foodShops = HashMap<Int, Shop>()
        private val gearShops = HashMap<Int, Shop>()

        //Open methods for the shops - should check player's QP and whether they already have a container generated
        @JvmStatic
        fun openShop(player: Player, food: Boolean) {
            getShop(player, food).openFor(player)
        }

        //Retrieve a player's shop - should generate the shop if it does not exist.
        /**
         * academy: the chest's tier, 1..10. Recipe for Disaster's progress (the Cook's part, each freed guest, the
         * Culinaromancer) once the Cook's part is done; before that the old fallback of one tier per 18 quest points, or none
         * where the chest needs the quest (world.rfd_chest_needs_quest).
         */
        fun tier(player: Player): Int =
            if (RecipeForDisaster.chestUnlocked(player) || ServerConstants.RFD_CHEST_NEEDS_QUEST) RecipeForDisaster.chestTier(player) else player.questRepository.points / 18

        fun getShop(player: Player, food: Boolean): Shop {
            val uid = player.details.uid
            val tier = tier(player)
            if (tier != getAttribute(player, "culino-tier", 0)) //If player tier has changed
            {
                foodShops.remove(uid) //Clear the previous shops, so they can regenerate with the new tier
                gearShops.remove(uid)
                setAttribute(player, "culino-tier", tier)
            }
            return if (food) {
                val shop = foodShops[uid] ?: Shop("Culinomancer's Chest Tier $tier", generateFoodStock(tier), false)
                foodShops[uid] = shop
                shop
            } else {
                val shop = gearShops[uid] ?: Shop("Culinomancer's Chest Tier $tier", generateGearStock(tier), false).also { it.ownPrices = glovePrices() }
                gearShops[uid] = shop
                shop
            }
        }

        //Generate default food stock for a chest tier.
        private fun generateFoodStock(tier: Int): Array<ShopItem> {
            val stock = Array(foodStock.size) { ShopItem(0, 0) }
            val maxQty = when (val qpTier = tier - 1) {
                0, 1, 2, 3, 4 -> 1 + qpTier
                else -> qpTier + (qpTier + (qpTier - 5)) //5 = 10, 6 = 13, 7 = 15, etc
            }
            for ((index, item) in foodStock.withIndex()) {
                stock[index].itemId = item.id
                stock[index].amount = if (item.id == Items.PIZZA_BASE_2283) 1 else maxQty
            }
            return stock
        }

        //Generate default gear stock for a chest tier.
        private fun generateGearStock(tier: Int): Array<ShopItem> {
            val stock = Array(gearStock.size) { ShopItem(0, 0) }
            for ((index, item) in stock.withIndex()) item.itemId = gearStock[index]

            for (i in 0 until min(tier, 10)) {
                stock[i].amount = 30
                stock[i + 10].amount = 5
            }
            return stock // academy: the Barrows gloves come with the tenth tier, as each pair with its own; one was for sale from the first
        }

        /**
         * academy: with world.osrs_glove_prices, the ten pairs at OSRS's prices: its chest asks 130% of an item's value, and its
         * gloves restock every tick, so the price never climbs. 65 coins for the first pair, 130,000 for the dragon and the
         * Barrows gloves. Off, 2009's: the value itself, and more as the stock falls.
         */
        private fun glovePrices(): Map<Int, Int> =
            if (!ServerConstants.OSRS_GLOVE_PRICES) emptyMap()
            else gearStock.take(10).associateWith { itemDefinition(it).cost * 130 / 100 }

        //Default gear shop stock
        private val gearStock = arrayOf(
            Items.GLOVES_7453,
            Items.GLOVES_7454,
            Items.GLOVES_7455,
            Items.GLOVES_7456,
            Items.GLOVES_7457,
            Items.GLOVES_7458,
            Items.GLOVES_7459,
            Items.GLOVES_7460,
            Items.GLOVES_7461,
            Items.GLOVES_7462,
            Items.WOODEN_SPOON_7433,
            Items.EGG_WHISK_7435,
            Items.SPORK_7437,
            Items.SPATULA_7439,
            Items.FRYING_PAN_7441,
            Items.SKEWER_7443,
            Items.ROLLING_PIN_7445,
            Items.KITCHEN_KNIFE_7447,
            Items.MEAT_TENDERISER_7449,
            Items.CLEAVER_7451
        )

        //Default food shop stock
        private val foodStock = arrayOf(
            Item(Items.CHOCOLATE_BAR_1973, 1),
            Item(Items.CHEESE_1985, 1),
            Item(Items.TOMATO_1982, 1),
            Item(Items.COOKING_APPLE_1955, 1),
            Item(Items.GRAPES_1987, 1),
            Item(Items.POT_OF_FLOUR_1933, 1),
            Item(Items.PIZZA_BASE_2283, 1),
            Item(Items.EGG_1944, 1),
            Item(Items.BUCKET_OF_MILK_1927, 1),
            Item(Items.POT_OF_CREAM_2130, 1),
            Item(Items.PAT_OF_BUTTER_6697, 1),
            Item(Items.SPICE_2007, 1),
            Item(Items.PIE_DISH_2313, 1),
            Item(Items.CAKE_TIN_1887, 1),
            Item(Items.BOWL_1923, 1),
            Item(Items.JUG_1935, 1),
            Item(Items.EMPTY_POT_1931, 1),
            Item(Items.EMPTY_CUP_1980, 1),
            Item(Items.BUCKET_1925, 1)
        )
    }
}
