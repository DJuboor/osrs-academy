package content.quest.enlightenedjourney

import content.data.Quests
import content.quest.enlightenedjourney.EnlightenedJourney.Companion.ENTRANA_BALLOON_COMPLETE_2
import content.quest.enlightenedjourney.EnlightenedJourney.Companion.STAGE_FLIGHT
import content.quest.enlightenedjourney.EnlightenedJourney.Companion.VARBIT_ENTRANA_BALLOON_2867
import core.api.face
import core.api.playJingle
import core.api.setQuestStage
import core.api.setVarbit
import core.game.activity.Cutscene
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import org.rs09.consts.NPCs

/**
 * Enlightened Journey cutscene where the main balloon is constructed.
 * @author Edith
 */

class BalloonConstructionCutscene(player: Player) : Cutscene(player) {
    companion object {
        private const val REGION_ENTRANA_11060 = 11060
        private const val JINGLE_A_HOT_AIR_JOURNEY_116 = 116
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
                teleport(player, 56, 26, 0)
                face(player, base.transform(55, 26, 0))
                addNPC(NPCs.AUGUSTE_5049, 57, 27, Direction.SOUTH)
                moveCamera(48, 25, 1100)
                rotateCamera(60, 31)
                setVarbit(player, VARBIT_ENTRANA_BALLOON_2867, ENTRANA_BALLOON_COMPLETE_2, true)
                timedUpdate(5)
            }

            2 -> {
                fadeFromBlack()
                move(getNPC(NPCs.AUGUSTE_5049)!!, 56, 27)
                timedUpdate(2)
            }

            3 -> {
                playJingle(player, JINGLE_A_HOT_AIR_JOURNEY_116)
                timedUpdate(2)
            }

            4 -> {
                moveCamera(39, 20, 2000, 8)
                timedUpdate(6)
            }

            5 -> {
                fadeToBlack()
                timedUpdate(3)
            }

            6 -> {
                endWithoutFade {
                    fadeFromBlack()
                    setQuestStage(player, Quests.ENLIGHTENED_JOURNEY, STAGE_FLIGHT)
                }
            }
        }
    }
}