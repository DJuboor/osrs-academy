package content.quest.defenderofvarrock

import content.data.Quests
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.AEONISIG
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.BLURITE_ORE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.CURATOR
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.DRAUL
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FITZHARMON
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FORGE_ASKED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FORGE_SEEN
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.FORGE_STOKED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.HARTWIN
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.HOLE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.HORVIK
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.JULIET
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.KING_ROALD
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.LIST
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.LIST_READ
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.MET_ARRAV
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.RELDO
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.REPORTED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ROMEO
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SAVED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SCRAP
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SCRAP_OF_PAPER
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SEEN_ARMY
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SEEN_BALCONY
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SHIELD
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SHIELD_OF_ARRAV
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.SIR_PRYSIN
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.STARTED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.TRACKING
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.TRAIL_END
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.UNLOCKED
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ATTR_MET_RAMARNO
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.ATTR_PIE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.REDBERRY_PIE
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.adopted
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.complete
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.setVb
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.vb
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills

/** Hands the talk back to the NPC's own dialogue (shop, other quests) a tick later. */
internal fun fallback(player: Player, npc: NPC) {
    runTask(player, 1) { player.dialogueInterpreter.open(npc.id, npc) }
}

internal fun hasFollower(player: Player) = player.familiarManager.hasFamiliar() || player.familiarManager.hasPet()

