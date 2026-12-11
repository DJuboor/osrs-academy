package content.quest.tailoftwocats

import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.music.MusicEntry
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics

/** Unlock a music track by its cache name. */
fun unlockTrack(player: Player, name: String) {
    MusicEntry.getSongs().values.firstOrNull { it.name.equals(name, true) }?.let { player.musicPlayer.unlock(it.id) }
}

private const val BOB = 2635
private const val BOB_HOLIDAY = 2636
private const val SPHINX = 2637
private const val NEITE = 2638
private const val NEITE_HOLIDAY = 2646
private const val ROBERT = 2639
private const val ODYSSEUS = 2640
private const val DRAGONKIN = 2641
private const val KBD = 2642
private const val NOOB = 2643
private const val CARPET_CATS = 2644
private const val TRAWLER_CATS = 2645

private const val SUMMON_GFX = 86            // the puff an NPC appears in
private const val BOB_HYPNOTISED = 2674      // Bob's chat head under the Sphinx's influence
private const val PANTHER_READY = 2668
private const val PANTHER_POUNCE = 2669
private const val PANTHER_DEATH = 2670
private const val DRAGONKIN_READY = 2688
private const val DRAGONKIN_DEATH = 2687
private const val ROBERT_KNEEL = 2696
private const val BOW_SHOOT = 426
private const val ARROW = 10                 // an arrow in flight
private const val DRAGONFIRE = 393           // the King Black Dragon's fire, the dragonkin's breath
private const val KBD_BREATH = 81
private const val DEATH = 836
private const val CATS_FLY = 2672
private const val CATS_TRAWLER = 2671
private const val CATS_LOVE = 2673

/**
 * The Sphinx hypnotises Bob in the desert north of Sophanem; his memory is the dragonkin castle (region 7494, the
 * cache's own map of it), where Robert the Strong and Odysseus fight a dragonkin. Then Neite is summoned and Bob
 * leaves you his chores. Lines are the transcript's; staging follows the OSRS wiki's description of the cutscene.
 */
