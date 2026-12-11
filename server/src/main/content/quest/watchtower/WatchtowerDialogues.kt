package content.quest.watchtower

import content.data.Quests
import content.quest.watchtower.Watchtower.Companion.ATTR_AR
import content.quest.watchtower.Watchtower.Companion.ATTR_CAKE
import content.quest.watchtower.Watchtower.Companion.ATTR_CUR
import content.quest.watchtower.Watchtower.Companion.ATTR_GATE
import content.quest.watchtower.Watchtower.Companion.ATTR_GOLD
import content.quest.watchtower.Watchtower.Companion.ATTR_GREW
import content.quest.watchtower.Watchtower.Companion.ATTR_IG
import content.quest.watchtower.Watchtower.Companion.ATTR_MAD_PHRASE
import content.quest.watchtower.Watchtower.Companion.ATTR_NOD
import content.quest.watchtower.Watchtower.Companion.ATTR_OG
import content.quest.watchtower.Watchtower.Companion.ATTR_RELIC_1
import content.quest.watchtower.Watchtower.Companion.ATTR_RELIC_2
import content.quest.watchtower.Watchtower.Companion.ATTR_RELIC_3
import content.quest.watchtower.Watchtower.Companion.ATTR_SCROLL
import content.quest.watchtower.Watchtower.Companion.ATTR_SKAVID
import content.quest.watchtower.Watchtower.Companion.ATTR_TOBAN
import content.quest.watchtower.Watchtower.Companion.COMPLETE
import content.quest.watchtower.Watchtower.Companion.CRYSTAL_GREW
import content.quest.watchtower.Watchtower.Companion.CRYSTAL_ROCK
import content.quest.watchtower.Watchtower.Companion.CRYSTAL_SHAMAN
import content.quest.watchtower.Watchtower.Companion.CRYSTAL_SKAVID
import content.quest.watchtower.Watchtower.Companion.FED_NIGHTSHADE
import content.quest.watchtower.Watchtower.Companion.FOUND_ALL_CRYSTALS
import content.quest.watchtower.Watchtower.Companion.GIVEN_FINGERNAILS
import content.quest.watchtower.Watchtower.Companion.GIVEN_RELIC
import content.quest.watchtower.Watchtower.Companion.GIVEN_RIDDLE
import content.quest.watchtower.Watchtower.Companion.GUAM_JANGER_VIAL
import content.quest.watchtower.Watchtower.Companion.JANGER_VIAL
import content.quest.watchtower.Watchtower.Companion.LEARNED_POTION
import content.quest.watchtower.Watchtower.Companion.MADE_POTION
import content.quest.watchtower.Watchtower.Companion.MADE_RELIC
import content.quest.watchtower.Watchtower.Companion.OGRE_POTION
import content.quest.watchtower.Watchtower.Companion.SKAVID_CRYSTAL
import content.quest.watchtower.Watchtower.Companion.SOLVED_RIDDLE
import content.quest.watchtower.Watchtower.Companion.STARTED
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items

/*
 * Talk-to and use-item dialogues of Watchtower. Lines are the 2004 script's (the Watchtower wizard, Og, Grew, Toban,
 * Gorad, the four pairs of ogre guards, the city guards, the skavids, the enclave guards, the market's ogres and the
 * tower guards), kept word for word; the wizard's one line about the pillars is this world's, since 2004 had none.
 */

private fun ogresAttack(player: Player) {
    findLocalNPCs(player, intArrayOf(WatchtowerListeners.OGRE), 5).forEach { it.attack(player) }
}

class WatchtowerWizardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Watchtower.stage(player)
            loadLabel(player, when {
                stage >= COMPLETE -> if (Watchtower.flag(player, ATTR_SCROLL)) "done" else "complete"
                stage == FOUND_ALL_CRYSTALS -> "lever"
                stage == MADE_POTION -> "made_potion"
                stage == LEARNED_POTION -> "learned_potion"
                stage == FED_NIGHTSHADE -> "fed_nightshade"
                stage == SKAVID_CRYSTAL -> "skavid_crystal"
                stage == SOLVED_RIDDLE -> "solved_riddle"
                stage == GIVEN_RIDDLE -> "given_riddle"
                stage == GIVEN_RELIC -> "given_relic"
                stage == MADE_RELIC -> "made_relic"
                stage == GIVEN_FINGERNAILS -> "given_fingernails"
                stage == STARTED -> "started"
                else -> "not_started"
            })
        }

        label("not_started")
            npc(ChatAnim.SAD, "Oh my, oh my!")
            options(
                DialogueOption("matter", "What's the matter?"),
                DialogueOption("complaining", "You wizards are always complaining.", expression = ChatAnim.HAPPY)
            )

        label("matter")
            npc(ChatAnim.SAD, "Oh dear, oh dear. Darn and drat!")
            npc(ChatAnim.SAD, "We try hard to keep this town protected.")
            npc(ChatAnim.SAD, "But how can we do that when the Watchtower isn't working?")
            player("What do you mean it isn't working?")
            npc("The Watchtower here works by the power of magic. An ancient spell designed to ward off ogres that has been in place here for many moons.")
            npc(ChatAnim.SAD, "The exact knowledge of the spell is lost to us now, but the essence of the spell has been infused into four powering crystals that keep the tower protected from the hordes in the Feldips.")
            options(
                DialogueOption("spell", "So how come the spell doesn't work?"),
                DialogueOption("rantings", "I'm not interested in your rantings.")
            )

        label("complaining")
            npc(ChatAnim.ANGRY, "Complaining? Complaining!")
            npc("What folks these days don't realise is that if it weren't for us wizards, this entire world would be overrun with every creature you could possibly imagine. And some you couldn't even conceive of!")

        label("rantings")
            npc(ChatAnim.ANGRY, "Hmph! Suit yourself.")

        label("spell")
            npc(ChatAnim.SAD, "The crystals! The crystals have been taken!")
            player(ChatAnim.ASKING, "Taken?")
            npc(ChatAnim.ANGRY, "Stolen!")
            player(ChatAnim.THINKING, "Stolen?")
            npc(ChatAnim.ANGRY, "Yes, yes! Do I have to repeat myself?")
            options(
                DialogueOption("help", "Can I be of help?"),
                DialogueOption("not_sure", "I'm not sure I can help."),
                DialogueOption("not_interested", "I'm not interested.")
            )

        label("help")
            npc(ChatAnim.HAPPY, "Help? Oh wonderful, dear traveller!")
            npc(ChatAnim.HAPPY, "Yes I could do with an extra pair of eyes here.")
            player("???")
            npc("There must be some evidence of what has happened here. Perhaps you could assist me in searching for clues?")
            player("I would be happy to.")
            exec { player, _ -> if (!startQuest(player, Quests.WATCHTOWER)) loadLabel(player, "end") }
            npc("Try searching the surrounding area. If you find anything unusual, bring it here.")

        label("not_sure")
            npc(ChatAnim.SAD, "Oh dear, what am I to do? The safety of this whole area is in jeopardy!")

        label("not_interested")
            npc(ChatAnim.ANGRY, "That's typical, nowadays. It's left to us wizards to do all the work.")

        label("started")
            npc(ChatAnim.HAPPY, "Hello again. Did you find anything of interest?")
            exec { player, _ ->
                loadLabel(player, when {
                    inInventory(player, Items.FINGERNAILS_2384) -> "fingernails"
                    inInventory(player, Items.OLD_ROBE_2385) -> "robe"
                    inInventory(player, Items.DAMAGED_DAGGER_2387) -> "dagger"
                    inInventory(player, Items.UNUSUAL_ARMOUR_2386) -> "armour"
                    inInventory(player, Items.TATTERED_EYE_PATCH_2388) -> "eye_patch"
                    else -> "nothing"
                })
            }

        label("nothing")
            player(ChatAnim.SAD, "No, sorry, nothing yet.")
            npc(ChatAnim.SAD, "Oh dear, oh dear, there must be something, somewhere...")

        label("robe")
            player(ChatAnim.HAPPY, "I have this robe...")
            goto("not_evidence")
        label("dagger")
            player(ChatAnim.HAPPY, "I found this dagger...")
            goto("not_evidence")
        label("armour")
            player(ChatAnim.HAPPY, "I have this armour...")
            goto("not_evidence")
        label("eye_patch")
            player(ChatAnim.HAPPY, "I have an eye patch...")
            goto("not_evidence")

        label("not_evidence")
            npc(ChatAnim.THINKING, "Let me see...")
            npc("No, sorry, this is not evidence. You need to keep searching, I'm afraid.")

        label("fingernails")
            player(ChatAnim.HAPPY, "Have a look at these...")
            npc("Interesting, very interesting.")
            npc(ChatAnim.THINKING, "Long nails... grey in colour. Well chewed...")
            npc(ChatAnim.HAPPY, "Of course! They belong to a skavid!")
            player(ChatAnim.THINKING, "A skavid?")
            npc("A servant race to the ogres: grey, depressed-looking creatures, always losing nails, teeth and hair!")
            npc("They inhabit the caves in the Feldip Hills.")
            npc("They normally keep to themselves, though. It's unusual for them to venture from their caves.")
            options(
                DialogueOption("caves", "What do you suggest I do?"),
                DialogueOption("caves", "Shall I search the caves?")
            )

        label("caves")
            npc("It's no good searching the caves. Well, not yet, anyway.")
            player(ChatAnim.THINKING, "Why not?")
            npc("They are deep and complex. The only way you will navigate the caves is to have a map or something.")
            npc("It may be that the ogres have one...")
            player(ChatAnim.THINKING, "And how do you know that?")
            npc(ChatAnim.HAPPY, "Well... I don't.")
            options(
                DialogueOption("what_do", "So what do I do?"),
                DialogueOption("wont_bother", "I won't bother then.")
            )

        label("what_do")
            npc("You need to be fearless and gain entrance to Gu'Tanoth, the city of the ogres, then find out how to navigate the caves.")
            player("That sounds scary...")
            npc("Ogres are nasty creatures, yes. Only a strong warrior, and a clever one at that, can get the better of them.")
            player("What do I need to do to get into the city?")
            npc("Well, the guards need to be dealt with. You could start by checking out the ogre settlements found around here.")
            exec { player, _ ->
                removeItem(player, Items.FINGERNAILS_2384)
                Watchtower.setStage(player, GIVEN_FINGERNAILS)
            }
            npc(ChatAnim.HAPPY, "Tribal ogres often dislike their neighbours...")

        label("wont_bother")
            npc(ChatAnim.ANGRY, "Won't bother? Won't bother!")
            npc(ChatAnim.THINKING, "Perhaps this quest is too hard for you?")

        label("given_fingernails")
            npc(ChatAnim.HAPPY, "How's it going?")
            options(
                DialogueOption("difficulty", "I am having difficulty with the tribes.", expression = ChatAnim.SAD),
                DialogueOption("control", "I have everything under control.", expression = ChatAnim.HAPPY),
                DialogueOption("lost_ogre_item", "I have lost something the ogres gave to me.", expression = ChatAnim.SAD)
            )
        label("difficulty")
            npc("Talk to them face to face and don't show any fear. Make sure you are rested and well fed, and fight the good fight!")
        label("control")
            npc("Good, good! I will expect the crystals back shortly then...")
        label("lost_ogre_item")
            npc("Oh, deary me! Well, there's nothing I can do about it. You will have to go back to them, I'm afraid.")

        label("made_relic")
            npc(ChatAnim.HAPPY, "Ah, the warrior returns. Have you found a way into Gu'Tanoth yet?")
            player(ChatAnim.SAD, "I can't get past the guards.")
            npc("Well, ogres dislike others apart from their own kind. What you need is some form of proof of friendship, something to trick them into believing you're their friend.")
            npc(ChatAnim.HAPPY, "Which shouldn't be too hard, considering their intelligence.")
            options(
                DialogueOption("lost_relic", "I have lost the relic you gave me.", expression = ChatAnim.SAD),
                DialogueOption("find_way", "I will find my way in, no problem.", expression = ChatAnim.HAPPY)
            )
        label("lost_relic")
            exec { player, _ -> if (!inInventory(player, Items.OGRE_RELIC_2372)) loadLabel(player, "new_relic") }
            npc(ChatAnim.ANGRY, "Have you gone mad? I can see you have it with you!")
        label("new_relic")
            npc("What? Lost the relic? How careless! It's a good job I copied its design, then! You can take this copy instead - it's just as good.")
            exec { player, _ -> addItemOrDrop(player, Items.OGRE_RELIC_2372) }
            item(Item(Items.OGRE_RELIC_2372), "The wizard gives you another statue.")
        label("find_way")
            npc(ChatAnim.HAPPY, "Yes, I'm sure you will... Good luck!")

        label("given_relic")
            npc("How are you doing with the ogres?")
            player(ChatAnim.HAPPY, "I have gained entry to the city!")
            npc(ChatAnim.HAPPY, "Already? Excellent!")
            player(ChatAnim.THINKING, "I still can't navigate the skavid caves.")
            npc("You need a map of some kind... I bet one of the ogres has one.")
            player("Okay thanks, I'll go and find out.")

        label("given_riddle")
            npc(ChatAnim.HAPPY, "How are you doing?")
            options(
                DialogueOption("puzzle", "Some of the city guards have set me a puzzle."),
                DialogueOption("city", "Can you tell me more about the city?")
            )
        label("puzzle")
            npc(ChatAnim.THINKING, "Ummm, is that so? I can't help you there, I never was much good at puzzles.")
        label("city")
            npc("Yes indeed, this city is very ancient. It's not clear whether the ogres actually constructed it, or whether they took it over from another race.")
            npc("What I can tell you is that the whole city is controlled by a group of ogre shamans.")
            player(ChatAnim.THINKING, "Ogre Shamans?")
            npc(ChatAnim.ANGRY, "Indeed, these ogres have harnessed the black arts. They wield great power.")
            player("They sounds nasty!")
            npc("Indeed they are, but you must confront them to break the power of the ogres. They MUST be beaten!")
            options(
                DialogueOption("scared", "But I'm scared of those shamans!", expression = ChatAnim.THINKING),
                DialogueOption("fear_no_ogre", "Leave it to me, I fear no ogre!", expression = ChatAnim.HAPPY)
            )
        label("scared")
            npc(ChatAnim.SAD, "Scared? To get this far and to falter now... Perchance, you are not ready for the final challenge?")
        label("fear_no_ogre")
            npc(ChatAnim.HAPPY, "That's the spirit! May your search prove fruitful.")

        label("solved_riddle")
            npc(ChatAnim.HAPPY, "How is the quest going?")
            player(ChatAnim.HAPPY, "I have worked out the guard's puzzle.")
            npc(ChatAnim.HAPPY, "My, my! A wordsmith as well as a hero.")
            options(
                DialogueOption("navigating", "I am still trying to navigate the skavid caves.", expression = ChatAnim.THINKING),
                DialogueOption("shamans_cave", "I am trying to get into the shamans' cave."),
                DialogueOption("going_well", "It is going well.", expression = ChatAnim.HAPPY)
            )
        label("navigating")
            npc("Take some illumination with you or else it will be dark.")
        label("shamans_cave")
            npc("Yes, it will be well guarded. Hmmm, let me see...")
            npc("Ah yes, I gather some ogres are allergic to certain herbs... Now what was it? It had white berries and blue leaves.... I remember that!")
            npc("You should try looking through some of the caves...")
        label("going_well")
            npc(ChatAnim.HAPPY, "That's good to hear. We are much closer to fixing the tower now.")

        label("skavid_crystal")
            npc(ChatAnim.HAPPY, "Hello again. How do you fare?")
            options(
                DialogueOption("goes_well", "It goes well. I can now navigate the skavid caves.", expression = ChatAnim.HAPPY),
                DialogueOption("lost_crystal", "I had a crystal but I lost it!", expression = ChatAnim.SAD),
                DialogueOption("ready", "I am now ready for the shamans.", expression = ChatAnim.HAPPY)
            )
        label("goes_well")
            npc(ChatAnim.HAPPY, "That is good news. Let me know if you find anything of interest.")
        label("lost_crystal")
            npc(ChatAnim.SAD, "Oh no, well you had better go back there again then!")
        label("ready")
            npc("Remember all I told you, you must distract the guard somehow. The herbs with blue leaves and berries is what you are looking for.")
            npc("This herb is very poisonous however, handle it carefully. Also, be on your guard in that cave. Who knows what monsters may be in that awful place...")

        label("fed_nightshade")
            player(ChatAnim.SAD, "I have found the cave of ogre shaman, but I cannot touch them!")
            npc("That is because of their magical powers. We must fight them with their own methods; do not speak to them! I suggest a potion...")
            npc("Collect a guam leaf, add jangerberries, then mix in some ground bat bones. You must return it to me before you use it, so that I can empower it with my magic.")
            npc("Be very careful how you mix it as it is extremely volatile. Mixing ingredients of this type in the wrong order can cause explosions!")
            exec { player, _ -> Watchtower.setStage(player, LEARNED_POTION) }
            npc("I hope you've been brushing up Herblore and Magic? I must warn you, only experienced magicians can use the potion. It is too dangerous in the hands of the unskilled.")

        label("learned_potion")
            npc("Any more news?")
            exec { player, _ -> if (inInventory(player, OGRE_POTION)) loadLabel(player, "enchant") }
            player(ChatAnim.ASKING, "Can you tell me again what I need for the potion?")
            npc("Yes indeed, you need some guam leaves, jangerberries and ground bat bones.")
            npc("Then the potion can be powered with magic and the ogre shaman can be destroyed.")

        label("enchant")
            player(ChatAnim.HAPPY, "I have made the potion.")
            npc(ChatAnim.HAPPY, "That's great news; let me infuse it with magic...")
            line("The wizard mutters strange words over the liquid...")
            exec { player, _ ->
                if (!removeItem(player, OGRE_POTION)) { loadLabel(player, "end"); return@exec }
                addItemOrDrop(player, Items.MAGIC_OGRE_POTION_2395)
                Watchtower.setStage(player, MADE_POTION)
            }
            npc("Here it is - a dangerous substance. I must remind you that this potion can only be used if your magic ability is high enough.")

        label("made_potion")
            npc("Hello again. Did the potion work?")
            exec { player, _ ->
                if (Watchtower.shamansKilled(player) < 6) {
                    // a potion made again after the first was lost is enchanted again
                    loadLabel(player, if (inInventory(player, OGRE_POTION) && !inInventory(player, Items.MAGIC_OGRE_POTION_2395)) "enchant" else "still_working")
                }
            }
            player(ChatAnim.HAPPY, "Indeed it did! I wiped out those ogre shamans!")
            exec { player, _ -> if (Watchtower.hasAllCrystals(player)) loadLabel(player, "all_crystals") }
            options(
                DialogueOption("lost_another", "I had another crystal but I lost it.", expression = ChatAnim.SAD),
                DialogueOption("looking", "I am looking for another crystal."),
                DialogueOption("found_another", "I have found another crystal!", expression = ChatAnim.HAPPY)
            )
        label("still_working")
            player("I am still working to rid us of the shamans...")
            npc(ChatAnim.HAPPY, "May you have success in your task.")
        label("lost_another")
            npc("Dissappointing, dissappointing.. Well there's not much I can do... You had better go back and search the area again.")
        label("looking")
            npc("The rock of the shaman is the key. I understand their power is linked to it in some way. You may need something heavy to crack this boulder...")
        label("found_another")
            npc(ChatAnim.HAPPY, "Wonderful! Show it to me so I can confirm it's the real thing...")

        label("all_crystals")
            npc(ChatAnim.HAPPY, "Magnificent! At last you've brought all the crystals.")
            npc(ChatAnim.HAPPY, "Now the shield generator can be activated again. And, once again, Yanille will be safe from the threat of the ogres.")
            exec { player, _ -> Watchtower.setStage(player, FOUND_ALL_CRYSTALS) }
            npc("Set each crystal upon its pillar here.")
            npc(ChatAnim.HAPPY, "Throw the lever to activate the system...")

        label("lever")
            npc("The system is not activated yet. Throw the switch to start it.")

        label("complete")
            npc(ChatAnim.HAPPY, "Hello again adventurer. Thanks again for your help in keeping us safe.")
            options(
                DialogueOption("lost_scroll", "I lost the scroll you gave me.", expression = ChatAnim.SAD),
                DialogueOption("okay", "That's okay.", expression = ChatAnim.HAPPY)
            )
        label("lost_scroll")
            exec { player, _ -> if (!inInventory(player, Items.SPELL_SCROLL_2396)) loadLabel(player, "new_scroll") }
            npc(ChatAnim.HAPPY, "Ho, ho, ho! A comedian to the finish. There it is, in your backpack!")
        label("new_scroll")
            exec { player, _ -> addItemOrDrop(player, Items.SPELL_SCROLL_2396) }
            npc(ChatAnim.HAPPY, "Never mind, have another...")
        label("okay")
            npc(ChatAnim.HAPPY, "We are always in your debt...")

        label("done")
            npc(ChatAnim.HAPPY, "Greetings, friend. I trust all is well with you? Yanille is safe at last!")

        label("end")
    }
}