/** Captain Rovin, north-west tower of Varrock Palace (and of its fallen copy during the invasion). */
class RovinDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ ->
            val v = vb(p)
            val withHartwin = Hartwin.following(p)
            loadLabel(p, when {
                v == 0 -> "start"
                v < TRACKING && !withHartwin -> "ready"
                v < UNLOCKED && withHartwin -> "on_way"
                v < TRACKING -> "on_way"
                v < UNLOCKED -> "hartwin_left"
                v < SEEN_BALCONY -> "news_trapdoor"
                v < SEEN_ARMY -> "news_zemouregal"
                v == SEEN_ARMY -> "report"
                v == REPORTED -> "dwarf_not_yet"
                v < FORGE_SEEN -> "dwarf_done"
                v == FORGE_SEEN -> "invasion"
                v < DefenderOfVarrock.SAVED -> if (!inInventory(p, SHIELD_OF_ARRAV) && !inEquipment(p, SHIELD_OF_ARRAV)) "lost_shield" else "progress"
                v == DefenderOfVarrock.SAVED -> "saved"
                else -> "other"
            })
        }

        label("start")
            npc("What are you doing up here? Only the palace guards are allowed up here.")
            player("Just exploring, really.")
            exec { p, n -> if (!questReady(p)) loadLabel(p, "no_reqs") }
            npc("Hmmm, an explorer, eh? I might have a little task for you if you're interested.")
            options(
                DialogueOption("quest", "Ooh, good, sounds like a quest."),
                DialogueOption("task", "What sort of task are we talking about here?"),
                DialogueOption("busy", "I've got other things I'd rather be doing.")
            )
        label("no_reqs")
            npc("Well go and do it somewhere else!")
        label("busy")
            npc("If you're so busy, stop wasting time up here. This room is still off-limits, you know.")
        label("quest")
            npc("Yes, 'quest' would be an apt description, if that appeals more to you adventurer types.")
            goto("task")
        label("task")
            npc("I'd use my own guards for this but, for some reason, I have a high staff turnover and I don't have the men to spare. Anyway, I've recently been receiving reports of zombies organising in the Wilderness.")
            player("Zombies in the Wilderness? That doesn't seem all that unusual to me.")
            npc("The concept of zombies in the Wilderness I'm not worried about, but one of my scouts has reported large numbers of them forming ranks.")
            npc("Zombies don't naturally organise themselves, so someone must be organising them.")
            npc("There are necromancers in the Wilderness who've caused problems with zombie armies in the past. I need you to find out what's going on and whether or not it's a threat to the security of Varrock.")
            player("Where in the Wilderness have these zombies been spotted?")
            npc(ChatAnim.ANGRY, "The scout who reported the zombies will be able to tell you that. HARTWIN, GET UP HERE!")
            exec { p, n -> Hartwin.summon(p, n) }
            npc(HARTWIN, "Yessir!")
            npc("Hartwin, tell us about the zombies you witnessed in the Wilderness.")
            npc(HARTWIN, "Yessir. I was scouting north of Varrock and the creepy building surrounded by lava, sir. There's an old graveyard there, often with zombies shuffling about it.")
            npc("Yes, yes, the Graveyard of Shadows, I know of it. Get to the point please.")
            npc(HARTWIN, "Well, this time there were more zombies than usual. It looked like an army; they were even standing in lines. Better equipped too, sir.")
            npc(HARTWIN, "It looked like they were all facing a shadowy figure, but I didn't investigate further for fear of being discovered.")
            exec { p, _ -> setAttribute(p, "dov:name", p.username) }
            npc("Right, well, ${player?.username ?: "you"} is more experienced in combat than you.")
            npc("I want the two of you to go up there and investigate further, to find out who this 'shadowy figure' is and what they're planning.")
            options(
                DialogueOption("not_now", "Not Right Now", "I've got other things I'd rather be doing."),
                DialogueOption("accept", "Accept Quest", skipPlayer = true),
                title = "Choose an option"
            )
        label("not_now")
            npc("If you're so busy, stop wasting time up here. This room is still off-limits, you know.")
            exec { p, _ -> Hartwin.dismiss(p) }
        label("accept")
            exec { p, _ -> if (!startQuest(p, Quests.DEFENDER_OF_VARROCK)) loadLabel(p, "no_reqs") }
            npc(HARTWIN, "${player?.username ?: "Adventurer"}, are you ready to get going?")
            goto("go_options")

        label("ready")
            npc("Are you ready to get going on your mission to the Wilderness yet?")
            options(
                DialogueOption("ready_yes", "Yes, I'm ready now."),
                DialogueOption("ready_no", "No, I'm not ready yet.")
            )
        label("ready_no")
            npc("Well, I hope you're ready soon. We've not got all day.")
        label("ready_yes")
            exec { p, n -> if (Hartwin.following(p)) loadLabel(p, "here") }
            npc(ChatAnim.ANGRY, "HARTWIN, GET UP HERE. ${if (player?.appearance?.isMale != false) "HE" else "SHE"}'S READY TO GO!")
            exec { p, n -> Hartwin.summon(p, n) }
            npc(HARTWIN, "Hartwin, reporting for duty, sir!")
            goto("go")
        label("here")
            npc(HARTWIN, "I'm here, ready and waiting.")
            goto("go")

        label("go_options")
            options(
                DialogueOption("go", "Okay, let's get going.", skipPlayer = true),
                DialogueOption("later", "No, I need to do some things first.")
            )
        label("later")
            npc(HARTWIN, "Okay, come back and talk to Rovin when you're ready. I've got other things to be getting on with for now.")
            exec { p, _ -> Hartwin.dismiss(p) }
        label("go")
            player("Okay, let's get going.")
            exec { p, _ -> if (hasFollower(p)) loadLabel(p, "animal") }
            npc(HARTWIN, "I can teleport us both to the Graveyard of Shadows in the Wilderness. It's a dangerous area, but I can cover our track so that we only encounter brainless zombies.")
            npc(HARTWIN, "Let's go!")
            exec { p, _ -> Hartwin.teleportToGraveyard(p) }
        label("animal")
            npc(HARTWIN, "You should get rid of your animal first. This is a covert mission. It's going to be harder to sneak with that around.")

        label("on_way")
            npc("Haven't you two made it to the Graveyard of Shadows yet?")
            player("No. We are on our way, though.")

        label("hartwin_left")
            npc("Hartwin turned up here. He says that you had to leave and do something else. Are you ready to continue the mission?")
            options(
                DialogueOption("ready_yes", "Yes, I'm ready.", "Yes, I'm ready now."),
                DialogueOption("ready_no", "No, I'm not ready yet."),
                title = "Choose an option"
            )

        label("news_trapdoor")
            npc("So, what news from your scouting mission?")
            player("We've tracked the zombie army to a hidden trapdoor.")
            npc("What information have you found out about this army?")
            player("Err, nothing yet.")
            npc(ChatAnim.ANGRY, "I need to know what the zombie army is up to! Get down that trapdoor and figure out what is going on.")
            exec { p, _ -> if (Hartwin.following(p)) loadLabel(p, "end") }
            goto("hartwin_left")

        label("news_zemouregal")
            npc("So, what news from your scouting mission?")
            player("Well, we managed to track down the zombie army. What's more, we discovered that they're being commanded by a mahjarrat going by the name of Zemouregal.")
            npc(ChatAnim.WORRIED, "Zemouregal! Are you sure? That's bad news. For as long as the people of Varrock can remember, Zemouregal has been talked about in hushed tones as one to be feared.")
            npc(ChatAnim.WORRIED, "Zemouregal attacking Varrock again is people's greatest fear and worst nightmare. You must head back into the Wilderness and find out what Zemouregal is planning.")
            exec { p, _ -> if (Hartwin.following(p)) loadLabel(p, "end") }
            goto("hartwin_left")

        label("report")
            npc("So, what news from your scouting mission?")
            player("Well, we managed to track down the zombie army. What's more, we discovered that they're being commanded by a mahjarrat going by the name of Zemouregal.")
            npc(ChatAnim.WORRIED, "Zemouregal! Are you sure? That's bad news. For as long as the people of Varrock can remember, Zemouregal has been talked about in hushed tones as one to be feared.")
            npc(ChatAnim.WORRIED, "Zemouregal attacking Varrock again is people's greatest fear and worst nightmare.")
            npc(HARTWIN, "The legends are true, sir! We saw Arrav too: undead and under the control of Zemouregal, just like the legends say, sir.")
            npc("Wow, this is quite some news you bring, and not of the happy sort. I'm almost afraid to ask, but any news on Zemouregal's plans?")
            player("Yes, he plans for Arrav to lead the zombie army in an attack on Varrock, and he plans it soon.")
            npc(ChatAnim.WORRIED, "It's almost too frightening to contemplate that the fall of Varrock could come to pass in our lifetime. What can we do to stop this?")
            npc(HARTWIN, "We have the shield, sir! The legends say that's how Zemouregal was stopped last time.")
            npc("The Shield of Arrav? Hmm, yes, but is it really any use? The legends say the son of the founder held the shield and the zombies fell before him, but, in recent years, we have not been able to unlock such power.")
            npc("We had thought that maybe the legends were exaggerated and it was just an ordinary shield.")
            npc(HARTWIN, "The imcando dwarves are said to know the secrets of the shield, but I've not heard much mention of them in recent years, sir. I've even heard they may be extinct.")
            player("At least one exists. In my travels I've met an imcando called Thurgo, living in southern Asgarnia.")
            exec { p, _ -> setVb(p, REPORTED); Hartwin.dismiss(p) }
            npc("Then, ${player?.username ?: "adventurer"}, I entrust you to speak to this Thurgo and seek his advice on how to use the shield to defend our city.")
            npc("In the meantime, I shall move the shield into the palace - it will be better defended here than in the museum.")

        label("dwarf_not_yet")
            npc("Have you spoken to that dwarf yet?")
            player("No, not yet. I'll be on my way shortly.")

        label("dwarf_done")
            npc("Have you spoken to that dwarf yet?")
            player("Yes, he didn't know a lot. Not to worry, though: he gave me another lead. I may be able to discover what we need if I can find a lost imcando 'Sacred Forge'.")
            npc("So, what are you doing back here?")
            player("Err, I thought I'd report back on my progress.")
            npc(ChatAnim.ANGRY, "We haven't got time for that. See if you can find that forge.")

        label("invasion")
            npc(ChatAnim.WORRIED, "There are zombies all over the palace! I hope you bear good news or we're all doomed. It can't be long until they move on the rest of Varrock.")
            player("Sort of. I know that only someone of a certain bloodline can use the shield: a descendant of one of the first elders of Varrock. I'm not sure how I'd find someone of that lineage still alive today, though.")
            npc("I'm not sure myself. There are various census records and the like in the Palace Library downstairs. I'd start by looking there.")
            npc("I brought the shield up here for its protection; here, you'd better take it with you.")
            exec { p, _ -> addItemOrDrop(p, SHIELD_OF_ARRAV); setVb(p, SHIELD) }
            item(core.game.node.item.Item(SHIELD_OF_ARRAV), "Captain Rovin hands you the Shield of Arrav.")

        label("progress")
            npc("Any progress on finding the descendant of the founder of Varrock? These zombies are ripping the place apart.")
            player("Not yet, no.")
            npc("Please try to make some progress; I quite like Varrock.")

        label("lost_shield")
            npc("Here, I have the Shield of Arrav; you'd better take it with you.")
            exec { p, _ -> addItemOrDrop(p, SHIELD_OF_ARRAV) }
            item(core.game.node.item.Item(SHIELD_OF_ARRAV), "Captain Rovin hands you the Shield of Arrav.")

        label("saved")
            exec { p, _ -> if (!isQuestComplete(p, Quests.ALL_FIRED_UP)) loadLabel(p, "saved_plain") }
            npc(ChatAnim.HAPPY, "Wow, you did it! The zombies have all gone and you've saved Varrock! The beacon network you helped to test also saved a lot of lives.")
            goto("saved_rest")
        label("saved_plain")
            npc(ChatAnim.HAPPY, "Wow, you did it! The zombies have all gone and you've saved Varrock!")
            goto("saved_rest")
        label("saved_rest")
            player("Dimintheis Fitzharmon helped as well.")
            npc(ChatAnim.HAPPY, "Well, thanks to you both. This victory will go down in Varrock history.")
            player("It's a pity that we didn't catch any of the leaders. Zemouregal, Sharathteerk and Arrav are all still at large.")
            exec { p, _ -> if (!complete(p)) finishQuest(p, Quests.DEFENDER_OF_VARROCK) }
            npc("Yes, I doubt it's the last we've heard of them; hopefully, it will be a long, long time before they can rebuilt their forces and cause us much harm.")

        label("other")
            exec { p, n -> fallback(p, n) }
        label("end")
    }

    private fun questReady(p: Player) = p.questRepository.getQuest(Quests.DEFENDER_OF_VARROCK).hasRequirements(p)
}

