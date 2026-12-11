package content.area.mudskipperpoint

import content.area.mudskipperpoint.SkippyBucketDialogue
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Vars

/**
 * Skippy and the Mogres' unlocks beyond Mudskipper Point: Slayer masters assign mogres only to someone who can lure
 * them out (the miniquest done), and a crunchy claw token from a mogre buys a baby giant crab from Nung in the Mogre
 * Camp under the sea.
 */
object MogreCamp {
    fun skippyDone(player: Player) = getVarbit(player, Vars.VARBIT_MINI_QUEST_MOGRE) == SkippyBucketDialogue.DONE_QUEST

    @JvmStatic
    fun mayAssignMogres(player: Player): Boolean = skippyDone(player)

    private val CRABS = intArrayOf(Items.BABY_GIANT_CRAB_12500, Items.BABY_GIANT_CRAB_12746, Items.BABY_GIANT_CRAB_12748, Items.BABY_GIANT_CRAB_12750, Items.BABY_GIANT_CRAB_12752)

    fun trade(player: Player) {
        if (freeSlots(player) == 0) {
            sendNPCDialogue(player, NPCs.NUNG_3465, "You got no room for crab. Come back when you have.")
            return
        }
        if (!removeItem(player, Items.CRUNCHY_CLAW_TOKEN_12502)) return
        addItem(player, CRABS[RandomFunction.random(CRABS.size)])
        sendNPCDialogue(player, NPCs.NUNG_3465, "Token for crab, crab for token. Good trade. You look after little crab.")
    }
}

class MogreCampListener : InteractionListener {
    override fun defineListeners() {
        onUseWith(IntType.NPC, Items.CRUNCHY_CLAW_TOKEN_12502, NPCs.NUNG_3465) { player, _, _ ->
            MogreCamp.trade(player)
            return@onUseWith true
        }
    }
}
