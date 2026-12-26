package content.quest.thegiantdwarf

import content.data.Quests
import content.area.keldagrim.TravelForthPulse
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ARRESTED
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_AXE
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_BOOTS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_CLOTHES
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.AXE_RESTORED
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.AXE_RUSTY
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.AXE_SAPPHIRES
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.AXE_SHARP
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.BOOK
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.BOOTS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.CLOTHES
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.COINS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.COMPLETE
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.CONSORTIUM
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.GATHER
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.IRON_BAR
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.MEETING
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.MODEL_AXE
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.MODEL_BOOTS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.MODEL_CLOTHES
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.REDBERRY_PIE
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.SEE_BLASIDAR
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.VB_BOOK_GIVEN
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.VB_MODEL
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.VB_PIE_GIVEN
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.VB_SCULPTOR_MET
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.VB_VELDABAN_MET
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import platform.scaling.Batching

/*
 * Talk-to dialogues of The Giant Dwarf. There is no transcript to hand: the lines are written from the 2009
 * walkthrough and the people's wiki pages, and every option label and the lines the OSRS quest helper keys on are
 * kept exactly.
 */

/** A dwarf speaking, with a dwarf's chat head animation. */
abstract class DwarfDialogue : DialogueLabeller() {
    fun d(vararg messages: String) = npc(ChatAnim.OLD_NORMAL, *messages)
    /** Pleased, cross, and thinking it over. */
    fun dh(vararg messages: String) = npc(ChatAnim.OLD_HAPPY, *messages)
    fun da(vararg messages: String) = npc(ChatAnim.OLD_ANGRY1, *messages)
    fun dt(vararg messages: String) = npc(ChatAnim.OLD_CALM_TALK1, *messages)
    fun gd(player: Player) = TheGiantDwarf.stage(player)
}

class DwarvenBoatmanDialogue : DwarfDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                gd(player) > 0 -> "again"
                TheGiantDwarf.meetsSkills(player) -> "start"
                TheGiantDwarfListeners.ridesWithoutQuest(player) -> "again"
                else -> "greenhorn"
            })
        }

        label("start")
            dh("Ho there, human!")
            player(ChatAnim.FRIENDLY, "Ho there, dwarf!")
            dh("Want to take a ride with me?")
            player(ChatAnim.ASKING, "Where are you going? Across the river?")
            d("No no, that's what the ferryman is for! I'm going to Keldagrim, my home!")
            player(ChatAnim.ASKING, "How much will that cost me then?")
            dh("For a human like you, I can do it for free!")
            options(
                DialogueOption("deal", "That's a deal!"),
                DialogueOption("mines", "I prefer the mines to the city.")
            )

        label("deal")
            dh("Excellent! I'm just waiting for my ship to arrive and then we can go.")
            d("Mind, this trip could take a few minutes! Are you sure you're ready to go as well?")
            options(
                DialogueOption("confirm", "Yes, I'm ready and don't mind it taking a few minutes."),
                DialogueOption("later", "No, I don't have time right now, I'll be back later.")
            )

        label("confirm")
            options(
                DialogueOption("go", "Yes.", skipPlayer = true),
                DialogueOption("later", "No.", skipPlayer = true),
                title = "Start The Giant Dwarf quest?"
            )

        label("go")
            dh("Well, let's not waste any more time then!")
            exec { player, _ -> TheGiantDwarfListeners.boatRide(player) }

        label("later")
            d("Sure, sure! Come back when you need to!")

        label("mines")
            d("Well, suit yourself then!")

        label("greenhorn")
            d("Ho there, human! I sail to Keldagrim, but the city is no place for a greenhorn. Learn a few trades first.")
            line("You need 12 Crafting, 16 Firemaking, 33 Magic and 14 Thieving", "to start The Giant Dwarf.")

        label("again")
            dh("Hello again! Want to go back to Keldagrim?")
            options(
                DialogueOption("ride", "Yes, please take me."),
                DialogueOption("noway", "What, on your ship? No way.")
            )

        label("ride")
            exec { player, _ ->
                closeDialogue(player)
                submitWorldPulse(TravelForthPulse(player))
            }

        label("noway")
            da("Hey, it was only a little accident! Calm down!")
    }
}

class VeldabanDialogue : DwarfDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (gd(player)) {
                0 -> "stranger"
                ARRESTED -> if (getVarbit(player, VB_VELDABAN_MET) == 1) "offer" else "arrested"
                SEE_BLASIDAR -> "blasidar"
                GATHER, CONSORTIUM -> "progress"
                MEETING -> "meeting"
                else -> "done"
            })
        }

        label("stranger")
            d("This is the headquarters of the Black Guard, human. State your business or move along.")
            player("Just looking around.")

        label("arrested")
            da("So. You are the human who was on the ship that destroyed the statue of King Alvis.")
            player(ChatAnim.HALF_GUILTY, "I was only a passenger! The boatman was steering!")
            d("The boatman says his ship is old and the current was strong. And he is a dwarf of Keldagrim, while you are a stranger here.")
            d("I am Veldaban, Commander of the Black Guard in Keldagrim. That statue stood over the Kelda for five hundred years. King Alvis founded the Consortium that rules this city.")
            dt("By rights I should lock you up. But the cells do not put a statue back on its plinth, and the Consortium wants it back before the people start asking questions.")
            exec { player, _ -> setVarbit(player, VB_VELDABAN_MET, 1, true) }
            goto("offer")

        label("offer")
            d("So I will let you go, if you help rebuild the statue. Will you do this?")
            options(
                DialogueOption("accept", "Yes, I will do this."),
                DialogueOption("refuse", "No, I had nothing to do with it.")
            )

        label("accept")
            dh("Good. Then we understand each other.")
            d("Go to Blasidar the sculptor. His workshop is in Keldagrim-East, on the other side of the river, south of the kebab shop. He has agreed to carve the new statue, and he will tell you what he needs.")
            exec { player, _ -> TheGiantDwarf.setStage(player, SEE_BLASIDAR) }
            d("And human: do not leave things half done. I will be watching.")

        label("refuse")
            da("Then you will stay where the Black Guard can see you until you change your mind. Think it over.")

        label("blasidar")
            d("Blasidar the sculptor is waiting for you in Keldagrim-East, south of the kebab shop. Cross the river through the palace.")

        label("progress")
            player("I'm working on the statue.")
            d("So I hear. Blasidar speaks well of you. Keep at it, and stay out of trouble with the Consortium.")

        label("meeting")
            d("So, the director will speak for a head at the Consortium's meeting, and wants you there. I am to escort you. Are you ready?")
            options(
                DialogueOption("ready", "I'm ready."),
                DialogueOption("notyet", "Not just yet.")
            )

        label("ready")
            d("Then follow me, and mind your manners. These are the eight most powerful dwarves in the realm.")
            exec { player, _ -> TheGiantDwarfListeners.meeting(player) }

        label("notyet")
            d("Do not keep the Consortium waiting long.")

        label("done")
            d("The statue stands again, and Keldagrim owes you for it. The mine carts and the boat are yours to use as you like.")
            dt("Still... something about that boatman's story does not sit right with me. If I learn more, I may have need of you again.")
    }
}

