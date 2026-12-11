package content.quest.perilsoficemountain

import content.quest.perilsoficemountain.PerilsListeners.Companion.ALTHRIC
import content.quest.perilsoficemountain.PerilsListeners.Companion.ARBLENAP
import content.quest.perilsoficemountain.PerilsListeners.Companion.BORDISS
import content.quest.perilsoficemountain.PerilsListeners.Companion.DRORKAR
import content.quest.perilsoficemountain.PerilsListeners.Companion.LAKKI
import content.quest.perilsoficemountain.PerilsListeners.Companion.NURMOF
import content.quest.perilsoficemountain.PerilsListeners.Companion.ORACLE
import content.quest.perilsoficemountain.PerilsOfIceMountain.Companion as Q
import content.data.Quests
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item

/*
 * Talk-to dialogues of Perils of Ice Mountain, word for word from the RuneScape wiki's transcript of the quest
 * (archive/online/rs/transcripts-quests/Transcript_Perils of Ice Mountain.wikitext). Brother Bordiss's silent lines are
 * empty in the transcript and are shown as "...". Lines longer than a chat box holds are split at a sentence.
 */

private fun male(player: Player?) = player?.appearance?.isMale != false

/** Lakki beside his broken cart, until his delivery is made. */
class LakkiDialogue : DialogueLabeller() {
    private fun l(vararg m: String) = npc(ChatAnim.OLD_NORMAL, LAKKI, *m)

    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (Q.stage(player) == 0) "start" else "after") }

        label("start")
            npc(ChatAnim.OLD_DISTRESSED, LAKKI, "Oh dear, oh dear.")
            options(
                DialogueOption("matter", "What's the matter?"),
                DialogueOption("end", "I don't have the time to talk to you.")
            )

        label("matter")
            npc(ChatAnim.OLD_DISTRESSED, LAKKI, "I'm going to lose my job! One crate is missing.")
            npc(ChatAnim.OLD_DISTRESSED, LAKKI, "I have to get them all to Drorkar's power station. He'll kill me!")
            goto("menu") // a label is a stage of its own: the line above does not run on into it
        label("menu")
            options(
                DialogueOption("stressful", "Maybe you should get a less stressful job."),
                DialogueOption("help", "I could help you find the crate."),
                DialogueOption("power", "Drorkar? Power station?"),
                DialogueOption("crates", "What's in the crates?"),
                DialogueOption("end", "I don't have time to talk to you.", "I don't have the time to talk to you.")
            )

        label("stressful")
            l("I won't have a job at all, at this rate.")
            options(
                DialogueOption("help", "I could help you find the crate."),
                DialogueOption("crates", "What's in the crates?"),
                DialogueOption("end", "I don't have time to talk to you.", "I don't have the time to talk to you.")
            )

        label("help")
            exec { player, _ ->
                if (!Q.quest(player).hasRequirements(player)) loadLabel(player, "unready")
                else startQuest(player, Quests.PERILS_OF_ICE_MOUNTAIN)
            }
            npc(ChatAnim.OLD_HAPPY, LAKKI, "Could you? Thank you!")
            l("I've just come up the western road. It must be along the road somewhere.")
            l("When you find it, please take it to Drorkar in the power station by the mine. I can't wait any longer. I'll deliver these crates and tell him you're coming.")

        label("unready")
            line("You do not meet the requirements to start : 'Perils of Ice Mountain'.")

        label("power")
            l("Drorkar's my boss. He needs these...crates...for his power station. It's powering Nurmof's pickaxe machine.")
            goto("menu")

        label("crates")
            l("Oh, just...parts. Replacement parts for Drorkar's power station.")
            goto("menu")

        label("after")
            l("Have you found the crate yet?")
            player("Not yet.")
            npc(ChatAnim.OLD_DISTRESSED, LAKKI, "Please hurry. I've got to get the crates to Drorkar's power station or I'll lose my job.")
            options(
                DialogueOption("end", "I'll get back to looking for the crate."),
                DialogueOption("end", "I don't have the time to talk to you."),
                DialogueOption("power", "Drorkar? Power station?"),
                DialogueOption("crates", "What's in the crates?")
            )

        label("end")
    }
}

/** Drorkar in his power station, from before the quest until Nurmof sends him home. */
class DrorkarDialogue : DialogueLabeller() {
    private fun d(vararg m: String) = npc(ChatAnim.OLD_NORMAL, DRORKAR, *m)
    private fun angry(vararg m: String) = npc(ChatAnim.OLD_ANGRY1, DRORKAR, *m)

