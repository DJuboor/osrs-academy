package content.quest.rumdeal

import content.data.Quests
import content.quest.rumdeal.RumDeal.Companion.BLINDWEED_IN
import content.quest.rumdeal.RumDeal.Companion.DONNIE_DRANK
import content.quest.rumdeal.RumDeal.Companion.FETCH_SLUGS
import content.quest.rumdeal.RumDeal.Companion.FETCH_SPIDER
import content.quest.rumdeal.RumDeal.Companion.FETCH_WATER
import content.quest.rumdeal.RumDeal.Companion.FIGHT_SPIRIT
import content.quest.rumdeal.RumDeal.Companion.GROW_BLINDWEED
import content.quest.rumdeal.RumDeal.Companion.HAVE_WATER
import content.quest.rumdeal.RumDeal.Companion.ON_ISLAND
import content.quest.rumdeal.RumDeal.Companion.PICKED
import content.quest.rumdeal.RumDeal.Companion.PLANTED
import content.quest.rumdeal.RumDeal.Companion.PRESSURISED
import content.quest.rumdeal.RumDeal.Companion.SERVE_DONNIE
import content.quest.rumdeal.RumDeal.Companion.SHOWN_BLINDWEED
import content.quest.rumdeal.RumDeal.Companion.SPIDER_IN
import content.quest.rumdeal.RumDeal.Companion.SPIRIT_BANISHED
import content.quest.rumdeal.RumDeal.Companion.STARTED
import content.quest.rumdeal.RumDeal.Companion.WATER_IN
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.tools.RandomFunction
import org.rs09.consts.Animations
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Talk-to dialogues of Rum Deal: Pirate Pete, Captain Braindeath, Davey, Captain Donnie, 50% Luke, the brewers, the
 * zombie protesters and swabs. Every line is the OSRS wiki's transcript (Transcript:Rum Deal and the NPC transcripts
 * saved beside it under archive/online/osrs/pages-rumdeal), word for word; [lad/lass] follows the player.
 */

private fun lad(player: Player) = if (player.isMale) "lad" else "lass"
private fun has(player: Player, item: Int) = hasAnItem(player, item).exists()

/** Pirate Pete, on the dock north of Port Phasmatys (2825) and on Braindeath Island (2826). */
class PiratePeteDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val stage = RumDeal.stage(player)
            val quest = player.questRepository.getQuest(Quests.RUM_DEAL) as RumDeal
            loadLabel(player, when {
                stage == 0 && !quest.hasRequirements(player) -> "lacking"
                stage == 0 -> "start"
                stage == STARTED -> if (getAttribute(player, RumDeal.ATTR_ASKED_REWARD, false)) "again_reward" else "again_demon"
                npc.id == NPCs.PIRATE_PETE_2826 -> "standard_island"
                else -> "standard_dock"
            })
        }

        label("lacking")
            player(ChatAnim.HAPPY, "Hello there!")
            npc("Mornin'.")
            player(ChatAnim.ASKING, "Got any quests?")
            npc("I may have a quest, but you don't look like you'd be able to handle the kind of monsters I have problems with.")

        label("start")
            player(ChatAnim.HAPPY, "Hello there!")
            npc("Mornin'.")
            npc(ChatAnim.ASKING, "Hey...you're an adventurer, right?")
            player(ChatAnim.HAPPY, "Yes I am!")
            player(ChatAnim.ASKING, "Got any quests for me?")
            npc(ChatAnim.HAPPY, "Yeah, I do, as a matter of fact!")
            npc("(Ahem.)")
            npc(ChatAnim.SAD, "I am a poor, dispossessed nobleman, forced by circumstance to lurk in the middle of nowhere, soliciting help from passers-by.")
            npc(ChatAnim.SAD, "You see, my fiendish half-brother has seized my estates and forced me into exile.")
            npc(ChatAnim.SAD, "The simple lemon farmers suffer under his tyrannous yoke, and only a brave adventurer can lift his iron boot from the neck of the poor.")
            npc("To reclaim my lands I will need to have my family sword returned to me so that I may present it as proof of my rulership.")
            npc(ChatAnim.ASKING, "Will you help me find my family sword?")
            exec { player, _ ->
                val quest = player.questRepository.getQuest(Quests.RUM_DEAL) as RumDeal
                if (!quest.skillsShort(player)) loadLabel(player, "start_options")
            }
            line("Before starting this quest, be aware that one or more of your skill levels are lower than what is required to fully complete it.")
            goto("start_options")

        label("start_options")
            options(
                DialogueOption("yes", "Yes!", "Yes! Your uncorroborated sob story has touched my heart. When do we set off?", ChatAnim.HAPPY),
                DialogueOption("no", "No.", "No, I don't think I'll help you out this time.")
            )

        label("yes")
            exec { player, _ -> if (RumDeal.stage(player) == 0 && !startQuest(player, Quests.RUM_DEAL)) loadLabel(player, "lacking") }
            npc(ChatAnim.HAPPY, "You'll help! Wonderful!")
            npc(ChatAnim.WORRIED, "But, alas, my half brother has a powerful ally, the mighty demon...")
            npc(ChatAnim.THINKING, "Err...")
            npc(ChatAnim.THINKING, "Err...Barrelor!")
            player(ChatAnim.ASKING, "Barrelor?")
            npc("That's what I said!")
            npc("Barrelor is an awesome opponent, and to reclaim my family sword you will need to defeat him, for he guards it within the deadly Trapped Pit of Barrelor.")
            options(
                DialogueOption("fear_no_demon", "Of course, I fear no demon!"),
                DialogueOption("too_dangerous", "Not a chance, this sounds too dangerous.")
            )

        label("fear_no_demon")
            npc(ChatAnim.HAPPY, "That's the spirit!")
            npc(ChatAnim.SAD, "When I am reinstated in my rightful place, I will not be a very wealthy man, as my half-brother has squandered my family fortune.")
            npc(ChatAnim.SAD, "However, I will gladly give you every bent penny of what is left, and starve in the gutter with my many, many adorable children, if you say you will help me.")
            goto("money")

        label("money")
            options(
                DialogueOption("keep_money", "Nonsense! Keep the money!", "Nonsense! Keep the money! I will dispose of this evil half-brother of yours and leave you what little money is left to feed your family."),
                DialogueOption("used_coins", "Great, I'll take the cash in used coins please.")
            )

        label("keep_money")
            npc(ChatAnim.HAPPY, "Wonderful! Just pick up your diversion and we'll leave!")
            player(ChatAnim.ASKING, "What diversion?")
            exec { player, npc -> RumDealCutscenes.knockOut(player, npc) }

        label("used_coins")
            exec { player, _ -> setAttribute(player, RumDeal.ATTR_ASKED_REWARD, true) }
            npc(ChatAnim.THINKING, "Er...")
            goto("heroic")

        label("too_dangerous")
            exec { player, _ -> setAttribute(player, RumDeal.ATTR_ASKED_REWARD, false) }
            goto("heroic")

        label("no")
            goto("heroic")

        label("heroic")
            npc(ChatAnim.ROLLING_EYES, "Look, I think I'll wait here for someone a little more... you know...")
            npc(ChatAnim.ROLLING_EYES, "...heroic.")

        label("again_demon")
            player(ChatAnim.ASKING, "Had any luck finding someone to slay the demon?")
            npc(ChatAnim.ASKING, "What?")
            npc(ChatAnim.AMAZED, "Oh! Yes! The demon, with the oppression and stuff!")
            npc(ChatAnim.ASKING, "No, not yet. Why?")
            options(
                DialogueOption("offer_help", "Because I came to offer to help."),
                DialogueOption("no_reason", "No reason.", "No reason. I was just in the area and I thought I would ask.")
            )

        label("offer_help")
            npc(ChatAnim.HAPPY, "That's the spirit!")
            npc(ChatAnim.SAD, "When I am reinstated in my rightful place, I will not be a very wealthy man, as my half-brother has squandered my family fortune.")
            npc(ChatAnim.SAD, "However, I will gladly give you every bent penny of what is left, and starve in the gutter with my many adorable children if you say you will help me.")
            goto("money")

        label("no_reason")
            npc(ChatAnim.SUSPICIOUS, "I see...")
            goto("heroic")

        label("again_reward")
            player(ChatAnim.HAPPY, "Hello again!")
            npc("Oh, it's you again.")
            npc(ChatAnim.ASKING, "So, what brings you down here today?")
            options(
                DialogueOption("keep_money", "I've decided to help you for free.", "I've decided to help you for free! I will dispose of this evil half-brother of yours and leave you what little money is left to feed your family."),
                DialogueOption("no_reason", "No reason.", "No reason. I was just in the area and I thought I would ask.")
            )

        label("standard_dock")
            player(ChatAnim.ASKING, "Do I know you?")
            npc("Yes, you owe me some money.")
            npc(ChatAnim.ASKING, "Want a lift to Braindeath Island?")
            player(ChatAnim.ASKING, "Well, possibly, but could I go to Mos Le'Harmless instead?")
            npc("Nope. It's Braindeath island or nothing. Interested?")
            goto("lift")

        label("standard_island")
            player(ChatAnim.ASKING, "Do I know you?")
            npc("Yes, you owe me some money.")
            npc(ChatAnim.ASKING, "Want a lift to Port Phasmatys?")
            goto("lift")

        label("lift")
            options(
                DialogueOption("okay", "Okay!", expression = ChatAnim.HAPPY),
                DialogueOption("not_now", "Not now", "Not now."),
                DialogueOption("headache", "Why do I get a headache every time I see you?"),
                DialogueOption("party_pete", "Are you any relation to Party Pete?")
            )

        label("okay")
            exec { player, _ ->
                if (!RumDeal.mayTravel(player)) { loadLabel(player, "heroic"); return@exec }
                loadLabel(player, "ruse" + RandomFunction.random(1, 6))
            }

        label("ruse1")
            npc("All right. I'll need to use my Magical Teleporting Bottle.")
            player(ChatAnim.ASKING, "Magical Teleporting Bottle?")
            npc("Yes. Just turn around three times, then clap your hands and say the place you want to go.")
            player(ChatAnim.SUSPICIOUS, "This I have to see.")
            player("Oh well, here goes.")
            player("One...")
            goto("smack")

        label("ruse2")
            npc("Would you like a hand with your stuff? You seemed to have dropped something.")
            player(ChatAnim.ASKING, "Where?")
            goto("smack")

        label("ruse3")
            npc("All right. You know that it's going to cost extra to take your friend as well, right?")
            player(ChatAnim.ASKING, "What friend?")
            goto("smack")

        label("ruse4")
            npc("Certainly. By the way, you have a spider in your hair.")
            player(ChatAnim.PANICKED, "Oh no! Get it out, get it out!")
            npc("Sure, turn around and I'll get it for you.")
            player(ChatAnim.HAPPY, "Thanks!")
            goto("smack")

        label("ruse5")
            npc("Well I'll be more than happy to...")
            npc(ChatAnim.AMAZED, "Egad! Did you see that?")
            player(ChatAnim.ASKING, "What? Where?")
            goto("smack")

        label("smack")
            exec { player, npc -> RumDealCutscenes.lift(player, npc) }

        label("not_now")
            player(ChatAnim.HALF_WORRIED, "I'm getting an awful headache talking to you. Any idea why?")
            npc("No idea whatsoever.")

        label("headache")
            npc("Well, it's possibly the weight of all of your expensive items giving you a sore back.")
            npc("As a doctor I can tell you that sometimes a bad back can manifest as a headache.")
            player(ChatAnim.ASKING, "You're a doctor?")
            npc("I'm on a break.")
            npc("Regardless, I can tell you that if you hand me your most expensive items, then the pain will disappear.")
            npc(ChatAnim.HALF_GUILTY, "CoughonceyouturnaroundagainCough!")
            player(ChatAnim.ASKING, "What was that last bit?")
            npc(ChatAnim.HALF_GUILTY, "Nothing...")

        label("party_pete")
            npc(ChatAnim.SAD, "Yes I am, he's my cousin.")
            player(ChatAnim.ASKING, "Well, you don't sound too happy about it. What happened?")
            npc(ChatAnim.SAD, "Well, I arranged with all my friends to have a party at his place.")
            npc(ChatAnim.SAD, "But then I humiliated myself by trying to dance with the knights.")
            npc(ChatAnim.SAD, "All of them collapsed on me in a horrific, jangling pile.")
            npc(ChatAnim.SAD, "I tried to salvage the night by having all the balloons come down...")
            player(ChatAnim.ASKING, "So what happened?")
            npc(ChatAnim.CRYING, "I didn't know that someone had swapped the balloons with cannonballs!")
            npc(ChatAnim.CRYING, "The casualties were horrific...")
            npc(ChatAnim.CRYING, "That was the worst fifth birthday party in the history of the world.")
            player("I'm sure it wasn't that bad.")
            npc(ChatAnim.SAD, "Not according to the Official History of Gielinor!")
            npc(ChatAnim.CRYING, "Every edition... the pictures bring it all back...")
            player(ChatAnim.WORRIED, "Ouch...")
    }
}

