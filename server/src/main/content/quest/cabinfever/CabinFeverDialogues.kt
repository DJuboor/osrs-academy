package content.quest.cabinfever

import content.data.Quests
import content.quest.cabinfever.CabinFever.Companion.ATTR_GOLD_CLAIMED
import content.quest.cabinfever.CabinFever.Companion.ATTR_RAN_AWAY
import content.quest.cabinfever.CabinFever.Companion.BOARDED
import content.quest.cabinfever.CabinFever.Companion.CANNON_FIXED
import content.quest.cabinfever.CabinFever.Companion.COMPLETE
import content.quest.cabinfever.CabinFever.Companion.CREW_SHOT
import content.quest.cabinfever.CabinFever.Companion.FIX_CANNON
import content.quest.cabinfever.CabinFever.Companion.HULL_REPAIRED
import content.quest.cabinfever.CabinFever.Companion.PLUNDER
import content.quest.cabinfever.CabinFever.Companion.PLUNDERED
import content.quest.cabinfever.CabinFever.Companion.REPAIR_HULL
import content.quest.cabinfever.CabinFever.Companion.SABOTAGED
import content.quest.cabinfever.CabinFever.Companion.SAILED
import content.quest.cabinfever.CabinFever.Companion.SHOOT_CREW
import content.quest.cabinfever.CabinFever.Companion.SINK
import content.quest.cabinfever.CabinFever.Companion.STARTED
import core.api.*
import core.game.component.Component
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Components

/*
 * Bill Teach's talk, line for line from the OSRS transcript (Transcript:Cabin Fever and Transcript:Bill Teach), except
 * where OSRS's 2025 rewrite added the Pandemonium: there the older lines, kept in the RS transcript, are used.
 */

private fun stage(p: Player) = CabinFever.stage(p)
private fun Player.lad() = CabinFever.lad(this)
private fun Player.manWoman() = if (isMale) "man" else "woman"

private fun goldOwed(p: Player) = isQuestComplete(p, Quests.CABIN_FEVER) && !getAttribute(p, ATTR_GOLD_CLAIMED, false)

