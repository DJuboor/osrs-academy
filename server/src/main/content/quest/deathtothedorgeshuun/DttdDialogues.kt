package content.quest.deathtothedorgeshuun

import content.data.Quests
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.HAM
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.HAM_SET
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.MET_ZANIK
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.MILL
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.REVIVED
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.TEARS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.TOUR
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_CITIZENS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_DUKE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_GOBLINS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_HAM_CIVILIANS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_JOHANHUS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_PRIEST
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_SHOP
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_SUN
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.ZANIK_BODY
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player

/*
 * The talk of Death to the Dorgeshuun, word for word from the OSRS wiki's transcript of the quest. `[player name]` is
 * the player's name, given to each conversation when it opens. Where the transcript ends a conversation in the person's
 * own menu ("quest=no" options), the conversation hands over to that person's usual dialogue.
 */

/** Zanik's chat head, shared by every Zanik the quest shows. */
const val Z = 4337
const val GUARD_TALK = 4301

private fun DialogueLabeller.handOver() {
    exec { player, npc -> runTask(player, 1) { player.dialogueInterpreter.open(npc.id, npc) } }
}

/** Talking to Zanik herself: in the cellar, or following. */
class ZanikDialogue(val n: String) : DialogueLabeller() {
    /** A label to open at instead of the one the stage picks (things Zanik notices as you walk). */
    var forced: String? = null