/** Pete's excuse on the far side of the crossing, one of four at random. */
class PeteWakeDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.HALF_WORRIED, "Ooooh... my head...")
        npc(ChatAnim.HALF_GUILTY, "Are you ok? You, errr...")
        exec { player, _ -> loadLabel(player, "excuse" + RandomFunction.random(1, 5)) }

        label("excuse1")
            npc(ChatAnim.HALF_GUILTY, "...missed your mouth while drinking from a bottle. Hence the bottle-shaped bruises.")
            goto("lucky")
        label("excuse2")
            npc(ChatAnim.HALF_GUILTY, "...slipped and slid into a brick wall.")
            goto("lucky")
        label("excuse3")
            npc(ChatAnim.HALF_GUILTY, "...managed to fall onto my boot while I was practicing kicking.")
            goto("lucky")
        label("excuse4")
            npc(ChatAnim.HALF_GUILTY, "...hit your head on my oars while I was rowing over.")
            npc(ChatAnim.HALF_GUILTY, "Twice.")
            goto("lucky")
        label("lucky")
            player(ChatAnim.AMAZED, "Wow... I'm lucky I wasn't seriously hurt!")
    }
}

/**
 * Captain Braindeath, in the brewery's first-floor office. [startAt] opens the meeting's second half after the
 * window cutscene, or a use-item line.
 */
