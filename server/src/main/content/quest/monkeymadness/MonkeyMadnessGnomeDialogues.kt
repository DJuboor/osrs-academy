package content.quest.monkeymadness

import content.data.Quests
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_REINITIALISED
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_TRAINED
import content.quest.monkeymadness.MonkeyMadness.Companion.BOAT
import content.quest.monkeymadness.MonkeyMadness.Companion.COMPLETE
import content.quest.monkeymadness.MonkeyMadness.Companion.CRASH_ISLAND
import content.quest.monkeymadness.MonkeyMadness.Companion.DISMISSED
import content.quest.monkeymadness.MonkeyMadness.Companion.FLIGHT_CLEARED
import content.quest.monkeymadness.MonkeyMadness.Companion.GLOUGHS_FEE
import content.quest.monkeymadness.MonkeyMadness.Companion.HANGAR
import content.quest.monkeymadness.MonkeyMadness.Companion.HAVE_ORDERS
import content.quest.monkeymadness.MonkeyMadness.Companion.LUMDO_REFUSED
import content.quest.monkeymadness.MonkeyMadness.Companion.REINITIALISED
import content.quest.monkeymadness.MonkeyMadness.Companion.SHIPYARD_DONE
import content.quest.monkeymadness.MonkeyMadness.Companion.STARTED
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The gnome side of Monkey Madness: King Narnode (reached through the Grand Tree's listener once that quest is done),
 * the shipyard worker at the gate and G.L.O. Caranock, Daero on the Grand Tree and in the hangar, Glough's fee, Waydar
 * in the hangar and on Crash Island, Lumdo and his boat. Lines are the OSRS transcript. The scenes between them (the
 * shipyard, the plotters) are chathead sequences, since nothing in this cache is varbit-driven.
 */
class MonkeyMadnessGnomeDialogues : InteractionListener {
    override fun defineListeners() {
        on(NPCs.GLO_CARANOCK_1427, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CaranockDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.DAERO_1407, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, if (node.location.regionId == MonkeyMadnessListeners.HANGAR_REGION) DaeroHangarDialogue() else DaeroDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.WAYDAR_1408, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, WaydarHangarDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.WAYDAR_1409, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, WaydarCrashIslandDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.LUMDO_1419, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, LumdoDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.LUMDO_1788, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, LumdoAtollDialogue(), node as NPC)
            return@on true
        }
        on(Items.NARNODES_ORDERS_4005, IntType.ITEM, "read") { player, _ ->
            sendDialogue(player, "The orders are written in strange glyphs you cannot read.")
            return@on true
        }
    }

    companion object {
        fun him(player: Player) = if (player.isMale) "him" else "her"
        fun he(player: Player) = if (player.isMale) "he" else "she"
        fun His(player: Player) = if (player.isMale) "He is" else "She is"
    }
}

