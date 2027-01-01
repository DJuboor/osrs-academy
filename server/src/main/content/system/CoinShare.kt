package content.system

import core.api.sendMessage
import core.api.setVarbit
import core.game.bots.AIPlayer
import core.game.bots.AIRepository
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.drop.NPCDropTables
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.GameWorld
import core.game.world.map.Location
import platform.market.BotMarket
import platform.market.CoinFlow
import platform.scaling.Drops

/**
 * CoinShare, LootShare's option (2009: the update of 4 March 2008 and the wiki's CoinShare page). The channel's owner
 * turns it on from the Clan Setup's CoinShare row, once the channel has LootShare ("Who can LootShare" is not "No-one").
 * A LootShare drop worth at least [MIN_PRICE] each is then sold at once and each member's share put in their
 * ground where the drop fell (the ground, not the inventory; never the bank); every other drop goes to LootShare as
 * before. Members are LootShare's (NPCDropTables.lootSharers: the channel's LootSharers within 16 squares), bots
 * included, scripted or RL: a bot in the channel is weighed and paid like anyone.
 *
 * Where it is not 2009's:
 * - the split is weighted by each member's part in the fight ([split], [weight]), where 2009's was even
 *   (a carried player gets less);
 * - the price (BotMarket.coinSharePrice, buyDrop): where the bots buy, their bid (ge_bot_bid of the guide, less the GE
 *   tax, within their hourly caps), the GE's instant sale, so CoinShare never pays more than taking the drop to the GE
 *   (rule E1) and a drop they don't buy is shared as an item. Where they buy nothing (Authentic) it is 2009's own:
 *   the GE's lowest price, 95% of the guide, with no caps;
 * - which drops: 2009 kept a list of high-value drops, which is lost; here it is any drop worth [MIN_PRICE] each.
 * open-notes.md (CoinShare) holds the rule and its numbers.
 */
object CoinShare {
    /** Varp 1083's bit 17: the player's channel has CoinShare on (the LootShare icon's CoinShare look). */
    const val VARBIT_CHANNEL = 4465
    /** Varp 1083's bit 18: the Clan Setup's CoinShare button, for the owner's own channel. */
    const val VARBIT_SETUP = 4466
    /** The least CoinShare must pay for one of a drop to sell it: just under a dragon dagger's bid, the cheapest item 2009 added (13 January 2009). */
    const val MIN_PRICE = 20_000
    /** Damage the monster dealt to a member counts this much against the damage the member dealt it. */
    const val TANKED = 0.5
    /** A member whose weight is under this share of the members' total gets nothing; the rest split it. */
    const val MIN_PART = 0.05

    /** The owner flips CoinShare on their channel; refused while the channel has no LootShare. */
    @JvmStatic fun toggle(owner: Player, clan: ClanRepository) {
        if (!clan.isCoinShare && clan.lootRequirement == ClanRank.ADMINISTRATOR) {
            sendMessage(owner, "CoinShare needs LootShare: set who can LootShare first.")
            return
        }
        clan.isCoinShare = !clan.isCoinShare
        owner.communication.isCoinShare = clan.isCoinShare
        val on = if (clan.isCoinShare) 1 else 0
        setVarbit(owner, VARBIT_SETUP, on)
        for (entry in clan.players) {
            val p = entry.player ?: continue
            if (entry.worldId != GameWorld.settings!!.worldId) continue
            setVarbit(p, VARBIT_CHANNEL, on)
            p.sendMessage("CoinShare is ${if (on == 1) "on" else "off"}.:clan:")
        }
    }

    /**
     * [player]'s drop of [item] from [npc] at [at], sold and split when CoinShare takes it. False leaves it to
     * LootShare: CoinShare off, not a LootShare drop, worth under [MIN_PRICE] each, or not sold.
     */
    @JvmStatic fun share(player: Player, npc: NPC, item: Item, at: Location): Boolean {
        val clan = player.communication.clan ?: return false
        if (!clan.isCoinShare || !NPCDropTables.lootShares(player, npc, item)) return false
        val id = if (item.definition.isUnnoted) item.id else item.noteChange
        if (BotMarket.coinSharePrice(id) < MIN_PRICE) return false
        val members = NPCDropTables.lootSharers(player, npc).distinct()
        if (members.isEmpty()) return false
        val coins = BotMarket.buyDrop(player.details.uid, id, item.amount)
        if (coins < 1) return false
        val shares = split(coins, members.associateWith { weight(npc, it) })
        val what = if (item.amount > 1) "${item.amount} x ${item.name}" else item.name
        for (m in members) {
            val share = shares[m] ?: 0L
            val colour = Drops.dropColour(coins, if (m.interfaceManager.isResizable) "<col=32CD32>" else "<col=009900>") // valuable in red
            if (share > 0) {
                val coins = Item(995, share.toInt())
                // on the ground where the drop fell, for its member (the ground, not the inventory),
                // unless the member's Gold accumulator takes it
                val where = if (content.skill.slayer.Capability.coins(m, coins)) { platform.live.EconomyWatch.found(m, coins); "in your inventory" } else {
                    val pile = GroundItemManager.create(coins, at, m)
                    content.system.groupfinder.RlMembers.keeps(pile, m)
                    if (m is AIPlayer) AIRepository.addItem(pile)
                    "on the ground where it dropped"
                }
                CoinFlow.into(m, "coinshare", share)
                m.sendMessage("${colour}CoinShare: ${"%,d".format(share)} coins, your share of $what, $where.")
            } else {
                m.sendMessage("${colour}CoinShare: you received no share of $what; too little of the fight was yours.")
            }
        }
        return true
    }

    /** A member's part in the fight with [npc]: the damage they dealt it, and [TANKED] of the damage it dealt them. */
    fun weight(npc: NPC, member: Player): Double {
        val uid = member.details.uid
        return (npc.impactHandler.playerImpactLog[uid] ?: 0) + TANKED * (npc.impactHandler.dealtToPlayers[uid] ?: 0)
    }

    /**
     * [coins] split by [weights]: in proportion to each weight, nothing for a weight under [MIN_PART] of the total, and
     * evenly when nobody has any weight. What rounding leaves goes to the largest share, so the split adds up to [coins].
     */
    fun <K> split(coins: Long, weights: Map<K, Double>): Map<K, Long> {
        if (weights.isEmpty()) return emptyMap()
        val total = weights.values.sum()
        val kept = if (total > 0) weights.filterValues { it >= MIN_PART * total } else weights.mapValues { 1.0 }
        val sum = kept.values.sum()
        val shares = weights.mapValues { (k, _) -> kept[k]?.let { (coins * (it / sum)).toLong() } ?: 0L }.toMutableMap()
        val top = kept.maxByOrNull { it.value }!!.key
        shares[top] = shares.getValue(top) + coins - shares.values.sum()
        return shares
    }
}