/** An item shown to the Watchtower wizard. */
class WatchtowerWizardItemDialogue(private val item: Int) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Watchtower.stage(player)
            loadLabel(player, when (item) {
                Items.OGRE_RELIC_2372 -> "relic"
                CRYSTAL_GREW, CRYSTAL_SKAVID, CRYSTAL_SHAMAN, CRYSTAL_ROCK -> if (stage >= FOUND_ALL_CRYSTALS) "more_crystals" else "crystal_$item"
                Items.RELIC_PART_1_2373 -> "part1"
                Items.RELIC_PART_2_2374 -> "part2"
                Items.RELIC_PART_3_2375 -> "part3"
                Items.SKAVID_MAP_2376 -> "map"
                JANGER_VIAL, GUAM_JANGER_VIAL -> "incomplete"
                OGRE_POTION -> if (stage >= COMPLETE) "another_potion" else if (stage >= LEARNED_POTION) "enchant" else "incomplete"
                Items.MAGIC_OGRE_POTION_2395 -> "magic_potion"
                else -> "water"
            })
        }

        label("relic")
            player(ChatAnim.THINKING, "What is this?")
            npc(ChatAnim.THINKING, "It is the ogre statue I finished for you.")

        label("more_crystals")
            npc(ChatAnim.THINKING, "More crystals? I don't need any more now...")

        label("crystal_$CRYSTAL_GREW")
            player(ChatAnim.HAPPY, "Wizard, look what I have found.")
            npc(ChatAnim.HAPPY, "Well done, well done! That's a crystal found! You are clever; hold onto it until you have all four.")
            goto("crystal_check")
        label("crystal_$CRYSTAL_SKAVID")
            player(ChatAnim.HAPPY, "Here is another crystal.")
            npc(ChatAnim.HAPPY, "Superb! Keep up the good work Hold onto it until you have all four...")
            goto("crystal_check")
        label("crystal_$CRYSTAL_SHAMAN")
            player(ChatAnim.HAPPY, "Wizard, I have found another crystal.")
            npc(ChatAnim.HAPPY, "I must say I'm impressed. May Saradomin speed you in finding them all. Hold onto it until you have all four...")
            goto("crystal_check")
        label("crystal_$CRYSTAL_ROCK")
            npc(ChatAnim.HAPPY, "Well done! Well done!")
            goto("crystal_check")

        label("crystal_check")
            exec { player, _ -> if (Watchtower.hasAllCrystals(player) && Watchtower.stage(player) == MADE_POTION) loadLabel(player, "last_one") }
            npc("Keep searching for the others. If you've dropped any, then you will need to go back to where you got it from.")
        label("last_one")
            player(ChatAnim.HAPPY, "This is the last one.")
            npc(ChatAnim.HAPPY, "Magnificent! At last you've brought all the crystals.")
            npc(ChatAnim.HAPPY, "Now the shield generator can be activated again. And, once again, Yanille will be safe from the threat of the ogres.")
            exec { player, _ -> Watchtower.setStage(player, FOUND_ALL_CRYSTALS) }
            npc("Set each crystal upon its pillar here.")
            npc(ChatAnim.HAPPY, "Throw the lever to activate the system...")

        label("part1")
            player("I had this given to me...")
            exec { player, _ -> if (Watchtower.flag(player, ATTR_RELIC_1) || Watchtower.stage(player) >= MADE_RELIC) loadLabel(player, "have_part") }
            npc("It's part of an ogre relic.")
            exec { player, _ -> if (removeItem(player, Items.RELIC_PART_1_2373)) setAttribute(player, ATTR_RELIC_1, true); loadLabel(player, "parts") }
        label("part2")
            player("I got given this by an ogre...")
            exec { player, _ -> if (Watchtower.flag(player, ATTR_RELIC_2) || Watchtower.stage(player) >= MADE_RELIC) loadLabel(player, "have_part") }
            npc("Good good, a part of an ogre relic.")
            exec { player, _ -> if (removeItem(player, Items.RELIC_PART_2_2374)) setAttribute(player, ATTR_RELIC_2, true); loadLabel(player, "parts") }
        label("part3")
            player("An ogre gave me this...")
            exec { player, _ -> if (Watchtower.flag(player, ATTR_RELIC_3) || Watchtower.stage(player) >= MADE_RELIC) loadLabel(player, "have_part") }
            npc("Ah, it's part of an old ogre statue.")
            exec { player, _ -> if (removeItem(player, Items.RELIC_PART_3_2375)) setAttribute(player, ATTR_RELIC_3, true); loadLabel(player, "parts") }
        label("have_part")
            npc(ChatAnim.THINKING, "I already have that part...")

        label("parts")
            exec { player, _ ->
                if (Watchtower.flag(player, ATTR_RELIC_1) && Watchtower.flag(player, ATTR_RELIC_2) && Watchtower.flag(player, ATTR_RELIC_3)) {
                    addItemOrDrop(player, Items.OGRE_RELIC_2372)
                    Watchtower.setStage(player, MADE_RELIC)
                    loadLabel(player, "assembled")
                }
            }
            npc("There may be more parts to find... I'll keep this for later.")
        label("assembled")
            npc(ChatAnim.HAPPY, "Excellent! That seems to be all the pieces. Now I can assemble it...")
            npc("Hmm, yes it is as I thought... A statue symbolising an ogre warrior of old.")
            npc(ChatAnim.HAPPY, "Well, if you ever wanted to make friends with an ogre, then this is the item to have!")
            item(Item(Items.OGRE_RELIC_2372), "The wizard gives you a complete statue.")

        label("map")
            npc(ChatAnim.HAPPY, "Well, well - a map! Indeed, this shows the paths into the skavid caves, so you can go in there.")

        label("incomplete")
            npc(ChatAnim.THINKING, "No, no. The potion is not complete yet.")

        label("another_potion")
            npc(ChatAnim.THINKING, "Another potion? Ooo no, I don't think so...")
            exec { player, _ -> removeItem(player, OGRE_POTION) }
            npc("I can't let you use this now, it's just too dangerous. I'd better take it from you before you injure yourself.")

        label("enchant")
            player(ChatAnim.HAPPY, "I have made the potion.")
            npc(ChatAnim.HAPPY, "That's great news; let me infuse it with magic...")
            line("The wizard mutters strange words over the liquid...")
            exec { player, _ ->
                if (!removeItem(player, OGRE_POTION)) { loadLabel(player, "end"); return@exec }
                addItemOrDrop(player, Items.MAGIC_OGRE_POTION_2395)
                Watchtower.setStage(player, MADE_POTION)
            }
            npc("Here it is - a dangerous substance. I must remind you that this potion can only be used if your magic ability is high enough.")

        label("magic_potion")
            npc(ChatAnim.THINKING, "Yes, that is the potion I enchanted for you. Go and use it now...")

        label("water")
            exec { player, _ -> if (removeItem(player, Items.VIAL_OF_WATER_227)) addItemOrDrop(player, Items.VIAL_229) }
            npc(ChatAnim.HAPPY, "Oh lovely, fresh water... Thanks!")

        label("end")
    }
}

class OgDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Watchtower.count(player, ATTR_OG)) {
                2 -> "helped"
                1 -> "spoken"
                else -> "first"
            })
        }

        label("first")
            npc(ChatAnim.THINKING, "Why you here little rat?")
            options(
                DialogueOption("seek", "I seek entrance to the city of ogres."),
                DialogueOption("kill", "I have come to kill you.", "I have come to kill you!", ChatAnim.ANGRY)
            )
        label("seek")
            npc(ChatAnim.ANGRY, "You got no business there!")
            npc("Just a minute... Maybe if you did something for me, I might help you get in.")
            player(ChatAnim.ASKING, "What can I do to help an ogre?")
            npc("South-east of here der is more ogres - the name of the chieftain is Toban. He stole gold from me and I want it back!")
            exec { player, _ ->
                setAttribute(player, ATTR_OG, 1)
                addItemOrDrop(player, Items.TOBANS_KEY_2378)
            }
            npc("Here is a key to the chest it's in. If you bring it here, I may reward you...")
        label("kill")
            exec { player, _ -> ogresAttack(player) }
            npc(ChatAnim.ANGRY, "Kill me, eh? You shall be crushed like the vermin you are! Guards!")

        label("spoken")
            npc("Where my gold from dat dirty Toban?")
            exec { player, _ -> if (inInventory(player, Items.TOBANS_GOLD_2393)) loadLabel(player, "gold") }
            options(
                DialogueOption("no_gold", "I have your gold.", expression = ChatAnim.HAPPY),
                DialogueOption("not_yet", "I haven't got it yet.", expression = ChatAnim.SAD),
                DialogueOption("lost_key", "I have lost the key!", expression = ChatAnim.SAD)
            )
        label("gold")
            player(ChatAnim.HAPPY, "I have your gold.")
            exec { player, _ ->
                if (!removeItem(player, Items.TOBANS_GOLD_2393)) { loadLabel(player, "end"); return@exec }
                addItemOrDrop(player, Items.RELIC_PART_1_2373)
                setAttribute(player, ATTR_OG, 2)
            }
            npc(ChatAnim.HAPPY, "Well well, the little rat has got it! Take this to show little rat is a friend to the ogres. Hahahahaha!")
            item(Item(Items.RELIC_PART_1_2373), "The ogre gives you part of a horrible statue.")
        label("no_gold")
            npc(ChatAnim.ANGRY, "No you don't! If you want to impress me, get da gold I asked for!")
        label("not_yet")
            npc(ChatAnim.ANGRY, "Don't come back until you have it, unless you wanna be on tonight's menu!")
        label("lost_key")
            exec { player, _ -> if (inInventory(player, Items.TOBANS_KEY_2378)) loadLabel(player, "has_key") }
            exec { player, _ -> addItemOrDrop(player, Items.TOBANS_KEY_2378) }
            npc(ChatAnim.ANGRY, "Stoopid! Take another and don't lose it!")
        label("has_key")
            npc(ChatAnim.ANGRY, "Oh yeah? What's dat den?")
            player(ChatAnim.THINKING, "Oh yeah, I've got it right here.")
            npc(ChatAnim.ANGRY, "Stoopid!")

        label("helped")
            npc(ChatAnim.ROLLING_EYES, "It's the little rat again.")
            options(
                DialogueOption("other_tasks", "Do you have any other tasks for me?"),
                DialogueOption("lost_part", "I have lost the relic part you gave me.", expression = ChatAnim.SAD)
            )
        label("other_tasks")
            npc(ChatAnim.ROLLING_EYES, "No, I have no more tasks for you, now go away.")
        label("lost_part")
            exec { player, _ -> if (!inInventory(player, Items.RELIC_PART_1_2373)) loadLabel(player, "new_part") }
            npc(ChatAnim.ANGRY, "Are you blind? I can see you got it even from here!")
        label("new_part")
            exec { player, _ -> addItemOrDrop(player, Items.RELIC_PART_1_2373) }
            npc(ChatAnim.ANGRY, "Grrr, why do I bother? It's a good job I got another part.")

        label("end")
    }
}

class GrewDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Watchtower.count(player, ATTR_GREW)) {
                2 -> "helped"
                1 -> "spoken"
                else -> "first"
            })
        }

        label("first")
            npc(ChatAnim.ANGRY, "What do you want, little morsel? You would look good on my plate!")
            player("I want to enter the city of ogres.")
            npc(ChatAnim.HAPPY, "Hah! I should eat you instead!")
            options(
                DialogueOption("help", "Don't eat me; I can help you.", expression = ChatAnim.AMAZED),
                DialogueOption("kill", "You will have to kill me first.", expression = ChatAnim.ANGRY)
            )
        label("help")
            npc(ChatAnim.ROLLING_EYES, "What can a morsel like you do for me?")
            player(ChatAnim.HAPPY, "I am a mighty adventurer, slayer of monsters and user of magic powers.")
            npc("Well, well, perhaps the morsel can help after all...")
            exec { player, _ -> setAttribute(player, ATTR_GREW, 1) }
            npc(ChatAnim.HAPPY, "If you t'ink you're tough, find Gorad, my enemy to the south-east, and knock one of his teeth out! Heheheheh!")
        label("kill")
            exec { player, _ -> ogresAttack(player) }
            npc(ChatAnim.ANGRY, "That's not tricky - guards!")

        label("spoken")
            npc("The morsel is back. Does it have our tooth for us?")
            exec { player, _ -> if (inInventory(player, Items.OGRE_TOOTH_2377)) loadLabel(player, "tooth") }
            player("Err, I don't have it.")
            npc(ChatAnim.ANGRY, "Morsel, you dare to return without the tooth! Either you are stoopid, or wants to be eaten!")
        label("tooth")
            player(ChatAnim.HAPPY, "I have it.")
            exec { player, _ ->
                if (!removeItem(player, Items.OGRE_TOOTH_2377)) { loadLabel(player, "end"); return@exec }
                setAttribute(player, ATTR_GREW, 2)
                addItemOrDrop(player, Items.RELIC_PART_2_2374)
                addItemOrDrop(player, CRYSTAL_GREW)
            }
            npc(ChatAnim.HAPPY, "That'll annoy Gorad lots! Heheheheh!")
            npc(ChatAnim.HAPPY, "Here's a token of my gratitude: some old gem I stole from Gorad, and an old part of a statue.")
            item(Item(Items.RELIC_PART_2_2374), Item(CRYSTAL_GREW), "You get part of a horrible statue... and one of the crystals!")

        label("helped")
            npc(ChatAnim.ANGRY, "What are you doing here, morsel?")
            options(
                DialogueOption("anything_else", "Can I do anything else for you?"),
                DialogueOption("lost_part", "I've lost the relic part you gave me.", expression = ChatAnim.SAD) { player, _ -> !Watchtower.flag(player, ATTR_RELIC_2) },
                DialogueOption("lost_crystal", "I've lost the crystal you gave me.", expression = ChatAnim.SAD)
            )
        label("anything_else")
            npc(ChatAnim.ANGRY, "I have nothing left for you but the cooking pot!")
        label("lost_part")
            exec { player, _ -> if (!inInventory(player, Items.RELIC_PART_2_2374)) loadLabel(player, "new_part") }
            npc(ChatAnim.ANGRY, "You lie to me, morsel!")
        label("new_part")
            exec { player, _ -> addItemOrDrop(player, Items.RELIC_PART_2_2374) }
            npc(ChatAnim.ANGRY, "Stupid morsel, I have another. Take it and go now before I lose my temper.")
        label("lost_crystal")
            exec { player, _ -> if (!hasAnItem(player, CRYSTAL_GREW).exists() && Watchtower.stage(player) < FOUND_ALL_CRYSTALS) loadLabel(player, "new_crystal") }
            npc(ChatAnim.ANGRY, "How dare you lie to me morsel! I will grind you up for my bread!")
        label("new_crystal")
            exec { player, _ -> addItemOrDrop(player, CRYSTAL_GREW) }
            npc("I suppose you want another? I suppose just this once I could give you my copy...")

        label("end")
    }
}

class TobanDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Watchtower.count(player, ATTR_TOBAN)) {
                2 -> "helped"
                1 -> "spoken"
                else -> "first"
            })
        }

        label("first")
            npc(ChatAnim.THINKING, "What do you want, small thing?")
            options(
                DialogueOption("seek", "I seek entrance to the city of ogres."),
                DialogueOption("die", "Die, creature!", expression = ChatAnim.ANGRY)
            )
        label("seek")
            npc(ChatAnim.HAPPY, "Hahaha! You'll never get in there.")
            player("I'll find a way, trust me.")
            npc("Bold words for a t'ing so small.")
            options(
                DialogueOption("something", "I could do something for you..."),
                DialogueOption("die", "Die, creature!", expression = ChatAnim.ANGRY)
            )
        label("something")
            npc(ChatAnim.HAPPY, "Hahaha! This creature t'inks it can help me! I would eat you now, but for your puny size.")
            exec { player, _ -> setAttribute(player, ATTR_TOBAN, 1) }
            npc("Prove to me your might: bring me the bones of an adult dragon to chew on, and I'll eat them, not you.")
        label("die")
            exec { player, _ -> impact(player, 5) }
            npc(ChatAnim.HAPPY, "Hahaha! It t'inks it's a match for Toban, does it?")

        label("spoken")
            npc(ChatAnim.HAPPY, "Hahaha! Small thing returns. Did you bring the dragon bone?")
            exec { player, _ -> if (inInventory(player, Items.DRAGON_BONES_536)) loadLabel(player, "bones") }
            player("I don't have what you want.")
            npc("Then you shall get nothing from me!")
        label("bones")
            player(ChatAnim.HAPPY, "When I say I will get something, I get it!")
            exec { player, _ ->
                if (!removeItem(player, Items.DRAGON_BONES_536)) { loadLabel(player, "end"); return@exec }
                addItemOrDrop(player, Items.RELIC_PART_3_2375)
                setAttribute(player, ATTR_TOBAN, 2)
            }
            npc(ChatAnim.HAPPY, "Hahaha! Small thing has done it. Toban is glad, take this...")
            item(Item(Items.RELIC_PART_3_2375), "The ogre gives you part of a statue.")

        label("helped")
            npc(ChatAnim.ROLLING_EYES, "The small thing returns; what do you want now?")
            options(
                DialogueOption("another_task", "I seek another task."),
                DialogueOption("lost_part", "I can't find the relic part you gave me.", expression = ChatAnim.SAD)
            )
        label("another_task")
            npc(ChatAnim.SUSPICIOUS, "Have you arrived for dinner? Hahaha! Be gone, small thing!")
        label("lost_part")
            exec { player, _ -> if (!inInventory(player, Items.RELIC_PART_3_2375)) loadLabel(player, "new_part") }
            npc(ChatAnim.ANGRY, "Small thing, you lie to me! I always says that small things are big trouble.")
        label("new_part")
            exec { player, _ -> addItemOrDrop(player, Items.RELIC_PART_3_2375) }
            npc(ChatAnim.ROLLING_EYES, "Small thing, how could you be so careless? Here, take this one.")

        label("end")
    }
}

class GoradDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (Watchtower.count(player, ATTR_GREW) == 1) loadLabel(player, "teeth") }
        player(ChatAnim.HAPPY, "Hello!")
        npc(ChatAnim.SUSPICIOUS, "You know who I is?")
        options(
            DialogueOption("ugly", "A big, ugly creature.", expression = ChatAnim.HAPPY),
            DialogueOption("dont_know", "I don't know who you are.", expression = ChatAnim.ROLLING_EYES)
        )
        label("ugly")
            exec { player, _ -> impact(player, 12) }
            npc(ChatAnim.ANGRY, "I hit you!")
        label("dont_know")
            npc(ChatAnim.ANGRY, "I am Gorad, and you are tiny. Go now and I won't chase you!")
        label("teeth")
            player(ChatAnim.HAPPY, "I've come to knock your teeth out!")
            npc(ChatAnim.ANGRY, "You shut your face! I smack you till you dead and sorry!")
            exec { player, npc -> npc.attack(player) }
    }
}

/** The guards of the gate to the mad skavid's cave want a bar of gold. */
class GoldGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Watchtower.count(player, ATTR_GOLD)) {
                2 -> "paid"
                1 -> "asked"
                else -> "first"
            })
        }
        label("paid")
            npc("I know you, creature; you may pass.")
        label("asked")
            npc(ChatAnim.ASKING, "Creature, did you bring me the gold?")
            exec { player, _ -> if (inInventory(player, Items.GOLD_BAR_2357)) loadLabel(player, "gold") }
            player(ChatAnim.SAD, "No, I don't have it.")
            npc(ChatAnim.ANGRY, "No gold, no passage. Get out of this city!")
            exec { player, _ -> WatchtowerListeners.push(player, WatchtowerListeners.HILL, "The guard pushes you outside the city.") }
        label("gold")
            player(ChatAnim.HAPPY, "Here it is!")
            exec { player, _ -> if (removeItem(player, Items.GOLD_BAR_2357)) setAttribute(player, ATTR_GOLD, 2) else loadLabel(player, "end") }
            npc(ChatAnim.HAPPY, "It's brought it! On your way.")
            exec { player, _ -> WatchtowerListeners.push(player, WatchtowerListeners.INSIDE_GOLD_GATE, null) }
        label("first")
            npc(ChatAnim.ANGRY, "Halt! You cannot pass here.")
            player(ChatAnim.HAPPY, "I am a friend to ogres.")
            npc(ChatAnim.ANGRY, "You will be my friend only with gold. Bring me a bar of pure gold and I will let you pass.")
            exec { player, _ -> setAttribute(player, ATTR_GOLD, 1) }
            npc(ChatAnim.ANGRY, "For now - begone!")
            exec { player, _ -> WatchtowerListeners.push(player, WatchtowerListeners.HILL, "The guard pushes you outside the city.") }
        label("end")
    }
}

/** The guards of the north-west gate want proof of friendship: the relic. [shown] is an item used on them. */
class RelicGuardDialogue(private val shown: Int = -1) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                Watchtower.stage(player) >= GIVEN_RELIC -> if (shown == -1) "pass" else "nothing_needed"
                shown == Items.RELIC_PART_1_2373 || shown == Items.RELIC_PART_2_2374 || shown == Items.RELIC_PART_3_2375 -> "bits"
                shown == Items.OGRE_RELIC_2372 || Watchtower.flag(player, ATTR_GATE) -> "proof"
                else -> "first"
            })
        }
        label("pass")
            npc("It's the small creature; you may pass.")
        label("nothing_needed")
            npc("Don't need anything from you, creature.")
        label("bits")
            npc(ChatAnim.ANGRY, "What's this thing? It looks a bit like our Dalgroth... but it's in bits... Go away!")
            exec { player, _ -> WatchtowerListeners.push(player, WatchtowerListeners.HILL, "The guard pushes you back down the hill.") }
        label("first")
            npc(ChatAnim.ANGRY, "Stop, creature! Only ogres and their friends allowed in this city. Show me a sign of companionship, like a lost relic or somefing, and you may pass")
            exec { player, _ -> setAttribute(player, ATTR_GATE, true) }
            npc(ChatAnim.HAPPY, "Until then, back to whence you came!")
            exec { player, _ -> WatchtowerListeners.push(player, WatchtowerListeners.HILL, "The guard pushes you back down the hill.") }
        label("proof")
            npc(ChatAnim.ASKING, "Well, what proof of friendship did you bring?")
            exec { player, _ -> if (inInventory(player, Items.OGRE_RELIC_2372) && Watchtower.stage(player) == MADE_RELIC) loadLabel(player, "relic") }
            player(ChatAnim.SAD, "I don't have anything.")
            npc(ChatAnim.ANGRY, "Why have you returned with no proof of companionship? Back to whence you came!")
            exec { player, _ -> WatchtowerListeners.push(player, WatchtowerListeners.HILL, "The guard pushes you back down the hill.") }
        label("relic")
            player(ChatAnim.HAPPY, "I have a relic from a chieftan!")
            exec { player, _ ->
                removeItem(player, Items.OGRE_RELIC_2372)
                Watchtower.setStage(player, GIVEN_RELIC)
            }
            npc(ChatAnim.HAPPY, "It's got the statue of Dalgroth. Welcome to Gu'Tanoth, friend of the ogres.")
            exec { player, _ -> WatchtowerListeners.push(player, WatchtowerListeners.INSIDE_CITY_GATE, null) }
    }
}

/** The battlement guards want a gift from the market: a rock cake. [shown] is an item used on them. */
class BattlementGuardDialogue(private val shown: Int = -1) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val cake = Watchtower.count(player, ATTR_CAKE)
            loadLabel(player, when {
                shown == Items.ROCK_CAKE_2379 -> if (cake == 1) "cake" else "why_cake"
                shown == Items.OGRE_RELIC_2372 -> "relic"
                shown != -1 -> "rubbish"
                cake == 2 -> "pass"
                cake == 1 -> "asked"
                else -> "first"
            })
        }
        label("why_cake")
            player(ChatAnim.THINKING, "Why am I giving this cake to an ogre?")
        label("relic")
            npc(ChatAnim.ANGRY, "It's a relic, what of it?")
            exec { player, _ ->
                sendChat(player, "Ow!")
                sendMessage(player, "The guard gives you a smack around the head.")
            }
            npc(ChatAnim.ANGRY, "Bring me something good next time!")
        label("rubbish")
            exec { player, _ -> impact(player, 2) }
            npc(ChatAnim.ANGRY, "Uh? What do you seek to gain by giving me this rubbish?")
        label("pass")
            npc("It's that creature again. This time we will let it go.")
        label("asked")
            npc("Stop, creature! Oh it's you. Well, what have you got for us, then?")
            exec { player, _ -> if (inInventory(player, Items.ROCK_CAKE_2379)) loadLabel(player, "cake") }
            player(ChatAnim.SAD, "I didn't bring anything.")
            npc(ChatAnim.ANGRY, "Didn't bring anything! In that case shove off!")
            exec { player, _ -> WatchtowerListeners.push(player, WatchtowerListeners.HILL_LOWER, "The guard pushes you out of the city.") }
        label("cake")
            player("How about this?")
            exec { player, _ -> if (removeItem(player, Items.ROCK_CAKE_2379)) setAttribute(player, ATTR_CAKE, 2) else loadLabel(player, "end") }
            npc(ChatAnim.HAPPY, "Well, well, look at this. My favourite: rock cake! Okay, we will let it through.")
        label("first")
            npc(ChatAnim.ANGRY, "Oi! Where do you think you are going? You are for the cooking pot!")
            options(
                DialogueOption("friend", "But I am a friend to ogres...", expression = ChatAnim.ASKING),
                DialogueOption("not_if", "Not if I can help it.", expression = ChatAnim.AMAZED)
            )
        label("friend")
            exec { player, _ -> setAttribute(player, ATTR_CAKE, 1) }
            npc("Prove it to us with a gift. Get us something from the market.")
            player(ChatAnim.ASKING, "Like what?")
            npc(ChatAnim.HAPPY, "Surprise us...")
        label("not_if")
            npc(ChatAnim.ANGRY, "You can help by being tonight's dinner, or you can go away. Now, which shall it be?")
            options(
                DialogueOption("going", "Okay, okay, I'm going.", expression = ChatAnim.SAD),
                DialogueOption("die", "I tire of ogres; prepare to die!", expression = ChatAnim.ROLLING_EYES)
            )
        label("going")
            npc(ChatAnim.HAPPY, "Back to whence you came!")
            exec { player, _ -> WatchtowerListeners.push(player, WatchtowerListeners.HILL_LOWER, "The guard pushes you out of the city.") }
        label("die")
            npc(ChatAnim.ANGRY, "Grrrrr!")
            exec { player, npc -> npc.attack(player) }
        label("end")
    }
}