class CaptainBraindeathDialogue(private val startAt: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        val ll = lad(player!!)
        exec { player, _ ->
            if (startAt != null) { loadLabel(player, startAt); return@exec }
            val stage = RumDeal.stage(player)
            loadLabel(player, when (stage) {
                ON_ISLAND -> "meeting"
                GROW_BLINDWEED, PLANTED -> "so_seed"
                PICKED -> if (inInventory(player, Items.BLINDWEED_6711)) "have_blindweed" else "lost_blindweed_first"
                SHOWN_BLINDWEED -> "so_blindweed"
                BLINDWEED_IN -> "after_blindweed"
                FETCH_WATER -> "so_water"
                HAVE_WATER -> "so_pour"
                WATER_IN -> "after_water"
                FETCH_SLUGS -> "so_slugs"
                PRESSURISED -> "after_slugs"
                FIGHT_SPIRIT -> "so_spirit"
                SPIRIT_BANISHED -> "after_spirit"
                FETCH_SPIDER -> "so_spider"
                SPIDER_IN -> "after_spider"
                SERVE_DONNIE -> "what_did_he_say"
                DONNIE_DRANK -> "finish"
                else -> if (stage >= RumDeal.COMPLETE) "post" else "stranger"
            })
        }

        label("stranger")
            npc("Arr... 'Tis lookin' bleak...")

        // Meeting Captain Braindeath
        label("meeting")
            npc(ChatAnim.ASKING, "Are ye alright, $ll?")
            player(ChatAnim.HALF_WORRIED, "Ohhhh... My head...")
            player(ChatAnim.HALF_WORRIED, "It feels like someone has smacked me one with a bottle...")
            npc("Arr... Those devils gave ye a nasty knock when ye came to aid us.")
            npc(ChatAnim.HAPPY, "But now yer here we'll run those evil brain-eatin' dogs off the island fer good!")
            player(ChatAnim.ASKING, "What? What is going on here?")
            player(ChatAnim.THINKING, "I can't seem to remember anything beyond chatting to a man at the docks.")
            npc("Arr. Well, $ll, that would be Pete, one of my men.")
            npc("He's been out lookin' fer heroes like yerself to aid us in our peril.")
            player(ChatAnim.SUSPICIOUS, "Okay... I'll buy that. It sounds like something I would do.")
            player(ChatAnim.ASKING, "So where am I, and what is going on?")
            npc(ChatAnim.HAPPY, "Yer on Braindeath Island!")
            npc("Where it lies is a secret, because ye are standin' in the brewery of Cap'n Braindeath, purveyor of the most vitriolic alcoholic beverages in the world!")
            player(ChatAnim.AMAZED, "Wow!")
            npc(ChatAnim.HAPPY, "I am the notorious alchemist Cap'n Braindeath, and this whole operation be my idea!")
            npc("With my crew of sturdy, upright pirate brewers, we sail the seven seas, distributing cheap 'alcohol' to all and sundry.")
            player(ChatAnim.AMAZED, "Oooh!")
            npc(ChatAnim.WORRIED, "These be dark times, though, $ll. See, a week ago we awoke to find ourselves beseiged.")
            npc(ChatAnim.WORRIED, "The lads and I have held them off so far, but 'tis only a matter of time before they sweep through the buildin' and put us all to the sword.")
            player(ChatAnim.ASKING, "Who?")
            npc(ChatAnim.ANGRY, "Them!")
            // a tick on, once this talk has closed: it ends at the label below, and closing took the cutscene's first
            // caption with it, which left the player locked in a cutscene waiting on a caption nobody could continue
            exec { player, _ -> submitWorldPulse(object : core.game.system.task.Pulse(1) { override fun pulse(): Boolean { RumDealCutscenes.window(player); return true } }) }

        label("meeting_after_window")
            player(ChatAnim.ASKING, "Are they...")
            player(ChatAnim.AMAZED, "...protesting?")
            npc(ChatAnim.ANGRY, "Arr, $ll! That they are!")
            npc(ChatAnim.ANGRY, "Day and night they seek to break our will with their chantin', and their singin' and their passive resistance!")
            player(ChatAnim.ASKING, "So, what do you want me to do?")
            npc("Well, me and the lads got our heads together and decided that if we can get their Cap'n drunk enough, perhaps they'll stop protestin'.")
            npc("If that happens, we'll slip out the back and set up shop somewhere else.")
            player(ChatAnim.ASKING, "Well, how can I help?")
            npc("Well, first of all, we need someone to go out the front and grow us some Blindweed.")
            npc("'Tis one of the ingredients of our 'rum'.")
            npc(ChatAnim.ANGRY, "The only problem is that those rottin' fiends have torn up and destroyed all but one of the Blindweed Patches.")
            exec { player, _ ->
                RumDeal.setStage(player, GROW_BLINDWEED)
                if (!has(player, Items.BLINDWEED_SEED_6710)) addItemOrDrop(player, Items.BLINDWEED_SEED_6710)
            }
            npc("Here, $ll. I'll give ye the seed you'll need fer growin' the herb. Help yerself to the gardenin' equipment in the basement.")
            npc(ChatAnim.WORRIED, "I'll warn ye again that those devils are sat right on top of the patch.")
            npc("Try hecklin' 'em from a distance. Those Swabs may talk a good fight, but if ye can put a scare in 'em they'll keep out of yer way!")

        // The three questions every stage offers
        label("why_pirate")
            npc("Arr, $ll, 'tis true.")
            npc("However, 'tis also true that I stumbled across the basic recipe fer my most potent of brews in a terrible alchemical accident.")
            npc("See, 'twas a dark and stormy night, and the wind was howlin' around the trees as I worked late into the night.")
            npc("Steppin' too close to a candle with my flask in my hand, I was suddenly swept up in a terrible, yet potently alcoholic, explosion.")
            player(ChatAnim.ASKING, "And?")
            npc("Well' $ll, it seems the fumes from that first batch of me 'rum' did strange things to me brain.")
            npc("I don't remember the exact words the healers used, but apparently the stuff burned out the tiny, specialised part of me brain that tells me not to talk like a pirate.")
            player(ChatAnim.AMAZED, "That... that... that sounds utterly impossible!")
            npc(ChatAnim.LAUGH, "Arr! That be what I told them!")

        label("what_make")
            npc(ChatAnim.HAPPY, "'Rum', $ll!")
            npc(ChatAnim.HAPPY, "The finest, most potent, most flammable and most debilitatin' 'rum' in the whole of Gielinor!")
            player(ChatAnim.ASKING, "Rum, eh?")
            npc("No, $ll, 'rum'!")
            player(ChatAnim.ASKING, "What's the difference?")
            npc("Well, see, it's like this.")
            npc("If we called the stuff we make 'rum' without makin' the little quote gestures every time, then the Cookin' Guild has promised to do entertaininly painful things to us with whisks.")
            npc("See, technically -")
            npc("And by that I mean technically according to the Disposal of Hazardous Waste Act and the Health and Safety Laws -")
            npc("technically, what we're brewin' here is Artificially Produced Hyper Condensed Sweetened 'Rum' Flavour Distillate.")
            player(ChatAnim.ROLLING_EYES, "Riiiiiiiight...")
            npc("So ye see, $ll, we just call it 'rum' because the real name be a bit of a mouthful.")
            npc(ChatAnim.ASKING, "Want a drop?")
            player(ChatAnim.DISGUSTED, "No thanks... I think I'll skip it for now.")

        // Stages 3-4: grow the blindweed
        label("so_seed")
            player("So...")
            options(
                DialogueOption("what_seed", "What exactly do you want me to do?"),
                DialogueOption("why_pirate", "Why do you talk like a pirate?", "Why do you talk like a pirate? Didn't you tell me you were an alchemist?"),
                DialogueOption("what_make", "So what do you make here anyway?")
            )
        label("what_seed")
            npc("Arr, well I want ye to get outside and grow some Blindweed.")
            npc("Best be careful, $ll, fer them pirates will skin ye alive if they catch ye.")
            exec { player, _ ->
                if (RumDeal.stage(player) != GROW_BLINDWEED || has(player, Items.BLINDWEED_SEED_6710)) loadLabel(player, "end")
            }
            player(ChatAnim.HALF_GUILTY, "And what happens if I lose the seed?")
            npc(ChatAnim.ANGRY, "Then I'll have ye flogged, hung, slapped with a haddock and sent back out there to fight the zombie hordes with little more than harsh language!")
            exec { player, _ -> if (freeSlots(player) > 0) loadLabel(player, "seed_again") }
            npc("Come back and see me when ye ain't loaded down with stuff, and I'll give ye another.")
        label("seed_again")
            exec { player, _ -> addItemOrDrop(player, Items.BLINDWEED_SEED_6710) }
            npc("Arr... Here, $ll. Just take this and get goin'!")

        label("use_seed")
            player(ChatAnim.ASKING, "What exactly do you want me to do with this?")
            npc("Arr, well, I want ye to get outside and grow some Blindweed.")
            npc("Best be careful, lad, fer them pirates will skin ye alive if they catch ye.")

        // Stage 5: the blindweed is picked
        label("have_blindweed")
            player(ChatAnim.HAPPY, "Here! I have your Blindweed!")
            exec { player, _ -> RumDeal.setStage(player, SHOWN_BLINDWEED) }
            npc(ChatAnim.HAPPY, "Splendid, $ll! Go shove it in the Intake Hopper upstairs.")
            npc(ChatAnim.HAPPY, "We'll beat them zombies yet! Arr!")

        label("lost_blindweed_first")
            player(ChatAnim.SAD, "Captain... I grew some blindweed but then I lost it...")
            npc("There there, lad. 'Tis all right.")
            exec { player, _ -> RumDeal.setStage(player, SHOWN_BLINDWEED); addItemOrDrop(player, Items.BLINDWEED_6711) }
            npc("Here, I've been savin' some fer an emergency.")
            npc("Go shove that in the Intake Hopper, and try not ter lose this lot!")

        // Stage 6: into the hopper
        label("so_blindweed")
            player("So...")
            options(
                DialogueOption("what_blindweed", "What exactly do you want me to do?"),
                DialogueOption("why_pirate", "Why do you talk like a pirate?", "Why do you talk like a pirate? Didn't you tell me you were an alchemist?"),
                DialogueOption("what_make", "So what do you make here anyway?")
            )
        label("what_blindweed")
            npc("I want ye to go put yer Blindweed in the intake hopper, and to be sharp about it!")
            exec { player, _ -> if (has(player, Items.BLINDWEED_6711)) loadLabel(player, "end") }
            player(ChatAnim.HALF_GUILTY, "And what happens if I lose the Blindweed between here and the intake hopper?")
            player(ChatAnim.HALF_GUILTY, "Theoretically, of course, as it would be almost impossible for me to simply lose the stuff in the time it will take me.")
            npc(ChatAnim.ANGRY, "Gah!")
            npc(ChatAnim.ANGRY, "Yer nothin' better than a sea-slug wearin', lilly-legged, bandy-livered landlubber!")
            exec { player, _ -> if (freeSlots(player) > 0) loadLabel(player, "blindweed_again") }
            npc("I've got a little put aside fer an emergency. Drop some of that junk yer carryin', and come see me to get it.")
        label("blindweed_again")
            exec { player, _ -> addItemOrDrop(player, Items.BLINDWEED_6711) }
            npc(ChatAnim.ANGRY, "Here, I was savin' a little fer an emergency, so take this and shove it in the hopper before I bung ye in there and turn the handle!")
            player(ChatAnim.AMAZED, "You had some all the time?")
            player(ChatAnim.ANNOYED, "Why was I risking my neck killing pirates to grow some if you had some all along?")
            npc("Less talk, $ll, haven't ye got a hopper to be fillin'?")

        // Stage 7-8: stagnant water
        label("after_blindweed")
            player("Well, that takes care of the Blindweed. What now?")
            npc("Well, now ye've shoved the Blindweed into the mix, what we need is a bucket of stagnant water.")
            player(ChatAnim.ASKING, "Where can I get some of that?")
            npc(ChatAnim.HAPPY, "Ye won't have to go far, $ll, we have a pool of the stuff here!")
            player(ChatAnim.ASKING, "Here in the brewery?")
            npc(ChatAnim.LAUGH, "No, $ll, that would be a strange thing to have in a brewery!")
            npc("It's up the mountain to the north.")
            player(ChatAnim.ASKING, "Up a mountain?")
            npc("Well, 'tis technically a volcano, but ye get the general idea.")
            player(ChatAnim.WORRIED, "And I assume the place is crawling with these zombies?")
            npc("No $ll, there be not a zombie in sight.")
            player(ChatAnim.HAPPY, "Oh, good!")
            npc("All ye have to do is get past the keen-eyed lookout that's been spottin' my men when I send 'em.")
            npc(ChatAnim.WORRIED, "I'll tell ye that it won't be easy!")
            player(ChatAnim.ROLLING_EYES, "When is it ever...")
            exec { player, _ -> RumDeal.setStage(player, FETCH_WATER); if (inInventory(player, Items.BUCKET_1925)) loadLabel(player, "end") }
            exec { player, _ -> addItem(player, Items.BUCKET_1925) } // the transcript: the line plays even when no bucket fits
            npc("Don't ferget yer bucket!")

        label("so_water")
            player("So...")
            options(
                DialogueOption("what_water", "What exactly do you want me to do?"),
                DialogueOption("why_pirate", "Why do you talk like a pirate?", "Why do you talk like a pirate? Didn't you tell me you were an alchemist?"),
                DialogueOption("what_make", "So what do you make here anyway?")
            )
        label("what_water")
            npc("To get off yer lazy behind and head out to the stagnant lake on top of the volcano.")
            npc("Chop chop, lad.")
            exec { player, _ -> if (inInventory(player, Items.BUCKET_1925) || inInventory(player, Items.BUCKET_OF_WATER_6712)) loadLabel(player, "end") else addItem(player, Items.BUCKET_1925) }
            npc("Don't ferget yer bucket!")

        // Stage 9: pour it
        label("so_pour")
            player("So...")
            options(
                DialogueOption("what_pour", "What exactly do you want me to do?"),
                DialogueOption("why_pirate", "Why do you talk like a pirate?", "Why do you talk like a pirate? Didn't you tell me you were an alchemist?"),
                DialogueOption("what_make", "So what do you make here anyway?")
            )
        label("what_pour")
            npc("I want ye to go pour yer bucket into yonder hopper.")
            npc(ChatAnim.ROLLING_EYES, "Take yer time, lad, we're only bein' besieged by zombies.")
            exec { player, _ -> if (has(player, Items.BUCKET_OF_WATER_6712)) loadLabel(player, "end") }
            player(ChatAnim.HALF_GUILTY, "Err... Captain...")
            npc(ChatAnim.ASKING, "Aye, what is it, lad?")
            player(ChatAnim.HALF_GUILTY, "Well, on my way over to the hopper some big boy stole the bucket and ran away...")
            exec { player, _ -> if (freeSlots(player) > 0) loadLabel(player, "water_again") }
            npc("Well, 'tis a good job I saved a little, isn't it? Now get rid of something so I can give it to ye.")
        label("water_again")
            npc(ChatAnim.ANGRY, "Give me strength!")
            npc(ChatAnim.ANGRY, "If ye weren't so good at distractin' the zombies I'd skin ye alive!")
            exec { player, _ -> addItemOrDrop(player, Items.BUCKET_OF_WATER_6712) }
            npc(ChatAnim.ANGRY, "Take this bucket and pour it into the hopper. If ye don't get it right this time I'll have yer guts fer garters!")

        // Stage 10-11: sluglings
        label("after_water")
            player(ChatAnim.ASKING, "So is that everything?")
            npc("No, $ll, next ye'll need to go outside and catch five loads of Sluglings fer the brew.")
            player(ChatAnim.DISGUSTED, "What? Sluglings? That's disgusting!")
            npc("Arr, $ll, that it be.")
            npc(ChatAnim.ROLLING_EYES, "To a weak-stomached, knock-kneed landlubber...")
            player(ChatAnim.ASKING, "Why Sluglings?")
            npc("'Cos, $ll they're one of our super-secret ingredients! Yer not too susceptible to mind control are ye $ll?")
            player(ChatAnim.WORRIED, "Why?")
            npc("Because they have been known te, well, influence people every now and again.")
            npc(ChatAnim.HAPPY, "I'm sure ye've got nothing te worry about!")
            exec { player, _ -> RumDeal.setStage(player, FETCH_SLUGS); if (!isQuestComplete(player, Quests.SEA_SLUG)) loadLabel(player, "slugs_what") }
            player(ChatAnim.WORRIED, "They aren't related to those Seaslugs are they?")
            npc("No $ll, we just call them 'Sluglings' 'cos of a long and convoluted story involvin' a metal pipe and three dead seagulls.")
            npc(ChatAnim.LAUGH, "Aye they're related! Tis a good job they'll starve if they tried te eat yer brains!")
            goto("slugs_what")
        label("slugs_what")
            player(ChatAnim.ASKING, "So what should I do with these Sluglings anyway?")
            npc("Well, Ye shove them in the Pressure Barrel in the attic.")
            npc("And then ye...")
            player(ChatAnim.ASKING, "And then I...")
            npc("Pressurise 'em.")
            player(ChatAnim.AMAZED, "Pressurise them?!")
            npc("Just a little.")
            npc(ChatAnim.ANNOYED, "Look, we don't have all day, get movin'.")
            exec { player, _ -> if (has(player, Items.FISHBOWL_AND_NET_6673)) loadLabel(player, "end") else if (freeSlots(player) > 0) loadLabel(player, "slugs_net") }
            npc("Ye'll be needin' a fishbowl in a big net to help ye catch them slimy little blighters.")
            npc("Pity ye ain't got any free space to carry one.")
        label("slugs_net")
            exec { player, _ -> addItemOrDrop(player, Items.FISHBOWL_AND_NET_6673) }
            npc("Here. Ye'll need this to catch them.")
            player(ChatAnim.ASKING, "What should I do with it?")
            npc("Just dunk it in the water. I'm sure a clever $ll like yerself will have no problem.")
            npc("Oh, and if ye haul up some squiddy-looking things, don't hesitate to shove 'em in the barrel too.")
            npc("They add a special, fishy texture to the drink.")

        label("so_slugs")
            player("So...")
            options(
                DialogueOption("what_slugs", "What exactly do you want me to do?"),
                DialogueOption("why_pirate", "Why do you talk like a pirate?", "Why do you talk like a pirate? Didn't you tell me you were an alchemist?"),
                DialogueOption("what_make", "So what do you make here anyway?")
            )
        label("what_slugs")
            npc("I want ye to go outside and catch five sea creatures from the squid fishin' spot.")
            npc("When ye've grabbed them, jam 'em in the barrel in the attic and pressurise 'em.")
            exec { player, _ -> if (has(player, Items.FISHBOWL_AND_NET_6673)) loadLabel(player, "end") }
            player(ChatAnim.ASKING, "How am I suppost to catch these things?")
            npc("Ye'll be needin' to use a fishbowl in a big net to snare these little devils.")
            player(ChatAnim.ASKING, "And if I don't have one?")
            npc(ChatAnim.ANGRY, "Why, I oughta...")
            exec { player, _ -> if (freeSlots(player) > 0) loadLabel(player, "net_again") }
            npc("Come see me when yer not so laden down. I've got another one fer ye if ye need it.")
        label("net_again")
            exec { player, _ -> addItemOrDrop(player, Items.FISHBOWL_AND_NET_6673) }
            npc(ChatAnim.ANNOYED, "Here! Try not ter lose this one! These things don't grow on trees, ye know.")

        label("use_karamthulhu")
            npc(ChatAnim.DISGUSTED, "Gah! Get that slimy thing away from me!")

        label("use_slugs")
            player(ChatAnim.DRUNK, "The slugs are talking to me... They tell me to do bad things...")
            npc(ChatAnim.ANGRY, "Gimme that!")
            line("The Captain takes the Slugling and stamps on it until it stops squirming, then hands it back.")
            player(ChatAnim.HALF_WORRIED, "Egad... what just happened?")
            npc(ChatAnim.ANGRY, "What happened is ye were messin' about with Sluglings!")
            npc(ChatAnim.ANNOYED, "Don't ye have anything better to do?")

        // Stage 12-13: the evil spirit
        label("after_slugs")
            player(ChatAnim.SAD, "How could I kill my sluggy brethren...?")
            npc(ChatAnim.ANGRY, "Snap out of it, $ll! Yer in slug-shock!")
            player(ChatAnim.HALF_WORRIED, "What? Who?")
            player(ChatAnim.HALF_GUILTY, "Gah! Sorry about that.")
            npc("No problem. Well, now ye have just one more ingredient to grab, and then we can get this 'rum' flowin!")
            player(ChatAnim.ASKING, "Well, how far away will I have to go to grab it?")
            npc("Not far at all, $ll. Ye've just got to get it from the basement!")
            player(ChatAnim.HAPPY, "Great! What is it?")
            npc("Hold yer horses, $ll! While ye was off gallivantin' with yer slimy aquatic playmates, the 'rum' achieved spiritual critical mass.")
            npc("To put it in terms ye'll understand: the brewin' equipment is possessed.")
            player(ChatAnim.AMAZED, "Possessed!")
            npc("Don't ye worry yerself about it! This happens all the time.")
            npc("Well, to tell the truth, my lads are a little quicker off the mark, so it only happens occasionally.")
            npc("Not that I'm criticisin' yer performance, $ll.")
            exec { player, _ ->
                RumDeal.setStage(player, FIGHT_SPIRIT)
                setVarbit(player, RumDeal.VARBIT_CONTROLS, 1, true)
                if (!has(player, Items.WRENCH_6713) && !has(player, Items.HOLY_WRENCH_6714)) addItemOrDrop(player, Items.WRENCH_6713)
            }
            npc("Give the controls a couple of belts with this wrench.")
            npc("One of the lads did a little priestin' on the side before he came here. Get him to bless it and ye'll do fine.")

        label("so_spirit")
            player("So...")
            options(
                DialogueOption("what_spirit", "What exactly do you want me to do?"),
                DialogueOption("why_pirate", "Why do you talk like a pirate?", "Why do you talk like a pirate? Didn't you tell me you were an alchemist?"),
                DialogueOption("what_make", "So what do you make here anyway?")
            )
        label("what_spirit")
            npc("I want yeto go clear the Evil Spirit out of the brewin' controls. Use the wrench I gave ye, but get it blessed first.")
            exec { player, _ ->
                when {
                    has(player, Items.HOLY_WRENCH_6714) -> loadLabel(player, "spirit_blessed")
                    has(player, Items.WRENCH_6713) -> loadLabel(player, "end")
                }
            }
            player(ChatAnim.HALF_GUILTY, "Mumblemumblewhatwrenchmumble...")
            npc(ChatAnim.ASKING, "What were that?")
            player(ChatAnim.HALF_GUILTY, "I said, what if I've lost the wrench?")
            exec { player, _ -> if (freeSlots(player) > 0) loadLabel(player, "wrench_again") }
            npc(ChatAnim.ANGRY, "Arr, ye landlubber!")
            npc("Calm down, remember yer ulcer...")
            npc("Look, I've got another wrench, but ye don't have any free space fer it. Come back when ye do.")
        label("wrench_again")
            npc(ChatAnim.ANGRY, "Arr! I'd get more work out of a minty flavoured brick!")
            exec { player, _ -> addItemOrDrop(player, Items.WRENCH_6713) }
            npc(ChatAnim.ANGRY, "If ye lose this one I'll have ye turned inside out, covered with spiders and turned rightside in so they'll eat ye alive!")
            player(ChatAnim.WORRIED, "Steady on!")
        label("spirit_blessed")
            npc("I see ye've got the wrench good and blessed, so go whack the controls till the Evil Spirit pops out.")

        label("use_holy_wrench")
            npc("I see ye've got the wrench good and blessed, so go whack the hopper 'til the Evil Spirit pops out.")

        // Stage 14-15: the fever spider
        label("after_spirit")
            npc("Well, now that ye've got that spirit out of there ye can dump in the final ingredient.")
            player(ChatAnim.ASKING, "And that is?")
            npc("We need the body of a diseased Fever Spider!")
            player(ChatAnim.DISGUSTED, "Remind me never to drink anything you have ever made. Or touched.")
            npc(ChatAnim.ANNOYED, "When yer quite done flappin' yer lips, go down into the basement and whack spiders until ye find a fever spider body.")
            npc("Shove it in the hopper, and then we're in business.")
            exec { player, _ ->
                RumDeal.setStage(player, FETCH_SPIDER)
                if (RumDeal.wearingSlayerGloves(player)) loadLabel(player, "gloves_on")
            }
            npc("Ye may want to hop back to the mainland and see a Slayer Master.")
            npc("These Fever Spiders carry a nasty disease, and ye'll need a pair of Slayer Gloves on to not catch it!")
        label("gloves_on")
            npc(ChatAnim.HAPPY, "I see yer already wearin' some Slayer Gloves. That'll keep the Fever Spiders from gnawin' yer hands off!")

        label("so_spider")
            player("So...")
            options(
                DialogueOption("what_spider", "What exactly do you want me to do?"),
                DialogueOption("why_pirate", "Why do you talk like a pirate?", "Why do you talk like a pirate? Didn't you tell me you were an alchemist?"),
                DialogueOption("what_make", "So what do you make here anyway?")
            )
        label("what_spider")
            npc("I want ye to go kill a Fever Spider and jam its body in the hopper.")
            npc("Whenever yer ready, $ll.")

        label("use_spider_body")
            npc(ChatAnim.ANNOYED, "What are ye doin', $ll? I want ye to shove that in the hopper, not in me face!")
            npc(ChatAnim.ROLLING_EYES, "Ye just can't get good help these days...")

        // Stage 16-17: brew and serve
        label("after_spider")
            player(ChatAnim.ASKING, "Well, I stuck your spider in the hopper, what now?")
            npc(ChatAnim.HAPPY, "Now ye stand well back and watch the glory of brewin' at its best!")
            exec { player, _ ->
                RumDeal.setStage(player, SERVE_DONNIE)
                setVarbit(player, RumDeal.VARBIT_CONTROLS, 2, true)
                sendMessage(player, "The brewing control starts to rumble.")
            }
            player(ChatAnim.ASKING, "Is that it?")
            npc("Aye $ll! Now get outside and feed that stuff to the pirates.")
            npc("Try givin' it to the Captain, he's in charge. Get him bladdered and the rest will fall!")
            npc("Ye'll need to use that bucket of yours. Most stuff can't stand bein' in contact with our 'rum' fer too long.")
            npc("Took us a lot of dissolvin' to work that one out.")

        label("what_did_he_say")
            npc(ChatAnim.ASKING, "So, what did he say?")
            player(ChatAnim.ASKING, "Who?")
            npc(ChatAnim.ANNOYED, "The Cap'n!")
            player(ChatAnim.HALF_GUILTY, "Oh! I haven't spoken to him yet!")
            npc(ChatAnim.ANNOYED, "Well, get a move on!")
            exec { player, _ -> if (has(player, Items.UNSANITARY_SWILL_6719)) loadLabel(player, "end") }
            npc(ChatAnim.ANNOYED, "And don't ferget the 'rum'!")

        // Stage 18: Rabid Jack
        label("finish")
            npc(ChatAnim.ASKING, "So, what did he say?")
            player("Not much that was coherent.")
            player(ChatAnim.ASKING, "Who is Rabid Jack?")
            npc(ChatAnim.AMAZED, "Rabid Jack!")
            npc(ChatAnim.AMAZED, "THE Rabid Jack!")
            npc(ChatAnim.WORRIED, "Egad...I haven't heard that name...")
            npc(ChatAnim.HALF_GUILTY, "...before.")
            player(ChatAnim.ASKING, "So, who is he?")
            npc(ChatAnim.HALF_GUILTY, "Dunno $ll.")
            npc(ChatAnim.HALF_GUILTY, "Almost as if I aren't changing subjects, well done!")
            npc(ChatAnim.HAPPY, "With those rottin' dogs legless they'll never keep fighting us now, so we've decided to stay here and keep the 'rum' flowin!")
            npc(ChatAnim.HAPPY, "Thanks, $ll. We'd never have managed without ye!")
            exec { player, _ -> if (RumDeal.stage(player) == DONNIE_DRANK) finishQuest(player, Quests.RUM_DEAL) }

        label("post")
            npc(ChatAnim.HAPPY, "Fancy some 'rum', $ll? It's still fresh. Well, fresh-ish...")
            player(ChatAnim.DISGUSTED, "No... I think I'll pass.")

        label("end")
    }
}

