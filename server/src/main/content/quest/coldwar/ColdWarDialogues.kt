package content.quest.coldwar

import content.data.Quests
import content.quest.coldwar.ColdWar.Companion.AGILITY
import content.quest.coldwar.ColdWar.Companion.ARMY
import content.quest.coldwar.ColdWar.Companion.ATTR_FRED_KING
import content.quest.coldwar.ColdWar.Companion.ATTR_REFUSED
import content.quest.coldwar.ColdWar.Companion.BARDS
import content.quest.coldwar.ColdWar.Companion.CAUGHT
import content.quest.coldwar.ColdWar.Companion.COMPLETE
import content.quest.coldwar.ColdWar.Companion.DEBRIEFED
import content.quest.coldwar.ColdWar.Companion.DOORS
import content.quest.coldwar.ColdWar.Companion.ENTER
import content.quest.coldwar.ColdWar.Companion.ESCAPED
import content.quest.coldwar.ColdWar.Companion.FARMER
import content.quest.coldwar.ColdWar.Companion.FARMER_DONE
import content.quest.coldwar.ColdWar.Companion.HAVE_ID
import content.quest.coldwar.ColdWar.Companion.INSTRUMENTS
import content.quest.coldwar.ColdWar.Companion.LUMBRIDGE
import content.quest.coldwar.ColdWar.Companion.MAKE_SUIT
import content.quest.coldwar.ColdWar.Companion.NEED_ID
import content.quest.coldwar.ColdWar.Companion.NOODLE
import content.quest.coldwar.ColdWar.Companion.OBSERVE
import content.quest.coldwar.ColdWar.Companion.OBSERVED
import content.quest.coldwar.ColdWar.Companion.OUTPOST
import content.quest.coldwar.ColdWar.Companion.PHRASE
import content.quest.coldwar.ColdWar.Companion.PHRASE_KNOWN
import content.quest.coldwar.ColdWar.Companion.PLANS
import content.quest.coldwar.ColdWar.Companion.STARTED
import content.quest.coldwar.ColdWar.Companion.SUIT_TEST
import content.quest.coldwar.ColdWar.Companion.ZOO_GREETED
import content.quest.coldwar.ColdWar.Companion.ZOO_TEST
import content.quest.coldwar.ColdWarIds as Ids
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.item.Item

/*
 * Talk-to dialogues of Cold War, line for line from the OSRS wiki's transcript of the quest
 * (archive/online/osrs/transcripts-quests/Transcript_Cold War.wikitext). Where the transcript gives a line to the
 * wrong speaker (the zoo penguin's "That was very careless of you, comrade") it is given to the one it answers.
 */

object ColdWarDialogues {
    private val P = ChatAnim.PENGUIN_IDLE

    fun open(player: Player, dialogue: DialogueLabeller, npc: NPC) = DialogueLabeller.open(player, dialogue, npc)

    /** The penguin the player is greeting saw a wrong emote. */
    fun greetingFailed(player: Player, npc: NPC) {
        when (npc.id) {
            Ids.ZOO_PENGUIN -> sendNPCDialogue(player, Ids.ZOO_PENGUIN, "I am sorry comrade, but you still have not shown me the proper greeting.", P)
            Ids.THE_THING -> sendNPCDialogue(player, Ids.THE_THING, "What do you think you are doing? You can't even get the greeting right.")
            else -> sendNPCDialogue(player, Ids.KGP_AGENT, "Don't stand around, agent. You look absurd.", P)
        }
    }

    /** The full greeting was right: the penguin speaks. */
    fun greeted(player: Player, npc: NPC) {
        when (npc.id) {
            Ids.ZOO_PENGUIN -> { ColdWar.setStage(player, ZOO_GREETED); open(player, ZooPenguinDialogue("welcome"), npc) }
            Ids.THE_THING -> open(player, SheepDialogue("greeted"), npc)
            else -> open(player, KgpDialogue("password"), npc)
        }
    }

    /** Fred the Farmer's quest talk, called first by his own dialogue; true if Cold War had something to say. */
    @JvmStatic
    fun fred(player: Player, npc: NPC): Boolean {
        if (ColdWar.stage(player) != FARMER || PenguinSuit.isPenguin(player)) return false
        open(player, FredDialogue(), npc)
        return true
    }

    /** Larry's teleport: the screen fades and the player is somewhere else. */
    fun fadeTo(player: Player, to: core.game.world.map.Location) {
        closeDialogue(player)
        teleport(player, to, TeleportManager.TeleportType.INSTANT)
        player.interfaceManager.openOverlay(core.game.component.Component(org.rs09.consts.Components.FADE_FROM_BLACK_170))
        queueScript(player, 3) { _ -> player.interfaceManager.closeOverlay(); return@queueScript stopExecuting(player) }
    }

    fun has(player: Player, item: Int, amount: Int = 1) = amountInInventory(player, item) >= amount
    fun owns(player: Player, item: Int) = inInventory(player, item) || inEquipment(player, item) || inBank(player, item)
}

/** Larry, at the Zoo (5424, also what Lumbridge's 5423 shows), on Rellekka's coast (5425) and on the iceberg (5426). */
class LarryDialogue(private val start: String? = null) : DialogueLabeller() {
    private val L = Ids.LARRY_ZOO