class SphinxMemoryCutscene(player: Player) : Cutscene(player) {
    private val cat = ATailOfTwoCats.catHead(player)
    private val desert = 13100
    private val castle = 7494

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(desert)
        desertCast(false)
    }

    private fun desertCast(withBob: Boolean) {
        addNPC(SPHINX, 47, 34, Direction.SOUTH)
        addNPC(cat, 46, 30, Direction.NORTH)
        if (withBob) addNPC(BOB, 48, 31, Direction.NORTH)
    }

    private fun bobHead() = animateInterface(player, 241 + 0, 2, BOB_HYPNOTISED)

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(6) }
            1 -> { teleport(player, 47, 30); player.faceLocation(base.transform(48, 34, 0)); timedUpdate(2) }
            2 -> { fadeFromBlack(); moveCamera(43, 26, 500); rotateCamera(48, 33, 200); timedUpdate(5) }
            3 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "Quiet please.... I shall summon Bob.")
            4 -> {
                addNPC(BOB, 48, 31, Direction.NORTH)
                getNPC(BOB)?.graphics(Graphics(SUMMON_GFX))
                timedUpdate(3)
            }
            5 -> dialogueUpdate(BOB, FacialExpression.AMAZED, "What..? What happened?")
            6 -> dialogueUpdate(BOB, FacialExpression.SAD, "I was eating a particularly nice piece of tuna.")
            7 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "Greetings Bob.")
            8 -> dialogueUpdate(BOB, FacialExpression.HAPPY, "Oh, hi there Sphinx.")
            9 -> { getNPC(BOB)?.faceLocation(player.location); dialogueUpdate(BOB, FacialExpression.ASKING, "Hi there ${player.username}, what's going on?") }
            10 -> { getNPC(BOB)?.faceLocation(base.transform(48, 34, 0)); dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "I have brought you here to find out who you really are.") }
            11 -> dialogueUpdate(BOB, FacialExpression.ASKING, "So you buy this Robert the Strong stuff?")
            12 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "I have long suspected that your appearance as an ordinary cat belies your true nature.")
            13 -> dialogueUpdate(BOB, FacialExpression.ANNOYED, "Hey! I'm just this cat, you know?")
            14 -> { moveCamera(46, 29, 300, 3); rotateCamera(48, 33, 220, 3); dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "Look into my eyes.") }
            15 -> dialogueUpdate(BOB, FacialExpression.ROLLING_EYES, "Sure... whatever.")
            16 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "You are now under my influence.")
            17 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "Let's start with something simple. What is your name?")
            18 -> { dialogueUpdate(BOB, FacialExpression.SLEEPING, "My name is Bob."); bobHead() }
            19 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "Good. Are you or have you ever been called Robert the Strong?")
            20 -> { dialogueUpdate(BOB, FacialExpression.SLEEPING, "I... I don't know."); bobHead() }
            21 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "Think back to your earliest memories.")
            22 -> { dialogueUpdate(BOB, FacialExpression.SLEEPING, "I see a big cat..."); bobHead() }
            23 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "Where are you now?")
            24 -> { dialogueUpdate(BOB, FacialExpression.SLEEPING, "I am in front of a dark tower... the cat is called Odysseus."); bobHead() }
            25 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "What is your name?")
            26 -> { dialogueUpdate(BOB, FacialExpression.SLEEPING, "My name is Robert."); bobHead() }
            27 -> { dialogueUpdate(BOB, FacialExpression.SLEEPING, "I am walking towards the tower..."); bobHead() }
            // the memory: the dragonkin castle
            28 -> { dialogueClose(); fadeToBlack(); timedUpdate(6) }
            29 -> {
                loadRegion(castle)
                addNPC(ROBERT, 34, 20, Direction.NORTH)
                addNPC(ODYSSEUS, 35, 20, Direction.NORTH)
                addNPC(DRAGONKIN, 34, 33, Direction.SOUTH)
                teleport(player, 26, 16)
                unlockTrack(player, "Strange Place")
                timedUpdate(2)
            }
            30 -> { fadeFromBlack(); moveCamera(30, 14, 700); rotateCamera(34, 33, 400); timedUpdate(5) }
            31 -> { moveCamera(28, 22, 500, 2); rotateCamera(34, 24, 250, 2); dialogueUpdate(ROBERT, FacialExpression.ANGRY, "Come, Odysseus!") }
            32 -> {
                dialogueClose()
                getNPC(ROBERT)?.let { move(it, 34, 27) }
                getNPC(ODYSSEUS)?.let { move(it, 35, 28) }
                moveCamera(30, 24, 450, 2); rotateCamera(34, 31, 250, 2)
                timedUpdate(8)
            }
            33 -> {
                getNPC(DRAGONKIN)?.animate(Animation(DRAGONKIN_READY))
                getNPC(ODYSSEUS)?.animate(Animation(PANTHER_READY))
                dialogueUpdate(DRAGONKIN, FacialExpression.ANGRY, "Hesente!")
            }
            34 -> {
                dialogueClose()
                val dk = getNPC(DRAGONKIN); val od = getNPC(ODYSSEUS); val rob = getNPC(ROBERT)
                od?.animate(Animation(PANTHER_POUNCE))
                if (rob != null && dk != null) { rob.faceLocation(dk.location); rob.animate(Animation(BOW_SHOOT)); spawnProjectile(rob, dk, ARROW) }
                if (dk != null && od != null) { dk.faceLocation(od.location); dk.animate(Animation(DRAGONKIN_READY)); spawnProjectile(dk, od, DRAGONFIRE) }
                timedUpdate(4)
            }
            35 -> {
                val dk = getNPC(DRAGONKIN); val rob = getNPC(ROBERT)
                if (rob != null && dk != null) { rob.animate(Animation(BOW_SHOOT)); spawnProjectile(rob, dk, ARROW); spawnProjectile(dk, rob, DRAGONFIRE) }
                getNPC(ODYSSEUS)?.animate(Animation(PANTHER_POUNCE))
                timedUpdate(4)
            }
            36 -> { getNPC(ODYSSEUS)?.animate(Animation(PANTHER_DEATH)); timedUpdate(4) }
            37 -> {
                val dk = getNPC(DRAGONKIN); val rob = getNPC(ROBERT)
                if (rob != null && dk != null) { dk.faceLocation(rob.location); spawnProjectile(dk, rob, DRAGONFIRE) }
                rob?.animate(Animation(ROBERT_KNEEL))
                moveCamera(31, 25, 350, 3); rotateCamera(34, 28, 200, 3)
                timedUpdate(4)
            }
            38 -> dialogueUpdate(DRAGONKIN, FacialExpression.ANGRY, "Crasortius!")
            39 -> { dialogueClose(); getNPC(ROBERT)?.animate(Animation(-1)); timedUpdate(2) }
            40 -> dialogueUpdate(ROBERT, FacialExpression.FURIOUS, "Never!")
            41 -> {
                dialogueClose()
                val dk = getNPC(DRAGONKIN); val rob = getNPC(ROBERT)
                if (rob != null && dk != null) { rob.animate(Animation(BOW_SHOOT)); spawnProjectile(rob, dk, ARROW) }
                timedUpdate(3)
            }
            42 -> {
                val dk = getNPC(DRAGONKIN); val rob = getNPC(ROBERT)
                if (rob != null && dk != null) { rob.animate(Animation(BOW_SHOOT)); spawnProjectile(rob, dk, ARROW) }
                timedUpdate(2)
            }
            43 -> { getNPC(DRAGONKIN)?.animate(Animation(DRAGONKIN_DEATH)); timedUpdate(6) }
            // back in the desert
            44 -> { fadeToBlack(); timedUpdate(6) }
            45 -> {
                loadRegion(desert)
                desertCast(true)
                teleport(player, 47, 30)
                player.faceLocation(base.transform(48, 34, 0))
                timedUpdate(2)
            }
            46 -> { fadeFromBlack(); moveCamera(43, 26, 500); rotateCamera(48, 33, 200); timedUpdate(4) }
            47 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "You are no longer under my influence.")
            48 -> dialogueUpdate(cat, FacialExpression.AMAZED, "Wow Bob! You really are Robert the Strong!")
            49 -> dialogueUpdate(BOB, FacialExpression.AMAZED, "I am?")
            50 -> dialogueUpdate(cat, FacialExpression.HAPPY, "Yes! When you were hypnotised you told us of when you defeated a dragonkin!")
            51 -> dialogueUpdate(BOB, FacialExpression.AMAZED, "I did?")
            52 -> dialogueUpdate(cat, FacialExpression.HAPPY, "Yes! How can Neite refuse you now!")
            53 -> dialogueUpdate(BOB, FacialExpression.ASKING, "Really?")
            54 -> dialogueUpdate(cat, FacialExpression.HAPPY, "Sphinx, summon Neite please!")
            55 -> dialogueUpdate(SPHINX, FacialExpression.ANNOYED, "There are more important matters than match making.")
            56 -> dialogueUpdate(cat, FacialExpression.ANGRY, "That can wait! Bob has been love sick, we have to tell Neite!")
            57 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "Very well! I shall summon Neite!")
            58 -> {
                dialogueClose()
                addNPC(NEITE, 49, 31, Direction.WEST)
                getNPC(NEITE)?.graphics(Graphics(SUMMON_GFX))
                timedUpdate(3)
            }
            59 -> dialogueUpdate(NEITE, FacialExpression.ANNOYED, "Oh... furballs!")
            60 -> dialogueUpdate(cat, FacialExpression.HAPPY, "Hi Neite!")
            61 -> dialogueUpdate(NEITE, FacialExpression.NEUTRAL, "Hello, to what do I owe this pleasure?")
            62 -> dialogueUpdate(cat, FacialExpression.HAPPY, "Bob is Robert the Strong!")
            63 -> dialogueUpdate(NEITE, FacialExpression.THINKING, "What are you talking about?")
            64 -> dialogueUpdate(cat, FacialExpression.NEUTRAL, "The Sphinx hypnotised Bob. Bob told us about when he was Robert the Strong fighting dragonkin.")
            65 -> dialogueUpdate(NEITE, FacialExpression.SUSPICIOUS, "So you're supposed to be Robert the Strong?")
            66 -> dialogueUpdate(BOB, FacialExpression.NEUTRAL, "So they tell me.")
            67 -> dialogueUpdate(NEITE, FacialExpression.ANNOYED, "Hmph.")
            68 -> dialogueUpdate(SPHINX, FacialExpression.NEUTRAL, "For too long I have ignored the fact that there is a mark of power on Bob. Under my influence Bob was able to recall memories that had remained hidden until now. It proves he is, or was, Robert the Strong.")
            69 -> dialogueUpdate(NEITE, FacialExpression.AMAZED, "Wow.")
            70 -> { getNPC(NEITE)?.let { move(it, 49, 32) }; dialogueUpdate(NEITE, FacialExpression.HAPPY, "Come here you.") }
            71 -> { getNPC(NEITE)?.faceLocation(getNPC(BOB)?.location); dialogueUpdate(NEITE, FacialExpression.HAPPY, "(Neite whispers in Bob's ear.)") }
            72 -> { getNPC(BOB)?.animate(Animation(CATS_LOVE)); dialogueUpdate(BOB, FacialExpression.AMAZED, "Neite!") }
            73 -> dialogueUpdate(BOB, FacialExpression.HAPPY, "Of course kitten.")
            74 -> { getNPC(BOB)?.faceLocation(player.location); dialogueUpdate(BOB, FacialExpression.ASKING, "Hey ${player.username}, could you do me a favour?") }
            75 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "Of course.")
            76 -> dialogueUpdate(BOB, FacialExpression.NEUTRAL, "Myself and Neite are going away for a few days. Could you look after Unferth for me whilst I'm away?")
            77 -> playerDialogueUpdate(FacialExpression.HALF_GUILTY, "Er... sure.")
            78 -> dialogueUpdate(BOB, FacialExpression.HAPPY, "I'll give you a list of what needs doing.")
            79 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "OK, no problem Bob.")
            80 -> end {
                TwoCatsListeners.giveChores(player)
                openDialogue(player, SphinxTeleportDialogue())
            }
        }
    }
}