    override fun addConversation() {
        exec { player, _ ->
            val s = Q.stage(player)
            loadLabel(player, when {
                s == Q.STARTED || s == Q.CRATE_FOUND -> "delivery"
                s in Q.LETTER..Q.AVALANCHE -> "now"
                s == Q.TENT_FIXED || s == Q.SEE_NURMOF -> "again"
                s in Q.NURMOF_TOLD until Q.COMPLETE -> "again-late"
                else -> "no"
            })
        }

        label("delivery")
            d("Are you here with the last part of the delivery?")
            options(
                DialogueOption("yes", "Yes."),
                DialogueOption("no", "No.", skipPlayer = true),
                DialogueOption("what", "What is the delivery?")
            )

        label("yes")
            exec { player, _ -> if (!inInventory(player, Q.CRATE)) loadLabel(player, "no-crate") }
            npc(ChatAnim.OLD_HAPPY, DRORKAR, "About time. Now I can finally bring the station up to full capacity.")
            exec { player, _ ->
                PerilsScenes.fadeOut(player)
                if (removeItem(player, Q.CRATE)) {
                    addItemOrDrop(player, Q.LETTER_ITEM)
                    Q.setStage(player, Q.LETTER)
                }
                runTask(player, 3) { PerilsScenes.fadeIn(player) }
            }
            item(Item(Q.CRATE), "Drorkar's assistant takes a large egg from the crate and carries it to the other room of the power station.")
            d("Now, since you're here, I've got another job for you. Take this letter to Brother Bordiss in the Monastery, to the north-east of here.")
            options(
                DialogueOption("errand", "I'm not your errand boy.", optionIf = { p, _ -> male(p) }),
                DialogueOption("errand", "I'm not your errand girl.", optionIf = { p, _ -> !male(p) }),
                DialogueOption("end", "Okay."),
                DialogueOption("poor", "What are you doing to those poor hatchling dragons?")
            )

        label("no-crate")
            d("Where is it, then?")
            player("Actually, I don't have it.")

        label("errand")
            d("Oh, honestly. It's a quest, then. Deliver it and you'll get a Quest Point and a bunch of 'Letter-delivering' XP, or something. Now get going!")
            options(
                DialogueOption("end", "Okay."),
                DialogueOption("poor", "What are you doing to those poor hatchling dragons?"),
                DialogueOption("lose", "Will the delivery guy lose his job?")
            )

        label("no")
            d("If you see the delivery guy, tell him he'd better get here or he's out of a job. Now, what do you want?")
            options(
                DialogueOption("place", "What is this place?"),
                DialogueOption("quest", "Do you have a quest for me?"),
                DialogueOption("what", "What is the delivery?")
            )

        label("place")
            d("This, human, is the future.")
            d("This generator provides power for the mine's machinery, all day, every day! It will dramatically increase industrial productivity and enhance the dwarven economy.")
            options(
                DialogueOption("how", "How does it work?"),
                DialogueOption("powering", "What is it powering?")
            )

        label("how")
            d("It uses a turbine driven by the hot air from people asking stupid questions.")
            options(
                DialogueOption("really", "Really?"),
                DialogueOption("sarcastic", "There's no need to be sarcastic."),
                DialogueOption("end", "Forget it. I don't care anyway.", "Forget it. I don't care, anyway.")
            )

        label("really")
            angry("Of course not, you idiot! But I'm hardly going to give industrial secrets to anyone who turns up. Now, leave me alone.")

        label("sarcastic")
            angry("Then don't ask stupid questions! This is cutting-edge dwarven technology and I'm not going to give away its secrets to anyone who turns up.")

        label("powering")
            d("At the moment, Nurmof's pickaxe machine. He was having trouble meeting demand, so he automated the construction process. His machine needed a power source and that's where we came in.")
            d("That's just the start! As there are more pickaxes, there will be more metal being mined. This metal will need to be turned into products.")
            npc(ChatAnim.OLD_HAPPY, DRORKAR, "So, there will be more machines and more power stations like this one to power them, and so on, towards a prosperous future!")

        label("quest")
            d("Oh, yes, a quest for a brave adventurer. I want you to fetch me the Helmet of the Dwarf Lords from the Mountains of Gold. Then I will reward you with a magic pickaxe.")
            angry("No, I don't have a quest! Do I look like some layabout who needs passing adventurers to do his work for him? Now, I've got work to do, so let me get to it.")

        label("what")
            d("New resources for the power station.")
            player("What resources?")
            d("Oh, yes, like I'm going to give industrial details to anyone who walks in.")

        label("lose")
            d("I'm not sure yet. It depends what mood I'm in when I get back to Keldagrim and speak to his manager.")
            options(
                DialogueOption("fault", "It wasn't his fault."),
                DialogueOption("horrible", "That's horrible."),
                DialogueOption("end", "Fair enough.")
            )

        label("fault")
            angry("Of course it was his fault! He should have been more careful.")
            options(
                DialogueOption("end", "Fair enough."),
                DialogueOption("poor", "What are you doing to those poor hatchling dragons?"),
                DialogueOption("end", "Goodbye.")
            )

        label("poor")
            d("Oh, honestly. Another bleeding-heart human 'hero' thinks ${if (male(player)) "he" else "she"} can tell me what I can or can't do.")
            d("Listen, dragons' stomachs are some of the most efficient heat production systems in the world.")
            d("Normally, only adult dragons breathe fire, but if the young are force-fed coal then they can burn it more efficiently than any furnace.")
            options(
                DialogueOption("end", "Fair enough."),
                DialogueOption("cruel", "But it's cruel!")
            )

        label("cruel")
            angry("I don't have to justify myself to you! These dragons are the property of the Keldagrim Mining Consortium and we can do what we like with them.")
            angry("Concern over animal welfare cannot be allowed to hold back the glorious march of industrial progress!")
            options(
                DialogueOption("end", "Fair enough."),
                DialogueOption("lose", "Will the delivery guy lose his job?"),
                DialogueOption("end", "Goodbye.")
            )

        label("horrible")
            d("It's a privilege of being rich and powerful.")
            options(
                DialogueOption("end", "Fair enough."),
                DialogueOption("poor", "What are you doing to those poor hatchling dragons?"),
                DialogueOption("end", "Goodbye.")
            )

        label("now")
            d("What do you want now?")
            options(
                DialogueOption("lost", "I lost the letter you gave me.", optionIf = { p, _ -> Q.stage(p) == Q.LETTER && !inInventory(p, Q.LETTER_ITEM) }),
                DialogueOption("lose", "Will the delivery guy lose his job?"),
                DialogueOption("poor", "What are you doing to those poor hatchling dragons?")
            )

        label("lost")
            exec { player, _ -> if (freeSlots(player) == 0) loadLabel(player, "lost-full") }
            d("Oh, that's quite all right. Luckily, I enjoy nothing better than writing extra copies of the letter so that an idiotic human can lose them.")
            player("Really?")
            exec { player, _ -> if (!inInventory(player, Q.LETTER_ITEM)) addItemOrDrop(player, Q.LETTER_ITEM) }
            angry("Of course not, you idiot! Now, don't lose it again.")
            options(
                DialogueOption("lose", "Will the delivery guy lose his job?"),
                DialogueOption("poor", "What are you doing to those poor hatchling dragons?"),
                DialogueOption("end", "Goodbye.")
            )

        label("lost-full")
            d("Then free up some inventory space and talk to me again.")

        label("again")
            d("You again? What is it now?")
            options(
                DialogueOption("shut", "You've got to shut down this power station.", "You've got to shut down this power station!"),
                DialogueOption("gave", "I gave your letter to Brother Bordiss."),
                DialogueOption("lose", "Will the delivery guy lose his job?"),
                DialogueOption("poor", "What are you doing to those poor hatchling dragons?"),
                DialogueOption("end", "Nothing.")
            )

        label("shut")
            d("Really? Why is that, then?")
            goto("shut-menu") // a label is a stage of its own: the line above does not run on into it
        label("shut-menu")
            options(
                DialogueOption("bordiss", "Bordiss said it shouldn't have been built."),
                DialogueOption("flowers", "It's making the monks' flowers die."),
                DialogueOption("icefiends", "It's making the icefiends extinct.", "It's making the icefiends extinct. It's so much hotter than before, so they're melting."),
                DialogueOption("oracle", "The Oracle predicted it would cause the end of civilisation!"),
                DialogueOption("end", "Never mind.")
            )

        label("bordiss")
            d("Bordiss? Pah! Bordiss is a failure. He's not fit to call himself a dwarf.")
            angry("He was too drunk and disorganised to finish his plans for an alternative power station. Now, he sits around all day with his little holier-than-thou club and thinks he can lecture ME?")
            options(
                DialogueOption("alternative", "What alternative power station?"),
                DialogueOption("flowers", "It's making the monks' flowers die."),
                DialogueOption("icefiends", "It's making the icefiends extinct.", "It's making the icefiends extinct. It's so much hotter than before, so they're melting."),
                DialogueOption("oracle", "The Oracle predicted it would cause the end of civilisation!"),
                DialogueOption("end", "Never mind.")
            )

        label("alternative")
            d("Oh, it was a crazy idea. It was clear it would never have worked. Forget I even mentioned it.")

        label("flowers")
            d("Monks' flowers? Who cares about some stupid monks' flowers?")
            player("Well, the monks do.")
            angry("Monks? Flowers? Pah! Things like natural beauty and spiritual fulfillment cannot be allowed to get in the way of industry!")
            d("Ahem. I mean, naturally the death of the flowers is a bad thing but there is no conclusive evidence linking it to this power station.")
            goto("shut-menu")

        label("icefiends")
            d("That's nothing to do with us. It's all due to cows breaking wind. Oh, and volcanoes.")
            player("But cows have always done that and there aren't any more volcanoes than before. Why is it getting hotter now?")
            d("What I mean is, things that we dwarves or humans do can't possibly have an effect on the environment. The atmosphere and the ocean are endless reservoirs that can be dumped into without any repercussions!")
            d("Now, leave me alone. I'm trying to increase the station's output.")
            goto("shut-menu")

        label("oracle")
            d("The Oracle?")
            player("Yes! She talked about icebergs melting, Entrana being flooded and Varrock turning into a desert!")
            d("Oh, honestly. The idea that emissions from a station like this could affect the world's temperature are plain unfounded.")
            d("These so-called 'oracles' are just out to make a quick gold piece out of your gullibility.")
            player("How does that work? She didn't even ask for any money!")
            d("-whereas, I'm paid by the people who designed this power station, so you know I'm impartial. I say that this power station can't possibly be the problem.")
            exec { player, _ -> if (Q.stage(player) == Q.TENT_FIXED) Q.setStage(player, Q.SEE_NURMOF) }
            d("Anyway, it's not my decision. If you want to shut us down so badly then talk to Nurmof. I'm sure he'll be delighted that you want to shut down the power source for his new pickaxe machine.")
            options(
                DialogueOption("bordiss", "Bordiss said it shouldn't have been built."),
                DialogueOption("flowers", "It's making the monks' flowers die."),
                DialogueOption("icefiends", "It's making the icefiends extinct.", "It's making the icefiends extinct. It's so much hotter than before, so they're melting."),
                DialogueOption("nurmof", "I'll go and talk to Nurmof, then.")
            )

        label("nurmof")
            d("You do that. You'll find him down inside the Dwarven Mine, right underneath this power station.")

        label("gave")
            d("Good! About time.")
            player("He says he didn't say the power station couldn't be built; he said it shouldn't be built.")
            d("Oh dear, oh dear! I suppose we'd better pull it down now because Brother Bordiss thinks we might be doing a bad thing.")
            player("Really?")
            angry("Don't be stupid!")
            goto("again")

        label("again-late")
            d("You again? What is it now?")
            options(
                DialogueOption("shut", "You've got to shut down this power station.", "You've got to shut down this power station!"),
                DialogueOption("plans", "Do you know where the plans to Bordiss's power station are?", optionIf = { p, _ -> !inInventory(p, Q.DWARVEN_KEY) && !inInventory(p, Q.PLANS) }),
                DialogueOption("key", "Why did you have Bordiss's key?", optionIf = { p, _ -> inInventory(p, Q.DWARVEN_KEY) }),
                DialogueOption("have-plans", "I have the plans to Bordiss's windmill!", optionIf = { p, _ -> inInventory(p, Q.PLANS) }),
                DialogueOption("end", "Nothing.")
            )

        label("plans")
            npc(ChatAnim.OLD_SNEAKY, DRORKAR, "Who told you about the windmill?")
            player("Nurmof did.")
            d("No. In fact, I'm fairly sure that Bordiss destroyed the plans.")
            d("Yes, that's it. He destroyed the plans because he realised they could never possibly work. So, there's no point in looking for them, because they don't exist.")

        label("key")
            angry("What? I put that key in my personal storage crate! Give it back at once.")
            player("No way, I'm going to expose you as a thief.")
            angry("Do you know who you're talking to, little human? I am an agent of the Keldagrim Mining Consortium. We'll crush you!")

        label("have-plans")
            npc(ChatAnim.OLD_SNEAKY, DRORKAR, "Oh, thank goodness you found them, just give them to me now and I'll keep them safe.")
            player("No chance!")

        label("end")
    }
}

