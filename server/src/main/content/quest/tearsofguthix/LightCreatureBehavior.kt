package content.quest.tearsofguthix

import core.api.removeAttribute
import core.api.setAttribute
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.world.GameWorld.ticks
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.tools.RandomFunction
import org.rs09.consts.NPCs

class LightCreatureBehavior : NPCBehavior(NPCs.LIGHT_CREATURE_2021) {

    companion object {
        /** Set on a creature that is on its way to a player or carrying one. */
        const val CARRYING = "light-creature:carrying"
        private const val BUSY_TICKS = 100
        /** How far from its spawn it drifts, over the chasm alone (it used to drift north-east for good, onto the ledges). */
        private const val DRIFT = 10
        private const val FLOOR = 0x200000 // the clipping flag of a tile with no ground

        /** Comes to the beam at [to], through whatever drifts in its way. */
        fun attract(self: NPC, to: Location) {
            setAttribute(self, CARRYING, true)
            self.pulseManager.clear()
            self.lock(BUSY_TICKS)
            self.properties.isNPCWalkable = true
            go(self, to, true)
        }

        fun carry(self: NPC, to: Location) = go(self, to, false)

        /** Its own small self again, free to drift home. */
        fun release(self: NPC) {
            self.walkingQueue.reset(false)
            self.reTransform()
            self.properties.isNPCWalkable = false
            self.unlock()
            self.setNextWalk()
            removeAttribute(self, CARRYING)
        }

        private fun go(self: NPC, to: Location, fast: Boolean) {
            self.walkingQueue.reset(fast)
            self.walkingQueue.addPath(to.x, to.y)
        }
    }

    override fun tick(self: NPC): Boolean {
        if (!self.locks.isMovementLocked) {
            self.isWalks = true
            self.walkRadius = 20
            if (self.isWalks && !self.pulseManager.hasPulseRunning() && self.nextWalk < ticks) {
                self.setNextWalk()
                val l = self.properties.spawnLocation.transform(RandomFunction.random(-DRIFT, DRIFT + 1), RandomFunction.random(-DRIFT, DRIFT + 1), 0)
                if (RegionManager.getClippingFlag(l.z, l.x, l.y) and FLOOR != 0) Pathfinder.find(self, l, true, Pathfinder.PROJECTILE).walk(self)
            }
        }
        return true
    }

}
