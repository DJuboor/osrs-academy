package content.quest.mountaindaughter

import content.data.Quests
import content.quest.mountaindaughter.MountainDaughter.Companion.BEAR_KILLED
import content.quest.mountaindaughter.MountainDaughter.Companion.BEAR_REVEALED
import content.quest.mountaindaughter.MountainDaughter.Companion.BURIAL
import content.quest.mountaindaughter.MountainDaughter.Companion.COMPLETE
import content.quest.mountaindaughter.MountainDaughter.Companion.FOOD_ASKED_HAMAL
import content.quest.mountaindaughter.MountainDaughter.Companion.FOOD_ASKED_JOKUL
import content.quest.mountaindaughter.MountainDaughter.Companion.FOOD_GAVE_SEED
import content.quest.mountaindaughter.MountainDaughter.Companion.HEARD_SPIRIT
import content.quest.mountaindaughter.MountainDaughter.Companion.LAST_REQUEST
import content.quest.mountaindaughter.MountainDaughter.Companion.REL_ASKED_BRUNDT
import content.quest.mountaindaughter.MountainDaughter.Companion.REL_ASKED_HAMAL
import content.quest.mountaindaughter.MountainDaughter.Companion.REL_FOUND_SVIDI
import content.quest.mountaindaughter.MountainDaughter.Companion.REL_GAVE_GUARANTEE
import content.quest.mountaindaughter.MountainDaughter.Companion.REL_GOT_GUARANTEE
import content.quest.mountaindaughter.MountainDaughter.Companion.REL_MINED_ROCK
import content.quest.mountaindaughter.MountainDaughter.Companion.STARTED
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_BURIAL
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_BRUNDT_DONE
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_FOOD
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_GAVE_NECKLACE
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_HEARD_BEAR
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_HEARD_BURIAL
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_HEARD_DEATH
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_BEAR_DISCOVERY
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_RELATIONS
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_RELATIONS_DONE
import content.quest.mountaindaughter.MountainDaughterListeners.Companion.BEARHEAD
import content.quest.mountaindaughter.MountainDaughterListeners.Companion.CORPSE
import content.quest.mountaindaughter.MountainDaughterListeners.Companion.HALF_ROCK
import content.quest.mountaindaughter.MountainDaughterListeners.Companion.NECKLACE
import content.quest.mountaindaughter.MountainDaughterListeners.Companion.SAFETY_GUARANTEE
import content.quest.mountaindaughter.MountainDaughterListeners.Companion.WHITE_PEARL
import content.quest.mountaindaughter.MountainDaughterListeners.Companion.WHITE_PEARL_SEED
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item

/*
 * The talk-to dialogues of Mountain Daughter. Every line is the OSRS wiki's quest transcript (Transcript:Mountain
 * Daughter) or, for the branches it lacks (lost items, Brundt's and Svidi's in-between lines, the camp before the
 * quest), the RuneScape wiki's 2009-era one, word for word; the NPC transcripts (Hamal, the guard, the camp dwellers,
 * Jokul, Ragnar, Svidi) give the lines after the quest. "[player name/Fremennik name]" is MountainDaughter.name.
 */

private fun stage(p: Player) = MountainDaughter.stage(p)
private fun vb(p: Player, id: Int) = MountainDaughter.vb(p, id)
private fun nm(p: Player) = MountainDaughter.name(p)
private fun hasAnywhere(p: Player, id: Int) = hasAnItem(p, id).exists()

