package content.quest.olafsquest

import content.data.Quests
import content.data.consumables.Consumables
import content.quest.olafsquest.OlafsQuest.Companion.CARVINGS
import content.quest.olafsquest.OlafsQuest.Companion.COMPLETE
import content.quest.olafsquest.OlafsQuest.Companion.CRUDER_CARVING
import content.quest.olafsquest.OlafsQuest.Companion.CRUDE_CARVING
import content.quest.olafsquest.OlafsQuest.Companion.DAMP_PLANKS
import content.quest.olafsquest.OlafsQuest.Companion.DELIVERED
import content.quest.olafsquest.OlafsQuest.Companion.FIRE_LIT
import content.quest.olafsquest.OlafsQuest.Companion.MAP
import content.quest.olafsquest.OlafsQuest.Companion.MAP_ITEM
import content.quest.olafsquest.OlafsQuest.Companion.PLANKS
import content.quest.olafsquest.OlafsQuest.Companion.STARTED
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_INGRID
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_VOLF
import content.quest.olafsquest.OlafsQuest.Companion.WINDSWEPT_LOGS
import core.api.*
import core.game.consumable.Food
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items

/*
 * Talk-to dialogues of Olaf's Quest, verbatim from the OSRS transcript (archive/online/osrs/transcripts-quests); the
 * branches only the RuneScape transcript records (a lost carving, lost planks, a lost map, a full backpack) are its
 * lines. Lines no transcript records are marked "written" where they are.
 */

/** Long lines go into as many boxes as they need (four lines a box), so no line hangs under "Click here to continue". */
private fun DialogueLabeller.npcSays(anim: ChatAnim, text: String) {
    for (box in splitLines(text).toList().chunked(4)) npc(anim, *box.toTypedArray())
}
private fun DialogueLabeller.playerSays(anim: ChatAnim, text: String) {
    for (box in splitLines(text).toList().chunked(4)) player(anim, *box.toTypedArray())
}

/** The first piece of food in the pack, for Olaf (the transcript names bread and cooked fish; any food will do). */
internal fun foodIn(player: Player): Item? = player.inventory.toArray().filterNotNull()
    .firstOrNull { Consumables.getConsumableById(it.id)?.consumable is Food }

private fun owns(player: Player, id: Int) = hasAnItem(player, id).container != null

