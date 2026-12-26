package content.skill.magic

import content.skill.magic.Modern
import core.api.playAudio
import core.game.node.Node
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import core.game.interaction.InteractionListener
import core.game.interaction.IntType
import org.rs09.consts.Sounds

class SpellTablets : InteractionListener {
    val B2P_TABLET = Items.BONES_TO_PEACHES_8015
    val B2B_TABLET = Items.BONES_TO_BANANAS_8014
    override fun defineListeners() {
        on(B2B_TABLET, IntType.ITEM, "break") { player, node -> breakTablet(player, node, Modern.BONES_TO_BANANAS) }
        on(B2P_TABLET, IntType.ITEM, "break") { player, node -> breakTablet(player, node, Modern.BONES_TO_PEACHES) }
    }

    private fun breakTablet(player: Player, tablet: Node, spell: Int): Boolean {
        playAudio(player, Sounds.POH_TABLET_BREAK_979)
        player.animator.forceAnimation(Animation(4069))
        player.lock(5)
        player.setAttribute("tablet-spell",true)
        try {
            SpellListeners.run(spell, SpellListener.NONE, "modern", player)
        } finally {
            player.removeAttribute("tablet-spell") // academy: a tablet is its own spell and no other, cast or not
        }
        player.inventory.remove(Item(tablet.id))
        return true
    }
}