    override fun addConversation() {
        exec { player, npc ->
            val stage = ColdWar.stage(player)
            val where = when {
                npc.id == Ids.LARRY_ICE -> "ice"
                npc.id == Ids.LARRY_RELLEKKA -> "rell"
                npc.id == Ids.LARRY_LUMBRIDGE -> "lumb"
                else -> "zoo"
            }
            val ice = where == "ice"
            loadLabel(player, start ?: when {
                PenguinSuit.isPenguin(player) -> "in_suit"
                stage == 0 -> "intro"
                stage >= COMPLETE -> "hns"
                stage == STARTED && ice -> if (getVarbit(player, Ids.VARBIT_HIDE) == 1) "hide_structure" else "hide_how"
                stage == STARTED -> "equipment"
                stage == OBSERVE && ice -> "observe"
                stage == OBSERVED && ice -> "observed"
                stage == PLANS && ice -> "plans_away"
                stage == PLANS -> "plans"
                stage == MAKE_SUIT -> "suit_check"
                stage == SUIT_TEST && ice -> "destroyed"
                stage in ZOO_TEST..ZOO_GREETED && ice -> "zoo_tired"
                stage in ZOO_TEST..ZOO_GREETED && where == "zoo" -> "zoo_test"
                stage == LUMBRIDGE && where == "zoo" -> "after_zoo"
                stage == LUMBRIDGE && where == "lumb" -> "lumb_where"
                stage == PHRASE && where == "lumb" -> "need_phrase"
                stage == PHRASE && where == "zoo" -> if (getAttribute(player, ATTR_REFUSED, false)) "no_phrase" else "zoo_tux"
                stage == PHRASE_KNOWN && !ice -> "got_phrase"
                stage in FARMER..FARMER_DONE && !ice -> "lumb_where"
                stage == OUTPOST && !ice -> "outpost_found"
                stage in OUTPOST..ENTER && ice -> if (stage == NEED_ID) "need_id" else "outpost_ice"
                stage in DEBRIEFED..AGILITY && ice -> "outpost_ice"
                stage == ARMY && ice -> "army"
                stage == INSTRUMENTS && ice -> "instruments"
                stage in BARDS..CAUGHT && ice -> "not_found"
                stage == ESCAPED && ice -> "ending"
                where == "rell" || where == "zoo" && stage < ZOO_TEST -> "to_berg"
                else -> "zoo_tired"
            })
        }

        label("in_suit")
            npc(L, "Don't talk to me while you're in the suit! It'll give away your cover. Here, I'll get you out of it.")
            exec { player, _ -> if (PenguinSuit.inOutpost(player.location)) PenguinSuit.leaveOutpost(player) else PenguinSuit.suitDown(player) }

        label("hns")
            exec { player, npc -> later(player) { player.dialogueInterpreter.open(Ids.LARRY_ZOO, npc) } }

        label("intro")
            options(
                DialogueOption("quest", "Hello. Do you need any help? I'm looking for a quest.", optionIf = { player, _ -> ColdWar.stage(player) == 0 }),
                DialogueOption("hns", "Penguin Hide and Seek", skipPlayer = true)
            )
        label("quest")
            npc(L, "Are you working for them?")
            player("Uh, I'm not sure. Who are they?")
            npc(L, "EXACTLY!")
            player("Seriously, what are you talking about?")
            npc(L, "I think you can be trusted. What do you know about...")
            npc(L, "penguins?")
            player("Uh...they live in the cold? That's about all.")
            npc(L, "Would you like to learn more about them? I'm conducting a, uh, research project, to, uh, learn about their social habits in their natural environment.")
            player("What do you need my help for?")
            npc(L, "Well, I need to build a shelter to hide from view, and it's always useful to have an extra pair of eyes, you know, for, uh, observing...Penguins.")
            npc(L, "So, are you up for it?")
            options(
                DialogueOption("accept", "Okay, why not!", "Okay, why not! But first, who are you and why are you researching penguins?"),
                DialogueOption("decline", "I don't think so.")
            )
        label("decline")
        label("accept")
            exec { player, _ ->
                if (!ColdWar.REQUIRED_SKILLS.all { (skill, level) -> getStatLevel(player, skill) >= level }) {
                    sendMessage(player, "You need level 10 Hunter, 30 Agility, 30 Crafting, 34 Construction and 15 Thieving to start Cold War.")
                    loadLabel(player, "decline")
                }
            }
            npc(L, "I, uh, was a zoo keeper here. But, I, uh, am on leave to go research penguins in their native habitat.")
            player("Ok! Okay then. So, what did you need me to do?")
            npc(L, "Right. I need you to gather materials for the bird hide, while I arrange for our transport.")
            npc(L, "You need to get 10 oak planks, 10 steel nails, a hammer, and a spade so that we can build a bird hide.")
            npc(L, "Once you have those, meet me up by the entrance to Keldagrim, east of Rellekka. I'll be there with a boat to take us to our destination.")
            player("Right, oak planks, steel nails, hammer, spade, east of Rellekka. Got it.")
            exec { player, _ -> if (ColdWar.stage(player) == 0) startQuest(player, Quests.COLD_WAR) }

        label("equipment")
            npc(L, "Have you got the equipment?")
            options(
                DialogueOption("have_all", "Yes, I have all the materials.", "Yes, I have them with me."),
                DialogueOption("what_need", "What do I need to get?"),
                DialogueOption("where_meet", "Where should I meet you when I have everything?", skipPlayer = true),
                DialogueOption("nvm", "Never mind.")
            )
        label("nvm")
        label("have_all", "what_need")
            exec { player, _ ->
                when {
                    !ColdWarDialogues.has(player, Ids.OAK_PLANK, 10) -> { sendDialogue(player, "You do not have enough oak planks."); loadLabel(player, "nvm") }
                    !ColdWarDialogues.has(player, Ids.STEEL_NAILS, 10) -> { sendDialogue(player, "You do not have enough nails."); loadLabel(player, "nvm") }
                    !inInventory(player, Ids.HAMMER) && !content.item.Toolbelt.usable(player, Ids.HAMMER) -> { sendDialogue(player, "You need a hammer."); loadLabel(player, "nvm") }
                }
            }
            npc(L, "You have all the materials. Off to the iceberg!")
            options(DialogueOption("go_berg", "Yes", skipPlayer = true), DialogueOption("no", "No"), title = "Are you ready to go to the iceberg?")
        label("no")
        label("go_berg")
            exec { player, npc -> ColdWarTravel.toIceberg(player, npc.id == Ids.LARRY_RELLEKKA) }

        label("where_meet")
            npc(L, "Once you have the items, meet me up by the entrance to Keldagrim, east of Rellekka. I'll be there with a boat to take us to our destination.")
            options(DialogueOption("no_idea", "I have no idea where that is."), DialogueOption("know", "Oh, I know where to go."))
        label("know")
        label("no_idea")
            npc(L, "And you call yourself an adventurer! There is a road from Catherby going north. Take it until you reach the Sinclair Mansion.")
            npc(L, "Take a left at the Mansion, cross two bridges and follow the road until you reach Rellekka. Head east, around Rellekka to the coast near the entrance of Keldagrim.")
            npc(L, "Did I spell that out enough for you?")
            player("No need to be snippy.")

        label("to_berg")
            options(DialogueOption("go_berg", "Yes", skipPlayer = true), DialogueOption("no", "No"), title = "Are you ready to go to the iceberg?")

        label("hide_how")
            player("So, how do I make a bird hide?")
            npc(L, "Use the planks on the patch of snow on that ridge. Once you have that constructed, use the spade on the snow to cover the hide.")

        label("hide_structure")
            player("Okay, I've made the structure. Now what?")
            npc(L, "Not bad... Now you need to cover the bird hide in snow with a spade.")

        label("observe")
            player("Can we start observing the penguins?")
            npc(L, "Yes. Let's get in and start observing. You should note down anything interesting the penguins do. I'll include it in my, uh, research.")
            exec { player, _ -> later(player) { ObservationCutscene(player).start() } }

        label("observed")
            npc(L, "I knew it. I knew they were up to something! Did you see that? They were patrolling!")
            options(
                DialogueOption("crazy", "That's crazy!", skipPlayer = true),
                DialogueOption("suspicious", "It did seem rather suspicious.")
            )
        label("crazy")
            npc(L, "It isn't! They saluted and recognised each other. They're organised!")
            player("It looked like one of them shivered and the other one just walked past. Nothing suspicious there, it is really cold here!")
            npc(L, "I don't care what you think. I know they are doing something. No one ever believes me. But I'll prove them wrong. ALL OF THEM.")
            player("Okay, calm down. What do you think we should do now?")
            goto("next_step")
        label("suspicious")
            npc(L, "You believe me?")
            player("Of course! I mean, those penguins were acting quite strangely.")
            npc(L, "No one ever believes me. Can I...hug you?")
            player("Whoa there, I don't think this calls for hugging. What do we do next about the penguins?")
            goto("next_step")
        label("next_step")
            npc(L, "We need to get closer to the penguins. Infiltrate them. Learn what they are doing.")
            player("How do you plan to do that?")
            npc(L, "We can't discuss it here; there are too many spies. Let's leave the iceberg and then I'll tell you my plans.")
            exec { player, _ -> ColdWar.setStage(player, PLANS) }

        label("plans_away")
            npc(L, "We must get away from here before we discuss our plans. We don't want to be overheard.")

        label("plans")
            player("How do you plan to infiltrate the penguins?")
            npc(L, "I have altered some designs of clockwork toys to make a clockwork penguin suit. We will use this to infiltrate their ranks.")
            player("What? We'll just set it off walking? What good will that do?")
            npc(L, "No! I'm going to use a spell to shrink you down so you can control it from the inside.")
            player("Wait a minute, why am I being shrunk? Why can't you get in the suit and annoy the penguins?")
            npc(L, "The penguins know my scent. They'd find me out and capture me and...torture me. No, it has to be you.")
            npc(L, "Don't worry. The spell only works if I'm nearby since I have to be constantly casting it. If trouble starts I'll be close by to help.")
            player("Gee, that's comforting.")
            npc(L, "Here's the book. It has my designs and a list of things you need to get. Use your Crafting table at your house to build it, just like regular clockwork toys.")
            exec { player, _ -> addItemOrDrop(player, Ids.CLOCKWORK_BOOK); ColdWar.setStage(player, MAKE_SUIT) }
            player("Why do I have to make the suit? I'm tired of doing all the legwork.")
            npc(L, "You have to make it, because since I got fired from the Zoo I've been homeless. Thanks for caring.")
            player("Oh, sorry... Hey, you told me you were on leave to do research!")
            npc(L, "Well...it's permanent leave, and I am doing research! When I used to work at the Zoo, I noticed the penguins doing odd things, like taking notes or timing things.")
            npc(L, "I asked to have my work detail transferred to their cage and I was fired!")
            npc(L, "I'm sure the penguins are behind it. So I kept spying on them and I'll prove everyone wrong!")
            player("So that's why you can't wear the suit? Because you used to work near them?")
            npc(L, "Err, no. I've had a few run-ins since then. But I don't have time for war stories, we need to concentrate on our mission!")
            npc(L, "When you're done making the suit, we'll head back to the iceberg and try it out.")

        label("suit_check")
            npc(L, "Do you have the suit?")
            options(
                DialogueOption("have_suit", "Yes, I have it."),
                DialogueOption("lost_book", "I've lost the clockwork book, could I have another?"),
                DialogueOption("explain", "I'm a bit confused. Can you explain how to make the suit?"),
                DialogueOption("not_done", "No, I'm not done yet.")
            )
        label("not_done")
        label("have_suit")
            exec { player, _ -> if (!inInventory(player, Ids.CLOCKWORK_SUIT)) loadLabel(player, "no_suit") }
            npc(L, "That's perfect. You are a very skilled crafter. Now we must return to the iceberg and test it.")
            options(DialogueOption("suit_berg", "Yes", skipPlayer = true), DialogueOption("no", "No"), title = "Do you want to go to the iceberg?")
        label("suit_berg")
            exec { player, npc -> ColdWar.setStage(player, SUIT_TEST); ColdWarTravel.toIceberg(player, npc.id == Ids.LARRY_RELLEKKA) }
        label("no_suit")
            npc(L, "You don't seem to have the suit with you.")
        label("lost_book")
            exec { player, _ -> if (ColdWarDialogues.owns(player, Ids.CLOCKWORK_BOOK)) loadLabel(player, "have_book") }
            npc(L, "Well, lucky for you I did make another copy. But be more careful!")
            exec { player, _ -> addItemOrDrop(player, Ids.CLOCKWORK_BOOK) }
        label("have_book")
            npc(L, "You haven't lost it, you just need to look for it more closely.")
        label("explain")
            npc(L, "You need 1 piece of silk, 1 clockwork mechanism, and 1 wood plank.")
            npc(L, "The book will explain how to make the suit. But, since you seem to lazy to read it, I'll summarise.")
            npc(L, "Take the materials to your house and use the Crafting table to make clockwork toys. From there you can make the suit.")
            player("Okay, thanks.")

        label("destroyed")
            npc(L, "Look what they did to the bird hide! It's completely destroyed! The savages. The penguins are on to us.")
            options(
                DialogueOption("not_penguins", "I don't think it was the penguins.", "I don't think it was the penguins. You can't even make out the prints clearly, it could have been anything."),
                DialogueOption("warning", "It looks like a warning message to keep us away.", "It looks like a warning message to keep us away. I didn't think penguins were violent by nature.")
            )
        label("not_penguins")
            npc(L, "Well of course you can't make out tracks. Penguins walk single file to hide their numbers! They're clever...so very clever.")
            goto("no_penguins")
        label("warning")
            npc(L, "Oh, they act like they aren't, but it's all a guise. They wanted to scare us off. We must be on to something.")
            goto("no_penguins")
        label("no_penguins")
            player("Well, there aren't any penguins around now, so we can't try out the suit.")
            npc(L, "But, we were so close to finding out what exactly is going on. It's all ruined now. How will we ever infiltrate them if there are none around to infiltrate?")
            player("There are other penguins. What about the ones at the Zoo? At least we can test the suit on them.")
            npc(L, "OF COURSE! You are brilliant. I should have thought of that. It's where all of this started. Let's return to the Zoo.")
            npc(L, "I can teleport us back to the Zoo. It'll be faster.")
            player("Then why the whole malarkey with the boat?")
            npc(L, "Boat rides lower my stress level.")
            exec { player, _ -> ColdWar.setStage(player, ZOO_TEST) }
            options(DialogueOption("to_zoo", "Yes.", skipPlayer = true), DialogueOption("too_tired", "No.", skipPlayer = true), title = "Are you ready to go to the Zoo?")
        label("to_zoo")
            exec { player, _ -> ColdWarDialogues.fadeTo(player, Ids.ZOO_ARRIVAL) }
        label("too_tired")
            npc(L, "I'm too tired to teleport again. You'll have to get back to the Zoo on your own.")

        label("zoo_tired")
            npc(L, "I can teleport us back to the Zoo, but you'll have to make your own way back, teleports tire me out.")

        label("zoo_test")
            npc(L, "After I put you in the suit, use the little gate in the enclosure to get inside. The zoo keepers won't notice.")
            player("Guess we should try this out. How do you know a shrinking spell, anyway?")
            npc(L, "Well, a while back I was out in the field observing penguins. I worked for the Ardougne Zoo then. I was just quietly observing them when suddenly there was an avalanche.")
            player("Larry, you are one unlucky dude.")
            npc(L, "I'm not done! I was trapped, but a passing old man stopped to help. He said he would shrink me so I could crawl out from under the weight of the snow.")
            npc(L, "Then he taught me the spell in case I would have need of it again.")
            player("Seems like a pretty wise old man.")
            npc(L, "You see, that incident made me start suspecting the penguins, and my further work with them at the Zoo just confirmed it. I'm sure they got me fired. I know too much.")
            player("Right, well we don't have all day. Time to be a penguin!")
            npc(L, "Okay, but remember, if you move too far away from me the spell will break and you'll be normal sized again. Also, if you need to switch back, just ask me and I'll unshrink you.")
            player("Right, right. Let's just get this over with.")
        label("penguin_time")
            player("Penguin time!")
            exec { player, _ ->
                val why = PenguinSuit.refusal(player)
                if (why != null) { setAttribute(player, "coldwar:refusal", why); loadLabel(player, "refused") }
            }
            exec { player, _ -> PenguinSuit.suitUp(player) }
        label("refused")
            exec { player, _ -> sendNPCDialogue(player, Ids.LARRY_ZOO, getAttribute(player, "coldwar:refusal", "")) }

        label("zoo_tux")
            npc(L, "After I put you in the suit, use the little gate in the enclosure to get inside. The zoo keepers won't notice.")
            goto("penguin_time")

        label("after_zoo")
            player("The penguin gave me his mission report and told me to go to Lumbridge to speak to the penguins there and then go to 'the outpost'.")
            npc(L, "Lumbridge? There aren't any penguins in Lumbridge. Not that I've seen. Where is this 'outpost'?")
            player("Maybe the penguins in Lumbridge are undercover?")
            player("I didn't find out where their outpost is. I'm hoping the ones in Lumbridge will tell me.")
            player("Seems kind of crazy that these penguins have mission reports and operatives.")
            npc(L, "They're organised little devils. Don't underestimate them.")
            npc(L, "You go on ahead to Lumbridge. I'll meet you there and put you in the suit.")
            player("They don't even have thumbs. How organised can they be?")

        label("lumb_where")
            player("So, we're in Lumbridge. Where are these penguins?")
            npc(L, "I was chatting with a local farmer, and there is a rumour about a 'thing' that lives around here. Maybe it's the penguin and these simple people don't recognise them.")
            player("Hmm, I suppose.")

        label("need_phrase")
            player("The penguins won't talk to me without some stupid secret phrase. These penguins are crazy!")
            npc(L, "No, I keep trying to tell you, they aren't crazy, they are dangerous and organised.")
            npc(L, "Well, since the penguin at the Zoo is the only one talking to you, maybe you should ask him.")
            npc(L, "I can teleport us back to the Zoo, but you'll have to make your own way back. Teleports tire me out.")
            exec { player, npc -> if (npc.id == Ids.LARRY_LUMBRIDGE) ColdWarDialogues.fadeTo(player, Ids.ZOO_ARRIVAL) }

        label("no_phrase")
            player("The Zoo penguin won't tell me the phrase.")
            npc(L, "Maybe there's something he wants, something you can trade for the phrase? Or maybe there's some kind of magic that would persuade him?")
            player("Well, what do penguins like?")
            npc(L, "I once had to clean all the penguins feet, back when I had a job.")
            npc(L, "I distracted them by giving them cod fish and then did the job. It was gross.")
            player("I don't think I ever want to be a Zoo keeper.")
            npc(L, "Or perhaps there's some sort of magic that could persuade the penguin? An object of power or the like?")

        label("got_phrase")
            player("I got the phrase! These penguins are so weird. It's something about a walrus.")
            npc(L, "You aren't taking this seriously! They are dangerous!")
            player("Yeah, and organised. I know.")
            npc(L, "Oh, just go talk to the sheep.")

        label("outpost_found")
            player("Haa haa, this is fun!")
            npc(L, "What? How?")
            exec { player, _ -> if (!getAttribute(player, ATTR_FRED_KING, false)) loadLabel(player, "sheep_agents") }
            player("I just convinced them Fred the Farmer was the King of Lumbridge!")
            npc(L, "But there is no King of Lumbridge.")
            player("Exactly! They are so gullible. Even if they are organised.")
            npc(L, "Don't take this so lightly. You might put Fred in danger because you were having a laugh.")
            player("Sorry. It was just a bit of fun.")
            goto("know_outpost")
        label("sheep_agents")
            player("I just convinced the penguins that the sheep are agents for the other side.")
            npc(L, "They are?")
            player("No! They're just sheep. But I wanted to confuse the penguins. Put them off our scent.")
            npc(L, "What a good plan! I just hope the sheep aren't working for the other side.")
            player("Larry, we need to get you to hang out with people, not animals.")
            goto("know_outpost")
        label("know_outpost")
            player("I know where their outpost is! The entrance is on the iceberg. It's concealed by an avalanche.")
            npc(L, "Great. Let's go back to the iceberg, I'll put you in your suit and we'll really see what these penguins are up to.")
            options(DialogueOption("go_berg", "Yes", skipPlayer = true), DialogueOption("no", "No"), title = "Are you ready to go to the iceberg?")

        label("outpost_ice")
            npc(L, "Now you can try and enter the outpost. This is exciting.")
            player("It's fun for you! You're not risking your neck.")
            npc(L, "But you don't think penguins are dangerous anyway. So there's no danger is there? Or are you coming around to my thinking that they are dangerous?")
            player("No...I mean...yes. Oh never mind. Just do the spell. Wait, won't the spell wear off once I'm inside? You'll be too far away.")
            npc(L, "Oh, no. The ice magnifies this spell, so it will allow you to go greater distances.")
            goto("penguin_time")

        label("need_id")
            player("The penguin at the entrance said I needed to have an ID. Nobody told me about any ID!")
            npc(L, "ID? But...they all look alike. Well, the other penguins probably just assumed you had it, since you said you were an agent.")
            npc(L, "You know, I met a rather shifty looking penguin once, north of Miscellania. He was named after some sort of pasta...")
            npc(L, "Anyway, he worked for a black market. Maybe he has a contact here who could get you an ID?")
            player("Penguins have black markets?")
            npc(L, "Of course. Just look around here for a shifty pasta penguin.")

        label("army")
            player("Larry, you were right! There's an entire army of them, and they're drilling and... Larry, they're ORGANISED!")
            npc(L, "That's what I've been saying from the start! But an entire army? This is just an outpost, so it can't be an entire army.")
            player("I know what I saw! They were doing drills and everything.")
            npc(L, "Still, it must only be an invasion party. The main force is on...well, it doesn't matter right now.")
            npc(L, "I've been doing some research of my own, and I think I know what our next step should be. There's a secret room, deep in the glacier. I think that is where they are making their war plans.")
            player("War plans! Who are they going to war with?")
            npc(L, "With us, you dolt! They are trying to take over the world. Have you not grasped this yet? You need to find that room. Our future depends on it.")
            player("Where could this room be?")
            npc(L, "It's probably the most well guarded room in the place. You'll need to find a way to get into it without arousing suspicion.")
            player("That's a pretty tall order.")
            exec { player, _ -> ColdWar.setStage(player, BARDS) }

        label("not_found")
            npc(L, "What are you doing out here! You need to get in there and find the secret room.")
            player("Keep your shorts on; I'm working on it.")

        label("instruments")
            player("I think I have a lead. These two penguin bards seem to know a lot of the history of the iceberg. I think they might know a way into the War Room.")
            npc(L, "Bards? They have bards?")
            player("Yeah, that's what I said.")
            player("Where would I get a cowbell or a set of bongos?")
            npc(L, "I'm not even going to ask why.")
            npc(L, "I think dairy cows have bells, you could steal one from it. Bongos... I suppose you could make them? Mahogany is good for bending, and then just use soft leather for the drum.")
            player("Good plan, Larry.")

        label("ending")
            npc(L, "You're safe! I was really worried for a while there. What happened?")
            player("Ice Lord...hit me...ow...")
            npc(L, "Yes, yes, you're very brave. I mean what happened in the War Room?")
            player("Pescaling Pax was there, and he forced me out of the suit and then threw me into a cage with the Ice Lords!")
            npc(L, "But what was IN the War Room?")
            player("There was a map of the world and a lot of little penguin figures.")
            npc(L, "YES! I knew it! I said I'd prove them all wrong. They are organised and invading. OH YEAH, Larry was right. Who was right? Larry was!")
            exec { _, npc -> animate(npc, Ids.ANIM_DANCE) }
            player("LARRY! We've just uncovered a plot that could destroy everything we hold dear. Don't you think we should focus on stopping them?")
            npc(L, "You are such a buzz kill.")
            player("We need to plan our next move, but now they know both our scents and might come after us!")
            npc(L, "No, they only know mine. That agility course really stank up the suit and seems to have covered your scent. You might want to consider bathing soon.")
            npc(L, "As for our next move, I've got...friends...elsewhere who should hear of this information, but we have plenty of time. It's not as though they made a break through in their research or something.")
            exec { player, _ -> later(player) { EndingCutscene(player).start() } }
    }
}