/** Hartwin, while he follows you. */
class HartwinDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ ->
            val v = vb(p)
            loadLabel(p, if (v == STARTED && Hartwin.inGraveyard(p)) "centre" else "menu")
        }
        label("centre")
            exec { p, _ -> Hartwin.fade(p) }
            player("Well, here we are in the graveyard. There's a few zombies here, but it's hardly an army.")
            npc("I swear there was an army here. They must have moved on. Hmm, I wonder...")
            npc("Aha, yes, look at these tracks here. The zombies seem to have been wandering around - as zombies are known to do - but there are also trails leading out of the graveyard.")
            exec { p, _ -> setVb(p, TRACKING) }
            player("Brilliant, Hartwin. Let's follow these and see where they go.")
            exec { p, _ -> Hartwin.fade(p) }

        label("menu")
            exec { p, _ -> if (vb(p) >= UNLOCKED && !Hartwin.nearBase(p)) loadLabel(p, "base") }
            options(
                DialogueOption("mission", "I want to talk about the mission."),
                DialogueOption("home", "Can you teleport me back to Varrock?"),
                title = "Choose an option"
            )
        label("mission")
            exec { p, _ ->
                val v = vb(p)
                loadLabel(p, when {
                    v < TRACKING -> "m_closer"
                    v < TRAIL_END -> "m_tracks"
                    v < UNLOCKED -> "m_end"
                    v < SEEN_BALCONY -> "m_trapdoor"
                    else -> "m_arrav"
                })
            }
        label("m_closer")
            npc("We should get closer to the graveyard to look for those zombies.")
        label("m_tracks")
            npc("We need to continue following the zombie tracks I found in the west of the graveyard.")
        label("m_end")
            npc("There must be something near where the footprints came to an end.")
        label("m_trapdoor")
            npc("We should explore the area under the trapdoor further.")
        label("m_arrav")
            npc("I can't believe I've actually seen Arrav. We should explore Zemouregal's base further.")
        label("home")
            npc("Okay, but we should get on with this mission soon.")
            exec { p, _ -> Hartwin.teleportHome(p) }
        label("base")
            npc("We should explore the area under the trapdoor further.")
            npc("I can teleport us back to that base in the Wilderness. Just be prepared!")
            options(
                DialogueOption("base_go", "Let's go!", skipPlayer = true),
                DialogueOption("base_no", "I'm not ready yet.", skipPlayer = true),
                title = "Choose an option"
            )
        label("base_go")
            exec { p, _ -> Hartwin.teleportToGraveyard(p) }
        label("base_no")
    }
}