/** The guards at the broken bridge take 20 coins for the jump. */
class BridgeGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Oi! Little thing, if you want to cross here, you can pay me first - 20 gold pieces!")
        player(ChatAnim.ASKING, "20 gold pieces to jump off a bridge!!?")
        npc(ChatAnim.HAPPY, "That's what I said, like it or lump it.")
        options(
            DialogueOption("pay", "Okay, I'll pay it."),
            DialogueOption("forget", "Forget it, I'm not paying.", expression = ChatAnim.SAD)
        )
        label("pay")
            npc(ChatAnim.HAPPY, "A wise choice, little thing.")
            exec { player, _ -> if (removeItem(player, Item(Items.COINS_995, 20))) loadLabel(player, "jump") }
            npc(ChatAnim.ANGRY, "And where is your money? Grrrr! Do you want to get hurt or something?")
        label("jump")
            exec { player, _ -> WatchtowerListeners.jumpBridge(player) }
            player(ChatAnim.HAPPY, "Phew! I just made it.")
        label("forget")
            npc(ChatAnim.ANGRY, "In that case you're not crossing.")
            line("The guard blocks your path.")
    }
}

/** The city guards past the bridge set the riddle whose answer is a death rune. [rune]: one was used on them. */
class CityGuardDialogue(private val rune: Boolean = false) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                rune -> "rune"
                Watchtower.stage(player) >= SOLVED_RIDDLE -> "solved"
                else -> "first"
            })
        }
        label("rune")
            player(ChatAnim.HAPPY, "I worked it out!")
            exec { player, _ ->
                if (!removeItem(player, Item(Items.DEATH_RUNE_560, 1))) { loadLabel(player, "end"); return@exec }
                addItemOrDrop(player, Items.SKAVID_MAP_2376)
                Watchtower.setStage(player, SOLVED_RIDDLE)
                sendMessage(player, "The guard gives you a map.")
            }
            npc(ChatAnim.HAPPY, "Well, well. The imp has done it! Thanks for the rune; This is what you be needing...")

        label("solved")
            npc(ChatAnim.ROLLING_EYES, "What is it?")
            options(
                DialogueOption("other_riddles", "Do you have any other riddles for me?"),
                DialogueOption("lost_map", "I have lost the map you gave me.", expression = ChatAnim.SAD)
            )
        label("other_riddles")
            npc(ChatAnim.HAPPY, "Yes, what looks good on a plate with salad?")
            options(
                DialogueOption("dont_know", "I don't know...", expression = ChatAnim.THINKING),
                DialogueOption("pizza", "A nice pizza?", expression = ChatAnim.HAPPY)
            )
        label("dont_know")
            npc(ChatAnim.ANGRY, "You! Now go, and bother me no more.)")
        label("pizza")
            npc(ChatAnim.ANGRY, "Grr! Think you are a comedian, eh? Get lost!")
        label("lost_map")
            exec { player, _ -> if (!inInventory(player, Items.SKAVID_MAP_2376)) loadLabel(player, "new_map") }
            npc(ChatAnim.ANGRY, "Are you blind? What is that you are carrying?")
            player(ChatAnim.SUSPICIOUS, "Oh, that map...")
        label("new_map")
            exec { player, _ -> addItemOrDrop(player, Items.SKAVID_MAP_2376) }
            npc(ChatAnim.ROLLING_EYES, "What's the point? Take this copy and bother me no more!")

        label("first")
            npc(ChatAnim.ANGRY, "Grrrr, what business you got here?")
            player("I am on an errand.")
            npc(ChatAnim.THINKING, "So what you want with me?")
            options(
                DialogueOption("killer", "I am an ogre killer come to destroy you!", expression = ChatAnim.HAPPY),
                DialogueOption("passage", "I seek passage into the skavid caves.")
            )
        label("killer")
            npc(ChatAnim.ANGRY, "I would like to see you try!")
            exec { player, npc -> npc.attack(player) }
        label("passage")
            npc(ChatAnim.ASKING, "Is that so... You humour me small thing. Answer this riddle and I will help you...")
            exec { player, _ -> if (Watchtower.stage(player) == GIVEN_RELIC) Watchtower.setStage(player, GIVEN_RIDDLE) }
            npc("I want you to bring me an item: I will give you all the letters of this item, you work out what it is...")
            npc("My first is in days, but not in years,", "My second is in evil, and also in tears,", "My third is in all, but not in none,", "My fourth is in hot, but not in sun.")
            npc("My fifth is in heaven, and also in hate,", "My sixth is in fearing, but not in fate,", "My seventh is in plush, but not in place.")
            npc("My eighth is in nine, but not in eight,", "My last is in earth, and also in great.")
            npc("My whole is an object, that magic will make,", "It brings wrack and ruin to all in its wake...", "Now how long I wonder, will this riddle take?")
        label("end")
    }
}

/** One of the four skavids who each know a word: [says] is its greeting, [word] the reply it understands. */
class SkavidDialogue(private val says: String, private val word: String, private val learned: String, private val reply: String, private val attr: String) : DialogueLabeller() {
    private fun to(option: String) = if (option == word) "understood" else "fail"

    override fun addConversation() {
        exec { player, _ -> if (Watchtower.flag(player, attr)) loadLabel(player, "known") }
        npc(ChatAnim.ROLLING_EYES, says)
        exec { player, _ -> if (!Watchtower.flag(player, ATTR_SKAVID)) loadLabel(player, "no_words") }
        line("The skavid is trying to communicate...")
        options(
            DialogueOption(to("Cur"), "Cur."),
            DialogueOption(to("Ar"), "Ar."),
            DialogueOption(to("Ig"), "Ig."),
            DialogueOption(to("Nod"), "Nod."),
            DialogueOption("fail", "Gor.")
        )
        label("understood")
            exec { player, _ -> setAttribute(player, attr, true) }
            line("It seems the skavid understood you.")
            npc(ChatAnim.HAPPY, reply)
        label("fail")
            npc("???")
            line("It seems that was the wrong reply.")
        label("known")
            npc(ChatAnim.ROLLING_EYES, learned)
            exec { player, _ -> sendMessage(player, if (Watchtower.stage(player) >= COMPLETE) "You have already learned the skavid language." else "You have already talked to this skavid.") }
        label("no_words")
            player("???")
            line("The skavid is trying to communicate...", "You don't know any skavid words yet!")
    }
}

class ScaredSkavidDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                Watchtower.stage(player) >= COMPLETE -> "complete"
                Watchtower.knowsSkavid(player) -> "learned"
                Watchtower.flag(player, ATTR_SKAVID) -> "learning"
                else -> "first"
            })
        }
        label("complete")
            npc(ChatAnim.HAPPY, "Ah, master. You did well to understand our language.")
        label("learned")
            npc(ChatAnim.HAPPY, "Master, my kinsmen tell me you have learned skavid. You should speak to the mad ones in their cave.")
        label("learning")
            npc(ChatAnim.HAPPY, "Master, how are you doing learning our language?")
            player(ChatAnim.HAPPY, "I am studying the speech of your kind...")
        label("first")
            npc(ChatAnim.AMAZED, "Tanath cur, tanath cur!")
            player("???")
            npc(ChatAnim.SAD, "Don't hurt me, don't hurt me!")
            player("Stop moaning, creature. I know about you skavids - you serve those monsters, the ogres.")
            npc(ChatAnim.AMAZED, "Please don't touch me!")
            player(ChatAnim.ANGRY, "You have something that belongs to me...")
            npc(ChatAnim.AMAZED, "I don't have anything; please believe me!")
            player(ChatAnim.ROLLING_EYES, "Somehow, I find your words hard to believe.")
            npc(ChatAnim.SUSPICIOUS, "I'm begging your kindness; I don't have it!")
            options(
                DialogueOption("hand_over", "I don't believe you, hand it over!", expression = ChatAnim.ANGRY),
                DialogueOption("not_hurt", "Okay, okay, I'm not going to hurt you.", expression = ChatAnim.HAPPY)
            )
        label("hand_over")
            npc(ChatAnim.AMAZED, "Ahhhhh, help!")
            player(ChatAnim.SAD, "Oh great, I'm not getting anywhere.")
        label("not_hurt")
            npc(ChatAnim.HAPPY, "Thank you, kind one.")
            npc("I'll tells you where that things you wants is. The mad skavids have it in their cave in the city.")
            npc("You will have to learn skavid, otherwise they will not talks to you. Make sure you remembers all that you hear.")
            npc("Let me tells you the most common skavid words...")
            npc("Ar, nod, gor, ig, cur.")
            exec { player, _ -> setAttribute(player, ATTR_SKAVID, true) }
            npc("Those will gets you started...")
    }
}