/** Runs [then] once the current dialogue has closed. */
fun later(player: Player, then: () -> Unit) {
    queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { _ -> then(); return@queueScript stopExecuting(player) }
}

/** The penguin in Ardougne Zoo's enclosure (5445). */
class ZooPenguinDialogue(private val start: String? = null) : DialogueLabeller() {
    private val P = ChatAnim.PENGUIN_IDLE
    private val Z = Ids.ZOO_PENGUIN

    override fun addConversation() {
        exec { player, _ ->
            val stage = ColdWar.stage(player)
            loadLabel(player, start ?: when {
                !PenguinSuit.isPenguin(player) -> "human"
                stage == ZOO_TEST -> "first"
                stage == ZOO_GREETED -> "welcome"
                stage == PHRASE && !getAttribute(player, ATTR_REFUSED, false) -> "phrase_first"
                stage == PHRASE -> "again"
                stage == LUMBRIDGE && !ColdWarDialogues.owns(player, Ids.REPORT_ARDOUGNE) -> "report_again"
                else -> "again_outpost"
            })
        }

        label("human")
            player("I can't speak to the penguins when I'm not in my disguise.")

        label("first")
            player("Squack! Quack, quackity squack, squee.")
            npc(P, Z, "...")
            npc(P, Z, "What do you think you are doing?")
            player("I'm, uh, speaking penguin, I think.")
            player("WAIT. How come you can speak in the common tongue? You're a penguin!")
            npc(P, Z, "...So are you.")
            npc(P, Z, "And you are speaking in the common tongue. So, what is your point?")
            player("Oh, right. Yes, of course! Uh, I was just, uh, testing you. Making sure you're on your toes, claws, whatever.")
            npc(P, Z, "Operatives must not speak without giving the proper greeting. You have not given the proper greeting and until you do I have nothing more to say.")
            player("I better try and get this greeting right.")
            exec { player, npc -> Greeting.begin(player, npc) }

        label("welcome")
            npc(P, Z, "Welcome comrade. Now we may speak properly.")
            npc(P, Z, "What news do you bring? Have you made progress with the main directive?")
            player("Uh, the main directive? Yeah...sure, I made progress with it. It was...easy?")
            npc(P, Z, "It was easy!? It was easy to learn how to FLY?")
            player("Uh, yeah. I just kind of jumped off a hill and flapped a lot.")
            npc(P, Z, "You flapped a lot? I didn't think we could fly like other birds.")
            exec { player, _ -> if (!isQuestComplete(player, Quests.BETWEEN_A_ROCK)) loadLabel(player, "balloon") }
            player("I also launched myself out of a cannon!")
            npc(P, Z, "This caused you to fly... ingenious.")
        label("balloon")
            exec { player, _ -> if (!isQuestComplete(player, Quests.ENLIGHTENED_JOURNEY)) loadLabel(player, "why_fly") }
            player("Then I flew in a hot air balloon.")
            npc(P, Z, "A hot air balloon? This contraption made you fly?")
            npc(P, Z, "This is very amazing. I will make note of it in my mission report.")
        label("why_fly")
            player("Why is this so important? I mean, we're good swimmers, who cares if we can't fly?")
            npc(P, Z, "Who cares? It's the entire reason we are in this wretched cage! We need to learn the secrets of flight, and the best way is to get these gullible humans to reveal it to us unwittingly.")
            npc(P, Z, "Blast them and their thumbs.")
            player("You sound kind of bitter.")
            npc(P, Z, "Yes, I am. I'm tired of observing these humans and being gawked at by nasty little children. I miss the fresh codfish of our motherland.")
            player("Anything I can do?")
            npc(P, Z, "You could take my mission report back to the outpost for me. I don't want to risk breaking out and blowing our cover.")
            npc(P, Z, "You should check in with the operatives in Lumbridge before you head to the outpost. They might have some news for you to take as well.")
            exec { player, _ ->
                addItemOrDrop(player, Ids.REPORT_ARDOUGNE)
                if (isQuestComplete(player, Quests.BETWEEN_A_ROCK)) setVarbit(player, Ids.VARBIT_DWARF_FLY, 1, true)
                if (isQuestComplete(player, Quests.ENLIGHTENED_JOURNEY)) setVarbit(player, Ids.VARBIT_BALLOON_FLY, 1, true)
                ColdWar.setStage(player, LUMBRIDGE)
            }

        label("report_again")
            npc(P, Z, "You could take my mission report back to the outpost for me. I don't want to risk breaking out and blowing our cover.")
            exec { player, _ -> addItemOrDrop(player, Ids.REPORT_ARDOUGNE) }

        label("phrase_first")
            options(
                DialogueOption("refuse", "The penguins in Lumbridge refuse to talk to me.", "The penguins in Lumbridge refuse to talk to me. They keep demanding a secret phrase."),
                DialogueOption("where", "Where is the outpost?", skipPlayer = true)
            )
        label("refuse")
            npc(P, Z, "So, tell them the phrase. It's not exactly hard to remember. Pescaling Pax has a strange sense of humour.")
            player("Pesca-what?")
            npc(P, Z, "Pescaling Pax. The Pescallion's son. Well, one of them. He's in charge of research and development at our headquarters.")
            player("Oh, where all of the penguins...I mean us...live?")
            npc(P, Z, "Comrade! You really do have a funny sense of humour. No, our people live in the great city of Palingrad, of course. Ah, home, I miss it.")
            player("You sound pretty homesick. Can't you go and visit Palingrad?")
            npc(P, Z, "If only. The Pescallion has declared that until we have finished our research of the southern species and have developed our great plan, we may not return.")
            npc(P, Z, "So I am stuck here observing humans.")
            player("Gee, I sure would like to get back, too. If only you'd tell me the phrase, so I could get the other mission report and move on.")
            npc(P, Z, "How do you not know the phrase, comrade?")
            options(
                DialogueOption("forgot", "Uh, I forgot what the phrase was."),
                DialogueOption("left", "I must have left the outpost before they gave out the phrase."),
                DialogueOption("rumpel", "Is it Rumpelstiltskin?")
            )
        label("forgot")
            npc(P, Z, "That was very careless of you, comrade. But it is your problem, not mine.")
            goto("need")
        label("left")
            npc(P, Z, "No one left before it was given out. I was one of the first operatives to leave, and I know it.")
            goto("need")
        label("rumpel")
            npc(P, Z, "What? Comrade, I think you need your head examined when you get back.")
            goto("need")
        label("need")
            player("I need that phrase! Isn't there anything you can do?")
            exec { player, _ ->
                when {
                    inEquipment(player, Ids.RING_OF_CHAROS_A) -> loadLabel(player, "charos")
                    inInventory(player, Ids.RAW_COD) -> loadLabel(player, "cod")
                }
            }
            npc(P, Z, "I am sorry comrade, but I cannot break protocol without good reason.")
            exec { player, _ -> setAttribute(player, ATTR_REFUSED, true) }
        label("charos")
            line("The Ring of Charos persuades the penguin to help you.")
            npc(P, Z, "As you are a comrade, I suppose it is my duty to help you.")
            npc(P, Z, "The phrase is 'Do not trust the walrus'.")
            exec { player, _ -> ColdWar.setStage(player, PHRASE_KNOWN) }
        label("cod")
            npc(P, Z, "I see you have some raw cod with you comrade. I might be willing to exchange information for it, if you are willing.")
            options(DialogueOption("sure", "Sure!"), DialogueOption("keep", "Hmm, no I'll hang on to it."))
        label("keep")
        label("sure")
            exec { player, _ -> if (!removeItem(player, Item(Ids.RAW_COD))) loadLabel(player, "keep") }
            npc(P, Z, "Thank you comrade. This is like a taste of the motherland. The phrase is 'Do not trust the walrus.'")
            exec { player, _ -> ColdWar.setStage(player, PHRASE_KNOWN) }

        label("again")
            npc(P, Z, "Yes, comrade?")
            options(
                DialogueOption("need", "I need that phrase!", skipPlayer = true),
                DialogueOption("where", "Where is the outpost?", skipPlayer = true)
            )
        label("where")
            player("Where is the outpost?")
            npc(P, Z, "Haa haa haa, that is a funny joke. I like your sense of humour comrade. It would be like asking 'Where is the motherland'.")
            player("You mean they aren't the same?")
            npc(P, Z, "Haa haa haa... oh you have me in stitches.")

        label("again_outpost")
            npc(P, Z, "Yes, comrade?")
            options(DialogueOption("where", "Where is the outpost?", skipPlayer = true))
    }
}