/**
 * Bob and Neite's holiday, after Unferth is cured: the borrowed carpet over Sophanem, the King Black Dragon's lair,
 * lost over the pyramids, and the Fishing Trawler's deck. Ends in front of Unferth's house.
 */
class HolidayCutscene(player: Player) : Cutscene(player) {
    private val sophanem = 13099
    private val kbd = 9033
    private val trawler = 8011

    override fun setup() {
        setExit(TwoCatsListeners.UNFERTH_DOOR)
        loadRegion(sophanem)
        addNPC(CARPET_CATS, 30, 30, Direction.NORTH)
    }

    private fun carpet(x: Int, y: Int) {
        getNPC(CARPET_CATS)?.let { it.animate(Animation(CATS_FLY)); move(it, x, y) }
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(6) }
            1 -> { teleport(player, 24, 24); unlockTrack(player, "Bob's on Holiday"); timedUpdate(2) }
            2 -> { fadeFromBlack(); moveCamera(26, 22, 900); rotateCamera(30, 32, 300); carpet(30, 38); timedUpdate(4) }
            3 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.ASKING, "Where do we turn here?")
            4 -> dialogueUpdate(NEITE_HOLIDAY, FacialExpression.THINKING, "North... I think.")
            5 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.ANNOYED, "You think?!")
            6 -> dialogueUpdate(NEITE_HOLIDAY, FacialExpression.ANNOYED, "Yes: north.")
            7 -> { carpet(32, 46); dialogueUpdate(NEITE_HOLIDAY, FacialExpression.AFRAID, "Slow down!") }
            8 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.ASKING, "For what?")
            9 -> dialogueUpdate(NEITE_HOLIDAY, FacialExpression.AFRAID, "That camel!")
            10 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.AMAZED, "What camel?!")
            // the King Black Dragon
            11 -> { dialogueClose(); fadeToBlack(); timedUpdate(6) }
            12 -> {
                loadRegion(kbd)
                addNPC(KBD, 33, 26, Direction.SOUTH)
                addNPC(BOB_HOLIDAY, 33, 20, Direction.NORTH)
                addNPC(NEITE_HOLIDAY, 34, 19, Direction.NORTH)
                teleport(player, 27, 14)
                timedUpdate(2)
            }
            13 -> { fadeFromBlack(); moveCamera(30, 15, 600); rotateCamera(33, 24, 300); timedUpdate(4) }
            14 -> dialogueUpdate(NEITE_HOLIDAY, FacialExpression.WORRIED, "Are you sure this is a good idea?")
            15 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.HAPPY, "Yeh, the old King and I go way back.")
            16 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.HAPPY, "Hey old King! How's things?")
            17 -> dialogueUpdate(KBD, FacialExpression.NEUTRAL, "Same as always: adventurers trying to kill me.")
            18 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.NEUTRAL, "There, there, could be worse!")
            19 -> dialogueUpdate(KBD, FacialExpression.NEUTRAL, "I guess... one moment...")
            20 -> {
                dialogueClose()
                addNPC(NOOB, 38, 22, Direction.WEST)
                getNPC(NOOB)?.let { sendChat(it, "Lolz die noob!") }
                timedUpdate(3)
            }
            21 -> {
                val dragon = getNPC(KBD); val noob = getNPC(NOOB)
                if (dragon != null && noob != null) { dragon.faceLocation(noob.location); dragon.animate(Animation(KBD_BREATH)); spawnProjectile(dragon, noob, DRAGONFIRE) }
                timedUpdate(3)
            }
            22 -> { getNPC(NOOB)?.animate(Animation(DEATH)); timedUpdate(4) }
            23 -> { getNPC(NOOB)?.clear(); getNPC(KBD)?.faceLocation(getNPC(BOB_HOLIDAY)?.location); dialogueUpdate(KBD, FacialExpression.NEUTRAL, "See what I mean?") }
            24 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.LAUGH, "Mate! You need a new line of work!")
            // lost over Sophanem
            25 -> { dialogueClose(); fadeToBlack(); timedUpdate(6) }
            26 -> {
                loadRegion(sophanem)
                addNPC(CARPET_CATS, 20, 20, Direction.EAST)
                teleport(player, 24, 24)
                timedUpdate(2)
            }
            27 -> { fadeFromBlack(); moveCamera(16, 30, 900); rotateCamera(30, 26, 300); carpet(34, 22); timedUpdate(3) }
            28 -> dialogueUpdate(NEITE_HOLIDAY, FacialExpression.ANNOYED, "I said left at the camel!")
            29 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.AMAZED, "What camel?!")
            30 -> { carpet(44, 30); dialogueUpdate(NEITE_HOLIDAY, FacialExpression.AFRAID, "You're too close to the pyramid!") }
            31 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.ANGRY, "Do you want to drive?!")
            32 -> dialogueUpdate(NEITE_HOLIDAY, FacialExpression.SAD, "I think we're lost.")
            33 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.NEUTRAL, "No, I know where I'm going.")
            34 -> { carpet(40, 42); dialogueUpdate(NEITE_HOLIDAY, FacialExpression.ASKING, "Are we there yet?") }
            35 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.NEUTRAL, "No.")
            36 -> dialogueUpdate(NEITE_HOLIDAY, FacialExpression.ASKING, "Are we there yet?")
            37 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.ANGRY, "No!")
            // at sea, on the trawler
            38 -> { dialogueClose(); fadeToBlack(); timedUpdate(6) }
            39 -> {
                loadRegion(trawler)
                addNPC(TRAWLER_CATS, 36, 26, Direction.WEST)
                teleport(player, 36, 22)
                timedUpdate(2)
            }
            40 -> {
                fadeFromBlack(); moveCamera(31, 22, 500); rotateCamera(36, 26, 250)
                getNPC(TRAWLER_CATS)?.animate(Animation(CATS_TRAWLER))
                timedUpdate(4)
            }
            41 -> dialogueUpdate(BOB_HOLIDAY, FacialExpression.HAPPY, "I'm the King of Gielinor!")
            42 -> { dialogueClose(); timedUpdate(3) }
            43 -> end {
                ATailOfTwoCats.setStage(player, ATailOfTwoCats.HOLIDAY_SEEN)
                sendPlayerDialogue(player, "Phew!")
            }
        }
    }
}
