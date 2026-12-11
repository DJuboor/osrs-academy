package content.quest.whileguthixsleeps

import content.data.Quests
import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import core.api.*
import core.game.component.Component
import core.game.interaction.OptionHandler
import core.game.node.Node
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.plugin.Plugin

/**
 * The 2009 rewards: one ruined dragon armour piece (lump, slice or shard) and 5,000 coins from Idria, then four
 * 100,000 xp rewards chosen on the skill-select interface (134), each in a skill of level 65 or more, at x1 as quest
 * rewards are. The Dragonkin epilogue plays when the fourth is taken.
 */
object WgsFinish {
    fun complete(p: Player) {
        if (Q.stage(p) >= Q.COMPLETE) return
        val piece = intArrayOf(W.LUMP, W.SLICE, W.SHARD).random()
        setAttribute(p, Q.REWARD_PIECE, piece)
        addItemOrDrop(p, piece)
        addItemOrDrop(p, W.COINS, 5000)
        p.questRepository.getQuest(Quests.WHILE_GUTHIX_SLEEPS).finish(p)
    }

    fun offerXp(p: Player) {
        if (getAttribute(p, Q.XP_CLAIMS, 0) >= 4) return
        setAttribute(p, "caller", XpChoice)
        p.interfaceManager.open(Component(134).setCloseEvent { player, _ ->
            player.interfaceManager.openDefaultTabs(); player.unlock(); true
        })
        p.interfaceManager.removeTabs(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 13)
    }

    /** The skill-select interface's callback, as the lamps use it. */
    object XpChoice : OptionHandler() {
        override fun newInstance(arg: Any?): Plugin<Any> = this
        override fun handle(player: Player, node: Node?, option: String?): Boolean = false

        override fun handleSelectionCallback(skill: Int, player: Player) {
            val claims = getAttribute(player, Q.XP_CLAIMS, 0)
            if (claims >= 4) return
            if (player.skills.getStaticLevel(skill) < 65) {
                sendMessage(player, "You need at least level 65 ${Skills.SKILL_NAME[skill]} to take this reward."); return
            }
            setAttribute(player, Q.XP_CLAIMS, claims + 1)
            rewardXP(player, skill, 100000.0)
            sendMessage(player, "Idria's gift: 100,000 ${Skills.SKILL_NAME[skill]} experience. (${3 - claims} left)")
            closeInterface(player)
            if (claims + 1 >= 4 && Q.flag(player, "dragonkin") == 0) {
                Q.setFlag(player, "dragonkin")
                WgsTalk.play(player, "RS:Dragonkin cutscene", W.IDRIA)
            }
        }
    }
}