class BlasidarDialogue : DwarfDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (gd(player)) {
                0, ARRESTED -> "busy"
                SEE_BLASIDAR -> if (getVarbit(player, VB_SCULPTOR_MET) == 1) "offer" else "intro"
                GATHER -> if (TheGiantDwarf.model(player) == 7) "dressed" else "list"
                CONSORTIUM -> "head"
                MEETING -> "veldaban"
                else -> "done"
            })
        }

        label("busy")
            da("Can't you see I'm working? Stone doesn't carve itself, you know.")

        label("intro")
            player("Commander Veldaban sent me. I'm to help you rebuild the statue of King Alvis.")
            dh("Ah, the human from the boat! Yes, yes, he told me. A terrible thing. Five hundred years old, that statue was.")
            d("I can carve a new one. I am the best sculptor in Keldagrim! But I carve from life, and King Alvis has been dead a very long time.")
            d("So my model Riki here will stand in for him. But look at him! He needs to be dressed as the king was: clothes fit for a king, boots fit for a king and an axe fit for a king.")
            exec { player, _ -> setVarbit(player, VB_SCULPTOR_MET, 1, true) }
            goto("offer")

        label("offer")
            d("I have no time to go running around the city. Will you find them for me?")
            options(
                DialogueOption("accept", "Yes, I will do this."),
                DialogueOption("refuse", "No, find them yourself.")
            )

        label("accept")
            exec { player, _ -> TheGiantDwarf.setStage(player, GATHER) }
            dh("Splendid! For the clothes, try Vermundi at her stall in the marketplace, just west of here. For the boots, Saro's armour shop in Keldagrim-West. For the axe, Santiri's weapon shop, also in the west.")
            d("When you have them, give them to Riki. Not to me, I have my hands full of chisels.")

        label("refuse")
            da("Then I shall tell Commander Veldaban you said so. I am sure he will be delighted.")

        label("list")
            d("Riki is not dressed yet! Clothes from Vermundi in the marketplace, boots from Saro and an axe from Santiri, both in Keldagrim-West. Give them to Riki when you have them.")

        label("dressed")
            player("Riki has the clothes, the boots and the axe.")
            dh("So he has! Look at him. Every inch a king, from the neck down.")
            da("And there is my trouble. From the neck up. Nobody alive knows what King Alvis looked like, so the Consortium decided the statue should have the head of one of their directors.")
            da("But there are eight companies, and each director wants his own head on it! They will argue until the Kelda runs dry.")
            exec { player, _ -> TheGiantDwarf.setStage(player, CONSORTIUM) }
            goto("head")

        label("head")
            d("The Consortium needs someone from outside to break the deadlock. Go upstairs in the marketplace palace and get into the good graces of one of the companies.")
            d("Work for a secretary until the director will see you, work for the director until he lets you join, then tell him I sent you and that you will support him at the meeting.")
            d("The Red Axe will not have you, mind. They take nobody.")

        label("veldaban")
            dh("A director has agreed? Wonderful! Go and see Commander Veldaban, he will take you to the meeting. I will sharpen my chisels.")

        label("done")
            dh("A fine statue, though I say so myself. Shame about the head, but one cannot have everything.")
    }
}

class RikiDialogue : DwarfDialogue() {
    private fun r(vararg messages: String) = npc(ChatAnim.OLD_ANGRY1, 2143, *messages)

    override fun addConversation() {
        exec { player, _ ->
            val carrying = (!TheGiantDwarf.hasGiven(player, MODEL_CLOTHES) && inInventory(player, CLOTHES)) ||
                (!TheGiantDwarf.hasGiven(player, MODEL_BOOTS) && inInventory(player, BOOTS)) ||
                (!TheGiantDwarf.hasGiven(player, MODEL_AXE) && inInventory(player, AXE_RESTORED))
            loadLabel(player, when {
                gd(player) != GATHER -> "idle"
                carrying -> "give"
                TheGiantDwarf.model(player) == 7 -> "dressed"
                else -> "waiting"
            })
        }

        label("idle")
            r("I'm not supposed to talk. I'm supposed to stand still. Do you know how hard it is to stand still all day?")

        label("waiting")
            r("Well? Have you got my costume or not? My arms are getting tired.")
            player("Not yet.")
            r("Then stop staring and go and get it.")

        label("give")
            exec { player, _ ->
                var model = TheGiantDwarf.model(player)
                if (model and MODEL_CLOTHES == 0 && removeItem(player, CLOTHES)) model = model or MODEL_CLOTHES
                if (model and MODEL_BOOTS == 0 && removeItem(player, BOOTS)) model = model or MODEL_BOOTS
                if (model and MODEL_AXE == 0 && removeItem(player, AXE_RESTORED)) model = model or MODEL_AXE
                setVarbit(player, VB_MODEL, model, true)
            }
            line("You hand Riki what you have found for his costume.")
            exec { player, _ -> if (TheGiantDwarf.model(player) == 7) loadLabel(player, "dressed") }
            r("About time. That's not all of it, though, is it? Blasidar wants clothes, boots and an axe.")

        label("dressed")
            r("There. Clothes, boots and axe. I look like a king and I feel like a fool. Go and tell Blasidar, before my legs give out.")
    }
}