/** Davey, the ex-priest in the bunkhouse west of the captain: he blesses the wrench, and keeps a spare. */
class DaveyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = RumDeal.stage(player)
            loadLabel(player, when {
                stage >= RumDeal.COMPLETE -> if (has(player, Items.HOLY_WRENCH_6714)) "post" else "replace"
                stage > FIGHT_SPIRIT -> if (has(player, Items.HOLY_WRENCH_6714)) "priest" else "replace"
                stage == FIGHT_SPIRIT -> "priest"
                else -> "convictions"
            })
        }

        label("convictions")
            player(ChatAnim.HAPPY, "Hello!")
            npc("'Ello guv.")
            player(ChatAnim.ASKING, "Why are you not helping out the others?")
            npc("Well you see, guv, I've got these unshakable religious convictions.")
            player(ChatAnim.ASKING, "And those are?")
            npc("Well, it's like this, see. I used to do a bit of the old priestin' on the side.")
            npc("You know, collectin' for repairs to the church roof, passing the collection plate, jumble sales, nicking the lead off the temple roof so they needed repairing again.")
            npc("Real holy stuff, you know.")
            player(ChatAnim.SUSPICIOUS, "That doesn't sound all that holy to me.")
            npc("Well, that's because you're not a man of the cloth are you?")
            npc("You are, in fact, what we refer to in layman's terms as a punter.")
            npc("But anyway, all that priestin' left me with an unshakable faith in three things.")
            npc("The power of good over evil.")
            npc("The true glory of the human spirit.")
            npc(ChatAnim.WORRIED, "And that I ain't goin out there with those things runnin' around.")

        label("priest")
            player(ChatAnim.ASKING, "You used to be a priest, right?")
            npc(ChatAnim.HALF_GUILTY, "I didn't nick anything, guv. I've got twenty people who'll swear blind I was...")
            player(ChatAnim.ASKING, "What?")
            player("Never mind. I need some help with the spirit in the brewing equipment.")
            exec { player, _ ->
                when {
                    has(player, Items.HOLY_WRENCH_6714) -> loadLabel(player, "already")
                    !inInventory(player, Items.WRENCH_6713) -> loadLabel(player, "no_wrench")
                }
            }
            npc("Trust me, guv, lots of people need help after coming into contact with the spirits we produce here.")
            player(ChatAnim.ASKING, "Can you bless this wrench for me?")
            exec { player, _ -> if (player.skills.prayerPoints < 47) loadLabel(player, "nope") }
            npc("I might well do. Remember, only the first one's free.")
            npc("Dominoes Ad Nauseum, Romanes Eunt Domus.")
            npc("Sorted.")
            player(ChatAnim.ASKING, "Is that it?")
            npc("Oh, you want the full package deal.")
            npc("All right. Brace yourself.")
            exec { player, npc ->
                if (!removeItem(player, Items.WRENCH_6713)) { loadLabel(player, "end"); return@exec }
                addItemOrDrop(player, Items.HOLY_WRENCH_6714)
                animate(npc, Animations.HUMAN_CHEER_862)
                visualize(player, RumDealListeners.WRENCH_FLOURISH, RumDealListeners.DEAL_SPOTANIM)
                sendChat(player, "Groovy.")
            }
            player(ChatAnim.HAPPY, "Thanks!")
            npc("No problem, guv. Good luck with your little problem.")
            npc("You might find that little wrench worth hanging on to after you're done with the Spirit.")
            player(ChatAnim.SUSPICIOUS, "Really? I mean, it's holy and everything, but I don't think it looks all that useful.")
            npc("Well, it may not look much, but you'll find that you might need a few less prayer potions if you have it in your pack, if you know what I mean.")
            player(ChatAnim.THINKING, "Well, no.  I don't know what you mean, but I'm sure I'll find out!")

        label("no_wrench")
            npc("Well, I'll bless something for you if you need it, but just don't spread it around that I'm giving out freebies.")

        label("nope")
            npc("Nope.")
            player(ChatAnim.ASKING, "Nope?")
            npc("Nope. You don't strike me as being... devout, you know?")
            player(ChatAnim.ASKING, "Come again?")
            npc("Your holy aura, it's a little shoddy, if you catch my drift.")
            player(ChatAnim.ASKING, "What?")
            npc("You need a Prayer level of 47.")
            player(ChatAnim.AMAZED, "Oh!")
            player(ChatAnim.ANNOYED, "Well why didn't you just say so?")
            npc(ChatAnim.HALF_GUILTY, "I might have had a bit of an overestimation problem guv. I'm sure it won't happen again.")

        label("already")
            npc("You mean more help? I've already blessed one wrench for you, that should be enough.")

        label("post")
            npc(ChatAnim.HAPPY, "Ello again guv. How's things?")
            player(ChatAnim.HAPPY, "Good! Everything seems to have worked out ok.")
            npc(ChatAnim.HALF_GUILTY, "I'm sure it'll stay that way so long as you don't know it's missing.")
            player(ChatAnim.ASKING, "What?")
            npc("Nothin' guv, you just have a nice day.")

        label("replace")
            npc("Ello again guv. I take it you're here about the wrench?")
            player(ChatAnim.SAD, "What? The Holy Wrench? But I lost it somewhere...")
            npc(ChatAnim.HALF_GUILTY, "Well guv, maybe that's what I want you to think.")
            exec { player, _ -> if (freeSlots(player) > 0) loadLabel(player, "replace_give") }
            npc("As soon as you've got somewhere to put it I'll hand it over. I'll keep it nice and holy until then.")
        label("replace_give")
            exec { player, _ -> addItemOrDrop(player, Items.HOLY_WRENCH_6714) }
            npc("There you go. I've kept it nice and holy for you.")
            player(ChatAnim.SUSPICIOUS, "Thanks...")

        label("end")
    }
}