/** Brother Bordiss and Brother Althric in the Monastery garden, and Bordiss at his wind power station afterwards. */
class MonasteryDialogue(private val althric: Boolean) : DialogueLabeller() {
    private fun b(vararg m: String) = npc(ChatAnim.OLD_NORMAL, BORDISS, *m)
    private fun silent() = npc(ChatAnim.OLD_NORMAL, BORDISS, "...")
    private fun a(vararg m: String) = npc(ChatAnim.NEUTRAL, ALTHRIC, *m)

    override fun addConversation() {
        exec { player, _ ->
            val s = Q.stage(player)
            loadLabel(player, if (althric) when {
                s == Q.ROSES_WILT -> "dying"
                s == Q.COMPOST -> "compost"
                s == Q.WATER || s == Q.WATERED -> "composted"
                else -> "nice"
            } else when {
                s == Q.LETTER -> "letter"
                s >= Q.COMPLETE -> "after"
                inInventory(player, Q.PLANS) && s == Q.BORDISS_TOLD -> "have-plans"
                s == Q.NURMOF_TOLD -> "plans"
                s == Q.BORDISS_TOLD && getAttribute(player, Q.ATTR_KEY_SHOWN, false) -> "got-plans"
                s == Q.BORDISS_TOLD && inInventory(player, Q.DWARVEN_KEY) -> "key-menu"
                s == Q.BORDISS_TOLD -> "no-key"
                else -> "silent"
            })
        }

        label("letter")
            silent()
            a("I'm afraid Brother Bordiss has taken a vow of silence.")
            silent()
            options(
                DialogueOption("give", "I have a letter for you."),
                DialogueOption("vow", "So you've taken a vow of silence, then?"),
                DialogueOption("nothing", "[Say nothing]", skipPlayer = true)
            )

        label("give")
            exec { player, _ -> if (!inInventory(player, Q.LETTER_ITEM)) loadLabel(player, "lost") }
            item(Item(Q.LETTER_ITEM), "Brother Bordiss reads the letter with growing anger.")
            npc(ChatAnim.OLD_ANGRY1, BORDISS, "Zamorak's fiery hooves!")
            npc(ChatAnim.SCARED, ALTHRIC, "Brother Bordiss! Your vow of silence!")
            npc(ChatAnim.OLD_ANGRY1, BORDISS, "It's Drorkar! First he builds his great Zamorakian smoke-machine, and now he's sent me this letter taunting me about it! That filthy little-")
            npc(ChatAnim.ANGRY, ALTHRIC, "Bordiss! Language!")
            npc(ChatAnim.OLD_ANGRY1, BORDISS, "Look what he's written! 'My coal-dragon power station is now running at full capacity. You said this could never be done, but I have proved to be the better dwarf.'")
            npc(ChatAnim.OLD_ANGRY1, BORDISS, "Lies! I didn't say it couldn't be done, I said it shouldn't be done! This power station will be a disaster for dwarves and everyone else.")
            a("Brother, you are letting Zamorak's anger overtake you. You have been such a pious servant of Saradomin; do not stray from the path now.")
            npc(ChatAnim.OLD_SAD, BORDISS, "I...I am sorry, Brother Althric. I will renew my vow of silence.")
            a("I am sorry for my brother's outburst. The path of the Saradominist monk is a demanding one and Brother Bordiss is one of our newest acolytes, so I am sure you will forgive him.")
            exec { player, _ -> if (removeItem(player, Q.LETTER_ITEM)) Q.setStage(player, Q.ROSES_WILT) }
            a("Once my brother has achieved true peace and serenity he will never make similar-")
            npc(ChatAnim.EXTREMELY_SHOCKED, ALTHRIC, "Great Saradomin!")
            player("What's the matter?")
            npc(ChatAnim.SCARED, ALTHRIC, "My roses! Look! They're dying!")
            goto("dying")

        label("lost")
            silent()
            player("...but I seem to have lost it.")
            silent()

        label("vow")
            silent()
            player("How's that working out for you?")
            silent()
            player("Well, I suppose I'll leave you to it, then.")
            silent()

        label("nothing")
            player("...")
            silent()
            player("...")
            silent()
            npc(ChatAnim.ANNOYED, ALTHRIC, "Will you two keep it down? I'm trying to concentrate.")

        label("silent")
            silent()
            options(
                DialogueOption("vow", "So you've taken a vow of silence, then?"),
                DialogueOption("nothing", "[Say nothing]", skipPlayer = true)
            )

        label("dying")
            npc(ChatAnim.SAD, ALTHRIC, "My poor red roses! Look at them. They're dying!")
            options(
                DialogueOption("why", "Why are they dying?"),
                DialogueOption("help", "Can I help?"),
                DialogueOption("dont-care", "I don't care about your red roses!")
            )

        label("why")
            a("These red roses were imported from a cold northern island. It was already warmer than they're used to and now it's getting so hot that it's too much for them!")
            a("The other roses look like they're safe, for now, but if it keeps on getting hotter I think they might die too.")
            options(
                DialogueOption("hotter", "Yes, it does feel a bit hotter."),
                DialogueOption("help", "Can I help?"),
                DialogueOption("dont-care", "I don't care about your red roses!")
            )

        label("hotter")
            npc(ChatAnim.THINKING, ALTHRIC, "I don't understand it. The wind from Ice Mountain has always given us a nice cool climate. Recently, it seems to have been getting hotter, for some reason.")
            a("Actually, it started getting hotter when Brother Bordiss joined us. Obviously, I don't think he's to blame!")
            options(
                DialogueOption("help", "Can I help?"),
                DialogueOption("dont-care", "I don't care about your red roses!")
            )

        label("help")
            exec { player, _ -> if (Q.stage(player) == Q.ROSES_WILT) Q.setStage(player, Q.COMPOST) }
            npc(ChatAnim.HAPPY, ALTHRIC, "Could you? Thank you so much!")
            a("If you applied some compost and then watered the roses, they would recover, at least for now.")
            options(
                DialogueOption("end", "I'll go and get some compost."),
                DialogueOption("why", "Why are they dying?")
            )

        label("dont-care")
            npc(ChatAnim.CRYING, ALTHRIC, "*sniff*", "May the peace of Saradomin...sniff...go with you brother.")

        label("compost")
            npc(ChatAnim.SAD, ALTHRIC, "My poor red roses! Have you fetched the compost for them yet?")
            options(
                DialogueOption("end", "I'll go and get some compost.", optionIf = { p, _ -> !PerilsListeners.hasCompost(p) }),
                DialogueOption("have-compost", "I have some compost here.", optionIf = { p, _ -> PerilsListeners.hasCompost(p) }),
                DialogueOption("why", "Why are they dying?"),
                DialogueOption("dont-care", "I don't care about your red roses!")
            )

        label("have-compost")
            npc(ChatAnim.HAPPY, ALTHRIC, "Oh! Thank you! Could you apply it to the red roses, please?")

        label("composted")
            npc(ChatAnim.SAD, ALTHRIC, "My poor red roses! Have you fetched the compost for them yet?")
            options(
                DialogueOption("put", "I've put the compost on them."),
                DialogueOption("why", "Why are they dying?"),
                DialogueOption("dont-care", "I don't care about your red roses!")
            )

        label("put")
            npc(ChatAnim.HAPPY, ALTHRIC, "Oh! Thank you! Now, if you could just water them, I think they would be okay - as long as it doesn't get any hotter.")

        label("nice")
            player("Very nice rosebushes you have here.")
            npc(ChatAnim.HAPPY, ALTHRIC, "Yes, they are. Thank you so much for helping me to save them.")

        label("plans")
            silent()
            options(
                DialogueOption("ask", "Nurmof says you made plans for an alternative power station."),
                DialogueOption("vow", "So you've taken a vow of silence, then?", "So, you've taken a vow of silence, then?"),
                DialogueOption("nothing", "[Say nothing]", skipPlayer = true)
            )

        label("ask")
            silent()
            player("I ask because an alternative power station would be kind of useful right now.")
            silent()
            player("Can't you tell me about it?")
            npc(ChatAnim.OLD_ANGRY1, BORDISS, "Gah! I can't keep quiet any more!")
            npc(ChatAnim.SCARED, ALTHRIC, "Brother Bordiss! Your vow!")
            b("Yes, I made plans for a different power station. One that wouldn't need replacement dragons and wouldn't create that infernal smoke like Drorkar's Zamorakian-")
            npc(ChatAnim.ANGRY, ALTHRIC, "Language, brother!")
            player("So, what happened to these plans?")
            b("The night before I was meant to present the plans, Drorkar and I had some drinks together, but I drank too much.")
            b("When I woke up the next morning, I had a terrible headache and I couldn't remember what happened the night before. I couldn't find the key to my chest anywhere!")
            b("I was sure I had the key on me when I met Drorkar but, afterwards, it was gone. I asked Drorkar if he'd seen it but he just kind of smiled and said 'no'.")
            npc(ChatAnim.OLD_SAD, BORDISS, "My plans were in the chest and, without the key, I couldn't get at them. I was a failure as a dwarf. So, I came to the Monastery to atone. I vowed to never drink or speak again.")
            npc(ChatAnim.OLD_SAD, BORDISS, "Now, I've failed at that, as well.")
            player("We have to find the plans! The dragon power station will destroy the world, but Nurmof won't consider changing it without the plans.")
            exec { player, _ -> Q.setStage(player, Q.BORDISS_TOLD) }
            b("They're still within my chest in the Dwarven Mine, near Drogo's shop. But the chest is warded with magic - there's just no way to open it without the key.")
            exec { player, _ -> if (inInventory(player, Q.DWARVEN_KEY)) loadLabel(player, "show-key") }
            b("If you find the key, get the plans from the chest and show them to Nurmof. When you open the chest, you need to press a hidden catch on the side of the lock or the key won't turn.")

        label("no-key")
            silent()
            options(
                DialogueOption("find-key", "I'll go and try to find your key, then."),
                DialogueOption("vow", "So, you've taken a vow of silence, then?"),
                DialogueOption("nothing", "[Say nothing]", skipPlayer = true)
            )

        label("find-key")
            b("I lost it having drinks with Drorkar, before the power station was built. I was sure I had the key on me when I met Drorkar, but afterwards it was gone.")
            b("It must have fallen out of my pocket or something. I asked Drorkar if he'd seen it but he just kind of smiled and said 'no'.")

        label("key-menu")
            silent()
            options(
                DialogueOption("show-key", "Is this your key?", skipPlayer = true),
                DialogueOption("nothing", "[Say nothing]", skipPlayer = true)
            )

        label("show-key")
            player("Is this your key?")
            item(Item(Q.DWARVEN_KEY), "You show the key to Bordiss.")
            npc(ChatAnim.OLD_HAPPY, BORDISS, "Saradomin be praised! That's the key! Where did you find it?")
            player("It was in Drorkar's pocket.")
            npc(ChatAnim.OLD_ANGRY1, BORDISS, "Drorkar! Why, that-")
            npc(ChatAnim.ANGRY, ALTHRIC, "Language, brother!")
            npc(ChatAnim.OLD_ANGRY1, BORDISS, "I ought to go over there and-")
            npc(ChatAnim.ANGRY, ALTHRIC, "Brother! Your vows.")
            b("I'm sorry, brother, but this changes everything.")
            exec { player, _ -> setAttribute(player, Q.ATTR_KEY_SHOWN, true) }
            npc(ChatAnim.OLD_HAPPY, BORDISS, "I'm not a failure. I didn't lose that key: Drorkar stole it!")
            b("You've got to get those plans and give them to Nurmof. I'll pack my things - I'm going back to the Dwarven Mine!")

        label("got-plans")
            b("Have you got the plans yet?")

        label("have-plans")
            b("Have you got the plans yet?")
            player("I have the plans here!")
            item(Item(Q.PLANS), "You show the plans to Bordiss.")
            npc(ChatAnim.OLD_HAPPY, BORDISS, "May Saradomin bless you! Now, show them to Nurmof and I'm sure we'll get it all sorted out.")

        label("after")
            npc(ChatAnim.OLD_HAPPY, BORDISS, "Hello again!")
            options(
                DialogueOption("heating", "I still don't understand why Ice Mountain was heating up."),
                DialogueOption("windmill", "How is the windmill doing?")
            )

        label("heating")
            b("No, I suppose I never did get a chance to explain it. It's something I learned from the druids of Guthix. It's about the balance of the atmosphere.")
            b("Sunlight causes the world to heat up but, normally, excess heat radiates upwards into the sky and away from RuneScape. So, the land remains at a constant temperature.")
            b("Different gases trap heat more or less well. The smoke from the dragon power station trapped heat very well, more so than normal air.")
            b("You've had a taste of what would happen if the gases increased. Plants would die - except it wouldn't just be Monastery roses, it would be crops people needed to eat.")
            b("Creatures would lose their habitat and go extinct - not just vulnerable icefiends, but all sorts of creatures.")
            b("Heat would make water expand and ice melt, so sea levels would rise, and that would mean coastal cities flooding, as well as drowning underground cities like Keldagrim.")
            b("If it were to go unchecked, it would mean the end of dwarven civilisation. Human civilisation too. Thank Saradomin you stopped it in time.")

        label("windmill")
            npc(ChatAnim.OLD_HAPPY, BORDISS, "Quite well, actually. It looks like my estimates were all correct and the wind here is quite enough to power Nurmof's machine.")

        label("end")
    }
}

