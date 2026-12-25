package core

import TestUtils
import core.api.MapArea
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class MapAreaTest {
    companion object { init { TestUtils.preTestSetup() } }

    class Pen : MapArea {
        var asked: Pair<Entity, Entity>? = null
        override fun defineAreaBorders() = arrayOf(ZoneBorders(3210, 3210, 3214, 3214))
        override fun canStartDeath(entity: Entity, killer: Entity): Boolean? { asked = entity to killer; return null }
    }

    /** A pit, a fall or a poison's last point: a death nobody dealt is its own, as it is to DeathTask. */
    @Test fun whatDiesByNobodysHandDies() {
        val pen = Pen(); ClassScanner.loadContentInterface(pen)
        val rat = NPC.create(47, Location.create(3212, 3212, 0)); rat.init()
        try {
            rat.startDeath(null)
            assertEquals(rat to rat, pen.asked)
            assertTrue(DeathTask.isDead(rat))
        } finally { rat.clear() }
    }
}
