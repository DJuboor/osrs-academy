package content.minigame.barrows

import core.ServerConstants
import core.api.announceIfRare
import core.game.component.Component
import core.game.container.access.InterfaceContainer
import content.data.BossKillCounter
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Components
import org.rs09.consts.Items
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem

/**
 * The reward chest.
 * @author Ceikry
 * @author kermit
 * @author Player Name
 */
object RewardChest {
    private const val TOTEM = content.item.tier90.Tier90.TOTEM
    private const val TOTEM_WEIGHT = 87.5
    private val REGULAR_DROPS = WeightBasedTable.create(
            WeightedItem(Items.COINS_995,               1,   777, 380.0),
            WeightedItem(Items.MIND_RUNE_558,           250, 350, 125.0),
            WeightedItem(Items.CHAOS_RUNE_562,          115, 135, 125.0),
            WeightedItem(Items.DEATH_RUNE_560,          70,  85,  125.0),
            WeightedItem(Items.BLOOD_RUNE_565,          35,  45,  125.0),
            WeightedItem(Items.BOLT_RACK_4740,          35,  40,  125.0),
            WeightedItem(Items.TOOTH_HALF_OF_A_KEY_985, 1,   1,   3.0),
            WeightedItem(Items.LOOP_HALF_OF_A_KEY_987,  1,   1,   3.0),
            WeightedItem(Items.DRAGON_MED_HELM_1149,    1,   1,   1.0),
            // academy: Rise of the Six's way in, 1-5 at 1 in 14 a roll (the wiki's: 7 x 1/14 with six brothers)
            WeightedItem(TOTEM,  1,   5,   TOTEM_WEIGHT)
    )
    private val AHRIM  = arrayOf(4708, 4710, 4712, 4714)
    private val DHAROK = arrayOf(4716, 4718, 4720, 4722)
    private val GUTHAN = arrayOf(4724, 4726, 4728, 4730)
    private val KARIL  = arrayOf(4732, 4734, 4736, 4738)
    private val TORAG  = arrayOf(4745, 4747, 4749, 4751)
    private val VERAC  = arrayOf(4753, 4755, 4757, 4759)
    private val BARROWS_DROP_IDS = arrayOf(AHRIM, DHAROK, GUTHAN, KARIL, TORAG, VERAC)

    /**
     * academy: a roll without a brother's piece. The totem, not OSRS's, comes first: at its share of the table, or at
     * RuneScape 3's 1 in 20 less the brothers killed (ServerConstants.AUTHENTIC_BARROWS_TOTEMS). Then the loot, by OSRS's reward
     * potential where the host has it ([potential] over 0), else from the table.
     */
    private fun drop(potential: Int, brothers: Int): Item {
        val rs3 = ServerConstants.AUTHENTIC_BARROWS_TOTEMS
        if (potential == 0 && !rs3) return REGULAR_DROPS.roll(null, 1)[0]
        val totem = if (rs3) RandomFunction.random(20 - brothers) == 0
            else RandomFunction.RANDOM.nextDouble() * REGULAR_DROPS.totalWeight < TOTEM_WEIGHT
        if (totem) return Item(TOTEM, RandomFunction.random(1, 6))
        if (potential > 0) return BarrowsPotential.roll(potential)
        while (true) REGULAR_DROPS.roll(null, 1)[0].let { if (it.id != TOTEM) return it }
    }

    /**
     * Rewards the player.
     *
     * @param player The player.
     */
    @JvmStatic
    fun reward(player: Player) {
        var barrowsRewardsIDs: MutableList<Int> = ArrayList()
        for (i in 0..5) {
            if (player.savedData.activityData.barrowBrothers[i]) {
                barrowsRewardsIDs.addAll(BARROWS_DROP_IDS[i])
            }
        }
        barrowsRewardsIDs.shuffle()

        val potential = if (BarrowsPotential.on()) BarrowsPotential.of(player) else 0 // academy: OSRS's, where the host has it
        var rewards: MutableList<Item> = ArrayList()
        val nKilled = barrowsRewardsIDs.size / 4
        roll@for (i in 0 until nKilled+1) {
            if (barrowsRewardsIDs.size > 0 && platform.scaling.Drops.roll(450 - 58 * nKilled) /* academy: boosted by the drop dials */) {
                // Award a random item from a random brother
                val reward = barrowsRewardsIDs[0]
                rewards.add(Item(reward, 1))
                barrowsRewardsIDs.removeAt(0)
            } else {
                // Award a drop from the regular drop table
                val drop = drop(potential, nKilled)
                for (i in 0 until rewards.size) {
                    // If we have already awarded this item, just add to the previous quantity
                    if (rewards[i].id == drop.id) {
                        rewards[i].amount += drop.amount
                        continue@roll
                    }
                }
                rewards.add(drop)
            }
        }

        InterfaceContainer.generateItems(player, rewards.toTypedArray(), arrayOf("Examine"), 364, 4, 3, 4)
        player.interfaceManager.open(Component(Components.TRAIL_REWARD_364))
        BossKillCounter.addToBarrowsChestCount(player)
        content.system.CollectionLog.obtain(player, rewards) // academy: the collection log's Barrows Chests
        platform.market.CoinFlow.loot(player, "minigames", rewards)
        for (item in rewards) {
            announceIfRare(player, item)
            if (!player.inventory.add(item)) {
                GroundItemManager.create(item, player)
            }
        }
    }
}
