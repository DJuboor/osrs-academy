package content.skill.herblore

import core.api.addItem
import core.api.amountInInventory
import core.api.removeItem
import core.game.dialogue.SkillDialogueHandler
import core.game.interaction.NodeUsageEvent
import core.game.interaction.UseWithHandler
import core.game.node.entity.skill.SkillPulse
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.out.RepositionChild
import core.plugin.Initializable
import core.plugin.Plugin
import org.rs09.consts.Items
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * plugin used to handle the grinding of an item.
 * @author 'Ceikry
 */
@Initializable
class GrindItemPlugin : UseWithHandler(233) {
    override fun newInstance(arg: Any?): Plugin<Any>? {
        for (grind in GrindingItem.values()) {
            for (i in grind.items) {
                addHandler(i.id, ITEM_TYPE, this)
            }
        }
        return this
    }

    override fun handle(event: NodeUsageEvent): Boolean {
        val grind = GrindingItem.forItem(if (event.usedItem.id == 233) event.baseItem else event.usedItem)
        val handler = object : SkillDialogueHandler(event.player,SkillDialogue.ONE_OPTION,grind.product) {
            override fun create(amount: Int, index: Int) {
                player.pulseManager.run(object : SkillPulse<Item>(player,event.usedItem) {
                    var amt = 0
                    init {
                        amt = amount
                        if(amt > platform.scaling.Batching.held(player, node.id)) { // academy: noted ones too
                            amt = platform.scaling.Batching.held(player, node.id)
                        }
                        if (node.id == FISHING_BAIT) {
                            if(amt > (amountInInventory(player, node.id) / 10)) {
                                amt = ceil(amountInInventory(player, node.id).toDouble() / 10).roundToInt()
                            }
                        }
                        super.setDelay(2)
                    }
                    override fun checkRequirements(): Boolean {
                        return true
                    }

                    override fun animate() {
                        player.animator.animate(ANIMATION)
                    }

                    override fun reward(): Boolean {
                        if (node.id == Items.FISHING_BAIT_313) {
                            val quantity: Int = if (amountInInventory(player, FISHING_BAIT) >= 10) {
                                10
                            } else {
                                amountInInventory(player, FISHING_BAIT)
                            }
                            if (removeItem(player, Item(node.id, quantity))) {
                                addItem(player, GrindingItem.forItem(node).product.id, quantity)
                            }
                        } else {
                            if (!platform.scaling.Batching.ready(player, Item(node.id))) return true
                            if (removeItem(player, Item(node.id, 1))) {
                                addItem(player, GrindingItem.forItem(node).product.id)
                                platform.scaling.Batching.process(player, listOf(Item(node.id)), GrindingItem.forItem(node).product.id, 1) // academy: a batch an action from a batch of them
                            }
                        }
                        amt--
                        return amt <= 0
                    }
                })

            }

            override fun getAll(index: Int): Int {
                return platform.scaling.Batching.held(player, event.usedItem.id)
            }
        }
        handler.open()
        PacketRepository.send(RepositionChild::class.java, ChildPositionContext(event.player, 309, 2, 210, 15))
        return true
    }

    companion object {
        /**
         * Represents the animation to use.
         */
        private val ANIMATION = Animation(364)
        private const val FISHING_BAIT = Items.FISHING_BAIT_313
    }
}