    override fun addConversation() {
        exec { player, _ -> loadLabel(player, forced ?: DttdZanik.zanikLabel(player)) }

        // stage 3, straight after the robes, and on coming up into the castle kitchen
        label("kitchen")
            npc(ChatAnim.OLD_NORMAL, Z, "Where are we? I thought that ladder led to the surface.")
            player("We are on the surface! We're in Lumbridge Castle!")
            npc(ChatAnim.OLD_HAPPY, Z, "It's so enclosed, it could almost be underground. Let's go outside, $n! I want to see the sun!")
            goto("given_menu")
        label("given")
            npc(ChatAnim.OLD_HAPPY, Z, "What are we waiting for? Let's go!")
            goto("given_menu")
        label("given_menu")
            options(
                DialogueOption("something_else", "I need to do something else for a bit."),
                DialogueOption("disguise_later", "Aren't you going to put on your disguise?"),
                DialogueOption("mark_later_q", "Will you tell me about the mark on your forehead?"),
                DialogueOption("follow_me", "Follow me!")
            )
        label("disguise_later")
            npc(ChatAnim.OLD_HAPPY, Z, "There's no need for that yet. Why don't you show me around Lumbridge first? I'm so excited about visiting the surface!")
        label("mark_later_q")
            npc(ChatAnim.OLD_DISTRESSED, Z, "I, er...")
            npc(ChatAnim.OLD_NORMAL, Z, "I will tell you, $n, but not just yet. Finish showing me around Lumbridge and then I'll tell you.")
        label("follow_me")
            npc(ChatAnim.OLD_HAPPY, Z, "Okay!")
            exec { player, _ -> DttdZanik.setWaiting(player, false) }
        label("tour_menu_done")
            goto("tour_menu")

        // after her story, and when the store room guards catch you
        label("story_end")
            npc(ChatAnim.OLD_NORMAL, Z, "Ever since then I've wondered what the sign meant. But perhaps you will help me to find out, $n!")
            npc(ChatAnim.OLD_HAPPY, Z, "I've seen enough of Lumbridge now. Let's get to the HAM lair and see if they're up to anything!")
            exec { player, _ -> DeathToTheDorgeshuun.setStage(player, HAM); DttdZanik.summonForStage(player) }
        label("caught")
            npc(ChatAnim.OLD_DISTRESSED, Z, "$n! Wake up!")
            exec { player, _ -> loadLabel(player, "caught" + (1..5).random()) }
        label("caught1")
            player(ChatAnim.SLEEPING, "Bwuh?")
            goto("let_out")
        label("caught2")
            player(ChatAnim.SAD, "Ow...")
            goto("let_out")
        label("caught3")
            player(ChatAnim.ASKING, "What happened?")
            goto("let_out")
        label("caught4")
            player(ChatAnim.SAD, "Uuuurgh...")
            goto("let_out")
        label("caught5")
            player(ChatAnim.ASKING, "Where am I?")
            goto("let_out")
        label("let_out")
            npc(ChatAnim.OLD_NORMAL, Z, "The guards caught you but I managed to slip away. Here, I'll let you out!")
            npc(ChatAnim.OLD_HAPPY, Z, "Let's go!")

        // what Zanik notices as you walk
        label("edge")
            npc(ChatAnim.OLD_NORMAL, Z, "We're getting a bit far away from Lumbridge, $n. I'd like to see the rest of the world someday but not right now. Let's stick to Lumbridge for now.")
            options(DialogueOption("end", "Okay."), DialogueOption("going_anyway", "I'm going anyway."))
        label("going_anyway")
            npc(ChatAnim.OLD_NORMAL, Z, "All right. I'll wait for you back in Lumbridge castle cellar.")
            exec { player, _ -> DttdZanik.dismiss(player) }
        label("hideout_tour")
            npc(ChatAnim.OLD_DISTRESSED, Z, "We can't go into the HAM lair yet! I'm not wearing my disguise!")
            npc(ChatAnim.OLD_NORMAL, Z, "You said you'd show me around Lumbridge before we went down there, $n.")
            options(DialogueOption("end", "Okay."), DialogueOption("down_anyway", "I'm going down anyway."))
        label("hideout_mill")
            npc(ChatAnim.OLD_NORMAL, Z, "What are we going down there again for? We know where we need to go -- the Lumbridge water mill!")
            options(DialogueOption("end", "Okay."), DialogueOption("down_anyway", "I'm going down anyway."))
        label("down_anyway")
            npc(ChatAnim.OLD_NORMAL, Z, "I'll wait for you back in the castle then.")
            exec { player, _ -> DttdZanik.dismiss(player) }
        label("deacon")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "Listen to what that speaker's saying, $n!")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "And they're all lapping it up! No one challenges him or even asks questions. They're just sitting there while he fills their minds with hate!")
        label("rubble")
            npc(ChatAnim.OLD_NORMAL, Z, "Look, there.")
            player(ChatAnim.ASKING, "Where?")
            npc(ChatAnim.OLD_NORMAL, Z, "Over there. There's a trapdoor hidden by dirt.")
            player("You cave goblins must have better eyesight than humans. I would never have noticed it without you!")

        // stage 1: the first meeting in the cellar
        label("meet")
            npc(ChatAnim.OLD_HAPPY, Z, "You must be the famous $n!")
            options(
                DialogueOption("meet_yes", "Yes, I'm $n!"),
                DialogueOption("meet_no", "No, I'm not $n.")
            )
        label("meet_yes")
            exec { player, _ -> DeathToTheDorgeshuun.setStage(player, MET_ZANIK) }
            npc(ChatAnim.OLD_HAPPY, Z, "Pleased to meet you! I'm Zanik of the Dorgeshuun!")
            npc(ChatAnim.OLD_HAPPY, Z, "I can't wait to see the surface! But first you need to get us both sets of HAM robes.")
            goto("robes_menu")
        label("meet_no")
            npc(ChatAnim.OLD_NORMAL, Z, "Oh well.")  // ends here: a stranger, not the one Zanik waits for
        label("robes_menu")
            options(
                DialogueOption("where", "Where do I get the robes?"),
                DialogueOption("scared", "Aren't you scared of the surface?"),
                DialogueOption("mark", "What's that mark on your forehead?"),
                DialogueOption("ok", "OK")
            )
        label("where")
            npc(ChatAnim.OLD_NORMAL, Z, "How should I know? You're the surface-dweller! Maybe you could steal them from the HAM people or something.")
            npc(ChatAnim.OLD_NORMAL, Z, "We'll need two sets of full robes: shirt, robe, hood, cloak, gloves, boots and badge.")
            goto("robes_menu")
        label("scared")
            npc(ChatAnim.OLD_NORMAL, Z, "Well... a bit. All our legends say it's a terrible place.")
            npc(ChatAnim.OLD_NORMAL, Z, "But that's a bad reason not to visit it. Maybe the legends are wrong. Or even if they're right, we should know for sure.")
            npc(ChatAnim.OLD_HAPPY, Z, "And I've always wondered... what's beyond the next cave? What's at the end of every tunnel? The surface is a whole new world to explore, and I can't wait!")
            goto("robes_menu")
        label("mark")
            npc(ChatAnim.OLD_DISTRESSED, Z, "I, er, er...")
            npc(ChatAnim.OLD_DISTRESSED, Z, "To be honest I don't know. It happened when...")
            npc(ChatAnim.OLD_DISTRESSED, Z, "If you don't mind, I'd rather not talk about it now. Maybe once you've shown me some of the surface.")
            goto("robes_menu")
        label("ok")
            npc(ChatAnim.OLD_HAPPY, Z, "See you soon!")

        // stage 2: waiting for the robes
        label("disguises")
            npc(ChatAnim.OLD_HAPPY, Z, "Hi $n! Have you got our disguises yet?")
            exec { player, _ -> if (DeathToTheDorgeshuun.hasTwoSets(player)) loadLabel(player, "have_robes") }
            options(
                DialogueOption("not_yet", "Not yet."),
                DialogueOption("where", "Where do I get the robes?"),
                DialogueOption("scared", "Aren't you scared of the surface?"),
                DialogueOption("mark", "What's that mark on your forehead?")
            )
        label("not_yet")
            npc(ChatAnim.OLD_NORMAL, Z, "I'm so looking forward to seeing the surface. But the Council insists that I get the disguise first.")
            goto("robes_menu")
        label("have_robes")
            player("Yes, I have two sets of robes!")
            exec { player, _ -> if (player.familiarManager.hasFamiliar()) loadLabel(player, "pet") }
            npc(ChatAnim.OLD_HAPPY, Z, "All right, let's go! I can't wait to see all around Lumbridge!")
            exec { player, _ -> DttdZanik.takeRobes(player) }
        label("pet")
            npc(ChatAnim.OLD_NORMAL, Z, "You should pick up your pet thingy. It would only get in the way.")

        // stage 3, following: a random remark, then the tour menu
        label("remark1")
            npc(ChatAnim.OLD_NORMAL, Z, "I ought to visit the Duke of Lumbridge while I'm here. Ur-Tag asked me to give him his regards.")
            goto("tour_menu")
        label("remark2")
            npc(ChatAnim.OLD_NORMAL, Z, "Duke Horacio seemed nice. But politics is just as boring up here as it is at home!")
            goto("tour_menu")
        label("remark3")
            npc(ChatAnim.OLD_HAPPY, Z, "There are so many people around! You must introduce me to them, $n!")
            goto("tour_menu")
        label("remark4")
            npc(ChatAnim.OLD_SAD, Z, "It's a pity some people up here don't like me. I suppose I should have expected that.")
            npc(ChatAnim.OLD_HAPPY, Z, "But at least you're friendly, $n!")
            goto("tour_menu")
        label("remark5")
            npc(ChatAnim.OLD_NORMAL, Z, "Why don't you take me to a shop? I promised Tignik I would bring back a souvenir from the surface.")
            goto("tour_menu")
        label("remark6")
            npc(ChatAnim.OLD_NORMAL, Z, "This 'wood' is an odd material. It's heavier than bone but it doesn't seem to be as brittle. It would be good for making crossbows out of!")
            goto("tour_menu")
        label("remark7")
            npc(ChatAnim.OLD_NORMAL, Z, "Are there still goblins living on the surface, $n? Are there any near Lumbridge?")
            npc(ChatAnim.OLD_NORMAL, Z, "I should reunite the two sides of the race!")
            goto("tour_menu")
        label("remark8")
            npc(ChatAnim.OLD_SAD, Z, "Those poor goblins. It's hard to believe I'm the same species as them. No wonder the HAM people hate us if they assume we're like them.")
            goto("tour_menu")
        label("remark9")
            npc(ChatAnim.OLD_NORMAL, Z, "So far on the surface we haven't seen any... you know... gods.")
            player("Of course not! The gods don't just wander around Lumbridge!")
            npc(ChatAnim.OLD_NORMAL, Z, "Don't they? I have no idea what to expect!")
            goto("tour_menu")
        label("remark10")
            npc(ChatAnim.OLD_NORMAL, Z, "That priest seemed friendly. I thought any servant of a god would be much more aggressive.")
            goto("tour_menu")
        label("remark11")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "What are we doing down here? I want to see the surface!")
            goto("tour_menu")
        label("tour_menu")
            options(
                DialogueOption("something_else", "I need to do something else for a bit."),
                DialogueOption("seen_enough", "Have you seen enough of Lumbridge yet?"),
                DialogueOption("mark_tour", "Will you tell me about the mark on your forehead?")
            )
        label("something_else")
            player("I need to do something else for a bit.")
            npc(ChatAnim.OLD_NORMAL, Z, "All right. I'll wait for you in the castle cellar.")
            exec { player, _ -> DttdZanik.dismiss(player) }
        label("seen_enough")
            exec { player, _ ->
                loadLabel(player, when {
                    DeathToTheDorgeshuun.vb(player, VB_DUKE) == 0 -> "need_duke"
                    DeathToTheDorgeshuun.vb(player, VB_CITIZENS) == 0 -> "need_people"
                    DeathToTheDorgeshuun.vb(player, VB_PRIEST) == 0 -> "need_priest"
                    DeathToTheDorgeshuun.vb(player, VB_GOBLINS) == 0 -> "need_goblins"
                    DeathToTheDorgeshuun.vb(player, VB_SHOP) == 0 || DeathToTheDorgeshuun.vb(player, VB_SUN) == 0 -> "need_shop"
                    !DttdZanik.inLumbridge(player) -> "not_here"
                    else -> "story_offer"
                })
            }
        label("need_duke")
            player("Have you seen enough of Lumbridge yet?")
            npc(ChatAnim.OLD_NORMAL, Z, "Perhaps we could talk to the Duke of Lumbridge. Headman Ur-Tag asked me to give him his regards.")
        label("need_people")
            player("Have you seen enough of Lumbridge yet?")
            npc(ChatAnim.OLD_NORMAL, Z, "You must introduce me to some of the surface people!")
        label("need_priest")
            player("Have you seen enough of Lumbridge yet?")
            npc(ChatAnim.OLD_NORMAL, Z, "Well... our legends all talk about the gods living on the surface, but since I've been up here I haven't see any. Is there anyone around here who might know about them?")
        label("need_goblins")
            player("Have you seen enough of Lumbridge yet?")
            npc(ChatAnim.OLD_NORMAL, Z, "Are there still goblins living on the surface, $n? Are there any near Lumbridge?")
            npc(ChatAnim.OLD_NORMAL, Z, "I should reunite the two sides of the race!")
        label("need_shop")
            player("Have you seen enough of Lumbridge yet?")
            npc(ChatAnim.OLD_NORMAL, Z, "I promised Tignik I would bring a souvenir back from the surface. Will you take me to a shop?")
        label("not_here")
            npc(ChatAnim.OLD_NORMAL, Z, "All right. But not here. Let's go back into Lumbridge town.")
        label("story_offer")
            player("Have you seen enough of Lumbridge yet?")
            npc(ChatAnim.OLD_HAPPY, Z, "I think I've seen enough of Lumbridge now. If you like I'll tell you about the mark on my forehead.")
            options(
                DialogueOption("story_yes", "Yes please!"),
                DialogueOption("story_no", "Actually I'm not interested!")
            )
        label("story_yes")
            exec { player, _ -> DttdCutscenes.story(player) }
        label("story_no")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "You don't care about me at all!")
        label("mark_tour")
            player("Will you tell me about the mark on your forehead?")
            exec { player, _ ->
                loadLabel(player, if (!DeathToTheDorgeshuun.tourDone(player)) "mark_later" else if (!DttdZanik.inLumbridge(player)) "not_here" else "story_offer_mark")
            }
        label("mark_later")
            npc(ChatAnim.OLD_DISTRESSED, Z, "I, er...")
            npc(ChatAnim.OLD_NORMAL, Z, "I will tell you, $n, but not just yet. Finish showing me around Lumbridge and then I'll tell you.")
        label("story_offer_mark")
            npc(ChatAnim.OLD_HAPPY, Z, "I think I've seen enough of Lumbridge now. If you like I'll tell you about the mark on my forehead.")
            options(
                DialogueOption("story_yes", "Yes please!"),
                DialogueOption("story_no", "Actually I'm not interested!")
            )

        // stage 3, dismissed: in the cellar
        label("tour_cellar")
            npc(ChatAnim.OLD_NORMAL, Z, "Are you ready to finish our tour now?")
            options(DialogueOption("tour_resume", "Yes."), DialogueOption("not_now", "Not now."))
        label("tour_resume")
            npc(ChatAnim.OLD_HAPPY, Z, "Well then, let's go!")
            exec { player, _ -> DttdZanik.summonForStage(player) }
        label("not_now")
            npc(ChatAnim.OLD_NORMAL, Z, "Oh well.")

        // stages 4 and 5: the H.A.M. hideout
        label("ham_undisguised")
            npc(ChatAnim.OLD_NORMAL, Z, "Aren't you going to put on your HAM disguise? You might be able to do without one but I don't want you giving me away!")
            options(
                DialogueOption("something_else", "I need to do something else for a bit."),
                DialogueOption("end", "Okay."),
                DialogueOption("lost_disguise", "I've lost my HAM disguise!")
            )
        label("lost_disguise")
            npc(ChatAnim.OLD_NORMAL, Z, "You'll have to find a new one from somewhere then.")
        label("ham_ready")
            npc(ChatAnim.OLD_HAPPY, Z, "What are we waiting for? Let's get to the HAM hideout and find out what they're planning!")
            options(DialogueOption("something_else", "I need to do something else for a bit."), DialogueOption("end", "Okay.", skipPlayer = true))
        label("ham_cellar")
            npc(ChatAnim.OLD_NORMAL, Z, "Are you ready to go to the HAM cave now?")
            options(DialogueOption("tour_resume", "Yes."), DialogueOption("not_now", "Not now."))
        label("ham_inside")
            npc(ChatAnim.OLD_DISTRESSED, Z, "So this is the HAM hideout. It's so squalid and dirty! I don't know how they can bear to live here.")
            options(DialogueOption("something_else", "I need to do something else for a bit."), DialogueOption("inside_enough", "Have you seen enough?"))
        label("inside_enough")
            npc(ChatAnim.OLD_NORMAL, Z, "We ought to talk to some of the HAM people. That's what we're here for, after all!")
        label("ham_talked")
            npc(ChatAnim.OLD_NORMAL, Z, "Let's have another look around the main area. Maybe there's something we missed.")
            options(DialogueOption("something_else", "I need to do something else for a bit."), DialogueOption("talked_enough", "Have you seen enough?"))
        label("talked_enough")
            npc(ChatAnim.OLD_NORMAL, Z, "Not yet. There must be another area where the HAM people make their plans. We should try to find it.")
        label("end")
            exec { _, _ -> }

        // stage 5: the store rooms
        label("store_start")
            npc(ChatAnim.OLD_NORMAL, Z, "The room where the HAM members make their plans must be down here somewhere. We've got to find it without getting caught!")
        label("store_spotted")
            npc(ChatAnim.OLD_NORMAL, Z, "*whispers* Get that guard to turn his back on me. Maybe if you walk around him he'll keep facing you.")
        label("store_g2")
            npc(ChatAnim.OLD_NORMAL, Z, "If you can get to the other side of that guard you can make him turn around so I can shoot him. Make sure another guard doesn't catch you though!")
            goto("store_menu")
        label("store_g3")
            player("No, there's a guard patrolling the corridor.")
            npc(ChatAnim.OLD_NORMAL, Z, "I'll take care of him! Just tell me when his back is to us...")
            options(
                DialogueOption("now", "Now!", skipPlayer = true), // on the click: he turns while a "Now!" of your own waits to be read
                DialogueOption("back", "Isn't shooting people in the back wrong?"),
                DialogueOption("onehit", "How did you kill that guard in one hit?")
            )
        label("now")
            exec { player, _ -> DttdStoreroom.now(player) }
        label("store_g4")
            player("There are two more guards but I don't know how to get behind them.")
            exec { player, _ -> if (DttdStoreroom.nearEastGuard(player)) loadLabel(player, "store_g4_east") }
            npc(ChatAnim.OLD_NORMAL, Z, "Then maybe you could lead one of them past me...")
            goto("store_menu")
        label("store_g4_east")
            npc(ChatAnim.OLD_NORMAL, Z, "That guard in the east corridor... if I wait at the end of the corridor then you could lead him past me...")
            goto("store_menu")
        label("store_g5")
            player("There's just one guard left.")
            npc(ChatAnim.OLD_NORMAL, Z, "I don't think that guard's going to move away from the door. I think we need to approach him from different directions...")
            goto("store_menu")
        label("store_door")
            player("There's no more guards! We've got them all!")
            npc(ChatAnim.OLD_NORMAL, Z, "I think I can hear something happening behind the double doors. We should listen.")
            goto("store_menu")
        label("store_menu")
            options(
                DialogueOption("okay", "Okay."),
                DialogueOption("wait", "Wait here.", optionIf = { player, _ -> !DttdZanik.isWaiting(player) }),
                DialogueOption("follow", "Follow me!", optionIf = { player, _ -> DttdZanik.isWaiting(player) }),
                DialogueOption("back", "Isn't shooting people in the back wrong?"),
                DialogueOption("onehit", "How did you kill that guard in one hit?")
            )
        label("okay")
            player("Okay.")
        label("wait")
            player("Wait here.")
            npc(ChatAnim.OLD_NORMAL, Z, "Okay.")
            exec { player, _ -> DttdZanik.setWaiting(player, true) }
        label("follow")
            player("Follow me!")
            npc(ChatAnim.OLD_HAPPY, Z, "Okay, let's go!")
            exec { player, _ -> DttdZanik.setWaiting(player, false) }
        label("back")
            player("Isn't shooting people in the back wrong?")
            npc(ChatAnim.OLD_NORMAL, Z, "Why more so than shooting them in the front?")
        label("onehit")
            player("How did you kill that guard in one hit? I want to learn how to do that!")
            npc(ChatAnim.OLD_HAPPY, Z, "It's a special technique with the bone crossbow. If we both get out of this alive I'll teach you, $n!")

        // stages 8 and 9: off to the water mill
        label("mill_cellar")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "Let's go, $n! We've got to get to the Lumbridge water mill so we can foil Sigmund's plan!")
            goto("mill_menu")
        label("mill_menu")
            options(
                DialogueOption("mill_go", "Let's go!"),
                DialogueOption("mill_later", "I need to do something else for a bit."),
                DialogueOption("sigmund_did", "What did Sigmund do to you?"),
                DialogueOption("dead", "What's it like being dead?")
            )
        label("mill_go")
            player("Let's go!")
            exec { player, _ -> DeathToTheDorgeshuun.setStage(player, MILL); DttdZanik.summonForStage(player) }
        label("mill_later")
            player("I need to do something else for a bit.")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "Do it quickly, $n! We've got to stop Sigmund from destroying my city!")
            exec { player, _ -> DttdZanik.dismiss(player) }
        label("sigmund_did")
            player("What did Sigmund do to you?")
            npc(ChatAnim.OLD_DISTRESSED, Z, "It was horrible, $n!")
            npc(ChatAnim.OLD_DISTRESSED, Z, "They didn't just k-kill me quickly. They were enjoying themselves. The light was so bright I couldn't see but I could hear them laughing...")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "Let's get them, $n! I need to save my city and I want to get my revenge!")
        label("dead")
            player("What's it like being dead?")
            npc(ChatAnim.OLD_NORMAL, Z, "It was... it wasn't like anything.")
            npc(ChatAnim.OLD_NORMAL, Z, "One moment Sigmund and his thugs were... you know...")
            npc(ChatAnim.OLD_NORMAL, Z, "And then suddenly I was down in the cave and you were here. There was nothing in between.")
            npc(ChatAnim.OLD_NORMAL, Z, "We Dorgeshuun don't believe in an afterlife. At least, if there is one we don't claim to know about it. And if anything happened to me while I was dead then I don't remember it.")
            npc(ChatAnim.OLD_NORMAL, Z, "And now my life's a mystery too. What was that destiny Juna talked about?")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "But there's no time for that now. Let's get to the water mill!")
        label("mill_dismissed")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "Quick, $n! Let's get to the water mill and stop Sigmund from destroying my home!")
            options(DialogueOption("mill_resume", "Let's go!"), DialogueOption("not_now", "Not now."))
        label("mill_resume")
            npc(ChatAnim.OLD_HAPPY, Z, "Okay!")
            exec { player, _ -> DttdZanik.summonForStage(player) }
        label("at_mill")
            npc(ChatAnim.OLD_NORMAL, Z, "We're not too late! They're still assembling the machine. Now we've got to find some way to get down there and stop them.")
            options(
                DialogueOption("how_down", "How can we get down there?"),
                DialogueOption("mill_later", "I need to do something else for a bit."),
                DialogueOption("sigmund_did", "What did Sigmund do to you?"),
                DialogueOption("dead", "What's it like being dead?")
            )
        label("how_down")
            npc(ChatAnim.OLD_NORMAL, Z, "I don't know. But there must be something around here we can use...")

        // stages 10 to 12: the cellar under the water mill
        label("fight")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "Let's get them, $n!")
        label("smash")
            npc(ChatAnim.OLD_NORMAL, Z, "Quick, $n, let's smash that drilling machine before Sigmund returns! Then we can return to Dorgesh- Kaan for a hero's welcome!")
        label("reenter")
            exec { player, _ -> if (DeathToTheDorgeshuun.stage(player) >= DeathToTheDorgeshuun.TUNNEL) loadLabel(player, "reenter_done") else if (DeathToTheDorgeshuun.stage(player) == DeathToTheDorgeshuun.MACHINE) loadLabel(player, "reenter_smash") }
            npc(ChatAnim.OLD_HAPPY, Z, "$n! Thank goodness you're all right! Now let's finish off Sigmund and his cronies before they flood the city!")
        label("reenter_smash")
            npc(ChatAnim.OLD_NORMAL, Z, "Where did you go? We need to smash this machine and then get back to Dorgesh-Kaan!")
        label("reenter_done")
            npc(ChatAnim.OLD_NORMAL, Z, "Where did you go? We should follow the tunnel south to Dorgesh-Kaan!")
        label("smashed")
            npc(ChatAnim.OLD_HAPPY, Z, "We did it, $n! My city is safe! Now we can follow that tunnel south back to the mines!")
    }
}