/** Captain Donnie, the zombie pirates' captain on the south lawn. */
class CaptainDonnieDialogue : DialogueLabeller() {
    override fun addConversation() {
        val ll = lad(player!!)
        exec { player, _ ->
            val stage = RumDeal.stage(player)
            val swill = inInventory(player, Items.UNSANITARY_SWILL_6719)
            loadLabel(player, when {
                stage == SERVE_DONNIE && swill -> "serve"
                stage > SERVE_DONNIE && swill -> "smell"
                stage >= RumDeal.COMPLETE -> "post"
                else -> "wantin"
            })
        }

        label("wantin")
            npc(ChatAnim.ANGRY, "Arr! What be ye wantin?")
            player(ChatAnim.HALF_GUILTY, "I, err, came to...")
            options(
                DialogueOption("leave", "Tell you to leave.", "I have come to tell you to leave."),
                DialogueOption("want", "Ask what you wanted.", "I've come to ask you what you want."),
                DialogueOption("join", "Join your crew.", "I've come to join your crew!")
            )

        label("leave")
            npc(ChatAnim.ASKING, "Ye have?")
            player("Yes.")
            npc(ChatAnim.LAUGH, "Hahahahahahahahahahahahaha!")
            npc(ChatAnim.LOUDLY_LAUGHING, "Bwahahahahahahahahahahahaha!")
            npc(ChatAnim.LOUDLY_LAUGHING, "Wheeze...wheeze...")
            npc(ChatAnim.LAUGH, "Gadzooks $ll, that be the funniest thing I've heard all day! Say it again!")
            player(ChatAnim.ANNOYED, "I have come to tell you to leave.")
            npc(ChatAnim.LOUDLY_LAUGHING, "Stop $ll! I'll shatter me ribs!")

        label("want")
            npc(ChatAnim.ANGRY, "Whadda we want? 'Rum'! When do we want it? Now!")
            player(ChatAnim.ASKING, "So...if I were to give you 'rum' you would leave?")
            npc("Not really $ll. If ye were to give us 'rum' we'd kill ye quickly, as opposed to over a few weeks.")
            player(ChatAnim.WORRIED, "Oh...")

        label("join")
            player("Err, I mean...")
            player(ChatAnim.ANGRY, "Arr! Shiver me mainbraces and make them landlubbers walk the scurvy plank, Cap'n! I've come to join yer cut- throat, bilge swillin' crew! Also, arr!")
            npc(ChatAnim.ROLLING_EYES, "Are ye quite done, $ll?")
            player("Yes, for the time being anyway.")
            npc("Well, ye'll be glad to know that after that little performance I'd be glad to have ye on me crew!")
            player(ChatAnim.HAPPY, "Huzzah!")
            npc("Course, I'll have te kill ye first.")
            player(ChatAnim.WORRIED, "Oh...")
            npc("Don't ye worry, $ll. After we take the island I'll have the boss haul yer body to the temple and...")
            npc(ChatAnim.HALF_GUILTY, "Err, never mind.")
            player(ChatAnim.ASKING, "Never mind what?")
            npc(ChatAnim.HALF_GUILTY, "Ferget I said anything.")

        label("serve")
            npc(ChatAnim.AMAZED, "Be that the finest, most abrasive 'rum' I've ever smelled?")
            player(ChatAnim.HAPPY, "Yes! That it be!")
            npc(ChatAnim.ANGRY, "Hand it over or I'll run ye through!")
            exec { player, npc ->
                if (!removeItem(player, Items.UNSANITARY_SWILL_6719)) { loadLabel(player, "end"); return@exec }
                addItemOrDrop(player, Items.BUCKET_1925)
                animate(npc, RumDealListeners.DRINK_RUM)
                RumDeal.setStage(player, DONNIE_DRANK)
            }
            line("The Captain drinks the 'rum' as quickly as possible.")
            npc(ChatAnim.DRUNK, "Arr.")
            npc(ChatAnim.DRUNK, "Ye be a good $ll, fer a filthy livin' landlubber.")
            player(ChatAnim.ASKING, "So... I take it your boss will be pleased?")
            npc(ChatAnim.DRUNK, "Arr, that he will. I'll tell...")
            npc(ChatAnim.SUSPICIOUS, "Wait a minute...")
            npc(ChatAnim.ANGRY, "Arr, ye tricky dog!")
            npc(ChatAnim.ANGRY, "Ye tried to trick old Donnie!")
            player(ChatAnim.HALF_GUILTY, "Oh well, I guess I'll have to try again.")
            npc(ChatAnim.DRUNK, "Arr, $ll, you tried to trick me, but i was too clever for ye!")
            npc(ChatAnim.DRUNK, "Besides, Rabid Jack would have my hide if I told ye it were him that sent me!")
            player(ChatAnim.HAPPY, "I'm sure he would. Good job you caught me out, eh!")
            npc(ChatAnim.DRUNK, "Aye! Now get ye gone, and don't return without more 'rum'!")

        label("smell")
            npc(ChatAnim.ANGRY, "Hey you! I can smell the 'rum' on ye!")
            npc(ChatAnim.ANGRY, "If it isn't in my belly by the time I cout ter three, I'll have ye flogged!")
            exec { player, npc ->
                if (!removeItem(player, Items.UNSANITARY_SWILL_6719)) { loadLabel(player, "end"); return@exec }
                addItemOrDrop(player, Items.BUCKET_1925)
                animate(npc, RumDealListeners.DRINK_RUM)
            }
            line("Donnie drinks the 'rum' like it is water.")
            npc(ChatAnim.DRUNK, "Arrr...that hits the spot...")

        label("post")
            npc(ChatAnim.ANGRY, "Hey! You!")
            player(ChatAnim.ASKING, "Who? Me?")
            npc(ChatAnim.ANGRY, "Aye! Ye!")
            npc(ChatAnim.ASKING, "Got any more rum?")
            player(ChatAnim.ASKING, "What happens if I don't?")
            npc(ChatAnim.ANGRY, "Then I'll clap ye in Runes!")
            player(ChatAnim.ASKING, "Don't you mean clap me in irons?")
            npc("No lad, not irons, Runes!")
            npc("We upgraded last week.")
            player(ChatAnim.HALF_GUILTY, "Ok, well it's a good job that I have some over here isn't it?")
            npc(ChatAnim.DRUNK, "Arr, yer a good lad...")

        label("end")
    }
}

