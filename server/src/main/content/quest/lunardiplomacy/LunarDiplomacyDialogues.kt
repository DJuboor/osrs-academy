package content.quest.lunardiplomacy

import content.data.Quests
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ARRIVED
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_METEORA
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_RIMAE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ATTR_SELENE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.AT_COVE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.COMPLETE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.DEFEATED_ME
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.ENTER_DREAM
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.GET_CLOTHES
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.GOT_SEAL
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.MAKE_POTION
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.MAKE_STAFF
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.SET_SAIL
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.STARTED
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.SYMBOLS
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_BENTLEY_AGAIN
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_BURNS
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_CABIN_BOY
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_DAVEY
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_JACK
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_JACK_AGAIN
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_LEE
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_ONEIROMANCER
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_SHULTZ
import content.quest.lunardiplomacy.LunarDiplomacy.Companion.TALK_YAGA
import content.quest.lunardiplomacy.LunarDiplomacyListeners.Companion.carries
import content.quest.lunardiplomacy.LunarDiplomacyListeners.Companion.owns
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.item.Item

/*
 * Talk-to dialogues of Lunar Diplomacy. There is no 2004 script for a 2006 quest and the transcript could not be
 * fetched when this was built, so these lines are written for this world from the 2009 walkthrough and the quest
 * helper's steps: the content and the option texts a guide names are the quest's, the wording is not verbatim.
 */

/** Lokar Searunner on Rellekka's westernmost dock, until the player has sailed with him once. */
class LokarDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = LunarDiplomacy.stage(player)
            loadLabel(player, when {
                stage == 0 -> "intro"
                stage == STARTED && !hasSealOfPassage(player) -> "need_seal"
                hasSealOfPassage(player) -> "have_seal"
                else -> "lost_seal"
            })
        }

        label("intro")
            npc("Greetings, outerlander. Or should I say Fremennik? I hear the chieftain has given you a name.")
            options(
                DialogueOption("away", "You've been away from these parts a while?", expression = ChatAnim.ASKING),
                DialogueOption("boat", "Can you take me to Pirates' Cove?", optionIf = { player, _ -> hasRequirement(player, Quests.LUNAR_DIPLOMACY, false) }),
                DialogueOption("bye", "I must be going.")
            )

        label("bye")
            npc("Fair winds to you.")

        label("boat")
            exec { player, npc -> later(player) { player.dialogueInterpreter.open(npc.id, npc) } }

        label("away")
            npc("That I have. I left Rellekka long ago and took up with the pirates of the Lady Zay. I have seen more of the northern seas than any man here.")
            options(
                DialogueOption("why", "Why did you leave?", expression = ChatAnim.ASKING),
                DialogueOption("bye", "I must be going.")
            )

        label("why")
            npc("Because of the Moon Clan. You will have heard the tales: thieves of the gods' gifts, cast out by our fathers to their isle in the west.")
            npc("I have traded with them. They are not what the tales say, and this feud has gone on for longer than anyone can remember the reason for it.")
            npc("I want it ended, but no Fremennik here will listen to me, and the Moon Clan will not listen to a pirate. They might listen to someone the chieftain trusts.")
            npc("Would you go to Lunar Isle and speak for peace? I warn you, the Moon Clan like to look inside a visitor before they trust one.")
            exec { player, _ -> loadLabel(player, if (player.questRepository.getQuest(Quests.LUNAR_DIPLOMACY).hasRequirements(player)) "offer" else "not_ready") }

        label("not_ready")
            npc("But you are not ready for such a journey. Their isle is guarded by beasts and their trials are hard. Come back when you are stronger.")
            exec { player, _ -> sendMessage(player, "You do not meet the requirements to start Lunar Diplomacy. Check your quest journal.") }

        label("offer")
            options(
                DialogueOption("accept", "Why not, I've always wondered what the state of my innards are!", expression = ChatAnim.HAPPY),
                DialogueOption("bye", "No, that sounds dangerous.", "No, that sounds dangerous. I must be going.")
            )

        label("accept")
            exec { player, _ -> startQuest(player, Quests.LUNAR_DIPLOMACY) }
            npc("Ha! Good. First you will need a seal of passage. Without one the Moon Clan will throw any Fremennik straight off their isle.")
            npc("Only the chieftain can grant one. Speak to Brundt in the longhall, then come back to me and I will take you to my ship.")

        label("need_seal")
            npc("Have you spoken to Brundt? You need his seal of passage before I can take you anywhere.")
            player("Not yet.")

        label("lost_seal")
            npc("Where is your seal of passage? The Moon Clan will not speak to you without it. Ask Brundt for another.")

        label("have_seal")
            player("Brundt has given me a seal of passage.")
            npc("Then we can be off. The Lady Zay lies at Pirates' Cove; her captain will take you on to Lunar Isle. Ready?")
            options(
                DialogueOption("go", "Arrr! Yar! Let's be on our way, yar!", expression = ChatAnim.HAPPY),
                DialogueOption("bye", "Not just yet.")
            )

        label("go")
            npc(ChatAnim.THINKING, "...Pirates do not really talk like that, you know. Come along.")
            exec { player, _ ->
                LunarDiplomacy.setStage(player, GOT_SEAL)
                LunarDiplomacy.setStage(player, AT_COVE)
                LunarDiplomacyListeners.sail(player, Location_COVE, "Lokar rows you out to Pirates' Cove.")
            }
    }
}

