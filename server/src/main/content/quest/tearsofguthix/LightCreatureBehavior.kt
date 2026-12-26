package content.quest.tearsofguthix

import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.world.GameWorld.ticks
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.tools.RandomFunction
import org.rs09.consts.NPCs

class LightCreatureBehavior : NPCBehavior(NPCs.LIGHT_CREATURE_2021) {

    companion object {
        fun moveLightCreature(self: NPC, location: Location) {
            self.setNextWalk()
            Pathfinder.find(self, location, true, Pathfinder.PROJECTILE).walk(self)
        }

    }

    override fun tick(self: NPC): Boolean {
        if (!self.locks.isMovementLocked) {
            self.isWalks = true
            self.walkRadius = 20
            if (self.isWalks && !self.pulseManager.hasPulseRunning() && self.nextWalk < ticks) {
                self.setNextWalk()
                val l: Location = self.location.transform(-5 + RandomFunction.random(self.walkRadius), -5 + RandomFunction.random(self.walkRadius), 0)
                if (self.canMove(l)) {
                    Pathfinder.find(self, l, true, Pathfinder.PROJECTILE).walk(self)
                }
            }
        }
        return true
    }

}