/** Bill in the Green Ghost (3155, also his copy on Mos Le'Harmless's dock) and in The Other Inn (3159). */
class BillTeachInnDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        exec { player, _ ->
            loadLabel(player, when {
                goldOwed(player) -> "gold"
                isQuestComplete(player, Quests.CABIN_FEVER) -> "lift"
                stage(player) == 0 -> "start"
                getAttribute(player, ATTR_RAN_AWAY, false) -> "ran"
                else -> "pub"
            })
        }

        label("start")
        npc(ChatAnim.DRUNK, "Mumblelandlubbermumblemumble...")
        player(ChatAnim.HAPPY, "Hello!")
        npc(ChatAnim.ANGRY, "What right have ye to be so happy, landlubber?")
        player(ChatAnim.NEUTRAL, "Well it is quite a nice day.")
        npc(ChatAnim.SAD, "Aye, that it is.")
        npc(ChatAnim.SAD, "Will ye forgive an old sailor his temper ${p.lad()}? I'm in dire straits indeed.")
        player(ChatAnim.ASKING, "What's the problem? I may be able to help.")
        npc(ChatAnim.THINKING, "I dunno, ${p.lad()}, I need a pirate to help me with my problem, but none will sail with me.")
        npc(ChatAnim.THINKING, "Well, ye look like ye might have the right stuff, tell me would ye like te be a pirate?")
        options(
            DialogueOption("yes", "Yes, I've always wanted to be a pirate!", expression = ChatAnim.HAPPY),
            DialogueOption("no", "No thanks, it sounds quite dangerous."),
        )

        label("no")
        npc(ChatAnim.NEUTRAL, "Aye, that it be. Come back when yer liver ain't so lily-like, ${p.lad()}.")
        goto("nowhere")

        label("yes")
        exec { player, _ -> if (!CabinFever.canStart(player)) loadLabel(player, "unfit") }
        npc(ChatAnim.NEUTRAL, "Well ${p.lad()}, I don't think ye could pirate yer way out of a chest full of piracy.")
        player(ChatAnim.SAD, "Awww...")
        npc(ChatAnim.NEUTRAL, "But since nobody else will risk the trip ye'll do!")
        npc(ChatAnim.HAPPY, "Well ${p.lad()}, I be Bill Teach, the Captain of the Adventurous, one of the finest ships ever to sail these waters.")
        npc(ChatAnim.NEUTRAL, "I'm in port doin' some legitimate tradin' before headin' back to Mos Le'Harmless.")
        player(ChatAnim.ASKING, "Mos Le'Harmless? Where is that?")
        npc(ChatAnim.NEUTRAL, "It's a pirate stronghold off the southern coast of Morytania.")
        npc(ChatAnim.NEUTRAL, "Been in existence for years it has, the best place for pirates to relax with the exception of Brimhaven.")
        npc(ChatAnim.NEUTRAL, "Would be THE best, but we don't have their fancy Agility Arena.")
        player(ChatAnim.ASKING, "Will it be OK for me to go there if I am not a pirate?")
        npc(ChatAnim.NEUTRAL, "Of course ${p.lad()}, once we make landfall ye'll have worked as a sailor on a pirate vessel, which is one of the easiest ways to become a true pirate.")
        npc(ChatAnim.NEUTRAL, "This brings me back to the reason I'm stuck here of course, and the reason I need your help.")
        npc(ChatAnim.ANGRY, "Last night I got into a war o' words with another Cap'n, and he has vowed to sink my ship and put all of my crew to the sword.")
        player(ChatAnim.WORRIED, "How horrible! How did your crew react?")
        npc(ChatAnim.SAD, "By desertin'.")
        player(ChatAnim.ASKING, "All of them?")
        npc(ChatAnim.SAD, "Every last one!")
        npc(ChatAnim.NEUTRAL, "The second I leave port I'll come under attack. I think I'll be able te make it if I have another person helpin' out, but I wouldn't stand a chance by me self.")
        npc(ChatAnim.ASKING, "Ye said ye would help me out ${p.lad()}, will ye stand by yer word?")
        options(
            DialogueOption("accept", "Yes, I am a ${p.manWoman()} of my word.", expression = ChatAnim.HAPPY),
            DialogueOption("decline", "No, if it's so dangerous your crew left, count me out."),
        )

        label("accept")
        exec { player, _ -> if (stage(player) == 0) startQuest(player, Quests.CABIN_FEVER) }
        npc(ChatAnim.HAPPY, "Arr! Ye struck me as a ${p.manWoman()} of integrity!")
        npc(ChatAnim.NEUTRAL, "My ship is the Adventurous, and she's at the east dock.")
        player(ChatAnim.HAPPY, "You won't...err...I mean ye'll not regret it Cap'n!")
        npc(ChatAnim.NEUTRAL, "I'm sure I won't.")
        goto("nowhere")

        label("decline")
        npc(ChatAnim.NEUTRAL, "Well, that doesn't surprise me much.")
        npc(ChatAnim.ANNOYED, "On yer way ${p.lad()}, leave me be.")
        goto("nowhere")

        label("unfit")
        npc(ChatAnim.NEUTRAL, "It takes more grit than most have te be a pirate, and I don't think ye've got what it takes ${p.lad()}.")
        line("You do not meet all of the requirements to start the Cabin Fever quest.")
        goto("nowhere")

        label("pub")
        npc(ChatAnim.ANGRY, "Let me finish my drink, landlubber!")
        npc(ChatAnim.NEUTRAL, "If ye ain't up te scratch as a pirate I may not get another one.")
        player(ChatAnim.HAPPY, "Aye aye Cap'n!")
        npc(ChatAnim.SAD, "Just remember, ${if (p.isMale) "he" else "she"}'s all ye could get, Bill, and maybe ye'll get through it...")
        goto("nowhere")

        label("ran")
        npc(ChatAnim.NEUTRAL, "Well, as much as this is an interestin' break, why don't ye head back to the ship and we'll see if we can beat them this time?")
        player(ChatAnim.HAPPY, "Aye aye Cap'n!")
        npc(ChatAnim.ANGRY, "Stop sayin' that!")
        goto("nowhere")

        label("gold")
        player(ChatAnim.ASKING, "Can I have that gold now?")
        exec { player, _ -> if (!getAttribute(player, ATTR_GOLD_CLAIMED, false)) { setAttribute(player, ATTR_GOLD_CLAIMED, true); addItemOrDrop(player, CabinFeverItems.COINS, 10000) } }
        npc(ChatAnim.HAPPY, "Sure ye can. Here.")
        goto("nowhere")

        label("lift")
        npc(ChatAnim.NEUTRAL, "If yer after a lift go to the ship and I'll take ye where ye want to go.")
        goto("nowhere")

        label("nowhere")
    }
}