/** King Narnode once The Grand Tree is done: the quest's start, its reports, and the reward. */
class KingNarnodeMonkeyMadnessDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            when {
                stage == 0 && !MonkeyMadness.canStart(player) -> loadLabel(player, "not_ready")
                stage == 0 && getAttribute(player, "mm:declined", false) -> loadLabel(player, "declined")
                stage == 0 -> loadLabel(player, "start")
                stage == STARTED -> loadLabel(player, "started")
                stage == SHIPYARD_DONE -> loadLabel(player, "report")
                stage == HAVE_ORDERS && !inInventory(player, Items.NARNODES_ORDERS_4005) -> loadLabel(player, "lost_orders")
                stage < DISMISSED -> loadLabel(player, "in_progress")
                stage == DISMISSED -> loadLabel(player, "finale")
                !getAttribute(player, ATTR_TRAINED, false) -> loadLabel(player, "training")
                else -> loadLabel(player, "complete")
            }
        }

        label("not_ready")
            npc("Adventurer! It is good to see you again.")
            player("And you too, King. How fares the tree?")
            npc("The tree? It is fine, as it has always been since we foiled Glough's plans. I may yet have need of you, but first King Bolren of the Tree Gnome Village has troubles of his own. Lend him your aid.")

        label("start")
            npc("Adventurer! It is good to see you again.")
            player("And you too, King. How fares the tree?")
            npc("The tree? It is fine, as it has always been since we foiled Glough's plans.")
            player("Good. What ever did happen to Glough?")
            npc("Oh, I forced him to resign. I have now appointed a new Head Tree Guardian, Daero. He is learning quickly and serves me well.")
            player("King, you look worried. Is anything the matter?")
            npc("Nothing in particular ... Well actually, yes - there is.")
            player("What is it?")
            npc("Well, do you remember Glough's ship building facilities in Karamja?")
            player("Yes, they were on the eastern coast. What of them?")
            npc("After you defeated Glough's demon I sent an envoy of my Royal Guard, the 10th squad, to oversee the decommission of the shipyard. They were ordered to use force if necessary.")
            player("I see ... Were they successful?")
            npc("I ... I don't know. I have heard nothing from them. I do not even know if they reached the shipyard!")
            player("It is a long way...")
            npc("But I need to know what happened. These are elite soldiers - their disappearance cannot simply be ignored. I cannot wait any longer.")
            npc("And so I ask you: would you visit Glough's old shipyard in Karamja and find out if the 10th squad ever managed to reach?")
            goto("ask")

        label("declined")
            npc("Are you ready to investigate the shipyard for me?")
            player("What do I have to do?")
            npc("Go to Glough's old shipyard on the eastern coast of Karamja. Find out what happened to the 10th squad of my Royal Guard.")
            npc("As I said, they were sent to oversee the decommission of the ship building facilities, but I have heard nothing from them.")
            goto("ask")

        label("ask")
            options(DialogueOption("yes", "Yes.", "Ok, I'll do it."), DialogueOption("no", "No.", "I'm afraid I am too busy right now."), title = "Start the Monkey Madness quest?")

        label("yes")
            exec { player, _ -> startQuest(player, Quests.MONKEY_MADNESS); removeAttribute(player, "mm:declined"); addItemOrDrop(player, Items.GNOME_ROYAL_SEAL_4004) }
            item(Item(Items.GNOME_ROYAL_SEAL_4004), "Narnode hands you a copy of the Royal Seal.")
            npc("Thank you very much. You may need this Royal Seal to identify yourself as my envoy.")
            npc("Please report to me as soon as you have any information.")
            line("Monkey Madness: Chapter 1", "", "In which our hero finds themselves drawn back into", "Glough's web of deception and deceit.")

        label("no")
            exec { player, _ -> setAttribute(player, "mm:declined", true) }
            npc("As you wish. Return to me when you have the time.")

        label("started")
            npc("Welcome back, adventurer.")
            options(DialogueOption("what", "What am I meant to do?"), DialogueOption("travel", "How did the 10th squad travel?"),
                DialogueOption("lost_seal", "I've lost the Royal Seal.", optionIf = { p, _ -> !inInventory(p, Items.GNOME_ROYAL_SEAL_4004) }),
                DialogueOption("later", "I'll be back later."))
        label("what")
            npc("Go to Glough's old shipyard on the eastern coast of Karamja. Find out what happened to the 10th squad of my Royal Guard.")
            npc("As I said, they were sent to oversee the decommission of the ship building facilities, but I have heard nothing from them.")
            goto("started")
        label("travel")
            npc("They would have each flown a Gnome Glider.")
            goto("started")
        label("lost_seal")
            npc("Then take another. It is only a copy, but guard it: it speaks with my authority.")
            exec { player, _ -> addItemOrDrop(player, Items.GNOME_ROYAL_SEAL_4004) }
            item(Item(Items.GNOME_ROYAL_SEAL_4004), "Narnode hands you another copy of the Royal Seal.")
        label("later")

        label("report")
            npc("Welcome back, adventurer.")
            player("Hello. I investigated the shipyard.")
            npc("Thank you for doing this. What did you find?")
            player("I met a Gnome who goes by the name of Caranock. Do you recognise it?")
            npc("The name sounds a little familiar, but it is nobody I know personally.")
            player("He calls himself a Gnome Liaison Officer. He seemed a little... odd")
            npc("Never mind that - did you find anything out about my 10th squad?")
            player("Caranock suggested they were blown off course by extreme southern winds.")
            npc("Do you believe him?")
            player("I don't have any other information right now.")
            npc("Very well. I will now prepare some orders. You must convey them to my new High Tree Guardian, Daero.")
            exec { player, _ -> sendMessage(player, "Narnode begins to write strange glyphs on a scroll of paper."); addItemOrDrop(player, Items.NARNODES_ORDERS_4005); MonkeyMadness.setStage(player, HAVE_ORDERS) }
            item(Item(Items.NARNODES_ORDERS_4005), "Narnode hands you some handwritten orders.")
            player("Where will I find Daero?")
            npc("You will find him attending to business somewhere on the Grand Tree.")

        label("lost_orders")
            player("Excuse me...")
            npc("Yes, adventurer?")
            player("You know those orders you gave me -")
            npc("You've lost them?")
            player("Yes - how did you know?")
            npc("Oh, it often happens. Luckily I had the foresight to write in a secret code on self-destructing paper.")
            npc("Here, take a another.")
            exec { player, _ -> sendMessage(player, "Narnode begins to write strange glyphs on a scroll of paper."); addItemOrDrop(player, Items.NARNODES_ORDERS_4005) }
            item(Item(Items.NARNODES_ORDERS_4005), "Narnode hands you some handwritten orders.")

        label("in_progress")
            npc("How goes the mission?")
            player("I'm still working on it...")

        label("finale")
            player("King Narnode!")
            npc("Yes? How is the mission going ... it has been quite some time since I sent you on your way.")
            player("It's over - it's finally over.")
            npc("What do you mean 'over'?")
            player("I mean 'finished.'")
            npc("Yes, alright. Report on what happened.")
            player("With all due respect sir, if I told you, you would not believe me. I expect Sergeant Garkor will be sending you a full report soon enough.")
            npc("And what of my 10th squad?")
            player("They all live - we suffered no casualties.")
            npc("'We', ${player!!.username}?")
            player("I, uh, I'm part of the 10th squad now. I even have the sigil.")
            item(Item(Items.TENTH_SQUAD_SIGIL_4035), "You show King Narnode your sigil.")
            npc("Well, now. It appears I cannot argue with that. Garkor obviously thinks highly of you, as do I.")
            npc("No service such as what you have done for me goes unrewarded in my kingdom. I personally made a visit to the Royal Treasury to withdraw your reward.")
            item(Item(Items.DIAMOND_1601), Item(Items.COINS_995), "King Narnode hands you a huge stack of gold coins and several diamonds!")
            exec { player, _ -> finishQuest(player, Quests.MONKEY_MADNESS) }

        label("training")
            npc("So you're officially a member of the 10th squad then?")
            player("I suppose so...")
            npc("Well then you had better sign up for training.")
            player("Training?")
            npc("Yes. All members of the Royal Guard must complete a mandatory training programme.")
            player("Where do I sign up for this?")
            npc("The High Tree Guardian Daero is in charge of the training programme. You should know where to find him by now.")

        label("complete")
            player("Hello there, King Narnode.")
            npc("Good of you to stop by, human.")
            player("How fares the kingdom today?")
            npc("Everything seems fine, as far as I can tell... I will let you know if there is any trouble.")
    }
}

