package content.quest.deathtothedorgeshuun

import content.data.Quests
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.REVIVED
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_IN_CELLAR
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.game.world.map.RegionManager
import org.rs09.consts.Sounds

/** The quest's four cutscenes and the flashback, played in copies of the places they happen in. */
object DttdCutscenes {
    const val JUNA = 2023
    const val ZANIK_UNMARKED = 4322
    const val ZANIK_BOWL = 4323
    const val ZANIK_GLOWING = 4324
    const val HAM_MEMBER = 4327
    const val SIGMUND = 4328
    const val DEACON = 4329
    const val JOHANHUS = 4330
    const val URTAG = 5858
    const val JUNA_REGION = 12948
    const val STORE_REGION = 10321
    const val MINES_REGION = 13206
    // the quest's own jingles (OSRS's names for them)
    const val FIRST_SUNSHINE = 103
    const val ZANIKS_THEME = 27
    const val ZANIK_LIVES_AGAIN = 202
    const val SIGMUNDS_PLAN = 13
    const val DRINK_ANIM = 5996 // dttd_zanik_tog_drink_from_bowl
    const val PAIN_ANIM = 4205 // dttd_zanik_drunk_tog_in_pain
    const val BOWL_GFX = 692 // dttd_bowl_magic
    const val ZANIK_BODY_LOC = 15709 // dttd_zanik_revival
    const val REVIVAL_ANIM = 4219
    const val TOAST_ANIM = 4209 // dttd_ham_meeting_toasting
    val JUNA_EXIT: Location = Location.create(3251, 9516, 2)
    val MINES_EXIT: Location = Location.create(3315, 9614, 0)

    private fun pause(player: Player, paused: Boolean) { DttdZanik.current(player)?.waiting = paused }

    fun sun(player: Player) { pause(player, true); SunCutscene(player).start() }
    fun story(player: Player) { pause(player, true); StoryCutscene(player).start() }
    fun revival(player: Player) = RevivalCutscene(player).start()
    fun finale(player: Player) = FinaleCutscene(player).start()