/** The 'sheep' in Fred the Farmer's field (3579): two penguins in disguise. */
class SheepDialogue(private val start: String? = null) : DialogueLabeller() {
    private val S = Ids.THE_THING

    override fun addConversation() {
        exec { player, _ ->
            val stage = ColdWar.stage(player)
            loadLabel(player, start ?: when {
                stage !in LUMBRIDGE until COMPLETE -> "baa"
                !PenguinSuit.isPenguin(player) -> "human"
                stage == LUMBRIDGE -> "handshake"
                stage == PHRASE -> "greeted_again"
                stage == PHRASE_KNOWN -> "walrus"
                stage == FARMER -> "investigate"
                stage == FARMER_DONE -> "report"
                stage in OUTPOST until DEBRIEFED && !ColdWarDialogues.owns(player, Ids.REPORT_LUMBRIDGE) -> "report_again"
                else -> "outpost"
            })
        }

        label("baa")
            npc(S, "Baa!")

        label("human")
            player("I can't speak to the penguins when I'm not in my disguise.")

        label("handshake")
            player("I should probably do the secret handshake before I try talking to these penguins.")
            exec { player, npc -> Greeting.begin(player, npc) }

        label("greeted")
            npc(S, "What do you think you are doing? You're going to blow our cover. Get away.")
            player("But I gave the correct greeting. You have to talk to me.")
            npc(S, "Every two-bit soldier knows that salute. We won't give you the time of the day without the secret phrase. Now GO AWAY.")
            player("But the penguins at the Zoo sent me. They spoke to me without some phrase.")
            npc(S, "They are lazy, good for nothing codfish addicts. GO AWAY.")
            exec { player, _ -> ColdWar.setStage(player, PHRASE) }

        label("greeted_again")
            npc(S, "Every two-bit soldier knows that salute. We won't give you the time of the day without the secret phrase. Now GO AWAY.")

        label("walrus")
            player("Do not trust the walrus.")
            npc(S, "Fine. What do you want?")
            player("The penguin at the Zoo told me to see if you had any news.")
            npc(S, "We can't get any news in this field! All these humans keep trying to shear us!")
            npc(S, "We think the Farmer may be an agent for the other side, trying to have us assassinated by all these foolish humans. If you investigate him for us, we can finish our mission report and you can go on your way.")
            player("You want me to disguise myself as a human and talk to the Farmer? Seems like a tough request. I'll only do it if you tell me how to get to the outpost.")
            npc(S, "What do you mean 'How to get to the outpost'? Any intelligent penguin knows that.")
            player("Are you calling me dumb? Fine. You can talk to the Farmer yourself, and compromise your mission.")
            npc(S, "No, no, we'll tell you. You just deal with the Farmer.")
            exec { player, _ -> ColdWar.setStage(player, FARMER) }

        label("investigate")
            npc(S, "No, no, we'll tell you. You just deal with the Farmer.")

        label("report")
            npc(S, "Is the Farmer an agent for the other side?")
            options(
                DialogueOption("enemy", "The farmer is definitely an enemy.", "The Farmer is definitely an enemy. High ranking too, I think. He might even be the King of Lumbridge in disguise!"),
                DialogueOption("harmless", "The Farmer is harmless.", "The Farmer is harmless. The sheep, however...now they seem pretty crafty.")
            )
        label("enemy")
            npc(S, "King? I thought there was a duke, not a king.")
            player("Well, that's why he's in disguise. Duh.")
            npc(S, "This is an amazing revelation. We must include it in our report. Thank you, we'll mention your bravery.")
            exec { player, _ -> setAttribute(player, ATTR_FRED_KING, true) }
            goto("give_report")
        label("harmless")
            npc(S, "The sheep? But...They just wander around in this field all day. Trust us, we know.")
            player("Exactly! So you don't suspect them! That's why they are so cunning. Watch your backs.")
            npc(S, "You have a good point. Yes, we must warn Pescaling Pax of this new threat. We'll put it in the report and you can give it to them.")
            exec { player, _ -> setAttribute(player, ATTR_FRED_KING, false) }
            goto("give_report")
        label("give_report")
            exec { player, _ -> addItemOrDrop(player, Ids.REPORT_LUMBRIDGE); ColdWar.setStage(player, OUTPOST) }
            npc(S, "Well, off you go now!")
            player("Hey wait, you said you'd tell me where the outpost is!")
        label("outpost")
            npc(S, "You are one clueless penguin. The outpost is the iceberg to the North. The entrance is concealed by what looks like an avalanche.")
            npc(S, "When you try and go through a guard will stop you and ask for the password.")
            npc(S, "The password is cabbage. Don't forget it.")

        label("report_again")
            exec { player, _ -> addItemOrDrop(player, Ids.REPORT_LUMBRIDGE) }
            npc(S, "Well, off you go now!")
            goto("outpost")
    }
}