/** The shipyard worker at the gate, during Chapter 1: the Royal Seal gets you in. */
class ShipyardWorkerSealDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Hey you! What are you up to?")
        player("I'm trying to open the gate!")
        npc("I can see that! Why?")
        player("I am on a special mission for King Narnode of the Gnomes.")
        npc("Narnode? I don't believe you. He wouldn't send a human!")
        player("Well, he did...")
        npc("Tough.")
        exec { player, _ -> if (!inInventory(player, Items.GNOME_ROYAL_SEAL_4004)) loadLabel(player, "end") }
        player("Look, I have the Gnome Royal Seal.")
        item(Item(Items.GNOME_ROYAL_SEAL_4004), "You show the shipyard worker the Royal Seal.")
        npc("Wow. I haven't seen one of these since...")
        player("Since when?")
        npc("... since Glough used to visit.")
        npc("Anyway. Please step inside, ${if (player!!.isMale) "Sir" else "Miss"}.")
        exec { player, _ -> content.quest.grandtree.GrandTreeListeners.openShipyardGate(player) }
        label("end")
    }
}

/** G.L.O. Caranock at the shipyard: knows nothing, absolutely nothing. */
class CaranockDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            loadLabel(player, when { stage == STARTED -> "investigate"; stage >= SHIPYARD_DONE && stage < COMPLETE -> "again"; else -> "other" })
        }

        label("investigate")
            player("Hello!")
            npc("Who are you? Did Glough send you?")
            player("Glough? No. He has been forced to resign by the King.")
            npc("Forced to resign??")
            player("He was plotting to start a war between Gnomes and humankind.")
            player("Anyway, I am here on a separate mission. I am investigating the mysterious disappearance of the 10th squad of King Narnode's Royal Guard. They were to carry out some work in the area.")
            npc("Royal Guard? I know nothing about them. Absolutely nothing.")
            player("You have no idea why they mysteriously disappeared?")
            npc("None whatsoever. What were they here to do?")
            player("They were to oversee the decommission of the shipyard.")
            npc("Decommission the shipyard... I see. Well, we have had some seriously strong southerly winds of late. They may have been blown off course during flight.")
            npc("I shall personally see to the decommission. You should report to the King immediately.")
            exec { player, _ -> MonkeyMadness.setStage(player, SHIPYARD_DONE) }

        label("again")
            npc("Why are you still here? You should report immediately to the King!")

        label("other")
            player("Hello!")
            npc("Who are you? Did Glough send you?")
            player("No. I'm just looking around.")
            npc("Then look elsewhere. This is a working shipyard.")
    }
}

