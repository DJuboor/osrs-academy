package content.quest.recipefordisaster

import content.data.Quests
import content.quest.recipefordisaster.RecipeForDisaster.Companion.COMPLETE
import content.quest.recipefordisaster.RecipeForDisaster.Companion.PORTAL
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestReq
import core.game.requirement.QuestRequirements
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Aris in the frozen dining room: what happened, who the Culinaromancer is, who the council are, and her advice when
 * each guest is inspected (which starts that guest's subquest, once its requirements are met).
 */
class ArisDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                RFD.stage(player) >= COMPLETE -> loadLabel(player, "done")
                RFD.stage(player) >= PORTAL -> loadLabel(player, "hurry")
                else -> loadLabel(player, "hi")
            }
        }

        label("done")
            player("Hi.")
            npc("Hello there adventurer. The Culinaromancer is gone for good, thanks to you. I'll see you at the next council meeting; try not to let the cook near any old recipes before then.")

        label("hurry")
            player("Hi.")
            npc(ChatAnim.WORRIED, "Adventurer, you must hurry! You have freed the members of the secret council, but we must ensure that the Culinaromancer is defeated once and for all!")
            npc("Follow him into the portal and make sure he never leaves again!")

        label("hi")
            player("Hi.")
            npc("Hello there adventurer. How can I assist you?")
            goto("menu")

        label("menu")
            options(
                DialogueOption("who", "Who are you?", optionIf = { p, _ -> !asked(p, WHO) }),
                DialogueOption("happened", "What just happened?", "I do have a question. A very GOOD question.", optionIf = { p, _ -> !asked(p, HAPPENED) }),
                DialogueOption("guy", "Who's that guy?", "Who's that guy over there? Seemed like you knew each other.", optionIf = { p, _ -> !asked(p, GUY) }),
                DialogueOption("people", "Who are these people?", "Who are these people? Seems like quite the random selection in here!", optionIf = { p, _ -> !asked(p, PEOPLE) }),
                DialogueOption("bigger", "Did this room get bigger?", "Uh... Is it me, or did this room just get much bigger?", ChatAnim.THINKING, optionIf = { p, _ -> !asked(p, BIGGER) }),
                DialogueOption("nothing", "Nothing thanks.", "Ah, forget it, I don't want to talk to you now.", optionIf = { p, _ -> getAttribute(p, ATTR_ASKED, 0) != 0 })
            )

        label("nothing")
            npc(ChatAnim.ANNOYED, "Yes, I'm sure you have far more important things to do than SAVING THE ENTIRE UNIVERSE!")

        label("who")
            exec { player, _ -> ask(player, WHO) }
            npc("I am the fortune-teller. My friends call me Aris.")
            player("Okay then Aris...")
            npc("Was there something you wanted to ask me about?")
            goto("menu")

        label("happened")
            exec { player, _ -> ask(player, HAPPENED) }
            npc(ChatAnim.ASKING, "Oh yes? What's that then?")
            player(ChatAnim.ANGRY, "Just what in the flipping hippo is going on?!?!?")
            npc(ChatAnim.THINKING, "...flipping hippo?")
            player("Yeeeess.... You've never heard that phrase?")
            npc("No, no I'm quite sure that I never have.")
            player("Well, that's not the point!")
            player("Please, tell me what just happened!")
            npc("Certainly. That fellow over there in the chef's hat is called the Culinaromancer.")
            npc("A hundred years ago, he threatened the secret council with death, but was foiled by the quick thinking of his assistant, who managed to trap him in another dimension.")
            npc("As a result of that action, the assistant was offered a job for life as head cook of Lumbridge, for himself and all his future descendants.")
            npc("Now, apparently the current head cook of Lumbridge decided to recreate his ancestors greatest achievement, not realising that his achievement was not a meal but a powerful food-magic, and by recreating the spell he has inadvertently freed the evil Culinaromancer from his prison, to wreak havoc upon this world once more.")
            npc("Naturally, when I saw what was happening, I intervened with a simple Tempus Cessit spell, so that we would have time to immunise the secret council from his attack, and so that we can defeat the Culinaromancer once and for all.")
            player(ChatAnim.THINKING, "Um... what?")
            npc(ChatAnim.ASKING, "You want me to explain it again?")
            player("Yes please. But slower. And more understandable.")
            npc("(sigh) Okay then: 100 years ago, the evil food magician was defeated and banished.")
            npc("Because of you and the Lumbridge cook, he is now free.")
            npc("He was about to slaughter all of these people, but I stopped time so that you could protect them.")
            player(ChatAnim.ASKING, "You stopped time? And... wait, I have to protect them? Why me?")
            npc("Yes I stopped time. And YOU have to do it partly because you helped release him by getting those ingredients, and partly because I am stuck here keeping the spell intact.")
            player(ChatAnim.ASKING, "Isn't stopping time kind of... You know, dangerous?")
            npc("Oh, unbelievably so. This is why I have limited the time bubble to this room and this room alone.")
            player(ChatAnim.ASKING, "Huh? How does that work?")
            npc("Everything outside this room continues to flow through time. This is why outside of this room you have already defeated the Culinaromancer, and protected the members of the secret council.")
            npc("Inside this room however you have not.")
            player(ChatAnim.THINKING, "Uh... what?")
            npc("Where time has been frozen in this room, outside it continues to flow, so this room is now currently in what we would call 'the past', meaning events inside here have already happened, and the longer time continues to flow outside, the more removed from normal time this room becomes.")
            player(ChatAnim.ASKING, "Wait... so I've already saved all of these council members and defeated the Culinaromancer?")
            npc("Yes. But only outside. What you need to do now is save them in here as well, so that time can resume its normal ebb and flow.")
            npc("Otherwise there will be increasing temporal pressure, and the entire universe might explode!")
            player(ChatAnim.SCARED, "Not the whole universe! That's where I keep my stuff!")
            npc("Yes. That is why it is so important that you protect them all.")
            player(ChatAnim.THINKING, "But... You said I already had...?")
            npc("Yes. You have. In the future, which is also the present, but not in the present, which is also the past.")
            player(ChatAnim.WORRIED, "My brain hurts...")
            npc("Yes, time travel tends to do that to people.")
            npc("I suggest you don't worry about it too much, just make sure you protect each council member and then defeat the Culinaromancer.")
            player(ChatAnim.ASKING, "How would I do that?")
            npc("Each council member will have their own unique dish that will serve to counteract the Culinaromancer's spell.")
            npc("Inspect the one you wish to save, and I will offer any advice I have.")
            npc("Was there anything else you wanted to ask me about?")
            goto("menu")

        label("guy")
            exec { player, _ -> ask(player, GUY) }
            npc("He calls himself the Culinaromancer. He is an extremely evil man, with incredibly powerful magics.")
            player(ChatAnim.ASKING, "Culinaromancer?")
            npc("Yes, that's correct. Just as an Oneiromancer draws their magical powers from dreams, or a necromancer draws their strength from the energies of the dead, a Culinaromancer uses food as his source of magical power.")
            player(ChatAnim.ASKING, "Food? What's so dangerous about food?")
            npc("Do not underestimate the latent power of foodstuffs as a source of magical energy.")
            npc("Not only are they a fundamental life-force, but they often evoke great emotional attachment.")
            npc("Do not underestimate him, part of his strength lies in the fact his unique type of magical power is quite obscure, I have seen many fall before him.")
            player("Okay, so he's powerful, but I don't get why he's here!")
            npc("Ah, it is a very old story indeed.")
            npc("A hundred years ago, he worked here in Lumbridge castle for the then Duke as a cook.")
            npc("This was all a pretence, of course. As part of his duties he was allowed access to many exotic and esoteric foodstuffs. These allowed him to experiment with his magic and increase his power exponentially.")
            npc("Building his power was just the first step however.")
            player(ChatAnim.ASKING, "How do you mean?")
            npc("Knowing of the regular meetings of the secret council here in Lumbridge, the Culinaromancer decided that he would eliminate all of them as the first step to his plans for world domination.")
            player(ChatAnim.ASKING, "Would that have worked?")
            npc("Possibly, we might never know. As his plans were coming to fruition his assistant discovered them, and used his own magic against him, to trap him in another dimension where his powers would be useless.")
            player(ChatAnim.ASKING, "Then how did he escape?")
            npc("Well, the current cook of Lumbridge obviously discovered an ancient manuscript of his ancestors, and believing it to be a recipe decided to recreate the spell that banished him.")
            npc("Which obviously seems to have opened the portal enough for him to escape back to this dimension. So this is partly your fault.")
            player(ChatAnim.GUILTY, "Oh. Those ingredients?")
            npc("Yes, those ingredients. So I hold you responsible for assisting me in ridding him of this dimension once and for all.")
            player(ChatAnim.WORRIED, "Yeah... I had a feeling you were going to say that...")
            npc("Are you clear on what you have to do, or was there something you wished me to explain?")
            goto("menu")

        label("people")
            exec { player, _ -> ask(player, PEOPLE) }
            npc("The people you see assembled here are the self-styled secret council of Gielinor.")
            player(ChatAnim.ASKING, "'Self-styled' council? What do you mean?")
            npc("Many centuries ago, a small group from around the world of Gielinor decided that these lands needed to be directed, that it was too risky to leave the fates of this land to luck and the gods.")
            npc("They decided that every 10 years they would meet to discuss current events, and shape how the world might then develop.")
            player(ChatAnim.ASKING, "So they're pretty influential people?")
            npc("No, not really. For all of their grand schemes and ideas, nothing ever gets done except every ten years they have a bit of a posh meal together and a bit of a gossip.")
            player(ChatAnim.THINKING, "I see... But this evil cook guy that just appeared thinks they might be important?")
            npc("I don't really know what he thinks.")
            npc("Either way I'm not prepared to let him get away with a brazen attack on anybody while I have the power to stop him.")
            npc("And given that this is partly your fault, I fully expect your assistance in saving them.")
            player(ChatAnim.ANGRY, "MY fault??")
            npc("Yes. You were the one who provided the cook with the ingredients that he needed to allow the Culinaromancer to return to this dimension.")
            player(ChatAnim.WORRIED, "I just don't understand any of this...")
            npc(ChatAnim.ASKING, "What exactly is it that you don't understand?")
            goto("menu")

        label("bigger")
            exec { player, _ -> ask(player, BIGGER) }
            npc("Ah, that would be the time dilation effect.")
            player(ChatAnim.THINKING, "The... time dilation... effect?")
            npc("Yes. As time has stopped flowing in the normal way, your eyes are playing tricks on you, as the pictures absorbed by your eyes take slightly longer to reach your brain than normal.")
            player(ChatAnim.THINKING, "Erm... what?")
            npc("As everybody knows, time flows from north to south, so my freezing time means that this room has apparently stretched slightly along its horizontal axis.")
            player(ChatAnim.THINKING, "Um... does that even make sense?")
            npc("Don't let it worry you too much. It's just an optical illusion, the room is exactly the same size as it always has been, it just appears to be a tiny bit bigger.")
            npc(ChatAnim.ASKING, "Anything else you wanted to know?")
            goto("menu")
    }

    companion object {
        /** Topics asked this visit to the room (not saved): the chosen one makes way for "Nothing thanks." */
        const val ATTR_ASKED = "rfd:aris-asked"
        const val WHO = 1; const val HAPPENED = 2; const val GUY = 4; const val PEOPLE = 8; const val BIGGER = 16
        fun asked(player: Player, topic: Int) = getAttribute(player, ATTR_ASKED, 0) and topic != 0
        fun ask(player: Player, topic: Int) = setAttribute(player, ATTR_ASKED, getAttribute(player, ATTR_ASKED, 0) or topic)
    }
}