/** Fred the Farmer while the sheep want him investigated; the rest of the time his own dialogue answers. */
class FredDialogue : DialogueLabeller() {
    private val F = Ids.FRED

    override fun addConversation() {
        npc(F, "What are you doing on my land?")
        options(
            DialogueOption("kill", "I'm looking for something to kill."),
            DialogueOption("lost", "I'm lost."),
            DialogueOption("penguins", "I need to talk to you about penguins.")
        )
        label("kill")
            npc(ChatAnim.HALF_GUILTY, F, "What, on my land? Leave my livestock alone you scoundrel!")
        label("lost")
            npc(ChatAnim.HALF_GUILTY, F, "How can you be lost? Just follow the road east and south. You'll end up in Lumbridge fairly quickly.")
        label("penguins")
            npc(F, "About what now? What do penguins have to do with anything?")
            options(DialogueOption("bully", "Bully Fred", skipPlayer = true), DialogueOption("warn", "Warn Fred", skipPlayer = true))
        label("bully")
            player(ChatAnim.ANGRY, "Hey Fred! You've been messing with the wrong people. You better leave the penguins alone... OR ELSE!")
            npc(ChatAnim.ANGRY, F, "What are you shouting about? Don't you come into my house shouting at me.")
            player(ChatAnim.ANGRY, "I mean it Fred, I don't know whose side you're working for, but assassinating the penguin operatives is going to get you in trouble.")
            player(ChatAnim.ANGRY, "To think you'd even stoop to sending others to try and 'shear' them. Be careful, or you might find you've been shorn.")
            npc(F, "Is this some kind of joke? I'm a SHEEP farmer. That means I need to shear sheep. What are these penguins you keep talking about?")
            player("Don't play neutral with me, Fred. I see right through you. You're probably working for the squirrels, aren't you? I'll be watching Fred. I'm always watching.")
            exec { player, _ -> ColdWar.setStage(player, FARMER_DONE) }
        label("warn")
            player("You know that 'Thing' out in your field? It's two penguins in disguise.")
            npc(F, "Like I haven't heard that before.")
            player("No really, it is! They're trying to observe humans to learn our weaknesses.")
            npc(F, "Then why are they disguised as sheep?")
            player("They probably thought they'd blend in better. Anyway, I came to warn you to not annoy them too much. They're funny little guys but they seem to have a grudge against you.")
            npc(F, "You talk to these penguins?")
            player("Yes, I have a penguin suit and I know the secret greeting. I'm infiltrating them because this crazy guy Larry is convinced they are trying to take over the world or something.")
            npc(F, "Look, when these voices in your head start talking to you again, you might want to ignore them.")
            player("HEY! I'm not crazy! Larry's a little left of centre, but I'm just helping him out. The penguins really can talk.")
            npc(F, "Right, right. I believe you, sure. Maybe on your way out you could ask the sheep to herd themselves for me.")
            player("Fine. Don't believe me. Larry and I will prove you wrong. Just don't go near the penguins, Fred, not if you value your life.")
            exec { player, _ -> ColdWar.setStage(player, FARMER_DONE) }
    }
}