/** Daero on the Grand Tree: the orders, the briefing, the blindfold; afterwards the way back to the hangar and the training. */
class DaeroDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            when {
                stage < HAVE_ORDERS -> loadLabel(player, "intro")
                stage == HAVE_ORDERS && getAttribute(player, "mm:daero-met", false) -> loadLabel(player, "orders_again")
                stage == HAVE_ORDERS -> loadLabel(player, "intro")
                stage < COMPLETE -> loadLabel(player, "return")
                !getAttribute(player, ATTR_TRAINED, false) -> loadLabel(player, "post_menu")
                else -> loadLabel(player, "post_menu")
            }
        }

        label("intro")
            player("Are you Daero?")
            npc("Indeed I am - and you are?")
            player("I am an adventurer. I am currently in the service of your King.")
            npc("I see. You must be the individual who helped defeat my predecessor Glough. I hope you'll find me a more honest replacement.")
            exec { player, _ -> if (MonkeyMadness.stage(player) < HAVE_ORDERS) loadLabel(player, "end") else { setAttribute(player, "mm:daero-met", true); loadLabel(player, "orders_again") } }
        label("orders_again")
            player("I have been asked to give you orders from King Narnode.")
            npc("Well hand them over here then.")
            exec { player, _ -> if (!inInventory(player, Items.NARNODES_ORDERS_4005)) loadLabel(player, "no_orders") }
            exec { player, _ -> removeItem(player, Item(Items.NARNODES_ORDERS_4005, 1)) }
            item(Item(Items.NARNODES_ORDERS_4005), "You hand King Narnode's orders to Daero.")
            npc("It is written in an old military code. Bear with me whilst I decode this.")
            exec { player, _ -> sendMessage(player, "Daero begins decoding the orders.") }
            npc("I hope you feel like a quest adventurer ...")
            player("Why is that?")
            npc("... because you are going to get one.")
            player("Tell me what the orders say!")
            npc("Given your recent performance of uncovering and neutralising a threat at the very extremes of the Gnome hierarchy, the King has decreed that you are to undertake a reconnaisance mission.")
            player("Where to?")
            npc("You are to be taken far to the south of Karamja, further than any Gnome has purposely travelled before. You are to investigate Caranock's claim that Garkor's squad were blown off course.")
            npc("You must really have impressed the King in the past.")
            goto("menu")

        label("no_orders")
            player("However, I appear to have lost them...")
            npc("Well you'd better retrieve them as soon as possible. Our enemies may extract sensitive information from them.")
            goto("end")

        label("menu")
            options(DialogueOption("journey", "Talk about the journey..."), DialogueOption("squad", "Talk about the 10th squad..."),
                DialogueOption("caranock", "Talk about Caranock"), DialogueOption("leave", "Leave...", "Let us go then."))
        label("journey")
            options(DialogueOption("south", "What lies to the south of Karamja?"), DialogueOption("how", "How will I travel?"),
                DialogueOption("coming", "Are you coming with me?"), DialogueOption("menu", "Return to previous menu", skipPlayer = true))
        label("south")
            npc("We do not know. Initial reports spoke of a large atoll populated by monkeys.")
            player("Monkeys? Like on Karamja?")
            npc("From what I have heard, not quite like those monkeys...")
            goto("journey")
        label("how")
            npc("It is my responsibility to make arrangements for your mission. We will shortly visit a colleague of mine who will be accompanying you.")
            goto("journey")
        label("coming")
            npc("I am afraid not. I must remain here to safeguard the Grand Tree. I will assign a Gnome agent to travel with you.")
            goto("journey")
        label("squad")
            options(DialogueOption("why_squad", "Why did the King send a squad of the Royal Guard?"), DialogueOption("garkor", "Who is Garkor?"),
                DialogueOption("famous", "Why are the 10th squad so famous?"), DialogueOption("menu", "Return to previous menu", skipPlayer = true))
        label("why_squad")
            npc("The Royal Guard is composed of particularly elite soldiers who have proven themselves in battle. They are duty bound to protect the Grand Tree its King and his interests.")
            npc("In the face of danger, they can more than take care of themselves.")
            player("So the King worries we have come across an equally formidable foe?")
            npc("He worries about this, yes.")
            goto("squad")
        label("garkor")
            npc("Sergeant Garkor holds the command of the 10th squad. As a soldier, he is extremely able. If his men are in trouble, he will be tirelessly working to save them.")
            npc("You should aim to make contact with him.")
            goto("squad")
        label("famous")
            npc("They are, as you humans might say, the best of the best. As well as Sergeant Garkor, they have in their company a High Mage, two sappers and battle hardened foot soldiers.")
            player("What is a sapper?")
            npc("You might consider the role as that of an engineer. Or perhaps of a munitions expert.")
            goto("squad")
        label("caranock")
            options(DialogueOption("who_c", "Who is Caranock?"), DialogueOption("glo", "What is a Gnome Liaison Officer?"),
                DialogueOption("unsure", "I'm not so sure about Caranock..."), DialogueOption("menu", "Return to previous menu", skipPlayer = true))
        label("who_c")
            npc("I have never heard of him. According to the report you made to the King, he is the Gnome Liaison Officer at the eastern Karamja shipyard.")
            goto("caranock")
        label("glo")
            npc("It was a position Glough introduced. Gnome Liaison Officers are in general responsible for coordinating activities between Gnomes and other beings in our remote operations.")
            goto("caranock")
        label("unsure")
            npc("In what way?")
            player("I do not know. He just seemed a little suspicious. He was very keen to see me leave.")
            npc("I do not know him; he is from before my time. Glough would presumably have hand picked him.")
            goto("caranock")
        label("leave")
            npc("I must first introduce you to a colleague of mine who will be accompanying you on your mission.")
            options(DialogueOption("who", "Who is it?"), DialogueOption("alone", "I work better on my own..."))
        label("who")
            npc("His name is Flight Commander Waydar.")
            goto("blindfold")
        label("alone")
            npc("Tough. You will be working with Flight Commander Waydar.")
            goto("blindfold")
        label("blindfold")
            npc("We must go now and meet Waydar. For security reasons I must ask you to wear a blindfold.")
            item(Item(Items.EYE_PATCH_1025), "You wear the blindfold Daero hands you.")
            exec { player, _ -> MonkeyMadnessListeners.toHangar(player, true) }
            goto("end")

        label("return")
            npc("Hello again, adventurer. Would you like to return to the hangar?")
            options(DialogueOption("ret_yes", "Yes", "Yes please."), DialogueOption("ret_no", "No", "Not right now, thanks."))
        label("ret_yes")
            item(Item(Items.EYE_PATCH_1025), "You wear the blindfold Daero hands you.")
            exec { player, _ -> MonkeyMadnessListeners.toHangar(player, false) }
            goto("end")
        label("ret_no")
            npc("Very well. Return to me when you do.")
            goto("end")

        // After the quest: the Royal Guard's training programme, and the hangar once it is taken
        label("post_menu")
            options(DialogueOption("train", "I want to sign up for the training programme.", "Good day, High Tree Guardian.", optionIf = { p, _ -> !getAttribute(p, ATTR_TRAINED, false) }),
                DialogueOption("crash", "I need to return to Crash Island.", optionIf = { p, _ -> getAttribute(p, ATTR_TRAINED, false) }))
        label("train")
            npc("Hello there. I hear your mission is complete.")
            player("News travels quickly on this tree. I expect you also know that I am to be enrolled in the Royal Guard training programme.")
            npc("Indeed I do.")
            player("How long does it take?")
            npc("For you, it should hardly take any time at all.")
            player("Then let us begin.")
            npc("Enthusiasm. I like that. We will first begin with a series of exercises designed to increase your strength and stamina.")
            npc("We then will follow these up by improving your attack and defence techniques.")
            npc("You will improve your strength, stamina, attack and defence, but you may choose what you want to focus on.")
            options(DialogueOption("str", "Focus on increasing strength and stamina...", skipPlayer = true), DialogueOption("att", "Focus on improving attack and defence techniques...", skipPlayer = true))
        label("str")
            exec { player, _ -> train(player, Skills.STRENGTH, Skills.HITPOINTS, Skills.ATTACK, Skills.DEFENCE) }
            line("Several hours later...")
            goto("end")
        label("att")
            exec { player, _ -> train(player, Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS) }
            line("Several hours later...")
            goto("end")
        label("crash")
            npc("You know the routine...")
            item(Item(Items.EYE_PATCH_1025), "You wear the blindfold Daero hands you.")
            exec { player, _ -> MonkeyMadnessListeners.toHangar(player, false) }
        label("end")
    }

    companion object {
        /** 35,000 in the two focused skills and 20,000 in the other two, once: the quest's reward, as listed (quest XP x1). */
        fun train(player: Player, focus1: Int, focus2: Int, other1: Int, other2: Int) {
            if (getAttribute(player, ATTR_TRAINED, false)) return
            setAttribute(player, ATTR_TRAINED, true)
            player.skills.addExperienceAsListed(focus1, 35000.0); player.skills.addExperienceAsListed(focus2, 35000.0)
            player.skills.addExperienceAsListed(other1, 20000.0); player.skills.addExperienceAsListed(other2, 20000.0)
        }
    }
}