/** Bill on the Adventurous at either port (3157 at Port Phasmatys, 3160 at Mos Le'Harmless). */
class BillTeachShipDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        val atPhasmatys = p.location.y > 3200
        exec { player, _ ->
            loadLabel(player, when {
                goldOwed(player) -> "gold"
                CabinFever.canSailWithBill(player) -> "lift"
                stage(player) == STARTED -> "came"
                stage(player) in BOARDED until SAILED && !getAttribute(player, ATTR_RAN_AWAY, false) -> "ready"
                stage(player) in BOARDED until COMPLETE -> "again"
                else -> "busy"
            })
        }

        label("came")
        npc(ChatAnim.AMAZED, "Ye came!")
        player(ChatAnim.ASKING, "You seem rather surprised.")
        npc(ChatAnim.NEUTRAL, "Well, I had the feelin' ye might have run off when ye realised how much of a task ye had ahead of ye.")
        exec { player, _ -> CabinFever.setStage(player, BOARDED) }
        player(ChatAnim.HAPPY, "Don't ye worry about me, Cap'n! I'm the scurviest, throat-cuttinest pirate to ever walk the mainplank! Arr!")
        npc(ChatAnim.ROLLING_EYES, "Aye, I should have remembered ye was eager.")
        goto("ready")

        label("again")
        npc(ChatAnim.NEUTRAL, "All right, ${p.lad()} let's try this again. This time, try not te run away!")
        goto("ready")

        label("ready")
        npc(ChatAnim.ASKING, "Ye all ready to go ${p.lad()}?")
        options(
            DialogueOption("go", "Let's go Cap'n!", expression = ChatAnim.HAPPY),
            DialogueOption("wait", "Can I just go grab something?"),
        )

        label("go")
        exec { player, _ -> CabinFeverBattle.sail(player) }
        goto("nowhere")

        label("wait")
        npc(ChatAnim.NEUTRAL, "Aye ${p.lad()}, take yer time, I'm not goin' anywhere without ye.")
        goto("nowhere")

        label("busy")
        npc(ChatAnim.ANGRY, "Let me finish my drink, landlubber!")
        goto("nowhere")

        label("gold")
        player(ChatAnim.ASKING, "Can I have that gold now?")
        exec { player, _ -> if (!getAttribute(player, ATTR_GOLD_CLAIMED, false)) { setAttribute(player, ATTR_GOLD_CLAIMED, true); addItemOrDrop(player, CabinFeverItems.COINS, 10000) } }
        npc(ChatAnim.HAPPY, "Sure ye can. Here.")
        goto("nowhere")

        label("lift")
        npc(ChatAnim.ASKING, "I suppose ye'll be wantin' a lift while yer here, right ${p.lad()}?")
        options(
            DialogueOption("book", "Cap'n, I lost that book you gave me.", optionIf = { player, _ -> isQuestComplete(player, Quests.CABIN_FEVER) && !CabinFeverListeners.ownsBook(player) }),
            DialogueOption("ride", "Yes Cap'n, I'd like a lift.", spokenText = "Yes Cap'n, I'd like a lift. If you aren't busy."),
            DialogueOption("stay", "No thanks, Cap'n."),
        )

        label("book")
        npc(ChatAnim.ROLLING_EYES, "Ye'll notice I'm not fallin' to the floor in shock right now. Look, if I gives ye another copy will ye keep a better eye on it?")
        player(ChatAnim.HAPPY, "Aye Cap'n!")
        exec { player, _ -> if (!CabinFeverListeners.ownsBook(player)) addItemOrDrop(player, CabinFeverItems.BOOK) }
        npc(ChatAnim.NEUTRAL, "Then here, have this other copy I dug up.")
        goto("nowhere")

        label("ride")
        if (atPhasmatys) npc(ChatAnim.NEUTRAL, "No, I should be gettin' back anyway. Come on ${p.lad()}, let's be off.")
        else npc(ChatAnim.NEUTRAL, "Nothin' I won't put on hold. Come on ${p.lad()}, let's be off.")
        exec { player, _ -> ferry(player, if (atPhasmatys) MOS_DOCK else CabinFeverBattle.PORT_DOCK) }
        goto("nowhere")

        label("stay")
        npc(ChatAnim.NEUTRAL, "Well, come see me if ye ever do.")
        goto("nowhere")

        label("nowhere")
    }

    companion object {
        val MOS_DOCK: Location = Location.create(3684, 2953, 0)

        /** Bill's ferry: a fade, and the other port's dock. */
        fun ferry(player: Player, to: Location) {
            lock(player, 8)
            player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
            runTask(player, 5) {
                teleport(player, to)
                runTask(player, 1) {
                    player.interfaceManager.closeOverlay()
                    player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
                    unlock(player)
                }
            }
        }
    }
}