/**
 * The KGP agents: at the avalanche (5439), in the booth by the big doors (5440) and in the debrief room (5441). All
 * three look like 5441; which one is talking is the spawned id.
 */
class KgpDialogue(private val start: String? = null) : DialogueLabeller() {
    private val P = ChatAnim.PENGUIN_IDLE
    private val K = Ids.KGP_AGENT

    override fun addConversation() {
        exec { player, npc ->
            val stage = ColdWar.stage(player)
            loadLabel(player, start ?: when {
                !PenguinSuit.isPenguin(player) -> "human"
                npc.id == Ids.KGP_BOOTH -> "booth"
                npc.id == Ids.KGP_ENTRANCE -> when {
                    stage == OUTPOST -> "official"
                    stage in NEED_ID until HAVE_ID -> "no_id"
                    else -> "show_id"
                }
                stage == ENTER || stage == DEBRIEFED -> "debrief"
                else -> "physical"
            })
        }

        label("human")
            player("I can't speak to the penguins when I'm not in my disguise.")

        label("official")
            player("This guy looks official. I'd better do the greeting before I speak to him.")
            exec { player, npc -> Greeting.begin(player, npc) }

        label("password")
            npc(P, K, "Password?")
            player("Cabbage.")
            npc(P, K, "Let's see your ID and you can go through.")
            player("ID? No one told me anything about ID.")
            npc(P, K, "No ID, no entry!")
            exec { player, _ -> ColdWar.setStage(player, NEED_ID) }

        label("no_id")
            npc(P, K, "No ID, no entry!")

        label("show_id")
            npc(P, K, "Let's see your ID and you can go through.")
            exec { player, _ -> if (!inInventory(player, Ids.KGP_ID)) loadLabel(player, "no_id") }
            npc(P, K, "All right, you can go in. The entrance is hidden under that avalanche.")
            npc(P, K, "Once inside, go into the room to the left. You'll be debriefed there. No dawdling!")
            exec { player, _ -> ColdWar.setStage(player, ENTER) }

        label("booth")
            player("You there, let me through those doors.")
            npc(P, K, "Let's see your ID, comrade.")
            player("No problem!")
            npc(P, K, "I'm sorry comrade, you do not have the clearance to go through these doors.")

        label("debrief")
            exec { player, _ ->
                if (ColdWar.stage(player) == ENTER && !(inInventory(player, Ids.REPORT_ARDOUGNE) &&
                        inInventory(player, Ids.REPORT_LUMBRIDGE) && inInventory(player, Ids.REPORT_FAKE))) loadLabel(player, "missing")
            }
            npc(P, K, "Welcome back agent...")
            exec { player, _ -> if (player.isMale) loadLabel(player, "peach") else loadLabel(player, "pablo") }
        label("peach")
            npc(P, K, "Peach? But, aren't you...male?")
            player("It was either that or Pear.")
            npc(P, K, "Ah. Of course.")
            goto("reports")
        label("pablo")
            npc(P, K, "Pablo? But, aren't you...female?")
            player("Hippie parents, sir. They had weird ideas about names.")
            goto("reports")
        label("reports")
            npc(P, K, "So you have just returned from your mission?")
            player("Yes, and I have my mission report. I also have the mission reports from the operatives in the Ardougne Zoo and the Lumbridge sheep field.")
            npc(P, K, "How very industrious of you, agent. Please hand them over.")
            exec { player, _ ->
                if (ColdWar.stage(player) == ENTER) {
                    removeItem(player, Item(Ids.REPORT_ARDOUGNE)); removeItem(player, Item(Ids.REPORT_LUMBRIDGE)); removeItem(player, Item(Ids.REPORT_FAKE))
                    ColdWar.setStage(player, DEBRIEFED)
                }
            }
            npc(P, K, "Hmm, these reports are...intriguing.")
            npc(P, K, "It says you jumped off a hill and flew? Without assistance?")
            player("Oh yeah. It was amazing. You know, I just...flapped. Really fast.")
            npc(P, K, "Hmm, we shall have to research this.")
            exec { player, _ -> if (!isQuestComplete(player, Quests.BETWEEN_A_ROCK)) loadLabel(player, "balloon") }
            npc(P, K, "Did you really get launched out of a cannon? It seems quite risky.")
            player("It wasn't too bad. I was wearing a helmet at the time.")
            npc(P, K, "This could be very useful during battle.")
        label("balloon")
            exec { player, _ -> if (!isQuestComplete(player, Quests.ENLIGHTENED_JOURNEY)) loadLabel(player, "physical") }
            npc(P, K, "You flew in a 'hot air balloon'? What is that exactly?")
            player("Well, it was a sack of cloth with a basket attached to the bottom and when you filled it with hot air it went up.")
            npc(P, K, "Fascinating. Well done agent.")
        label("physical")
            npc(P, K, "I am satisfied with your reports. You just need to complete a physical and you will be free to roam at your leasure.")
            player("A physical? What, are they going to examine my body?")
            npc(P, K, "Oh no. It's an agility course to make sure you're still fit and able to serve. Don't worry, I'm sure you won't have any difficulty getting through it.")
            npc(P, K, "Just go through the door at the end of the room.")
            exec { player, _ -> ColdWar.setStage(player, AGILITY) }

        label("missing")
            npc(P, K, "Welcome back agent...")
            player("Yes, and I have my mission report. I also have the mission reports from the operatives in the Ardougne Zoo and the Lumbridge sheep field.")
            npc(P, K, "How very industrious of you, agent. Please hand them over.")
            exec { player, _ ->
                val missing = listOfNotNull(
                    "the Ardougne report".takeUnless { inInventory(player, Ids.REPORT_ARDOUGNE) },
                    "the Lumbridge report".takeUnless { inInventory(player, Ids.REPORT_LUMBRIDGE) },
                    "your own report".takeUnless { inInventory(player, Ids.REPORT_FAKE) })
                sendMessage(player, "You don't have ${missing.joinToString(" or ")} with you.")
            }
    }
}