class VermundiDialogue : DwarfDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            val wants = gd(player) == GATHER && !TheGiantDwarf.hasGiven(player, MODEL_CLOTHES) && !hasAnItem(player, CLOTHES).exists()
            loadLabel(player, if (!wants) "shop" else if (getAttribute(player, ATTR_CLOTHES, 0) == 0) "first" else "again")
        }

        label("shop")
            dh("Clothes! Fine dwarven clothes, woven on my own machine! Would you like to see?")
            options(
                DialogueOption("trade", "Yes, please.", skipPlayer = true),
                DialogueOption("bye", "No, thank you.")
            )

        label("trade")
            exec { player, _ -> closeDialogue(player); openNpcShop(player, 2162) }

        label("bye")
            d("Suit yourself. Well, I mean... never mind.")

        label("first")
            dh("Hello there! Are you looking for something in particular?")
            options(
                DialogueOption("special", "Yes, I'm looking for some special clothes."),
                DialogueOption("trade", "No, I'd just like to see your wares.", skipPlayer = true)
            )

        label("special")
            player("Blasidar the sculptor needs clothes fit for a king. The clothes King Alvis wore, in fact.")
            dt("King Alvis! Now that is an order. I could weave them, I think, but I have no idea what they looked like. Nobody has worn anything like that for centuries.")
            dt("If I had a picture to work from... The library in Keldagrim-West has all sorts of old books. The librarian might know of one with the old royal costumes in it.")
            exec { player, _ -> setAttribute(player, ATTR_CLOTHES, 1) }
            player(ChatAnim.FRIENDLY, "Great, thanks a lot, I'll check out the library!")

        label("again")
            d("Hello again! Can I help you with anything?")
            options(
                DialogueOption("clothes", "Yes, about those special clothes again..."),
                DialogueOption("trade", "I'd like to see your wares.", skipPlayer = true)
            )

        label("clothes")
            exec { player, _ ->
                val step = getAttribute(player, ATTR_CLOTHES, 0)
                loadLabel(player, when {
                    step >= 5 -> "pay"
                    step >= 3 -> "machine"
                    inInventory(player, BOOK) -> "book"
                    else -> "nobook"
                })
            }

        label("nobook")
            d("I still need a picture of the king's clothes before I can make them. Ask the librarian in Keldagrim-West, on the other side of the river.")

        label("book")
            player("I found this book on dwarven costumes in the library.")
            dh("Let me see... yes! Here he is, King Alvis in his robes of state. Oh, that is lovely work. I can copy this.")
            exec { player, _ ->
                if (removeItem(player, BOOK)) {
                    setVarbit(player, VB_BOOK_GIVEN, 1, true)
                    setAttribute(player, ATTR_CLOTHES, 3)
                } else loadLabel(player, "nobook")
            }
            goto("machine")

        label("machine")
            d("Well, like I said, I can't do anything really without my spinning machine.")
            d("It runs on steam, you see, and I've burned the last of my fuel. It wants a lump of coal and some logs in the firebox, and then it needs to be powered up. A tinderbox will do that.")
            exec { player, _ -> if (getAttribute(player, ATTR_CLOTHES, 0) >= 4) loadLabel(player, "loaded") }
            player("Don't worry, I'll get them for you. Let's see... some coal and some logs. Shouldn't be too hard.")

        label("loaded")
            d("You've loaded it already? Then all it needs is lighting. Use a tinderbox on it.")

        label("pay")
            dh("The machine is running beautifully! I can make the king's clothes right now. For the cloth and my time, that will be 200 coins.")
            options(
                DialogueOption("paid", "I'll pay."),
                DialogueOption("nopay", "That's too much.")
            )

        label("paid")
            exec { player, _ ->
                if (freeSlots(player) < 1) loadLabel(player, "noroom")
                else if (!removeItem(player, Item(COINS, 200))) loadLabel(player, "poor")
                else addItem(player, CLOTHES)
            }
            item(Item(CLOTHES), "Vermundi works the spinning machine and hands you a set of exquisite clothes.")
            dh("There! Fit for a king. Give my regards to Blasidar.")

        label("poor")
            d("You don't have 200 coins on you. Come back when you do, the machine will keep.")

        label("noroom")
            d("Your arms are full. Make some room and I'll make the clothes.")

        label("nopay")
            d("Good cloth costs money. Come back when you change your mind.")
    }
}