/**
 * The mad skavid says one of the four phrases the other skavids taught; the right reply earns a crystal:
 * "Ar cur" - Gor, "Bidith ig" - Cur, "Cur tanath" - Bidith, "Gor nod" - Tanath.
 */
class MadSkavidDialogue : DialogueLabeller() {
    private fun answer(player: Player, phrase: Int) = if (getAttribute(player, ATTR_MAD_PHRASE, -1) == phrase) "correct" else "wrong"

    override fun addConversation() {
        exec { player, _ ->
            if (Watchtower.stage(player) >= SKAVID_CRYSTAL) loadLabel(player, "has_crystal")
            else if (Watchtower.knowsSkavid(player)) {
                val phrase = RandomFunction.random(4)
                setAttribute(player, ATTR_MAD_PHRASE, phrase)
                loadLabel(player, "phrase$phrase")
            }
        }
        npc(ChatAnim.HAPPY, "Tanath gor ar bidith?")
        player("???")
        line("You cannot communicate with the skavid.", "It seems you haven't learned enough of their language yet...")

        label("phrase0")
            npc(ChatAnim.ROLLING_EYES, "Ar cur...")
            goto("reply")
        label("phrase1")
            npc(ChatAnim.ROLLING_EYES, "Bidith ig...")
            goto("reply")
        label("phrase2")
            npc(ChatAnim.ROLLING_EYES, "Cur tanath...")
            goto("reply")
        label("phrase3")
            npc(ChatAnim.ROLLING_EYES, "Gor nod...")
            goto("reply")

        label("reply")
            options(
                DialogueOption("cur", "Cur."),
                DialogueOption("ar", "Ar."),
                DialogueOption("bidith", "Bidith."),
                DialogueOption("tanath", "Tanath."),
                DialogueOption("gor", "Gor.")
            )
        label("cur")
            exec { player, _ -> loadLabel(player, answer(player, 1)) }
        label("bidith")
            exec { player, _ -> loadLabel(player, answer(player, 2)) }
        label("tanath")
            exec { player, _ -> loadLabel(player, answer(player, 3)) }
        label("gor")
            exec { player, _ -> loadLabel(player, answer(player, 0)) }
        label("ar")
            line("It seems your response has upset the skavid.")
            npc("Grrr!")

        label("wrong")
            line("The response was wrong.")
            npc("???")
        label("correct")
            npc(ChatAnim.HAPPY, "Heh-heh! So you speak a little skavid eh? I'm impressed, here take this prize...")
            exec { player, _ ->
                addItemOrDrop(player, CRYSTAL_SKAVID)
                Watchtower.setStage(player, SKAVID_CRYSTAL)
            }
            item(Item(CRYSTAL_SKAVID), "The skavid gives you a large crystal.")

        label("has_crystal")
            npc(ChatAnim.THINKING, "What, you gots the crystal...")
            options(
                DialogueOption("lost", "But I've lost it!", expression = ChatAnim.SAD),
                DialogueOption("okay", "Oh, okay then.")
            )
        label("lost")
            exec { player, _ -> if (Watchtower.stage(player) < FOUND_ALL_CRYSTALS && !hasAnItem(player, CRYSTAL_SKAVID).exists()) loadLabel(player, "another") }
            npc(ChatAnim.THINKING, "I haves no more for you.")
        label("another")
            npc(ChatAnim.THINKING, "Alright, take this one then...")
            exec { player, _ -> addItemOrDrop(player, CRYSTAL_SKAVID) }
            item(Item(CRYSTAL_SKAVID), "The skavid gives you a crystal.")
        label("okay")
            npc("You be on your way, then.")
    }
}

/** The guards of the shamans' enclave, in the market. [nightshade]: cave nightshade was used on them. */
class EnclaveGuardDialogue(private val nightshade: Boolean = false) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                nightshade -> if (Watchtower.stage(player) < SKAVID_CRYSTAL) "skavids_first" else "nightshade"
                Watchtower.stage(player) < SKAVID_CRYSTAL -> "minion"
                else -> "talk"
            })
        }
        label("skavids_first")
            player("I think I had better deal with those skavids first...")
        label("nightshade")
            exec { player, _ ->
                if (!removeItem(player, Items.CAVE_NIGHTSHADE_2398)) { loadLabel(player, "end"); return@exec }
                if (Watchtower.stage(player) == SKAVID_CRYSTAL) Watchtower.setStage(player, FED_NIGHTSHADE)
            }
            npc(ChatAnim.AMAZED, "What is this!!! Arrrrgh! I cannot stand this plant! Ahhh, it burns! It burns!!!")
            exec { player, _ -> WatchtowerListeners.enterEnclave(player, "You run past the guard while he's busy.") }
        label("minion")
            npc(ChatAnim.ROLLING_EYES, "Stop bothering me, minion!")
        label("talk")
            npc(ChatAnim.ASKING, "What do you want?")
            options(
                DialogueOption("go_in", "I want to go in there.", skipPlayer = true),
                DialogueOption("rid", "I want to rid the world of ogres.", expression = ChatAnim.ANGRY)
            )
        label("go_in")
            exec { player, _ ->
                if (Watchtower.stage(player) >= COMPLETE) {
                    sendMessage(player, "The guard looks at you suspiciously...")
                    WatchtowerListeners.enterEnclave(player, "You run past while the guard is thinking...")
                    loadLabel(player, "end")
                }
            }
            player("I want to go in there.")
            npc(ChatAnim.ANGRY, "Oh you do, do you? How about 'no'?")
            exec { player, npc -> npc.attack(player) }
        label("rid")
            npc(ChatAnim.ANGRY, "You dare mock me, creature!")
            exec { player, npc -> npc.attack(player) }
        label("end")
    }
}

/** Dal, the ogre trader with the general store. */
class OgreTraderDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ASKING, "What the human be wantin'?")
        options(
            DialogueOption("see", "Can I see what you are selling?"),
            DialogueOption("nothing", "I don't need anything.")
        )
        label("see")
            npc(ChatAnim.ROLLING_EYES, "I suppose so.")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("nothing")
            npc(ChatAnim.ROLLING_EYES, "As you wish.")
    }
}

/** Grud, the ogre merchant with the herblore stall. */
class OgreMerchantDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ASKING, "Does the little creature want to buy sumfin'?")
        options(
            DialogueOption("yes", "Yes I do.", expression = ChatAnim.HAPPY),
            DialogueOption("no", "No I don't.")
        )
        label("yes")
            npc(ChatAnim.ROLLING_EYES, "Welcome to Grud's Herblore Stall.")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("no")
            npc(ChatAnim.ROLLING_EYES, "Suit yourself.")
    }
}

/** The two market ogres who do not trade: [line] and a fight. */
class HostileTraderDialogue(private val line: String) : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ANGRY, line)
        exec { player, npc -> npc.attack(player) }
    }
}

class TowerGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hello. What are you doing here?")
        npc("We are the tower guards - our business is our own!")
    }
}