/** Professor Arblenap on Ice Mountain, catching baby icefiends. */
class ArblenapDialogue : DialogueLabeller() {
    private fun g(vararg m: String) = npc(ChatAnim.OLD_NORMAL, ARBLENAP, *m)
    private var caught = 0
    private var left = 0

    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (Q.stage(player) == Q.GNOME) "first" else "again") }

        label("first")
            npc(ChatAnim.OLD_DISTRESSED, ARBLENAP, "Hold still!")
            player("What?")
            g("Oh! Not you - them!")
            options(
                DialogueOption("doing", "What are you doing?"),
                DialogueOption("help", "Can I help?"),
                DialogueOption("end", "Leave me alone, you crazy gnome!")
            )

        label("doing")
            g("Trying to catch baby icefiends.")
            options(
                DialogueOption("why", "Why?"),
                DialogueOption("help", "Can I help?"),
                DialogueOption("end", "Leave me alone, you crazy gnome!")
            )

        label("why")
            g("What?")
            player("Why are you trying to catch icefiends?")
            npc(ChatAnim.OLD_DISTRESSED, ARBLENAP, "Oh! Too hot. Dying.")
            g("Spirit tree told me. Icefiends are already at the limits of their, um, tolerance. For temperature.")
            npc(ChatAnim.OLD_DISTRESSED, ARBLENAP, "Now it's getting hotter, for some reason. They'll die.")
            g("So, I'm collecting some. Baby ones that is. I'm going to take them to a cold island. Otherwise they go extinct.")
            goto("why-menu") // a label is a stage of its own: the line above does not run on into it
        label("why-menu")
            options(
                DialogueOption("hot", "Why is it so hot?"),
                DialogueOption("save", "But why do you want to save the icefiends?"),
                DialogueOption("help", "Can I help?"),
                DialogueOption("end", "Leave me alone, you crazy gnome!")
            )

        label("hot")
            npc(ChatAnim.OLD_DISTRESSED, ARBLENAP, "What? I don't know!")
            g("It's not balanced. Not Guthix. At least I don't think so; I don't see how it is. It's not natural.")
            g("We don't have time to worry about why. We've got to save the icefiends!")
            goto("why-menu")

        label("save")
            g("Because - because otherwise they'll go extinct!")
            player("But why does it matter if they go extinct?")
            g("The extinction of a species is a loss to the whole world!")
            g("Nature is a delicate balance. If one thing changes, it could have an effect on something else.")
            g("The icefiends need to keep cool, but they also help keep the world cool. If they're gone, it'll get even hotter. Everywhere!")

        label("help")
            g("I don't know. Can you help?")
            player("I could help you catch icefiends.")
            npc(ChatAnim.OLD_HAPPY, ARBLENAP, "Oh! Could you? Thank you! I can't seem to catch them on my own.")
            exec { player, _ ->
                if (freeSlots(player) == 0) loadLabel(player, "no-room")
                else {
                    if (!Q.hasNet(player)) addItemOrDrop(player, Q.ICEFIEND_NET)
                    if (Q.stage(player) == Q.GNOME) {
                        setAttribute(player, Q.ATTR_BABIES, 0x55) // all four catchable
                        Q.setStage(player, Q.CATCHING)
                    }
                }
            }
            g("Take this net. Catch four baby icefiends and give them to me.")
            player("Okay.")

        label("no-room")
            g("Take this net. Oh, you've got no room. Talk to me again when you have free space.")

        label("again")
            g("I still can't catch the icefiends. Have you had any luck?")
            exec { player, _ ->
                caught = amountInInventory(player, Q.BABY_ICEFIEND)
                when {
                    caught == 1 -> loadLabel(player, "one")
                    caught > 1 -> loadLabel(player, "many")
                    !Q.hasNet(player) -> loadLabel(player, "lost-net")
                }
            }
            player("Not yet.")

        label("one")
            player("I've caught a baby icefiend!")
            goto("deliver")

        label("many")
            player("I've caught $caught baby icefiends!")
            goto("deliver") // a label ends the flow above it: without this the babies were never handed over
        label("deliver")
            exec { player, _ ->
                left = 4 - PerilsListeners.deliverBabies(player)
                loadLabel(player, when { left <= 0 -> "all"; left == 1 -> "one-more"; else -> "more" })
            }

        label("more")
            g("Oh, thank you. Could you catch ${if (left == 3) "three" else "two"} more? I need to get enough to establish a new population.")

        label("one-more")
            npc(ChatAnim.OLD_HAPPY, ARBLENAP, "Splendid! Thank you for the help. I think we need just one more.")

        label("all")
            exec { player, _ -> runTask(player, 1) { AvalancheCutscene(player).start() } }

        label("lost-net")
            player("No, and I lost the net you gave me.")
            exec { player, _ -> if (freeSlots(player) == 0) loadLabel(player, "net-full") }
            npc(ChatAnim.OLD_DISTRESSED, ARBLENAP, "Oh. Oh dear! I don't have another spare.")
            exec { player, _ -> if (!Q.hasNet(player)) addItemOrDrop(player, Q.ICEFIEND_NET) }
            g("Wait, yes I do. Here you are.")

        label("net-full")
            g("You don't have enough free space to hold another one.")

        label("end")
    }
}