/** Bill on deck during the battle (3158): what to do next, by stage. */
class BillTeachBattleDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        exec { player, _ ->
            loadLabel(player, when (stage(player)) {
                SAILED -> "sabotage"
                SABOTAGED -> "sabotaged"
                REPAIR_HULL -> "repair"
                HULL_REPAIRED -> "repaired"
                PLUNDER -> "plunder"
                PLUNDERED -> "plundered"
                FIX_CANNON -> "fix"
                CANNON_FIXED -> "fixed"
                SHOOT_CREW -> "shoot"
                CREW_SHOT -> "shot"
                SINK -> if (getVarbit(player, CabinFeverShip.VB_ENEMY_HULL) >= CabinFeverShip.HOLES_TO_SINK) "sunk" else "sink"
                else -> "nowhere"
            })
        }

        label("sabotage")
        player(ChatAnim.ASKING, "Just to clear everything up, what is it you want me to do?")
        npc(ChatAnim.NEUTRAL, "Well, ye'll need to silence their cannon before it sinks us. Before ye do that though, ye'll need to swing over to their ship.")
        options(
            DialogueOption("swing", "How do I make a rope swing?"),
            DialogueOption("blow", "How can I blow up their cannon?"),
        )
        label("swing")
        npc(ChatAnim.ROLLING_EYES, "Yer not much of a pirate are ye ${p.lad()}?")
        npc(ChatAnim.NEUTRAL, "Ye climb up the mast and use a rope on the sails up there.")
        npc(ChatAnim.NEUTRAL, "Then ye climb down and ye swing on the rope.")
        npc(ChatAnim.ANNOYED, "If I have te explain how ye do THAT then I might as well just send out some biscuit weevles to do the job instead.")
        player(ChatAnim.HAPPY, "Aye aye Cap'n! One rope swing coming right up!")
        npc(ChatAnim.ROLLING_EYES, "Egad...")
        goto("nowhere")
        label("blow")
        npc(ChatAnim.NEUTRAL, "Well, ye'll need some fuse from the cannon locker below decks.")
        npc(ChatAnim.NEUTRAL, "Swing over to the enemy ship and put the fuse in the barrel of gunpowder they'll have next to the cannon to speed up their firin'.")
        npc(ChatAnim.NEUTRAL, "Then, use something on the fuse te get it lit.  A tinderbox, candle or any sort of flame will do.")
        npc(ChatAnim.NEUTRAL, "After that ye just step back and let it burn by its self.")
        player(ChatAnim.HAPPY, "Arr! I'll blow that cannon sky high, sez I!")
        npc(ChatAnim.ROLLING_EYES, "Give me strength...")
        goto("nowhere")

        label("sabotaged")
        player(ChatAnim.HAPPY, "Arr! I've blown their cannon to smithereens Cap'n!")
        npc(ChatAnim.ANGRY, "Yer not a pirate yet ${p.lad()}, so stop talkin' like that!")
        exec { player, _ -> CabinFever.setStage(player, REPAIR_HULL) }
        npc(ChatAnim.NEUTRAL, "Well, ye've sorted out their cannon, but we're takin' on water.")
        npc(ChatAnim.NEUTRAL, "Go below deck and sort out the leaks.")
        player(ChatAnim.ASKING, "Will smearing swamp paste on the holes do?")
        npc(ChatAnim.NEUTRAL, "No ${p.lad()}, these holes were made by cannon fire.")
        npc(ChatAnim.NEUTRAL, "Ye'll need to get some planks from the repair locker and tack them in place. Then ye smear swamp paste over the planks to seal the hole.")
        player(ChatAnim.HAPPY, "Arr! I'll have this ship ship-shape in no time! Arr!")
        npc(ChatAnim.ANGRY, "Wait 'till we make landfall before ye start actin' like a pirate!")
        goto("nowhere")

        label("repair")
        player(ChatAnim.HALF_GUILTY, "Errr...I may well have been caught up in the whole 'pirate' thing, and I can't seem to remember what I need to do now...")
        npc(ChatAnim.ROLLING_EYES, "Zounds...")
        npc(ChatAnim.ANGRY, "Pay attention!")
        npc(ChatAnim.NEUTRAL, "Ye'll need to get some planks from the repair locker and tack them in place. Then ye smear swamp paste over the planks to seal the hole.")
        player(ChatAnim.HAPPY, "Arr! I be rememberin' now Cap'n!")
        npc(ChatAnim.ROLLING_EYES, "This is what I get when I ask random strangers for help...")
        goto("nowhere")

        label("repaired")
        player(ChatAnim.HAPPY, "The holes be plugged Cap'n!")
        npc(ChatAnim.ASKING, "Nailed shut and waterproofed?")
        player(ChatAnim.HAPPY, "Aye!")
        exec { player, _ -> CabinFever.setStage(player, PLUNDER) }
        npc(ChatAnim.HAPPY, "Good work ${p.lad()}.")
        npc(ChatAnim.NEUTRAL, "Why not pay them a visit and go plunder their hold?")
        player(ChatAnim.HAPPY, "Arr! I'll plunder their booty and no mistake!")
        npc(ChatAnim.ROLLING_EYES, "Gadzooks...")
        npc(ChatAnim.NEUTRAL, "Come back here and drop it in the chest in the hold.")
        player(ChatAnim.HAPPY, "Aye aye Cap'n! One plunderin' comin' right up!")
        npc(ChatAnim.ANGRY, "I've been a pirate all me life and I've never heard anyone keep harpin' on like that!")
        npc(ChatAnim.ANGRY, "Stop it!")
        goto("nowhere")

        label("plunder")
        player(ChatAnim.ASKING, "So...how many loads of plunder did you want me to get?")
        npc(ChatAnim.ANGRY, "Ten! Can't ye count that high?")
        player(ChatAnim.ANNOYED, "Of course I can!")
        player(ChatAnim.ASKING, "What happens if I take all the plunder I find and there is less than ten loads?")
        npc(ChatAnim.NEUTRAL, "Then ye wait for the pirates to stash some more in the hold. Since they are under attack they'll be dumpin' their gold and stuff in there every chance they get.")
        npc(ChatAnim.NEUTRAL, "Just give it a minute and head back!")
        player(ChatAnim.HAPPY, "Arr! I'll keep plunderin' till the hold be full of booty!")
        npc(ChatAnim.ANNOYED, "Yer not making any friends here ${p.lad()}, just go and do it.")
        goto("nowhere")

        label("plundered")
        npc(ChatAnim.ANGRY, "I warn ye, ${p.lad()}, if the first word out of yer mouth is 'Arr' I'll be wearing yer spleen as a novelty hat before ye reach the second 'r'!")
        player(ChatAnim.HAPPY, "Ahoy shipmate!")
        npc(ChatAnim.ROLLING_EYES, "I should have seen that comin'")
        player(ChatAnim.HAPPY, "Cap'n! I've put ten loads of plunder in the chest, in the hold!")
        exec { player, _ -> CabinFever.setStage(player, FIX_CANNON); if (!inInventory(player, CabinFeverItems.PLUNDER)) loadLabel(player, "done-yet") }
        player(ChatAnim.HAPPY, "I even had some left over!")
        npc(ChatAnim.NEUTRAL, "Let me see that.")
        exec { player, _ -> val n = amountInInventory(player, CabinFeverItems.PLUNDER); if (n > 0) removeItem(player, Item(CabinFeverItems.PLUNDER, n)) }
        player(ChatAnim.ASKING, "Can I have those back?")
        npc(ChatAnim.ASKING, "Have what back?")
        player(ChatAnim.SAD, "Nothing...")
        label("done-yet")
        player(ChatAnim.ASKING, "Are we all done now?")
        npc(ChatAnim.HAPPY, "Not yet! Let's give em a blast with the cannon before we leave!")
        player(ChatAnim.ASKING, "How, the cannon is broken.")
        npc(ChatAnim.ROLLING_EYES, "Alright ${p.lad()}, try and stay with me on this one.")
        npc(ChatAnim.NEUTRAL, "See, there is a secret technique for making things that be broken right again.")
        npc(ChatAnim.NEUTRAL, "We call this magical process...repairin'.")
        player(ChatAnim.ANNOYED, "I know what repairing is!")
        player(ChatAnim.ASKING, "How do I repair the cannon?")
        npc(ChatAnim.NEUTRAL, "Ye need to remove the old barrel, then replace it with a new one from the gun locker downstairs.")
        player(ChatAnim.ASKING, "And then what?")
        npc(ChatAnim.NEUTRAL, "I don't want to overload ye with too many details right now. Come tell me when the cannon is ready again.")
        goto("nowhere")

        label("fix")
        player(ChatAnim.ASKING, "What was I doing again?")
        npc(ChatAnim.ANGRY, "If ye know what is good for ye, yer off to fix the cannon!")
        player(ChatAnim.ASKING, "How was I going to do that again?")
        npc(ChatAnim.ANNOYED, "By replacing the broken barrel with a new one! Hop to it ${p.lad()}, the salt air is clearly eatin' into yer brains!")
        goto("nowhere")

        label("fixed")
        player(ChatAnim.NEUTRAL, "Cap'n I...")
        npc(ChatAnim.ASKING, "Have ye fixed the cannon yet, yes or no.")
        player(ChatAnim.NEUTRAL, "Yes.")
        exec { player, _ -> CabinFever.setStage(player, SHOOT_CREW) }
        npc(ChatAnim.HAPPY, "Ye did? Great!")
        npc(ChatAnim.NEUTRAL, "Now ye can give those pirates a good shot across their bows.")
        goto("howto")

        label("shoot")
        npc(ChatAnim.ASKING, "I can guess from the lack of an explosion that ye haven't fired the cannon yet, correct?")
        player(ChatAnim.HALF_GUILTY, "Well, not as such no.")
        npc(ChatAnim.ASKING, "And I'll bet ye want a quick recap of how to do it, correct?")
        player(ChatAnim.NEUTRAL, "That would help to be honest.")
            goto("howto")
        label("howto")
        npc(ChatAnim.NEUTRAL, "Ye'll need to load the cannon, and if ye get it wrong the barrel will blow, and ye'll need to start again.")
        npc(ChatAnim.NEUTRAL, "First, ye take some powder from the powder keg.")
        npc(ChatAnim.NEUTRAL, "Then ye use a ramrod from the gun locker on the powder to tamp the charge.")
        npc(ChatAnim.NEUTRAL, "Then ye use a canister round on the cannon.")
        npc(ChatAnim.NEUTRAL, "Finally ye use some fuse on the cannon, and light it like ye did the fuse on the barrel earlier.")
        npc(ChatAnim.NEUTRAL, "Then, ye'll need to use the ramrod on the cannon to clean it out for the next shot.")
        exec { player, _ -> if (stage(player) == SHOOT_CREW && getAttribute(player, "cabinfever:recap", false)) loadLabel(player, "recap-end"); setAttribute(player, "cabinfever:recap", true) }
        npc(ChatAnim.ASKING, "Ye got all that?")
        player(ChatAnim.NEUTRAL, "Yes, but if I forget I'll come and ask you.")
        npc(ChatAnim.ROLLING_EYES, "And te think this was all I could get te help...")
        goto("nowhere")
        label("recap-end")
        npc(ChatAnim.ASKING, "Ye got all that this time?")
        player(ChatAnim.HAPPY, "Aye Cap'n!")
        npc(ChatAnim.ANGRY, "Yer still not a pirate, so cut that out!")
        goto("nowhere")

        label("shot")
        player(ChatAnim.HAPPY, "Well, that seems to have showed them Cap'n!")
        npc(ChatAnim.HAPPY, "Great! This ordeal will soon be over!")
        player(ChatAnim.HAPPY, "Aye Cap'n, we'll beat these pirates yet!")
        npc(ChatAnim.ASKING, "Pirates?")
        npc(ChatAnim.NEUTRAL, "Yes, that ordeal too!")
        exec { player, _ -> CabinFever.setStage(player, SINK) }
        npc(ChatAnim.NEUTRAL, "Now ${p.lad()}, we'll send them to the bottom of the sea.")
        player(ChatAnim.ASKING, "How?")
        npc(ChatAnim.NEUTRAL, "Well, ye'll shoot holes in their hull with the cannon.")
        npc(ChatAnim.NEUTRAL, "Essentially ye do what ye just did, but use a cannonball from the gun locker in the hold instead of the canister rounds.")
        player(ChatAnim.HAPPY, "Arr! I'll sink them scurvy dogs!")
        npc(ChatAnim.ROLLING_EYES, "Again with the 'Arr!'...")
        npc(ChatAnim.NEUTRAL, "Give it three tries and see if they sink, that many holes should do it.")
        goto("nowhere")

        label("sink")
        player(ChatAnim.NEUTRAL, "Cap'n, I know I need to load and fire the cannon at the enemy ship...")
        npc(ChatAnim.ASKING, "Aye ${p.lad()}?")
        player(ChatAnim.NEUTRAL, "and I know I do this by adding powder to the cannon, tamping the charge with a ramrod, adding a cannonball, adding some fuse and then lighting it...")
        npc(ChatAnim.ASKING, "Aye ${p.lad()}?")
        player(ChatAnim.NEUTRAL, "And I also remembered your warning about cleaning the barrel after every shot to avoid the cannon exploding...")
        npc(ChatAnim.ASKING, "Aye ${p.lad()}?")
        player(ChatAnim.HALF_GUILTY, "But I've forgotten how many times I'm supposed to shoot the enemy ship...")
        npc(ChatAnim.FURIOUS, "Three! Three times ${p.lad()}! Three! One more than two, one less than four! Got it!")
        player(ChatAnim.SAD, "There is no need to shout...")
        goto("nowhere")

        label("sunk")
        npc(ChatAnim.HAPPY, "Ye've done it ${p.lad()}! They're sunk now!")
        npc(ChatAnim.HAPPY, "Let's head to the island!")
        exec { player, _ -> CabinFeverBattle.landAtMos(player) }
        goto("nowhere")

        label("nowhere")
    }
}

