package content.quest.monkeymadness

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.rs09.consts.Components
import core.game.node.entity.player.link.TeleportManager
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * @author qmqz
 */

class CrateDialogues(val it: Int) : DialogueFile() {

    private val MMDungeon2 = Location.create(2804, 9168, 0)

    override fun handle(interfaceId: Int, buttonId: Int) {
        when (it) {
            0 ->  when (stage) {
                0 -> sendItemDialogue(player!!, Items.MAMULET_MOULD_4020, "The crate is full of ... monkey amulet moulds!").also { stage++ }
                1 -> player!!.dialogueInterpreter.sendOptions("Do you wish to take one?", "Yes", "No").also { stage++ }
                2 -> when (buttonId) {
                    1 -> {
                        addItemOrDrop(player!!, Items.MAMULET_MOULD_4020)
                        end()
                    }
                    2 -> end()
                }
            }

            1 ->  when (stage) {
                0 -> sendItemDialogue(player!!, Items.THREAD_1734, "The crate is full of ... crafting thread.").also { stage++ }
                1 -> player!!.dialogueInterpreter.sendOptions("Do you wish to take one?", "Yes", "No").also { stage++ }
                2 -> when (buttonId) {
                    1 -> {
                        addItemOrDrop(player!!, Items.THREAD_1734)
                        end()
                    }
                    2 -> end()
                }
            }

            2 ->  when (stage) {
                0 -> sendItemDialogue(player!!, Items.MONKEY_DENTURES_4006, "The crate is full of ... magical monkey talking dentures!").also { stage++ }
                1 -> player!!.dialogueInterpreter.sendOptions("Do you wish to take one?", "Yes", "No").also { stage++ }
                2 -> when (buttonId) {
                    1 -> {
                        addItemOrDrop(player!!, Items.MONKEY_DENTURES_4006)
                        end()
                    }
                    2 -> end()
                }
            }

            3 ->  when (stage) {
                0 -> sendItemDialogue(player!!, Items.BANANA_1963, "The crate is full of ... bananas.").also { stage++ }
                1 -> player!!.dialogueInterpreter.sendOptions("Do you wish to take one?", "Yes", "No").also { stage++ }
                2 -> when (buttonId) {
                    1 -> {
                        addItemOrDrop(player!!, Items.BANANA_1963)
                        end()
                    }
                    2 -> end()
                }
            }

            4 -> when (stage) {
                0 -> sendDialogue(
                    player!!,
                    "You find a hole in the floor under the crate! All you can see is the faint glimmer of light from extremely far below."
                ).also { stage++ }
                1 -> player!!.dialogueInterpreter.sendOptions(
                    "Would you like to go down?",
                    "Yes, I'm sure.",
                    "No, not yet."
                ).also { stage++ }
                2 -> when (buttonId) {
                    1 -> sendDialogue(player!!, "You begin to lower yourself into the hole...").also { stage = 10 }
                    2 -> sendDialogue(player!!, "You push the crate over the hole again.").also { stage = 99 }
                }
                10 -> {
                    end()
                    lowerIntoHole(player!!)
                }
                99 -> end()
            }

            5 ->  when (stage) {
                0 -> sendItemDialogue(player!!, Items.TINDERBOX_590, "The crate is full of ... tinderboxes.").also { stage++ }
                1 -> player!!.dialogueInterpreter.sendOptions("Do you wish to take one?", "Yes", "No").also { stage++ }
                2 -> when (buttonId) {
                    1 -> {
                        addItemOrDrop(player!!, Items.TINDERBOX_590)
                        end()
                    }
                    2 -> end()
                }
            }

            6 ->  when (stage) {
                0 -> sendItemDialogue(player!!, Items.EYE_OF_GNOME_4008, "The crate is full of ... slimy gnome eyes!").also { stage++ }
                1 -> player!!.dialogueInterpreter.sendOptions("Do you wish to take one?", "Yes", "No").also { stage++ }
                2 -> when (buttonId) {
                    1 -> {
                        addItemOrDrop(player!!, Items.EYE_OF_GNOME_4008)
                        end()
                    }
                    2 -> end()
                }
            }

            7 ->  when (stage) {
                0 -> sendItemDialogue(player!!, Items.HAMMER_2347, "The crate is full of ... hammers.").also { stage++ }
                1 -> player!!.dialogueInterpreter.sendOptions("Do you wish to take one?", "Yes", "No").also { stage++ }
                2 -> when (buttonId) {
                    1 -> {
                        addItemOrDrop(player!!, Items.HAMMER_2347)
                        end()
                    }
                    2 -> end()
                }
            }



        }
    }

    /** Down the hole under the crate: a long fall into the cavern below Marim, and a bruise unless your agility carries you. */
    private fun lowerIntoHole(player: Player) {
        lock(player, 8)
        openOverlay(player, Components.FADE_TO_BLACK_120)
        runTask(player, 4) {
            teleport(player, MMDungeon2, TeleportManager.TeleportType.INSTANT)
            closeOverlay(player)
            openOverlay(player, Components.FADE_FROM_BLACK_170)
            runTask(player, 2) {
                closeOverlay(player)
                if (RandomFunction.random(100) < getStatLevel(player, Skills.AGILITY)) sendDialogue(player, "... and using your catlike agility land on all fours at the bottom of a large cavern!")
                else { sendDialogue(player, "... and land heavily at the bottom of a large cavern!"); impact(player, RandomFunction.random(1, maxOf(2, player.skills.lifepoints / 3))) }
            }
        }
    }
}