package platform.scaling

import core.api.LoginListener
import core.api.addItemOrBank
import core.api.getAttribute
import core.api.sendMessage
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * The starting_coins dial (1,000,000 in Express): given once to each person, into the bank, the moment the account is past
 * Tutorial Island (the tutorial's end calls [grant]; a login catches an account that finished before this). In the bank
 * because a new character that carried its whole stack lost it to its first death.
 */
class StartingCoins : LoginListener {
    override fun login(player: Player) = grant(player)

    companion object {
        const val ATTR = "/save:academy:starting-coins"

        @JvmStatic fun grant(player: Player) {
            val coins = (Preset.dials["starting_coins"] as? Number)?.toInt() ?: 0
            if (coins <= 0 || player.isArtificial || !getAttribute(player, "tutorial:complete", false)) return
            // the RL arena's characters (an agent login under an arena name; not yet marked when its tutorial is skipped) get none
            if (platform.rl.Duel.arenaCharacter(player) || (player.session is platform.agent.AgentSession && platform.rl.Duel.arenaName(player.username.lowercase()))) return
            if (owned(player)) return
            if (getAttribute(player, ATTR, false)) return
            setAttribute(player, ATTR, true)
            if (!player.bank.add(Item(Items.COINS_995, coins))) addItemOrBank(player, Items.COINS_995, coins)
            platform.market.CoinFlow.into(player, "starting_coins", coins.toLong())
            sendMessage(player, "${"%,d".format(coins)} coins have been put in your bank to start with.")
        }

        /** An account with an owner: a resident's alt, an agent login named "<owner> <role><n>" (Academy.owner). Its owner
         *  had the starting coins already: alts given them too held 12m of their 13m in them. */
        @JvmStatic fun owned(player: Player): Boolean =
            player.session is platform.agent.AgentSession && platform.live.Academy.owner(player.username.lowercase()) != null
    }
}