/** The third hole: Bill's cheer, then the island. */
class BillSunkDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        npc(ChatAnim.HAPPY, "Ye've done it ${p.lad()}! They're sunk now!")
        npc(ChatAnim.HAPPY, "Let's head to the island!")
        exec { player, _ -> CabinFeverBattle.landAtMos(player) }
    }
}

/** Bill's Return-Home option on deck. */
class BillReturnHomeDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.ASKING, "Err, Cap'n, can we go back to port?")
        npc(ChatAnim.AMAZED, "Go back?")
        npc(ChatAnim.ANNOYED, "Got a little scared now have we?")
        player(ChatAnim.HALF_GUILTY, "It's not that, I just need to grab something from the bank, that's all...")
        npc(ChatAnim.ROLLING_EYES, "A likely story.")
        npc(ChatAnim.ASKING, "Are ye sure ye can't get by without it?")
        options(
            DialogueOption("back", "No, I need to go back now."),
            DialogueOption("try", "I'll try..."),
        )
        label("back")
        npc(ChatAnim.ROLLING_EYES, "I thought as much.")
        exec { player, _ -> CabinFeverBattle.backToPortFaded(player) }
        goto("nowhere")
        label("try")
        npc(ChatAnim.HAPPY, "That's the spirit!")
        goto("nowhere")
        label("nowhere")
    }
}