/**
 * Inspecting a frozen guest: Aris's advice, which starts that subquest; its requirements are checked first, as the
 * game did ("You need..." as a message, since no 2009 line for it survives).
 */
class InspectGuestDialogue(private val guest: Guest) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val missing = missingRequirement(player, guest)
            when {
                guest.freed(player) -> loadLabel(player, "freed")
                missing != null -> { sendMessage(player, missing); loadLabel(player, "end") }
                else -> {
                    val again = guest.inspected(player)
                    guest.setStage(player, 1)
                    loadLabel(player, guest.key + if (again) "_again" else "")
                }
            }
        }
        label("end")
        label("freed")
            npc(ChatAnim.NEUTRAL, NPCs.GYPSY_3385, "I've already teleported them away to safety. The others still need you.")

        // The Mountain Dwarf
        label("dwarf", "dwarf_again")
            player(ChatAnim.THINKING, "How do I protect you I wonder....")
            aris("To protect our short angry friend from the culinaromancer's magics, I suggest that you seek out his father within the mountain tunnel that he guards.")
            aris("His fondness for rock cakes could prove key in freeing him.")

        // The Goblin generals
        label("goblins", "goblins_again")
            player(ChatAnim.ASKING, "Which one of these am I actually meant to be saving?")
            aris("Hmmm... neither of them were at the previous council meeting.")
            aris("The goblins get through leaders so fast I find it hard to keep track. I heard the last leader died during a game of pin the tail on the basilisk.")
            aris("Well, no worries. I'm sure if you just find something that they'll both eat then that should work. I hope.")
            player("Remembering the last time I dealt with these two, that may be easier said than done.")
            aris("Well you could try asking some of the other goblins in their village for ideas. You should be able to find it just to the North of Falador, unless they've decided the sky is the wrong colour there or something.")

        // Pirate Pete
        label("pete")
            player(ChatAnim.ASKING, "How would I go about protecting this nautical fellow from the curse of the culinaromancer then?")
            aris("Hmmm... Wait a moment, my fortune-teller-sense is tingling...")
            player(ChatAnim.THINKING, "Erm... okay...")
            goto("pete_fishcakes")
        label("pete_again")
            exec { player, _ -> if (inInventory(player, Items.COOKED_FISHCAKE_7530)) loadLabel(player, "pete_have") else setAttribute(player, "rfd:pete-again", true) }
            player(ChatAnim.ASKING, "How would I go about protecting this nautical fellow from the curse of the culinaromancer then?")
            aris("Err... have you forgotten about the fishcakes already?")
            player("I might have, I might not have.")
            player("This time-travelling stuff just has me a little worn out ok?")
            goto("pete_fishcakes")
        label("pete_fishcakes")
            aris("Ah yes. To immunise him from the culinaromancer's attack, you will need to feed him fishcakes.")
            player(ChatAnim.ASKING, "Fishcakes? What, like chocolate cake with fish instead of chocolate?")
            aris("No... Like small bread crumbed fishy delicacies.")
            player(ChatAnim.ASKING, "Um... So how would I make those then?")
            aris("I don't know. I am a fortune-teller, not a cook.")
            aris("I don't suppose it occurred to you to ask the actual cook in the room right next door to us?")
            player(ChatAnim.HAPPY, "Ooooh yeah... I'll be right back!")
            exec { player, _ -> if (getAttribute(player, "rfd:pete-again", false)) { removeAttribute(player, "rfd:pete-again"); loadLabel(player, "pete_forget") } }
        label("pete_forget")
            aris("And try not to forget this time!")
        label("pete_have")
            aris(ChatAnim.ANNOYED, "Stop messing about and use the fishcakes on him!")

        // The Lumbridge Guide
        label("guide")
            player(ChatAnim.ASKING, "How can I help the Lumbridge Guide?")
            aris("Well, what better to help the Lumbridge Guide than a 'Cake of Guidance'. Would you like to help?")
            options(
                DialogueOption("guide_yes", "Yes, I'm sure I can make a cake.", expression = ChatAnim.HAPPY),
                DialogueOption("guide_no", "Nah, leave him where he is.")
            )
        label("guide_yes")
            player(ChatAnim.THINKING, "Sounds a bit weird though. What does it involve?")
            aris("Well, I'm not too familiar with the fine details, you'll have to go and speak with Traiborn in the Wizards' Tower. He'll know what you need.")
            player(ChatAnim.HAPPY, "Okay, thanks, I'll get right on it!")
        label("guide_no")
            aris("As you wish. He'll keep, I suppose; it's not as if he's going anywhere.")
        label("guide_again")
            exec { player, _ ->
                if (inInventory(player, Items.CAKE_OF_GUIDANCE_7542)) loadLabel(player, "guide_have")
                else if (LumbridgeGuide.bakedOnce(player)) loadLabel(player, "guide_lost")
            }
            player(ChatAnim.ASKING, "Hi, what do I have to do again to help the Lumbridge Guide?")
            aris("Go have a word with Traiborn in the Wizards' Tower, he should be able to help you out with a Cake of Guidance!")
            player("Okay.")
        label("guide_have")
            player(ChatAnim.HAPPY, "I have made the cake!")
            aris(ChatAnim.ANNOYED, "What do you want? A prize? Use it on the Lumbridge Guide already!")
        label("guide_lost")
            player(ChatAnim.SAD, "I made the cake... but I lost it.")
            aris("Best you go see Traiborn again then and see if he can help you.")

        // Evil Dave
        label("dave")
            player(ChatAnim.ASKING, "Evil Dave? What's he doing on the secret council?")
            aris("The council is meant to include one dark wizard, but obviously the other members did not want to include anyone who was a real threat.")
            player(ChatAnim.ASKING, "So how do I free him?")
            aris("To free Evil Dave you must make a stew, but it must be seasoned in a very particular way. The only way to find the recipe would be to ask someone who has tasted the stew.")
            player(ChatAnim.ASKING, "But who could that be?")
            aris("Remember that from the point of view of the outside world, anything you do in here has already happened. All the people here are out in the world, because from their point of view you have already rescued them.")
            player(ChatAnim.THINKING, "You mean I need to talk to Evil Dave outside the time bubble?")
            aris("Yes. He lives in Edgeville.")
            aris("With his mother.")
            aris("In her basement. I make no judgement about that.")
            player(ChatAnim.THINKING, "Oooooookaaaaay....")
        label("dave_again")
            exec { player, _ -> if (EvilDave.recipeConfirmed(player)) loadLabel(player, "dave_stew") }
            aris("Remember, you need to make a particular stew for Evil Dave. Speak to him outside the time warp, because from his point of view out there you have already rescued him so he has already eaten the stew. He lives in Edgeville.")
        label("dave_stew")
            line("You should use the stew on Dave.")

        // Skrach Uglogwee
        label("skrach")
            player(ChatAnim.ASKING, "How can I help Skrach?")
            aris("Skrach! He'd be un-frozen in a jiffy if he just had some Jubbly.")
            player(ChatAnim.THINKING, "And once again, but in English this time?")
            aris("Sorry...Skrach, being an ogre likes Chompies, and a real delicacy is Jubbly Chompy bird. Do you think you could get some?")
            options(
                DialogueOption("skrach_yes", "Yes, I'm sure I can get some Jubbly Chompy.", expression = ChatAnim.HAPPY),
                DialogueOption("skrach_nah", "Nah, leave that Ogre in the frozen dimension!")
            )
        label("skrach_yes")
            aris(ChatAnim.HAPPY, "That's the spirit!")
            player(ChatAnim.ASKING, "Ok then, what's involved...how do I get this Jubbly chompy?")
            aris("Ah, well, that's where it breaks down a bit you see. The only 'thing' alive which might help you get the Jubbly Chompy is the most confusing beast that Gielinor has ever known.")
            aris("The situation is lost I am afraid and I understand totally if you decide not to help Skrach.")
            player("Oh come on...it can't be that difficult..")
            aris("I'm afraid it is. You see...you need to go and speak to an Ogre called Rantz over in the Feldip hills.")
            player(ChatAnim.WORRIED, "Ahh right...I see..")
            aris(ChatAnim.ASKING, "How do you feel about getting Jubbly Chompy now and freeing Skrach?")
            options(
                DialogueOption("skrach_no_way", "No way am I going to talk to Rantz."),
                DialogueOption("skrach_ok", "Oh Ok then, I guess I'll talk to Rantz.")
            )
        label("skrach_no_way")
            aris("I quite understand...")
            aris("I really do...")
            aris("There's no excuse for him really...")
            aris(ChatAnim.SAD, "Poor old Skrach...")
        label("skrach_ok")
            aris("Well, I do pity you, and wish you the best of luck!")
        label("skrach_nah")
            aris("Alas, I can certainly relate to what you say. However, he deserves to be set free, the same as everyone else.")
        label("skrach_again")
            player(ChatAnim.ASKING, "What should I do now to help Skrach?")
            aris("Skrach needs Jubbly chompy in order to be unfrozen, you'll need to talk to Rantz about how to get that. Perhaps the cook can be more helpful.")

        // Sir Amik Varze
        label("amik")
            aris("To protect this noble knight from the magic of the culinaromancer, you will have to give him a creme brulee.")
            aris("Not just any creme brulee mind you, but a creme brulee supreme!")
            player(ChatAnim.ASKING, "Well that doesn't sound too hard. What's so supreme about a creme brulee supreme?")
            goto("amik_rest")
        label("amik_again")
            player(ChatAnim.ASKING, "Could you give me that recipe again, please?")
            aris("Certainly, forgetful hero.")
            aris("To protect this noble knight from the magic of the culinaromancer, you will have to give him a creme brulee.")
            player(ChatAnim.ASKING, "Well that doesn't sound too hard. What's so supreme about a creme brulee supreme?")
            goto("amik_rest")
        label("amik_rest")
            aris(ChatAnim.ANNOYED, "Are you going to constantly ask me questions?")
            aris("I am a fortune-teller, not a cook, and again I would suggest you speak to the cook next door who will be much more helpful on such culinary matters.")
            aris("Although I happen to know that one of the ingredients is the egg of the evil chicken.")
            player(ChatAnim.ANNOYED, "The evil chicken? Great. He only ever seems to show up when I don't want him to.")
            aris("I believe the wise old man in Draynor has studied the Evil Chicken.")
            aris("I would suggest you speak to him to get you on the right track. And tell him Bubbykins says hi.")
            player(ChatAnim.THINKING, "Er... Bubbykins?")
            aris("That is not important right now. Go! Protect Sir Amik from the magic that threatens his life, my spell will only hold so long!")
            player(ChatAnim.HAPPY, "Just give me 5 minutes and I'll be back!")

        // King Awowogei
        label("awowogei", "awowogei_again")
            aris("You will need to feed King Awowogei his favourite dish.")
            player(ChatAnim.ASKING, "What's that then?")
            aris("I have to admit I'm not sure, maybe you should ask him?")
            player(ChatAnim.ASKING, "Ask the version of him on Ape Atoll?")
            aris("Yes, of course.")
    }

    private fun aris(anim: ChatAnim, text: String) = npc(anim, NPCs.GYPSY_3385, text)
    private fun aris(text: String) = npc(ChatAnim.NEUTRAL, NPCs.GYPSY_3385, text)

    companion object {
        private fun quest(player: Player, req: QuestRequirements) = hasRequirement(player, QuestReq(req), false)
        private fun level(player: Player, skill: Int, level: Int) = getStatLevel(player, skill) >= level

        /** The subquest's requirements, as the 2009 game checked them; null when met. */
        fun missingRequirement(player: Player, guest: Guest): String? = when (guest) {
            Guest.DWARF -> if (!quest(player, QuestRequirements.FISHING_CONTEST)) "You need to have completed Fishing Contest to help the Mountain Dwarf." else null
            Guest.GOBLINS -> if (!quest(player, QuestRequirements.GOBLIN_DIP)) "You need to have completed Goblin Diplomacy to help the Goblin generals." else null
            Guest.PETE -> if (!level(player, Skills.COOKING, 31)) "You need level 31 Cooking to help Pirate Pete." else null
            Guest.GUIDE -> when {
                !level(player, Skills.COOKING, 40) -> "You need level 40 Cooking to help the Lumbridge Guide."
                !quest(player, QuestRequirements.CHOMPY) || !quest(player, QuestRequirements.BIOHAZARD) || !quest(player, QuestRequirements.DEMON_SLAYER) || !quest(player, QuestRequirements.MURDER_MYS) ||
                    !quest(player, QuestRequirements.NATURE_SPIRIT) || !quest(player, QuestRequirements.PRIEST) || !quest(player, QuestRequirements.WITCH_HOUSE) || !quest(player, QuestRequirements.RESTLESS_GHOST) ->
                    "You need to have completed Big Chompy Bird Hunting, Biohazard, Demon Slayer, Murder Mystery, Nature Spirit, Priest in Peril, Witch's House and The Restless Ghost to help the Lumbridge Guide."
                else -> null
            }
            Guest.DAVE -> when {
                !level(player, Skills.COOKING, 25) -> "You need level 25 Cooking to help Evil Dave."
                !quest(player, QuestRequirements.GERTRUDE) || !quest(player, QuestRequirements.SHADOW) -> "You need to have completed Gertrude's Cat and Shadow of the Storm to help Evil Dave."
                else -> null
            }
            Guest.SKRACH -> when {
                !level(player, Skills.COOKING, 41) || !level(player, Skills.FIREMAKING, 20) -> "You need level 41 Cooking and level 20 Firemaking to help Skrach Uglogwee."
                !quest(player, QuestRequirements.CHOMPY) -> "You need to have completed Big Chompy Bird Hunting to help Skrach Uglogwee."
                else -> null
            }
            Guest.AMIK -> when {
                !quest(player, QuestRequirements.LOST_CITY) -> "You need to have completed Lost City to help Sir Amik Varze."
                !isQuestStarted(player, Quests.LEGENDS_QUEST) && !quest(player, QuestRequirements.LEGEND) -> "You need to have started Legends' Quest to help Sir Amik Varze."
                else -> null
            }
            Guest.AWOWOGEI -> when {
                !quest(player, QuestRequirements.MONKEY) -> "You need to have completed Monkey Madness to help King Awowogei."
                !level(player, Skills.COOKING, 70) || !level(player, Skills.AGILITY, 48) -> "You need level 70 Cooking and level 48 Agility to help King Awowogei."
                else -> null
            }
        }
    }
}
