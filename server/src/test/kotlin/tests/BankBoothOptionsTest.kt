package tests

import TestUtils
import content.scenery.BankBoothListener
import core.cache.Cache
import core.cache.def.impl.SceneryDefinition
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer

/** The cache edit in server/tools/cache: every booth the listener handles has one "Open" and keeps "Collect". */
class BankBoothOptionsTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun everyLocDefinitionLoads() {
        // Each definition decodes to its terminating opcode 0 and not a byte further.
        for (id in 0 until Cache.getObjectDefinitionsSize()) {
            val data = Cache.getIndexes()[16].getFileData(SceneryDefinition.getContainerId(id), id and 0xff) ?: continue
            val buffer = ByteBuffer.wrap(data)
            SceneryDefinition.parseDefinition(id, buffer)
            Assertions.assertEquals(0, buffer.remaining(), "loc $id")
            Assertions.assertEquals(0.toByte(), data.last(), "loc $id")
        }
    }

    @Test fun lunarIsleBoothsAndBothBankersWorkFromThePublicSide() {
        content.interfaces.BankInterface().defineInterfaceListeners()
        val listener = BankBoothListener()
        listener.defineListeners()
        listener.defineDestinationOverrides()
        val banker = content.npc.BankerNPC()
        banker.defineListeners()
        banker.defineDestinationOverrides()
        core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(8253))
        for (x in 2097..2099) for (teller in listOf(false, true)) {
            if (teller && x == 2099) continue
            TestUtils.getMockPlayer("l$x$teller", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { p ->
                p.location = core.game.world.map.Location.create(2098, 3916, 0)
                p.inventory.add(core.game.node.item.Item(9083))
                Assertions.assertTrue(core.api.hasSealOfPassage(p))
                val npc = if (teller) banker.construct(4519, core.game.world.map.Location.create(x,3921,0)).also { it.init() } else null
                try {
                    TestUtils.advanceTicks(1, false)
                    ClientView.watch(p)
                    TestUtils.advanceTicks(2, false)
                    val booth = core.game.world.map.RegionManager.getObject(x,3920,0,16700)!!
                    Assertions.assertFalse(content.npc.BankerNPC.checkLunarIsleRestriction(p, booth))
                    val target = npc ?: booth
                    val op = if (npc == null) 0 else npc.definition.options.indexOfFirst { it.equals("bank", true) }
                    TestUtils.simulateInteraction(p, target, op)
                    TestUtils.advanceTicks(10, false)
                    Assertions.assertTrue(p.bank.isOpen, "teller=$teller option=$op x=$x from ${p.location}")
                    Assertions.assertTrue(p.location.y < 3920)
                } finally { npc?.clear() }
            }
        }
    }

    @Test fun boothsSayOpen() {
        Assertions.assertEquals(listOf("Open", null, "Collect", null, null), SceneryDefinition.forId(2213).options.toList())
        Assertions.assertEquals(listOf("Open", null, null, null, null), SceneryDefinition.forId(3045).options.toList())
        // Booths without a Use (no options at all, or 12799's Search) are left as they were.
        for (id in BankBoothListener.BANK_BOOTHS) {
            val options = SceneryDefinition.forId(id).options.toList()
            Assertions.assertTrue(options.none { it == "Use" || it == "Use-quickly" }, "booth $id: $options")
        }
        Assertions.assertEquals(24, BankBoothListener.BANK_BOOTHS.count { "Open" in SceneryDefinition.forId(it).options })
    }

    @Test fun editListMirrorsListener() {
        val edits = File("tools/cache/src/Edits.kt").readText()
        val listed = Regex("""val BANK_BOOTHS = listOf\(([^)]*)\)""").find(edits)!!.groupValues[1]
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }.map { it.toInt() }
        Assertions.assertEquals(BankBoothListener.BANK_BOOTHS.toList(), listed)
    }
}