/** Bill's greeting when the player sails out again after leaving the battle. */
class BillBackAtSeaDialogue : DialogueLabeller() {
    override fun addConversation() {
        val p = player!!
        exec { player, _ ->
            loadLabel(player, when (stage(player)) {
                SAILED -> "cannon"
                SABOTAGED, REPAIR_HULL -> "holes"
                HULL_REPAIRED, PLUNDER -> "plunder"
                PLUNDERED, FIX_CANNON, CANNON_FIXED -> "fix"
                SHOOT_CREW, CREW_SHOT -> "crew"
                else -> "sink"
            })
        }
        label("cannon")
        npc(ChatAnim.ANNOYED, "One look at the enemy and ye run away.")
        npc(ChatAnim.ANGRY, "Get over there and take out their cannon before I throw ye there me self.")
        goto("nowhere")
        label("holes")
        npc(ChatAnim.NEUTRAL, "Looks like they haven't been back to port to get that cannon fixed, which is lucky.")
        npc(ChatAnim.ANGRY, "Get below and fix the holes in the hull pronto, or we'll sink before they have a chance te kill us!")
        goto("nowhere")
        label("plunder")
        npc(ChatAnim.ANNOYED, "When yer quite done runnin' away ${p.lad()} ye've got a load of plunder to be grabbin'!")
        goto("nowhere")
        label("fix")
        npc(ChatAnim.ASKING, "Have ye sorted out the cannon yet?")
        player(ChatAnim.HALF_GUILTY, "Not yet.")
        npc(ChatAnim.ANGRY, "Then hop to it ${p.lad()}!")
        goto("nowhere")
        label("crew")
        npc(ChatAnim.ASKING, "We were on the home stretch ${p.lad()} why did we turn back?")
        npc(ChatAnim.NEUTRAL, "Never mind, just go shoot the pirates and let's press on.")
        goto("nowhere")
        label("sink")
        npc(ChatAnim.NEUTRAL, "Were almost there! Just hole their hull and we'll be able to make it past. Get to it!")
        goto("nowhere")
        label("nowhere")
    }
}

