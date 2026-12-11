package content.quest.shadowofthestorm

import core.api.animate
import core.api.sendChat
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.update.flag.context.Graphics

/*
 * The quest's three scenes. The two rituals play in the player's own copy of the throne room, with the circle that
 * already stands there; the deaths of Eric and Tanya play in a copy of the ruin. Tiles are local to the region
 * (throne room: real x - 3520, y - 4928; ruin: x - 2688, y - 4864). The wording is written from the 2009 walkthrough.
 */

private const val HUMAN_DEATH = 836
private const val DEMON_ATTACK = 64

/** Everyone in the circle chants: the golem has its own way of doing it. */
private fun chantAll(player: Player) {
    animate(player, ShadowListeners.ANIM_CHANT)
    player.graphics(Graphics(ShadowListeners.GFX_CHANT))
    for (npc in ShadowListeners.cast(player)) {
        if (!npc.isActive) continue
        animate(npc, if (npc.id == ShadowListeners.GOLEM_SIGIL) ShadowListeners.ANIM_GOLEM_CHANT else ShadowListeners.ANIM_CHANT)
    }
}

/** The first ritual: Denath's words, spoken as he taught them, send him home. */
class BanishingCutscene(player: Player) : Cutscene(player) {
    private var denath: NPC? = null

    override fun setup() {
        ShadowOfTheStorm.throneBase(player)?.let { base = it }
        denath = ShadowListeners.castMember(player, ShadowListeners.DENATH_SIGIL)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                chantAll(player)
                ShadowOfTheStorm.music(player, "Incantation")
                moveCamera(32, 26, 650)
                rotateCamera(32, 35, 250)
                timedUpdate(4)
            }
            1 -> dialogueUpdate(DENATH, FacialExpression.EVIL_LAUGH, "Yes! YES! The words are spoken at last!")
            2 -> {
                denath?.let { move(it, 32, 35) }
                timedUpdate(3)
            }
            3 -> dialogueUpdate(DENATH, FacialExpression.ANGRY_WITH_SMILE_AND_EVIL_EYE, "Did none of you wonder how your master knew so much about Agrith-Naar? I AM Agrith-Naar!")
            4 -> {
                denath?.let { animate(it, ShadowListeners.ANIM_DENATH_LEAVES); it.graphics(Graphics(ShadowListeners.GFX_DEMON_GATE)) }
                timedUpdate(3)
            }
            5 -> {
                denath?.clear()
                addNPC(ShadowListeners.AGRITH_NAAR, 31, 34, Direction.SOUTH)
                getNPC(ShadowListeners.AGRITH_NAAR)?.let { animate(it, ShadowListeners.ANIM_DEMON_ARRIVES) }
                shakeCamera(CameraShakeType.TRUCK, 0, 6, 128, 4)
                dialogueUpdate(ShadowListeners.AGRITH_NAAR, FacialExpression.ANGRY, "Your priests bound me in a man's body in this world. Your chant has undone their work and sends me home, where my power is whole. You will feel it soon enough!")
            }
            6 -> dialogueUpdate(MATTHEW, FacialExpression.AFRAID, "The book was right. It was never a summoning... we have banished him!")
            7 -> {
                getNPC(ShadowListeners.AGRITH_NAAR)?.let { animate(it, ShadowListeners.ANIM_DENATH_LEAVES); it.graphics(Graphics(ShadowListeners.GFX_DEMON_GATE)) }
                timedUpdate(3)
            }
            8 -> {
                getNPC(ShadowListeners.AGRITH_NAAR)?.clear()
                player.graphics(Graphics(ShadowListeners.GFX_ROCKFALL))
                for (id in intArrayOf(ShadowListeners.TANYA_SIGIL, ShadowListeners.ERIC_SIGIL, ShadowListeners.DAVE_SIGIL)) {
                    ShadowListeners.castMember(player, id)?.let { move(it, 32, 21) }
                }
                ShadowListeners.castMember(player, ShadowListeners.DAVE_SIGIL)?.let { sendChat(it, "I want my mum!") }
                ShadowListeners.castMember(player, ShadowListeners.TANYA_SIGIL)?.let { sendChat(it, "The roof! Run!") }
                dialogueUpdate("The throne room shakes and stones fall from the roof. Tanya, Eric and Evil Dave run for the portal.")
            }
            9 -> {
                resetCamera()
                endWithoutFade { ShadowListeners.banished(player) }
            }
        }
    }
}