/** 50% Luke, the lookout at the gate to the volcano. */
class FiftyPercentLukeDialogue(private val startAt: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        val ll = lad(player!!)
        exec { player, _ -> if (startAt != null) loadLabel(player, startAt) }
        player(ChatAnim.ASKING, "Are you all right?")
        npc(ChatAnim.ASKING, "Who goes there?")
        npc(ChatAnim.ANGRY, "Arr! A landlubber!")
        npc(ChatAnim.ANGRY, "Begone afore I take my cutlass to ye! I've been charged with guardin' this gate and no noodle-armed landlubbers will make it past me alive!")
        player("That's not a cutlass.")
        player(ChatAnim.SUSPICIOUS, "I think it's a twig.")
        npc(ChatAnim.ANGRY, "Ye cheeky begger! I was wavin' my finger at ye!")
        player("All right...")
        npc(ChatAnim.SAD, "Arrr... just 'cos me body happens to be 50% wood does not mean I'm heartless.")
        npc("I got a bag of 'em here. Wanna see?")
        player(ChatAnim.DISGUSTED, "I think I'll pass.")
        options(
            DialogueOption("happened", "What happened to you?"),
            DialogueOption("flammable", "How flammable are you?", "So how flammable are you?"),
            DialogueOption("going_on", "So what is going on here anyway?")
        )

        label("happened")
            exec { player, _ -> if (inEquipment(player, Items.RING_OF_CHAROSA_6465)) loadLabel(player, "tale") }
            npc(ChatAnim.SAD, "That be a tale so heart-wrenchin' that it has so far wrenched the hearts from over a dozen sturdier men than thee!")
            npc(ChatAnim.SAD, "A tale of such woe that none but the stoniest hearts can hear it without sheddin' a single, poignant tear...")
            npc(ChatAnim.ANGRY, "And I'll never tell ye, not even if ye wore an item, such as a ring, with powers of mind control!")
            player(ChatAnim.ASKING, "What if I said please?")
            npc(ChatAnim.THINKING, "Hmmmm...well alright...")
            npc(ChatAnim.ANGRY, "Wait, no!")
            npc(ChatAnim.ANGRY, "Get goin' landlubber before I take my splintery foot to yer behind!")

        label("tale")
            npc("Well ye seem like a $ll that can handle such a tale...so I'll tell ye...")
            npc("Well, it all starts with this albatross...")
            npc(ChatAnim.HALF_GUILTY, "Wait, never mind, I'll skip forward a bit.")
            player(ChatAnim.ASKING, "Are you sure?")
            npc(ChatAnim.WORRIED, "I have to $ll, Cap'n Donnie will flay what little is left of me if I told ye.")
            npc("But anyway, I got recruited to the zombie pirates along with the rest of the crew in an unspecified incident involvin this albatross.")
            npc("We was sailin' along happily, and I was partakin' of a little 'rum' in the crows nest.")
            npc("Well, we hit either a really rough wave or some rocks.")
            npc(ChatAnim.LAUGH, "Twas kind of hard for me to tell which, as I was well out of it by then!")
            npc("Regardless I toppled from the crows nest into the water.")
            player(ChatAnim.ASKING, "Is that how you got so badly injured?")
            npc("No $ll!")
            npc("What happened next was that I discovered a new, previously uncharted reef of hard, spiky coral.")
            npc("I made a mental note of its location, and to this day it is still marked on our fleet's charts as Lukes Reef.")
            npc("I managed to grab a hold of our ship, the Inebriated, as it passed overhead.")
            npc(ChatAnim.SAD, "And then I discovered another, taller, spikier reef of even sharper and more painful coral.")
            npc(ChatAnim.SAD, "To this day it is still marked on our fleet's charts as The Other 50% Reef.")
            player(ChatAnim.WORRIED, "Owwwwwwwww...")
            npc(ChatAnim.SAD, "It gets worse...")
            npc(ChatAnim.SAD, "When they hauled what was left of me on deck, they dropped me onto the floor while they decided what to do with me.")
            npc(ChatAnim.SAD, "Bear in mind this would be on a ghost ship, the planks of which sweat a thick mixture of stagnant water...and pure salt crystals.")
            player(ChatAnim.AMAZED, "Oh...my...god...")
            npc("But on the good side, all my thrashin' and pained squealin' settled the matter in the Captain's mind, and he had the shipwright carve me half a body out of his Witchwood Planks.")
            player(ChatAnim.ASKING, "Witchwood? What's that?")
            npc("Tis a special, magical wood from a now extinct tree.")
            npc("Once they nailed it all in place the stuff moves like it is part of me body.")
            npc(ChatAnim.HAPPY, "The stuff will also grow back if it breaks, which is dead handy!")
            player(ChatAnim.AMAZED, "Wow, that stuff must be very valuable!")
            npc(ChatAnim.HAPPY, "Arr! That it be!")
            npc("So, that be the tale of how I managed to lose precisely 50% of my body.")
            player(ChatAnim.SAD, "There there.")

        label("flammable")
            npc(ChatAnim.ANGRY, "What kind of a question is that?")
            exec { player, _ -> if (inInventory(player, Items.TINDERBOX_590)) loadLabel(player, "burn") }
            player(ChatAnim.HALF_GUILTY, "A rather rude, personal one?")
            npc(ChatAnim.ANGRY, "Ye've got that right!")

        label("burn")
            player(ChatAnim.EVIL_LAUGH, "I'll soon have you out of the way! Burn!")
            exec { player, _ -> animate(player, Animations.HUMAN_LIGHT_FIRE_WITH_TINDERBOX_733) }
            npc(ChatAnim.FURIOUS, "Don't make me angry! Ye'll not like me when I'm angry!")
            exec { player, npc -> RumDealCutscenes.comboLesson(player, npc) }

        label("lesson")
            npc(ChatAnim.ANGRY, "Let that be a lesson to ye!")
            player(ChatAnim.CRYING, "My world is an ocean of paaaain!")

        label("going_on")
            npc(ChatAnim.SUSPICIOUS, "Ye expect me to talk?")
            player(ChatAnim.EVIL_LAUGH, "No Mr. Luke, I expect you to die!")
            npc(ChatAnim.LAUGH, "Hah! I'm one step ahead of ye!")
            player(ChatAnim.ROLLING_EYES, "Egad, outsmarted by the man with the wooden brain.")
            player(ChatAnim.ASKING, "But seriously, what is going on here?")
            npc("I can't tell ye $ll.")
            npc(ChatAnim.WORRIED, "The Cap'n would have me whittled down to toothpicks if I did.")
            player(ChatAnim.ASKING, "Well if you can't tell me, perhaps you could show me through the medium of Interpretive Dance?")
            npc(ChatAnim.ANNOYED, "No. Just...no.")
            player(ChatAnim.ASKING, "Mime?")
            npc(ChatAnim.ANGRY, "Look, $ll I'm not tellin' ye a thing! So clear out while ye still can!")

        // The gate he guards, from the brewery side before the captain sends you for water
        label("too_early")
            npc(ChatAnim.ANGRY, "Arr! Tryin' ter get away eh? Well ye'll never sneak past me, I'm the best lookout this crew has ever seen!")
            player(ChatAnim.HALF_GUILTY, "Err...look...an astonishing...thing. There. Behind you.")
            npc(ChatAnim.LAUGH, "Ye'll have te do better than that, landlubber!")

        // ...and from the volcano side
        label("north_side")
            npc(ChatAnim.ANGRY, "Hey! What are you doing out there?")
            player(ChatAnim.HALF_GUILTY, "Nothing.")
            npc(ChatAnim.ANGRY, "Well Cap'n Donnie said no livin' landlubbers were allowed out of the compound.")
            npc(ChatAnim.ANGRY, "So get yerself back in here, or yer for it!")
            exec { player, _ -> RumDealListeners.passLukesGate(player) }
    }
}