class LibrarianDialogue : DwarfDialogue() {
    override fun addConversation() {
        label("start")
            d("Welcome to the library of Keldagrim. Please keep your voice down.")
            options(
                DialogueOption("alvis", "Do you know anything about King Alvis' clothes?", optionIf = { player, _ -> gd(player) == GATHER && getAttribute(player, ATTR_CLOTHES, 0) in 1..2 }),
                DialogueOption("imcando", "Can you help me find an Imcando dwarf?", optionIf = { player, _ -> gd(player) == GATHER && getAttribute(player, ATTR_AXE, 0) == 1 && !hasAnItem(player, AXE_RESTORED).exists() }),
                DialogueOption("library", "What is this place?"),
                DialogueOption("bye", "I'll be quiet.")
            )

        label("alvis")
            d("King Alvis, the last king? There is a book on dwarven costumes through the ages, with plates of the royal dress.")
            dt("Let me think... I believe it is on the top shelf of one of the bookcases in the library, because it is such an old book.")
            d("You will have to climb for it. The shelves are old too, so do not go up there carrying half a mine on your back.")
            exec { player, _ -> if (getAttribute(player, ATTR_CLOTHES, 0) < 2) setAttribute(player, ATTR_CLOTHES, 2) }
            player("Well, thanks, I'll have a look.")

        label("imcando")
            dt("An Imcando dwarf? They were the finest smiths of our people, but their tribe was all but wiped out long ago. There are none in Keldagrim.")
            dt("I have heard a few still live among the humans in the south. I suppose you could try Reldo, the librarian of the humans' palace in Varrock.")
            player(ChatAnim.ASKING, "Do you think he can help me?")
            d("He lives quite a good deal closer to where they are said to hide than I do. If anyone has written it down, he will have read it.")

        label("library")
            d("Five hundred years of the Consortium's records, and everything older that survived the Age of Kings. Look, but put things back where you found them.")

        label("bye")
            d("Thank you.")
    }
}

class SaroDialogue : DwarfDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            val wants = gd(player) == GATHER && !TheGiantDwarf.hasGiven(player, MODEL_BOOTS) && !hasAnItem(player, BOOTS).exists()
            loadLabel(player, if (wants) "quest" else "shop")
        }

        label("shop")
            d("Welcome to my armour shop. Finest steel in Keldagrim-West, by appointment to the Blue Opal. Buying?")
            options(
                DialogueOption("trade", "Let's see what you have.", skipPlayer = true),
                DialogueOption("bye", "Not today.")
            )

        label("trade")
            exec { player, _ -> closeDialogue(player); openNpcShop(player, 2153) }

        label("bye")
            d("Then mind the anvil on your way out.")

        label("quest")
            d("Welcome to my armour shop. Looking for anything in particular?")
            options(
                DialogueOption("boots", "Yes, I'm looking for a pair of special boots."),
                DialogueOption("trade", "No, just show me your wares.", skipPlayer = true)
            )

        label("boots")
            exec { player, _ -> if (getAttribute(player, ATTR_BOOTS, 0) >= 1) loadLabel(player, "told") }
            player("Boots fit for a king. Blasidar the sculptor needs them for the new statue of King Alvis.")
            d("Fit for a king, eh? I had the very thing. An exquisite pair, as old as the Consortium, they say worn by Alvis himself. Had them on that shelf for years.")
            d("Sold them last month to old Dromund. Eccentric fellow, lives in the house just north of the bank here in the west. He paid a fortune and I doubt he'll part with them.")
            exec { player, _ -> setAttribute(player, ATTR_BOOTS, 1) }
            player("Thanks!")

        label("told")
            d("I thought I already told you where to get them? Dromund has them, in his house north of the bank. Good luck getting them off him.")
    }
}

class DromundDialogue : DwarfDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            val wants = gd(player) == GATHER && getAttribute(player, ATTR_BOOTS, 0) >= 1 && !TheGiantDwarf.hasGiven(player, MODEL_BOOTS) && !hasAnItem(player, BOOTS).exists()
            loadLabel(player, if (!wants) "crank" else if (getAttribute(player, ATTR_BOOTS, 0) >= 2) "again" else "ask")
        }

        label("crank")
            da("What? Who let you in? Out, out! Can't a dwarf enjoy his collection in peace?")

        label("ask")
            player("Hello. Saro tells me you bought a pair of exquisite boots from him.")
            da("My boots! My beautiful boots! One for each side of the house, so I can always see one of them. What of it?")
            player("The sculptor needs them for the new statue of King Alvis. Would you sell them, or lend them?")
            da("Get out you pesky human! The boots are mine and nobody else is ever going to lay a finger on them!")
            exec { player, _ -> setAttribute(player, ATTR_BOOTS, 2) }
            line("Dromund will not give the boots up. One stands on a table by the door,", "the other by the window at the back. He paces between them.")

        label("again")
            player(ChatAnim.ASKING, "Are you sure you don't want to give me those boots?")
            da("Never! Out! And don't think I'm not watching you!")
    }
}

class SantiriDialogue : DwarfDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            val hasAxe = intArrayOf(AXE_RUSTY, AXE_SHARP, AXE_SAPPHIRES, AXE_RESTORED).any { hasAnItem(player, it).exists() }
            val wants = gd(player) == GATHER && !TheGiantDwarf.hasGiven(player, MODEL_AXE)
            loadLabel(player, if (!wants) "shop" else if (hasAxe) "has" else "quest")
        }

        label("shop")
            dh("Quality weapons, the best in Keldagrim! Would you care to see?")
            options(
                DialogueOption("trade", "Yes, show me.", skipPlayer = true),
                DialogueOption("bye", "No, thanks.")
            )

        label("trade")
            exec { player, _ -> closeDialogue(player); openNpcShop(player, 2152) }

        label("bye")
            d("As you wish.")

        label("quest")
            d("Quality weapons, the best in Keldagrim! Are you looking for something?")
            options(
                DialogueOption("axe", "Yes, I'm looking for a particular battleaxe."),
                DialogueOption("trade", "No, just show me what you have.", skipPlayer = true)
            )

        label("axe")
            exec { player, _ -> if (getAttribute(player, ATTR_AXE, 0) >= 1) loadLabel(player, "lost") }
            d("A particular battleaxe? I have dozens. Which one, and what for?")
            options(
                DialogueOption("statue", "Blasidar the sculptor needs it for his statue."),
                DialogueOption("secret", "That's my business.")
            )

        label("secret")
            da("Then my axes are my business. Good day.")

        label("statue")
            player("He needs an axe fit for a king. The axe of King Alvis, if there is such a thing.")
            dt("There is, and I have it. It has been in my family since the Age of Kings. But look at it: the blade is rust, and the sapphires fell out of the hilt before my grandfather was born.")
            dt("It is no more fit for a king than a pickaxe. Things are changing in this city, human. Red is on the rise, and old glories are left to rot.")
            options(
                DialogueOption("repair", "Perhaps I can repair the axe?"),
                DialogueOption("shame", "That's a shame.")
            )

        label("shame")
            d("It is. Come back if you think of something.")

        label("repair")
            d("You? Well... it does no good on my wall. Take it. The hilt wants three cut sapphires, any crafter can set them.")
            dt("The blade is another matter. No smith in Keldagrim can work that metal now. Only an Imcando dwarf could put an edge back on it, with an iron bar to work in, if you can find one. The librarian may know where.")
            d("A mine cart to the humans' lands would be a start. They leave from the south-east of the city.")
            exec { player, _ -> giveAxe(player) }
            item(Item(AXE_RUSTY), "Santiri hands you the battleaxe of King Alvis. It is very rusty and worn.")

        label("lost")
            player("I've lost the axe you gave me.")
            da("Lost it? Five hundred years in my family and you lost it? ...You are lucky a dwarf from the Black Guard found it and brought it back. Do not lose it again.")
            exec { player, _ -> giveAxe(player) }
            item(Item(AXE_RUSTY), "Santiri hands you the battleaxe again. Whatever work was done on it is undone.")

        label("has")
            d("How goes the axe? Three sapphires in the hilt, and an Imcando dwarf with an iron bar for the blade. Then give it to the sculptor's model.")
    }

    private fun giveAxe(player: Player) {
        setAttribute(player, ATTR_AXE, 1)
        addItemOrDrop(player, AXE_RUSTY)
    }
}