/**
 * Simon, the cape merchant by the Chaos Temple. The transcript has no line of his for this quest; these are written
 * from the 2009 walkthrough ("they walked into the nearby altar and didn't come back out").
 */
class SimonDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("army", "Have you seen an army of zombies come this way?"),
            DialogueOption("other", "Talk about something else.", skipPlayer = true),
            title = "Choose an option"
        )
        label("army")
            npc("An army? Aye, a whole column of them shuffled past my pitch, clanking in their armour. Not one of them wanted a cape.")
            player("Where did they go?")
            npc("Into the temple, by the altar. They walked in and never came back out. I'm not going in there to look, either.")
        label("other")
            exec { p, n -> fallback(p, n) }
    }
}

/** Thurgo, south of Port Sarim. */
class ThurgoDefenderDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ ->
            val v = vb(p)
            loadLabel(p, when {
                v == REPORTED -> "menu"
                !inInventory(p, SCRAP_OF_PAPER) && v < HOLE -> "lost"
                else -> "again"
            })
        }
        label("menu")
            options(
                DialogueOption("arrav", "I'd like to ask about the Shield of Arrav.", "I'd like to ask about the Shield of Arrav. I've heard that the imcando dwarves know about this item."),
                DialogueOption("other", "Something else.", skipPlayer = true),
                title = "Choose an option"
            )
        label("arrav")
            npc("I have heard of the artefact of which you speak. I believe it currently resides in the city of Varrock.")
            player("I know that - I've just come from there. There are, however, legends that say it can be powerful, if used correctly. I need to know how to unlock that power to defend Varrock from a deadly foe.")
            npc("Unfortunately, the properties of the shield are as shrouded in legend for me as they are for the people of Varrock.")
            npc("I have an idea though. No, it's silly.")
            player("What? What? Tell me.")
            npc("Well, you could go to Camdozaal.")
            player("What on RuneScape is Camdozaal?")
            npc("It was a great hall under Ice Mountain that used to belong to us, the imcando dwarves. We lost it many years ago in the time of my great-grandfather.")
            npc("When barbarians brutally attacked the imcando dwarves, they caused a huge cave-in. Those few imcando dwarves left alive fled the area, due to the many rampaging barbarians around there.")
            npc("There was a Sacred Forge in Camdozaal. Our sages would look into it and find all sorts of useful information.")
            npc("The sages used to come down here to get blurite to power the forge with. Maybe it still exists, if it didn't get destroyed in the cave-in.")
            player("Have you not looked for it yourself?")
            npc("Oh, I've tried, but it's really a mess in the entrance tunnel. It's thoroughly blocked.")
            npc("I'm more of a smith than a miner myself and I didn't really have the proper digging tools or a light source. Maybe you'll fare better, though.")
            npc("It's a little hard to find because it often gets covered in snow, but I do have its location on this piece of paper here.")
            exec { p, _ -> addItemOrDrop(p, SCRAP_OF_PAPER); setVb(p, SCRAP) }
            item(core.game.node.item.Item(SCRAP_OF_PAPER), "Thurgo hands you a scrap of paper.")
            npc("Good luck with finding the forge. I've always thought it a shame that its knowledge has been lost to the world.")
        label("again")
            player("So, any more information on how to find Camdozaal?")
            npc("It's buried in the snow on Ice Mountain. That scrap of paper I gave you should reveal its location.")
            options(
                DialogueOption("end", "Thanks.", skipPlayer = true),
                DialogueOption("other", "Something else.", skipPlayer = true),
                title = "Choose an option"
            )
        label("lost")
            player("I've lost that piece of paper that shows the location of Camdozaal.")
            npc("Good job I gave you a copy, then.")
            exec { p, _ -> addItemOrDrop(p, SCRAP_OF_PAPER) }
            item(core.game.node.item.Item(SCRAP_OF_PAPER), "Thurgo hands you a scrap of paper.")
        label("other")
            exec { p, n -> fallback(p, n) }
        label("end")
    }
}