class HamalDialogue : DialogueLabeller() {
    companion object { const val THANKED = "/save:mdaughter:hamal-thanked" }

    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 -> "greet"
                s == STARTED -> "started"
                s == HEARD_SPIRIT -> if (vb(player, VB_HEARD_DEATH) == 0) "found" else "what"
                s == LAST_REQUEST -> "dead"
                s == BEAR_REVEALED || s == BEAR_KILLED ->
                    if (vb(player, VB_HEARD_BEAR) == 0) "bear" else if (s == BEAR_REVEALED) "bear_help" else "bear_killed"
                s == BURIAL -> if (inInventory(player, NECKLACE)) "burial_necklace" else "burial"
                else -> "after"
            })
        }

        // Before the quest
        label("greet")
            npc(ChatAnim.NEUTRAL, "Greetings, outerlander, I am Hamal. I am the chieftain of this tribe.")
            player(ChatAnim.NEUTRAL, "And my name is ${player?.let { nm(it) } ?: ""}, honourable chieftain.")
            npc(ChatAnim.NEUTRAL, "Ah, an outerlander with manners.")
            npc(ChatAnim.ASKING, "So tell me what you want from us.")
            options(
                DialogueOption("fremennik", "Actually, I'm a Fremennik.", "Actually, I'm a Fremennik, not an outerlander.", optionIf = { p, _ -> MountainDaughter.fremennik(p) }),
                DialogueOption("hostile", "Why is everyone so hostile?", "Why is everyone being so hostile to me?", ChatAnim.ASKING),
                DialogueOption("quest", "I'm looking for a quest!", "I'm looking for a quest! Do you have any for me?")
            )

        label("fremennik")
            npc(ChatAnim.ANNOYED, "We are not Fremennik, outerlander.")
            player(ChatAnim.ASKING, "But you look like Fremennik!")
            npc(ChatAnim.NEUTRAL, "And you do not look like a Fremennik, but still claim to be one.")
            npc(ChatAnim.NEUTRAL, "But I will not deceive you. We were part of the Fremennik once, but left the village of Rellekka long ago.")
            options(
                DialogueOption("up_here", "So what are you doing up here?", "So what are you lot all doing up here in the mountains?", ChatAnim.ASKING),
                DialogueOption("fascinating", "That's fascinating.", "That's fascinating, but I'm afraid I have other things to do at the moment.")
            )

        label("fascinating")

        label("hostile")
            npc(ChatAnim.NEUTRAL, "We are a solitary group, outerlander, and have little experience or interest in outside contact.")
            npc(ChatAnim.NEUTRAL, "It is also our custom not to talk to outerlanders without my sanction. And I see no reason to sanction it for you.")
            options(
                DialogueOption("up_here", "So what are you doing up here?", "So what are you lot all doing up here in the mountains?", ChatAnim.ASKING),
                DialogueOption("stop_talking", "Oh, I'll stop talking to you then.")
            )

        label("stop_talking")
            npc(ChatAnim.NEUTRAL, "As you wish, outerlander.")

        label("up_here")
            npc(ChatAnim.NEUTRAL, "We left Rellekka because we wanted to live closer to nature. We feel that the people of Rellekka have grown complacent and rely too much on their tools rather than their skill. And while they share our view on the sanctity")
            npc(ChatAnim.NEUTRAL, "of the runestones, they still employ and actively use magic.")
            npc(ChatAnim.ANGRY, "Their Seer is an affront to the gods!")
            exec { player, _ -> if (!MountainDaughter.fremennik(player)) loadLabel(player, "anyway") }
            player(ChatAnim.HAPPY, "And you haven't even seen what he did to his house!")
            npc(ChatAnim.ASKING, "What?")
            goto("anyway")

        label("anyway")
            npc(ChatAnim.NEUTRAL, "Anyway.")
            npc(ChatAnim.NEUTRAL, "We do not recognise the council of Rellekka and want nothing more to do with them. We live on rock and stone now, pure and hard.")
            npc(ChatAnim.NEUTRAL, "We move on to another part of the mountain slope when the rough land cannot sustain us anymore.")
            npc(ChatAnim.NEUTRAL, "That said, we have tarried at this location for too long and should be moving on.")
            player(ChatAnim.ASKING, "So why are you still here?")
            npc(ChatAnim.NEUTRAL, "For one thing, this side of the mountain is mostly free from the menace of the trolls and the delvings of the deformed dwarves.")
            player(ChatAnim.ASKING, "And?")
            npc(ChatAnim.SAD, "Well, you see...")
            npc(ChatAnim.SAD, "My daughter has gone missing. We have been looking for her and cannot go on without her.")
            goto("missing")

        label("missing")
            options(
                DialogueOption("search", "I will search for her!", "A damsel in distress! I will search for her!", ChatAnim.HAPPY),
                DialogueOption("sorry", "I'm sorry to hear that.", expression = ChatAnim.SAD),
                DialogueOption("trolls", "Maybe the trolls got her?", expression = ChatAnim.ASKING)
            )

        label("sorry")
            npc(ChatAnim.ANNOYED, "We do not need your sympathy, outerlander.")

        label("trolls")
            npc(ChatAnim.ANGRY, "Do not say such things in jest, outerlander.")
            npc(ChatAnim.NEUTRAL, "Besides, stealth and kidnapping is not their way.")
            options(
                DialogueOption("search", "I will search for her!", "A damsel in distress! I will search for her!", ChatAnim.HAPPY),
                DialogueOption("forget", "Forget it then.", "Forget it then, you can figure it out on your own.")
            )

        label("forget")

        label("search")
            exec { player, _ ->
                if (!player.questRepository.getQuest(Quests.MOUNTAIN_DAUGHTER).hasRequirements(player)) {
                    sendMessage(player, "You do not meet the requirements to start : 'Mountain Daughter'.")
                    loadLabel(player, "no_reqs")
                }
            }
            npc(ChatAnim.LAUGH, "Haha, you have spirit, ${player?.let { nm(it) } ?: ""}.")
            npc(ChatAnim.NEUTRAL, "But we do not employ outerlanders.")
            player(ChatAnim.NEUTRAL, "You don't need to employ me! Just let me look for her.")
            npc(ChatAnim.THINKING, "Hmmm.")
            exec { player, _ -> startQuest(player, Quests.MOUNTAIN_DAUGHTER) }
            npc(ChatAnim.NEUTRAL, "That seems acceptable to me. Very well, I will allow you to look for her.")
            npc(ChatAnim.NEUTRAL, "I will instruct my people to let you roam about the area freely, and give limited consent to them to talk to you.")
            player(ChatAnim.HAPPY, "Great! I'll be back with her soon. Just wait here.")
            npc(ChatAnim.NEUTRAL, "Oh, I'll be waiting here alright.")

        label("no_reqs")

        label("quest")
            npc(ChatAnim.NEUTRAL, "We do not employ outerlanders.")
            player(ChatAnim.NEUTRAL, "Okay, I know the drill, where do I sign up for the trials to join your tribe?")
            npc(ChatAnim.ANNOYED, "And we certainly don't let them join us!")

        // Looking for her
        label("started")
            options(
                DialogueOption("where", "Any idea on where I should start looking?", "Uhm... any idea on where I should start looking for your daughter?", ChatAnim.ASKING),
                DialogueOption("looks", "What does your daughter look like?", expression = ChatAnim.ASKING)
            )

        label("where")
            npc(ChatAnim.NEUTRAL, "There is a large pool of water beyond the camp. She used to go there often, it was her favourite spot.")
            npc(ChatAnim.NEUTRAL, "Ragnar, her fiance, is probably there as well. I will give him my permission to talk to you.")

        label("looks")
            npc(ChatAnim.NEUTRAL, "She is the fairest maiden of all our tribe, and I daresay of all the northern lands. She has flowing black hair, and when last we saw her, she was wearing a brown dress.")
            npc(ChatAnim.NEUTRAL, "Perhaps you should speak to the man she is to marry, tribesman Ragnar. He can probably tell you more.")
            npc(ChatAnim.NEUTRAL, "You can find him out by the pool beyond the camp, where my daughter used to go so often.")

        // The two errands
        label("found")
            player(ChatAnim.HAPPY, "I have found your daughter!")
            npc(ChatAnim.ASKING, "Where is she? Tell me, outerlander!")
            player(ChatAnim.SAD, "Well, er, she is dead.")
            exec { player, _ -> MountainDaughter.setVb(player, VB_HEARD_DEATH, 1) }
            npc(ChatAnim.ANGRY, "Do not play games with me. I gave you leave to walk about our camp, not to trick us.")
            goto("menu")

        label("what")
            npc(ChatAnim.ASKING, "What is it, outerlander?")
            goto("menu")

        label("menu")
            options(
                DialogueOption("never_mind", "Never mind."),
                DialogueOption("rellekka", "About the people of Rellekka...", optionIf = { p, _ -> !MountainDaughter.peaceDone(p) }),
                DialogueOption("food", "About your food supplies...", optionIf = { p, _ -> !MountainDaughter.foodDone(p) })
            )

        label("never_mind")

        label("rellekka")
            exec { player, _ ->
                loadLabel(player, when (MountainDaughter.relations(player)) {
                    0 -> "rel_why_menu"
                    REL_ASKED_HAMAL -> "rel_looking"
                    REL_FOUND_SVIDI -> "rel_coward"
                    REL_ASKED_BRUNDT, REL_MINED_ROCK -> "rel_rock"
                    else -> "rel_done"
                })
            }

        label("rel_why_menu")
            options(
                DialogueOption("rel_why", "Why do you hate them so much?", expression = ChatAnim.ASKING),
                DialogueOption("bickerers", "You're all such a group of petty bickerers!", "You're all such a group of petty bickerers! I've only just gone and made peace between Miscellania and Etceteria!",
                    ChatAnim.ANNOYED, optionIf = { p, _ -> isQuestComplete(p, Quests.THRONE_OF_MISCELLANIA) })
            )

        label("rel_why")
            npc(ChatAnim.NEUTRAL, "We do not hate them, outerlander, but we do not approve of their ways either.")
            player(ChatAnim.ASKING, "But don't you basically believe in the same things?")
            npc(ChatAnim.NEUTRAL, "It is true that our beliefs are not all that different, but we have a different way of applying them, a stricter way.")
            player(ChatAnim.ASKING, "So you've never considered, say, making peace with them?")
            npc(ChatAnim.NEUTRAL, "We are not at war with them, outerlander, but we try to ignore each other.")
            npc(ChatAnim.NEUTRAL, "But I must admit that I have, in fact, sent out a representative to Rellekka to talk about improving relations and perhaps setting up a basic trade route.")
            npc(ChatAnim.SAD, "My daughter was always asking me to do that, and now that she is not here right now, I thought perhaps it was the right thing to do.")
            exec { player, _ ->
                MountainDaughter.raise(player, VB_RELATIONS, REL_ASKED_HAMAL)
                if (isQuestComplete(player, Quests.THRONE_OF_MISCELLANIA)) loadLabel(player, "rel_again")
            }
            player(ChatAnim.HAPPY, "Great! Well, that was easy.")
            goto("rel_svidi")

        label("rel_again")
            player(ChatAnim.HAPPY, "Great! I was worried for a moment there that I'd have to go through this whole peace making thing again.")
            goto("rel_svidi")

        label("rel_svidi")
            npc(ChatAnim.SAD, "Unfortunately we have not heard from Svidi, our representative, for a few days.")
            npc(ChatAnim.ANNOYED, "I would not be surprised if those ignorants in Rellekka are holding him captive.")
            player(ChatAnim.ASKING, "Shall I go looking for him as well then?")
            npc(ChatAnim.NEUTRAL, "Do as you wish, outerlander.")

        label("bickerers")
            npc(ChatAnim.ASKING, "Miscellania? So that group survived?")
            player(ChatAnim.ASKING, "Why, do you know them?")
            npc(ChatAnim.NEUTRAL, "Oh yes... that group left the mainland a long time ago. And good riddance to them, I say.")
            player(ChatAnim.ASKING, "Don't tell me you're fighting them as well.")
            npc(ChatAnim.NEUTRAL, "Oh, we're not fighting anyone. But we cannot forgive them for their insulting behaviour before they left.")
            npc(ChatAnim.ANNOYED, "It is quite inappropriate to pray to the gods when the moon is half full. Yet it is almost as if they wanted to make a point of it, holding parties in honour of gods almost every night.")
            npc(ChatAnim.NEUTRAL, "That, and they like to dress up in fancy clothes a bit too much to our tastes.")
            player(ChatAnim.ANNOYED, "Go on then, go on, tell me, who else split off from your little group of infighting barbarians?")
            npc(ChatAnim.ASKING, "How do you mean? There is no one else. Well, there's the Gunnarian people who left this area over a century ago, but they don't really count, do they?")
            npc(ChatAnim.NEUTRAL, "And I suppose that the people of-")
            player(ChatAnim.ANGRY, "No! Forget it! I didn't really want to hear all that!")
            goto("menu")

        label("rel_looking")
            player(ChatAnim.NEUTRAL, "Oh, right, I was supposed to find your representative. No, I'm still looking around actually.")
            player(ChatAnim.ASKING, "You said he's being held captive in Rellekka?")
            npc(ChatAnim.NEUTRAL, "It seems the most likely explanation for Svidi's absence, but I cannot say for certain.")
            goto("menu")

        label("rel_coward")
            npc(ChatAnim.ASKING, "Yes? Did you free Svidi from them?")
            player(ChatAnim.NEUTRAL, "He's not being held captive, I found him wandering in the forest between the mountains and the village.")
            npc(ChatAnim.ASKING, "What's taking him so long to get there then?")
            player(ChatAnim.NEUTRAL, "He says that he doesn't want to go into Rellekka without a guarantee of safety.")
            npc(ChatAnim.ANGRY, "What? I did not know he was such a coward! I should have sent a warrior instead.")
            npc(ChatAnim.ANNOYED, "He'd better not come back before speaking to the chieftain of Rellekka.")
            goto("menu")

        label("rel_rock")
            player(ChatAnim.NEUTRAL, "Chieftain Brundt says that he won't meet with Svidi unless you give him back some rock or other.")
            npc(ChatAnim.ASKING, "What, do you mean our ancient rock that our fathers took with them when they left the ignorants of Rellekka?")
            player(ChatAnim.NEUTRAL, "Yes, that's the one.")
            npc(ChatAnim.ANGRY, "Out of the question. That rock belongs to us. It symbolises what we stand for. What would Brundt want with it anyway?")
            player(ChatAnim.ASKING, "So I can't persuade you to part with the rock?")
            npc(ChatAnim.ANGRY, "Did you not hear me the first time, outerlander? It belongs to us, we will not part with it.")
            goto("menu")

        label("rel_done")
            player(ChatAnim.HAPPY, "I did it, I persuaded Brundt to speak to your representative!")
            npc(ChatAnim.ASKING, "Indeed, outerlander, and how did you accomplish that without giving him our rock?")
            player(ChatAnim.WORRIED, "Well, yeah, I need to talk to you about that...")
            npc(ChatAnim.NEUTRAL, "Worry not, you made a wise decision and your boldness is impressive.")
            npc(ChatAnim.NEUTRAL, "It does not matter, after all, how large the rock is, or what its shape is. And perhaps the two halves of the rock will have extra symbolism now, representing the two halves of the Fremennik culture.")
            exec { player, _ ->
                if (MountainDaughter.relations(player) < REL_GAVE_GUARANTEE) return@exec
                MountainDaughter.setVb(player, VB_RELATIONS_DONE, 1)
                loadLabel(player, "rel_thanks")
            }
            npc(ChatAnim.ASKING, "But first things first. Did Svidi go into Rellekka yet, to speak to Brundt on behalf of our tribe?")
            player(ChatAnim.WORRIED, "Oops, I completely forgot about that. I'd better hurry back to him.")
            goto("menu")

        label("rel_thanks")
            npc(ChatAnim.HAPPY, "I understand that Svidi's meeting with Brundt went quite well. I must thank you for your assistance, outerlander.")
            goto("menu")

        label("food")
            exec { player, _ ->
                loadLabel(player, when {
                    inInventory(player, WHITE_PEARL_SEED) -> "food_seed"
                    inInventory(player, WHITE_PEARL) -> "food_fruit"
                    MountainDaughter.food(player) >= FOOD_ASKED_HAMAL -> "food_bushes"
                    else -> "food_ask"
                })
            }

        label("food_ask")
            player(ChatAnim.ASKING, "From what I understand you're starting to run out?")
            npc(ChatAnim.SUSPICIOUS, "Where did you get that idea from, outerlander?")
            player(ChatAnim.NEUTRAL, "Er, I just happened to overhear it.")
            npc(ChatAnim.NEUTRAL, "There is some truth to it, yes. If it were not for my missing daughter, we would have moved on already, and finding food would be easier again for a while.")
            player(ChatAnim.ASKING, "Can I help you with finding a new supply of food?")
            exec { player, _ -> MountainDaughter.raise(player, VB_FOOD, FOOD_ASKED_HAMAL) }
            npc(ChatAnim.NEUTRAL, "I would be interested to see how you would manage that, outerlander. But if you insist on trying, go ahead.")
            goto("menu")

        label("food_bushes")
            player(ChatAnim.ASKING, "I'm looking for some bushes that carry White Pearl fruit. Do you know where I can find any?")
            npc(ChatAnim.ANNOYED, "Weren't you the one who was supposed to be looking for it for me?")
            player(ChatAnim.NEUTRAL, "Oh yes, good point.")
            goto("menu")

        label("food_fruit")
            player(ChatAnim.HAPPY, "Here, I have something that might interest you.")
            player(ChatAnim.HAPPY, "It's White Pearl fruit, which grows in even the hardiest circumstances. I found this growing on White Wolf Mountain.")
            npc(ChatAnim.ANNOYED, "And what use is one piece of fruit to us, outerlander? It won't feed our tribe for even a day.")
            player(ChatAnim.WORRIED, "Oops, I hadn't thought of that.")

        label("food_seed")
            player(ChatAnim.HAPPY, "I've found this seed that may be of interest to you.")
            npc(ChatAnim.ASKING, "Interesting, what is it?")
            player(ChatAnim.HAPPY, "It's the seed of the White Pearl fruit. It grows on White Wolf mountain, even in the snow.")
            player(ChatAnim.HAPPY, "With luck, you'll be able to grow it here as well.")
            exec { player, _ ->
                if (!removeItem(player, WHITE_PEARL_SEED)) { loadLabel(player, "never_mind"); return@exec }
                MountainDaughter.raise(player, VB_FOOD, FOOD_GAVE_SEED)
            }
            npc(ChatAnim.HAPPY, "This is a great gift, ${player?.let { nm(it) } ?: ""}, which I humbly accept.")
            goto("menu")

        label("dead")
            player(ChatAnim.SAD, "Hamal, I'm sorry, but your daughter is dead.")
            npc(ChatAnim.ANGRY, "I told you before not to say such things.")
            npc(ChatAnim.ANGRY, "What proof of it do you have anyway?")
            player(ChatAnim.WORRIED, "Ehm, none really...")
            npc(ChatAnim.ANNOYED, "Then do not say it again. I appreciate what you've done for us already, but don't try our patience.")

        // The Kendal
        label("bear")
            player(ChatAnim.ASKING, "Do you know there is a strange bear like thing in a cave near the pool?")
            npc(ChatAnim.NEUTRAL, "Yes, it is the Kendal.")
            player(ChatAnim.NEUTRAL, "Only the cave is hidden behind some trees, you see-")
            player(ChatAnim.AMAZED, "What, you mean you know that already?")
            npc(ChatAnim.NEUTRAL, "Of course. We planted the trees there ourselves many years ago.")
            npc(ChatAnim.NEUTRAL, "It is unwise to come too close to a god, so we made sure no one would go there anymore.")
            options(
                DialogueOption("but", "But he's not a god!", skipPlayer = true),
                DialogueOption("but", "But he killed your daughter!", skipPlayer = true),
                DialogueOption("but", "And why didn't you tell me your daughter's been missing for years?", skipPlayer = true)
            )

        label("but")
            player(ChatAnim.AMAZED, "But but but...")
            player(ChatAnim.ANGRY, "He's not a god! He's a man in a bearsuit! And he killed your daughter!")
            player(ChatAnim.ANGRY, "And why didn't you tell me she's been missing for more than ten years?")
            exec { player, _ -> MountainDaughter.setVb(player, VB_HEARD_BEAR, 1) }
            npc(ChatAnim.NEUTRAL, "Fourteen years, to be exact. And I didn't say otherwise, did I? As for the Kendal, what proof have you of these serious accusations?")
            exec { player, _ ->
                if (stage(player) < BEAR_KILLED) loadLabel(player, "proof")
                else if (inEquipment(player, BEARHEAD)) loadLabel(player, "killed_hat")
            }
            player(ChatAnim.HAPPY, "Well... I've only gone and killed him, haven't I?")
            goto("killed")

        label("killed_hat")
            player(ChatAnim.HAPPY, "Well... I've only gone and killed him, haven't I? Look, I'm even wearing his silly hat!")
            goto("killed")

        label("proof")
            player(ChatAnim.ANNOYED, "You want proof for everything, don't you? Why don't you just go and have a look?")
            npc(ChatAnim.NEUTRAL, "Like I said, it is not wise to approach a god so closely.")

        label("bear_help")
            player(ChatAnim.ASKING, "I need some help with killing this bear thing in the cave. Do you have any warriors to come with me?")
            npc(ChatAnim.NEUTRAL, "If you wish to confront the god it is your own affair, outerlander, but we will not be any part of it.")

        label("bear_killed")
            player(ChatAnim.HAPPY, "I killed the bearman! He really was just a man after all, like I said!")
            goto("killed")

        label("killed")
            npc(ChatAnim.AMAZED, "You have? Then we made an enormous mistake.")
            npc(ChatAnim.NEUTRAL, "As did he. Impersonating a god bears the highest penalty imaginable, but I did not think that kind of justice would be delivered by the hand of an outerlander.")
            player(ChatAnim.SAD, "I also found your daughter. The bearman killed her.")
            npc(ChatAnim.SAD, "So it is true then, after all? Let me see her body please.")
            exec { player, _ -> if (!inInventory(player, CORPSE)) loadLabel(player, "no_corpse") }
            player(ChatAnim.SAD, "Of course.")
            npc(ChatAnim.SAD, "Yes, I see it is her. So it is also true that you spoke to her spirit at the pool?")
            player(ChatAnim.NEUTRAL, "Yes, it's true.")
            npc(ChatAnim.NEUTRAL, "Then she must be buried there, on the island at the center of the pool... to bring peace to her spirit. This is a most unusual situation, but will you bury her, ${player?.let { nm(it) } ?: ""}?")
            options(
                DialogueOption("will", "I will."),
                DialogueOption("wont", "I won't.")
            )

        label("no_corpse")
            player(ChatAnim.NEUTRAL, "I didn't bring it with me, I'll go and look for it.")

        label("wont")
            player(ChatAnim.WORRIED, "I... ehm...")
            player(ChatAnim.WORRIED, "Errr...")
            player(ChatAnim.NEUTRAL, "I will.")
            goto("will")

        label("will")
            exec { player, _ ->
                MountainDaughter.setVb(player, VB_HEARD_BURIAL, 1)
                MountainDaughter.setStage(player, BURIAL)
            }
            npc(ChatAnim.NEUTRAL, "Then please listen closely. If she is given a proper burial, she is to be buried with some of her possessions. I see she's still wearing her dress, so you will need one more item.")
            npc(ChatAnim.NEUTRAL, "When she has been buried, you must build a cairn on top. It is our tradition to build these cairns in the shape of our longboats that we use when we need to cross the seas. You can use rocks for this purpose, about five or so should be enough.")
            npc(ChatAnim.NEUTRAL, "Only then are the burial rites complete.")
            player(ChatAnim.NEUTRAL, "So I need to bury her with one of her possessions, and build a cairn on top made out of rocks.")
            goto("possessions")

        label("possessions")
            player(ChatAnim.ASKING, "So where do I get another one of her possessions?")
            npc(ChatAnim.NEUTRAL, "Asleif had little possessions in life and none that have survived the years. I do not know where you might find such a thing, but perhaps Ragnar does, out by the pool.")

        label("burial")
            options(
                DialogueOption("possessions", "Where do I get one of your daughter's possessions?", skipPlayer = true),
                DialogueOption("how_bury", "How was I supposed to bury your daughter again?", "I forgot, how was I supposed to bury your daughter again?", ChatAnim.ASKING)
            )

        label("how_bury")
            npc(ChatAnim.NEUTRAL, "You must bury her with some of her possessions, like the dress she's wearing and one other item.")
            npc(ChatAnim.NEUTRAL, "Then, on top of the burial mound, you must build a cairn out of rocks, in the rough shape of a longboat. Five rocks should be enough for this purpose.")

        label("burial_necklace")
            player(ChatAnim.ASKING, "I forgot, how was I supposed to bury your daughter again?")
            npc(ChatAnim.NEUTRAL, "You must bury her with some of her possessions, like the dress she's wearing and the necklace you hold.")
            npc(ChatAnim.NEUTRAL, "Then, on top of the burial mound, you must build a cairn out of rocks, in the rough shape of a longboat. Five rocks should be enough for this purpose.")

        // After the quest
        // the first time after the quest he thanks you; after that he greets you (OSRS NPC transcript)
        label("after")
            exec { player, _ ->
                when {
                    getAttribute(player, THANKED, false) -> loadLabel(player, "after_again")
                    MountainDaughter.fremennik(player) -> loadLabel(player, "after_fremennik")
                    getQuestStage(player, Quests.THE_FREMENNIK_TRIALS) > 0 -> loadLabel(player, "after_trials")
                }
                setAttribute(player, THANKED, true)
            }
            npc(ChatAnim.HAPPY, "You are a most unusual outerlander. Perhaps you should seek to become an honourary Fremennik, in Rellekka.")
            goto("after_thanks")

        label("after_fremennik")
            npc(ChatAnim.HAPPY, "You are a most unusual outerlander. The council of Rellekka was wise to make you an honourary Fremennik.")
            goto("after_thanks")

        label("after_trials")
            npc(ChatAnim.HAPPY, "You are a most unusual outerlander. I'm sure that you will be able to complete your Fremennik trials some time.")
            goto("after_thanks")

        label("after_again")
            npc(ChatAnim.HAPPY, "Greetings once again, honourable ${player?.let { nm(it) } ?: ""}.")
            goto("after_move")

        label("after_thanks")
            npc(ChatAnim.HAPPY, "You have my thanks, in any case.")
            goto("after_move")

        label("after_move")
            player(ChatAnim.ASKING, "So what are you all going to do now? Are you finally going to move to another location?")
            npc(ChatAnim.NEUTRAL, "No, I've decided to set up a permanent camp here.")
            npc(ChatAnim.NEUTRAL, "There is no need to move now with our new supply of food. Also, there is a protective spirit looking after us now.")
            goto("after_menu")

        label("after_menu")
            options(
                DialogueOption("helmet", "Excuse me, have you seen my helmet?", optionIf = { p, _ -> !hasAnywhere(p, BEARHEAD) }),
                DialogueOption("off", "Well, I must be off again.", "That's all very interesting but I must be off again."),
                DialogueOption("happened", "What exactly happened to your daughter?", expression = ChatAnim.ASKING),
                DialogueOption("magic", "I thought you didn't believe in magic?", expression = ChatAnim.ASKING),
                DialogueOption("mad", "I think you're all mad.", "I think you're all mad. You, the guy in the bearsuit, Ragnar... you're all completely mad! I think the cold got to your brains!", ChatAnim.ANNOYED)
            )

        label("off")
            npc(ChatAnim.NEUTRAL, "Safe journey, outerlander.")

        label("happened")
            npc(ChatAnim.SAD, "I cannot exactly say. I believe some of her spirit must have fused with the pool she loved so much. She is no longer my daughter, but the daughter of the mountain.")
            npc(ChatAnim.NEUTRAL, "We will stay here, under her protection. With our new food supplies we will be able to stay here for many years more.")
            goto("after_menu")

        label("magic")
            npc(ChatAnim.NEUTRAL, "How little do you understand our ways. Of course we believe in magic, we merely believe it is not for the living to wield it.")
            npc(ChatAnim.NEUTRAL, "Many spirits are connected with the earth or the water. There is the Draugen, for instance, a malevolent spirit.")
            exec { player, _ -> if (!MountainDaughter.fremennik(player)) loadLabel(player, "magic_outerlander") }
            player(ChatAnim.NEUTRAL, "Oh yeah, I ran into him.")
            npc(ChatAnim.NEUTRAL, "Have you? We do not approve of the Fremennik hunt, the Draugen should be left alone, evil though it is.")
            npc(ChatAnim.ASKING, "And perhaps you have also come across the Fossegrimen?")
            player(ChatAnim.NEUTRAL, "Yes, I have.")
            goto("dottir")

        label("magic_outerlander")
            npc(ChatAnim.NEUTRAL, "Then there is an ancient water spirit that the Fremennik call the Fossegrimen.")
            goto("dottir")

        label("dottir")
            npc(ChatAnim.NEUTRAL, "Now that is a spirit that is quite different from the Draugen... she is, perhaps, not entirely dissimilar to the Mountain Dottir.")
            player(ChatAnim.ASKING, "The mountain what?")
            npc(ChatAnim.NEUTRAL, "You would call her mountain daughter. Asleif is no longer my daughter, she belongs to the mountains now.")
            goto("after_menu")

        label("mad")
            player(ChatAnim.ANNOYED, "I mean, your daughter was missing for 14 years and you still thought she was just missing! And you ignored and walled in the bearman because you thought he was a god!")
            player(ChatAnim.ASKING, "What were you people thinking?")
            npc(ChatAnim.NEUTRAL, "Yet you participated in what you call madness, outerlander. You are perhaps not so different from any of us.")
            goto("after_menu")

        label("helmet")
            npc(ChatAnim.ASKING, "And what helmet would that be?")
            player(ChatAnim.NEUTRAL, "The one from the bear man thing person... you know!")
            goto("helmet_found")

        label("helmet_found")
            npc(ChatAnim.NEUTRAL, "Oh, yes... as a matter of fact we did find such a helmet inside the cave.")
            npc(ChatAnim.NEUTRAL, "We had a look in there after you killed the abomination that used to live inside.")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "helmet_full") }
            npc(ChatAnim.NEUTRAL, "Here, take it. You should take proper care of this, trophies from your enemy are an important keepsake.")
            exec { player, _ -> if (!hasAnywhere(player, BEARHEAD)) addItem(player, BEARHEAD) }
            item(Item(BEARHEAD), "You take back your helmet of the bearman.")

        label("helmet_full")
            npc(ChatAnim.NEUTRAL, "When you can carry it, come back and I will give it to you.")
    }
}

class RagnarDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 -> "unwell"
                s == STARTED -> "asleif"
                s == HEARD_SPIRIT || s == LAST_REQUEST -> "spoke"
                s == BEAR_REVEALED -> "murderer"
                s == BEAR_KILLED -> "killed"
                s == BURIAL -> when {
                    vb(player, VB_GAVE_NECKLACE) == 0 -> "necklace"
                    vb(player, VB_BURIAL) >= 1 -> "cairn"
                    inInventory(player, NECKLACE) -> "done_yet"
                    else -> "lost"
                }
                else -> "after"
            })
        }

        label("unwell")
            player(ChatAnim.ASKING, "You don't look so well, is everything alright?")
            npc(ChatAnim.SAD, "No, outerlander. Now go away.")

        label("asleif")
            npc(ChatAnim.SAD, "So, you are the outerlander whom Hamal said would look for Asleif.")
            player(ChatAnim.ASKING, "Who?")
            npc(ChatAnim.ANGRY, "You don't even know her name!")
            npc(ChatAnim.SAD, "I am sorry outerlander, I have not spoken with your kind for a long time and I'm not feeling so well. You see, I was set to marry Asleif, the most beautiful woman ever to grace this world.")
            options(
                DialogueOption("idea", "Do you have any idea where she might be?", expression = ChatAnim.ASKING),
                DialogueOption("kind", "What do you mean, my kind?", skipPlayer = true)
            )

        label("idea")
            npc(ChatAnim.SAD, "She used to come here every day, you know, whenever our camp was set up in the vicinity. She would come to sing, her voice reflecting on the mountains and falling into the pool like sparkling silver. Sometimes I think I can hear her singing, but when I follow the sound around the pool I just end up here again.")
            player(ChatAnim.ASKING, "So... do you have any idea where she might be now?")
            npc(ChatAnim.SAD, "We were supposed to meet here, at the tree by the pool. I think if I wait long enough maybe she will show up again.")
            player(ChatAnim.ASKING, "But... you don't actually have any idea where she is right at the moment?")
            npc(ChatAnim.ANNOYED, "If I knew I wouldn't be standing here, would I?")

        label("kind")
            exec { player, _ -> if (MountainDaughter.fremennik(player)) loadLabel(player, "kind_fremennik") }
            player(ChatAnim.ASKING, "What do you mean, my kind?")
            npc(ChatAnim.ANNOYED, "You outerlanders with your fancy armour and your runestones and all your convenient little tools.")
            player(ChatAnim.NEUTRAL, "Oh, that kind...")

        label("kind_fremennik")
            player(ChatAnim.ASKING, "What do you mean, my kind? I'm a Fremennik you know.")
            npc(ChatAnim.ANNOYED, "Yet you still use magic, I assume, and have little actual knowledge of the earth and the rock that you stand on every day.")
            player(ChatAnim.NEUTRAL, "I suppose...")
            npc(ChatAnim.ANNOYED, "Then you are an ignorant, an insult to the gods... and an outerlander.")
            player(ChatAnim.ANNOYED, "Okay, okay, you made your point!")

        label("spoke")
            player(ChatAnim.HAPPY, "I spoke to Asleif!")
            npc(ChatAnim.AMAZED, "Really? You found her? Where is she, tell me!")
            player(ChatAnim.WORRIED, "Well... there's something you should know.")
            npc(ChatAnim.ASKING, "Yes?")
            player(ChatAnim.WORRIED, "Er, she's sort of... well...")
            player(ChatAnim.SAD, "She's sort of dead.")
            npc(ChatAnim.ANGRY, "What? Do not say such things! Tell me where you saw her!")
            player(ChatAnim.NEUTRAL, "I didn't actually see her, not as such. But I did talk to her, right there, on that island in the center of the pool.")
            npc(ChatAnim.FURIOUS, "That island is bare! There's no one there! Do not try to deceive me, outerlander, she is not dead and you did not talk to her!")
            player(ChatAnim.ANNOYED, "Fine, don't believe me then.")

        label("murderer")
            player(ChatAnim.NEUTRAL, "I found the man who murdered Asleif! He's in a cave just by the pool, walking around in a bearsuit!")
            goto("missing")

        label("killed")
            player(ChatAnim.HAPPY, "I found the man who murdered Asleif! He was in a cave just by the pool, but I killed him!")
            goto("missing")

        label("missing")
            npc(ChatAnim.ANGRY, "Do not say such things, outerlander! She is not dead, merely missing.")
            npc(ChatAnim.SAD, "She'll show up again... yes, yes, I'm sure of it.")
            player(ChatAnim.NEUTRAL, "But she's been missing for more than ten years!")
            npc(ChatAnim.SAD, "Yes, I know... well, that doesn't mean she can't still come back, right?")
            exec { player, _ -> if (stage(player) == BEAR_KILLED && inInventory(player, CORPSE)) loadLabel(player, "corpse") }
            player(ChatAnim.NEUTRAL, "Er, yeah, right... sure.")

        label("corpse")
            player(ChatAnim.NEUTRAL, "Look, here, I even have her corpse!")
            npc(ChatAnim.FURIOUS, "I do not want to see any of the corpses you're carrying around with you! Begone!")

        label("necklace")
            npc(ChatAnim.SAD, "I heard the news from Hamal, outerlander. Alas, I have known this had to be so for a long time, but Hamal just didn't want to listen.")
            player(ChatAnim.NEUTRAL, "Uh huh.")
            player(ChatAnim.NEUTRAL, "Well, Hamal asked me to bury her with some of her possessions. But he doesn't have any anymore.")
            player(ChatAnim.ASKING, "Do you have anything that may help?")
            npc(ChatAnim.THINKING, "I'm not altogether sure... I do have one thing that may be appropriate.")
            npc(ChatAnim.SAD, "I was going to give her a necklace, when we were supposed to meet here many years ago.")
            npc(ChatAnim.SAD, "I still have it, and since it was a gift for Asleif, technically it's hers.")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "necklace_full") }
            npc(ChatAnim.SAD, "Take it, outerlander, and bury it with her. It will be my parting gift.")
            exec { player, _ ->
                if (addItem(player, NECKLACE)) MountainDaughter.setVb(player, VB_GAVE_NECKLACE, 1)
            }
            options(
                DialogueOption("thanks", "Thank you. I will make sure she's given a proper burial now."),
                DialogueOption("waiting", "You've been waiting to give it to her all that time?", expression = ChatAnim.ASKING)
            )

        label("necklace_full")
            npc(ChatAnim.NEUTRAL, "Once you can carry it, outerlander, I will give it to you.")

        label("thanks")

        label("waiting")
            npc(ChatAnim.SAD, "Oh yes... she is my only love, you see, and will be so forever.")
            player(ChatAnim.ANNOYED, "But that's ridiculous! Don't you ever go out and have some fun? What is wrong with you people!")
            npc(ChatAnim.NEUTRAL, "I do not expect you to understand such things. But perhaps you will find your own love one day, and then you will remember these words.")
            exec { player, _ -> if (!isQuestComplete(player, Quests.THRONE_OF_MISCELLANIA)) loadLabel(player, "thanks") }
            player(ChatAnim.HAPPY, "I've already got a marriage lined up, thanks.")

        label("done_yet")
            npc(ChatAnim.ASKING, "Is it done yet, the burial?")
            player(ChatAnim.NEUTRAL, "No, but it won't be long now, don't worry.")

        label("cairn")
            npc(ChatAnim.ASKING, "Have you completed the burial yet?")
            player(ChatAnim.NEUTRAL, "No, but it won't be long now, I just need to build the cairn.")

        label("lost")
            player(ChatAnim.WORRIED, "Ahem... errr...")
            npc(ChatAnim.ASKING, "What is it?")
            player(ChatAnim.WORRIED, "I lost the necklace you gave me.")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "lost_full") }
            npc(ChatAnim.NEUTRAL, "How lucky, then, that I had a spare one for her in case I lost one of them myself.")
            exec { player, _ -> if (!hasAnywhere(player, NECKLACE)) addItem(player, NECKLACE) }
            npc(ChatAnim.ANNOYED, "Try not to lose it again now, outerlander.")

        label("lost_full")
            npc(ChatAnim.ANNOYED, "And you can't carry anything else either. You are too clumsy, outerlander.")

        label("after")
            npc(ChatAnim.NEUTRAL, "It is most unusual, outerlander, that you were able to help us in this manner. But you have my thanks.")
            npc(ChatAnim.SAD, "Please, now, leave me alone for awhile while I watch the rippling of the water.")
    }
}

class JokulDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val food = MountainDaughter.food(player)
            loadLabel(player, when {
                s == 0 -> "bother"
                s >= COMPLETE -> "after"
                food >= FOOD_GAVE_SEED -> "gift"
                food == FOOD_ASKED_JOKUL -> if (inInventory(player, WHITE_PEARL) || inInventory(player, WHITE_PEARL_SEED)) "found" else "again"
                food == FOOD_ASKED_HAMAL -> "goats"
                else -> "daughter"
            })
        }

        label("bother")
            npc(ChatAnim.ANNOYED, "Don't bother me.")

        label("daughter")
            player(ChatAnim.ASKING, "Do you have any idea where the chieftain's daughter is?")
            npc(ChatAnim.SAD, "That's what we would all like to know.")

        label("goats")
            player(ChatAnim.ASKING, "How goes the goat herding?")
            npc(ChatAnim.NEUTRAL, "It goes, outerlander...")
            npc(ChatAnim.SAD, "Times are hard here at the moment. We've been here for too long and there is not much food left, or places where I can take my goats.")
            player(ChatAnim.ASKING, "Well, I'm trying to find a new supply of food for your people. Any ideas on where to start?")
            npc(ChatAnim.LAUGH, "If only it were so easy!")
            npc(ChatAnim.THINKING, "That being said...")
            player(ChatAnim.ASKING, "Yes..?")
            npc(ChatAnim.NEUTRAL, "I have heard there is a certain kind of fruit... that will grow even here, in the mountains.")
            player(ChatAnim.ASKING, "What's the name of the fruit?")
            exec { player, _ -> MountainDaughter.raise(player, VB_FOOD, FOOD_ASKED_JOKUL) }
            npc(ChatAnim.NEUTRAL, "It is called White Pearl, named after its white appearance.")
            player(ChatAnim.ASKING, "Any ideas on where to find some?")
            npc(ChatAnim.NEUTRAL, "I do not know. I believe it grows mainly in the mountains, and it can grow in even the most difficult circumstances.")
            npc(ChatAnim.NEUTRAL, "We cannot move on until we find the chieftain's daughter, and we do not generally move far inland. But perhaps you can search for it.")
            player(ChatAnim.NEUTRAL, "I'll see what I can find.")

        label("again")
            player(ChatAnim.ASKING, "Where could I find that fruit again?")
            npc(ChatAnim.ASKING, "You mean the White Pearl?")
            npc(ChatAnim.NEUTRAL, "I do not know, outerlander, but you might want to try looking on mountains.")
            player(ChatAnim.ASKING, "What about this one?")
            npc(ChatAnim.NEUTRAL, "No, if it grew on here I would have known.")

        label("found")
            player(ChatAnim.HAPPY, "Look, I found the White Pearl fruit!")
            npc(ChatAnim.NEUTRAL, "You seem to be quite resourceful, outerlander. Go and show it to the chieftain.")

        label("gift")
            npc(ChatAnim.HAPPY, "I must thank you for your generous gift, outerlander.")
            player(ChatAnim.ASKING, "Gift?")
            npc(ChatAnim.HAPPY, "Yes, the seed of the White Pearl. It grows remarkably well.")
            player(ChatAnim.NEUTRAL, "Ah... well, glad to be of help.")

        label("after")
            npc(ChatAnim.NEUTRAL, "You are unusually helpful for an outerlander, ${player?.let { nm(it) } ?: ""}.")
            player(ChatAnim.NEUTRAL, "Ehm, thanks... I guess.")
    }
}

class SvidiDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s >= COMPLETE -> "after"
                s != HEARD_SPIRIT && s < LAST_REQUEST -> "before"
                else -> when (MountainDaughter.relations(player)) {
                    0 -> "before"
                    REL_ASKED_HAMAL -> "found"
                    REL_FOUND_SVIDI -> "waiting"
                    REL_ASKED_BRUNDT -> "rock"
                    REL_MINED_ROCK -> "split"
                    REL_GOT_GUARANTEE -> "guarantee"
                    else -> "not_yet"
                }
            })
        }

        label("before")
            player(ChatAnim.ASKING, "Hello. Where are you going?")
            npc(ChatAnim.ANGRY, "None of your business! Leave me alone!")
            player(ChatAnim.NEUTRAL, "It just seemed as if you were walking in circles.")
            npc(ChatAnim.ANGRY, "No I'm not! Now leave me alone!")
            player(ChatAnim.NEUTRAL, "Okay, okay.")

        label("found")
            player(ChatAnim.ASKING, "Are you, by any chance, Svidi? Sent by Hamal to talk to Brundt and the council of Rellekka?")
            npc(ChatAnim.SUSPICIOUS, "Maybe... who is asking? You're an outerlander, aren't you?")
            player(ChatAnim.NEUTRAL, "Yes, but Hamal asked me to rescue you from a Rellekka prison. What are you doing here?")
            npc(ChatAnim.WORRIED, "I haven't actually been in Rellekka yet...")
            player(ChatAnim.ASKING, "Why, can't you find the way?")
            npc(ChatAnim.WORRIED, "Well, I'm not actually sure if I should go in there, you see.")
            player(ChatAnim.ASKING, "Why not?")
            npc(ChatAnim.AFRAID, "I've always been told that the people of Rellekka are ignorants, almost as bad as other outerlanders. I think they might kill me if I go there.")
            player(ChatAnim.NEUTRAL, "Nonsense. I'm an outerlander and I haven't killed you either!")
            npc(ChatAnim.WORRIED, "Yes, but you're on your own, they have a whole village.")
            npc(ChatAnim.WORRIED, "So I don't want to go in there, but I don't want to go back to the camp and tell Hamal that I didn't dare to go to Rellekka either.")
            options(
                DialogueOption("warrior", "Aren't you supposed to be a ferocious warrior?", expression = ChatAnim.ASKING),
                DialogueOption("persuade", "Can't I persuade you to go in there somehow?", expression = ChatAnim.ASKING)
            )

        label("warrior")
            npc(ChatAnim.NEUTRAL, "Not all of us are warriors.")
            npc(ChatAnim.NEUTRAL, "Some of us are schooled in the fine art of diplomacy.")

        label("persuade")
            npc(ChatAnim.WORRIED, "I won't go in there unless I know it's safe.")
            player(ChatAnim.ASKING, "Do you want me to go with you as your bodyguard?")
            npc(ChatAnim.AMAZED, "You? But you're an outerlander! You'd probably lead me to a cave to kill me yourself!")
            player(ChatAnim.ASKING, "What if I get you some kind of guarantee of safe passage from the village? Will that do?")
            npc(ChatAnim.THINKING, "Hmmmm...")
            exec { player, _ -> MountainDaughter.raise(player, VB_RELATIONS, REL_FOUND_SVIDI) }
            npc(ChatAnim.NEUTRAL, "Yes, that will do.")

        label("waiting")
            player(ChatAnim.ASKING, "Weren't you on your way to Rellekka?")
            npc(ChatAnim.ASKING, "Weren't you on your way to get me a guarantee of safe passage into Rellekka?")
            player(ChatAnim.WORRIED, "Oh yes, I almost forgot.")

        label("rock")
            player(ChatAnim.ASKING, "Weren't you on your way to Rellekka?")
            npc(ChatAnim.ASKING, "Weren't you on your way to get me a guarantee of safe passage into Rellekka?")
            player(ChatAnim.NEUTRAL, "Brundt doesn't want to talk to any representative until your tribe gives back some rock or other.")
            npc(ChatAnim.NEUTRAL, "In that case I'm staying right here. I don't have the authority to trade away our rock.")
            npc(ChatAnim.ANNOYED, "Besides, it's ours and he can't have it.")

        label("split")
            player(ChatAnim.ASKING, "Weren't you on your way to Rellekka?")
            npc(ChatAnim.ASKING, "Weren't you on your way to get me a guarantee of safe passage into Rellekka?")
            player(ChatAnim.NEUTRAL, "Well, I split this rock in your camp in two, you see, and I'm going to give half of it to Brundt so he will speak to you.")
            npc(ChatAnim.AMAZED, "What, you broke our stone in two?")
            npc(ChatAnim.SUSPICIOUS, "You'd better have the permission of Hamal to do this, outerlander.")
            player(ChatAnim.WORRIED, "Uhm... of course I do.")

        label("guarantee")
            player(ChatAnim.HAPPY, "Brundt gave me the guarantee of safe passage to give to you!")
            npc(ChatAnim.SUSPICIOUS, "Let me see that, I want to be sure it's authentic.")
            exec { player, _ -> if (!inInventory(player, SAFETY_GUARANTEE)) loadLabel(player, "guarantee_lost") }
            player(ChatAnim.HAPPY, "Here you go.")
            exec { player, _ ->
                if (removeItem(player, SAFETY_GUARANTEE)) MountainDaughter.raise(player, VB_RELATIONS, REL_GAVE_GUARANTEE)
                else loadLabel(player, "guarantee_lost")
            }
            npc(ChatAnim.THINKING, "Hmmm...")
            npc(ChatAnim.NEUTRAL, "Okay, this looks valid enough. I'll go and talk to Brundt.")
            player(ChatAnim.HAPPY, "Great!")

        label("guarantee_lost")
            player(ChatAnim.WORRIED, "Oh, I seem to have lost it somewhere.")
            npc(ChatAnim.ANNOYED, "That doesn't help me much, does it?")

        label("not_yet")
            player(ChatAnim.ASKING, "Why aren't you in Rellekka yet?")
            npc(ChatAnim.NEUTRAL, "I'll go in there, don't worry. I'm just waiting for the right moment.")
            npc(ChatAnim.NEUTRAL, "You can go back to Hamal to tell him I'm on my way.")

        label("after")
            player(ChatAnim.ASKING, "Why are you still wandering around here?")
            npc(ChatAnim.NEUTRAL, "I'm now the official liaison between Rellekka and our camp. It involves a fair bit of walking around, you know.")
            player(ChatAnim.NEUTRAL, "I can imagine.")
    }
}

/**
 * Brundt's "Ask about the Mountain Camp." for this quest, put ahead of his own dialogue (ChieftanBrundt opens it, see
 * [wanted]); "Talk about something else." goes back to his own.
 */
class BrundtMountainDialogue : DialogueLabeller() {
    companion object {
        const val SKIP = "mdaughter:brundt-skip"

        /** Whether Brundt has this quest to talk about: from Hamal's mention of Svidi on, and after the quest. */
        fun wanted(player: Player): Boolean {
            if (getAttribute(player, SKIP, false)) { removeAttribute(player, SKIP); return false }
            val s = stage(player)
            return s >= COMPLETE || (s in HEARD_SPIRIT until COMPLETE && MountainDaughter.relations(player) >= REL_ASKED_HAMAL)
        }
    }