/** Noodle, the Fettuccine Mafia's man on the iceberg (5443, showing 5444). */
class NoodleDialogue : DialogueLabeller() {
    private val P = ChatAnim.PENGUIN_IDLE
    private val N = Ids.NOODLE

    override fun addConversation() {
        exec { player, _ ->
            val stage = ColdWar.stage(player)
            loadLabel(player, when {
                !PenguinSuit.isPenguin(player) -> "human"
                stage == NEED_ID -> "wares"
                stage == NOODLE -> "trade"
                else -> "replace"
            })
        }

        label("human")
            player("I can't speak to the penguins when I'm not in my disguise.")

        label("wares")
            npc(P, N, "Oi, mate, 'u innerested i' sum 'wares?")
            player("Uh...maybe?")
            npc(P, N, "I go' me sum hot 'wares, mate. Wotcha need?")
            player("Well, I've misplaced me, I mean my, ID card.")
            npc(P, N, "Ah, frisky nigh' on leave, eh? Betcha furgo' yur missin repor' 'oo.")
            player("Yeah, my missin repor'. I think I need one of them too.")
            npc(P, N, "Well, mate. 'U scratch me back, I stab urs, right?")
            player("What? No, no stabbing.")
            npc(P, N, "I men' in a good way. I wan' sumpin in exy-change. Ima in need of sum swamp tur.")
            player("Tur? Do you mean tar?")
            npc(P, N, "Thas wha' I sed, innit? I need sum feathers 'oo. Foive of 'em.")
            player("So you need swamp tar and five feathers. Will chicken feathers do?")
            npc(P, N, "Yea, begreat. Then I'll guv yea 'ur stuff.")
            exec { player, _ -> ColdWar.setStage(player, NOODLE) }

        label("trade")
            npc(P, N, "Yuv go' the stuff?")
            options(
                DialogueOption("got", "Yeah, I got it."),
                DialogueOption("need", "What did you need?"),
                DialogueOption("nvm", "Never mind."),
                DialogueOption("market", "Tell me about this black market.", "Tell me about this black market you run. Seems kind of risky.")
            )
        label("nvm")
        label("got")
            exec { player, _ ->
                val tar = inInventory(player, Ids.SWAMP_TAR)
                val feathers = amountInInventory(player, Ids.FEATHER) >= 5
                when {
                    !tar && !feathers -> loadLabel(player, "neither")
                    !feathers -> loadLabel(player, "no_feathers")
                    !tar -> loadLabel(player, "no_tar")
                }
            }
            npc(P, N, "Oi, cheers. 'Ers 'ur stuff, now git outta 'ere.")
            exec { player, _ ->
                if (removeItem(player, Item(Ids.SWAMP_TAR)) && removeItem(player, Item(Ids.FEATHER, 5))) {
                    addItemOrDrop(player, Ids.KGP_ID)
                    addItemOrDrop(player, Ids.REPORT_FAKE)
                    ColdWar.setStage(player, HAVE_ID)
                }
            }
        label("neither")
            npc(P, N, "Whers me swamp tur 'n feathers, mate?")
        label("no_feathers")
            npc(P, N, "Whers me feathers, mate?")
        label("no_tar")
            npc(P, N, "Whers me swamp tur, mate?")
        label("need")
            npc(P, N, "I need swamp tur and foive feathers, mate.")
        label("market")
            npc(P, N, "Nah ain't risky. Bu' I dun run it. Me bruva, Alfredo, does. E runs the Fettuccine Mafia.")
            player("Riiiight. Fettucine Mafia. I'll remember that.")

        label("replace")
            npc(P, N, "Need summat?")
            player("Yeah, I need some replacements.")
            exec { player, _ -> if (!ColdWarDialogues.owns(player, Ids.KGP_ID)) loadLabel(player, "give_id") }
            npc(P, N, "U dunna need ID.")
            goto("check_report")
        label("give_id")
            exec { player, _ -> addItemOrDrop(player, Ids.KGP_ID) }
            goto("check_report")
        label("check_report")
            exec { player, _ ->
                if (ColdWar.stage(player) >= DEBRIEFED || !ColdWarDialogues.owns(player, Ids.REPORT_FAKE)) loadLabel(player, "give_report")
            }
            npc(P, N, "Oi, 'u got 'ur repor'.")
        label("give_report")
            exec { player, _ -> if (ColdWar.stage(player) < DEBRIEFED && !ColdWarDialogues.owns(player, Ids.REPORT_FAKE)) addItemOrDrop(player, Ids.REPORT_FAKE) }
    }
}

