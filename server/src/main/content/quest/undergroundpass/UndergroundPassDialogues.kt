package content.quest.undergroundpass

import content.data.Quests
import content.quest.biohazard.Biohazard
import content.quest.biohazard.KingLathasBiohazardDialogue
import content.quest.regicide.KingLathasRegicideDialogue
import content.quest.regicide.KoftikWellDialogue
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.item.Item
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import content.quest.undergroundpass.UndergroundPass.Companion.ATTR_PALADIN_FOOD
import content.quest.undergroundpass.UndergroundPass.Companion.COMPLETE
import content.quest.undergroundpass.UndergroundPass.Companion.GOT_CLOTH
import content.quest.undergroundpass.UndergroundPass.Companion.IBAN_DEAD
import content.quest.undergroundpass.UndergroundPass.Companion.MET_KOFTIK
import content.quest.undergroundpass.UndergroundPass.Companion.STARTED

/**
 * Talk-to dialogues of Underground Pass: King Lathas, Koftik at each of his six places, the three paladins, the
 * disciples of Iban and Kardia. The dwarves are in [UndergroundPassDwarfDialogues]. Lines are the 2008 video
 * transcript, with the OSRS transcript filling what the video skipped. Attacks (paladins, disciples) are handled by
 * the NPC behaviours, not here.
 */
class UndergroundPassDialogues : InteractionListener {
    override fun defineListeners() {
        on(NPCs.KING_LATHAS_364, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.makinghistory.MakingHistoryListeners.answer(player, node as NPC)) return@on true // academy: Making History's letters
            // Regicide takes over Lathas once the pass is done; Biohazard has him when its hoax is to be put to him
            if (Biohazard.stage(player) == Biohazard.REPORTED_ELENA) DialogueLabeller.open(player, KingLathasBiohazardDialogue(), node as NPC)
            else if (UndergroundPass.stage(player) >= COMPLETE) DialogueLabeller.open(player, KingLathasRegicideDialogue(), node as NPC)
            else DialogueLabeller.open(player, KingLathasPassDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(NPCs.KOFTIK_972, NPCs.KOFTIK_973, NPCs.KOFTIK_974, NPCs.KOFTIK_975, NPCs.KOFTIK_976, NPCs.KOFTIK_1209), IntType.NPC, "talk-to") { player, node ->
            // the Koftik by the Well of Voyage (the post-quest temple, west of x 2100) belongs to Regicide
            if (node.id == NPCs.KOFTIK_1209 && node.location.x < 2100) DialogueLabeller.open(player, KoftikWellDialogue(), node as NPC)
            else DialogueLabeller.open(player, KoftikDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.NILOOF_994, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, NiloofDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.KAMEN_996, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, KamenDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.KLANK_995, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, KlankDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(NPCs.SIR_JERRO_988, NPCs.SIR_CARL_989, NPCs.SIR_HARRY_990), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, PassPaladinDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.DISCIPLE_OF_IBAN_1002, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, DiscipleOfIbanDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.KARDIA_992, IntType.NPC, "talk-to") { player, node ->
            if (getAttribute(player, UndergroundPass.ATTR_CAT, false)) {
                sendMessage(player, "Kardia is busy talking to her cat.")
            } else {
                DialogueLabeller.open(player, KardiaDialogue(), node as NPC)
            }
            return@on true
        }
    }
}

class KingLathasPassDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = UndergroundPass.stage(player)
            when {
                stage == 0 && !UndergroundPass.canStart(player) -> loadLabel(player, "not_ready")
                stage == 0 -> loadLabel(player, "start")
                stage < IBAN_DEAD -> loadLabel(player, "in_progress")
                stage == IBAN_DEAD -> loadLabel(player, "iban_dead")
                else -> loadLabel(player, "complete")
            }
        }

        label("not_ready")
            player("Hello King Lathas.")
            npc("Adventurer, the underground pass is too dangerous for you yet.", "Come back when you are better prepared.")

        label("start")
            player("Hello King Lathas.")
            npc(ChatAnim.HAPPY, "Adventurer, thank Saradomin for your arrival!")
            player(ChatAnim.ASKING, "Have your scouts found a way through the mountains?")
            npc("Not quite, we found a path to where we expected to find the Well of Voyage, an ancient portal to west RuneScape.")
            npc("However during recent times a cluster of cultists have settled there, run by a madman named Iban.")
            player(ChatAnim.THINKING, "Iban?")
            npc("A crazy loon who claims to be the son of Zamorak.")
            npc("Go meet my main tracker, Koftik. He will help you. He waits for you at the west side of West Ardougne.")
            npc("We must find a way through these caverns if we are to stop my brother Tyras.")
            player("I'll do my best Lathas.")
            exec { player, _ -> if (!startQuest(player, Quests.UNDERGROUND_PASS)) loadLabel(player, "end") }
            npc(ChatAnim.WORRIED, "A warning traveller, the underground pass is lethal. We lost many men exploring those caverns. Go prepared with food and armour or you won't last long.")

        label("in_progress")
            player("Good day King Lathas.")
            npc("And to you adventurer. Have you found a way through the Underground Pass yet?")
            player("Not yet.")
            npc("Well keep at it. Come to me when you have something to report.")

        label("iban_dead")
            npc("The traveller returns, any news?")
            player(ChatAnim.HAPPY, "Indeed, the quest is complete, Lathas. I have defeated Iban and his undead minions.")
            npc(ChatAnim.HAPPY, "Incredible, you are a truly awesome warrior. Now we can begin to restore the Well of Voyage.")
            npc("Once our mages have re-summoned the well, I will send a band of troops led by yourself to head into west RuneScape and stop Tyras.")
            player("I will be ready and waiting.")
            npc("Your loyalty is appreciated, traveller.")
            exec { player, _ -> finishQuest(player, Quests.UNDERGROUND_PASS) }

        label("complete")
            player("Good day my liege. Any progress with the Well of Voyage?")
            npc("Our mages are hard at work restoring the Well of Voyage. Once it is re-summoned, we move against my brother.")

        label("end")
    }
}

class KoftikDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val stage = UndergroundPass.stage(player)
            when (npc.id) {
                NPCs.KOFTIK_972 -> when {
                    stage == STARTED -> loadLabel(player, "outside_first")
                    stage in MET_KOFTIK until IBAN_DEAD -> loadLabel(player, "outside_again")
                    stage == IBAN_DEAD -> loadLabel(player, "outside_iban_dead")
                    else -> loadLabel(player, "outside_idle")
                }
                NPCs.KOFTIK_973 -> if (stage < GOT_CLOTH || !inInventory(player, Items.DAMP_CLOTH_1485)) loadLabel(player, "bridge") else loadLabel(player, "bridge_again")
                NPCs.KOFTIK_974 -> loadLabel(player, "grid")
                NPCs.KOFTIK_975 -> loadLabel(player, "second_level")
                NPCs.KOFTIK_976 -> if (getAttribute(player, "up:koftik-mad", false)) loadLabel(player, "mad_again") else loadLabel(player, "mad")
                NPCs.KOFTIK_1209 -> when (stage) {
                    IBAN_DEAD -> loadLabel(player, "sane")
                    COMPLETE -> loadLabel(player, "sane_again")
                    else -> loadLabel(player, "end")
                }
            }
        }

        // 972: outside the pass
        label("outside_first")
            player("Hello there, are you the King's scout?")
            npc("That I am, brave adventurer. King Lathas informed me that you need to cross these mountains.")
            npc("I'm afraid you'll have to go through the ancient underground pass.")
            player("That's OK, I've travelled through many a cave in my time.")
            npc(ChatAnim.WORRIED, "These caves are different... They're filled with the spirit of Zamorak.")
            npc(ChatAnim.WORRIED, "You can feel it as you wind your way round the stalagmites.. an icy chill that penetrates the very fabric of your being.")
            npc("Not so many travellers come down here these days, ... but there are some who are still foolhardy enough.")
            options(
                DialogueOption("take_chances", "I'll take my chances."),
                DialogueOption("tell_more", "Tell me more...")
            )

        label("take_chances")
            exec { player, _ -> UndergroundPass.setStage(player, MET_KOFTIK) }
            npc("Okay traveller, I'll catch up with you by the bridge.")

        label("tell_more")
            npc("I remember seeing one such warrior. Going by the name of Randas... .. he stood tall and proud like an Elven King.")
            npc("...That same pride made him vulnerable to Zamorak's calls. Randas' worthy desire to be a great and mighty warrior also made him corruptible to Zamorak's promises of glory.")
            npc("..Zamorak showed him a way to achieve his goals by appealing to that most base and dark nature ...that resides in all of us.")
            player(ChatAnim.ASKING, "What happened to him?")
            npc(ChatAnim.SAD, "No one knows...")
            exec { player, _ -> UndergroundPass.setStage(player, MET_KOFTIK) }
            npc("Anyway, head on in when you're ready. You'll soon come to a bridge, I will catch up with you there.")

        label("outside_again")
            npc("I know it's scary in there, but you'll have to go in alone. I'll catch up as soon as I can.")

        label("outside_iban_dead")
            player("Thanks for showing me the way out Koftik.")
            npc("Always a pleasure. Have you informed the king about Iban?")
            player("No, not yet.")
            npc("This is no time to linger. The King must know that Iban is dead. This is a truly historical moment for Ardougne.")

        label("outside_idle")
            player("Hello. What are you up to?")
            npc("Nothing exciting, just keeping an eye out.")

        // 973: the fire by the bridge
        label("bridge")
            player("Koftik, how can we cross the bridge?")
            npc("I'm not sure, seems as if others were here before us.")
            npc("I found this cloth amongst the charred remains of some arrows.")
            exec { player, _ ->
                if (freeSlots(player) == 0) {
                    loadLabel(player, "bridge_no_room")
                } else {
                    addItem(player, Items.DAMP_CLOTH_1485)
                    UndergroundPass.setStage(player, GOT_CLOTH)
                }
            }
            item(Item(Items.DAMP_CLOTH_1485), "Koftik gives you some cloth. It's coated in an oily substance.")
            player(ChatAnim.THINKING, "Charred arrows? They must have been trying to burn something. Or someone!")
            player("Interesting... we better keep our eyes open.")
            npc("I have also found the remains of a book...")
            options(
                DialogueOption("litter", "Not to worry, probably just litter."),
                DialogueOption("what_say", "What does it say?")
            )

        label("bridge_no_room")
            item(Item(Items.DAMP_CLOTH_1485), "Koftik tries to give you some cloth but you don't have room for it.")

        label("litter")
            npc("Well... maybe?")

        label("what_say")
            npc("It seems to be written by the adventurer Randas. It read...")
            exec { player, _ -> UndergroundPassBooks.diaryOfRandas(player) }

        label("bridge_again")
            player("Hi Koftik.")
            npc("Hello adventurer. I'll catch up with you further on. Have a look by the fire if you need more cloth.")

        // 974: the grid
        label("grid")
            player("Hello Koftik.")
            npc(ChatAnim.WORRIED, "Do you hear them? The voices tell me things.")
            player(ChatAnim.HALF_WORRIED, "Are you okay?")
            npc("The path of the righteous man is beset on all sides by the iniquities of the selfish and the tyranny of evil men.")
            player(ChatAnim.THINKING, "Tyranny of the righteous? What?")
            npc("So many paths to choose... Here we must all take our own path.")

        // 975: the second level, by the crates
        label("second_level")
            npc(ChatAnim.WORRIED, "The voices, they've been telling me things...")
            player(ChatAnim.HALF_WORRIED, "Koftik, is everything okay? You're getting me worried.")
            npc("Don't be friend. Anyway, do you know the definition of insanity?")
            player(ChatAnim.THINKING, "Err... what?")
            npc("The definition of insanity is doing the same thing over and over, expecting things to change.")
            npc("I spent years doing the same thing, day in and day out. I always wanted more but I never got it. Now, I finally see why...")
            npc(ChatAnim.LAUGH, "You see, once I was insane. But now... now I am finally free...")
            player(ChatAnim.THINKING, "Err... what?")

        // 976: mad, in Iban's lair
        label("mad")
            exec { player, _ -> setAttribute(player, "up:koftik-mad", true) }
            npc(ChatAnim.HAPPY, "Traveller is that you?.. my friend on a mission!")
            player(ChatAnim.WORRIED, "Koftik, you're still here, you should leave.")
            npc("Leave? ...leave?..this is my home now. Home with my lord, he talks to me, he's my friend.")
            line("Koftik seems to be in a weak state of mind.")
            player(ChatAnim.WORRIED, "Koftik you should really leave these caverns.")
            npc("Not now, we're all the same down here. There's just you and those Dwarfs left to be converted.")
            player(ChatAnim.THINKING, "Dwarfs?")
            npc(ChatAnim.ANGRY, "Foolish Dwarfs, still believing they can resist. No one resists Iban, go traveller.")
            npc("The Dwarfs to the south, they're not safe in the south.")
            npc(ChatAnim.ANGRY_WITH_SMILE, "We'll show them, go slay them m'lord. He'll be so proud, that's all I want.")
            player(ChatAnim.SAD, "I'll pray for you.")

        label("mad_again")
            npc(ChatAnim.HAPPY, "Nice job killing those Paladins. You're much closer to his side now. Perhaps you could kill those dwarves as well. That would really please him.")
            npc(ChatAnim.ANGRY_WITH_SMILE, "Head south and through the tunnel. You'll find the dwarves at the other end. Go slay them. Slay them for our lord!")

        // 1209: sane again, in the entrance cavern
        label("sane")
            npc(ChatAnim.AMAZED, "Traveller, where am I? I can't remember a thing!")
            player("We were losing you to Iban's influence...")
            npc(ChatAnim.THINKING, "What?..of course, the voices. ... But they've stopped. What happened?")
            player(ChatAnim.HAPPY, "Iban's dead, I destroyed him.")
            npc(ChatAnim.HAPPY, "You've done well, now we must inform the King. He'll have to send in some high mages to resurrect the Well of Voyage. Follow me, I'll lead you out.")
            player(ChatAnim.HAPPY, "At last! I've had enough of caves.")
            exec { player, _ ->
                sendMessage(player, "Koftik leads you back up through the winding caverns...")
                sendMessage(player, "... and back to the cave entrance.")
                teleport(player, Location.create(2438, 3315, 0))
            }

        label("sane_again")
            player("Thanks for showing me the way out Koftik.")
            npc("Always a pleasure.")

        label("end")
    }
}