/** The Oracle on Ice Mountain from the avalanche until her prophecy is heard; her own wisdom stays in OracleDialogue. */
class OracleQuestDialogue(private val start: String? = null) : DialogueLabeller() {
    private fun o(vararg m: String) = npc(ChatAnim.NEUTRAL, ORACLE, *m)

    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start ?: if (Q.stage(player) == Q.AVALANCHE) "tent" else "snow") }

        label("tent")
            npc(ChatAnim.SAD, ORACLE, "A terrible event! Oracle's tent is gone.")
            o("An Oracle without a tent is like a...me without...my tent!")
            options(
                DialogueOption("what", "What happened to your tent?"),
                DialogueOption("wise", "Can you impart your wise knowledge to me, Oracle?", skipPlayer = true)
            )

        label("what")
            o("Ground shakes! Ice moves! Oracle's tent is at the bottom of the mountain.")
            options(
                DialogueOption("fix", "I could fix your tent for you."),
                DialogueOption("end", "Never mind.")
            )

        label("fix")
            exec { player, _ ->
                setAttribute(player, Q.ATTR_TENT_AGREED, true)
                if (hasAnItem(player, Q.TENT).container == null) setAttribute(player, Q.ATTR_TENT_TAKEN, false)
                Q.quest(player).updateVarps(player)
            }
            npc(ChatAnim.HAPPY, ORACLE, "In future language, ${player?.username ?: "Player"} is a word meaning kindness.")

        label("wise")
            exec { player, npc -> runTask(player, 1) { player.dialogueInterpreter.open(ORACLE, npc) } }

        label("fixed")
            player("There, that's your tent fixed.")
            npc(ChatAnim.HAPPY, ORACLE, "You have a noble soul!")
            npc(ChatAnim.WORRIED, ORACLE, "Oh! Oh no.")
            player("What's the matter?")
            goto("snow-gone") // a label does not run on into the next
        label("snow-gone")
            npc(ChatAnim.SCARED, ORACLE, "The snow! Where has the snow gone?")
            goto("right-here")
        label("right-here")
            player("What? It's right here!")
            o("No, it's...gone...in the future. There is no ice on Ice Mountain...or the other ice mountains.")
            player("What other ice mountains?")
            o("I'm mountains of ice. In...in the water. The sea. I'm mostly underwater. But I melt...I split, and...and then the sea gets hotter, because the ice is gone.")
            player("The sea gets hotter?")
            o("Ice reflects? I am a sunbeam. White ice makes me turn around, but dark water lets me in and it rises and rises and the firebird-")
            player("The firebird? What are you talking about?")
            npc(ChatAnim.SCARED, ORACLE, "My feathers! Extinguished! Island gone beneath the waves. Monks and priests must find another home. Is Varrock a desert?")
            player("Um...no?")
            npc(ChatAnim.SAD, ORACLE, "Desert stretches from Varrock to Lumbridge. Crops die. People fight over last food...all dead.")
            o("Has...has this happened already?")
            player("No...I think I would have noticed.")
            o("Then you must stop it!")
            player("But how?")
            o("I...I can't remember.", "Wait, I see YOU stopped it. Somehow!")
            goto("prophecy") // a label is a stage of its own: the line above does not run on into it
        label("prophecy")
            options(
                DialogueOption("power", "It must be Drorkar's power station!"),
                DialogueOption("cant", "Maybe it can't be stopped."),
                DialogueOption("natural", "It's a natural process. How can we change it?"),
                DialogueOption("shut-up", "Shut up, you crazy woman!"),
                DialogueOption("something", "I'm going to go and do something.", "I'm going to go and do something!")
            )

        label("power")
            o("Our hunger will exhaust the earth and our waste will exhaust the sky.")
            goto("prophecy")

        label("cant")
            o("Future is not certain. I see future but future is confused, so I am confused.")
            goto("prophecy")

        label("natural")
            o("From here I could take one step and fall all the way down the mountain.")
            goto("prophecy")

        label("shut-up")
            npc(ChatAnim.ANGRY, ORACLE, "Frogs!")

        label("something")
            o("Future can still be decided.")

        label("snow")
            npc(ChatAnim.SCARED, ORACLE, "The snow! Where has the snow gone?")
            options(
                DialogueOption("right-here", "What? It's right here!", skipPlayer = true),
                DialogueOption("wise", "Can you impart your wise knowledge to me, Oracle?", skipPlayer = true)
            )

        label("end")
    }
}