/** Ping (5437) and Pong (5438), the outpost's bards. */
class BardsDialogue : DialogueLabeller() {
    private val P = ChatAnim.PENGUIN_IDLE
    private val PING = Ids.PING
    private val PONG = Ids.PONG

    override fun addConversation() {
        exec { player, _ ->
            val stage = ColdWar.stage(player)
            loadLabel(player, when {
                stage == BARDS -> "doors"
                stage == INSTRUMENTS -> "brought"
                else -> "vibes"
            })
        }

        label("doors")
            player("You look like...knowledgeable...penguins. What's through those doors at the end of the hall?")
            npc(P, PONG, "Hey man, don't stress. Those doors open new worlds, man. Like, new rooms too.")
            player("Yes, well, I would like to know what rooms.")
            npc(P, PING, "Like, the War Room and stuff like that, dude. Wicked stuff. Too bad only 'the man' gets to go through.")
            player("Humans can go through?")
            npc(P, PONG, "No, man. He just means the authority. The MAN, you know?")
            player("Who are you? You don't really look like KGP agents.")
            npc(P, PING, "Dude, we are bards. We sing of the glories of the common penguin. We are also supposed to record history, but man, it is so HIS story. Like, the MAN's story.")
            player("Penguins have bards?")
            npc(P, PING, "Totally, dude. You want to hear one of our songs?")
            player("Sure, I haven't got anything to lose, except my eardrums.")
            npc(P, PONG, "Well, like, we can't play it in THIS now. Maybe at a later now. We don't have any instruments to accompany our great song.")
            player("But this room is filled with instruments.")
            npc(P, PONG, "Yeah man, but they come from the south, where humans have thumbs to play them with. We don't have thumbs. Also, the Pescaling had our old ones confiscated for being too loud.")
            player("Way harsh, man.")
            npc(P, PING, "But dude, I was reading, and there are instruments we could play. I read about one called bongos. They just need to be hit.")
            npc(P, PONG, "But we need two instruments, man. Like, to make it harmonious with the vibes.")
            player("What about a cowbell? You don't need thumbs for that.")
            npc(P, PONG, "Righteous man. So you'll get a cowbell and bongos for us and we'll rock out. We'll be so harmonious, no Pescallion could complain.")
            player("Wait, why am I getting these instruments?")
            npc(P, PONG, "Because your aura says you should.")
            exec { player, _ -> ColdWar.setStage(player, INSTRUMENTS) }

        label("brought")
            npc(P, PONG, "Man, did you bring the instruments to us?")
            options(DialogueOption("what", "What did I need to get you?"), DialogueOption("yes", "Yes."), DialogueOption("no", "No."))
        label("no")
        label("what")
            npc(P, PONG, "We want a cowbell and a set of bongos.")
        label("yes")
            exec { player, _ ->
                val bell = inInventory(player, Ids.COWBELLS)
                val bongos = inInventory(player, Ids.BONGOS)
                when {
                    !bell && !bongos -> loadLabel(player, "none")
                    !bongos -> loadLabel(player, "no_bongos")
                    !bell -> loadLabel(player, "no_bell")
                }
            }
            npc(P, PONG, "Dude, good job on the instruments. Just let us set up and we'll get going.")
            exec { player, _ ->
                if (removeItem(player, Item(Ids.COWBELLS)) && removeItem(player, Item(Ids.BONGOS))) later(player) { BardsCutscene(player).start() }
            }
        label("none")
            npc(P, PONG, "You didn't bring the instruments.")
        label("no_bongos")
            npc(P, PONG, "You didn't bring the bongos.")
        label("no_bell")
            npc(P, PONG, "You didn't bring a cowbell.")

        label("vibes")
            npc(P, PONG, "Righteous man. So you'll get a cowbell and bongos for us and we'll rock out. We'll be so harmonious, no Pescallion could complain.")
    }
}

/** The Agility Instructor at the end of the course (5447). */
class InstructorDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.PENGUIN_IDLE, Ids.AGILITY_INSTRUCTOR, "Well done soldier! You've successfully completed the physical. You're free to do as you like.")
        player("What do I do now?")
        npc(ChatAnim.PENGUIN_IDLE, Ids.AGILITY_INSTRUCTOR, "Just go through the gate in the fence and use the same door you came out of. You can come back whenever you like to tone up your body.")
    }
}

/** The Army Commander drilling the penguins outside the course (5448). */
class CommanderDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("All those penguins, what are they doing?")
        npc(ChatAnim.PENGUIN_IDLE, Ids.ARMY_COMMANDER, "Ah, they are doing drills! Getting ready for the invasion. What a glorious day that will be!")
        player("Invasion? Of...")
        npc(ChatAnim.PENGUIN_IDLE, Ids.ARMY_COMMANDER, "Yes, yes, I know we all get excited. But, I need you to get out of the way. Move along!")
    }
}

/** The talking dairy cow in Zanaris (12111), who gives up her bell. Opened with a cow (NPC 81) for her chat head. */
class ZanarisCowDialogue : core.game.dialogue.DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val F = core.game.dialogue.FacialExpression.NEUTRAL
        when (stage) {
            0 -> npcl(F, "What are yooo interrupting me for? Can't you see I'm working here?").also { stage++ }
            1 -> npcl(F, "Moo, what do yoooou think you're doing?").also { stage++ }
            2 -> playerl(core.game.dialogue.FacialExpression.HALF_GUILTY, "Err... Nothing. Just checking that your cowbell was working. Don't want you to get lost!").also { stage++ }
            3 -> npcl(F, "How exactly am I going to get lost when I'm tied down? What were yooo really doing?").also { stage++ }
            4 -> playerl(core.game.dialogue.FacialExpression.HALF_GUILTY, "I don't think you'll believe me.").also { stage++ }
            5 -> npcl(F, "I'm a talking cow, I'll believe almost anything.").also { stage++ }
            6 -> playerl(F, "Fine. I need the bell to trick some penguins into helping me get into their secret lair.").also { stage++ }
            7 -> npcl(F, "Well why didn't you say so? I've got a ton of these things. Go ahead and take the bell.").also { stage++ }
            8 -> { end(); addItemOrDrop(player!!, Ids.COWBELLS); sendMessage(player!!, "You take the cow's bell") }
        }
    }
}
