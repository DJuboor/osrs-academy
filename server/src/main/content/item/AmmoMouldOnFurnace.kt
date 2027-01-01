package content.item

import content.data.Quests
import core.api.*
import core.game.node.Node
import core.game.node.item.Item
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import org.rs09.consts.Items
import core.game.dialogue.SkillDialogueHandler
import core.game.interaction.InteractionListener
import core.game.interaction.IntType
import org.rs09.consts.Sounds

class AmmoMouldOnFurnace : InteractionListener {
    private val furnaces = intArrayOf(4304, 6189, 11010, 11666, 12100, 12809, 18497, 26814, 30021, 30510, 36956, 37651)  // abstract when smelting converted to kotlin
    private val levelRequirement = 35

    private fun cannonBallOnUseWithHandler(player: Player, used: Node, with: Node): Boolean {
        face(player, with.centerLocation)

        if(!isQuestComplete(player, Quests.DWARF_CANNON)) {
            sendDialogue(player, "You need to complete the ${Quests.DWARF_CANNON} quest in order to do this.")
            return true
        }
        if (getDynLevel(player, Skills.SMITHING) < levelRequirement) {
            sendDialogue(player,"You need a Smithing level of at least $levelRequirement in order to do this.")
            return true
        }
        if (!inInventory(player, Items.AMMO_MOULD_4)) {
            sendDialogue(player,"You need an ammo mould in order to make a cannon ball.")
            return true
        }

        val cannonBallPulse = Cannonballs(player) // academy: the pulse is shared with the cannonball bot (CannonballSmelter)

        val itemUsed = used.asItem()

        val dialogue: SkillDialogueHandler = object : SkillDialogueHandler(player, SkillDialogue.ONE_OPTION, itemUsed) {
            override fun create(amount: Int, index: Int) {
                cannonBallPulse.amount = amount
                submitIndividualPulse(player, cannonBallPulse)
            }

            override fun getAll(index: Int): Int {
                return platform.scaling.Batching.held(player, itemUsed.id) // noted ones too
            }
        }
        openDialogue(player, dialogue)
        return true
    }

    /** academy: heats steel bars into cannonballs, [amount] of them, as the mould's dialogue starts it; shared with the cannonball bot (CannonballSmelter). */
    class Cannonballs(val player: Player) : Pulse() {
        private var tick = 0
        var amount = 0
        override fun pulse(): Boolean {
            when(tick++){
                0 -> {
                    sendMessage(player,"You heat the steel bar into a liquid state.")
                    animate(player, 3243) // 899 would be preferable but the arms spaz out
                    playAudio(player, Sounds.FURNACE_2725)
                }
                3 -> {
                    sendMessage(player,"You pour the molten metal into your cannonball mould.")
                    animate(player, 827)
                }
                4 -> {
                    sendMessage(player,"The molten metal cools slowly to form 4 cannonballs.")
                }
                7 -> {
                    platform.scaling.Batching.ready(player, Item(Items.STEEL_BAR_2353)) // a bar from noted ones
                    if (removeItem(player, Items.STEEL_BAR_2353)) {
                        addItem(player, Items.CANNONBALL_2, 4)
                        val sets = 1 + platform.scaling.Batching.process(player, listOf(Item(Items.STEEL_BAR_2353)), Items.CANNONBALL_2, 4) // a batch an action from a batch of bars
                        rewardXP(player, Skills.SMITHING, 25.6)
                        content.skill.SkillingTasks.gathered(player, content.skill.Kind.SMITH, Items.CANNONBALL_2, 4 * sets, null, 25.6 / 4) // academy: the Skilling master's task
                    }
                    animate(player, 827)
                }
                10 -> {
                    if (--amount == 0 || platform.scaling.Batching.held(player, Items.STEEL_BAR_2353) < 1) {
                        return true
                    }
                    tick = 0
                }
            }
            return false
        }
    }

    override fun defineListeners() {
        onUseWith(IntType.SCENERY, Items.STEEL_BAR_2353, *furnaces, handler = ::cannonBallOnUseWithHandler)
    }
}