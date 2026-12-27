package tests

import TestUtils
import content.skill.MakeX
import content.skill.thieving.ThievingOptionPlugin
import core.game.node.Node
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** A click made while the character is at something else still counts, as in OSRS. */
class BusyClickTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun option(n: Node, name: String) = n.interaction.options.first { it != null && it.name.equals(name, true) }.index

    @Test fun whatWasJustStolenCanBeDroppedAtOnce() {
        ThievingOptionPlugin().newInstance(null)
        core.plugin.ClassScanner.loadContentInterface(core.game.global.action.DropListener())
        val at = Location.create(2972, 3534, 0) // an open field, no guards
        val stall = Scenery(34384, at, 10, 0).also { SceneryBuilder.add(it) }
        try {
            TestUtils.getMockPlayer("stealdrop").use { p ->
                p.location = at.transform(0, -1, 0)
                p.skills.setStaticLevel(Skills.THIEVING, 99); p.skills.setLevel(Skills.THIEVING, 99)
                PacketProcessor.enqueue(Packet.SceneryAction(p, option(stall, "steal-from"), 34384, at.x, at.y))
                var took = 0
                while (p.inventory.isEmpty && took++ < 12) TestUtils.advanceTicks(1, false)
                val loot = p.inventory.get(0)
                PacketProcessor.enqueue(Packet.ItemAction(p, option(loot, "drop"), loot.id, 0, 149, 0))
                TestUtils.advanceTicks(2, false)
                assertTrue(p.inventory.isEmpty, "stolen after $took ticks and still in the pack two ticks after the click")
            }
        } finally { RegionManager.getObject(at)?.let { SceneryBuilder.remove(it) } }
    }

    @Test fun logsAreCutOnTheWayToABankBooth() {
        core.plugin.ClassScanner.loadContentInterface(content.skill.fletching.LogCraftableListeners())
        core.plugin.ClassScanner.loadContentInterface(content.scenery.BankBoothListener())
        RegionManager.forId(12853).also { core.game.world.map.Region.load(it) }
        val booth = (3180..3190).flatMap { x -> (3432..3446).mapNotNull { y -> RegionManager.getObject(Location.create(x, y, 0)) } }
            .first { b -> b.interaction.options.any { it?.name.equals("open", true) } } // Varrock's west bank
        TestUtils.getMockPlayer("fletchwalk").use { p ->
            p.interfaceManager.openDefaultTabs()
            p.location = Location.create(3202, 3430, 0)
            p.inventory.add(Item(Items.KNIFE_946), Item(Items.LOGS_1511, 5))
            PacketProcessor.enqueue(Packet.SceneryAction(p, option(booth, "open"), booth.id, booth.location.x, booth.location.y))
            TestUtils.advanceTicks(2, false)
            PacketProcessor.enqueue(Packet.UseWithItem(p, Items.KNIFE_946, Items.LOGS_1511, 0, 1, 149, 149, 0, 0))
            TestUtils.advanceTicks(1, false)
            MakeX.make(p, 0, 3)
            TestUtils.advanceTicks(4, false)
            assertTrue(p.inventory.contains(Items.ARROW_SHAFT_52, 15), "cut on the way")
            assertTrue(p.walkingQueue.hasPath(), "and still walking, at ${p.location}")
            // a new click on the booth ends it
            PacketProcessor.enqueue(Packet.SceneryAction(p, option(booth, "open"), booth.id, booth.location.x, booth.location.y))
            TestUtils.advanceTicks(1, false)
            val left = p.inventory.getAmount(Items.LOGS_1511)
            repeat(30) { if (!p.bank.isOpen) TestUtils.advanceTicks(1, false) }
            assertTrue(p.bank.isOpen, "the bank opens at ${p.location}")
            assertEquals(left, p.inventory.getAmount(Items.LOGS_1511), "the click ended the cutting")
        }
    }
}