private val Location_COVE = core.game.world.map.Location.create(2213, 3794, 0)

/** Runs once this dialogue has closed: for handing the player on to a shop or to the person's ordinary dialogue. */
private fun later(player: core.game.node.entity.player.Player, action: () -> Unit) {
    queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { _ ->
        action()
        return@queueScript stopExecuting(player)
    }
}

/** Captain Bentley at Pirates' Cove while the Lady Zay cannot leave it. */
class BentleyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = LunarDiplomacy.stage(player)
            loadLabel(player, when {
                !hasSealOfPassage(player) -> "no_seal"
                stage == AT_COVE -> "first"
                stage == TALK_JACK -> "ask_jack"
                stage == TALK_BENTLEY_AGAIN -> "navigator"
                stage == TALK_JACK_AGAIN -> "ask_jack"
                stage < SYMBOLS -> "ask_crew"
                stage == SYMBOLS -> "symbols"
                else -> "sail"
            })
        }

        label("no_seal")
            npc("No seal of passage, no voyage. The Moon Clan would sink us on sight. Go and see your chieftain.")

        label("first")
            npc("Ah, Lokar's diplomat. Welcome aboard the Lady Zay.")
            options(
                DialogueOption("sail_now", "Can we sail to Lunar Isle now?", expression = ChatAnim.ASKING),
                DialogueOption("later", "I'll look around first.")
            )

        label("later")
            npc("As you like. Mind the cannons.")

        label("sail_now")
            npc("Aye, the tide is with us. Cast off, lads!")
            exec { player, _ ->
                LunarDiplomacy.setStage(player, TALK_JACK)
                LunarDiplomacyListeners.sail(player, LunarDiplomacyListeners.COVE_DECK, "The ship sails in a wide circle and comes back to Pirates' Cove.")
            }

        label("ask_jack")
            player("O Captain, my captain! We are back where we started.")
            npc("I can see that! We sailed in a circle. This is the navigator's doing. Go below and ask 'Bird's-Eye' Jack what he is playing at.")

        label("navigator")
            player("Jack says there is nothing wrong with his navigation.")
            npc("Then why are we still looking at the same rocks?")
            options(
                DialogueOption("fault", "Perhaps it's the Navigator's fault?"),
                DialogueOption("later", "I don't know.")
            )

        label("fault")
            npc("That is what I said! Tell him to check his charts and his lodestone again, and properly this time.")
            exec { player, _ -> LunarDiplomacy.setStage(player, TALK_JACK_AGAIN) }

        label("ask_crew")
            npc("A jinx, on my ship! Someone aboard knows how it got here. Question the crew: the lookout, the cook, all of them, until one talks.")

        label("symbols")
            npc("Five jinxes, hidden where only that green light shows them? Then find them and rub them out, before the crew loses its nerve.")
            exec { player, _ -> sendMessage(player, "Jinxes still on the ship: ${LunarDiplomacy.symbolsLeft(player)}.") }

        label("sail")
            player("All five jinxes are gone, Captain.")
            npc("I can feel it. She sits easier in the water already.")
            options(
                DialogueOption("sail_isle", "Can we sail to Lunar Isle now?", expression = ChatAnim.ASKING),
                DialogueOption("later", "Give me a moment.")
            )

        label("sail_isle")
            npc("That we can. Cast off, lads, and this time keep her straight!")
            exec { player, _ ->
                LunarDiplomacy.setStage(player, ARRIVED)
                LunarDiplomacyListeners.sail(player, LunarDiplomacyListeners.ISLE_DECK, "The Lady Zay drops anchor at Lunar Isle.")
            }
    }
}

