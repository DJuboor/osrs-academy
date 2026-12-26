package tests

import TestUtils
import core.ServerStore
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.relay.Common

@Suppress("UNCHECKED_CAST")
/** What a world's players share goes from one server to another once (platform.relay.Common); here both are this one. */
class CommonTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val at = Location.create(3200, 3200, 0)
    private fun lies(id: Int) = GroundItemManager.getItems().filter { it.id == id && it.location == at }
    private fun drop(id: Int, p: Player) = GroundItemManager.create(GroundItem(Item(id, 3), at, p.details.uid, GameWorld.ticks + 90))
    private fun sent(o: JSONObject) = JSONParser().parse(o.toJSONString()) as JSONObject

    @Test fun whatLiesOnTheGroundIsOnOneServerAndAStayersGoesWithThem() {
        TestUtils.getMockPlayer("common_goes").use { goes -> TestUtils.getMockPlayer("common_stays").use { stays ->
            drop(526, goes); drop(532, stays)
            val world = sent(Common.pack(listOf(stays)))
            assertTrue(lies(526).isEmpty(), "gone here once it is sent"); assertEquals(1, lies(532).size, "still theirs to pick up")
            Common.unpack(world)
            assertEquals(listOf(3), lies(526).map { it.amount }); assertEquals(goes.details.uid, lies(526).single().dropperUid)
            assertEquals(GameWorld.ticks + 90, lies(526).single().decayTime)
            val with = sent(Common.of(listOf(stays)))
            assertTrue(lies(532).isEmpty())
            Common.add(with)
            assertEquals(1, lies(532).size); assertEquals(1, lies(526).size, "sent once")
        } }
    }

    @Test fun aLanderSailsWhenItWasTo() {
        core.game.activity.ActivityManager.register(content.minigame.pestcontrol.PestControlActivityPlugin())
        val a = platform.bots.minigames.pestcontrol.Lander.NOVICE.activity!!
        a.sailsIn(260)
        val world = sent(Common.pack(emptyList()))
        a.sailsIn(480); Common.unpack(world)
        assertEquals(260, a.ticksToDeparture())
        Common.unpack(sent(Common.pack(emptyList())).also { (it["landers"] as MutableList<Any?>)[0] = 3L })
        assertEquals(60, a.ticksToDeparture(), "not before its crew is here")
        a.sailsIn(480); Common.unpack(world.also { it.remove("landers") })
        assertEquals(480, a.ticksToDeparture(), "an older server says nothing of it")
    }

    @Test fun thePartyChestGoesWithItsCount() {
        val chest = content.area.falador.PartyRoomPlugin.getChestQueue(); val balloons = content.area.falador.PartyRoomPlugin.getBalloonManager()
        chest.add(Item(4151)); balloons.start()
        val world = sent(Common.pack(emptyList()))
        assertTrue(chest.isEmpty); assertFalse(balloons.isCountingDown, "gone here once it is sent")
        Common.unpack(world)
        assertEquals(1, chest.getAmount(4151)); assertTrue(balloons.isCountingDown)
        assertEquals(0, sent(Common.pack(emptyList())).let { Common.unpack(it.also { w -> w.remove("party") }); chest.getAmount(4151) }, "an older server says nothing of it")
    }

    @Test fun whatTheStoreGetsAfterItWentGoesWithTheNextWhoLeaveAndUndoesNothingThere() {
        val daily = ServerStore.getArchive("daily-common-test")
        daily["a"] = 1L
        val world = sent(Common.pack(emptyList()))
        daily["b"] = 2L
        val with = sent(Common.of(emptyList()))
        Common.unpack(world)
        assertNull(daily["b"])
        daily["a"] = 5L // since, on the next server
        Common.add(with)
        assertEquals(5L, daily["a"]); assertEquals(2L, daily["b"])
        ServerStore.fileMap.remove("daily-common-test")
    }
}
