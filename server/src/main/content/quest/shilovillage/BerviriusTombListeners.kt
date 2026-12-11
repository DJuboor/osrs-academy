package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage.Companion.ATTR_FOUND_DOLMEN_SHIT
import content.quest.shilovillage.ShiloVillageListeners.Companion.HUMAN_BEND_FORWARD
import content.quest.shilovillage.ShiloVillageListeners.Companion.HUMAN_CLIMB_UP
import content.quest.shilovillage.ShiloVillageListeners.Companion.HUMAN_DROWN
import content.quest.shilovillage.ShiloVillageListeners.Companion.HUMAN_SLIDE_DOWN
import content.quest.shilovillage.RashiliyiaDialogueFile
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Animations
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery

/**
 * Shilo Village, listeners for Bervirius's tomb.
 */

class BerviriusTombListeners : InteractionListener {
    override fun defineListeners() {
        // well-stacked rocks leading to Bervirius tomb
        on(Scenery.WELL_STACKED_ROCKS_2234, IntType.SCENERY, "investigate") { player, _ ->
            // they are indeed well-fucking stacked
            sendDialogue(player, "These rocks look like they have been stacked uniformly.")
            return@on true
        }

        // well-stacked rocks leading to Bervirius tomb
        on(Scenery.WELL_STACKED_ROCKS_2234, IntType.SCENERY, "search") { player, _ ->

            // before talking to Trufitus about the Tomb of Bervirius and burying the corpse
            if (!getAttribute(player, ShiloVillage.ATTR_BURIED_ZAD_CORPSE, false)) {
                sendDialogue(player, "You find nothing of significance. And it does look quite scary.")
                return@on true
            }

            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("You investigate the rocks and find a dank, narrow crawl-way. Do", "you want to crawl into this dank, dark, narrow, possibly dangerous", "hole?")
                    options(
                        DialogueOption("yes", "Yes please, I can think of nothing nicer!", skipPlayer = true),
                        DialogueOption("end", "No way could you get me to go in there!", skipPlayer = true),
                        title = "Crawl into hole?"
                    )

                    label("yes")
                    line("You contort your body and prepare to squirm worm like into the", "hole.")
                    exec { player, _ ->
                        // success chance is from current rs3 wiki
                        val successChance = RandomFunction.getSkillSuccessChance(40.0, 98.0, getDynLevel(player, Skills.AGILITY))
                        if (RandomFunction.random(0.0, 100.0) < successChance) {
                            succeedEntry(player)
                        } else {
                            failEntry(player)
                        }
                    }
                    goto("end")
                }
            }, NPC(NPCs.GENERAL_GRAARDOR_6260)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }

        // use rashi's remains on the Bervirius dolmen
        onUseWith(IntType.SCENERY, Items.RASHILIYIA_CORPSE_609, Scenery.TOMB_DOLMEN_2235) { player, used, _ ->
            val rashi = core.game.node.entity.npc.NPC.create(NPCs.RASHILIYIA_506, Location(2766, 9367, 0))
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    item(used.asItem(), "You carefully place Rashiliyia's remains on the dolmen. You feel a strange vibration in the air.")
                    exec { player, _ ->
                        end()
                        rashi.init()
                        face(player, rashi)
                        queueScript(player, 1) {
                            DialogueLabeller.open(player, RashiliyiaDialogueFile(), rashi)
                            return@queueScript stopExecuting(player)
                        }
                    }
                }
            }, NPC(NPCs.RASHILIYIA_506))
            return@onUseWith true
        }

        // tomb dolmen inside Bervirius tomb
        on(Scenery.TOMB_DOLMEN_2235, IntType.SCENERY, "inspect") { player, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "There is nothing new about this dolmen.")
                return@on true
            }

            sendDialogue(player, "The dolmen is intricately decorated with the symbol of two crossed palm trees. It might be the family crest? You can see that there are some items on the dolmen.")
            return@on true
        }

        // tomb dolmen inside Bervirius tomb
        on(Scenery.TOMB_DOLMEN_2235, IntType.SCENERY, "search") { player, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "There is nothing new about this dolmen.")
                return@on true
            }

            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("The dolmen is intricately decorated with the symbol of two crossed", "palm trees. It might be the family crest? You can see that there are", "some items on the dolmen.")
                    exec { player, _ ->
                        setAttribute(player, ATTR_FOUND_DOLMEN_SHIT, true)
                        if (!inInventory(player, Items.SWORD_POMMEL_623)) {
                            loadLabel(player, "pommel")
                        } else if (!inInventory(player, Items.LOCATING_CRYSTAL_611)) {
                            loadLabel(player, "crystal")
                        } else if (!inInventory(player, Items.BERVIRIUS_NOTES_624)) {
                            loadLabel(player, "notes")
                        }
                    }
                    goto("end")

                    label("pommel")
                    exec { player, _ -> addItemOrDrop(player, Items.SWORD_POMMEL_623) }
                    item(Items.SWORD_POMMEL_623.asItem(), "You find a rusty sword with an ivory pommel. You take the Ivory pommel and place it in your inventory.")
                    exec { player, _ ->
                        if (!inInventory(player, Items.LOCATING_CRYSTAL_611)) {
                            loadLabel(player, "crystal")
                        } else if (!inInventory(player, Items.BERVIRIUS_NOTES_624)) {
                            loadLabel(player, "notes")
                        }
                    }
                    goto("end")

                    label("crystal")
                    exec { player, _ -> addItemOrDrop(player, Items.LOCATING_CRYSTAL_611) }
                    item(Items.LOCATING_CRYSTAL_611.asItem(), "You find a Crystal Sphere. You take the crystal and place it carefully in your inventory.")
                    exec { player, _ ->
                        if (!inInventory(player, Items.BERVIRIUS_NOTES_624)) {
                            loadLabel(player, "notes")
                        }
                    }
                    goto("end")

                    label("notes")
                    exec { player, _ -> addItemOrDrop(player, Items.BERVIRIUS_NOTES_624) }
                    item(Items.BERVIRIUS_NOTES_624.asItem(), "You find some writing on the dolmen, you grab some nearby scraps of delicate paper together and copy the text as best you can and collect them together as a scroll.")
                    goto("end")
                }
            }, NPC(NPCs.WINGMAN_SKREE_6223)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }

        // rocks to get out of the tomb
        on(Scenery.CLIMBING_ROCKS_2236, IntType.SCENERY, "climb") { player, _ ->
            sendMessage(player, "You attempt to climb the granite rock.")
            // success chance is from current rs3 wiki
            val successChance = RandomFunction.getSkillSuccessChance(40.0, 98.0, getDynLevel(player, Skills.AGILITY))
            if (RandomFunction.random(0.0, 100.0) < successChance) {
                succeedExit(player)
            } else failExit(player)
            return@on true
        }
    }

    // if you fail the agility check getting into Bervi's tomb
    private fun failEntry(player: Player) {
        forceMove(player, player.location, Location(2762, 2990, 0), 0, 30, anim = Animations.HUMAN_BURYING_BONES_827)
        queueScript(player, 1) { stage ->
            when (stage) {
                0 -> {
                    animate(player, HUMAN_BEND_FORWARD)
                    sendMessage(player, "You manage to get yourself stuck.")
                    return@queueScript delayScript(player, Animation(HUMAN_BEND_FORWARD).duration)
                }

                1 -> {
                    animate(player, HUMAN_DROWN)
                    sendMessage(player, "You have to wrench yourself free to get out.")
                    return@queueScript delayScript(player, Animation(HUMAN_DROWN).duration)
                }

                2 -> {
                    forceWalk(player, Location(2762, 2989, 0), "get_fucked")
                    sendMessage(player, "You manage to pull yourself out, but are hurt in the process")
                    return@queueScript delayScript(player, 1)
                }

                3 -> {
                    sendMessage(player, "Maybe you'll have better luck next time?")
                    impact(player, RandomFunction.random(0, 3))
                    impact(player, RandomFunction.random(0, 3))
                    return@queueScript stopExecuting(player)
                }
            }
            return@queueScript stopExecuting(player)
        }
    }

    // if you succeed the agility check getting into Bervi's tomb
    private fun succeedEntry(player: Player) {
        val qStage = getQuestStage(player, Quests.SHILO_VILLAGE)
        forceMove(player, player.location, Location(2762, 2990, 0), 0, 30, anim = Animations.HUMAN_BURYING_BONES_827)
        queueScript(player, 1) { stage ->
            when (stage) {
                0 -> {
                    animate(player, HUMAN_BEND_FORWARD)
                    sendMessage(player, "You struggle through the narrow crevice in the rocks.")
                    return@queueScript delayScript(player, Animation(HUMAN_BEND_FORWARD).duration)
                }

                1 -> {
                    sendMessage(player, "And drop to your feet into a narrow underground corridor.")
                    teleport(player, Location(2760, 9388, 0))
                    if (qStage == ShiloVillage.SHILO_LEAVE_CAVERN) setQuestStage(player, Quests.SHILO_VILLAGE, ShiloVillage.SHILO_ENTER_BERVI)
                    return@queueScript stopExecuting(player)
                }
            }
            return@queueScript stopExecuting(player)
        }
    }

    // if you fail the agility check getting out of Bervi's tomb
    private fun failExit(player: Player) {
        queueScript(player, 0) { stage ->
            when (stage) {
                0 -> {
                    forceMove(player, player.location, Location(2767, 9375, 0), 0, 60, anim = HUMAN_CLIMB_UP)
                    return@queueScript delayScript(player, 2)
                }

                1 -> {
                    forceMove(player, player.location, Location(2765, 9375, 0), 0, 60, Direction.EAST, HUMAN_SLIDE_DOWN)
                    sendMessage(player, "You fall!")
                    sendChat(player, "Arrggghhhhhh!")
                    impact(player, RandomFunction.random(1, 11))
                    return@queueScript delayScript(player, 2)
                }

                2 -> {
                    animate(player, -1)
                    return@queueScript stopExecuting(player)
                }
            }
            return@queueScript stopExecuting(player)
        }
    }

    // if you succeed the agility check getting out of Bervi's tomb
    private fun succeedExit(player: Player) {
        queueScript(player, 0) { stage ->
            when (stage) {
                0 -> {
                    forceMove(player, player.location, Location(2767, 9375, 0), 0, 60, anim = HUMAN_CLIMB_UP)
                    return@queueScript delayScript(player, 2)
                }

                1 -> {
                    forceMove(player, player.location, Location(2769, 9375, 0), 0, 60, anim = HUMAN_CLIMB_UP)
                    return@queueScript delayScript(player, 2)
                }

                2 -> {
                    teleport(player, Location(2765, 2976, 0))
                    animate(player, -1)
                    sendMessage(player, "You manage to climb back out again!")
                    return@queueScript stopExecuting(player)
                }
            }
            return@queueScript stopExecuting(player)
        }
    }
}