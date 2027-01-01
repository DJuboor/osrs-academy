package tests

import MockSession
import TestUtils
import content.data.EnchantedJewellery
import content.item.ItemOps
import content.item.KeptOnDeath
import content.skill.Kind
import content.skill.SkillingGem
import content.skill.SkillingItems
import content.skill.SkillingRewards
import content.skill.SkillingRing
import content.skill.SkillingTasks
import content.skill.SkillingUnlock
import content.skill.Target
import content.skill.crafting.JewelleryCrafting
import content.skill.slayer.Capability
import content.skill.slayer.SlayerItems
import content.skill.slayer.SuperiorItems
import core.api.EquipmentSlot
import core.cache.def.impl.ItemDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The gatherer's ring and harvest gem (content.skill.SkillingRing), and the full Gatherer's outfit's help on task (GatherersOutfit.extra). */
class SkillingRingTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            SkillingRing.Listener().defineListeners()
            SkillingRewards.Listener().defineListeners()
        }
    }

    private val player = TestUtils.getMockPlayer("skillingring")
    private val state get() = SkillingTasks.of(player)
    private val place = EnchantedJewellery.GATHERERS_RING.locations[0]

    @AfterEach fun close() = player.close()

    private fun teleport(slot: Int = 0) {
        player.location = core.ServerConstants.HOME_LOCATION!!
        val ring = player.inventory[slot]
        Assertions.assertTrue(InteractionListeners.run(ring.id, IntType.ITEM, "teleport", player, ring))
        TestUtils.advanceTicks(8, false)
        Assertions.assertEquals(place, player.location)
    }

    @Test fun theRingLandsOnAFreeTileByTheMaster() {
        core.game.world.map.Region.load(RegionManager.forId(place.regionId))
        Assertions.assertFalse(RegionManager.isClipped(place))
        Assertions.assertTrue(place.withinDistance(core.game.world.map.Location(2996, 3368, 0), 2))
    }

    /** As the ring of slaying and the amulet of glory. */
    @Test fun itsTeleportWorksUpToLevel30OfTheWilderness() {
        val zone = core.game.world.map.zone.impl.WildernessZone.getInstance()
        player.details.rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER // an administrator teleports from anywhere
        for ((level, goes) in listOf(20 to true, 30 to true, 31 to false)) for (ring in listOf(SkillingRing.RINGS[0], SkillingRing.ETERNAL)) {
            player.skullManager.level = level
            Assertions.assertEquals(goes, zone.teleport(player, 1, Item(ring)), "${Item(ring).name}, level $level")
        }
        player.skullManager.level = 21
        Assertions.assertFalse(zone.teleport(player, 1, null))
        player.skullManager.level = 0
    }

    @Test fun eachTeleportUsesAChargeAndTheLastLeavesTheGem() {
        player.inventory.add(Item(SkillingRing.RINGS[6]))
        teleport()
        Assertions.assertEquals(SkillingRing.RINGS[7], player.inventory[0].id)
        teleport()
        Assertions.assertEquals(listOf(SkillingGem.ID), player.inventory.toArray().filterNotNull().map { it.id })
    }

    @Test fun aWornRingsLastChargeGivesTheGemToo() {
        val ring = Item(SkillingRing.RINGS[7])
        player.equipment.replace(ring, EquipmentSlot.RING.ordinal)
        SkillingRing.teleport(player, player.equipment[EquipmentSlot.RING.ordinal])
        TestUtils.advanceTicks(10, false)
        Assertions.assertNull(player.equipment[EquipmentSlot.RING.ordinal])
        Assertions.assertEquals(1, player.inventory.getAmount(SkillingGem.ID))
    }

    private fun crafter(level: Int, vararg gems: Int) {
        player.setAttribute("slayer-manager", content.skill.slayer.SlayerManager(player))
        player.skills.setStaticLevel(Skills.CRAFTING, level)
        player.skills.setLevel(Skills.CRAFTING, level)
        player.inventory.add(Item(Items.RING_MOULD_1592), Item(Items.GOLD_BAR_2357, 2), *gems.map { Item(it) }.toTypedArray())
    }

    private fun count(id: Int) = player.inventory.getAmount(id)

    /** The slayer rings' level and unlock, in the furnace's window: the gatherer's gem's ring first, then the harvest gem's. */
    @Test fun theFurnaceMakesBothRingsAsItDoesTheSlayerRings() {
        crafter(74, SkillingGem.ID, SkillingRing.GEM)
        val slayer = content.skill.slayer.SlayerManager.getInstance(player)
        fun make() {
            content.interfaces.JewelleryInterface().handle(player, core.game.component.Component(446), 155, 35, -1, -1)
            TestUtils.advanceTicks(10, false)
        }
        slayer.flags.unlockRing()
        make()
        Assertions.assertEquals(0, count(SkillingRing.RINGS[0]), "not at 74")
        player.skills.setStaticLevel(Skills.CRAFTING, 75)
        player.skills.setLevel(Skills.CRAFTING, 75)
        make()
        Assertions.assertEquals(listOf(1, 0, 1, 1), listOf(SkillingRing.RINGS[0], SkillingGem.ID, SkillingRing.GEM, Items.GOLD_BAR_2357).map(::count))
        make()
        Assertions.assertEquals(listOf(1, 0, 0), listOf(SkillingRing.ETERNAL, SkillingRing.GEM, Items.GOLD_BAR_2357).map(::count))
        repeat(2) { teleport(player.inventory.getSlot(Item(SkillingRing.ETERNAL))) }
        Assertions.assertEquals(1, count(SkillingRing.ETERNAL), "no charge to use up")
    }

    @Test fun aGemOnTheFurnaceMakesItsOwnRingOnceRingBlingIsBought() {
        crafter(75, Items.ENCHANTED_GEM_4155, SkillingGem.ID, SkillingRing.GEM)
        fun use(gem: Int) { JewelleryCrafting.makeFromGem(player, gem); TestUtils.advanceTicks(10, false) }
        use(SkillingRing.GEM)
        Assertions.assertEquals(0, count(SkillingRing.ETERNAL), "not before Ring bling")
        state.points = SkillingUnlock.RING_BLING.cost
        SkillingUnlock.RING_BLING.buy(player)
        Assertions.assertEquals(0, state.points)
        Assertions.assertFalse(Capability.RING_BLING.has(player), "the ring of slaying is the Slayer masters' to teach")
        use(SkillingRing.GEM)
        Assertions.assertEquals(listOf(1, 1, 1), listOf(SkillingRing.ETERNAL, SkillingGem.ID, Items.ENCHANTED_GEM_4155).map(::count))
        use(SkillingGem.ID)
        Assertions.assertEquals(1, count(SkillingRing.RINGS[0]))
    }

    /** What can be traded, dropped with a Destroy and kept on death is the slayer versions'. */
    @Test fun theyAreTradeableAndKeptAsTheSlayerVersions() {
        val twins = SlayerItems.RINGS.zip(SkillingRing.RINGS) + (SuperiorItems.ETERNAL_RING to SkillingRing.ETERNAL) +
            (SuperiorItems.ETERNAL_GEM to SkillingRing.GEM) + (Items.ENCHANTED_GEM_4155 to SkillingGem.ID)
        for ((theirs, ours) in twins) {
            val a = ItemDefinition.forId(theirs)
            val b = ItemDefinition.forId(ours)
            Assertions.assertEquals(a.isTradeable, b.isTradeable, b.name)
            Assertions.assertEquals(a.options.last().lowercase(), b.options.last().lowercase(), b.name)
            Assertions.assertEquals(KeptOnDeath.isAlwaysKept(theirs), KeptOnDeath.isAlwaysKept(ours), b.name)
        }
        Assertions.assertTrue(twins.none { ItemDefinition.forId(it.second).isTradeable }, "none can be traded")
    }

    @Test fun theGemComesOnceInAHundredRichPickings() {
        SkillingRing.rollGem(player, 1)
        Assertions.assertEquals(1, player.inventory.getAmount(SkillingRing.GEM))
        var gems = 0
        repeat(40_000) {
            player.inventory.clear()
            SkillingRing.rollGem(player)
            gems += player.inventory.getAmount(SkillingRing.GEM)
        }
        Assertions.assertTrue(gems in 300..500, "$gems in 40,000")
    }

    @Test fun theObjsAreRingsWithTheOptions() {
        for ((i, id) in (SkillingRing.RINGS + SkillingRing.ETERNAL).withIndex()) {
            val def = ItemDefinition.forId(id)
            Assertions.assertEquals(if (i < 8) "Gatherer's ring(${8 - i})" else "Gatherer's ring (eternal)", def.name)
            Assertions.assertEquals(listOf("Teleport", "Check", "Get new task"), ItemOps.options(id, ItemOps.WORN))
            Assertions.assertEquals(listOf(null, "Wear", "Teleport", "Check", "Drop"), def.options.toList())
            Assertions.assertEquals(listOf("Get new task"), ItemOps.options(id, ItemOps.BACKPACK))
        }
        Assertions.assertEquals("Harvest gem", ItemDefinition.forId(SkillingRing.GEM).name)
    }

    @Test fun theBuyTabSellsTheRing() {
        val ring = SkillingRewards.BUY_LIST.last()
        Assertions.assertEquals(75, ring.cost)
        state.points = ring.cost
        Assertions.assertNull(ring.buy(player))
        Assertions.assertEquals(1, player.inventory.getAmount(SkillingRing.RINGS[0]))
        Assertions.assertEquals(0, state.points)
    }

    private fun wear(vararg pieces: Int) {
        val slots = mapOf(SkillingItems.HAT to EquipmentSlot.HEAD, SkillingItems.TOP to EquipmentSlot.CHEST, SkillingItems.LEGS to EquipmentSlot.LEGS, SkillingItems.BOOTS to EquipmentSlot.FEET)
        for (p in pieces) player.equipment.replace(Item(p), slots.getValue(p).ordinal)
    }

    @Test fun theLastPiecePutOnSaysWhatTheOutfitDoesAndALoginDoesNot() {
        val session = player.details.session as MockSession
        fun told(): Boolean {
            TestUtils.advanceTicks(3, false)
            core.net.packet.PacketWriteQueue.flush()
            return session.receivedPackets.any { "Your Gatherer's outfit is complete" in String(it.payload, Charsets.ISO_8859_1) }.also { session.receivedPackets.clear() }
        }
        val boots = Item(SkillingItems.BOOTS)
        wear(SkillingItems.HAT, SkillingItems.TOP, SkillingItems.LEGS)
        InteractionListeners.run(boots.id, player, boots, true)
        wear(SkillingItems.BOOTS)
        Assertions.assertFalse(told(), "put back on by a login")
        player.equipment.remove(boots)
        player.inventory.add(boots)
        core.game.global.action.EquipHandler().handleEquip(player, player.inventory[0])
        Assertions.assertTrue(told())
    }

    @Test fun theFullOutfitMakesOneInTwentyCountTwiceOnEveryKindOfTask() {
        fun left(target: Target, id: Int = target.ids[0]): Int {
            SkillingTasks.assign(player, target)
            state.amount = 10_000
            repeat(2_000) { SkillingTasks.gathered(player, target.kind, id, 1) }
            return state.amount
        }
        wear(SkillingItems.HAT, SkillingItems.TOP, SkillingItems.LEGS)
        Assertions.assertEquals(8_000, left(Target.IRON_ORE), "a piece short")
        wear(SkillingItems.BOOTS)
        for (kind in Kind.values()) {
            val twice = 8_000 - left(Target.values().first { it.kind == kind })
            Assertions.assertTrue(twice in 50..150, "$kind: $twice of 2,000")
        }
        Assertions.assertEquals(10_000, left(Target.IRON_ORE, Target.COAL.ids[0]), "not the task's")
        SkillingTasks.assign(player, Target.IRON_ORE)
        state.amount = 30
        val done = state.completed
        SkillingTasks.gathered(player, Kind.MINE, Target.IRON_ORE.ids[0], 1_000)
        Assertions.assertEquals(0 to done + 1, state.amount to state.completed, "never below nothing, and done once")
    }
}