/** Olaf Hradson, on the shore north-east of Rellekka. */
class OlafDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = OlafsQuest.stage(player)
            loadLabel(player, when {
                !isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS) && stage == 0 -> "outlander"
                stage == 0 -> "intro"
                stage == STARTED -> if (inInventory(player, WINDSWEPT_LOGS)) "logs" else "no_logs"
                stage == CARVINGS -> "verdict"
                stage == DELIVERED -> "cold"
                stage == PLANKS -> if (owns(player, DAMP_PLANKS)) "still_cold" else "lost_planks"
                stage == FIRE_LIT -> "warm"
                else -> if (owns(player, MAP_ITEM)) "light" else "lost_map"
            })
        }

        label("outlander")
            npc(ChatAnim.ANGRY, "Get lost, outlander! I've no time for you!")

        label("intro")
            npc(ChatAnim.ASKING, "Who is that? Identify yourself!")
            player(ChatAnim.NEUTRAL, "It's me, ${player?.name ?: ""}. What are you doing out here?")
            npc(ChatAnim.SAD, "Nothing... Just carving these horribly broken pieces of driftwood.")
            npc(ChatAnim.SAD, "In the middle of nowhere.")
            npc(ChatAnim.SAD, "In damp clothing.")
            player(ChatAnim.HALF_ASKING, "Okay...")
            player(ChatAnim.NEUTRAL, "Well, have a nice day.")
            npc(ChatAnim.ASKING, "Wait! Would you do me a favour?")
            player(ChatAnim.ASKING, "What kind of a favour?")
            npcSays(ChatAnim.SAD, "Look, you see that heap of driftwood over there? That is my ship, and all that is left of my one shot at making my ancestors proud of me.")
            npcSays(ChatAnim.SAD, "My family have always been great explorers and seafarers, and I recently set off on my maiden voyage.")
            npcSays(ChatAnim.SAD, "However, a big storm - yes, a huge storm in fact - blew my ship onto the rocks. Three times.")
            npcSays(ChatAnim.NEUTRAL, "I've been sitting here ever since, trying to think of a way to make my family proud, and if you will help me...I think I have a way.")
            options(
                DialogueOption("yes", "Yes.", "Okay, I'll help you out.", ChatAnim.FRIENDLY),
                DialogueOption("no", "No.", "Possibly later, when you don't smell so damp.", ChatAnim.DISGUSTED),
                title = "Start Olaf's Quest?"
            )

        label("no")
            npc(ChatAnim.ANGRY, "Bah! Well, if you aren't going to help, do me a favour and jump off that cliff!")

        label("yes")
            exec { player, _ -> startQuest(player, Quests.OLAFS_QUEST) }
            npcSays(ChatAnim.HAPPY, "Thank you! I don't have much apart from my carvings, some driftwood and the map that I was following when I had my little...")
            npc(ChatAnim.HALF_GUILTY, "...accident.")
            npc(ChatAnim.NEUTRAL, "If you help me out, then I'll gladly hand it over.")
            player(ChatAnim.ASKING, "So, what is your plan?")
            npc(ChatAnim.NEUTRAL, "Well, I have a little food left, although it's a little briny.")
            npcSays(ChatAnim.NEUTRAL, "If you take a couple of carvings to my wife and son in the village over the hill and tell them that I sent you with them from a distant island, then I can wait out here for a week or so before returning.")
            player(ChatAnim.NEUTRAL, "Alright, hand me over the carvings and I'll be on my way.")
            npc(ChatAnim.HALF_GUILTY, "Well, none of these are any good. I'll need some fresh wood from a decent tree.")
            npcSays(ChatAnim.NEUTRAL, "When I was swimming for my life I saw an odd-looking windswept tree to the east of here, up that cliff.")
            npc(ChatAnim.ASKING, "Could you bring me some of that wood so I can work it?")
            npcSaysPlayer()
            npc(ChatAnim.HALF_GUILTY, "Yes...great eyes...they run in the family.")

        label("no_logs")
            npc(ChatAnim.ASKING, "So... Got the logs for me yet?")
            player(ChatAnim.NEUTRAL, "Not yet. I just popped back to see how you were doing.")
            npc(ChatAnim.SAD, "Still cold. Still damp. 'Bout average, really.")

        label("logs")
            player(ChatAnim.HAPPY, "Olaf, I cut some logs from the tree. Here's the wood.")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "logs_full") }
            npc(ChatAnim.HAPPY, "Wonderful! I'll carve them up now.")
            exec { player, npc ->
                animate(npc, OlafsQuestListeners.OLAF_CARVE_ANIM)
                if (removeItem(player, WINDSWEPT_LOGS)) {
                    addItem(player, CRUDE_CARVING)
                    addItem(player, CRUDER_CARVING)
                    OlafsQuest.setStage(player, CARVINGS)
                }
            }
            line("Olaf carves furiously.")
            npc(ChatAnim.HAPPY, "Done!")
            player(ChatAnim.HALF_ASKING, "That's it?")
            npc(ChatAnim.HAPPY, "Yep!")
            npc(ChatAnim.NEUTRAL, "This is for my wife, Ingrid. I'm sure she will love it. Tell her it's tribal or something.")
            player(ChatAnim.HALF_ROLLING_EYES, "Sure...")
            npc(ChatAnim.NEUTRAL, "And this one is for my son, Volf. Kids love planks in my experience. Tell him I said hello.")
            player(ChatAnim.ASKING, "Alright. They live in Rellekka, right?")
            npc(ChatAnim.NEUTRAL, "Yes. Hurry back! And don't forget the story: I'm not here, I'm someplace far away.")

        label("logs_full") // written: neither transcript records this branch
            npc(ChatAnim.NEUTRAL, "Wonderful! But you'll need a free space in your pack for what I carve. Come back when you have one.")

        // Stage 20: how each gift went, then the next
        label("verdict")
            npc(ChatAnim.ASKING, "So, how did my wife like her carving?")
            exec { player, _ ->
                loadLabel(player, when {
                    getVarbit(player, VARBIT_INGRID) == 1 -> "wife_happy"
                    inInventory(player, CRUDE_CARVING) -> "wife_pending"
                    else -> "wife_lost"
                })
            }
        label("wife_pending")
            player(ChatAnim.HALF_GUILTY, "I don't know... I've still got it.")
            npc(ChatAnim.ANNOYED, "Well, hurry up and give it to her then!")
            goto("son")
        label("wife_lost")
            player(ChatAnim.HALF_GUILTY, "I don't know... I may have accidentially lost it.")
            exec { player, _ ->
                if (freeSlots(player) < 1) loadLabel(player, "wife_lost_full")
                else { addItem(player, CRUDE_CARVING); loadLabel(player, "wife_lost_new") }
            }
        label("wife_lost_full")
            npc(ChatAnim.ANNOYED, "Well, I have some more for you, but if you can't carry it now you will have to come back when you can!")
            goto("son")
        label("wife_lost_new")
            npc(ChatAnim.ANGRY, "Useless! Here: I carved a few more while you were gone - give her this one and be quick about it!")
            goto("son")
        label("wife_happy")
            player(ChatAnim.HAPPY, "She was very happy with it!")
            npc(ChatAnim.HAPPY, "Wonderful!")
            npc(ChatAnim.SAD, "I wish i could see her again...")
            player(ChatAnim.ASKING, "Well, if this plan works out you will be able too, right?")
            npc(ChatAnim.NEUTRAL, "Yes, you're right.")
            goto("son")

        label("son")
            npc(ChatAnim.ASKING, "Did my son like his present? I'll bet he was thrilled.")
            exec { player, _ ->
                loadLabel(player, when {
                    getVarbit(player, VARBIT_VOLF) == 1 -> "son_happy"
                    inInventory(player, CRUDER_CARVING) -> "son_pending"
                    else -> "son_lost"
                })
            }
        label("son_pending")
            player(ChatAnim.HALF_GUILTY, "I'll bet he will be... but I've still got it.")
            npc(ChatAnim.ROLLING_EYES, "Well, take your time over it, why don't you.")
        label("son_lost")
            player(ChatAnim.HALF_GUILTY, "I don't know... I may have accidentially lost it.")
            exec { player, _ ->
                if (freeSlots(player) < 1) loadLabel(player, "son_lost_full")
                else { addItem(player, CRUDER_CARVING); loadLabel(player, "son_lost_new") }
            }
        label("son_lost_full")
            npcSays(ChatAnim.ANNOYED, "So, you can lose my son's carving and still have time to fill your backpack with rubbish. I'll make a replacement - you can come and get it when you can carry it.")
        label("son_lost_new")
            npc(ChatAnim.ANGRY, "Gah! Are you doing this deliberately now? Here, have another - and try not to lose this one!")
        label("son_happy")
            player(ChatAnim.HAPPY, "Yes, he was thrilled with it!")
            npc(ChatAnim.HAPPY, "I'll bet he's grown since I left, those many, many, many...hours ago.")
            player(ChatAnim.HALF_ROLLING_EYES, "That's doubtful, unless magic is involved.")
            npc(ChatAnim.NEUTRAL, "You have a good point. I can't wait to get back.")

        // Stage 30: the fire is out
        label("cold")
            player(ChatAnim.WORRIED, "Olaf, are you all right?")
            npc(ChatAnim.SAD, "So...cold...need...fire.")
            player(ChatAnim.NEUTRAL, "I delivered your carvings as you asked. Your family would like to see you again.")
            player(ChatAnim.WORRIED, "Here, let me get you to the village before you freeze to death.")
            npc(ChatAnim.SAD, "I won't...go...anywhere. I don't...care if I...freeze.")
            npc(ChatAnim.SAD, "I'd rather...die...than suffer...the shame.")
            exec { player, _ ->
                if (freeSlots(player) < 1) loadLabel(player, "cold_full")
                else if (addItem(player, DAMP_PLANKS)) OlafsQuest.setStage(player, PLANKS)
            }
            npc(ChatAnim.SAD, "Just get the...fire burning. Use...these.")
            player(ChatAnim.ANNOYED, "Well, at least give me the map like you promised!")
            npc(ChatAnim.SAD, "Too...cold...to...hear...whining.")
        label("cold_full")
            npc(ChatAnim.SAD, "Just get the...fire burning again. I have...some driftwood...you can use...when you can carry it.")

        // Stage 40
        label("still_cold")
            npc(ChatAnim.SAD, "So...very...cold. Almost cold enough to tear up an old map with my fevered shivering. Cough, cough.")
        label("lost_planks")
            exec { player, _ ->
                if (freeSlots(player) < 1) loadLabel(player, "lost_planks_full")
                else { addItem(player, DAMP_PLANKS); loadLabel(player, "lost_planks_new") }
            }
        label("lost_planks_full")
            player(ChatAnim.HALF_GUILTY, "Hey, Olaf. I dropped those slimy planks you gave me. They were not going to burn at all.")
            npc(ChatAnim.SAD, "Well...when you feel...like helping me...I'll give you some more. But you will need...to be able...to carry them.")
        label("lost_planks_new")
            player(ChatAnim.HALF_GUILTY, "Hey, Olaf. I dropped those slimy planks you gave me. Sorry, they were just too slippery to hold on to.")
            npc(ChatAnim.SAD, "Well, here, have another load. And get it right this time. I can feel...my life slipping away...cough, cough. Splutter")

        // Stage 50: the map
        label("warm")
            npc(ChatAnim.HAPPY, "Ahhhhhhhh... Much better.")
            player(ChatAnim.NEUTRAL, "Well, I'm glad you're happy. Can I have that map now?")
            exec { player, _ ->
                loadLabel(player, when {
                    freeSlots(player) < 1 -> "warm_full"
                    foodIn(player) != null -> "hungry"
                    else -> "earned"
                })
            }
        label("warm_full")
            npc(ChatAnim.NEUTRAL, "I'll hand it over when you have the space to carry it, and not before!")
        label("hungry")
            npc(ChatAnim.HALF_ASKING, "Well, okay...but could I have a little of that food first? I've had nothing but seaweed and biscuits for the past week.")
            options(
                DialogueOption("feed", "Alright, here, have some food. Now give me the map.", expression = ChatAnim.ANNOYED),
                DialogueOption("refuse", "Not a chance.", expression = ChatAnim.ANNOYED)
            )
        label("feed")
            exec { player, _ -> foodIn(player)?.let { player.inventory.remove(Item(it.id, 1)) } }
            npc(ChatAnim.HAPPY, "Oh... That was a banquet compared to the stuff I've been living off.")
            npc(ChatAnim.HALF_GUILTY, "Look, I have a bit of a confession. I think that the map may well be cursed.")
            player(ChatAnim.ANGRY, "What? All this running about for a cursed map! Couldn't you have made this little revelation before I fed you?")
            npc(ChatAnim.HALF_GUILTY, "Look, I'm sorry, okay. Remember that I followed this map and ended up on the rocks.")
            npc(ChatAnim.WORRIED, "It may be nothing, after all, but I think you should be very careful if you go looking for the treasure.")
            goto("earned")
        label("refuse")
            npc(ChatAnim.HALF_GUILTY, "Okay, okay, I was only asking.")
            goto("earned")
        label("earned")
            exec { player, _ -> if (addItem(player, MAP_ITEM)) OlafsQuest.setStage(player, MAP) }
            npc(ChatAnim.NEUTRAL, "Well, regardless, you've more than earned this map. It was the last one my grandfather, Sven the Helmsman, ever made.")
            npcSays(ChatAnim.NEUTRAL, "It is supposed to show the location of one of his stashes of treasure, but I have never been able to decipher the strange, runic inscriptions that point the way.")
            npc(ChatAnim.HAPPY, "I wish you luck!")
            player(ChatAnim.ASKING, "Well, thanks. What will you do now?")
            npc(ChatAnim.NEUTRAL, "I'll sit here and practice carving.")
            npc(ChatAnim.NEUTRAL, "If you pass this way again, I'll be glad if you drop my next load of work off with my family.")
            npc(ChatAnim.NEUTRAL, "That or bring me some food before I starve. Whichever.")
            item(Item(MAP_ITEM), "Olaf hands you the map.")

        // Stage 60 onwards
        label("light")
            npc(ChatAnim.ANNOYED, "Hey! I'm trying to carve and you're standing in my light! Move it!")
        label("lost_map")
            player(ChatAnim.HALF_GUILTY, "Olaf, I seem to have lost your map, can I have another?")
            npc(ChatAnim.ANGRY, "You lost the treasured map of Sven the Helmsman? How dare you!")
            exec { player, _ ->
                if (freeSlots(player) < 1) loadLabel(player, "lost_map_full")
                else { addItem(player, MAP_ITEM); loadLabel(player, "lost_map_new") }
            }
        label("lost_map_full")
            npc(ChatAnim.ANGRY, "You don't even have free space for a new one! Go away and don't bother me until you do.")
        label("lost_map_new")
            npc(ChatAnim.ANNOYED, "You'd best take better care of this one, or else!")
    }

    private fun npcSaysPlayer() = playerSays(ChatAnim.HALF_ROLLING_EYES, "Wow, you must have pretty good eyes to be able to see a single tree from the water during a heavy storm.")
}