/** Ramarno, the blind sage of Camdozaal. */
class RamarnoDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ ->
            val v = vb(p)
            loadLabel(p, when {
                inInventory(p, REDBERRY_PIE) && !getAttribute(p, ATTR_PIE, false) -> "pie"
                v == FORGE_STOKED -> "stoked"
                v >= FORGE_SEEN -> "after"
                !getAttribute(p, ATTR_MET_RAMARNO, false) -> "intro"
                else -> "options"
            })
        }
        label("pie")
            npc(ChatAnim.HAPPY, "What is that divine smell? Could it be-?")
            player("Redberry pie?")
            npc(ChatAnim.HAPPY, "It really is! A legendary redberry pie. I don't suppose I could have some?")
            options(
                DialogueOption("pie_yes", "Okay, here you go."),
                DialogueOption("pie_no", "No, it's my pie."),
                title = "Choose an option"
            )
        label("pie_yes")
            exec { p, _ ->
                if (removeItem(p, REDBERRY_PIE)) {
                    setAttribute(p, ATTR_PIE, true)
                    rewardXP(p, Skills.SMITHING, 1000.0)
                } else loadLabel(p, "after_pie")
            }
            line("Ramarno eats all of the pie.")
            npc(ChatAnim.HAPPY, "The reputation of the redberry pie is well deserved; that was absolutely amazing. Let me reward you for allowing me to experience such an exquisite taste sensation.")
            line("Ramarno gives you knowledge of some Smithing techniques. You gain 1,000 smithing experience.")
            goto("after_pie")
        label("pie_no")
            npc("A pity, but understandable. I wouldn't give away redberry pie if I had any, either.")
            goto("after_pie")
        label("after_pie")
            exec { p, _ ->
                loadLabel(p, when {
                    vb(p) == FORGE_STOKED -> "stoked"
                    vb(p) >= FORGE_SEEN -> "after"
                    !getAttribute(p, ATTR_MET_RAMARNO, false) -> "intro"
                    else -> "options"
                })
            }

        label("intro")
            player(ChatAnim.HAPPY, "Wow! I didn't expect to find anyone down here.")
            npc("I have been here for many years. There were a handful who survived the cave-in caused by the barbarians but, over the years, we have dwindled in numbers.")
            exec { p, _ -> setAttribute(p, ATTR_MET_RAMARNO, true) }
            npc("My name is Ramarno. I am a sage of the imcando dwarves and I am now the only guardian of the Sacred Forge.")
            goto("options")

        label("options")
            options(
                DialogueOption("survive", "Wow, how did you survive here so long?"),
                DialogueOption("camdozaal", "So, this is Camdozaal?", optionIf = { _, _ -> true }),
                DialogueOption("imcando", "Wow, another imcando dwarf!"),
                DialogueOption("forge", "I wish to use the Sacred Forge.", optionIf = { p, _ -> vb(p) in HOLE until FORGE_STOKED }),
                title = "Choose an option"
            )
        label("survive")
            npc("We dwarves are adept at surviving underground. Besides, I have fresh water in here and fish swim in from outside.")
            options(
                DialogueOption("cloth", "Why are you wearing that cloth?"),
                DialogueOption("camdozaal", "So, this is Camdozaal?"),
                DialogueOption("imcando", "Wow, another imcando dwarf!"),
                DialogueOption("forge", "I wish to use the Sacred Forge.", optionIf = { p, _ -> vb(p) in HOLE until FORGE_STOKED }),
                title = "Choose an option"
            )
        label("cloth")
            npc("This cloth over my eyes? I am blind. My eyes were ruined by falling rocks when I was caught in the cave-in.")
            goto("options")
        label("camdozaal")
            npc(ChatAnim.ANGRY, "Well, it's part of Camdozaal. This used to be a huge, magnificent place. Now, it's mostly filled with rubble.")
            npc(ChatAnim.ANGRY, "Curse those barbarians. They caused the cave-in that destroyed our home. At least the Sacred Forge survived.")
            goto("options")
        label("imcando")
            npc("There are some more of my people left, then? I always wondered what happened to the rest of the imcando and whether they were all killed by the barbarians.")
            player("Well, I have to admit that race hasn't fared well. I know one who is named Thurgo. I don't know if there are any others about. You're considered a rather endangered species.")
            npc("Well, I hope this Thurgo can come to visit an old sage. If you meet any more of the imcando on your adventures, I would very much like to know.")
            goto("options")
        label("forge")
            npc("The Sacred Forge is not for idle fortune-telling. What is your cause?")
            player("The city of Varrock is under grave threat from Zemouregal the mahjarrat. We have an artefact called the Shield of Arrav, which we think may be able to help, but we don't know how to unlock its power.")
            npc("I must admit, saving a city from the threat of mahjarrat is a worthy cause. I will help you. I would look into the flames of the forge myself, but, as you can see, I am blind.")
            player("Thank you, Ramarno.")
            npc("Wait a minute. The forge will only reveal its secrets to those who respect metal and know the ways of Smithing.")
            player("Well, I've done a fair bit of Smithing.")
            exec { p, _ -> setVb(p, FORGE_ASKED) }
            npc("Good, good. Well, the first thing you must do is stoke the forge with blurite; then I will work the magics to light it.")

        label("stoked")
            player("I've now put the blurite in the forge.")
            npc("Okay, let's get cracking.")
            exec { p, n -> DefenderCutscenes.ForgeCutscene(p).start() }

        label("after")
            player("Thank you for your help with the forge. I must get back to Captain Rovin as quickly as possible.")
            npc("Good luck with your quest.")
    }
}

/** Reldo in the library during the invasion. */
class ReldoDefenderDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ -> if (vb(p) >= LIST) loadLabel(p, "list") }
        npc(ChatAnim.WORRIED, "What's going on? Where did all these zombies come from?")
        options(
            DialogueOption("zombies", "I'd like to talk about the invading zombies.", skipPlayer = true),
            DialogueOption("other", "I'd like to talk about something else.", skipPlayer = true),
            title = "Choose an option"
        )
        label("zombies")
            exec { p, _ -> if (vb(p) < SHIELD) loadLabel(p, "early") }
            player("Reldo, I need your help. I must find out if there are any living descendants of the founder of Varrock.")
            npc("Normally, I'm the first person to chat about local history, but you may have noticed that there are zombies all over the place.")
            player("Reldo, this information may help us to defeat the zombies. Now, I know that the founder of Varrock became an elder of the town during the same time of the legendary Arrav. That's as much as I know.")
            npc("I did have an old document pertaining to that time. It had a list of the elders who sent Arrav on the quest for the shield. I think it was on my desk before a zombie knocked it onto the floor.")
            exec { p, _ -> setVb(p, RELDO) }
            player("Well, I'm sure I'll find it. Once I've found the names, I still need to find who is descended from them.")
            npc("Well, I suppose you could consult the old census; see if any of the surnames on the census match those on the list.")
            player("Thanks, Reldo, you've been very helpful.")
        label("early")
            player("It's an army of zombies belonging to Zemouregal the mahjarrat.")
            npc(ChatAnim.WORRIED, "Oh no, that is bad news indeed.")
            player("I am working on a plan to get rid of them, fingers crossed.")
        label("list")
            player("The list of elders looks useful, but I still need to find someone who is descended from the elders.")
            npc("Good luck. Feel free to consult the census over there. Maybe some of the surnames in the census match those on the list.")
        label("other")
            exec { p, n -> fallback(p, n) }
    }
}