    override fun addConversation() {
        options(
            DialogueOption("camp", "Ask about the mountain camp.", skipPlayer = true),
            DialogueOption("else", "Ask about anything else.", skipPlayer = true),
            title = "Choose an option:"
        )

        label("else")
            exec { player, _ -> setAttribute(player, SKIP, true) }
            open(player!!, 1294, npc!!)

        label("camp")
            exec { player, _ ->
                val rel = MountainDaughter.relations(player)
                loadLabel(player, when {
                    stage(player) >= COMPLETE -> "after"
                    rel == REL_ASKED_HAMAL -> "not_seen"
                    rel == REL_FOUND_SVIDI -> "sent"
                    (rel == REL_ASKED_BRUNDT || rel == REL_MINED_ROCK) && inInventory(player, HALF_ROCK) -> "rock"
                    rel == REL_ASKED_BRUNDT || rel == REL_MINED_ROCK -> "why_not"
                    rel == REL_GOT_GUARANTEE -> "met_yet"
                    else -> "waiting"
                })
            }

        label("not_seen")
            player(ChatAnim.ASKING, "Have you spoken to the representative from the mountain camp yet?")
            npc(ChatAnim.NEUTRAL, "We have not seen one of their people in a great many years, certainly not recently.")
            player(ChatAnim.ASKING, "Their chieftain thinks you're holding him captive, is that true?")
            npc(ChatAnim.ANNOYED, "Certainly not, outerlander. Now let us be silent on this subject.")

        label("sent")
            player(ChatAnim.NEUTRAL, "The chieftain from the mountain camp has sent a representative to Rellekka!")
            exec { player, _ -> if (MountainDaughter.fremennik(player)) loadLabel(player, "sent_fremennik") }
            npc(ChatAnim.NEUTRAL, "Very unusual, outerlander, but we have not seen him yet.")
            goto("dare")

        label("sent_fremennik")
            npc(ChatAnim.NEUTRAL, "That is intriguing news, ${player?.let { nm(it) } ?: ""}, but we have not seen him yet.")
            goto("dare")

        label("dare")
            player(ChatAnim.NEUTRAL, "Well, that's the problem, he doesn't dare to come into Rellekka. He's afraid he's going to get hurt.")
            npc(ChatAnim.AMAZED, "What? He's not much of a warrior, is he?")
            player(ChatAnim.NEUTRAL, "That's what I thought. He says he wants a guarantee of safety.")
            npc(ChatAnim.NEUTRAL, "I will meet with this man on one condition, outerlander.")
            npc(ChatAnim.NEUTRAL, "When their group split off from Rellekka, they stole one of the ancient relics of the Fremennik. Our ancient rock.")
            player(ChatAnim.ASKING, "Ancient rock? What did it do?")
            exec { player, _ -> MountainDaughter.raise(player, VB_RELATIONS, REL_ASKED_BRUNDT) }
            npc(ChatAnim.ASKING, "Do?")
            goto("did_it")

        label("did_it")
            options(
                DialogueOption("powers", "Did it contain vast magical powers?", expression = ChatAnim.ASKING),
                DialogueOption("powers", "Did it give the owner unimaginable strength?", expression = ChatAnim.ASKING),
                DialogueOption("powers", "Was it the eternal prison of an immortal demon?", expression = ChatAnim.ASKING),
                DialogueOption("pretty", "Did it look pretty?", expression = ChatAnim.ASKING)
            )

        label("pretty")
            npc(ChatAnim.THINKING, "Hmm, not especially I think...")
            goto("did_it")

        label("powers")
            exec { player, _ -> if (MountainDaughter.fremennik(player)) loadLabel(player, "powers_fremennik") }
            npc(ChatAnim.NEUTRAL, "No, no, no. Little do you understand our ways, outerlander.")
            goto("just_a_rock")

        label("powers_fremennik")
            npc(ChatAnim.LAUGH, "Amusing, ${player?.let { nm(it) } ?: ""}, but as a Fremennik yourself you know better than that.")
            goto("just_a_rock")

        label("just_a_rock")
            npc(ChatAnim.NEUTRAL, "The rock was just that, a rock. It had no special properties and was in essence no different from any other rock.")
            player(ChatAnim.ASKING, "So what did it mean?")
            npc(ChatAnim.NEUTRAL, "It symbolised our refusal to use the runestones for ourselves, instead relying on our own abilities.")
            npc(ChatAnim.NEUTRAL, "The people you speak of took the stone with them when they left for the mountains. They claimed their way of living was more pure and closer to nature.")
            player(ChatAnim.ASKING, "And is that true?")
            npc(ChatAnim.LAUGH, "Maybe, but where's the harm in a bit of feasting from time to time?")
            npc(ChatAnim.NEUTRAL, "In any case, before the council and I meet with anyone from their camp, they will have to give our rock back.")

        label("why_not")
            player(ChatAnim.ASKING, "Why won't you meet with the representative of the mountain camp?")
            npc(ChatAnim.NEUTRAL, "Like I said, we don't want anything to do with them until they give back our ancient rock.")

        label("rock")
            player(ChatAnim.HAPPY, "I've brought you back your rock!")
            npc(ChatAnim.AMAZED, "Really? Let me see!")
            exec { player, _ -> if (!removeItem(player, HALF_ROCK)) loadLabel(player, "why_not") }
            npc(ChatAnim.THINKING, "This rock seems a lot smaller than our bard made it out to be.")
            player(ChatAnim.NEUTRAL, "Well, it's not the whole rock, it's part of the rock...")
            player(ChatAnim.NEUTRAL, "I split it in two.")
            exec { player, _ ->
                MountainDaughter.raise(player, VB_RELATIONS, REL_GOT_GUARANTEE)
                if (MountainDaughter.fremennik(player)) loadLabel(player, "rock_fremennik")
            }
            npc(ChatAnim.HAPPY, "You are unusually insightful for an outerlander!")
            npc(ChatAnim.HAPPY, "Yes, we are satisfied with sharing the rock. I'll meet with this representative and will inform the council to join us here in the longhall.")
            goto("guarantee")

        label("rock_fremennik")
            npc(ChatAnim.HAPPY, "You truly have the Fremennik spirit in you, ${player?.let { nm(it) } ?: ""}!")
            npc(ChatAnim.HAPPY, "Yes, we are satisfied with sharing the rock. I'll meet with this representative and will inform the council to join us here in the longhall.")
            npc(ChatAnim.NEUTRAL, "Although I see that Manni is already here.")
            goto("guarantee")

        label("guarantee")
            player(ChatAnim.ASKING, "Can I have that guarantee of safe passage, then, to give to the representative?")
            exec { player, _ ->
                addItemOrDrop(player, SAFETY_GUARANTEE)
                MountainDaughter.setVb(player, VB_BRUNDT_DONE, 1)
            }
            npc(ChatAnim.NEUTRAL, "Oh yes, here it is.")

        label("met_yet")
            player(ChatAnim.ASKING, "Did you meet with the representative from the mountain camp yet?")
            npc(ChatAnim.ASKING, "No, we haven't seen him. Did you give him that safe passage guarantee yet?")
            exec { player, _ -> if (!hasAnywhere(player, SAFETY_GUARANTEE)) loadLabel(player, "lost") }
            player(ChatAnim.NEUTRAL, "No, I still need to give him that.")

        label("lost")
            player(ChatAnim.WORRIED, "I'm afraid to say that I lost it.")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "lost_full") }
            npc(ChatAnim.ANNOYED, "Okay, here's another, try not to lose it this time.")
            exec { player, _ -> if (!hasAnywhere(player, SAFETY_GUARANTEE)) addItem(player, SAFETY_GUARANTEE) }

        label("lost_full")
            npc(ChatAnim.NEUTRAL, "When you can carry it again, come back and I'll give you another.")

        label("waiting")
            player(ChatAnim.ASKING, "Did you meet with the representative from the mountain camp yet?")
            npc(ChatAnim.NEUTRAL, "No, we're still waiting for him, but I'm sure he'll be here in due time.")
            npc(ChatAnim.NEUTRAL, "Perhaps you should go back to their chieftain to tell him about the meeting.")
            player(ChatAnim.NEUTRAL, "Good idea.")

        label("after")
            player(ChatAnim.ASKING, "So, how'd the meeting go?")
            npc(ChatAnim.HAPPY, "It went surprisingly well. We now freely recognise each other's presence. You did extraordinarily well, ${player?.let { if (MountainDaughter.fremennik(it)) nm(it) else "outerlander" } ?: ""}!")
    }
}

/** The guard at the rockslide (1805). */
class RockslideGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s >= COMPLETE -> "after"
                s > 0 -> "during"
                MountainDaughterListeners.inCamp(player) -> "how"
                else -> "stay"
            })
        }

        label("how")
            npc(ChatAnim.SUSPICIOUS, "Hey, how did you get here?")

        label("stay")
            npc(ChatAnim.ANNOYED, "You stay right there, outerlander.")
            exec { player, _ -> if (MountainDaughter.fremennik(player)) loadLabel(player, "stay_fremennik") }
            player(ChatAnim.ASKING, "Why, what's beyond here?")
            npc(ChatAnim.ANNOYED, "Our camp, outerlander, and we don't want any trouble there.")

        label("stay_fremennik")
            player(ChatAnim.NEUTRAL, "Don't worry, I'm not an outerlander, I am ${player?.let { nm(it) } ?: ""}, a Fremennik!")
            npc(ChatAnim.ANGRY, "I said stay there, outerlander! You are not welcome in our camp.")

        label("during")
            player(ChatAnim.ASKING, "Can you come and help me? The chieftain's daughter-")
            npc(ChatAnim.ANNOYED, "No, outerlander, I'm guarding this mountain pass from trolls and inquisitive people like you.")
            player(ChatAnim.NEUTRAL, "Doesn't look like you were very successful in the last regard.")
            npc(ChatAnim.ANGRY, "If the chieftain would let me, I would correct that oversight.")

        label("after")
            npc(ChatAnim.NEUTRAL, "You may pass freely.")
            player(ChatAnim.NEUTRAL, "Thanks... and try to lighten up a bit, alright?")
            npc(ChatAnim.ANNOYED, "Don't press your luck, outerlander.")
    }
}

/** The guard by the ancient rock's tent (1806). */
class RockGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (stage(player) > 0) loadLabel(player, "welcome") }
        npc(ChatAnim.ANNOYED, "There is nothing for you here, outerlander.")

        label("welcome")
            npc(ChatAnim.NEUTRAL, "Feel free to come in and see the highlight of our culture, outerlander.")
    }
}

