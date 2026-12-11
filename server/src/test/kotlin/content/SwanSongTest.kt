package content

import TestUtils
import content.data.Quests
import content.quest.swansong.SwanSong
import content.quest.swansong.SwanSongListeners
import core.api.getVarbit
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Swan Song: the stage-to-varbit table, Franklin's press and the west wall, and the monkfish gate. */
class SwanSongTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(SwanSong())
            SwanSongListeners().defineListeners()
        }
    }

    private val Q = SwanSong.Companion
    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SWAN_SONG), stage)
    /** The use-with handler, run as it is when the player has walked to the scenery (the walk itself is the engine's). */
    private fun use(p: Player, item: Int, scenery: Int, loc: Location) =
        InteractionListeners.get(item, scenery, IntType.SCENERY.ordinal)!!.invoke(p, Item(item), Scenery(scenery, loc))

    @Test
    fun the_quest_varbit_is_the_caches_numbering() {
        TestUtils.getMockPlayer("swan-varbit").use { p ->
            stage(p, Q.WOM_AT_COLONY); SwanSong.sync(p)
            assertEquals(30, getVarbit(p, Q.VARBIT))
            stage(p, Q.ENTERED); SwanSong.sync(p)
            assertEquals(55, getVarbit(p, Q.VARBIT))
            stage(p, Q.DECLINED); SwanSong.sync(p)
            assertEquals(95, getVarbit(p, Q.VARBIT))
            stage(p, Q.COMPLETE); SwanSong.sync(p)
            assertEquals(200, getVarbit(p, Q.VARBIT))
            assertEquals(6, getVarbit(p, Q.VB_ARNOLD))
            assertEquals(5, SwanSong.wallsPatched(p))
        }
    }

    @Test
    fun logs_tinderbox_bars_and_sheets_patch_the_west_wall() {
        TestUtils.getMockPlayer("swan-wall").use { p ->
            stage(p, Q.JOBS)
            SwanSong.setVb(p, Q.VB_FRANKLIN, 1)
            p.inventory.add(Item(Items.LOGS_1511), Item(Items.TINDERBOX_590), Item(Items.IRON_BAR_2351, 2), Item(Items.HAMMER_2347))
            val box = Location(2343, 3675, 0); val press = Location(2341, 3675, 0)
            use(p, Items.IRON_BAR_2351, SwanSongListeners.PRESS_COLD, press)
            assertEquals(0, p.inventory.getAmount(Q.IRON_SHEET))
            use(p, Items.LOGS_1511, SwanSongListeners.FIREBOX_EMPTY, box)
            assertEquals(2, getVarbit(p, Q.VB_FRANKLIN))
            use(p, Items.TINDERBOX_590, SwanSongListeners.FIREBOX_LOGS, box)
            assertEquals(3, getVarbit(p, Q.VB_FRANKLIN))
            use(p, Items.IRON_BAR_2351, SwanSongListeners.PRESS_HOT, press)
            assertEquals(1, p.inventory.getAmount(Q.IRON_SHEET))
            use(p, Q.IRON_SHEET, 14945, Location(2311, 3686, 0))
            assertEquals(1, getVarbit(p, 2102))
            assertEquals(1, SwanSong.wallsPatched(p))
        }
    }

    @Test
    fun monkfish_need_the_quest() {
        TestUtils.getMockPlayer("swan-gate").use { p ->
            assertFalse(SwanSong.mayFishMonkfish(p))
            stage(p, Q.COMPLETE)
            assertTrue(SwanSong.mayFishMonkfish(p))
        }
    }
}