/** Daero in the Underground Military Glider Hangar. */
class DaeroHangarDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            when {
                stage >= FLIGHT_CLEARED -> loadLabel(player, "go")
                getAttribute(player, ATTR_REINITIALISED, false) -> loadLabel(player, "done")
                else -> loadLabel(player, "menu")
            }
        }

        label("menu")
            options(DialogueOption("where", "Where is the hangar?"), DialogueOption("leave", "How do I leave?"),
                DialogueOption("later", "How do I return here later?", "How do I return later?"), DialogueOption("reinit", "What is reinitialisation?"))
        label("where")
            npc("We try to ensure the location of the hangar remains a secret. If you must know something, then know that it lies directly beneath the Gnomeball pitch. However, I cannot reveal the location of its entrance.")
        label("leave")
            npc("There is a teleporter round the corner.")
        label("later")
            npc("Come and find me on the Grand Tree. I will probably be at the bar.")
        label("reinit")
            npc("Glough left a code on the facility which periodically needs to be entered if we wish to maintain the supply of power.")
            npc("Without going through this process of reinitiliasation, we cannot power the mechanism which deploys the millitary gliders.")

        label("done")
            npc("Well done, adventurer. You have managed to break Glough's code. Now the process of reinitialisation is complete, you can truly begin your journey into the unknown.")
            player("I've had some practice in the past.")
            npc("You are clearly a human of many talents.")
            npc("Flight Commander Waydar, now that reinitialisation is complete, I order you to fly to the south of Karamja with ${player!!.username}.")
            npc(NPCs.WAYDAR_1408, "Yes sir.")
            npc("You are to safeguard ${MonkeyMadnessGnomeDialogues.him(player!!)} on this potentially dangerous mission.")
            npc(NPCs.WAYDAR_1408, "Understood.")
            npc("${player!!.username}, speak to Waydar when you are ready to leave.")
            npc("And ... good luck.")
            exec { player, _ -> MonkeyMadness.setStage(player, FLIGHT_CLEARED) }

        label("go")
            npc("Speak to Waydar when you are ready to leave.")
    }
}

