package content.skill.construction

import core.cache.def.impl.SceneryDefinition
import core.game.component.Component
import core.game.interaction.OptionHandler
import core.game.node.Node
import core.game.node.entity.player.Player
import core.plugin.Initializable
import core.plugin.Plugin

@Initializable
class WardrobeHandler : OptionHandler() {
    override fun newInstance(arg: Any?): Plugin<Any> {
        // academy: every tier from the shoe box (13155) to the gilded wardrobe (13161); the oak and teak pieces and the
        // mahogany wardrobe in between had no handler
        for (id in 13155..13161) SceneryDefinition.forId(id).handlers["option:change-clothes"] = this
        return this
    }

    override fun handle(player: Player?, node: Node?, option: String?): Boolean {
        player ?: return false
        node ?: return false
        if(player.appearance.isMale){
            player.interfaceManager.open(Component(591))
        } else {
            player.interfaceManager.open(Component(594))
        }
        return true
    }

}