    /** Walking out of the castle: the camera rises into the sky over Lumbridge. */
    class SunCutscene(player: Player) : Cutscene(player) {
        private val x = player.location.x and 63
        private val y = player.location.y and 63
        override fun setup() {
            setExit(player.location)
            loadRegion(player.location.regionId)
            addNPC(DttdZanik.FOLLOWER, x + 1, y, Direction.NORTH)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { teleport(player, x, y); moveCamera(x, y - 6, 400, 100); rotateCamera(x, y + 2, 300, 100); timedUpdate(2) }
                1 -> { playJingle(player, FIRST_SUNSHINE); moveCamera(x, y - 12, 1600, 3); rotateCamera(x, y + 20, 2400, 3); timedUpdate(5) }
                2 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "So this is the surface!")
                3 -> dialogueUpdate(Z, FacialExpression.OLD_NORMAL, "What's that? The giant light?")
                4 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "That's the sun.")
                5 -> dialogueUpdate(Z, FacialExpression.OLD_DISTRESSED, "It's so bright! I can't look at it!")
                6 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "But it's amazing to think that there's nothing above me. Just the sun and the air and empty space, forever...")
                7 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "For generations my people have lived with rock over our heads. But now I can see the sky!")
                8 -> end(fade = false) {
                    // seen once it has been seen to its end: a log-out in the middle ends it without this, and it plays again
                    DeathToTheDorgeshuun.setVb(player, DeathToTheDorgeshuun.VB_SUN, 1)
                    runTask(player, 2) { pause(player, false) } // back in Lumbridge first: from the copy she would find you far from home
                }
            }
        }
    }

    /** Zanik's story: how the Tears of Guthix marked her in Juna's cave. */
    class StoryCutscene(player: Player) : Cutscene(player) {
        override fun setup() {
            setExit(player.location)
            loadRegion(JUNA_REGION)
            addNPC(ZANIK_UNMARKED, 50, 44, Direction.EAST, 2)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> { teleport(player, 46, 49, 2); timedUpdate(1) }
                2 -> { fadeFromBlack(); playJingle(player, ZANIKS_THEME); moveCamera(48, 40, 500, 100); rotateCamera(52, 44, 300, 100); timedUpdate(3) }
                3 -> dialogueUpdate("It was about the same time the passage to the surface opened up. I was visiting Juna, the Story-Snake. She likes to hear of my adventures and she sometimes lets me drink the Tears of Guthix.")
                4 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "...And when they opened up the giant frog's stomach they found all the missing silver, and Mistag's brooch!")
                5 -> { junaTail(player, 2055); dialogueUpdate(JUNA, FacialExpression.OLD_NORMAL, "Your stories have entertained me. I will let you into the cave for a short time.") }
                6 -> { getNPC(ZANIK_UNMARKED)?.transform(ZANIK_BOWL); move(getNPC(ZANIK_UNMARKED)!!, 55, 44); timedUpdate(4) }
                7 -> dialogueUpdate("I collected the tears like I had before...")
                8 -> {
                    getNPC(ZANIK_UNMARKED)?.let { animate(it, Animation(DRINK_ANIM)); playAudio(player, Sounds.DTTD_DRINK_1085) }
                    dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "I hope I get ranging XP!")
                }
                9 -> {
                    getNPC(ZANIK_UNMARKED)?.let { it.transform(ZANIK_GLOWING); visualize(it, PAIN_ANIM, BOWL_GFX) } // the bowl falls from her hands, and the mark burns
                    playAudio(player, Sounds.DTTD_BRANDING_1089)
                    shakeCamera(core.api.utils.CameraShakeType.TRUCK, 0, 4, 128, 4)
                    dialogueUpdate(Z, FacialExpression.OLD_DISTRESSED, "Aaaah!")
                }
                10 -> { resetCamera(); moveCamera(50, 40, 500, 100); rotateCamera(54, 44, 300, 100); dialogueUpdate(Z, FacialExpression.OLD_DISTRESSED, "What -- what's happening?") }
                11 -> dialogueUpdate(JUNA, FacialExpression.OLD_NORMAL, "It is not normal for the Tears to have that effect.")
                12 -> dialogueUpdate(Z, FacialExpression.OLD_DISTRESSED, "I know! What happened?")
                13 -> dialogueUpdate(JUNA, FacialExpression.OLD_NORMAL, "It is a sign. The power of the Tears has marked you for a special purpose.")
                14 -> dialogueUpdate(JUNA, FacialExpression.OLD_NORMAL, "I cannot tell you more now. That mark will soon fade, but someday it will glow again, and on that day you should return to me so that I can tell you more about your destiny.")
                15 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "Wow...")
                16 -> end {
                    pause(player, false)
                    DttdZanik.open(player, "story_end")
                }
            }
        }
    }

    /** Twenty tears: Juna brings Zanik back, and Zanik remembers what she heard at the meeting room door. */
    class RevivalCutscene(player: Player) : Cutscene(player) {
        override fun setup() {
            setExit(JUNA_EXIT)
            loadRegion(JUNA_REGION)
            addScenery(ZANIK_BODY_LOC, base.transform(49, 42, 2), 0, 10) // three tiles square, with her in its middle
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { teleport(player, 51, 45, 2); moveCamera(47, 40, 450, 100); rotateCamera(51, 44, 300, 100); sendMessage(player, "You have collected twenty tears."); timedUpdate(1) }
                1 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "I have the Tears.")
                2 -> dialogueUpdate(JUNA, FacialExpression.OLD_NORMAL, "Then I will call upon their power.")
                3 -> { // she is lifted, glowing, and set down on her feet (300 cycles)
                    junaTail(player, 2055)
                    getObject(49, 42, 2)?.let { animateScenery(it, REVIVAL_ANIM) }
                    playAudio(player, Sounds.ZANIK_RESURRECTION_1095)
                    playJingle(player, ZANIK_LIVES_AGAIN)
                    rotateCamera(50, 43, 600, 3)
                    timedUpdate(10)
                }
                4 -> { getObject(49, 42, 2)?.let { removeScenery(it) }; addNPC(ZANIK_UNMARKED, 50, 43, Direction.NORTH, 2); rotateCamera(50, 43, 300, 3); dialogueUpdate(Z, FacialExpression.OLD_DISTRESSED, "Uuuhhh!") }
                5 -> dialogueUpdate(Z, FacialExpression.OLD_DISTRESSED, "Get off me, you monsters!")
                6 -> dialogueUpdate(Z, FacialExpression.OLD_DISTRESSED, "What are you doing? Noo! Don't kill me! ${player.username}, help me!")
                7 -> dialogueUpdate(Z, FacialExpression.OLD_NORMAL, "Oh!")
                8 -> dialogueUpdate(Z, FacialExpression.OLD_SAD, "They killed me, didn't they, ${player.username}?")
                9 -> playerDialogueUpdate(FacialExpression.SAD, "Yes.")
                10 -> dialogueUpdate(Z, FacialExpression.OLD_NORMAL, "Then what am I doing here?")
                11 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "Juna brought you back from the dead.")
                12 -> dialogueUpdate(JUNA, FacialExpression.OLD_NORMAL, "Listen to me, Zanik. You are marked for a special purpose, and you have been granted new life so that you can carry it out. Your destiny is to lead all goblins into a new age.")
                13 -> dialogueUpdate(Z, FacialExpression.OLD_NORMAL, "But what does that mean?")
                14 -> dialogueUpdate(JUNA, FacialExpression.OLD_NORMAL, "Someday you will know. But today you must hurry to foil the plot that even now threatens your home!")
                15 -> dialogueUpdate(Z, FacialExpression.OLD_DISTRESSED, "The plot! ${player.username}, I've got to tell you what I heard outside the meeting room!")
                16 -> end { FlashbackCutscene(player).start() }
            }
        }
    }

    /** What Zanik heard behind the double doors of the store rooms. */
    class FlashbackCutscene(player: Player) : Cutscene(player) {
        override fun setup() {
            setExit(JUNA_EXIT)
            loadRegion(STORE_REGION)
            addNPC(ZANIK_UNMARKED, 12, 19, Direction.NORTH)
            addNPC(SIGMUND, 10, 28, Direction.EAST)
            addNPC(JOHANHUS, 12, 30, Direction.SOUTH)
            addNPC(HAM_MEMBER, 13, 27, Direction.WEST)
            addNPC(DEACON, 10, 30, Direction.SOUTH_EAST)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> { teleport(player, 11, 19); timedUpdate(1) }
                2 -> { fadeFromBlack(); playJingle(player, SIGMUNDS_PLAN); moveCamera(9, 16, 500, 100); rotateCamera(11, 21, 300, 100); timedUpdate(3) }
                3 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "I can't hear anything.")
                4 -> dialogueUpdate(Z, FacialExpression.OLD_NORMAL, "Shh! I can hear them.")
                5 -> { moveCamera(8, 25, 500, 3); rotateCamera(11, 29, 300, 3); dialogueUpdate(SIGMUND, FacialExpression.EVIL_LAUGH, "Good news, brothers! Our tunnel from the water mill cellar has reached the cave goblin tunnels, and the last shipment of machinery is on its way from Keldagrim.") }
                6 -> dialogueUpdate(JOHANHUS, FacialExpression.NEUTRAL, "Do we have to deal with the dwarves? They may not exactly be monsters but they're still not human.")
                7 -> dialogueUpdate(HAM_MEMBER, FacialExpression.ANGRY, "If it wasn't for the King's tolerance of monsters, we humans would have a better industry than the dwarves!")
                8 -> dialogueUpdate(DEACON, FacialExpression.HAPPY, "Well said, brother!")
                9 -> dialogueUpdate(SIGMUND, FacialExpression.NEUTRAL, "I'll need to take some of the low-level members to help unload the machinery at the Lumbridge water mill.")
                10 -> dialogueUpdate(JOHANHUS, FacialExpression.NEUTRAL, "By all means. It's about time that lot made themselves useful.")
                11 -> dialogueUpdate(SIGMUND, FacialExpression.EVIL_LAUGH, "Soon the mighty River Lum will wash away those evil goblins forever!")
                12 -> dialogueUpdate(DEACON, FacialExpression.HAPPY, "Saradomin will surely bless us for destroying those abominations!")
                13 -> {
                    for (id in intArrayOf(SIGMUND, JOHANHUS, HAM_MEMBER, DEACON)) getNPC(id)?.let { it.sendChat("Death to the Dorgeshuun!"); animate(it, Animation(TOAST_ANIM)) }
                    dialogueUpdate("All: Death to the Dorgeshuun!")
                }
                14 -> end {
                    DeathToTheDorgeshuun.setStage(player, REVIVED)
                    DeathToTheDorgeshuun.setVb(player, VB_IN_CELLAR, 1)
                    sendMessage(player, "Zanik has gone back to the castle cellar to wait for you.")
                }
            }
        }
    }

    /** Through the tunnel to the mines: Ur-tag opens the city. */
    class FinaleCutscene(player: Player) : Cutscene(player) {
        override fun setup() {
            setExit(MINES_EXIT)
            loadRegion(MINES_REGION)
            addNPC(URTAG, 50, 15, Direction.SOUTH)
            addNPC(Z, 51, 12, Direction.NORTH)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "I'll show you the way through to the city. Wait till we tell Mistag about what happened!")
                1 -> { fadeToBlack(); timedUpdate(4) }
                2 -> { teleport(player, 50, 12); timedUpdate(1) }
                3 -> { fadeFromBlack(); moveCamera(46, 9, 450, 100); rotateCamera(50, 14, 300, 100); dialogueUpdate("<col=800000>~ ${player.username} and Zanik return victorious to the Dorgeshuun mine ~") }
                4 -> dialogueUpdate(URTAG, FacialExpression.OLD_NORMAL, "Welcome back, Zanik. What have you to report?")
                5 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "The city is safe! The HAM group was plotting against us, but we stopped them!")
                6 -> dialogueUpdate(URTAG, FacialExpression.OLD_NORMAL, "You stopped them this time, but the surface still poses a danger. The council has been debating how much contact we should have with it, and wants you to make a recommendation.")
                7 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "The surface is a strange and wonderful place! We should embrace it, not shut ourselves off!")
                8 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "And not all surface-dwellers are bad. Without ${player.username} the city would have been destroyed for sure!")
                9 -> dialogueUpdate(URTAG, FacialExpression.OLD_NORMAL, "${player.username}, we are in your debt once again.")
                10 -> dialogueUpdate(URTAG, FacialExpression.OLD_NORMAL, "The council has voted that, if Zanik's recommendation was positive, humans from Lumbridge should be allowed into the city. You may now enter Dorgesh-Kaan!")
                11 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "This is brilliant! I'm sure you won't regret this!")
                12 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "Thank you for taking me on that adventure, ${player.username}! I'll show you how to use the bone crossbow like I promised I would!")
                13 -> dialogueUpdate("Zanik shows you how to use the bone crossbow's special attack.")
                14 -> dialogueUpdate(Z, FacialExpression.OLD_HAPPY, "Come find me in the city if you ever want to chat, ${player.username}. I'm going to go and think about what Juna said about my destiny. I don't know what it will involve, but I have a feeling we will adventure together again!")
                15 -> end { finishQuest(player, Quests.DEATH_TO_THE_DORGESHUUN) }
            }
        }
    }

    /** Juna lifts her tail, as the Tears of Guthix minigame has her do. */
    private fun junaTail(player: Player, anim: Int) {
        val juna = RegionManager.getObject(player.location.transform(52 - (player.location.x and 63), 44 - (player.location.y and 63), 0)) ?: return // in the scene's own copy of the cave
        animateScenery(juna, anim)
        playAudio(player, 1797) // juna_hiss
    }
}