/** Ingrid Hradson, by the well south-east of the longhall, while the quest is under way. */
class IngridDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (getVarbit(player, VARBIT_INGRID) == 1) "again" else "gift") }

        label("gift")
            player(ChatAnim.ASKING, "Excuse me, but are you Ingrid? The same Ingrid that is married to Olaf Hradson?")
            npc(ChatAnim.ASKING, "Yes I am. Why do you ask?")
            player(ChatAnim.NEUTRAL, "I am a friend of your husband. He sent me here with a gift for you.")
            player(ChatAnim.HAPPY, "An expensive, exotic gift from the far-flung and tropical shores of the Island of Obscurity.")
            npcSays(ChatAnim.AMAZED, "How wonderful! I assumed from the way the big oaf always referred to the rigging as 'big strings' that he couldn't navigate his way out of a soggy paper bag. So, can I see the gift he sent?")
            exec { player, _ -> loadLabel(player, if (inInventory(player, CRUDE_CARVING)) "give" else "mislaid") }
        label("give")
            exec { player, _ -> removeItem(player, CRUDE_CARVING) }
            player(ChatAnim.HAPPY, "Certainly! Here it is. He sends his best wishes along with it.")
            npc(ChatAnim.HALF_ASKING, "I see. It looks like a log with 'Olaf was here' carved in it.")
            player(ChatAnim.HAPPY, "It's tribal! Very tribal! I watched the natives carve it myself.")
            exec { player, _ ->
                addItemOrDrop(player, Items.BREAD_2309)
                setVarbit(player, VARBIT_INGRID, 1, true)
                OlafsQuestListeners.checkDelivered(player)
            }
            npc(ChatAnim.FRIENDLY, "Well, since you have come such a long way, you can have this. I baked it this morning, so it's still nice and fresh.")
            player(ChatAnim.HAPPY, "Oh, thank you! Enjoy your Obscurian Tribal Artefact(tm). It has a million-and-one uses!")
        label("mislaid")
            player(ChatAnim.HALF_GUILTY, "Well, not at the moment. I seem to have mislaid it.")
            npcSays(ChatAnim.HALF_ASKING, "Oh my...I was a little doubtful that you were telling the truth, but since you've lost something valuable, you must be a friend of my husbands.")
            npc(ChatAnim.SAD, "Come and see me again when you manage to keep a hold of it you poor, poor man.")

        label("again")
            npc(ChatAnim.ASKING, "Hello again! Have you any word from my husband?")
            player(ChatAnim.HALF_GUILTY, "Err, no, not yet. It takes a while for the messages to reach me, you know.")
            npc(ChatAnim.FRIENDLY, "Well, when you do, tell him we'll be more than happy to see him again.")
    }
}