/** Leaving the ancient rock's tent with half a rock. */
class RockGuardExitDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.SUSPICIOUS, "What do you have there, outerlander? It's not our rock, is it?")
        player(ChatAnim.WORRIED, "No, of course not! See? It's a completely different rock, it's much smaller.")
        exec { player, _ -> MountainDaughterListeners.leaveRockTent(player) }
        npc(ChatAnim.NEUTRAL, "Alright, you be on your way then.")
    }
}

/** The rockslide's guard as you climb (1805): the line before the climb, then the climb. */
class RockslideClimbDialogue(private val entering: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s >= COMPLETE -> "free"
                entering && s == 0 -> "stay"
                entering -> "let_pass"
                else -> "go"
            })
        }

        label("stay")
            npc(ChatAnim.ANNOYED, "You stay right there, outerlander.")
            exec { player, _ -> if (MountainDaughter.fremennik(player)) loadLabel(player, "stay_fremennik") }
            player(ChatAnim.ASKING, "Why, what's beyond here?")
            npc(ChatAnim.ANNOYED, "Our camp, outerlander, and we don't want any trouble there.")

        label("stay_fremennik")
            player(ChatAnim.NEUTRAL, "Don't worry, I'm not an outerlander, I am ${player?.let { nm(it) } ?: ""}, a Fremennik!")
            npc(ChatAnim.ANGRY, "I said stay there, outerlander! You are not welcome in our camp.")

        // the climb starts with the guard's first line, so nobody has to click through him to get over
        label("let_pass")
            exec { player, _ -> MountainDaughterListeners.climbRockslide(player) }
            npc(ChatAnim.ANNOYED, "I suppose I might as well let you pass now, since I can't seem to stop you anyway.")
            npc(ChatAnim.SUSPICIOUS, "Just remember that I'm watching you.")

        label("go")
            exec { player, _ -> MountainDaughterListeners.climbRockslide(player) }
            npc(ChatAnim.ANNOYED, "Go, outerlander, and do not hurry back.")

        label("free")
            exec { player, _ -> MountainDaughterListeners.climbRockslide(player) }
            npc(ChatAnim.NEUTRAL, "You may pass freely, outerlander.")
    }
}

/**
 * The five camp dwellers (1814 to 1818). The transcripts tell them apart by look; which id is which look is this
 * world's reading of their chat heads (1818, the level 25 one, is the hooded woman the OSRS transcript names).
 */
class CampDwellerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val s = stage(player)
            val who = when (npc.id) { 1818 -> 1; 1817 -> 2; 1815 -> 3; 1816 -> 4; else -> 5 }
            loadLabel(player, when {
                s >= COMPLETE -> "after$who"
                s >= HEARD_SPIRIT -> "help"
                s == STARTED -> "during$who"
                else -> if (who == 1 && core.tools.RandomFunction.RANDOM.nextBoolean()) "before1b" else "before$who" // academy: the seeded generator
            })
        }

        label("before1")
            player(ChatAnim.ASKING, "Can you help me at all?")
            npc(ChatAnim.WORRIED, "I'm not allowed to!")
            player(ChatAnim.ASKING, "Why not?")
            npc(ChatAnim.NEUTRAL, "Talk to our chieftain! He's in that big tent over there!")

        label("before1b")
            player(ChatAnim.NEUTRAL, "Take me to your leader!")
            npc(ChatAnim.NEUTRAL, "You can go there yourself! He's in the big tent over there!")
            player(ChatAnim.ASKING, "Why not?")
            npc(ChatAnim.NEUTRAL, "Talk to our chieftain! He's in that big tent over there!")

        label("before2")
            player(ChatAnim.ASKING, "What is this place?")
            npc(ChatAnim.ANNOYED, "Go to someone else to cure you from your ignorance, outerlander.")

        label("before3", "during3")
            npc(ChatAnim.ANNOYED, "Stay away from me, outerlander.")

        label("before4", "during4")
            player(ChatAnim.NEUTRAL, "Hello, I'm-")
            npc(ChatAnim.ANNOYED, "No.")
            player(ChatAnim.ASKING, "What?")
            npc(ChatAnim.ANNOYED, "No.")
            player(ChatAnim.NEUTRAL, "But I-")
            npc(ChatAnim.ANNOYED, "No.")
            player(ChatAnim.NEUTRAL, "Isn't there-")
            npc(ChatAnim.ANNOYED, "No.")
            player(ChatAnim.ANNOYED, "Never mind.")

        label("before5")
            player(ChatAnim.ASKING, "Hello?")
            line("The camp dweller ignores you.")

        label("during1")
            player(ChatAnim.ASKING, "Do you have any idea where the chieftain's daughter is?")
            npc(ChatAnim.NEUTRAL, "Oh no, I wouldn't know that... I've never even seen her!")
            player(ChatAnim.ASKING, "Never seen her?")
            npc(ChatAnim.NEUTRAL, "Never!")
            player(ChatAnim.NEUTRAL, "If you don't mind me saying so, you're quite a peculiar person.")
            npc(ChatAnim.HAPPY, "I know!")

        label("during2")
            player(ChatAnim.NEUTRAL, "Hello! I'm trying to help your chieftain here.")
            npc(ChatAnim.ANNOYED, "We don't need any help.")

        label("during5")
            player(ChatAnim.ASKING, "Hello there! Can you help me?")
            line("The camp dweller shakes his head.")

        label("help")
            player(ChatAnim.NEUTRAL, "I think I need some help.")
            npc(ChatAnim.ASKING, "I thought you were here to help us?")
            player(ChatAnim.NEUTRAL, "Well, yes...")
            npc(ChatAnim.NEUTRAL, "Run along then!")

        label("after1")
            npc(ChatAnim.HAPPY, "I've heard about all the things you did for us!")
            player(ChatAnim.HAPPY, "I was happy to help.")
            npc(ChatAnim.HAPPY, "And I'm happy that you helped us! Maybe now this place can be a bit more cheerful again!")

        label("after2")
            player(ChatAnim.HAPPY, "Nice place you have here!")
            npc(ChatAnim.NEUTRAL, "It is indeed.")

        label("after3")
            npc(ChatAnim.NEUTRAL, "I'd rather be left alone, outerlander.")

        label("after4")
            player(ChatAnim.HAPPY, "Nice day, isn't it?")
            npc(ChatAnim.NEUTRAL, "Yes.")

        label("after5")
            player(ChatAnim.HAPPY, "Hello!")
            npc(ChatAnim.NEUTRAL, "Hello.")
    }
}

/** The Kendal (1811, showing 1812 until he fights). */
class KendalDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (stage(player) >= BEAR_REVEALED) loadLabel(player, "pretending") }
        player(ChatAnim.NEUTRAL, "Errr... hello?")
        npc(ChatAnim.ANGRY, "Who dares to disturb my slumber?")
        options(
            DialogueOption("special", "It's just me, no one special.", "It's just me, ${player?.let { nm(it) } ?: ""}, no one special."),
            DialogueOption("legends", "It's me, of whom many legends are sung.", "It's ${player?.let { nm(it) } ?: ""}, of whom many legends are sung."),
            DialogueOption("slumber", "Slumber? You didn't seem to be sleeping.", expression = ChatAnim.ASKING)
        )

        label("legends")
            npc(ChatAnim.ANGRY, "You are brave, to come into my cave and say a thing like that!")

        label("slumber")
            npc(ChatAnim.FURIOUS, "Do not mock me, mortal!")

        label("special")
            npc(ChatAnim.ASKING, "Have you come, then, to pay your respects?")
            player(ChatAnim.ASKING, "How... exactly do I do that?")
            npc(ChatAnim.EVIL_LAUGH, "With your blood, mortal!")
            options(
                DialogueOption("go", "Time to go!", "Time to go, see you later!"),
                DialogueOption("sacrifice", "You mean a sacrifice?", "You mean a sacrifice? Are you some kind of god?", ChatAnim.ASKING)
            )

        label("go")
            npc(ChatAnim.ANGRY, "Go now, mortal, but I'll be watching you!")

        label("sacrifice")
            npc(ChatAnim.ANGRY, "I am the guardian of the mountain, the god of the northern lands. I move the earth and control the skies. I am the Kendal!")
            options(
                DialogueOption("advice", "I seek your advice, oh great one!", "I seek your advice, oh great one."),
                DialogueOption("fairground", "You look like you escaped from a fairground!", expression = ChatAnim.LAUGH),
                DialogueOption("bearsuit", "You look like a man in a bearsuit!", expression = ChatAnim.LAUGH)
            )

        label("advice")
            player(ChatAnim.NEUTRAL, "I seek the cowardly murderer of a young lady of a nearby clan of mountain people. Do you know where I can find this person?")
            npc(ChatAnim.ANGRY, "I am not here to answer questions of such trivial nature! Go now before doom befalls you, mortal!")

        label("fairground")
            npc(ChatAnim.ANGRY, "I would not say such things if I were you, mortal!")

        label("bearsuit")
            npc(ChatAnim.ASKING, "What did you say, mortal?")
            player(ChatAnim.LAUGH, "I said, you look like a man wearing a bearsuit!")
            npc(ChatAnim.AMAZED, "How did you figure that out? How did you know?")
            exec { player, _ ->
                MountainDaughter.setVb(player, VB_BEAR_DISCOVERY, 1)
                MountainDaughter.setVb(player, MountainDaughter.VB_BEAR_MAYATTACK, 1)
                MountainDaughter.setStage(player, BEAR_REVEALED)
            }
            player(ChatAnim.AMAZED, "I just said you looked like a man wearing a bearsuit, I didn't know you were!")
            goto("pretending")

        label("pretending")
            player(ChatAnim.ASKING, "So what are you doing here, pretending to be a god?")
            npc(ChatAnim.NEUTRAL, "Ah, the people that live in the mountains here, they are a superstitious lot. They fear few things, but magic and gods they're scared to death of.")
            npc(ChatAnim.NEUTRAL, "So I took on the guise of one of their legends. It's a good way of being left alone.")
            player(ChatAnim.ASKING, "And do you leave them alone as well?")
            npc(ChatAnim.NEUTRAL, "Ah, you're referring to the skeletons you see here? Yes, I did. Most of the time, at least. When there was no troll to be ambushed, and I had to eat...")
            player(ChatAnim.ASKING, "Did you kill a young lady, by the lake? Just recently?")
            npc(ChatAnim.NEUTRAL, "Recently? Oh no, the entrance you came through has been blocked off for a good many years now. I've only seen trolls and the occasional stray dwarf since then, until you came along.")
            npc(ChatAnim.NEUTRAL, "But yes, more than ten years ago, I did kill someone like that.")
            options(
                DialogueOption("not_her", "Oh, never mind then, that can't be right.", "Oh, never mind then, that can't be the person I'm looking for. I'll be off."),
                DialogueOption("see_corpse", "Can I see that corpse?", "Can I see that corpse? I'd like to make sure of something.", ChatAnim.ASKING)
            )

        label("not_her")

        label("see_corpse")
            npc(ChatAnim.SAD, "She is just over there, in the centre, with the dress. I did not eat her after I killed her, she was too beautiful for that.")
            npc(ChatAnim.SAD, "I felt sorry for killing her, but by then it was already too late.")
            player(ChatAnim.NEUTRAL, "Yes, she does match the description I was given, it is her after all!")
            options(
                DialogueOption("demand", "Hand the body over to me!", "I demand that you hand the body over to me! I must return them to her father!", ChatAnim.ANGRY),
                DialogueOption("humbly", "I humbly request to be given the remains.", "I humbly request to be given the remains, so I can return them to her father."),
                DialogueOption("mad", "I think you're completely mad!", "I think you're completely mad, walking around in your silly bearsuit, killing innocent people!", ChatAnim.ANGRY)
            )

        label("demand")
            npc(ChatAnim.FURIOUS, "You demand nothing! You may have uncovered my disguise, but my claws can still tear you apart at will!")
            npc(ChatAnim.FURIOUS, "I will not allow you to leave!")
            afterClose { player -> KendalFight.start(player) }

        label("humbly")
            npc(ChatAnim.NEUTRAL, "I cannot do that. If they knew I wasn't a god, and if her father knew I killed his daughter, the whole tribe would come in here at once and I'd be finished.")
            options(
                DialogueOption("kill", "I will kill you myself!", expression = ChatAnim.ANGRY),
                DialogueOption("leave", "Never mind then, I'd better leave", "Never mind then, I'd better leave.")
            )

        label("kill")
            npc(ChatAnim.EVIL_LAUGH, "Come and try!")
            afterClose { player -> KendalFight.start(player) }

        label("leave")
            npc(ChatAnim.ANGRY, "I'm afraid I can't allow you to leave either. You cannot tell anyone about me.")
            afterClose { player -> KendalFight.start(player) }

        label("mad")
            npc(ChatAnim.ANNOYED, "And how is that very much different from you, walking around in silly suits of armour, killing everything that moves?")
            player(ChatAnim.NEUTRAL, "Never mind.")
    }
}