/** The navigator, the lookout, the cook, Lee and the first mate: each passes the blame along until it reaches the cabin boy. */
class CrewDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val stage = LunarDiplomacy.stage(player)
            loadLabel(player, when (npc.id) {
                LunarNpcs.JACK -> when (stage) { TALK_JACK -> "jack1"; TALK_JACK_AGAIN -> "jack2"; else -> "jack_idle" }
                LunarNpcs.SHULTZ -> if (stage == TALK_SHULTZ) "shultz" else "idle"
                LunarNpcs.BURNS -> if (stage == TALK_BURNS) "burns" else "idle"
                LunarNpcs.LEE -> if (stage == TALK_LEE) "lee" else "idle"
                else -> if (stage == TALK_DAVEY) "davey" else "idle"
            })
        }

        label("idle")
            exec { player, _ -> loadLabel(player, if (LunarDiplomacy.stage(player) in TALK_SHULTZ..SYMBOLS) "idle_jinx" else "idle_plain") }
        label("idle_plain")
            npc("Can't talk. There's a ship to keep afloat.")
        label("idle_jinx")
            npc("A jinx on the Lady Zay... I knew no good would come of that feast with the Moon Clan. I've nothing more to tell you.")

        label("jack_idle")
            npc("The lodestone points true again, or it will once the jinx is off her. Leave me to my charts.")

        label("jack1")
            player("The captain wants to know why we sailed in a circle.")
            npc("A circle? Impossible. I set the course myself: the charts are right, the lodestone is right and the stars are where I left them.")
            npc("Tell the captain there is nothing wrong with my navigation.")
            exec { player, _ -> LunarDiplomacy.setStage(player, TALK_BENTLEY_AGAIN) }

        label("jack2")
            player("The captain says to check again. Properly.")
            npc("Properly, he says... Fine. Charts, good. Stars, good. Lodestone... now that is strange.")
            npc("The lodestone is turning. Slowly, all the way round, as if the whole ship were being pulled about. That is no fault of mine. That is a jinx!")
            npc("Somebody has cursed this ship, and it will sail in circles until the jinx is lifted. Ask the crew. Start with 'Eagle-eye' Shultz, he sees everything.")
            exec { player, _ -> LunarDiplomacy.setStage(player, TALK_SHULTZ) }

        label("shultz")
            player("Jack says the ship is jinxed. Have you seen anything strange?")
            npc("A jinx? That would be Moon Clan work. We feasted with some of them, last time we lay off their isle. I was on watch, mind.")
            npc("I saw nobody come aboard who shouldn't have. But 'Beefy' Burns cooked for that feast, down on the bottom deck. Ask him who was there.")
            exec { player, _ -> LunarDiplomacy.setStage(player, TALK_BURNS) }

        label("burns")
            player("Who was at the feast with the Moon Clan?")
            npc("Everyone who likes my cooking, which is everyone. Ate like kings, they did.")
            npc("Now you say it, though, somebody slipped away before the pudding. 'Lecherous' Lee was sat by the door, up on the top deck these days. He'll have seen who.")
            exec { player, _ -> LunarDiplomacy.setStage(player, TALK_LEE) }

        label("lee")
            player("Burns says someone left the feast early. Who was it?")
            npc("I only had eyes for the Moon Clan ladies, friend. Lovely, they were.")
            npc("But aye, I saw him go. The first mate, 'Davey-boy', sneaking off with a face like thunder. You ask him what he was up to.")
            exec { player, _ -> LunarDiplomacy.setStage(player, TALK_DAVEY) }

        label("davey")
            player("Lee says you left the Moon Clan feast early. Did you jinx this ship?")
            npc("Me? I left because the cabin boy had gone missing, and it's my job to know where the crew is!")
            npc("I found him on deck making eyes at one of the Moon Clan girls. He's been strange ever since. If anyone let a witch loose on this ship, it's that boy. He's up on the top deck.")
            exec { player, _ -> LunarDiplomacy.setStage(player, TALK_CABIN_BOY) }
    }
}