/** Volf Olafson, north of the longhall by the helmet shop, while the quest is under way. */
class VolfDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (getVarbit(player, VARBIT_VOLF) == 1) "again" else "gift") }

        label("gift")
            player(ChatAnim.ASKING, "Volf? Son of Olaf Hradson?")
            npc(ChatAnim.ASKING, "Yes. Do I know you?")
            player(ChatAnim.NEUTRAL, "No, but I do know your father. He sent me with a present for you from, err...")
            player(ChatAnim.HALF_GUILTY, "From the Island of Obscurity.")
            npc(ChatAnim.AMAZED, "Oh! That was fast! He only set off recently, and I was wondering how he was doing. So, where is this gift?")
            exec { player, _ -> loadLabel(player, if (inInventory(player, CRUDER_CARVING)) "give" else "mislaid") }
        label("give")
            exec { player, _ -> removeItem(player, CRUDER_CARVING) }
            player(ChatAnim.HAPPY, "Right here. Enjoy!")
            npc(ChatAnim.HALF_ASKING, "What is it?")
            player(ChatAnim.HAPPY, "Very valuable. Have a nice time!")
            exec { player, _ ->
                addItemOrDrop(player, Items.SHARK_385)
                setVarbit(player, VARBIT_VOLF, 1, true)
                OlafsQuestListeners.checkDelivered(player)
            }
            npc(ChatAnim.FRIENDLY, "Wait! Here, take this. I was going to have it for my lunch, but I suppose you can have it in payment.")
            player(ChatAnim.HAPPY, "Thanks! Enjoy your new...thing!")
        label("mislaid")
            player(ChatAnim.HALF_GUILTY, "Well, I'm sure it's around here somewhere. I'll get back to you later when I find where I left it.")

        label("again")
            npc(ChatAnim.ASKING, "Hello again! Does my father send any word...or treasures like before?")
            player(ChatAnim.HALF_GUILTY, "Not today, but if he does, you will be the first to know.")
    }
}

/** Ingrid and Volf answer through their own DialoguePlugins; while the quest is under way these dialogues answer first. */
object OlafsFamily {
    @JvmStatic
    fun answer(player: Player, npc: core.game.node.entity.npc.NPC): Boolean {
        val stage = OlafsQuest.stage(player)
        if (stage < CARVINGS || stage >= COMPLETE) return false
        val delivered = getVarbit(player, if (npc.id == OlafsQuest.INGRID) VARBIT_INGRID else VARBIT_VOLF) == 1
        if (stage > CARVINGS && !delivered) return false
        openDialogue(player, if (npc.id == OlafsQuest.INGRID) IngridDialogue() else VolfDialogue(), npc)
        return true
    }
}