/** Thurgo's part: a redberry pie (unless The Knight's Sword already bought his friendship), then an iron bar for the blade. */
class ThurgoAxeDialogue : DialogueLabeller() {
    private fun friendly(player: Player) = getVarbit(player, VB_PIE_GIVEN) == 1 || getQuestStage(player, Quests.THE_KNIGHTS_SWORD) >= 30

    override fun addConversation() {
        label("start")
            options(
                DialogueOption("usual", "Skillcape of Smithing.", skipPlayer = true),
                DialogueOption("else", "Something else.", skipPlayer = true),
                title = "Ask a Question"
            )

        label("usual")
            exec { player, npc -> closeDialogue(player); player.dialogueInterpreter.open(npc.id, npc) }

        label("else")
            options(
                DialogueOption("pie", "Would you like a redberry pie?", optionIf = { player, _ -> !friendly(player) }),
                DialogueOption("help", "Can you help me with this ancient axe?", optionIf = { player, _ -> friendly(player) && getVarbit(player, VB_PIE_GIVEN) == 0 }),
                DialogueOption("help", "Can you repair that axe now?", optionIf = { player, _ -> friendly(player) && getVarbit(player, VB_PIE_GIVEN) == 1 }),
                DialogueOption("sword", "Talk about something else.", skipPlayer = true)
            )

        label("sword")
            exec { player, npc -> closeDialogue(player); player.dialogueInterpreter.open(npc.id, npc) }

        label("pie")
            exec { player, _ -> if (!inInventory(player, REDBERRY_PIE)) loadLabel(player, "nopie") }
            line("You see Thurgo's eyes light up.")
            npc(ChatAnim.OLD_HAPPY, "I'd never say no to a redberry pie! We Imcando dwarves love them. They're GREAT!")
            exec { player, _ -> if (removeItem(player, REDBERRY_PIE)) setVarbit(player, VB_PIE_GIVEN, 1, true) else loadLabel(player, "nopie") }
            line("You hand over the pie. Thurgo eats the pie. Thurgo pats his stomach.")
            npc(ChatAnim.OLD_HAPPY, "By Guthix! THAT was good pie! Anyone who makes pie like that has got to be alright!")
            goto("else")

        label("nopie")
            player("...if I had one. I'll have to find a redberry pie first.")

        label("help")
            exec { player, _ ->
                loadLabel(player, when {
                    inInventory(player, AXE_RUSTY) || inInventory(player, AXE_SAPPHIRES) -> if (inInventory(player, IRON_BAR)) "repair" else "nobar"
                    else -> "noaxe"
                })
            }

        label("noaxe")
            npc(ChatAnim.OLD_NORMAL, "What axe? Show it to me and I'll tell you. And bring an iron bar, I've none to spare.")

        label("nobar")
            npc(ChatAnim.OLD_NORMAL, "Now that is old Keldagrim work. King's work. I can put an edge back on it, but I'll need an iron bar to work into the blade.")

        label("repair")
            npc(ChatAnim.OLD_NORMAL, "Now that is old Keldagrim work. King's work! We haven't seen its like since our people left the city. Give it here, and that iron bar.")
            exec { player, _ ->
                val from = if (inInventory(player, AXE_SAPPHIRES)) AXE_SAPPHIRES else AXE_RUSTY
                if (removeItem(player, IRON_BAR) && removeItem(player, from)) {
                    addItem(player, if (from == AXE_SAPPHIRES) AXE_RESTORED else AXE_SHARP)
                    setAttribute(player, TheGiantDwarf.ATTR_THURGO_RETURN, true)
                } else loadLabel(player, "noaxe")
            }
            line("Thurgo works the iron into the old blade and hones it to a fine edge.")
            exec { player, _ -> if (!inInventory(player, AXE_RESTORED)) loadLabel(player, "bare") }
            npc(ChatAnim.OLD_HAPPY, "There. Sharp as the day it was forged, and the sapphires set it off nicely. Fit for a king!")
            goto("return")

        label("bare")
            npc(ChatAnim.OLD_NORMAL, "There, sharp as the day it was forged. The hilt is still missing its stones, mind. Three sapphires, by the look of the settings.")
            goto("return")

        label("return")
            npc(ChatAnim.OLD_NORMAL, "I've an old trick of my tribe that can send you straight back to Keldagrim, if you like. Once only, mind.")
            options(
                DialogueOption("teleport", "Return to Keldagrim immediately.", skipPlayer = true),
                DialogueOption("stay", "I'll stay here for now.")
            )

        label("teleport")
            exec { player, _ -> TheGiantDwarfListeners.thurgoReturn(player) }

        label("stay")
            npc(ChatAnim.OLD_NORMAL, "As you like. It's a long walk, though.")
    }
}

