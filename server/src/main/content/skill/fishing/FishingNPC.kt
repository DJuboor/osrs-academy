package content.skill.fishing

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.tools.RandomFunction

private val fishingSpots = FishingSpot.getAllIds()
class FishingNPC : NPCBehavior(*fishingSpots) {

    override fun onCreation(self: NPC) {
        setAttribute(self, "fishing:spot", FishSpots.forLocation(self.location))
        setAttribute(self, "fishing:switchdelay", 0)
    }

    override fun tick(self: NPC): Boolean {
        if(getSpot(self) == null) {
            return false
        }
        if(getAttribute(self, "fishing:switchdelay", 0) < getWorldTicks()) {
            moveSpot(self)
            return false
        }
        return false
    }

    private fun moveSpot(self: NPC) {
        when (val spot = getSpot(self)) {
            null -> {
                self.isInvisible = !self.isInvisible
                setAttribute(self, "fishing:switchdelay", getWorldTicks() + getRandomDelay())
                return
            }
            FishSpots.TUTORIAL_ISLAND -> {
                return
            }
            else -> {
                // academy: to a free one of its places, never the one it is at: the client's timer counts down to this
                spot.locations.filter { it != self.location && findLocalNPCs(it, 0).isEmpty() }.randomOrNull()?.let { teleport(self, it) }
                setAttribute(self, "fishing:switchdelay", getWorldTicks() + getRandomDelay())
            }
        }
    }

    private fun getRandomDelay(): Int {
        return RandomFunction.random(200, 390)
    }

    private fun getSpot(npc: NPC): FishSpots? {
        return getAttribute(npc, "fishing:spot", null)
    }

}