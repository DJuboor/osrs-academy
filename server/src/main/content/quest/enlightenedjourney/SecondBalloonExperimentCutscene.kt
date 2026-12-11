package content.quest.enlightenedjourney

import content.data.Quests
import content.quest.enlightenedjourney.EnlightenedJourney.Companion.STAGE_SECOND_EXPERIMENT
import core.api.animate
import core.api.face
import core.api.playAudio
import core.api.playJingle
import core.api.sendChat
import core.api.sendGraphics
import core.api.setQuestStage
import core.api.visualize
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.NPCs

/**
 * Enlightened Journey cutscene where the balloon catches on fire AND is chased by the four stooges.
 * @author Edith
 */

class SecondBalloonExperimentCutscene(player: Player) : Cutscene(player) {
    companion object {
        private const val REGION_ENTRANA_11060 = 11060
        private const val JINGLE_A_HOT_AIR_JOURNEY_116 = 116
        private const val SOUND_ORIGAMI_BALLOON_BURNS_3243 = 3243
        private const val SOUND_RELEASE_BALLOON_3245 = 3245
        private const val ANIMATION_RELEASE_ORIGAMI_BALLOON_5142 = 5142
        private const val GRAPHIC_RELEASE_BIGGER_ORIGAMI_BALLOON_877 = 877
        private const val GRAPHIC_FLYING_BIGGER_ORIGAMI_BALLOON_878 = 878
        private const val GRAPHIC_BURNING_BIGGER_ORIGAMI_BALLOON_879 = 879
    }

    override fun setup() {
        setExit(Location.create(player.location))
        loadRegion(REGION_ENTRANA_11060)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                fadeToBlack()
                timedUpdate(5)
            }

            1 -> {
                teleport(player, 56, 27, 0)
                face(player, base.transform(56, 28, 0))
                addNPC(NPCs.AUGUSTE_5049, 57, 27, Direction.SOUTH_WEST)
                moveCamera(58, 30, 400)
                rotateCamera(50, 6)
                timedUpdate(5)
            }

            2 -> {
                fadeFromBlack()
                timedUpdate(2)
            }

            3 -> {
                face(player, base.transform(56, 26, 0))
                visualize(player, ANIMATION_RELEASE_ORIGAMI_BALLOON_5142, GRAPHIC_RELEASE_BIGGER_ORIGAMI_BALLOON_877)
                playAudio(player, SOUND_RELEASE_BALLOON_3245)
                playJingle(player, JINGLE_A_HOT_AIR_JOURNEY_116)
                timedUpdate(3)
            }

            4 -> {
                val origamiBalloonStart = base.transform(56, 27, 0)
                val origamiBalloonEnd = base.transform(56, 21, 0)

                Projectile
                    .create(
                        origamiBalloonStart,
                        origamiBalloonEnd,
                        GRAPHIC_FLYING_BIGGER_ORIGAMI_BALLOON_878,
                        50,
                        50,
                        0,
                        250,
                        0,
                        0
                    )
                    .send()

                moveCamera(63, 22, 550, 8)
                rotateCamera(47, 26, speed = 8)
                addNPC(NPCs.BOB_5058, 60, 22, Direction.WEST)
                addNPC(NPCs.CURLY_5059, 61, 23, Direction.WEST)
                addNPC(NPCs.MOE_5060, 62, 22, Direction.WEST)
                addNPC(NPCs.LARRY_5061, 61, 21, Direction.WEST)
                timedUpdate(3)
            }

            5 -> {
                move(getNPC(NPCs.BOB_5058)!!, 53, 22)
                move(getNPC(NPCs.CURLY_5059)!!, 54, 23)
                move(getNPC(NPCs.MOE_5060)!!, 55, 22)
                move(getNPC(NPCs.LARRY_5061)!!, 54, 21)
                timedUpdate(5)
            }

            6 -> {
                sendChat(getNPC(NPCs.BOB_5058)!!, "Destroy the floating thing!")
                sendGraphics(
                    Graphics(GRAPHIC_BURNING_BIGGER_ORIGAMI_BALLOON_879, 200, 0),
                    base.transform(56, 21, 0)
                )
                playAudio(player, SOUND_ORIGAMI_BALLOON_BURNS_3243)
                timedUpdate(3)
            }

            7 -> {
                moveCamera(56, 23, 450)
                rotateCamera(57, 32)
                timedUpdate(1)
            }

            8 -> {
                animate(player, 2113)
                playerDialogueUpdate(FacialExpression.NEUTRAL, "Well, that went down like a lead balloon.")
            }

            9 -> {
                fadeToBlack()
                timedUpdate(3)
            }

            10 -> {
                endWithoutFade {
                    fadeFromBlack()
                    setQuestStage(player, Quests.ENLIGHTENED_JOURNEY, STAGE_SECOND_EXPERIMENT)
                }
            }
        }
    }
}