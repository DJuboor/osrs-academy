package content.quest.enlightenedjourney

import content.data.Quests
import content.quest.enlightenedjourney.EnlightenedJourney.Companion.STAGE_FIRST_EXPERIMENT
import core.api.face
import core.api.playAudio
import core.api.playJingle
import core.api.setQuestStage
import core.api.visualize
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import org.rs09.consts.NPCs

/**
 * Enlightened Journey cutscene where the balloon catches on fire.
 * @author Edith
 */

class BalloonExperimentCutscene(player: Player) : Cutscene(player) {
    companion object {
        private const val REGION_ENTRANA_11060 = 11060
        private const val JINGLE_A_HOT_AIR_JOURNEY_116 = 116
        private const val SOUND_ORIGAMI_BALLOON_BURNS_3243 = 3243
        private const val SOUND_RELEASE_BALLOON_3245 = 3245
        private const val ANIMATION_RELEASE_ORIGAMI_BALLOON_5142 = 5142
        private const val GRAPHIC_RELEASE_ORIGAMI_BALLOON_880 = 880
        private const val GRAPHIC_FLYING_ORIGAMI_BALLOON_882 = 882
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
                face(player, base.transform(56, 25, 0))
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
                visualize(player, ANIMATION_RELEASE_ORIGAMI_BALLOON_5142, GRAPHIC_RELEASE_ORIGAMI_BALLOON_880)
                playAudio(player, SOUND_RELEASE_BALLOON_3245)
                playJingle(player, JINGLE_A_HOT_AIR_JOURNEY_116)
                timedUpdate(3)
            }

            4 -> {
                val origamiBalloonStart = base.transform(56, 26, 0)
                val origamiBalloonEnd = base.transform(56, 21, 0)

                Projectile
                    .create(
                        origamiBalloonStart,
                        origamiBalloonEnd,
                        GRAPHIC_FLYING_ORIGAMI_BALLOON_882,
                        0,
                        50,
                        0,
                        250,
                        0,
                        0
                    )
                    .send()

                moveCamera(63, 22, 500, 8)
                rotateCamera(47, 26, speed = 8)
                timedUpdate(7)
            }

            5 -> {
                face(player, getNPC(NPCs.AUGUSTE_5049)!!)
                dialogueUpdate(NPCs.AUGUSTE_5049, FacialExpression.HAPPY, "That was perfect. My hypothesis was right!")
                timedUpdate(1)
            }

            6 -> {
                playAudio(player, SOUND_ORIGAMI_BALLOON_BURNS_3243)
                face(getNPC(NPCs.AUGUSTE_5049)!!, player)
            }

            7 -> playerDialogueUpdate(FacialExpression.HALF_WORRIED, "Did you not see the burning?")

            8 -> dialogueUpdate(NPCs.AUGUSTE_5049, FacialExpression.HAPPY, "One more test. Then we shall proceed.")

            9 -> playerDialogueUpdate(FacialExpression.HALF_WORRIED, "Burning? Fire? Hello?")

            10 -> dialogueUpdate(
                NPCs.AUGUSTE_5049,
                FacialExpression.HAPPY,
                "We shall meekly go! No...no...it needs to sound grander. We shall cautiously go..."
            )

            11 -> playerDialogueUpdate(FacialExpression.HALF_WORRIED, "We're doomed.")

            12 -> {
                fadeToBlack()
                timedUpdate(3)
            }

            13 -> {
                endWithoutFade {
                    fadeFromBlack()
                    setQuestStage(player, Quests.ENLIGHTENED_JOURNEY, STAGE_FIRST_EXPERIMENT)
                }
            }
        }
    }
}