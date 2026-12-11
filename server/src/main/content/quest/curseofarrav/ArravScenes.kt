package content.quest.curseofarrav

import content.quest.curseofarrav.ArravIds as I
import content.quest.whileguthixsleeps.WgsTranscript
import core.game.activity.Cutscene
import core.game.node.entity.player.Player
import core.game.world.map.Direction

object ArravScenes {
    const val INNER_BASE = 13212

    /**
     * Ali the Wise reads the base plans: the camera walks Zemouregal's inner base while he names each defence (the
     * detection spells, the kitchen's way into the sewers, the patrolled corridor, the vault door, the fire rays and the
     * heart). His eight lines are the transcript's, between "Cutscene starts." and "Cutscene ends.".
     */
    class PlansCutscene(player: Player) : Cutscene(player) {
        private val at = player.location
        private val said: List<String> = ArravTalk.lines("Returning to Nardah").filter { it.kind == 'L' }.map { it.b }
            .dropWhile { !it.startsWith("Looking at the plans") }.take(8)

        /** Where the camera stands and looks for each line (region-local tiles of the inner base, plane 0: its plane-1 tiles are bridged). */
        private val shots = listOf(
            intArrayOf(23, 47, 18, 52), // the detection spells
            intArrayOf(29, 50, 25, 54), // the kitchen and its pipe
            intArrayOf(29, 50, 25, 54), // surges in the water
            intArrayOf(26, 30, 22, 35), // the patrolled corridor
            intArrayOf(26, 30, 22, 35), // the alarm's gas
            intArrayOf(24, 41, 28, 39), // the vault door
            intArrayOf(31, 33, 34, 37), // the fire rays
            intArrayOf(35, 34, 39, 38), // the heart
        )

        override fun setup() {
            setExit(at)
            loadRegion(INNER_BASE)
            addNPC(I.ZOMBIES[0], 22, 30, Direction.NORTH, 0)
            addNPC(I.ZOMBIES[1], 24, 27, Direction.SOUTH, 0)
        }

        override fun runStage(stage: Int) {
            when {
                stage == 0 -> { fadeToBlack(); timedUpdate(4) }
                stage == 1 -> {
                    teleport(player, 2, 2, 0)
                    shot(0)
                    fadeFromBlack()
                    timedUpdate(3)
                }
                stage - 2 < said.size -> {
                    val i = stage - 2
                    if (i > 0) shot(i)
                    if (i == 3) getNPC(I.ZOMBIES[0])?.let { move(it, 22, 24) }
                    dialogueUpdate(I.ALI_NARDAH, WgsTranscript.expression(said[i]), said[i])
                }
                else -> end { ArravTalk.afterPlans(player, null) }
            }
        }

        private fun shot(i: Int) {
            val s = shots[minOf(i, shots.size - 1)]
            moveCamera(s[0], s[1], 900)
            rotateCamera(s[2], s[3], 300)
        }
    }
}