/** A company's secretary: ore orders until the director will see you. */
class SecretaryDialogue(private val company: TheGiantDwarf.Company) : DwarfDialogue() {
    override fun addConversation() {
        val p = player!!
        val item = getAttribute(p, TheGiantDwarf.ATTR_TASK_ITEM, 0)
        val amount = getAttribute(p, TheGiantDwarf.ATTR_TASK_AMOUNT, 0)
        val order = if (item > 0) "$amount ${getItemName(item).lowercase()}" else "nothing"

        exec { player, _ ->
            val mine = TheGiantDwarf.working(player) == company
            loadLabel(player, when {
                gd(player) < SEE_BLASIDAR -> "closed"
                mine && TradeTasks.hasTask(player) && !TradeTasks.fromDirector(player) -> "task"
                gd(player) >= COMPLETE -> "greet" // minitasks: any secretary has work once the statue stands
                TheGiantDwarf.company(player) != null -> if (TheGiantDwarf.company(player) == company) "member" else "rival"
                !TradeTasks.admits(player, company) -> "barred"
                mine && getAttribute(player, TheGiantDwarf.ATTR_SEC_TASKS, 0) >= TheGiantDwarf.SECRETARY_TASKS -> "director"
                else -> "greet"
            })
        }

        label("closed")
            d("This is the office of the ${company.title}, one of the eight companies of the Consortium. We have no business with you at present.")

        label("member")
            d("Welcome back. The director is in his office, as always.")

        label("rival")
            da("You belong to another company. The ${company.title} has nothing to say to you.")

        label("barred")
            d(if (company == TheGiantDwarf.Company.YELLOW_FORTUNE) "The Yellow Fortune employs only women. Try one of the other companies." else "The Brown Engine employs only men. Try one of the other companies.")

        label("greet")
            d("This is the office of the ${company.title}. What do you want?")
            options(
                DialogueOption("ask", "Is there anything I can help you with?", optionIf = { player, _ -> !TradeTasks.hasTask(player) || TheGiantDwarf.working(player) != company }),
                DialogueOption("ask", "Do you have another task for me?", optionIf = { player, _ -> TradeTasks.hasTask(player) && TheGiantDwarf.working(player) == company }),
                DialogueOption("about", "Tell me about the ${company.title}."),
                DialogueOption("bye", "Nothing.")
            )

        label("about")
            d("We are one of the eight mining companies that make up the Consortium, which has governed Keldagrim since the days of King Alvis. We buy ore, we sell metal, and we vote.")
            d("Those who prove useful to us may come to the director's notice. Those who do not, do not.")

        label("bye")
            d("Then do not waste the company's time.")

        label("ask")
            exec { player, _ ->
                if (gd(player) < COMPLETE && TheGiantDwarf.working(player) != null && TheGiantDwarf.working(player) != company) loadLabel(player, "switch")
                else { TradeTasks.drop(player); TradeTasks.offer(player, company, false) }
            }
            goto("offer")

        label("switch")
            d("Our records say you have been working for the ${TheGiantDwarf.working(p)?.title ?: "another company"}. If you work for us, you start from the bottom, and they will not have you back at the top either.")
            options(
                DialogueOption("switched", "I'll work for the ${company.title}."),
                DialogueOption("bye", "Then I'll stay where I am.")
            )

        label("switched")
            exec { player, _ -> TradeTasks.switchTo(player, company); TradeTasks.offer(player, company, false) }
            goto("offer")

        label("offer")
            d("The company has an order to fill. We need ${TradeTasks.offered(p)}, within ${TheGiantDwarf.TASK_MINUTES} minutes. Will you take it?")
            options(
                DialogueOption("take", "I'll take it."),
                DialogueOption("leave", "No, not that one.")
            )

        label("take")
            exec { player, _ -> TradeTasks.accept(player, company, false) }
            d("Good. Bring it to me here. All of it, and on time, or the order goes elsewhere.")

        label("leave")
            exec { player, _ -> TradeTasks.clearOffer(player) }
            d("Then ask again when you want something else. Orders change by the minute here.")

        label("task")
            exec { player, _ ->
                loadLabel(player, when {
                    TradeTasks.late(player) -> "late"
                    Batching.held(player, item) >= amount -> "deliver"
                    else -> "remind"
                })
            }

        label("remind")
            d("You were to bring $order. I do not see it.")
            options(
                DialogueOption("wait", "I'm working on it."),
                DialogueOption("another", "Do you have another task for me?")
            )

        label("wait")
            da("Work faster.")

        label("another")
            exec { player, _ -> TradeTasks.drop(player); TradeTasks.offer(player, company, false) }
            goto("offer")

        label("late")
            exec { player, _ -> TradeTasks.drop(player) }
            da("You are too late. That order went to another company. If you want to be trusted here, be on time.")

        label("deliver")
            exec { player, _ -> if (!TradeTasks.deliver(player)) loadLabel(player, "remind") }
            dh("${TradeTasks.last(p)}, all there. The company pays its debts.")
            exec { player, _ -> if (gd(player) < COMPLETE && getAttribute(player, TheGiantDwarf.ATTR_SEC_TASKS, 0) >= TheGiantDwarf.SECRETARY_TASKS) loadLabel(player, "director") }
            d("Ask me when you want another task.")

        label("director")
            d("I'm afraid I have no more work to offer you. You have done well by the ${company.title}.")
            d("You should speak directly to the director. He is in the office behind me.")
    }
}