/**
 * The people of the palace while the zombies hold it, and the elders' descendants once the list is read. One class
 * for all eight: the line each one says is a table keyed by NPC id. Romeo, Juliet and Draul Leptoc were 2009's
 * candidates and have no transcript; their lines follow the others' pattern word for word.
 */
class DescendantDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, n ->
            val v = vb(p)
            val shieldStage = v in LIST_READ until SAVED
            loadLabel(p, when (n.id) {
                KING_ROALD -> if (shieldStage) "roald" else "roald_busy"
                AEONISIG -> if (shieldStage) "aeonisig" else "aeonisig_busy"
                SIR_PRYSIN, DefenderOfVarrock.SIR_PRYSIN_2 -> if (shieldStage) "prysin" else "prysin_busy"
                CURATOR -> if (shieldStage) "curator" else "other"
                HORVIK -> if (shieldStage) "horvik" else "other"
                ROMEO -> if (shieldStage) "romeo" else "other"
                JULIET -> if (shieldStage) "juliet" else "other"
                DRAUL -> if (shieldStage) "draul" else "other"
                DefenderOfVarrock.ELLAMARIA -> "queen"
                DefenderOfVarrock.TREZNOR -> "treznor"
                DefenderOfVarrock.ARRAV_TALK -> "arrav"
                else -> "other"
            })
        }

        // King Roald
        label("roald_busy")
            npc("I'm rather busy right now. In case you hadn't noticed, there are zombies all over the palace.")
            options(
                DialogueOption("roald_z", "Talk about Zombies.", "I'm sorry, Your Majesty. I'm trying to get rid of them."),
                DialogueOption("other", "Talk about something else.", skipPlayer = true),
                title = "Choose an option"
            )
        label("roald_z")
            npc(ChatAnim.ANGRY, "Well, help get rid of them, rather than standing there yapping at me.")
        label("roald")
            npc("I'm rather busy right now. In case you hadn't noticed, there are zombies all over the palace.")
            options(
                DialogueOption("roald_s", "Talk about Zombies.", "So I can see. We might have a solution with this shield, though."),
                DialogueOption("other", "Talk about something else.", skipPlayer = true),
                title = "Choose an option"
            )
        label("roald_s")
            npc("No one has figured out how to unlock the powers of the shield in hundreds of years - are we so desperate that we are relying on legends?")
            exec { p, _ -> if (!hasShield(p)) loadLabel(p, "noshield") }
            player("I have a reason to believe that you are descended from an original elder of Varrock.")
            npc("That's right. Would you expect anything less of the man who is king?")
            player("No, Your Majesty, but it might mean that you can use the shield to defeat the zombies. Here, hold the shield and see if anything happens.")
            npc("Well, I have held the shield before, but I'll give it a go.")
            line("You pass the shield to King Roald.")
            npc("It doesn't seem to be doing anything special.")
            player("It must be someone else who is descended from the correct elder, then. Ah, well, thank you for your time.")

        // Aeonisig Raispher
        label("aeonisig_busy")
            npc(ChatAnim.WORRIED, "What's going on? Where have all these zombies come from?")
            options(
                DialogueOption("aeonisig_z", "Talk about the zombie invasion.", "They're an army belonging to Zemouregal."),
                DialogueOption("other", "Talk about something else.", skipPlayer = true),
                title = "Choose an option"
            )
        label("aeonisig_z")
            npc(ChatAnim.WORRIED, "Zemouregal? Saradomin preserve us!")
        label("aeonisig")
            npc(ChatAnim.WORRIED, "What's going on? Where have all these zombies come from?")
            options(
                DialogueOption("aeonisig_s", "Talk about the zombie invasion.", "They're an army belonging to Zemouregal."),
                DialogueOption("other", "Talk about something else.", skipPlayer = true),
                title = "Choose an option"
            )
        label("aeonisig_s")
            npc(ChatAnim.WORRIED, "Zemouregal? Saradomin preserve us!")
            exec { p, _ -> if (!hasShield(p)) loadLabel(p, "noshield") }
            player("You might be able to help with this shield, though.")
            npc("Ahh, the legend of the shield. We don't really know how to use its power, though.")
            player("I have reason to believe you are descended from an original elder of Varrock,")
            player("which might mean that you have the ability to use the shield to defeat the zombies. Here, hold the shield and see if anything happens.")
            npc("Well, I suppose it's worth a try.")
            line("Aeonisig tries holding the shield.")
            exec { p, n -> if (adopted(p) == n.id) loadLabel(p, "aeonisig_pry") }
            npc("No, nothing special seems to be happening.")
            player("It must be someone else who is descended from the correct elder then. Ah, well, Aeonisig, thank you for your time.")
        label("aeonisig_pry")
            npc("No, nothing special seems to be happening. Why do you think I'm descended from an original elder of Varrock, anyway?")
            player("Well, your surname is Raispher. It matches the name of an early elder called Dathero Raispher.")
            npc("That's smart thinking, I like it. Unfortunately, it's also flawed,")
            npc("because I'm not actually a blood descendant of the Raispher family. My great-grandfather was adopted into the Raispher family.")
            player("So, are there any genuine Raisphers around?")
            exec { p, _ -> setVb(p, FITZHARMON) }
            npc("Well, none with the name Raispher. The last descendant of the Raispher line was a lady named Lucinda Raispher. She married into the Fitzharmon family.")
            player("Well that's handy to know. Thank you for your help.")

        // Sir Prysin
        label("prysin_busy")
            npc(ChatAnim.WORRIED, "Where did all these zombies come from?")
            player("It's an invasion by Zemouregal.")
            npc(ChatAnim.WORRIED, "The gods preserve us!")
            player("I am working on a plan to get rid of them, fingers crossed.")
            npc(ChatAnim.SAD, "We're doomed.")
        label("prysin")
            npc(ChatAnim.WORRIED, "Where did all these zombies come from?")
            player("I need your help with this shield.")
            exec { p, _ -> if (!hasShield(p)) loadLabel(p, "noshield_q") }
            npc("What shield?")
            player("It's the Shield of Arrav. A descendant of an original elder of Varrock can apparently use it to stop the zombie army. You're one of those descendants, although I'm not sure if you're the right one.")
            npc("Well, I suppose anything is worth a try.")
            line("Sir Prysin tries holding the shield.")
            exec { p, _ -> if (adopted(p) == SIR_PRYSIN) loadLabel(p, "prysin_pry") }
            npc("No, nothing special seems to be happening.")
            player("It must be someone else who is descended from the correct elder then. Ah, well, Prysin, thank you for your time.")
        label("prysin_pry")
            npc("No, nothing special seems to be happening. Why did you think I was descended from an original elder of Varrock, anyway?")
            player("Well, your surname is Prysin. It matches the name of an early elder called Khom Prysin.")
            npc("Well, it's good thinking, but I'm not actually a blood descendant of the Prysins. My great-grandfather was adopted into the Prysin family.")
            player("So, are there any genuine Prysins about?")
            exec { p, _ -> setVb(p, FITZHARMON) }
            npc("Well, none with the name Prysin. The last blood descendant of the Prysin line was a lady named Rhee Prysin. She married into the Fitzharmon family.")
            player("Well, that's handy to know. Thank you for your help.")

        // Curator Haig Halen
        label("curator")
            npc("Welome to the museum of Varrock.")
            options(
                DialogueOption("curator_s", "Talk about the zombie invasion.", "Hi. I need to speak to you. A zombie army invaded the palace and you might be the one who is able to stop them."),
                DialogueOption("other", "Talk about something else.", skipPlayer = true),
                title = "Choose an option"
            )
        label("curator_s")
            npc("I'm flattered, but I'm sure I don't have the combat prowess for those kinds of shenanigans.")
            exec { p, _ -> if (!hasShield(p)) loadLabel(p, "noshield") }
            player("Ah, but the Shield of Arrav may be able to help here.")
            npc("I'm not sure the shield, nice as it is, will make that much difference.")
            player("I have reason to believe that you are descended from an original elder of Varrock,")
            player("which might mean you have the ability to use the shield to defeat the zombies. Here, hold the shield and see if anything happens.")
            npc("Well, I've held it a few times in the course of my curator job, but I'll give it a go.")
            line("You pass the shield to Haig.")
            exec { p, _ -> if (adopted(p) == CURATOR) loadLabel(p, "curator_pry") }
            npc("No, nothing special seems to be happening.")
            player("It must be someone else who is descended from the correct elder then. Ah, well, thank you for your time.")
        label("curator_pry")
            npc("No, nothing special seems to be happening. Why do you think I'm descended from an original elder of Varrock, anyway?")
            player("Well, your surname is Halen. It matches the name of an early elder called Marv Halen.")
            npc("Now, that is smart thinking. Unfortunately, it's also flawed, because I'm not actually a blood descendant of the original Halen family. My great-grandfather was adopted.")
            player("So, are there any genuine Halens around?")
            exec { p, _ -> setVb(p, FITZHARMON) }
            npc("Well, I'm the only one I know of with the Halen surname. The last descendant of the Halen line, that I know of, was a lady named Edwina. She married into the Fitzharmon family.")
            player("Well that's handy to know. Thank you for your help.")

        // Horvik
        label("horvik")
            npc("Hello, do you need any help?")
            options(
                DialogueOption("other", "Do you want to trade?", skipPlayer = true),
                DialogueOption("horvik_s", "Talk about the zombie invasion.", "Horvik, I need to speak to you about a matter of some urgency. A zombie army invaded the palace and you might be the one who is able to stop them."),
                DialogueOption("horvik_no", "No, thanks. I'm just looking around."),
                title = "Choose an option"
            )
        label("horvik_no")
            npc("Well, come and see me if you're ever in need of armour!")
        label("horvik_s")
            npc("I like to think I'm good in a fight, but a whole zombie army seems a bit much for me to take on.")
            exec { p, _ -> if (!hasShield(p)) loadLabel(p, "noshield") }
            player("I'm sure it would be - but I have here the Shield of Arrav!")
            npc("I've seen the shield; a good bit of workmanship.")
            player("I have reason to believe that you are descended from an original elder of Varrock,")
            player("which might mean you have the ability to use the shield to defeat the zombies. Here, hold the shield and see if anything happens.")
            npc("It all seems a bit unlikely to me, but I'll give it a go.")
            line("You pass the shield to Horvik.")
            exec { p, _ -> if (adopted(p) == HORVIK) loadLabel(p, "horvik_pry") }
            npc("It doesn't seem to be doing anything exciting.")
            player("It must be someone else who is descended from the correct elder then. Ah, well, thank you for your time.")
        label("horvik_pry")
            npc("It doesn't seem to be doing anything exciting. Why do you think I'm descended from an original elder of Varrock, anyway?")
            player("Well, your surname is Ravitz. It matches the name of an early elder called Ramone Ravitz.")
            npc("Now, that is smart thinking. Unfortunately, it's also flawed, because I'm not actually a blood descendant of the original Ravitz family. My great-grandfather was adopted.")
            player("So, are there any genuine Ravitz's around?")
            exec { p, _ -> setVb(p, FITZHARMON) }
            npc("Well, I'm the only one I know of with the Ravitz surname. The last descendant of the Ravitz line, that I know of, was a lady named Shauna Ravitz. She married into the Fitzharmon family.")
            player("Well that's handy to know. Thank you for your help.")

        // Romeo, Juliet and Draul Leptoc (2009's other candidates)
        label("romeo")
            exec { p, _ -> if (!hasShield(p)) loadLabel(p, "noshield_q") }
            player("I have reason to believe that you are descended from an original elder of Varrock,")
            player("which might mean you have the ability to use the shield to defeat the zombies. Here, hold the shield and see if anything happens.")
            npc("Well, I suppose it's worth a try.")
            line("You pass the shield to Romeo.")
            npc("No, nothing special seems to be happening.")
            player("It must be someone else who is descended from the correct elder then. Ah, well, thank you for your time.")
        label("juliet")
            exec { p, _ -> if (!hasShield(p)) loadLabel(p, "noshield_q") }
            player("I have reason to believe that you are descended from an original elder of Varrock,")
            player("which might mean you have the ability to use the shield to defeat the zombies. Here, hold the shield and see if anything happens.")
            npc("Well, I suppose it's worth a try.")
            line("You pass the shield to Juliet.")
            npc("No, nothing special seems to be happening.")
            player("It must be someone else who is descended from the correct elder then. Ah, well, thank you for your time.")
        label("draul")
            exec { p, _ -> if (!hasShield(p)) loadLabel(p, "noshield_q") }
            player("I have reason to believe that you are descended from an original elder of Varrock,")
            player("which might mean you have the ability to use the shield to defeat the zombies. Here, hold the shield and see if anything happens.")
            npc("Well, I suppose it's worth a try.")
            line("You pass the shield to Draul Leptoc.")
            npc("No, nothing special seems to be happening.")
            player("It must be someone else who is descended from the correct elder then. Ah, well, thank you for your time.")

        label("noshield")
            npc("What shield?")
            goto("noshield_q")
        label("noshield_q")
            player(ChatAnim.HALF_GUILTY, "Actually, no, I don't have it. How embarassing. I'll be back in a bit.")

        // The rest of the palace
        label("queen")
            npc(ChatAnim.ANGRY, "What are all these horrible, icky zombies doing in my nice, clean palace? You're an adventurer: get out there and protect me from them!")
            player("Don't panic, I'm working on how to deal with them.")
        label("treznor")
            npc(ChatAnim.ANGRY, "Get these nasty zombies away from my nice garden!")
            player("Don't panic, I'm working on it.")
            exec { p, n -> fallback(p, n) }
        label("arrav")
            player("Hi Arrav, it's me, ${player?.username ?: "your friend"}.")
            line("Arrav doesn't seem to be responding. He seems to be focused on overseeing the zombie troops.")
            options(
                DialogueOption("arrav_1", "Is Zemouregal not letting you speak?"),
                DialogueOption("arrav_2", "Arrav, snap out of it."),
                DialogueOption("arrav_3", "Talk to me, Arrav!"),
                title = "Choose an option"
            )
        label("arrav_1")
            npc("...")
            player("I guess that's a no.")
        label("arrav_2")
            npc("...")
            player("That didn't work.")
        label("arrav_3")
            npc("...")
            player(ChatAnim.ANGRY, "Don't ignore your mate, Arrav!")
            npc("...")
            player("Well, that normally gets people's attention, but it doesn't seem to be doing a lot here.")

        label("other")
            exec { p, n -> fallback(p, n) }
    }

    private fun hasShield(p: Player) = inInventory(p, SHIELD_OF_ARRAV) || inEquipment(p, SHIELD_OF_ARRAV)
}