/** Nurmof from the day Drorkar sends you to him; his ordinary talk stays in NurmofDialogue. */
class NurmofQuestDialogue : DialogueLabeller() {
    private fun n(vararg m: String) = npc(ChatAnim.OLD_NORMAL, NURMOF, *m)

    override fun addConversation() {
        n("Greetings and welcome to my pickaxe shop. Do you want to buy my premium quality pickaxes?")
        options(
            DialogueOption("shop", "Yes, please."),
            DialogueOption("end", "No, thank you.", "No thank you."),
            DialogueOption("better", "Are your pickaxes better than other pickaxes, then?"),
            DialogueOption("shut", "You've got to shut down the power station!", optionIf = { p, _ -> Q.stage(p) < Q.COMPLETE }),
            DialogueOption("wind", "How is the wind power station working out?", optionIf = { p, _ -> Q.stage(p) >= Q.COMPLETE })
        )

        label("shop")
            exec { player, npc -> runTask(player, 1) { npc.openShop(player) } }

        label("better")
            n("Of course they are! My pickaxes are made of higher grade metal than your ordinary bronze pickaxes, allowing you to mine ore just that little bit faster.")
            exec { player, _ -> if (!getAttribute(player, "pre-dq:said-hi", true)) loadLabel(player, "doric") }

        label("doric")
            player("By the way, Doric says hello!")
            exec { player, _ -> setAttribute(player, "pre-dq:said-hi", true) }
            npc(ChatAnim.OLD_HAPPY, NURMOF, "Oh! Thank you for telling me, adventurer!")

        label("shut")
            exec { player, _ -> if (Q.stage(player) != Q.SEE_NURMOF) loadLabel(player, "know") }
            npc(ChatAnim.OLD_DISTRESSED, NURMOF, "What? What are you talking about?")
            player("It's making Ice Mountain heat up! First the monks' flowers died, then the icefiends started melting and then an avalanche ruined the Oracle's tent.")
            npc(ChatAnim.OLD_SAD, NURMOF, "Oh dear. Bordiss thought this might happen.")
            player("He did?")
            n("Yes. He said he had an idea for a different kind of power source, one that wouldn't cause problems.")
            exec { player, _ -> Q.setStage(player, Q.NURMOF_TOLD) }
            n("He never presented it to me, though. I set a date for Bordiss and Drorkar to present their ideas, but Bordiss didn't turn up. On the day of the presentation he suddenly up and left.")
            options(
                DialogueOption("other", "What was this other power source?"),
                DialogueOption("leave", "Why did he leave?"),
                DialogueOption("still", "You've still got to shut down the power station!"),
                DialogueOption("end", "Goodbye.")
            )

        label("other")
            n("I still don't know. Bordiss was very secretive about his plans; he seemed to think that Drorkar or someone else would steal them.")
            n("I do know that it wouldn't use fuel and wouldn't require any replacement parts from Keldagrim.")
            npc(ChatAnim.OLD_SAD, NURMOF, "That's sounding good to me now. The Consortium have doubled the price of dragon eggs, but I have to keep buying them.")

        label("leave")
            n("He didn't say. On the morning before the presentation he just left without a word.")
            npc(ChatAnim.OLD_SAD, NURMOF, "I eventually found he'd joined the Monastery, but when I went there he wouldn't talk to me. The monks said he'd taken a vow of silence. He seemed very upset, though.")

        label("still")
            npc(ChatAnim.OLD_DISTRESSED, NURMOF, "I can't shut it down! My business would be destroyed.")
            n("Without this machine, I can't produce enough pickaxes to meet demand. Then the miners would start going to Keldagrim to buy the inferior pickaxes from Tati.")
            goto("still-menu") // a label is a stage of its own: the line above does not run on into it
        label("still-menu")
            options(
                DialogueOption("other", "What was this other power source?"),
                DialogueOption("tati", "But Tati's pickaxes are the same as yours."),
                DialogueOption("leave", "Why did he leave?"),
                DialogueOption("end", "Goodbye.")
            )

        label("tati")
            n("It takes a dwarf to appreciate the difference. I create my pickaxes to a very exacting standard and the only way to maintain that standard is with my machine.")
            goto("still-menu")

        label("know")
            npc(ChatAnim.OLD_SAD, NURMOF, "I know, but what can I do? I need to keep this pickaxe machine running and coal-dragon power is the only way. If only Bordiss hadn't left before he presented his alternative power source.")
            options(
                DialogueOption("where", "I know where the plans are.", "I know where the plans are! Bordiss left them in a locked chest somewhere in the Dwarven Mine.", optionIf = { p, _ -> Q.stage(p) == Q.BORDISS_TOLD && !inInventory(p, Q.PLANS) }),
                DialogueOption("present", "I have the plans to the alternative power station here.", optionIf = { p, _ -> Q.stage(p) == Q.BORDISS_TOLD && inInventory(p, Q.PLANS) }),
                DialogueOption("other", "What was this other power source?"),
                DialogueOption("leave", "Why did he leave?"),
                DialogueOption("still", "You've still got to shut down the power station!")
            )

        label("where")
            n("Bordiss's chest? I think it's somewhere near Drogo's Mining shop.")
            npc(ChatAnim.OLD_SAD, NURMOF, "But that's no good unless you can get at the plans. I can't build a power station based on plans in a locked box.")

        label("present")
            npc(ChatAnim.OLD_HAPPY, NURMOF, "You do? Let me see them!")
            item(Item(Q.PLANS), "Nurmof reads through the plans.")
            npc(ChatAnim.OLD_HAPPY, NURMOF, "You know...I think this would actually work.")
            npc(ChatAnim.OLD_HAPPY, NURMOF, "In fact, I'm sure it would! This is brilliant!")
            exec { player, _ -> runTask(player, 1) { WindmillCutscene(player).start() } }

        label("wind")
            npc(ChatAnim.OLD_HAPPY, NURMOF, "Very well, thank you. I had been worried about supply cutting out when the wind drops, but Bordiss has installed some kind of device to store power for those times.")
            npc(ChatAnim.OLD_HAPPY, NURMOF, "It's far less smelly than the old power station, too! It almost makes me want to go for a walk on the surface, and few things make an old dwarf like me want to go to the surface!")

        label("end")
    }
}