/** The cabin boy on the top deck: the confession and the emerald lens. */
class CabinBoyQuestDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = LunarDiplomacy.stage(player)
            loadLabel(player, when {
                stage < TALK_CABIN_BOY -> "early"
                stage == TALK_CABIN_BOY -> "confess"
                stage == SYMBOLS && !owns(player, LunarItems.EMERALD_LENS) && !owns(player, LunarItems.EMERALD_LANTERN) && !owns(player, LunarItems.EMERALD_LANTERN_LIT) -> "lens_again"
                stage == SYMBOLS -> "remind"
                else -> "done"
            })
        }

        label("early")
            npc(ChatAnim.CHILD_FRIENDLY, "I'm not supposed to talk to passengers. The first mate says so.")

        label("done")
            npc(ChatAnim.CHILD_FRIENDLY, "Thanks for not telling the captain it was me. Well, not all of it.")

        label("confess")
            player("The first mate says you were with a Moon Clan girl the night of the feast.")
            npc(ChatAnim.CHILD_SAD, "I didn't mean any harm! She was so nice to me. She said she only wanted to see the ship, so I showed her round. All of it.")
            npc(ChatAnim.CHILD_SAD, "She drew little pictures on things as we went. I thought it was a game. Then she laughed and said the Lady Zay would never trouble her isle again.")
            player("She jinxed the ship. Where did she draw them?")
            npc(ChatAnim.CHILD_THINKING, "I can't see them any more! But I remember: something big and metal, a wall, a container, a crate and a support. Five of them.")
            npc(ChatAnim.CHILD_FRIENDLY, "She dropped this. She looked through it when she drew them. Put it in a bullseye lantern in place of the lens, light it, and the pictures show up. Then you can rub them off.")
            exec { player, _ ->
                LunarDiplomacy.setStage(player, SYMBOLS)
                addItemOrDrop(player, LunarItems.EMERALD_LENS)
                if (!carries(player, LunarItems.BULLSEYE_LANTERN) && !carries(player, LunarItems.BULLSEYE_LANTERN_LIT)) addItemOrDrop(player, LunarItems.BULLSEYE_LANTERN)
            }
            item(Item(LunarItems.EMERALD_LENS), "The cabin boy gives you an emerald lens, and the ship's bullseye lantern if you have none.")

        label("lens_again")
            player("I've lost the emerald lens.")
            npc(ChatAnim.CHILD_FRIENDLY, "Lucky she dropped more than one. Here.")
            exec { player, _ -> addItemOrDrop(player, LunarItems.EMERALD_LENS) }

        label("remind")
            npc(ChatAnim.CHILD_THINKING, "Something big and metal, a wall, a container, a crate and a support. Use the lit emerald lantern on them.")
    }
}