/** Dimintheis Fitzharmon, once the adopted descendant named his family. */
class DimintheisDefenderDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { p, _ -> if (!inInventory(p, SHIELD_OF_ARRAV) && !inEquipment(p, SHIELD_OF_ARRAV)) loadLabel(p, "noshield") }
        player("Dimintheis, I need to speak with you about a matter of some urgency. Zombies have invaded the palace and you might be the only one able to stop them.")
        npc("Well, I suppose I could help. I'm getting on a bit now, though; I'm not quite the warrior I used to be.")
        player("I'm hoping the Shield of Arrav may help a little.")
        npc("Ahh, yes, I know of the shield's legend. I don't understand why you need me, though.")
        player("I have reason to believe that you're descended from one of the original elders of Varrock,")
        player("which might mean you have the ability to use the shield to defeat the zombies. Here, hold the shield, see if anything happens.")
        npc("That doesn't sound entirely convincing, but I'll give it a go.")
        line("Dimintheis equips the shield.")
        npc(ChatAnim.HAPPY, "That's impressive.")
        player(ChatAnim.HAPPY, "It's never done anything like that before! I think you might be the one - a descendant of the founder of Varrock.")
        npc("Well, that lighting coming from the shield did seem pretty unusual.")
        player("Quick, let's go to the palace and see what the shield does to zombies.")
        exec { p, _ -> DefenderCutscenes.FinaleCutscene(p).start() }
        label("noshield")
            npc("What shield?")
            player(ChatAnim.HALF_GUILTY, "Actually, no, I don't have it. How embarassing. I'll be back in a bit.")
    }
}