/** The introduction on arrival in the hangar: Daero presents Waydar, and reinitialisation stands in the way. */
class HangarArrivalDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Welcome, adventurer, to the Underground Military Glider Hangar.")
        player("Wow! Why would Gnomes need such a place?")
        npc("We do not, if the truth be told. This hangar was part of Glough's contingency planning. Had the attacks by land and sea failed, he would have turned to air.")
        npc("It is fortunate indeed that you managed to expose him. The military gliders in this hangar are a prototype for a much refined version of the standard variety we currently use.")
        npc("Let me introduce you to Flight Commander Waydar.")
        npc("Flight Commander Waydar, I would like you to meet ${player!!.username}.")
        npc(NPCs.WAYDAR_1408, "Greetings High Tree Guardian.")
        npc(NPCs.WAYDAR_1408, "And greetings to you too, visitor.")
        npc("Not just any old visitor Waydar; this is the person who exposed Glough and defeated his demon.")
        npc(NPCs.WAYDAR_1408, "I see. Well, there are no more demons left here.")
        npc("Quite. ${MonkeyMadnessGnomeDialogues.His(player!!)} now on a secret mission for the King.")
        npc("As you know, the 10th squad went missing during their mission to decommission the eastern shipyard of Karamja.")
        npc("We still do not know what happened, but evidence suggests they were blown far off course to the south.")
        npc(NPCs.WAYDAR_1408, "Their standard gliders must have fallen prey to the tropical weather.")
        npc("When reinitialisation has been completed, you are to fly to the south of Karamja with ${player!!.username} and accompany ${MonkeyMadnessGnomeDialogues.him(player!!)} on the mission.")
        npc(NPCs.WAYDAR_1408, "We are no closer to reinitialising sir - the code is too hard. It is likely the only person who could do it is Glough.")
        npc("That Gnome is never stepping foot in this hangar again. He always was and still is a menace. Do you understand me?")
        npc(NPCs.WAYDAR_1408, "Yes sir.")
        npc("Very well. Notify me when you have managed to reinitialise.")
        npc("${player!!.username}, you will have to wait till reinitialisation is complete.")
    }
}

/** Glough in his tree house, while the hangar waits on his code, and after the quest. */
class GloughMonkeyMadnessDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (MonkeyMadness.stage(player) >= COMPLETE) "after" else "fee") }

        label("fee")
            player("Hello?")
            npc("You look frustrated, human.")
            player("I've been told to wait for reinitialisation of the hangar. They mentioned your name.")
            npc("Of course they would. I'm the only one who knows how to do it.")
            player("This is really quite embarrassing, but...")
            npc("Let me guess, you need my help...")
            options(DialogueOption("yes", "Yes, I suppose I do."), DialogueOption("no", "No, I'd rather skin a monkey than take your help!"))
        label("yes")
            npc("I am able to remotely reinitialise...")
            player("But... ?")
            npc("It will cost you...")
            player("How much?")
            npc("Oh... just a measly 200,000 coins. Yes, I think that will do me nicely.")
            exec { player, _ -> if (!inInventory(player, Items.COINS_995, GLOUGHS_FEE)) loadLabel(player, "broke") }
            options(DialogueOption("pay", "Ok then. You win again, Glough."), DialogueOption("outrageous", "That's outrageous!"))
        label("pay")
            exec { player, _ -> if (removeItem(player, Item(Items.COINS_995, GLOUGHS_FEE))) MonkeyMadnessListeners.reinitialise(player) }
            npc("It's been a pleasure doing business with you.")
            player("Indeed. I wish I could say the same for you.")
            goto("end")
        label("outrageous")
            goto("end")
        label("broke")
            player("I don't have that kind of money on me right now.")
            goto("end")
        label("no")
            npc("You don't know how to do that yet!")
            goto("end")

        label("after")
            npc("This isn't the last you'll see of me, human. Mark my words - the monkeys are listening.")
            item(Item(Items.MONKEY_4033), "Whatever could he mean?")
        label("end")
    }
}