/** The second ritual: the tome's order drags Agrith-Naar back, and Matthew pays for it. */
class SummoningCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        ShadowOfTheStorm.throneBase(player)?.let { base = it }
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                chantAll(player)
                ShadowOfTheStorm.music(player, "Incantation")
                moveCamera(32, 26, 650)
                rotateCamera(32, 35, 250)
                timedUpdate(4)
            }
            1 -> {
                addNPC(ShadowListeners.AGRITH_NAAR, 31, 34, Direction.SOUTH)
                getNPC(ShadowListeners.AGRITH_NAAR)?.let { animate(it, ShadowListeners.ANIM_DEMON_ARRIVES); it.graphics(Graphics(ShadowListeners.GFX_DEMON_GATE)) }
                shakeCamera(CameraShakeType.TRUCK, 0, 6, 128, 4)
                timedUpdate(3)
            }
            2 -> dialogueUpdate(ShadowListeners.AGRITH_NAAR, FacialExpression.ANGRY, "WHO DARES drag Agrith-Naar back to this prison of a world?")
            3 -> dialogueUpdate(MATTHEW, FacialExpression.HAPPY, "It worked! He is here, and here he can die. Quickly, before he...")
            4 -> {
                val matthew = ShadowListeners.castMember(player, ShadowListeners.MATTHEW_SIGIL)
                getNPC(ShadowListeners.AGRITH_NAAR)?.let { demon ->
                    matthew?.let { demon.faceLocation(it.location) }
                    animate(demon, DEMON_ATTACK)
                }
                matthew?.let { sendChat(it, "Aaargh!"); animate(it, HUMAN_DEATH) }
                timedUpdate(3)
            }
            5 -> {
                ShadowListeners.castMember(player, ShadowListeners.MATTHEW_SIGIL)?.clear()
                dialogueUpdate(ShadowListeners.AGRITH_NAAR, FacialExpression.ANGRY, "That one knew too much. And you, little summoner, led the chant. You die next!")
            }
            6 -> {
                resetCamera()
                endWithoutFade { ShadowListeners.summoned(player) }
            }
        }
    }
}

/** What the player finds in the ruin after the first ritual: falling stone takes Eric, and Uzer's ghosts take Tanya. */
class FlightCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(ShadowOfTheStorm.RUIN_ARRIVAL)
        loadRegion(ShadowOfTheStorm.RUIN_REGION)
        addNPC(ERIC, 35, 41, Direction.SOUTH)
        addNPC(TANYA, 34, 33, Direction.SOUTH)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                fadeToBlack()
                timedUpdate(4)
            }
            1 -> {
                teleport(player, 34, 47)
                timedUpdate(2)
            }
            2 -> {
                fadeFromBlack()
                moveCamera(34, 45, 500)
                rotateCamera(35, 36, 250)
                shakeCamera(CameraShakeType.TRUCK, 0, 4, 128, 4)
                getNPC(ERIC)?.let { sendChat(it, "Out of my way! I'm not staying here to be eaten!"); move(it, 35, 35) }
                timedUpdate(5)
            }
            3 -> {
                getNPC(ERIC)?.let { it.graphics(Graphics(ShadowListeners.GFX_ROCKFALL)); sendChat(it, "Aaargh!"); animate(it, HUMAN_DEATH) }
                dialogueUpdate("The roof gives way. Eric is crushed beneath the falling stone.")
            }
            4 -> {
                getNPC(ERIC)?.clear()
                moveCamera(34, 38, 500)
                rotateCamera(34, 31, 250)
                getNPC(TANYA)?.let { sendChat(it, "Wait for me!"); move(it, 34, 31) }
                timedUpdate(4)
            }
            5 -> {
                addNPC(ShadowListeners.GHOST, 33, 30, Direction.NORTH_EAST)
                addNPC(ShadowListeners.GHOST, 33, 29, Direction.NORTH_EAST)
                getNPC(TANYA)?.let { sendChat(it, "No! Get away from me!") }
                timedUpdate(3)
            }
            6 -> {
                getNPC(TANYA)?.let { animate(it, HUMAN_DEATH) }
                dialogueUpdate("The restless dead of Uzer, woken by the storm, close around Tanya. She does not get up.")
            }
            7 -> {
                resetCamera()
                end(true) { ShadowListeners.dropSigils(player) }
            }
        }
    }
}