/** The Oneiromancer by the astral altar: the three tasks, the kindling, and the end of the quest. */
class OneiromancerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = LunarDiplomacy.stage(player)
            loadLabel(player, when {
                stage == COMPLETE -> "after"
                stage < ARRIVED -> "stranger"
                stage <= TALK_ONEIROMANCER -> "first"
                stage == TALK_YAGA -> "remind_yaga"
                stage == MAKE_POTION -> if (inInventory(player, LunarItems.WAKING_SLEEP_VIAL)) "potion_done" else "remind_potion"
                stage == MAKE_STAFF -> if (carries(player, LunarItems.LUNAR_STAFF)) "staff_done" else "remind_staff"
                stage == GET_CLOTHES -> if (LunarItems.CLOTHES.all { carries(player, it) }) "clothes_done" else "remind_clothes"
                stage == DEFEATED_ME -> "finish"
                else -> "kindling"
            })
        }

        label("stranger")
            npc("The Moon Clan has no business with you.")

        label("after")
            npc("Welcome, friend of the Moon Clan. The altar is open to you, and so are our spells.")
            exec { player, _ -> loadLabel(player, if (missingPieces(player).isEmpty()) "after_end" else "replace") }
        label("after_end")
            player("Thank you.")

        label("first")
            player("Hello. I have been sent by the Fremennik to talk of peace. I'm told you are the wisest of the Moon Clan.")
            npc("We have no leader, but I will hear you. A Fremennik, with a seal, speaking of peace. This is new.")
            npc("Words are cheap, and your people have used many against us. We judge a person by what they are, and what you are is not known even to you.")
            npc("There is a way to learn it. In the Dream World you will meet yourself, and if you come back from that, the Moon Clan will know you can be trusted.")
            player("How do I get there?")
            npc("You need three things. A potion of waking sleep, a lunar staff, and the ceremonial clothes of our clan.")
            npc("Begin with the potion. Baba Yaga knows how it is made. Her house walks about in the north of the village; you cannot miss it.")
            exec { player, _ -> LunarDiplomacy.setStage(player, TALK_YAGA) }

        label("remind_yaga")
            npc("Speak to Baba Yaga about the potion of waking sleep. Her house stands on chicken legs in the north of the village.")

        label("remind_potion")
            npc("The potion of waking sleep: Baba Yaga's vial filled with water, guam and marrentill, and the ground tooth of a suqah. Bring it to me when it is made.")

        label("potion_done")
            player("I have made the potion of waking sleep.")
            npc("So you have. Keep it safe: you will need it at the brazier.")
            npc("Next, the staff. Take a dramen staff to the altars of air, fire, water and earth, in that order, and touch it to each. What comes back is a lunar staff.")
            exec { player, _ -> LunarDiplomacy.setStage(player, MAKE_STAFF) }

        label("remind_staff")
            npc("Touch a dramen staff to the altars of air, fire, water and earth, in that order, and bring me the lunar staff.")

        label("staff_done")
            player("I have the lunar staff.")
            npc("It hums. Good. Last, the ceremonial clothes. There are eight pieces, and each is earned.")
            npc("The helm is smithed from the ore of the mine in the north-east of this isle. Pauline Polaris keeps a cape, Meteora an amulet, Selene a ring.")
            npc("The torso, legs, gloves and boots are sewn from suqah hide. Rimae Sirsalis in the clothes shop can tan it. Show me all eight.")
            exec { player, _ -> LunarDiplomacy.setStage(player, GET_CLOTHES) }

        label("remind_clothes")
            npc("I must see all eight ceremonial clothes: helm, cape, amulet, ring, torso, legs, gloves and boots.")
            exec { player, _ ->
                val missing = LunarItems.CLOTHES.indices.filter { !carries(player, LunarItems.CLOTHES[it]) }.map { LunarItems.CLOTHES_NAMES[it] }
                sendMessage(player, "Still to show the Oneiromancer: the lunar ${missing.joinToString(", ")}.")
            }

        label("clothes_done")
            player("I have all the ceremonial clothes.")
            npc("Then you are ready. Take this kindling and pour the potion of waking sleep over it.")
            npc("Put on every piece of the clothing and hold the staff. Light the brazier in the west of the village and lay the kindling in it. Breathe the smoke, and dream.")
            exec { player, _ ->
                LunarDiplomacy.setStage(player, ENTER_DREAM)
                addItemOrDrop(player, LunarItems.KINDLING)
            }
            item(Item(LunarItems.KINDLING), "The Oneiromancer hands you some kindling.")

        label("kindling")
            exec { player, _ -> loadLabel(player, when {
                missingPieces(player).isNotEmpty() -> "replace"
                !owns(player, LunarItems.KINDLING) && !owns(player, LunarItems.SOAKED_KINDLING) -> "more_kindling"
                else -> "remind_dream"
            }) }
        label("remind_dream")
            npc("Soak the kindling in the potion, wear the clothes, hold the staff, light the brazier in the west of the village and lay the kindling in it.")
        label("more_kindling")
            npc("You need more kindling? Here. Baba Yaga will give you another vial if the potion is gone too.")
            exec { player, _ -> addItemOrDrop(player, LunarItems.KINDLING) }

        label("replace")
            npc("You have lost some of what you were given. Take these, and look after them.")
            exec { player, _ -> for (piece in missingPieces(player)) addItemOrDrop(player, piece) }

        label("finish")
            player("I met myself in the Dream World, and won.")
            npc("I know. I watched. You doubted, you mocked and you fought yourself, and you are still here and still whole. Few of us do so well.")
            npc("Go back and tell your chieftain that the Moon Clan will talk. And know that you are welcome here: our altar and our magic are yours to use.")
            exec { player, _ -> finishQuest(player, Quests.LUNAR_DIPLOMACY) }
    }

    /** Lunar pieces a player past the clothes stage no longer has anywhere: the Oneiromancer replaces them. */
    private fun missingPieces(player: core.game.node.entity.player.Player): List<Int> =
        (LunarItems.CLOTHES.toList() + LunarItems.LUNAR_STAFF).filter { !owns(player, it) }
}

