package content.skill.hunter

import TestUtils
import content.item.ImplingLoot
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import tests.guide

/** Implings caught with bare hands, as in OSRS: 10 Hunter levels over the net's, looted at once without a jar outside Puro-Puro. */
class BareHandedImplingTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            core.game.world.map.zone.ZoneBuilder.configure(content.minigame.puropuro.PuroPuroPlugin())
        }
    }

    private val home = Location.create(3222, 3222, 0)
    private val puro = Location.create(2592, 4320, 0)

    private fun hunter(name: String, level: Int, at: Location = home, body: (Player) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        p.skills.setStaticLevel(Skills.HUNTER, level)
        p.skills.setLevel(Skills.HUNTER, level)
        p.location = at
        p.zoneMonitor.updateLocation(at)
        body(p)
    }

    private val earth = BNetTypes.EARTH_IMPLING.node as ImplingNode

    private fun impling(p: Player, id: Int = 1031) = NPC(id, p.location.transform(1, 0, 0)).also { it.isWalks = false; it.init() }

    /** Tries until it is caught, each try a pulse of its own, at most [tries]; if it was. */
    private fun catch(p: Player, npc: NPC, tries: Int = 60): Boolean {
        repeat(tries) {
            BNetTypes.forNpc(npc)!!.handle(p, npc)
            TestUtils.advanceTicks(5, false)
            if (!npc.isActive || npc.isInvisible) return true
        }
        return false
    }

    @Test fun everyImplingTakesTenLevelsMoreBareHanded() {
        val osrs = mapOf(BNetTypes.BABY_IMPLING to 27, BNetTypes.YOUNG_IMPLING to 32, BNetTypes.GOURMET_IMPLING to 38, BNetTypes.EARTH_IMPLING to 46,
            BNetTypes.ESSENCE_IMPLING to 52, BNetTypes.ECLECTIC_IMPLING to 60, BNetTypes.NATURE_IMPLING to 68, BNetTypes.MAGPIE_IMPLING to 75,
            BNetTypes.NINJA_IMPLING to 84, BNetTypes.PIRATE_IMPLING to 86, BNetTypes.DRAGON_IMPLING to 93)
        assertEquals(BNetTypes.getImplings().toSet(), osrs.keys.map { it.node }.toSet())
        for ((type, level) in osrs) assertEquals(level, type.node.bareHandLevel, "$type")
        // and the Hunter guide (clientscript 1006), butterflies and implings, says so
        val rows = guide(1006).getValue(3)
        for ((type, level) in osrs) assertEquals(1, rows.count { (at, obj, name) -> at == level && obj == type.node.reward.id && name.toString().contains("(bare-handed)") }, "$type in the guide")
        assertEquals(rows.map { it.first as Int }.sorted(), rows.map { it.first as Int }, "the guide's rows in order")
    }

    @Test fun withoutAJarItIsLootedAtOnce() = hunter("barehands", 99) { p ->
        val xp = p.skills.getExperience(Skills.HUNTER)
        val npc = impling(p)
        assertTrue(catch(p, npc), "caught")
        assertEquals(0, p.inventory.getAmount(Items.EARTH_IMPLING_JAR_11244))
        assertEquals(0, p.inventory.getAmount(Items.IMPLING_JAR_11260))
        assertTrue(p.inventory.itemCount() > 0, "its loot")
        assertTrue(p.skills.getExperience(Skills.HUNTER) > xp, "its experience")
    }

    @Test fun withAJarItGoesIntoTheJar() = hunter("barejar", 99) { p ->
        p.inventory.add(Item(Items.IMPLING_JAR_11260))
        assertTrue(catch(p, impling(p)), "caught")
        assertEquals(1, p.inventory.getAmount(Items.EARTH_IMPLING_JAR_11244))
        assertEquals(0, p.inventory.getAmount(Items.IMPLING_JAR_11260))
        assertEquals(1, p.inventory.itemCount(), "nothing else")
    }

    @Test fun belowTheLevelBareHandsCatchNothing() = hunter("bareweak", 45) { p ->
        val npc = impling(p)
        assertFalse(earth.isBareHand(p))
        assertEquals("You need a Hunter level of at least 46 to catch this impling barehanded.", earth.levelMessage(p))
        assertFalse(catch(p, npc, 25))
        npc.clear()
        p.skills.setLevel(Skills.HUNTER, 46) // a boost counts, as for the net
        assertTrue(earth.isBareHand(p))
    }

    @Test fun puroPuroAsksForAJarAndLootForRoom() {
        hunter("barepuro", 99, puro) { p ->
            assertTrue(p.zoneMonitor.isInZone("puro puro"), "in Puro-Puro")
            assertEquals(ImplingNode.NO_JAR, earth.bareHandRefusal(p))
            assertFalse(earth.lootsAtOnce(p, true))
            val npc = impling(p)
            assertFalse(catch(p, npc, 25))
            npc.clear()
            p.inventory.add(Item(Items.IMPLING_JAR_11260))
            assertEquals(null, earth.bareHandRefusal(p))
        }
        hunter("barefull", 99) { p ->
            assertEquals(null, earth.bareHandRefusal(p))
            repeat(28) { p.inventory.add(Item(Items.BRONZE_DAGGER_1205)) }
            assertNotNull(earth.bareHandRefusal(p))
            val npc = impling(p)
            assertFalse(catch(p, npc, 25))
            npc.clear()
        }
    }

    @Test fun aNetWornIsUsedAndAWeaponIsInTheWay() = hunter("barenet", 99) { p ->
        p.equipment.add(Item(Items.BUTTERFLY_NET_10010), true, false)
        assertFalse(earth.isBareHand(p))
        val npc = impling(p)
        assertFalse(catch(p, npc, 25), "a net without a jar")
        p.equipment.clear()
        p.equipment.add(Item(Items.BRONZE_DAGGER_1205), true, false)
        assertFalse(catch(p, npc, 25), "a dagger in hand")
        npc.clear()
    }

    @Test fun aCaughtImplingShowsItForTwoTicksAndIsCaughtOnce() = hunter("bareonce", 99) { p ->
        val npc = impling(p)
        for (i in 1..200) {
            BNetPulse(p, npc, earth).let { p.pulseManager.run(it) }
            var ticks = 0
            while (npc.getAttribute("dead", 0) == 0 && ticks++ < 4) TestUtils.advanceTicks(1, false)
            if (npc.getAttribute("dead", 0) != 0) break
        }
        assertTrue(npc.isActive && !npc.isInvisible, "still there as it is caught")
        assertEquals(BNetPulse.IMPLING_CAUGHT.id, npc.animator.animation?.id)
        val had = p.skills.getExperience(Skills.HUNTER)
        BNetTypes.EARTH_IMPLING.handle(p, npc)
        TestUtils.advanceTicks(4, false)
        assertTrue(!npc.isActive || npc.isInvisible, "gone")
        assertEquals(had, p.skills.getExperience(Skills.HUNTER), "not caught twice")
    }

    @Test fun everyImplingBareHandedGivesLoot() = hunter("bareloot", 99) { p ->
        // the baby's table has an empty slot, and the pirate's jar no table: both take the node's own loot, as their jars do
        for (l in ImplingLoot.values()) if (l != ImplingLoot.BABY_IMPLING) repeat(300) { assertNotNull(ImplingLoot.roll(p, l.jarId), "$l") }
        for (node in BNetTypes.getImplings()) repeat(50) {
            p.inventory.clear()
            node.reward(p, NPC(node.npcs[0], p.location), true)
            assertTrue(p.inventory.itemCount() > 0, "${node.reward.name}")
            assertEquals(0, p.inventory.getAmount(node.reward.id), "no jar")
        }
    }
}