/** Flight Commander Waydar in the hangar: his glider to Crash Island once Daero has given the order. */
class WaydarHangarDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            when {
                stage < HANGAR -> loadLabel(player, "unauthorised")
                stage > FLIGHT_CLEARED -> loadLabel(player, "return")
                stage == FLIGHT_CLEARED -> loadLabel(player, "fly")
                getAttribute(player, ATTR_REINITIALISED, false) -> loadLabel(player, "well_done")
                else -> loadLabel(player, "menu")
            }
        }

        label("unauthorised")
            npc("Sorry, I am not authorised to talk to you.")

        label("menu")
            options(DialogueOption("what", "What are military gliders?"), DialogueOption("folded", "Why are the gliders folded against the wall?"),
                DialogueOption("when", "When will reinitialisation be completed?"), DialogueOption("code", "Where is the reinitialisation code?"))
        label("what")
            npc("As Daero said, they are a prototype for a new version of glider. They are reinforced yet are built out of lighter materials. They can fly much faster and for longer.")
        label("folded")
            npc("It is the most compact way to store them. Unfortunately, they will remain like that until they are powered. We can only fully power the hangar when reinitialisation has been completed.")
        label("when")
            npc("I cannot be sure. It is a difficult code; it may happen the next instant - then again it may not.")
            npc("You could even have a go at solving the code yourself.")
        label("code")
            npc("The code must be entered at the red control panel just by the wall over there.")

        label("well_done")
            npc("Well done on breaking the code. You should speak to the High Tree Guardian.")

        label("fly")
            npc("You should stock up well on food before our journey. I can carry only enough provisions for myself.")
            npc("I'd be careful of the local fauna too - I've heard the bite is far worse than any noise they make.")
            npc("Do you wish to fly right now?")
            options(DialogueOption("go", "Yes", "Yes, let's go."), DialogueOption("end", "No", "Not yet. I'll be back later."))
        label("return")
            npc("Shall we return to Crash Island?")
            options(DialogueOption("go", "Yes", "Yes, let's go."), DialogueOption("end", "No", "Not yet. I'll be back later."))
        label("go")
            npc("As you wish.")
            exec { player, _ -> MonkeyMadnessListeners.flyToCrashIsland(player) }
        label("end")
    }
}

/** Waydar on Crash Island: what to do, Lumdo's orders, and the way home. */
class WaydarCrashIslandDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                MonkeyMadness.stage(player) >= BOAT -> "later_menu"
                !getAttribute(player, "/save:mm:landed", false) -> "landed"
                else -> "menu"
            })
        }

        label("landed")
            player("Where are we?")
            npc("I am not sure. We appear to have landed where the 10th squad crashed. The number of gnome gliders is correct. Unfortunately for them, it appears that none of their gliders survived the collision.")
            player("Did our glider survive?")
            npc("Of course.")
            exec { player, _ -> setAttribute(player, "/save:mm:landed", true) }
            goto("menu")

        label("menu")
            options(DialogueOption("now", "What shall we do now?"), DialogueOption("gnome", "Do you recognize the gnome on the beach?"),
                DialogueOption("home", "Can you take me back to your kingdom?"),
                DialogueOption("lumdo", "I cannot convince Lumdo to take us to the island...", optionIf = { p, _ -> MonkeyMadness.stage(p) == LUMDO_REFUSED }))
        label("now")
            npc("During our descent I noticed a large populated island far to the west. I suggest we try and make our way there.")
        label("gnome")
            npc("If I recall correctly, which I probably do, he is Lumdo of the 10th squad. I imagine he has been left to guard their gliders.")
        label("home")
            npc("Let me remind you that we are on a mission for King Narnode. We must attend to this mission.")
            player("My mission involves leaving this island!")
            npc("This is highly irregular.")
            exec { player, _ -> MonkeyMadnessListeners.toStronghold(player) }
            goto("end")

        label("lumdo")
            npc("What is the problem?")
            player("He claims to be under direct orders from Garkor to guard their gliders until the rest return.")
            npc("His zeal in this matter is to be expected. The Royal Guard - in particular the 10th squad - are renowned for their fierce loyalty.")
            player("Can you do anything?")
            npc("I would rather not get involved. My mission is to protect you.")
            player("You must do something!")
            npc("You are becoming tiresome, human. As you wish.")
            npc("Foot soldier Lumdo of the 10th squad.")
            npc(NPCs.LUMDO_1419, "Yes?")
            npc("I am Flight Commander Waydar. I believe you are under direct orders from your Sergeant to guard these gliders?")
            npc(NPCs.LUMDO_1419, "That is correct, Commander.")
            npc("I need not remind you that I outrank Garkor. As of this instant, your orders are to convey the human to the atoll and remain there until ${MonkeyMadnessGnomeDialogues.he(player!!)} needs to return.")
            npc(NPCs.LUMDO_1419, "Garkor will not be pleased!")
            npc("Then he can take up his issues with me personally.")
            player("Waydar! Will you not accompany me to the island?")
            npc("No. After all, somebody has to look after the gliders.")
            player("But it is your mission to protect me!")
            npc("Enough. Return here when you are done.")
            // Meanwhile, far away in Karamja: the shipyard scene
            line("Meanwhile, far away in Karamja...")
            npc(NPCs.FOREMAN_1470, "The workers are getting restless, Caranock.")
            npc(NPCs.GLO_CARANOCK_1427, "I know...")
            npc(NPCs.FOREMAN_1470, "All this talk of Glough being replaced doesn't bode well for ... how shall I put this ... their morale.")
            npc(NPCs.GLO_CARANOCK_1427, "Look, I know.")
            npc(NPCs.FOREMAN_1470, "Those are all men with children to feed. Famished families. Worried wives. All of us rely on this shipyard.")
            npc(NPCs.FOREMAN_1470, "If something isn't done soon, there'll be revolt. And I won't be able to stop it.")
            npc(NPCs.GLO_CARANOCK_1427, "Stop worrying. I'm working on something -")
            npc(NPCs.FOREMAN_1470, "What something? You're always working on something. All we ever hear is bad news.")
            npc(NPCs.FOREMAN_1470, "First, Glough disappears. Then news of a missing squad of the Royal Guard in our area. And what about that human sent by the King?")
            npc(NPCs.GLO_CARANOCK_1427, "The human means nothing. If it becomes too much trouble, I will simply have it ... removed. In the meantime, let it continue to search for that blasted 10th squad.")
            npc(NPCs.FOREMAN_1470, "I am still worried. What am I meant to tell the men?")
            npc(NPCs.GLO_CARANOCK_1427, "Stop worrying. I'm working on something - Glough left a few of his agents in the Gnome airforce.")
            npc(NPCs.GLO_CARANOCK_1427, "For now, tell your men to continue work on the battleships. Give me some time.")
            npc(NPCs.FOREMAN_1470, "I hope you're right, Caranock, for your sake. My sake. For all of our sakes...")
            line("Monkey Madness: Chapter 2", "", "In which our hero finds themselves engaging in severe", "quantities of monkey business.")
            exec { player, _ -> MonkeyMadness.setStage(player, BOAT) }
            goto("end")

        label("later_menu")
            options(DialogueOption("sure", "Are you sure you cannot come to the island?"), DialogueOption("home2", "I need to return to your kingdom."))
        label("sure")
            npc("I am sure.")
        label("home2")
            npc("As you wish...")
            exec { player, _ -> MonkeyMadnessListeners.toStronghold(player) }
        label("end")
    }
}