/** The eight brewers on the brewery floor, one line each (Brewer 1 to 8 of the transcript, by id). */
class BrewerDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.ASKING, "So... how are you holding up?")
        exec { player, npc -> loadLabel(player, "brewer" + (npc.id - NPCs.BREWER_2851 + 1)) }
        label("brewer1")
            npc("Very well.")
            player(ChatAnim.SUSPICIOUS, "You sure?")
            npc(ChatAnim.SAD, "Oh Guthix, who am I kidding?")
            npc(ChatAnim.PANICKED, "We're all gonna die!")
        label("brewer2")
            npc(ChatAnim.SUSPICIOUS, "Who are you?")
            npc(ChatAnim.SCARED, "You're one of THEM, aren't you!")
            player(ChatAnim.HALF_WORRIED, "O...kay...walking away now, smiling and not making eye contact.")
        label("brewer3")
            npc(ChatAnim.PANICKED, "Game over, man! Game over!")
            player(ChatAnim.HALF_WORRIED, "Errr...keep up the good work.")
        label("brewer4")
            npc(ChatAnim.SUSPICIOUS, "How do I know you're not one of them?")
            player(ChatAnim.THINKING, "Well, I don't know... the way I'm breathing could give it away.")
            npc(ChatAnim.PANICKED, "That means nothing! NOTHING!")
        label("brewer5")
            npc(ChatAnim.ANNOYED, "Don't talk to me! If I play this right, I can sell you lot out and make it to the mainland!")
        label("brewer6")
            npc(ChatAnim.DRUNK, "No school today mother, my brain hurts real baaaad...")
            player(ChatAnim.ASKING, "What?")
            npc(ChatAnim.DRUNK, "I no sleep in many, many, many days.")
        label("brewer7")
            npc(ChatAnim.SCARED, "Don't sneak up on me like that!")
            npc(ChatAnim.ANGRY, "Don't you know there's a war on?")
            player(ChatAnim.SUSPICIOUS, "I didnt think this counted as a war.")
            npc(ChatAnim.ANGRY, "That's because you're a landlubber!")
            npc(ChatAnim.ANGRY, "I bet ye've never had to beat a dozen zombies to death with a blunt toothpick!")
            player(ChatAnim.ASKING, "That's right. Have you?")
            npc(ChatAnim.HALF_GUILTY, "No, I've spent most of my time in the toilet to be honest.")
        label("brewer8")
            npc("Very well, considering.")
            player(ChatAnim.ASKING, "Considering what?")
            npc(ChatAnim.SAD, "That I've been crawling into the corner to cry whenever nobody is looking.")
            player(ChatAnim.AMAZED, "Wow... I always thought pirates were tough...")
    }
}

