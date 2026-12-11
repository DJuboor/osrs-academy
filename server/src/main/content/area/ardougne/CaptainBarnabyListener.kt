package content.area.ardougne

import content.travel.Ships
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.item.Item
import core.tools.END_DIALOGUE
import org.rs09.consts.Items
import org.rs09.consts.NPCs


class CaptainBarnabyListener : InteractionListener {
    override fun defineListeners() {
        on(NPCs.CAPTAIN_BARNABY_4974, IntType.NPC, "talk-to") { player, npc ->
            if (content.quest.myarm.MyArmsBigAdventure.answerBarnaby(player, npc as core.game.node.entity.npc.NPC)) return@on true // academy: My Arm's Big Adventure's crossing
            openDialogue(player,CaptainBarnabyDialogue(), npc)
            return@on true
        }
        on(NPCs.CAPTAIN_BARNABY_4974, IntType.NPC, "pay-fare") { player, _ ->
            if (inEquipment(player, Items.RING_OF_CHAROSA_6465)) { // academy: the Ring of charos (a) rides free (2009)
                playJingle(player, 171)
                Ships.ARDOUGNE_TO_BRIMHAVEN.sail(player)
            } else if (removeItem(player,Item(Items.COINS_995,30))) {
                sendMessage(player,"You pay 30 coins and board the ship.")
                playJingle(player, 171)
                Ships.ARDOUGNE_TO_BRIMHAVEN.sail(player)
            } else {
                sendMessage(player,"You don't have enough coins.")
            }
            return@on true
        }
    }
}

class CaptainBarnabyDialogue : DialogueFile(){
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl("Do you want to go on a trip to Brimhaven?").also { stage += 1 }
            1 -> npcl( "The trip will cost you 30 coins.").also { stage += 1 }
            2 -> (if (inEquipment(player!!, Items.RING_OF_CHAROSA_6465)) options("Yes please.", "No, thank you.", "(Charm) Or I could pay you nothing at all...") // academy: the Ring of charos (a)'s free trip (2009)
                  else options("Yes please.", "No, thank you.")).also { stage += 1 }
            3 -> when (buttonID) {
                1 -> playerl("Yes please.").also { stage = 10 }
                2 ->  playerl("No, thank you.").also { stage = END_DIALOGUE }
                3 -> playerl("Or I could pay you nothing at all...").also { stage = 20 } // academy: charmed
            }
            20 -> npcl("Mmmm ... Nothing at all you say ...").also { stage++ } // academy: charmed, as the Port Sarim seamen
            21 -> npcl("Yes, why not - jump aboard then.").also { stage++ }
            22 -> {
                playJingle(player!!, 171)
                Ships.ARDOUGNE_TO_BRIMHAVEN.sail(player)
                stage = END_DIALOGUE
            }
            10 -> {
                if (removeItem(player!!,Item(Items.COINS_995,30))) {
                    sendMessage(player!!,"You pay 30 coins and board the ship.")
                    playJingle(player!!, 171)
                    Ships.ARDOUGNE_TO_BRIMHAVEN.sail(player)
                    stage = END_DIALOGUE
                } else{
                    playerl("Sorry, I don't seem to have enough coins.").also{ stage = END_DIALOGUE }
                }
            }
        }
    }
}