/**
 * Asleif's voice in the shining pool, heard on the island at its centre: a voice, so its lines are plain boxes (the
 * transcripts' quoted text), with the player answering.
 */
class AsleifDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == STARTED -> "first"
                s == HEARD_SPIRIT -> if (MountainDaughter.peaceDone(player) && MountainDaughter.foodDone(player)) "last" else "forgot"
                s == LAST_REQUEST || s == BEAR_REVEALED -> "task"
                s == BEAR_KILLED -> "murderer"
                s == BURIAL -> if (vb(player, VB_BURIAL) == 0) "burial" else "silent"
                else -> "none"
            })
        }

        label("none")

        label("first")
            line("You can clearly hear the voice coming from the water now.")
            line("'${player?.let { nm(it) } ?: ""}... ${player?.let { nm(it) } ?: ""}!'")
            player(ChatAnim.WORRIED, "Er... yes, hello?")
            line("'Listen to me, ${player?.let { nm(it) } ?: ""}, listen to what I will say.'")
            options(
                DialogueOption("mad", "I think I'm going mad.", "I think I'm going mad, I'm starting to hear things.", ChatAnim.WORRIED),
                DialogueOption("who", "Hello! Who are you?", "Hello! Who are you? And where for that matter?", ChatAnim.ASKING)
            )

        label("mad")

        label("who")
            line("'I am all around you. I am the soft singing in the wind. I am the faint rippling of the water. I am the stone of the rocks around you.'")
            player(ChatAnim.NEUTRAL, "Well, I suppose that answered both questions then.")
            line("'I am the voice of Asleif, daughter of Hamal, son of Wulfgard.'")
            player(ChatAnim.AMAZED, "Wait, you're Asleif? I think I was looking for you! Where are you hiding?")
            line("'Asleif is no longer in your world, she dwells in the halls of her ancestors now.'")
            player(ChatAnim.ASKING, "But I thought you said you were Asleif?")
            line("'I am but the voice of her, an echo of the past, reflected on the water. A tiny part of her spirit.'")
            options(
                DialogueOption("lie_down", "I think I'd better have a lie down.", "I think I'd better have a lie down, I'm starting to get a little dizzy.", ChatAnim.WORRIED),
                DialogueOption("want", "So what exactly do you want from me?", expression = ChatAnim.ASKING)
            )

        label("lie_down")

        label("want")
            line("'I am greatly concerned for the people who were once my tribesmen. You must help me, ${player?.let { nm(it) } ?: ""}, for their current course will lead to their doom.'")
            player(ChatAnim.WORRIED, "Er, I don't think they like the idea of me helping them.")
            line("'Listen to me, and judge then if you think yourself capable or not.'")
            line("'My people have, as is their way, isolated themselves from the rest of the world. There is no one for them to turn to in times of need.'")
            line("'Our tribesmen are the children of the Fremennik of Rellekka. The parting was a bitter affair and the two groups never forgave each other.'")
            line("'I ask you, ${player?.let { nm(it) } ?: ""}, to help bring these two people closer together again.'")
            goto("peace")

        label("peace")
            options(
                DialogueOption("can_do", "That sounds like something I can do.", "All right, that sounds like something I can do."),
                DialogueOption("diplomat", "I'm not really a diplomat.", "I'm sorry, but I'm not really a diplomat. You'll have to find someone else."),
                DialogueOption("anthem", "Don't tell me, there's an anthem involved?", optionIf = { p, _ -> isQuestComplete(p, Quests.THRONE_OF_MISCELLANIA) })
            )

        label("diplomat", "farmer_sad")
            line("'I am sad to hear that, ${player?.let { nm(it) } ?: ""}, but you must do what you think is right.'")

        label("anthem")
            line("'Your words are not clear to me. But please, try to find a way to bring our people closer together again.'")
            goto("peace")

        label("can_do")
            line("'There is another thing, ${player?.let { nm(it) } ?: ""}, that I ask of you.'")
            player(ChatAnim.ASKING, "Yes?")
            line("'My father has not moved camp for far too long. There is very little food now for my people. You must find a new supply of food for them, for I fear the worst.'")
            options(
                DialogueOption("on_it", "I'll get right on it."),
                DialogueOption("farmer", "I'm not really a farmer.", "I'm sorry, but I'm not really a farmer. You'll have to find someone else.")
            )

        label("farmer")
            goto("farmer_sad")

        label("on_it")
            exec { player, _ -> MountainDaughter.setStage(player, HEARD_SPIRIT) }
            player(ChatAnim.NEUTRAL, "So let's see, peace with Rellekka, and a new supply of food.")
            line("'Thank you, ${player?.let { nm(it) } ?: ""}, and may the gods bless you on your journey.'")

        label("forgot")
            player(ChatAnim.ASKING, "Uh, hey, hello! Asleif spirit thing?")
            line("'Yes, ${player?.let { nm(it) } ?: ""}, what is it?'")
            player(ChatAnim.WORRIED, "I forgot what you wanted me to do.")
            exec { player, _ ->
                if (MountainDaughter.peaceDone(player)) loadLabel(player, "forgot_food")
                else if (MountainDaughter.foodDone(player)) loadLabel(player, "forgot_peace")
            }
            line("'I wish for my people and the Fremennik of Rellekka to come closer together. I also wish that my people find a new supply of food.'")
            player(ChatAnim.NEUTRAL, "Okay, got it.")

        label("forgot_food")
            line("'I wish that my people find a new supply of food.'")
            player(ChatAnim.NEUTRAL, "Okay, got it.")

        label("forgot_peace")
            line("'I wish for my people and the Fremennik of Rellekka to come closer together.'")
            player(ChatAnim.NEUTRAL, "Okay, got it.")

        label("last")
            player(ChatAnim.ASKING, "Hey, ehm... Asleif spirit thing? Hello?")
            line("'Yes, ${player?.let { nm(it) } ?: ""}?'")
            player(ChatAnim.HAPPY, "I did what you asked me to! I improved the relations between Rellekka and the mountain camp, and I found a new supply of food!")
            line("'Yes, ${player?.let { nm(it) } ?: ""}, I can sense that this is so.'")
            player(ChatAnim.HAPPY, "So do you have any other quests for me, perhaps with some bigger rewards?")
            exec { player, _ -> MountainDaughter.setStage(player, LAST_REQUEST) }
            line("'I do not fully understand what you speak of, but I do have one more task I would like you to do.'")
            line("'My father does not believe that I am dead. In his heart, he knows it to be true, but he cannot accept it.'")
            line("'You must convince him, ${player?.let { nm(it) } ?: ""}. Once you have convinced my father, everyone else in the camp will follow him. Then, perhaps, they can move on again.'")
            player(ChatAnim.ASKING, "How do I do that, exactly? I don't think I'll be able to get him down to this little island.")
            line("'I must leave that to you. All I know is that I was attacked by some creature or animal while I was sitting by the lake. It dragged me off and I remember nothing else.'")
            line("'Perhaps this will help you, I cannot provide further assistance.'")

        label("task")
            player(ChatAnim.ASKING, "What was the task you wanted me to do again?")
            line("'You must convince him that I am dead and that they need to move on. Convince my father, and the rest will follow.'")

        label("murderer")
            player(ChatAnim.HAPPY, "I found him! I found your murderer! It was some bear-like man who called himself the Kendal.")
            line("'The Kendal is an ancient spirit of our people, but he is benevolent. Are you sure of this?'")
            player(ChatAnim.NEUTRAL, "Well, it was actually a guy in a bearsuit. But he's dead now.")
            line("'Go then, to my father, and show him what you've learned.'")

        label("burial")
            player(ChatAnim.ASKING, "Uhm... Asleif? Hello?")
            line("'Yes, ${player?.let { nm(it) } ?: ""}?'")
            player(ChatAnim.NEUTRAL, "I convinced your father about your death. He asked me to give you a proper burial, here on this island.")
            line("'Then my father made a wise decision. Please proceed.'")
            player(ChatAnim.WORRIED, "Well, it's kind of awkward... can you maybe be silent while I bury you?")
            player(ChatAnim.ASKING, "Hello?")
            player(ChatAnim.NEUTRAL, "Oh, right. Well, I'd better get on with it then.")

        label("silent")
            player(ChatAnim.ASKING, "Uhm... Asleif? Hello?")
            player(ChatAnim.ASKING, "Hello? Are you there?")
            player(ChatAnim.NEUTRAL, "Burying her must have really helped! I should get on with building the cairn on top.")
    }
}
