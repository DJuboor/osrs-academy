package content.quest.shilovillage

import core.api.impact
import core.api.sendGraphics
import core.api.sendMessage
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.system.task.Pulse
import core.game.world.GameWorld.Pulser
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import org.rs09.consts.NPCs

class UndeadOneNPCBehavior : NPCBehavior(NPCs.UNDEAD_ONE_504, NPCs.UNDEAD_ONE_505, NPCs.UNDEAD_ONE_5355, NPCs.UNDEAD_ONE_5356, NPCs.UNDEAD_ONE_5357, NPCs.UNDEAD_ONE_5358) {

    companion object {
        // I don't think these are the exact correct graphics, but I watched every single graphic and these were the best I could find
        private const val GAS_GFX = 542
        const val UNDEAD_APPEAR_GFX = 1180
    }

    // when a zombie Undead One is killed, it releases a cloud of gas that damages for 2-3 hp
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val gasLoc = self.location
        val players = RegionManager.getLocalPlayers(gasLoc)
        var triggerCount = 0

        // get players
        for (p in players) {
            if (p.location.withinDistance(gasLoc, 2)) {
                sendMessage(p, "A green thick mist rises from the ground and starts choking you.")
            }
        }

        // TODO: replace pulse with queueWorldScript
        // triggers every 3 ticks
        Pulser.submit(object : Pulse(3) {
            override fun pulse(): Boolean {

                // gas
                sendGraphics(GAS_GFX, gasLoc)

                // damage players
                for (p in players) {
                    if (p.location.withinDistance(gasLoc, 1)) {
                        impact(p, RandomFunction.random(2, 4))
                    }
                }

                // trigger count
                triggerCount++

                // return true stops the pulse
                return triggerCount >= 4
            }
        })

        super.onDeathFinished(self, killer)
    }
}