/** Baba Yaga in her house: the recipe and the vial. */
class BabaYagaQuestDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (LunarDiplomacy.stage(player) == TALK_YAGA) "first" else "again") }

        label("first")
            options(
                DialogueOption("ask", "The Oneiromancer told me you may be able to help...", expression = ChatAnim.ASKING),
                DialogueOption("shop", "I'd like to see what you have for sale.", skipPlayer = true)
            )

        label("shop")
            exec { player, npc -> later(player) { npc.openShop(player) } }

        label("ask")
            npc("Did she now? And what does a Fremennik want from old Baba Yaga?")
            player("A potion of waking sleep.")
            npc("Ha! Off to meet yourself, are you? You won't like what you find. Nobody does.")
            npc("It is simple enough. Take this vial, it is not like your ordinary ones. Fill it with water, then add guam and marrentill.")
            npc("Last, grind up the tooth of a suqah and stir it in. The beasts are all over the isle. Mind they don't grind you up first.")
            exec { player, _ ->
                LunarDiplomacy.setStage(player, MAKE_POTION)
                addItemOrDrop(player, LunarItems.EMPTY_VIAL)
            }
            item(Item(LunarItems.EMPTY_VIAL), "Baba Yaga gives you a strange empty vial.")

        label("again")
            player("I need another of your vials.")
            npc("Careless. Here. Water, guam, marrentill, ground suqah tooth.")
            exec { player, _ -> addItemOrDrop(player, LunarItems.EMPTY_VIAL) }
    }
}

/** Pauline Polaris gives the cape to whoever can guess the name she was born with. */
class PaulineQuestDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("The Oneiromancer says you have a ceremonial cape.")
        npc("I do, and you may have it if you can tell me my name.")
        options(
            DialogueOption("pauline", "Pauline?", expression = ChatAnim.ASKING),
            DialogueOption("wrong", "I have no idea.")
        )

        label("wrong")
            npc("Then you have no cape. Come back when you know.")

        label("pauline")
            npc("That is the name I took. I mean the name I was given, before I learned better. Guess.")
            options(
                DialogueOption("wrong", "Janet Blood-Magic-Hide"),
                DialogueOption("right", "Jane Blud-Hagic-Maid"),
                DialogueOption("wrong", "June Mud-Tragic-Raid"),
                DialogueOption("wrong", "Joan Flood-Manic-Braid")
            )

        label("right")
            npc(ChatAnim.ANGRY, "Who told you that?! ...Never mind. A promise is a promise. Take the cape, and never say that name again.")
            exec { player, _ -> addItemOrDrop(player, LunarItems.LUNAR_CAPE) }
            item(Item(LunarItems.LUNAR_CAPE), "Pauline gives you a lunar cape.")
    }
}

