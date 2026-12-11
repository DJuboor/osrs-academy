package content.interfaces

import content.skill.magic.SpellListener
import content.skill.magic.SpellListeners
import core.api.getAttribute
import core.game.interaction.InterfaceListener
import core.game.node.entity.combat.spell.MagicSpell
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.world.GameWorld

class MagicTabInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        SpellBook.values().forEach {
            on(it.interfaceId) { player, _, opcode, buttonID, _, _ ->
                if (GameWorld.ticks < getAttribute(player, "magic:delay", -1)) return@on true
                if (it == SpellBook.DUNGEONEERING && content.minigame.dungeoneering.DgSpellbook.button(player, opcode, buttonID)) return@on true // academy: its filters, Defensive Casting, Autocast and Quick-cast

                SpellListeners.run(buttonID, SpellListener.NONE, it.name.lowercase(), player)

                return@on MagicSpell.castSpell(player, it, buttonID, player)
            }
        }
    }
}