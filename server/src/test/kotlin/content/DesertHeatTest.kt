package content

import TestUtils
import content.area.alkharid.RogueTrader
import content.area.desert.DesertZone
import content.item.WaterSkinPlugin
import core.game.interaction.NodeUsageEvent
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.shops.Shops
import core.game.world.GameWorld
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The desert's heat against OSRS: Mod Ash's 150 ticks and armour figures, and the OSRS wiki's clothing table. */
class DesertHeatTest {
    companion object {
        init { TestUtils.preTestSetup() }
        private val DELAY = DesertZone::class.java.getDeclaredMethod("getDelay", Player::class.java).apply { isAccessible = true }
        private val EFFECT = DesertZone::class.java.getDeclaredMethod("effect", Player::class.java).apply { isAccessible = true }
    }

    private fun delay(vararg worn: Int): Int = TestUtils.getMockPlayer("heat-delay").use { p ->
        for (id in worn) {
            val slot = Item(id).definition.getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1)
            assertTrue(slot >= 0, "$id cannot be worn")
            p.equipment.replace(Item(id), slot)
        }
        DELAY.invoke(null, p) as Int
    }

    @Test
    fun ordinary_clothes_drink_every_ninety_seconds() {
        assertEquals(150, delay())
        assertEquals(150, delay(4091, 4093), "mystic robes")
        assertEquals(150, delay(6750, 6752), "the black desert robes keep nobody cool")
        assertEquals(150, delay(1063, 1061, 1019), "leather vambraces and boots, a cape")
    }

    @Test
    fun cool_clothes_add_their_time() {
        assertEquals(170, delay(1833)); assertEquals(170, delay(1835)); assertEquals(160, delay(1837))
        assertEquals(220, delay(4611, 1833, 1835, 1837), "132 seconds, the longest there is")
        assertEquals(210, delay(6382, 6384, 6386)); assertEquals(190, delay(6388, 6390))
        assertEquals(210, delay(6392, 6394, 6396)); assertEquals(210, delay(6400, 6402, 6406)); assertEquals(170, delay(6398)); assertEquals(170, delay(6404))
        assertEquals(190, delay(6786, 6787)); assertEquals(175, delay(1844, 1845, 1846))
    }

    @Test
    fun ali_sells_every_piece_of_the_clothes_siamun_makes_and_each_keeps_a_player_cool() {
        if (Shops.shopsById.isEmpty()) Shops().startup()
        val desert = setOf(6382, 6384, 6386, 6388, 6390); val menaphite = setOf(6392, 6394, 6396, 6398, 6400, 6402, 6404, 6406)
        for ((type, sold) in mapOf("desert" to desert, "menaphite" to menaphite, "" to emptySet())) TestUtils.getMockPlayer("heat-ali-$type").use { p ->
            p.setAttribute(RogueTrader.ATTR_CLOTHES, if (type == "") 0 else 2); p.setAttribute(RogueTrader.ATTR_CLOTHES_TYPE, type)
            RogueTrader.shop(p)
            val shop = Shops.shopsById[RogueTrader.SHOP_ID]!!
            val shown = (0 until shop.getContainer(p).capacity()).mapNotNull { shop.getVisibleStockItem(p, it)?.id }
            assertEquals(sold, shown.filter { it in desert + menaphite || it == 1835 }.toSet(), type)
        }
        for (id in desert + menaphite) assertEquals(170, delay(id), "$id")
    }

    @Test
    fun armour_takes_time_off() {
        assertEquals(40, delay(1163, 1127, 1079, 1201, 4131, 1059), "24 seconds in all six slots")
        assertEquals(140, delay(1163)); assertEquals(110, delay(1127)); assertEquals(120, delay(1079))
        assertEquals(140, delay(1201)); assertEquals(140, delay(4131)); assertEquals(140, delay(1059))
        assertEquals(130, delay(1127, 1835), "each piece counts by itself")
    }

    @Test
    fun armour_takes_nothing_off_where_the_world_says_so() {
        core.ServerConstants.DESERT_ARMOUR_HEAT = false
        try {
            assertEquals(150, delay(1163, 1127, 1079, 1201, 4131, 1059)); assertEquals(170, delay(1127, 1835), "cool clothes still help")
        } finally { core.ServerConstants.DESERT_ARMOUR_HEAT = true }
    }

    @Test
    fun a_thirsty_player_drinks_then_eats_a_choc_ice_then_is_hurt() {
        TestUtils.getMockPlayer("heat-drink").use { p ->
            p.location = Location.create(3300, 3080, 0)
            p.inventory.add(Item(1829)); p.inventory.add(Item(6794)); p.inventory.add(Item(1937))
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS, 50); p.skills.lifepoints = 30
            val now = GameWorld.ticks
            EFFECT.invoke(null, p)
            assertEquals(now + 150, p.getAttribute("desert-delay", 0))
            assertEquals(1, p.inventory.getAmount(1831)); assertEquals(1, p.inventory.getAmount(6794), "the waterskin comes first")
            assertEquals(1, p.inventory.getAmount(1935), "the jug's water evaporates")
            EFFECT.invoke(null, p)
            assertEquals(0, p.inventory.getAmount(6794)); assertEquals(37, p.skills.lifepoints)
            val hits = (1..400).map { p.skills.lifepoints = 50; p.impactHandler.impactQueue.clear(); EFFECT.invoke(null, p); 50 - p.skills.lifepoints }
            assertEquals((1..10).toSet(), hits.toSet())
        }
    }

    @Test
    fun a_waterskin_is_drunk_up_before_the_next_is_started() {
        TestUtils.getMockPlayer("heat-emptiest").use { p ->
            p.location = Location.create(3300, 3080, 0)
            for (id in listOf(1823, 1827, 1823, 1825)) p.inventory.add(Item(id)) // 4, 2, 4 and 3 doses
            fun doses() = p.inventory.toArray().filterNotNull().map { (1831 - it.id) / 2 }.sorted()
            for (left in listOf(listOf(1, 3, 4, 4), listOf(0, 3, 4, 4), listOf(0, 2, 4, 4), listOf(0, 1, 4, 4), listOf(0, 0, 4, 4), listOf(0, 0, 3, 4), listOf(0, 0, 2, 4))) {
                EFFECT.invoke(null, p)
                assertEquals(left, doses())
            }
        }
    }

    @Test
    fun each_vessel_pours_the_doses_it_holds() {
        for ((vessel, left) in listOf(1929 to 1823, 1921 to 1825, 1937 to 1827, 227 to 1829)) TestUtils.getMockPlayer("heat-fill").use { p ->
            p.inventory.add(Item(1831)); p.inventory.add(Item(vessel))
            WaterSkinPlugin().handle(NodeUsageEvent(p, 0, p.inventory.get(1), p.inventory.get(0)))
            assertEquals(1, p.inventory.getAmount(left), "$vessel"); assertEquals(0, p.inventory.getAmount(vessel)); assertEquals(0, p.inventory.getAmount(1831))
        }
    }

    @Test
    fun the_heat_reaches_all_of_the_desert_and_nothing_beyond_it() {
        DesertZone().newInstance(null)
        fun hot(x: Int, y: Int) = core.game.world.map.RegionManager.forId((x shr 6 shl 8) or (y shr 6)).regionZones
            .any { it.zone.name == "Desert Zone" && it.borders.insideBorder(x, y, 0) }
        for ((x, y) in listOf(3395 to 3143, 3396 to 3158, 3418 to 3170, 3406 to 3097, 3345 to 3150, 3340 to 3118, 3250 to 3118, 3278 to 3132, 3304 to 3115, 3480 to 3090)) assertTrue(hot(x, y), "$x, $y is desert")
        for ((x, y) in listOf(3304 to 3117, 3308 to 3121, 3293 to 3170, 3293 to 3140, 3325 to 3150, 3332 to 3148, 3200 to 3160, 3094 to 3120, 3170 to 2980, 3430 to 2900, 3358 to 2970, 3170 to 3035)) assertTrue(!hot(x, y), "$x, $y is not")
    }
}