/** Lumdo on Crash Island: his story, his orders, and his boat once Waydar has spoken. */
class LumdoDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            loadLabel(player, when { stage >= BOAT -> "ferry"; stage == LUMDO_REFUSED -> "refused"; else -> "first" })
        }

        label("first")
            npc("Who are you two?")
            player("We are on a mission for King Narnode Shareen. I am ${player!!.username} and this is Flight Commander Waydar.")
            npc("What business do you have here?")
            player("We are to investigate the disappearance of the 10th squad of the Royal Guard. Am I right in suspecting that you, Lumdo, are a member of the 10th squad?")
            npc("I might be. Do you have any way to prove that you are who you say are?")
            exec { player, _ -> loadLabel(player, if (inInventory(player, Items.GNOME_ROYAL_SEAL_4004)) "seal" else "glider") }
        label("seal")
            player("I have the Gnome Royal Seal.")
            item(Item(Items.GNOME_ROYAL_SEAL_4004), "You show Lumdo the Royal Seal.")
            npc("I see. Sorry for my distrust.")
            goto("story")
        label("glider")
            player("We flew here on a military gnome glider. Is that not proof enough?")
            npc("I suppose it is. Sorry for my distrust.")
            goto("story")
        label("story")
            player("So are you Lumdo of the 10th squad?")
            npc("I am indeed -")
            player("Where are the rest of your squad? Where is your Sergeant?")
            npc("Let me begin at the beginning, human.")
            npc("We were on our way to decommission Glough's old ship building facilities in eastern Karamja, as you probably know. However, we obviously chose the wrong season to fly.")
            npc("We were one gnome to a glider, so each was extremely light. Like leaves in a wind, we were blown south before we even landed on that island.")
            player("Did you crash straight here?")
            npc("Yes. The winds drove us into the treetops, which destroyed the canvas of our gliders. We dragged what remained of the gliders out onto this beach.")
            player("What did you do then?")
            npc("Whilst we were falling, Sergeant Garkor noticed a large populated atoll to our west. You cannot see it from here, but it is within sailing distance.")
            npc("We spent time gathering enough wood to fashion two boats. The Sergeant took the rest of the 10th squad in the larger of the boats to explore the island and to search for potential glider launch sites.")
            player("Presumably you are to guard the gliders until they return?")
            npc("Affirmative.")
            player("You must take us to the island. I have orders from the High Tree Guardian to make contact with your Sergeant.")
            npc("And I have orders from the Sergeant to stay here.")
            player("You will not take me?")
            npc("I will not take orders from you.")
            exec { player, _ -> MonkeyMadness.setStage(player, LUMDO_REFUSED) }

        label("refused")
            player("Will you take me to the atoll?")
            npc("I am under direct orders to remain here.")

        label("ferry")
            player("Can you take me back to Ape Atoll?")
            npc("As you wish.")
            exec { player, _ -> MonkeyMadnessListeners.sail(player, MonkeyMadnessListeners.ATOLL_LANDING) }
    }
}

/** Lumdo at his boat on Ape Atoll. */
class LumdoAtollDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Can you take me back to Crash Island?")
        npc("As you wish.")
        exec { player, _ -> MonkeyMadnessListeners.sail(player, MonkeyMadnessListeners.CRASH_LANDING) }
    }
}
