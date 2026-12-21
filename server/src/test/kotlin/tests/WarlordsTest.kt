package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.area.burthorpe.CyclopesRoom
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import content.item.Defenders
import content.item.Warlords
import platform.scaling.Preset
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Cyclops warlords (content.item.Warlords). The cache must hold server/tools/cache Edits.kt (`just cache-edit`). */
class WarlordsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun <T> at(preset: String, block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    @Test fun onlyAWarlordDropsTheAvernicToAPlayerShowingTheDragon() = at("express") { // 1 in 120 a kill
        val shows = TestUtils.getMockPlayer("warlords-dragon").also { it.inventory.add(Item(Defenders.DRAGON)) }
        val rune = TestUtils.getMockPlayer("warlords-rune").also { it.inventory.add(Item(Items.RUNE_DEFENDER_8850)) }
        val warlord = NPC(8610, Location.create(2870, 3540, 2))
        fun warlordDrops(player: core.game.node.entity.player.Player) =
            (1..1500).flatMap { ArrayList<Item>().also { d -> Warlords.Behavior().onDropTableRolled(warlord, player, d) } }.map { it.id }
        assertTrue(Defenders.AVERNIC in warlordDrops(shows))
        assertFalse(Defenders.AVERNIC in warlordDrops(rune))

        val cyclops = NPC(4292, Location.create(2850, 3540, 2))
        GroundItemManager.getItems().clear()
        repeat(1500) { CyclopesRoom().death(cyclops, shows) }
        assertFalse(GroundItemManager.getItems().any { it.id == Defenders.AVERNIC })
    }

    @Test fun warlordFollowsAndSwingsBackAtTheNorthEdgeOfItsFootprint() = at("express") {
        val behaviour = Warlords.Behavior()
        core.game.node.entity.npc.NPCBehavior.register(behaviour.ids, behaviour)
        TestUtils.getMockPlayer("penmelee").use { p ->
            val npc = NPC(8610, Location.create(2870, 3540, 2))
            npc.init()
            npc.isRespawn = false
            try {
                p.properties.teleportLocation = Location.create(2871, 3546, 2)
                p.properties.isRetaliating = false
                p.equipment.replace(Item(Items.ABYSSAL_WHIP_4151), EquipmentContainer.SLOT_WEAPON)
                p.inventory.add(Item(Defenders.DRAGON))
                TestUtils.advanceTicks(2, false)
                npc.location = Location.create(2871, 3544, 2)
                npc.walkRadius = 0
                platform.rl.Rolls.group(listOf(p), 0L, 0)
                p.attack(npc)
                var hurt = false
                repeat(48) {
                    p.skills.lifepoints = 200
                    TestUtils.advanceTicks(1, false)
                    if (p.skills.lifepoints < 200 && npc.getAttribute("academy:warlord-swings", 0) < 4) hurt = true
                }
                val swings = npc.getAttribute("academy:warlord-swings", 0)
                assertTrue(swings >= 5, "Only $swings swings at ${npc.location} against ${p.location}, hp ${npc.skills.lifepoints}")
                assertTrue(hurt, "No regular melee hits before the stomp")
            } finally {
                npc.clear()
            }
        }
    }

    @Test fun aWalkerCanLeaveTheWarnedSquareBeforeImpact() {
        val at = Location.create(2871, 3546, 2)
        val npc = NPC(8610, Location.create(2871, 3544, 2))
        npc.init()
        npc.isRespawn = false
        try {
            TestUtils.getMockPlayer("sidestep").use { p ->
                p.properties.teleportLocation = at
                TestUtils.advanceTicks(2, false)
                val hp = p.skills.lifepoints
                Warlords.stomp(npc, at)
                TestUtils.advanceTicks(1, false)
                core.game.world.map.path.Pathfinder.find(p, at.transform(0, 2, 0)).walk(p)
                TestUtils.advanceTicks(2, false)
                assertFalse(p.location.withinMaxnormDistance(at, 1))
                TestUtils.advanceTicks(3, false)
                org.junit.jupiter.api.Assertions.assertEquals(hp, p.skills.lifepoints)
            }
        } finally { npc.clear() }
    }

    @Test fun thePenWantsADragonDefenderWornOrCarried() {
        val player = TestUtils.getMockPlayer("warlords-gate")
        assertFalse(Warlords.mayEnter(player))
        player.inventory.add(Item(Items.RUNE_DEFENDER_8850))
        assertFalse(Warlords.mayEnter(player))
        player.inventory.add(Item(Defenders.DRAGON))
        assertTrue(Warlords.mayEnter(player))
        player.inventory.clear()
        player.equipment.replace(Item(Defenders.DRAGON), EquipmentContainer.SLOT_SHIELD)
        assertTrue(Warlords.mayEnter(player))
        assertTrue(Warlords.isPenDoor(core.game.node.scenery.Scenery(15644, Location.create(2867, 3546, 2), 0, 0)))
        assertFalse(Warlords.isPenDoor(core.game.node.scenery.Scenery(15644, Location.create(2847, 3541, 2), 0, 0)))
    }
}