/** Meteora: directions on arrival, and the amulet for the tiara a suqah took. */
class MeteoraDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = LunarDiplomacy.stage(player)
            loadLabel(player, when {
                stage in GET_CLOTHES until COMPLETE && !owns(player, LunarItems.LUNAR_AMULET) ->
                    if (inInventory(player, LunarItems.SPECIAL_TIARA)) "tiara" else if (getAttribute(player, ATTR_METEORA, false)) "waiting" else "amulet"
                stage in ARRIVED..TALK_ONEIROMANCER -> "leader"
                else -> "chat"
            })
        }

        label("chat")
            npc("The moon is kind today. Walk carefully, visitor.")

        label("leader")
            player("Hello. I'm looking for whoever leads the Moon Clan.")
            npc("Nobody leads us. But if it is wisdom you want, the Oneiromancer will help you more than anyone. She keeps the altar in the south-east of the isle.")
            npc("Watch for the suqah on the way. They do not care about seals of passage.")

        label("amulet")
            player("The Oneiromancer says you have a ceremonial amulet.")
            npc("I do, and I would swap it gladly for my tiara. A suqah snatched it off my head while I was gathering herbs outside the walls.")
            npc("Kill the brutes until one of them drops it, bring it to me, and the amulet is yours.")
            exec { player, _ -> setAttribute(player, ATTR_METEORA, true) }

        label("waiting")
            npc("No tiara yet? One of the suqah outside the village has it.")

        label("tiara")
            player("I found your tiara.")
            npc(ChatAnim.HAPPY, "My tiara! A little chewed, but mine. Here is the amulet, as I promised.")
            exec { player, _ ->
                if (removeItem(player, LunarItems.SPECIAL_TIARA)) addItemOrDrop(player, LunarItems.LUNAR_AMULET)
            }
            item(Item(LunarItems.LUNAR_AMULET), "Meteora swaps her tiara for a lunar amulet.")
    }
}

/** Selene's riddle for the ring. */
class SeleneQuestDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("ring", "I'm looking for a ring.", expression = ChatAnim.ASKING),
            DialogueOption("people", "Can you tell me a bit about your people?", skipPlayer = true)
        )

        label("people")
            exec { player, npc -> later(player) { player.dialogueInterpreter.open(npc.id, npc) } }

        label("ring")
            npc("The ceremonial ring? I hid it, long ago, so that only someone who listens would find it. Listen, then.")
            npc("Leave the village by the south and follow the walls west until you come to a bridge. South and west of the bridge, blue flowers grow on one small patch of ground.")
            npc("What you seek sleeps under the flowers. Bring a spade.")
            exec { player, _ -> setAttribute(player, ATTR_SELENE, true) }
    }
}

/** Rimae Sirsalis tans suqah hides, 100 coins each, for the four sewn pieces. */
class RimaeQuestDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("clothes", "You know the ceremonial clothes?", expression = ChatAnim.ASKING),
            DialogueOption("shop", "What can you sell me?", skipPlayer = true)
        )

        label("shop")
            exec { player, npc -> later(player) { npc.openShop(player) } }

        label("clothes")
            npc("The torso, legs, gloves and boots? They are sewn from suqah leather, one hide to a piece. You bring the hides and do the sewing; I will tan them, at 100 coins a hide.")
            exec { player, _ ->
                setAttribute(player, ATTR_RIMAE, true)
                loadLabel(player, if (inInventory(player, LunarItems.SUQAH_HIDE)) "deal" else "no_hides")
            }

        label("no_hides")
            npc("You have no hides with you. Every suqah has one. Four will do.")

        label("deal")
            options(
                DialogueOption("tan", "That seems like a fair deal."),
                DialogueOption("no", "I'll think about it.")
            )

        label("no")
            npc("The hides won't tan themselves.")

        label("tan")
            exec { player, _ ->
                var tanned = 0
                while (inInventory(player, LunarItems.SUQAH_HIDE) && inInventory(player, LunarItems.COINS, 100) &&
                    removeItem(player, Item(LunarItems.COINS, 100)) && removeItem(player, LunarItems.SUQAH_HIDE)) {
                    addItemOrDrop(player, LunarItems.SUQAH_LEATHER)
                    tanned++
                }
                sendMessage(player, if (tanned == 0) "You need 100 coins for each hide." else "Rimae tans $tanned suqah hide${if (tanned == 1) "" else "s"}.")
            }
            npc("There. Use a needle and thread on the leather; you need to be a fine hand at crafting to work it.")
    }
}