/** A company's director: bar orders until he trusts you, then the company, then the statue's head. */
class DirectorDialogue(private val company: TheGiantDwarf.Company) : DwarfDialogue() {
    override fun addConversation() {
        val p = player!!
        val item = getAttribute(p, TheGiantDwarf.ATTR_TASK_ITEM, 0)
        val amount = getAttribute(p, TheGiantDwarf.ATTR_TASK_AMOUNT, 0)
        val order = if (item > 0) "$amount ${getItemName(item).lowercase()}" + (if (amount > 1) "s" else "") else "nothing"

        exec { player, _ ->
            val mine = TheGiantDwarf.working(player) == company
            loadLabel(player, when {
                gd(player) >= COMPLETE && TheGiantDwarf.company(player) != company -> "stranger"
                gd(player) >= COMPLETE -> if (mine && TradeTasks.hasTask(player) && TradeTasks.fromDirector(player)) "task" else "after"
                TheGiantDwarf.company(player) == company -> if (gd(player) >= MEETING) "agreed" else "member"
                TheGiantDwarf.company(player) != null -> "stranger"
                !mine || getAttribute(player, TheGiantDwarf.ATTR_SEC_TASKS, 0) < TheGiantDwarf.SECRETARY_TASKS -> "stranger"
                TradeTasks.hasTask(player) && TradeTasks.fromDirector(player) -> "task"
                getAttribute(player, TheGiantDwarf.ATTR_DIR_TASKS, 0) >= TheGiantDwarf.DIRECTOR_TASKS -> "trusted"
                else -> "greet"
            })
        }

        label("stranger")
            d("I am the director of the ${company.title}, and I do not know you. If you have business with the company, see my secretary.")

        label("greet")
            d("So you are the human my secretary speaks of. The ${company.title} can always use reliable hands. What is it?")
            options(
                DialogueOption("ask", "Do you have any more tasks for me?"),
                DialogueOption("bye", "Nothing, director.")
            )

        label("bye")
            d("Then let me get back to my ledgers.")

        label("ask")
            exec { player, _ -> TradeTasks.offer(player, company, true) }
            d("I deal in metal, not ore. The company needs ${TradeTasks.offered(p)}, within ${TheGiantDwarf.TASK_MINUTES} minutes. Will you take it?")
            options(
                DialogueOption("take", "I'll take it."),
                DialogueOption("leave", "No, I can't do that one.")
            )

        label("take")
            exec { player, _ -> TradeTasks.accept(player, company, true) }
            d("Good. The Blast Furnace is down the east ladder if you need one. Bring the bars to me.")

        label("leave")
            exec { player, _ -> if (TradeTasks.declineDirector(player) && gd(player) < COMPLETE) loadLabel(player, "demoted") }
            dt("Hm. Ask again when you are ready to work.")

        label("demoted")
            da("You turn down a great deal of work for someone who wants my trust. Go back to my secretary and show me you still mean it.")

        label("task")
            exec { player, _ ->
                loadLabel(player, when {
                    TradeTasks.late(player) -> "late"
                    Batching.held(player, item) >= amount -> "deliver"
                    else -> "remind"
                })
            }

        label("remind")
            d("I asked you for $order. Where is it?")
            options(
                DialogueOption("wait", "I'm working on it."),
                DialogueOption("another", "Do you have any more tasks for me?")
            )

        label("wait")
            da("Then work.")

        label("another")
            exec { player, _ -> TradeTasks.drop(player); if (TradeTasks.declineDirector(player) && gd(player) < COMPLETE) loadLabel(player, "demoted") }
            goto("ask")

        label("late")
            exec { player, _ -> TradeTasks.drop(player) }
            da("Too late. I bought it from the Trade Octagon at twice the price. Do better.")

        label("deliver")
            exec { player, _ -> if (!TradeTasks.deliver(player)) loadLabel(player, "remind") }
            dh("${TradeTasks.last(p)}. Good metal, and on time. The company pays its debts.")
            exec { player, _ -> if (gd(player) < COMPLETE && getAttribute(player, TheGiantDwarf.ATTR_DIR_TASKS, 0) >= TheGiantDwarf.DIRECTOR_TASKS) loadLabel(player, "trusted") }
            d("I may have more for you. Ask.")

        label("trusted")
            d("You have been useful to this company. Have you ever considered joining the ${company.title}? We do not ask outsiders often.")
            options(
                DialogueOption("join", "I'd like to officially join your company."),
                DialogueOption("nojoin", "I'll think about it.")
            )

        label("nojoin")
            d("Do not think too long.")

        label("join")
            exec { player, _ -> TradeTasks.join(player, company) }
            dh("Then it is done. Welcome to the ${company.title}. Serve the company and the company will serve you.")
            player("I will not disappoint you.")
            exec { player, _ -> if (gd(player) == CONSORTIUM) loadLabel(player, "member") }

        label("member")
            dh("Come in, come in my friend! What can the ${company.title} do for one of its own?")
            options(
                DialogueOption("sent", "Blasidar the sculptor has sent me.", optionIf = { player, _ -> gd(player) == CONSORTIUM }),
                DialogueOption("bye2", "Nothing for now.")
            )

        label("bye2")
            d("My door is open to you.")

        label("sent")
            d("The statue! Yes. Eight directors and one head, and every one of us thinks it should be his own. The Red Axe most of all. We have argued for weeks.")
            dt("The others will not listen to me alone. But if an outsider stood up at the meeting, the one who is rebuilding the statue... What would you say, if they asked you whose head it should be?")
            options(
                DialogueOption("support", "I would support you."),
                DialogueOption("unsure", "I'm not sure.")
            )

        label("unsure")
            d("Then be sure, and come back.")

        label("support")
            dh("Ha! Then we have them. You will stand with the ${company.title} at the meeting?")
            options(
                DialogueOption("long", "Yes! Long live the ${company.title}!"),
                DialogueOption("unsure", "Let me think about it.")
            )

        label("long")
            exec { player, _ -> TheGiantDwarf.setStage(player, MEETING) }
            dh("Long live the ${company.title}! Go to Commander Veldaban at the Black Guard's headquarters in Keldagrim-West. He escorts outsiders to the meeting.")

        label("agreed")
            d("Commander Veldaban will bring you to the meeting. Black Guard headquarters, Keldagrim-West. Do not be late!")

        label("after")
            dh("There he stands over the Kelda, with my head on his shoulders! The ${company.title} will not forget what you did.")
            options(
                DialogueOption("ask", "Do you have any more tasks for me?"),
                DialogueOption("bye", "Long live the ${company.title}!")
            )
    }
}