/** Sir Jerro, Sir Carl and Sir Harry share one conversation. */
class PassPaladinDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                UndergroundPass.stage(player) >= COMPLETE -> loadLabel(player, "scum")
                getAttribute(player, ATTR_PALADIN_FOOD, false) -> loadLabel(player, "again")
                else -> loadLabel(player, "first")
            }
        }

        label("first")
            player("Hello Paladin. I wasn't expecting to see anyone else down here.")
            npc("Nor were we traveller. What are you doing in this most unholy place?")
            player("I'm looking for a safe route through these caverns, under order of King Lathas.")
            npc("Ah, the king tasked us with the same mission. Alas, a little further on lies the great doors of Iban. We've tried everything, but we cannot enter.")
            npc("Anyway, you've done well to get this far traveller. Here eat...")
            exec { player, _ ->
                if (freeSlots(player) < 7) {
                    loadLabel(player, "no_room")
                } else {
                    addItem(player, Items.BREAD_2309, 2)
                    addItem(player, Items.MEAT_PIE_2327, 2)
                    addItem(player, Items.STEW_2003)
                    addItem(player, Items.PRAYER_POTION2_141)
                    addItem(player, Items.ATTACK_POTION2_123)
                    setAttribute(player, ATTR_PALADIN_FOOD, true)
                }
            }
            item(Item(Items.ATTACK_POTION2_123), Item(Items.MEAT_PIE_2327), "The Paladin gives you some supplies.")
            player(ChatAnim.HAPPY, "Great, thanks a lot.")

        label("no_room")
            item(Item(Items.ATTACK_POTION2_123), Item(Items.MEAT_PIE_2327), "The Paladin tries to give you some supplies but you don't have enough room to take them.")

        label("again")
            npc("Hello again traveller. You should consider leaving this place. Let us handle things here.")

        label("scum")
            npc(ChatAnim.FURIOUS, "You again... die Zamorakian scum!")
    }
}

class DiscipleOfIbanDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hi.")
        exec { player, _ ->
            if (!inEquipment(player, Items.ZAMORAK_ROBE_1033) || !inEquipment(player, Items.ZAMORAK_ROBE_1035)) {
                loadLabel(player, "impostor")
            } else {
                loadLabel(player, "robed" + RandomFunction.random(4))
            }
        }

        label("impostor")
            npc(ChatAnim.FURIOUS, "An impostor... Die, scum!")

        label("robed0")
            npc("Iban is our father, our guide. Soon he will rule all life.")

        label("robed1")
            npc("Som Molica Aniul Demonte.")
            player(ChatAnim.THINKING, "Pardon?")

        label("robed2")
            npc("Hail the great one, my lord Iban. I die for you again and again.")
            player(ChatAnim.THINKING, "Is that possible?")
            npc("Under Iban anything is possible. Death is only the beginning.")

        label("robed3")
            npc("Succumb to the might of Iban, the ruler of this world.")
    }
}

class KardiaDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.FURIOUS, "Blast them dwarves! We need to deal with them!")
    }
}
