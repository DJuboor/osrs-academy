package content.quest.rovingelves

import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.world.GameWorld
import core.game.world.map.Location
import core.tools.minutesToTicks
import org.rs09.consts.NPCs

/**
 * Eluned and Islwyn rove: they teleport together between the magic trees south-west of Lletya and the clearing
 * north-east of Tyras Camp (the 2009 wiki's Islwyn and Eluned pages; the RS wiki's maps put the clearing at 2205,3160),
 * every five minutes (upstream #2793, from a February 2009 video; tip.it's guide of January 2009 says "every few
 * minutes"). The camp is read from the world's clock, so both elves are always at the same one. They vanish and appear
 * with no graphic: the RS wiki dates their teleport animations to a 2010 update.
 */
class RovingElvesBehavior : NPCBehavior(NPCs.ELUNED_1679, NPCs.ISLWYN_1680) {
    override fun tick(self: NPC): Boolean {
        val spot = camp(GameWorld.ticks)[self.id] ?: return true
        if (self.properties.spawnLocation != spot) {
            self.properties.spawnLocation = spot
            self.walkingQueue.reset()
            self.properties.teleportLocation = spot
        }
        return true
    }

    companion object {
        /** The magic trees south-west of Lletya: npc_spawns.json's tiles. */
        @JvmField val LLETYA = mapOf(NPCs.ELUNED_1679 to Location(2291, 3145, 0), NPCs.ISLWYN_1680 to Location(2290, 3143, 0))
        /** The clearing north-east of Tyras Camp. */
        @JvmField val TYRAS = mapOf(NPCs.ELUNED_1679 to Location(2205, 3162, 0), NPCs.ISLWYN_1680 to Location(2205, 3160, 0))

        /** Each elf's tile in the camp the elves are at on world tick [ticks]: five minutes at each in turn. */
        @JvmStatic fun camp(ticks: Int): Map<Int, Location> = if ((ticks / minutesToTicks(5)) % 2 == 0) LLETYA else TYRAS
    }
}