/** The zombie protesters outside the brewery's front door. */
class ZombieProtesterDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.HALF_GUILTY, "Excuse me, but...")
        npc(ChatAnim.ANGRY, "Arr!")
        player(ChatAnim.HALF_GUILTY, "Is there any way you could...")
        npc(ChatAnim.ANGRY, "ARRR!")
        player(ChatAnim.HALF_GUILTY, "Is there anyone else I could...")
        npc(ChatAnim.FURIOUS, "Arrrrrrrrrr!!!")
        player(ChatAnim.ROLLING_EYES, "Fiiine...")
    }
}

/**
 * Intimidating a zombie swab: his taunt, the kitten (interface 294, "rum deal bob yarn"), the end of your insult, and
 * he keeps out of your way for good (one varbit per swab).
 */
class ZombieSwabIntimidateDialogue : DialogueLabeller() {
    companion object {
        val TAUNTS = arrayOf(
            arrayOf("Hey yerself, landlubber!"),
            arrayOf("Arr! Prepare to die!"),
            arrayOf("Hahahaha!", "Yer goin ter die!"),
            arrayOf("Yer brave, but stupid!"),
            arrayOf("Who? Me?"),
            arrayOf("Yer a deadman, sez I!")
        )
        val INSULTS = arrayOf(
            "...so that you will know exactly what time it is due to the horrible pain in your earlobes!",
            "...meaning you'll need a dozen Ogres and a team of highly skilled surgeons to remove them!",
            "...so that all you will be able to hear from then on will be the rustling of the ants walking through them!",
            "...and then I'll use a wrench to remove the handles, so you'll see it every time you cough!",
            "...and I'll grind up what's left, mix it with lemon juice and throw the whole lot into the ocean!",
            "...leading to the eventual, violent explosion of those organs!"
        )
        const val KITTEN = 294
        fun index(npcId: Int) = (npcId - NPCs.ZOMBIE_SWAB_2843).coerceIn(0, 5)
    }

    override fun addConversation() {
        player(ChatAnim.ANGRY, "Hey you!")
        exec { player, npc -> loadLabel(player, "taunt" + index(npc.id)) }
        for (i in 0..5) {
            label("taunt$i")
                for (line in TAUNTS[i]) npc(ChatAnim.ANGRY, line)
                goto("kitten$i")
        }
        for (i in 0..5) {
            label("kitten$i")
                exec { player, _ -> openInterface(player, KITTEN) }
                line("We interrupt this insult to bring you this soothing picture of a kitten. Normal service will be resumed shortly. Thank you for your patience.")
                exec { player, _ -> closeInterface(player) }
                player(ChatAnim.FURIOUS, INSULTS[i])
                npc(ChatAnim.SCARED, "That be the most intimidatin' thing I've ever heard! I'm not messin' with you!")
                exec { player, npc -> RumDealNPCs.intimidated(player, npc) }
        }
    }
}