/** A Mos Le'Harmless trader to someone without the Book o' piracy (OSRS Transcript:Smith, "Without Book o' Piracy"). */
class PirateWithoutBookDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.HAPPY, "Hello!")
        npc(ChatAnim.NEUTRAL, "Arr? Be ye wantin' te go on account with our gang o' fillibusters?")
        npc(ChatAnim.NEUTRAL, "The powder monkey be takin' a caulk after gettin' rowdy on bumboo, so there be plenty of room for ye.")
        player(ChatAnim.HALF_THINKING, "Riiiiight...")
        player(ChatAnim.NEUTRAL, "I'll just be over here if you need me.")
    }
}

/** The enemy crew's eight lines (Transcript:Cabin Fever, "Talking to enemy pirates"). */
class EnemyPirateDialogue(private val which: Int) : DialogueLabeller() {
    override fun addConversation() {
        when (which % 8) {
            0 -> npc(ChatAnim.ANGRY, "Kill the squid-lovin' dog!")
            1 -> npc(ChatAnim.ANGRY, "I'll have ye guts fer garters!")
            2 -> npc(ChatAnim.ANGRY, "Kill the landlubber!")
            3 -> npc(ChatAnim.ANGRY, "Get off my ship!")
            4 -> npc(ChatAnim.ANGRY, "Te Davy-Jones locker with ye!")
            5 -> {
                npc(ChatAnim.FRIENDLY, "Fancy a crumpet?")
                player(ChatAnim.ASKING, "What?")
                npc(ChatAnim.HALF_GUILTY, "Sorry, I mean...")
                npc(ChatAnim.ANGRY, "Arr! Run him through sez I!")
            }
            6 -> npc(ChatAnim.ANGRY, "I'm gonna kill ye!")
            else -> npc(ChatAnim.ANGRY, "Prepare te die!")
        }
    }
}