class TradeRefereeDialogue : DwarfDialogue() {
    override fun addConversation() {
        val p = player!!
        val work = TheGiantDwarf.working(p)
        val joined = TheGiantDwarf.company(p)
        val sec = getAttribute(p, TheGiantDwarf.ATTR_SEC_TASKS, 0)
        val dir = getAttribute(p, TheGiantDwarf.ATTR_DIR_TASKS, 0)

        label("start")
            d("Order on the trading floor! ...Oh, a human. I am the Trade Referee. I see that the companies trade fairly in the Octagon.")
            options(
                DialogueOption("octagon", "What is the Trade Octagon?"),
                DialogueOption("companies", "Tell me about the companies."),
                DialogueOption("standing", "How do I stand with the companies?"),
                DialogueOption("bye", "I'll leave you to it.")
            )

        label("octagon")
            d("Eight sides, eight companies. Their traders buy and sell ore and metal here, and I rule on every disputed deal. It has been so since King Alvis founded the Consortium.")

        label("companies")
            d("The Red Axe, the Purple Pewter, the Yellow Fortune, the Blue Opal, the Green Gemstone, the White Chisel, the Silver Cog and the Brown Engine. Their offices are all around this floor.")
            d("An outsider wins a company's trust through its secretary: ore, delivered on time. Then the director: bars. Then, perhaps, a place in the company. The Yellow Fortune takes only women, the Brown Engine only men, and the Red Axe takes no one.")

        label("standing")
            d(when {
                joined != null -> "You are a member of the ${joined.title}. Its director will hear you."
                work == null -> "You stand nowhere. No company has had a single delivery from you. Speak to a secretary."
                sec < TheGiantDwarf.SECRETARY_TASKS -> "You work for the ${work.title}: $sec of ${TheGiantDwarf.SECRETARY_TASKS} orders filled for its secretary. Fill the rest and the director will see you."
                dir < TheGiantDwarf.DIRECTOR_TASKS -> "The ${work.title}'s director is dealing with you himself: $dir of ${TheGiantDwarf.DIRECTOR_TASKS} orders filled. Fill the rest and you will be trusted."
                else -> "The ${work.title} trusts you. Ask its director for a place in the company."
            })

        label("bye")
            d("Mind the traders. They do not look where they are going.")
    }
}

/**
 * Reldo on the Imcando, for the axe's errand: his own lines from The Knight's Sword (ReldoDialogue), offered beside
 * his usual talk whenever the king's axe needs a smith, without moving that quest's stage.
 */
class ReldoImcandoDialogue : DialogueLabeller() {
    override fun addConversation() {
        label("start")
            options(
                DialogueOption("usual", "Hello stranger.", skipPlayer = true),
                DialogueOption("imcando", "Ask about Imcando dwarves.", spokenText = "What do you know about Imcando dwarves?")
            )

        label("usual")
            exec { player, npc -> closeDialogue(player); player.dialogueInterpreter.open(npc.id, npc) }

        label("imcando")
            npc(ChatAnim.THINKING, "The Imcando dwarves, you say?")
            npc("Ah yes... for many hundreds of years they were the world's most skilled smiths. They used secret smithing knowledge passed down from generation to generation.")
            npc(ChatAnim.SAD, "Unfortunately, about a century ago, the once thriving race was wiped out during the barbarian invasions of that time.")
            player(ChatAnim.ASKING, "So are there any Imcando left at all?")
            npc("I believe a few of them survived, but with the bulk of their population destroyed their numbers have dwindled even further.")
            npc("I believe I remember a couple living in Asgarnia near the cliffs on the Asgarnian southern peninusla, but they DO tend to keep to themselves.")
            npc("They tend not to tell people that they're the descendants of the Imcando, which is why people think that the tribe has died out totally, but you may well have more luck talking to them if")
            npc(ChatAnim.HAPPY, "you could try taking them some redberry pie. They REALLY like redberry pie.")
    }
}

/** The library's assistant (0), a dwarven reader (1) and a human one (2). */
class LibraryFolkDialogue(private val who: Int) : DwarfDialogue() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, when (who) { 0 -> "assistant"; 1 -> "dwarf"; else -> "human" }) }

        label("assistant")
            player(ChatAnim.FRIENDLY, "Hello. Do you work here?")
            dt("I shelve, I dust and I fetch for the Librarian. If it is a book you want, ask him: he knows where everything is. I only know where everything was.")
            player(ChatAnim.ASKING, "What about the top shelves?")
            d("Nobody has dusted those since the Age of Kings. You would have to climb, and not with a full pack on your back.")

        label("dwarf")
            player(ChatAnim.FRIENDLY, "What are you reading?")
            da("The Consortium's trade ledgers for the last forty years, and I would get through them faster without interruptions.")

        label("human")
            player(ChatAnim.FRIENDLY, "Another human! What brings you to Keldagrim?")
            npc(ChatAnim.FRIENDLY, "The books, of course. The dwarves kept records all through the God Wars, down here where nobody could burn them. I may never leave.")
            npc(ChatAnim.LAUGH, "Though I do keep hitting my head on the door frames.")
    }
}