/** Everyone else the quest touches, opened at a named label. */
class DttdTalk(val n: String, val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }

        // Mistag starts the quest
        label("mistag_start")
            npc(ChatAnim.OLD_HAPPY, "It is good to see you again! The Dorgeshuun Council would like to ask a favour of you, if you are interested?")
            options(
                DialogueOption("favour", "What is this favour?"),
                DialogueOption("mistag_own", "Something else.", skipPlayer = true)
            )
        label("favour")
            npc(ChatAnim.OLD_NORMAL, "Surface-dwellers have been visiting the mines for some time now, but no Dorgeshuun has yet visited the surface.")
            npc(ChatAnim.OLD_NORMAL, "We are curious about the surface, and we are also worried about the dangers it poses. We know that Lumbridge is friendly but we are worried that the HAM group may be plotting against us.")
            npc(ChatAnim.OLD_NORMAL, "We are planning to send an agent to the surface and we would like you to act as a guide.")
            options(
                DialogueOption("guide", "Yes.", "I'll act as a guide."),
                DialogueOption("busy", "No.", "I'm too busy."),
                title = "Start the Death to the Dorgeshuun quest?"
            )
        label("guide")
            exec { player, _ -> if (!DttdZanik.start(player)) loadLabel(player, "cannot") }
            npc(ChatAnim.OLD_HAPPY, "Thank you!")
            npc(ChatAnim.OLD_NORMAL, "In order to get into the HAM base undetected you will both need to go in disguise. You should get two full sets of HAM robes. Once you have them, our agent will meet you in the cellar of Lumbridge castle.")
        label("cannot")
            line("You need level 23 Agility and level 23 Thieving to help with this.")
        label("busy")
            npc(ChatAnim.OLD_SAD, "Oh dear! Our agent is ready, but the Council will not let an expedition go ahead without a guide. If you reconsider, please let me know!")
        label("mistag_own")
            handOver()
        label("mistag_tour")
            npc(ChatAnim.OLD_HAPPY, "Hello Zanik, hello $n. How is your exploration of the surface going?")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "I've hardly SEEN the surface yet! $n just dragged me back down here!")
            handOver()
        label("kazgar_tour")
            npc(ChatAnim.OLD_HAPPY, "Hello, Zanik! Hello, surface-dweller! Would you like me to lead you to the mines?")
            npc(ChatAnim.OLD_HAPPY, Z, "Hello, Kazgar!")
            handOver()
        label("kazgar_mill")
            npc(ChatAnim.OLD_HAPPY, "Hello, Zanik! Hello, surface-dweller! Would you like me to lead you to the mines?")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "We've not got time to talk now, Kazgar! $n, you've got to take me to the Lumbridge water mill at once!")

        // the tour of Lumbridge
        label("citizen_first")
            npc(ChatAnim.SCARED, "Eeek! What is it?")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun!")
            npc(ChatAnim.DISGUSTED, "A cave goblin? Well, there goes the neighbourhood!")
            player(ChatAnim.ASKING, "What do you mean?")
            npc(ChatAnim.ANNOYED, "It's all very well the duke signing a peace treaty with those creatures. Maybe that'll stop them attacking us.")
            npc(ChatAnim.ANNOYED, "But for them to come wandering around the surface and mixing with decent people? I don't know, what's the world coming to?")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "We were never going to attack you! YOU nearly attacked US!")
            npc(ChatAnim.ANNOYED, "Oh, they may say they're civilised, but they're still goblins. You can't trust them. The only reason they're not a threat is that they're so stupid.")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "Stop talking about me like I'm not here!")
            exec { player, _ -> DttdZanik.toured(player, VB_CITIZENS) }
        label("citizen1")
            npc(ChatAnim.ANGRY, "Keep away from me you dirty goblin!")
        label("citizen2")
            npc(ChatAnim.ANNOYED, "I don't know, what will be next? Cave goblins LIVING up here? Taking our jobs? I wouldn't want my daughter to marry a goblin!")
            npc(ChatAnim.OLD_NORMAL, Z, "I'm not sure a Dorgeshuun would want to marry a human!")
            npc(ChatAnim.ANGRY, "What rudeness! This is why they say goblins have no manners!")
        label("citizen3")
            npc(ChatAnim.NEUTRAL, "Oh, I've got nothing against goblins in their own place. I just don't think they ought to be wandering around in our city and making the place look bad.")
        label("citizen4")
            npc(ChatAnim.ANNOYED, "Goblins wandering around Lumbridge and talking to the duke like they're normal people? I don't know what the world's coming to.")
        label("citizen5")
            npc(ChatAnim.WORRIED, "It just makes me uncomfortable, is all. What if I was in bed and some horrible little goblin poked its head up through the floor?")
            npc(ChatAnim.OLD_NORMAL, Z, "We would never do that! We don't tunnel upwards and we're very careful not to damage human cellars.")
        label("citizen6")
            npc(ChatAnim.WORRIED, "You cave goblins... don't you, you know, eat people?")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "No!")
            npc(ChatAnim.HAPPY, "Oh! Well, that's all right then.")

        label("duke")
            npc(ChatAnim.HAPPY, "Greetings. Welcome to my castle.")
            exec { player, _ -> if (DeathToTheDorgeshuun.vb(player, VB_DUKE) == 1) loadLabel(player, "duke_again") }
            npc(ChatAnim.HAPPY, "It's good to see a visitor from the Dorgeshuun! I am Duke Horacio.")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Headman Ur-Tag sends his greetings.")
            npc(ChatAnim.NEUTRAL, "Tell Ur-Tag that I wish to speak with him again. I think that our cities could profit from trading with one another, but there can be little trade if he does not allow visitors to enter the city.")
            npc(ChatAnim.OLD_NORMAL, Z, "I know! But the ruling council is so slow to make decisions. It's made up of old fogeys who are set in their ways.")
            npc(ChatAnim.NEUTRAL, "Now then, child, there is room for caution and experience in politics.")
            npc(ChatAnim.OLD_NORMAL, Z, "Maybe when I return I can convince them to open the gates of the city.")
            exec { player, _ -> DttdZanik.toured(player, VB_DUKE) }
            goto("duke_menu")
        label("duke_again")
            npc(ChatAnim.HAPPY, "Hello again, Zanik, $n. I hope you are enjoying your tour. Perhaps someday a human can have a similar tour of your city.")
            goto("duke_menu")
        label("duke_menu")
            options(
                DialogueOption("duke_city", "I'd like to get into the city too."),
                DialogueOption("duke_treaty", "Tell me about the treaty."),
                DialogueOption("duke_ham", "Have you heard of any HAM activity lately?")
            )
        label("duke_city")
            npc(ChatAnim.OLD_SAD, Z, "I wish I could show it to you, $n!")
            npc(ChatAnim.OLD_NORMAL, Z, "Someday I will, but I don't think the council will agree to open the doors any time soon.")
        label("duke_treaty")
            npc(ChatAnim.NEUTRAL, "It basically defines the borders between our two societies. It's not usual for two states to be above one another rather than side-by-side!")
            npc(ChatAnim.NEUTRAL, "Everything above ground, within the borders of Lumbridge, belongs to Lumbridge. Everything below ground belongs to the Dorgeshuun. Except for the cellars of our buildings, those belong to Lumbridge.")
            npc(ChatAnim.NEUTRAL, "Of course both our underground systems might expand. Neither state can build new tunnels that are too close to the other's systems...")
            npc(ChatAnim.OLD_NOT_INTERESTED, Z, "This is boring. Let's go.")
        label("duke_ham")
            npc(ChatAnim.THINKING, "No... I know they've been gaining members but I haven't heard anything else from them. They may be planning something, but then again they may not.")

        label("cook")
            npc(ChatAnim.ASKING, "What, er, who is this? Is it a cave goblin?")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            player("Zanik is the first cave goblin to visit the surface! I'm giving her a tour of Lumbridge.")
            npc(ChatAnim.NEUTRAL, "Well, er, pleased to meet you, Zanik.")
            npc(ChatAnim.HAPPY, "In fact, it's a good thing I met you. It's the Duke's birthday today, and I should be making him a lovely big birthday cake. I need eggs, flour and milk...")
            npc(ChatAnim.OLD_NORMAL, Z, "I don't know what those things are! Are they exotic surface foods?")
            npc(ChatAnim.NEUTRAL, "Well, they're not exactly exotic, they're just the basic ingredients of a cake.")
            npc(ChatAnim.OLD_NORMAL, Z, "If they're the basic ingredients, why don't you already have them?")
            npc(ChatAnim.HALF_GUILTY, "Well, er...")
            player("I don't think Zanik has time to help you.")
            npc(ChatAnim.NEUTRAL, "It was worth a try. Anyway...")
            handOver()
        label("cadmus")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Hello there, Zanik! How can I help?")
            npc(ChatAnim.OLD_NORMAL, Z, "What's that thing with the wheel?")
            npc(ChatAnim.HAPPY, "This is my spinning wheel! Look at the way it goes round and round and round...")
            npc(ChatAnim.OLD_NORMAL, Z, "What's it for?")
            npc(ChatAnim.NEUTRAL, "It spins wool into balls so we can work it more easily.")
            npc(ChatAnim.OLD_HAPPY, Z, "I don't know what wool is, but I'm sure it's fascinating!")
            handOver()
        label("hans")
            npc(ChatAnim.NEUTRAL, "Hello. What are you doing here?")
            player("I'm giving Zanik here a tour of Lumbridge.")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Pleased to meet you, Zanik! I know not everyone in Lumbridge was pleased with the peace treaty, but I'm delighted to have new underground neighbours.")
            handOver()
        label("gee")
            npc(ChatAnim.NEUTRAL, "Hello there, can I help you?")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            player("I'm taking Zanik on a tour of Lumbridge. She's the first cave goblin to visit the surface!")
            npc(ChatAnim.HAPPY, "Hello Zanik! I hope you like what you find up here!")
            npc(ChatAnim.OLD_HAPPY, Z, "It's amazing! The sky is so huge!")
            npc(ChatAnim.OLD_DISTRESSED, Z, "But I'm not sure I'd want to live under it for too long. It's kind of scary!")
            npc(ChatAnim.HAPPY, "You'd get used to it!")
        label("lumbridge_guide")
            npc(ChatAnim.HAPPY, "Greetings adventurer. I am Phileas the Lumbridge Guide.")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Greetings Zanik! I am here to give information and directions to new players. Do you require any help?")
            npc(ChatAnim.OLD_HAPPY, Z, "No thank you! $n is showing me around!")
            handOver()
        label("bob")
            npc(ChatAnim.FURIOUS, "Get out of my shop! GET OUT!")
            player(ChatAnim.ASKING, "What?")
            npc(ChatAnim.ANGRY, "We don't serve the likes of that thing in here.")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "I don't need anything you've got to sell anyway!")
            options(DialogueOption("bob_go", "Let's go, Zanik."), DialogueOption("bob_not", "I'm not with her."))
        label("bob_go")
            npc(ChatAnim.ANGRY, "And don't come back, you filthy goblin!")
        label("bob_not")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "!")
            npc(ChatAnim.NEUTRAL, "Oh, well... what do you want?")
            handOver()
        label("aereck")
            npc(ChatAnim.HAPPY, "Welcome to the church of Holy Saradomin!")
            npc(ChatAnim.OLD_NORMAL, Z, "What's a church? And what is Holy Saradomin?")
            npc(ChatAnim.ASKING, "Surely you have heard of the god, Saradomin?")
            npc(ChatAnim.ANNOYED, "He who creates the forces of goodness and purity in this world? I cannot believe your ignorance!")
            npc(ChatAnim.OLD_NORMAL, Z, "Oh, a GOD.")
            npc(ChatAnim.ANNOYED, "Not just A god! Saradomin is the god with more followers than any other! At least in this part of the world.")
            npc(ChatAnim.ASKING, "Which god do you cave goblins worship?")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "We DON'T worship any god!")
            npc(ChatAnim.OLD_NORMAL, Z, "Thousands of years ago the gods made our ancestors fight in horrible wars. It was only after we escaped from them that we were able to build a civilisation.")
            exec { player, _ -> DttdZanik.toured(player, VB_PRIEST) }
            goto("aereck_menu")
        label("aereck_menu")
            options(
                DialogueOption("aereck_god", "What god did the Dorgeshuun use to follow?"),
                DialogueOption("aereck_wars", "What happened in the wars?"),
                DialogueOption("aereck_bad", "Not all the gods are bad!"),
                DialogueOption("aereck_bye", "Bye.")
            )
        label("aereck_god")
            npc(ChatAnim.OLD_NORMAL, Z, "Our history does not remember his name. We know only that he was a violent god of war.")
            npc(ChatAnim.THINKING, "Sounds like Zamorak to me! Or one of the minor gods who followed him.")
            npc(ChatAnim.NEUTRAL, "Saradomin would never be so barbaric.")
            goto("aereck_menu")
        label("aereck_wars")
            npc(ChatAnim.THINKING, "We do have stories about a war between the gods. I had always interpreted them as symbolic of the spiritual war between light and darkness in our hearts.")
            npc(ChatAnim.OLD_NORMAL, Z, "Dorgeshuun history remembers them as real. But we don't know much detail. Our ancestors were just footsoldiers, they didn't know what they were fighting for.")
            npc(ChatAnim.NEUTRAL, "I am sure they were engaged in a noble struggle, although perhaps on the wrong side!")
            npc(ChatAnim.NEUTRAL, "Saradomin was fighting to bring goodness and order to the universe, but Zamorak was leading the forces of darkness in a bid to bring eternal night to the world!")
            npc(ChatAnim.OLD_NORMAL, Z, "Our history doesn't make a distinction. There was your own god who would kill you if you refused to fight, and someone else's god who would only kill you if you lost.")
            goto("aereck_menu")
        label("aereck_bad")
            npc(ChatAnim.HAPPY, "Quite right! The Dorgeshuun have just had bad experiences of them.")
            npc(ChatAnim.OLD_NORMAL, Z, "Maybe that's true. I should try to approach things with an open mind!")
            npc(ChatAnim.HAPPY, "Exactly! You Dorgeshuun have lived in darkness for too long. But now you can come into the light of Holy Saradomin!")
            npc(ChatAnim.OLD_NORMAL, Z, "We don't like bright lights. They hurt our eyes.")
            goto("aereck_menu")
        label("aereck_bye")
            npc(ChatAnim.HAPPY, "May Saradomin bless you in all your pursuits!")
            npc(ChatAnim.OLD_NORMAL, Z, "I can manage without Saradomin, but thanks anyway.")
        label("wilfred")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Greetings, Zanik! Listen to the wind in the trees...")
            npc(ChatAnim.OLD_NORMAL, Z, "Are these trees then?")
            npc(ChatAnim.ASKING, "Of course! What did you think they were?")
            npc(ChatAnim.OLD_NORMAL, Z, "I don't know! I've never visited the surface before!")
            npc(ChatAnim.HAPPY, "Shall I show you how to chop trees and make fires then?")
            npc(ChatAnim.OLD_NORMAL, Z, "Perhaps some other time. Right now I'm just looking around.")
            npc(ChatAnim.NEUTRAL, "How about you, adventurer?")
            handOver()
        label("feoras")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Hello there, Zanik! You look like you know your ores!")
            npc(ChatAnim.OLD_NORMAL, Z, "Well, I know iron and silver. What other ores are there?")
            npc(ChatAnim.HAPPY, "There are all sorts! Mithril, adamantite, runite... Shall I tell you about them?")
            npc(ChatAnim.OLD_NORMAL, Z, "Perhaps some other time.")
            npc(ChatAnim.NEUTRAL, "Very well. What about you, adventurer? Is there anything I can do for you?")
            handOver()
        label("harlan")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Hello there, Zanik! You look like a strong fighter!")
            npc(ChatAnim.OLD_HAPPY, Z, "I've been training on giant frogs!")
            npc(ChatAnim.NEUTRAL, "Well, you don't need any help from me then. How about you, adventurer?")
            handOver()
        label("monlum")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Hello there, Zanik! You look like you know your iron from your silver!")
            npc(ChatAnim.NEUTRAL, "You don't look like you need any help, then. What about you, adventurer?")
            handOver()
        label("finlay")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Ahoy there, Zanik! You look like you know your hook from your bait!")
            npc(ChatAnim.OLD_NORMAL, Z, "You're fishing?")
            npc(ChatAnim.HAPPY, "Arrr, that I am!")
            npc(ChatAnim.OLD_NORMAL, Z, "I thought fish only lived in dark pools in caves! I didn't know you had them on the surface too!")
            npc(ChatAnim.HAPPY, "Of course we do! Are you going to try to catch some?")
            npc(ChatAnim.OLD_NORMAL, Z, "Perhaps some other time!")
            npc(ChatAnim.NEUTRAL, "What about you, adventurer?")
            handOver()
        label("shop")
            npc(ChatAnim.HAPPY, "Can I help you at all?")
            npc(ChatAnim.OLD_HAPPY, Z, "It's a surface shop full of exotic surface goods! What are you selling?")
            npc(ChatAnim.HALF_GUILTY, "Um, yes, exotic surface goods... here, have a look at our wares...")
            npc(ChatAnim.OLD_NORMAL, Z, "Wow... The bucket and the hammer, what are they made of?")
            npc(ChatAnim.HALF_GUILTY, "Um... wood. It, er, grows on trees?")
            npc(ChatAnim.OLD_HAPPY, Z, "Amazing!")
            npc(ChatAnim.NEUTRAL, "So, do you want to buy anything?")
            npc(ChatAnim.OLD_HAPPY, Z, "A wood bucket! And a wood hammer! And a newcomer map! I brought some surface money.")
            npc(ChatAnim.HAPPY, "There you go!")
            npc(ChatAnim.OLD_HAPPY, Z, "Thank you!")
            exec { player, _ -> DttdZanik.toured(player, VB_SHOP) }
            npc(ChatAnim.NEUTRAL, "How about you?")
            handOver()
        label("goblin")
            npc(ChatAnim.OLD_NORMAL, Z, "Are those... goblins?")
            player("Yes.")
            npc(ChatAnim.OLD_NORMAL, Z, "H-hello? Goblin?")
            npc(ChatAnim.OLD_NORMAL, "Who you?")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun!")
            npc(ChatAnim.OLD_NORMAL, "Dorgeshuun?")
            npc(ChatAnim.OLD_HAPPY, Z, "Yes! The Dorgeshuun tribe? We live underground. We've been cut off from other goblins for generations but now we're back!")
            npc(ChatAnim.OLD_NORMAL, "What?")
            npc(ChatAnim.OLD_NORMAL, Z, "We, er, we're your distant cousins? We want to learn about your culture.")
            npc(ChatAnim.OLD_NORMAL, "Culture?")
            npc(ChatAnim.OLD_HAPPY, Z, "Your art! Your philosophy! Your way of life! Now that the godwars are over you must have been able to build a peaceful civilisation!")
            npc(ChatAnim.OLD_PLAIN_EVIL, "Peace is for weak. We goblins! We strong!")
            npc(ChatAnim.OLD_NORMAL, Z, "Why is peace for the weak?")
            npc(ChatAnim.OLD_PLAIN_EVIL, "Big High War God say so! He make us strong!")
            npc(ChatAnim.OLD_DISTRESSED, Z, "Big High War...")
            npc(ChatAnim.OLD_SAD, Z, "Oh. I see.")
            npc(ChatAnim.OLD_SAD, Z, "Let's go, $n.")
            exec { player, _ -> DttdZanik.toured(player, VB_GOBLINS) }
        label("border")
            player("Can we come through this gate?")
            exec { player, _ -> if (isQuestComplete(player, Quests.PRINCE_ALI_RESCUE)) loadLabel(player, "border_friend") }
            npc(ChatAnim.NEUTRAL, "You may pass if you pay the toll, but your goblin friend must stay on this side.")
            goto("border_why")
        label("border_friend")
            npc(ChatAnim.NEUTRAL, "You may pass for free, for you are a friend of Al Kharid, but your goblin friend must stay on this side.")
            goto("border_why")
        label("border_why")
            player(ChatAnim.ASKING, "Why?")
            npc(ChatAnim.ANNOYED, "Why do you think this gate is here, if not to keep the goblins out of Al Kharid?")
            player("But Zanik isn't like other goblins!")
            npc(ChatAnim.OLD_NORMAL, Z, "Never mind, $n. I don't think we need to go to Al Kharid anyway!")
        label("fred")
            npc(ChatAnim.ANGRY, "What are you doing on my land?")
            npc(ChatAnim.OLD_NORMAL, Z, "Your land?")
            npc(ChatAnim.ANGRY, "Yes, my land! This is my farm!")
            npc(ChatAnim.OLD_SAD, Z, "I'm sorry! I didn't realize. I'm Zanik of the Dorgeshuun!")
            npc(ChatAnim.NEUTRAL, "So you're one of them cave goblins, then? I suppose you weren't to know.")
            npc(ChatAnim.OLD_NORMAL, Z, "What are those things outside?")
            npc(ChatAnim.ASKING, "Things? There's more than one now?")
            npc(ChatAnim.OLD_NORMAL, Z, "There are lots of them! You know, the white fluffy things?")
            npc(ChatAnim.HAPPY, "Oh, you mean my sheep!")
            npc(ChatAnim.OLD_HAPPY, Z, "'Sheep'! Finding all these strange surface creatures is so exciting!")
            npc(ChatAnim.ANGRY, "But as for YOU...")
            handOver()
        label("millie")
            npc(ChatAnim.HAPPY, "Hello Adventurers. Welcome to Mill Lane Mill. Can I help you?")
            npc(ChatAnim.OLD_NORMAL, Z, "I'm Zanik of the Dorgeshuun! What is this place?")
            npc(ChatAnim.HAPPY, "This is Mill Lane Mill.  Millers of the finest flour in Gielinor, and home to the Miller family for many generations")
            npc(ChatAnim.NEUTRAL, "We take grain from the field nearby and mill into flour.")
            npc(ChatAnim.OLD_NORMAL, Z, "What's flour?")
            npc(ChatAnim.NEUTRAL, "It's the stuff we get from milling the grain. We use it to make bread and cakes and things.")
            npc(ChatAnim.OLD_HAPPY, Z, "We don't have any of those things in Dorgesh-Kaan! They sound so interesting!")
        label("urhney")
            npc(ChatAnim.ANGRY, "Go away! I'm meditating!")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.ANGRY, "I don't care! I'm still meditating!")
        label("candle")
            npc(ChatAnim.NEUTRAL, "Do you want a lit candle for 1000 gold?")
            npc(ChatAnim.OLD_NORMAL, Z, "No thank you, I have a lantern of my own!")
            npc(ChatAnim.ASKING, "Oh! Who are you? Some kind of goblin?")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            player("The Dorgeshuun live in the caves beneath the swamp. I made contact with them and now I'm giving Zanik a tour or the surface!")
            npc(ChatAnim.HAPPY, "Oh, that's good! And it's all down to the candles I sold! So do you want to buy another one?")
            handOver()
        label("banker")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.NEUTRAL, "Good day, how may I help you?")
            npc(ChatAnim.OLD_NORMAL, Z, "What is this place?")
            npc(ChatAnim.HAPPY, "This is the Lumbridge branch of the Bank of Gielinor! Would you like to access your account?")
            npc(ChatAnim.OLD_NORMAL, Z, "I don't have an account! All my belongings are safe at home in Dorgesh-Kaan!")
            npc(ChatAnim.NEUTRAL, "What about you, $n?")
            handOver()
        label("mikasi")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Greetings Zanik! You look like someone who might know something about spells!")
            npc(ChatAnim.OLD_NORMAL, Z, "Actually I don't know anything about spells.")
            npc(ChatAnim.NEUTRAL, "Well, if you have some air runes and mind runes you can cast Wind Strike...")
            npc(ChatAnim.OLD_NORMAL, Z, "How?")
            npc(ChatAnim.AMAZED, "You can't even cast Wind Strike?")
            npc(ChatAnim.OLD_NORMAL, Z, "We Dorgeshuun don't have any magical knowledge at all.")
            npc(ChatAnim.NEUTRAL, "Well, if you don't know the basics at all it'll take a long time to teach you...")
            npc(ChatAnim.OLD_NORMAL, Z, "Perhaps some other time then.")
            npc(ChatAnim.NEUTRAL, "How about you, $n? Do you want any help?")
            handOver()
        label("ranged")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Hi, Zanik! I see you know how to handle a bow!")
            npc(ChatAnim.OLD_HAPPY, Z, "They tell me I'm an expert with the bone crossbow!")
            npc(ChatAnim.NEUTRAL, "You don't need any more help, then. How about you, $n?")
            handOver()
        label("prayer")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Greetings, Zanik! Dedication's what you need.")
            npc(ChatAnim.OLD_NORMAL, Z, "Why?")
            npc(ChatAnim.NEUTRAL, "Because training your prayer takes a long time!")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "I don't want to train prayer! I can manage without asking the gods for favours!")
            npc(ChatAnim.NEUTRAL, "Suit yourself. How about you, $n?")
            handOver()
        label("cooking")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of the Dorgeshuun! Pleased to meet you!")
            npc(ChatAnim.HAPPY, "Hello there Zanik! How can I help?")
            npc(ChatAnim.OLD_NORMAL, Z, "What kind of foods do you eat up here on the surface?")
            npc(ChatAnim.HAPPY, "All sorts of foods! There are lots of kinds of fish, and there are stews, pizzas, bread, baked potatoes...")
            npc(ChatAnim.OLD_HAPPY, Z, "This is so exciting! Perhaps later I'll come back and sample lots of different surface foods!")
            npc(ChatAnim.HAPPY, "I'm sure you'll like them! What about you, $n? Can I help you?")
            handOver()

        // the H.A.M. hideout
        label("ham_guard")
            npc(ChatAnim.HAPPY, "Hello, brother, you fit in much better now that you're correctly attired. Before you stuck out like a sore thumb! Keep your eyes peeled though; I've heard there are thieves amongst us!")
            npc(ChatAnim.ASKING, "I don't think I've seen you before! What's your name?")
            npc(ChatAnim.OLD_HAPPY, Z, "I'm Zanik of--")
            npc(ChatAnim.OLD_DISTRESSED, Z, "I mean, I'm Zanik!")
            npc(ChatAnim.ASKING, "Zanik? What kind of a name is that?")
            player("Zanik isn't from round here.")
            npc(ChatAnim.HAPPY, "It's good that we're getting members from further afield!")
            npc(ChatAnim.ASKING, "Is the monster problem very bad where you're from, Zanik?")
            npc(ChatAnim.OLD_SNEAKY, Z, "Oh yes. My whole city is overrun by goblins.")
            npc(ChatAnim.SCARED, "Goblins? That's terrible!")
            npc(ChatAnim.ANGRY, "You know, there are goblins living right underneath Lumbridge. And the duke is treating them as if they were people like you and me! He's even signed a peace treaty with them!")
            npc(ChatAnim.OLD_NORMAL, Z, "So what's your group planning to do about it?")
            npc(ChatAnim.NEUTRAL, "Johanhus doesn't tell his plans to ordinary members like us, but I've heard he and Sigmund are planning something big.")
            npc(ChatAnim.EVIL_LAUGH, "I don't think we'll have to worry about the cave goblin threat for much longer!")
            npc(ChatAnim.OLD_SNEAKY, Z, "No... I'm sure the threat will be dealt with soon.")
            exec { player, _ -> DeathToTheDorgeshuun.setVb(player, VB_HAM_CIVILIANS, 1) }
        label("johanhus")
            npc(ChatAnim.NEUTRAL, "Welcome brother... to our organisation... Ours is a fight for humanity in all its shapes and forms... and to rid mankind of the monsters that exist in our world.")
            options(
                DialogueOption("johanhus_plan", "Are you planning to do anything about the cave goblins?"),
                DialogueOption("end", "Ok, thanks.")
            )
        label("johanhus_plan")
            npc(ChatAnim.NEUTRAL, "You should know, brother... we don't let ordinary members in on all our plans... but rest assured those foul creatures will be dealt with very soon!")
            goto("johanhus_menu")
        label("johanhus_menu")
            options(
                DialogueOption("johanhus_please", "Can't you please tell me?"),
                DialogueOption("johanhus_necessary", "Is it really necessary?"),
                DialogueOption("johanhus_good", "That's good.")
            )
        label("johanhus_please")
            npc(ChatAnim.ANNOYED, "No! That kind of information is for...only senior members of the group. Ordinary members like you must learn to...trust your leaders.")
            goto("johanhus_menu")
        label("johanhus_necessary")
            npc(ChatAnim.ANGRY, "How can you even...ask that? Right beneath Lumbridge is a whole cave system full of those creatures! They've got a passage leading right up into the castle kitchen!")
            npc(ChatAnim.ANGRY, "And I've heard that there's a whole city of those things down there, not that anyone has ever seen it. What have they got in there? What are they planning?")
            goto("johanhus_menu")
        label("johanhus_good")
            exec { player, _ -> DeathToTheDorgeshuun.setVb(player, VB_JOHANHUS, 1) }
        label("end")
            exec { _, _ -> }
        label("johanhus_after")
            npc(ChatAnim.EVIL_LAUGH, "So, you got out of the cell? No matter...your goblin friend has already been dealt with...and Sigmund is on his way to deal with the rest of her foul brood!")
        label("ham_guard_after")
            exec { player, _ -> if (!DeathToTheDorgeshuun.wearsHam(player)) loadLabel(player, "ham_guard_after2") }
            npc(ChatAnim.HAPPY, "Hello, brother, you fit in much better now that you're correctly attired. Before you stuck out like a sore thumb! Keep your eyes peeled though; I've heard there are thieves amongst us!")
            goto("ham_guard_after2")
        label("ham_guard_after2")
            npc(ChatAnim.HAPPY, "Did you hear? They caught a goblin spy down in the store rooms!")
            player(ChatAnim.ANGRY, "What did you do to her?")
            npc(ChatAnim.EVIL_LAUGH, "Oh, Sigmund and some of the guys took it upstairs and dealt with it. Can't have goblins coming down here!")
            npc(ChatAnim.EVIL_LAUGH, "You should have seen how it was screaming for mercy! Those monsters aren't so tough when they're outnumbered twenty to one!")
        label("jimmy")
            npc(ChatAnim.HAPPY, "Hello mate!")
            player(ChatAnim.WORRIED, "Did you see what happened to my friend?")
            npc(ChatAnim.NEUTRAL, "There was a lot of commotion when they dragged you in here. There was someone else, she was struggling like anything. They said they'd take her outside. Dunno what happened to her then.")
            player(ChatAnim.PANICKED, "Oh no! I've got to find her!")
        label("store_guard")
            npc(ChatAnim.ANGRY, "Ordinary members aren't allowed in this area. Get back to the cave above.")

        // Juna
        label("juna_body")
            npc(ChatAnim.OLD_NORMAL, "Tell me... a story...")
            player(ChatAnim.SAD, "Zanik is dead!")
            npc(ChatAnim.OLD_NORMAL, "That cannot be. She had not yet returned to learn of her destiny. The mark that the tears gave her had not begun to glow again.")
            player("It's glowing now. Look.")
            item(core.game.node.item.Item(ZANIK_BODY), "You lay Zanik's corpse in front of Juna.")
            exec { player, _ -> DttdZanik.layBody(player) }
            npc(ChatAnim.OLD_NORMAL, "This is indeed strange. I must commune with mighty Guthix and the forces of destiny.")
            exec { player, _ -> playAudio(player, 1091) } // juna_meditates
            line("Juna meditates for a few moments.")
            npc(ChatAnim.OLD_NORMAL, "Zanik's death was premature. The gods will allow it to be reversed.")
            player(ChatAnim.AMAZED, "You can just bring her back to life?!")
            npc(ChatAnim.OLD_NORMAL, "The Tears of Guthix have powers beyond the understanding of mortals. They can restore her to life, with the gods' permission.")
            goto("juna_bowl")
        label("juna_again")
            npc(ChatAnim.OLD_NORMAL, "Zanik has not yet fulfilled her destiny, so the gods will allow her to be resurrected. You must collect some of the Tears of Guthix to allow this to happen.")
            goto("juna_bowl")
        label("juna_bowl")
            exec { player, _ -> if (isQuestComplete(player, Quests.TEARS_OF_GUTHIX)) loadLabel(player, "juna_bowl_tog") }
            npc(ChatAnim.OLD_NORMAL, "You must collect some of the tears using Zanik's tear-bowl. Although I would not normally deem you worthy to collect the tears, I will let you into the cave for this special purpose.")
            goto("juna_ready")
        label("juna_bowl_tog")
            npc(ChatAnim.OLD_NORMAL, "You must collect some of the tears using Zanik's tear-bowl. I will not count this against the next time you can collect the tears for yourself.")
            goto("juna_ready")
        label("juna_ready")
            npc(ChatAnim.OLD_NORMAL, "Are you ready?")
            options(DialogueOption("juna_yes", "Yes."), DialogueOption("juna_no", "No."))
        label("juna_yes")
            exec { player, _ -> if (DeathToTheDorgeshuun.handsFull(player)) loadLabel(player, "juna_hands") }
            npc(ChatAnim.OLD_NORMAL, "Twenty tears should be sufficient. Collect twenty blue tears, but remember that green tears will decrease the amount of blue.")
            exec { player, _ -> DttdTears.start(player) }
        label("juna_hands")
            npc(ChatAnim.OLD_NORMAL, "You must have both hands free to carry the bowl. Speak to me again when your hands are free.")
        label("juna_no")
            npc(ChatAnim.OLD_NORMAL, "Then the forces of destiny must wait until a time that is more convenient for you.")

        // the water mill
        label("dwarf")
            exec { player, _ -> if (DeathToTheDorgeshuun.wearsHam(player)) loadLabel(player, "dwarf_ham") }
            npc(ChatAnim.ANNOYED, "What do you want?")
            goto("dwarf_menu")
        label("dwarf_menu")
            options(
                DialogueOption("dwarf_crates", "What's in these crates?"),
                DialogueOption("dwarf_sigmund", "Where's Sigmund?"),
                DialogueOption("dwarf_why", "Why are you helping the HAM people?"),
                DialogueOption("dwarf_thanks", "Thanks.")
            )
        label("dwarf_crates")
            npc(ChatAnim.ANNOYED, "None of your business! Those funny pink-robed people told me to keep it secret!")
            goto("dwarf_menu")
        label("dwarf_sigmund")
            npc(ChatAnim.ANNOYED, "The guy who ordered all this? I don't see that's any of your business.")
            goto("dwarf_menu")
        label("dwarf_why")
            npc(ChatAnim.NEUTRAL, "What, these odd pink-robed people? Oh, the normal reason. Because they paid me.")
            player(ChatAnim.ASKING, "But don't you know what they're planning to do?")
            npc(ChatAnim.ANGRY, "No, and I don't want to. Now go away!")
        label("dwarf_thanks")
            exec { _, _ -> }
        label("dwarf_ham")
            npc(ChatAnim.NEUTRAL, "Oh, it's another one of you funny people. Okay, grab one of the crates and take it downstairs. I told your boss how to put the parts together.")
            goto("dwarf_ham_menu")
        label("dwarf_ham_menu")
            options(
                DialogueOption("dwarf_ham_crates", "What's in these crates?"),
                DialogueOption("dwarf_ham_sigmund", "Where's Sigmund?"),
                DialogueOption("dwarf_ham_why", "Why are you helping the HAM people?"),
                DialogueOption("dwarf_thanks", "Okay."),
                DialogueOption("dwarf_ham_no", "There's no way I'm helping!")
            )
        label("dwarf_ham_crates")
            npc(ChatAnim.NEUTRAL, "Didn't your boss tell you? It's a digging machine. Very special. Digs straight up, and can work without supervision when it's turned on.")
            goto("dwarf_ham_menu")
        label("dwarf_ham_sigmund")
            npc(ChatAnim.ANNOYED, "What, your boss? He's downstairs waiting for you slackers to carry the rest of the crates down. So get a move on!")
            goto("dwarf_ham_menu")
        label("dwarf_ham_why")
            npc(ChatAnim.NEUTRAL, "Is that what you people call yourselves? Well, it's certainly not out of the goodness of my heart. Your boss paid good money for this machine, plus my fee for transporting it all this way.")
            npc(ChatAnim.ANNOYED, "So get to work and get it downstairs!")
        label("dwarf_ham_no")
            npc(ChatAnim.ANGRY, "Oh, honestly! If you're not here to help then get out of the way!")
        label("ham_member")
            exec { player, _ -> if (DeathToTheDorgeshuun.wearsHam(player)) loadLabel(player, "ham_member_ham") }
            npc(ChatAnim.ANNOYED, "*pant* Go away, outsider! *pant*")
        label("ham_member_ham")
            npc(ChatAnim.NEUTRAL, "These crates are heavy! I could do with some help if that's what you're here for.")
    }
}
