package content

import TestUtils
import content.quest.backtomyroots.JadeVineFight
import content.quest.backtomyroots.JadeVineMaze
import content.quest.cabinfever.CabinFeverBattle
import content.quest.curseofarrav.ArravIds
import content.quest.curseofarrav.ArravListeners
import content.quest.deathtothedorgeshuun.MillZone
import content.quest.dreammentor.DreamFightZone
import content.quest.greatbrainrobbery.BrainZones
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import org.rs09.consts.Items
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * An NPC put into a zone has no last tile yet, and the zone is told so with a null. A zone that took no null threw there, so
 * whoever was being placed, and all that came after, was missing (Sigmund's cellar under the water mill stood empty).
 */
class ZoneFirstStepTest {
    init { TestUtils.preTestSetup() }

    @Test fun a_zone_takes_an_npc_s_first_step() {
        val zones = listOf<MapZone>(MillZone(content.quest.deathtothedorgeshuun.DttdMill.State(Location.create(0, 0, 0))), DreamFightZone, BrainZones(), CabinFeverBattle.BattleZone, JadeVineMaze.MazeZone,
            JadeVineFight.FightZone, ArravListeners.BaseZone)
        val npc = NPC.create(1, Location.create(3222, 3222, 0))
        val threw = zones.filter { z -> runCatching { z.locationUpdate(npc, null) }.isFailure }.map { it.javaClass.simpleName }
        assertEquals(emptyList<String>(), threw)
    }

    /** A pet is made without a tile, so it is the one that comes into an ordinary zone with none: dropped there, or back with its owner at login. */
    private fun dropsPet(p: Player, where: Location, zone: MapZone) {
        p.setAttribute("tutorial:complete", true)
        if (p.location != where) p.teleport(where)
        TestUtils.advanceTicks(2, false)
        if (p.zoneMonitor.zones.none { it.zone.name == zone.name }) { ZoneBuilder.configure(zone); p.teleport(where.transform(1, 0, 0)); TestUtils.advanceTicks(2, false) }
        assertTrue(p.zoneMonitor.zones.any { it.zone.name == zone.name }, "not in ${zone.name}")
        p.inventory.add(Item(Items.PET_CAT_1561))
        p.familiarManager.summon(Item(Items.PET_CAT_1561), true)
        TestUtils.advanceTicks(2, false)
        val cat = p.familiarManager.familiar
        assertTrue(cat != null && cat.isActive && cat.location.withinDistance(p.location, 3), "no cat at $where")
        assertEquals(0, p.inventory.getAmount(Items.PET_CAT_1561))
    }

    @Test fun a_pet_can_be_dropped_on_harmony_island() = TestUtils.getMockPlayer("zfs-harmony").use { dropsPet(it, Location.create(3790, 2850, 0), BrainZones()) }

    @Test fun a_pet_can_be_dropped_in_the_jade_vine_maze() = TestUtils.getMockPlayer("zfs-maze").use { dropsPet(it, Location.create(2895, 2975, 0), JadeVineMaze.MazeZone) }

    @Test fun a_pet_can_be_dropped_in_zemouregal_s_base() = TestUtils.getMockPlayer("zfs-arrav").use {
        dropsPet(it, ArravIds.INNER_ENTRY, ArravListeners.BaseZone)
    }

    @Test fun a_pet_can_be_dropped_at_sea() = TestUtils.getMockPlayer("zfs-cabin").use { p ->
        p.setAttribute("tutorial:complete", true)
        CabinFeverBattle.sail(p); TestUtils.advanceTicks(14, false)
        dropsPet(p, p.location, CabinFeverBattle.BattleZone)
        CabinFeverBattle.close(p)
    }
}
