package content

import MockSession
import TestUtils
import content.data.Quests
import content.quest.thefeud.FeudHooks
import content.quest.thefeud.FeudListeners
import content.quest.thefeud.FeudSafe
import content.quest.thefeud.FeudSafeInterface
import content.quest.thefeud.TheFeud
import core.api.getVarbit
import core.api.inInventory
import core.api.removeItem
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.InterfaceListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The safe behind the mayor's landscape, pressed as a player presses it: the picture searched, its box clicked away, the dial turned. */
class FeudSafeTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TheFeud())
            FeudListeners().defineListeners()
            FeudSafeInterface().defineInterfaceListeners()
        }
    }

    private fun with(name: String, stage: Int = TheFeud.COAST_CLEAR, run: (Player) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_FEUD), stage)
        run(p)
    }

    private fun open(p: Player) = p.interfaceManager.opened?.id
    private fun box(p: Player) = p.interfaceManager.chatbox?.id
    private fun wait(ticks: Int) = TestUtils.advanceTicks(ticks, false)

    private fun search(p: Player) {
        InteractionListeners.get(6276, IntType.SCENERY.ordinal, "search")!!.invoke(p, Scenery(6276, Location.create(3374, 2974, 1)))
        assertNull(open(p), "the box about the picture comes first, alone")
        p.dialogueInterpreter.handle(box(p)!!, 0)
        assertEquals(FeudSafe.IFACE, open(p))
        assertNull(p.dialogueInterpreter.dialogue, "nothing else is said as the safe shows")
    }

    private fun button(p: Player, id: Int) { InterfaceListeners.run(p, p.interfaceManager.opened!!, 155, id, -1, -1) }
    private fun turn(p: Player, vararg numbers: Int) = numbers.forEach { button(p, FeudSafe.ONE + it - 1); wait(FeudSafe.TURN_TICKS) }
    private fun numbers(p: Player) = getVarbit(p, TheFeud.VB_SAFE_DIGITS)

    @Test
    fun the_right_numbers_open_the_door_and_give_the_jewels() = with("safe-right") { p ->
        search(p)
        turn(p, 1, 1, 2, 3, 5)
        assertEquals(5, numbers(p))
        button(p, FeudSafe.ONE + 7)
        wait(FeudSafe.EMPTIED_TICKS - 1)
        assertEquals(FeudSafe.IFACE, open(p), "the door is seen to open")
        assertFalse(inInventory(p, TheFeud.JEWELS_ITEM))
        wait(2)
        assertNull(open(p))
        assertTrue(inInventory(p, TheFeud.JEWELS_ITEM))
        assertEquals(TheFeud.JEWELS, TheFeud.stage(p))
        assertEquals(0, numbers(p))
    }

    @Test
    fun wrong_numbers_clank_on_the_next_press_and_the_safe_opens_clean_again() = with("safe-wrong") { p ->
        search(p)
        turn(p, 1, 2, 3, 4, 5, 6)
        assertEquals(FeudSafe.IFACE, open(p))
        assertEquals(1, getVarbit(p, TheFeud.VB_SAFE_WRONG))
        turn(p, 7)
        assertNull(open(p))
        assertEquals(213, box(p), "the long line takes the box of four lines")
        p.dialogueInterpreter.handle(box(p)!!, 0)
        search(p) // the old fault: the same message stood over the newly opened safe
        turn(p, 1, 1, 2, 3, 5, 8)
        wait(FeudSafe.EMPTIED_TICKS)
        assertTrue(inInventory(p, TheFeud.JEWELS_ITEM))
    }

    @Test
    fun reset_starts_the_numbers_over() = with("safe-reset") { p ->
        search(p)
        turn(p, 9, 9, 9)
        button(p, FeudSafe.RESET)
        assertEquals(0, numbers(p))
        assertEquals(0, getVarbit(p, TheFeud.VB_SAFE_WRONG))
        assertEquals(FeudSafe.IFACE, open(p))
        turn(p, 1, 1, 2, 3, 5, 8)
        wait(FeudSafe.EMPTIED_TICKS)
        assertTrue(inInventory(p, TheFeud.JEWELS_ITEM))
    }

    @Test
    fun every_button_is_its_own_number_and_a_press_too_soon_is_not_taken() = with("safe-buttons") { p ->
        search(p)
        for (n in 1..6) {
            button(p, FeudSafe.ONE + n - 1)
            button(p, FeudSafe.ONE + n - 1)
            assertEquals(n, numbers(p))
            wait(FeudSafe.TURN_TICKS)
        }
        assertEquals((1893 downTo 1888).toList(), anims(p).filter { it != 65535 })
    }

    @Test
    fun closing_the_window_while_the_door_opens_gives_nothing() = with("safe-closed") { p ->
        search(p)
        turn(p, 1, 1, 2, 3, 5)
        button(p, FeudSafe.ONE + 7)
        wait(2)
        p.interfaceManager.close()
        wait(FeudSafe.EMPTIED_TICKS)
        assertFalse(inInventory(p, TheFeud.JEWELS_ITEM))
        assertEquals(0, numbers(p))
        assertEquals(TheFeud.COAST_CLEAR, TheFeud.stage(p))
    }

    @Test
    fun a_full_pack_leaves_the_jewels_in_the_safe() = with("safe-full") { p ->
        p.inventory.add(Item(Items.BUCKET_1925, 28))
        search(p)
        turn(p, 1, 1, 2, 3, 5, 8)
        wait(FeudSafe.EMPTIED_TICKS)
        assertEquals(TheFeud.COAST_CLEAR, TheFeud.stage(p))
        assertNotNull(p.dialogueInterpreter.dialogue)
        p.dialogueInterpreter.close()
        removeItem(p, Item(Items.BUCKET_1925, 1))
        search(p)
        turn(p, 1, 1, 2, 3, 5, 8)
        wait(FeudSafe.EMPTIED_TICKS)
        assertTrue(inInventory(p, TheFeud.JEWELS_ITEM))
    }

    @Test
    fun lost_jewels_are_found_again_until_the_operator_has_them() = with("safe-lost", TheFeud.JEWELS) { p ->
        fun crack() { search(p); turn(p, 1, 1, 2, 3, 5, 8); wait(FeudSafe.EMPTIED_TICKS); p.interfaceManager.closeChatbox(); p.dialogueInterpreter.close() }
        crack()
        assertEquals(1, p.inventory.getAmount(TheFeud.JEWELS_ITEM))
        crack()
        assertEquals(1, p.inventory.getAmount(TheFeud.JEWELS_ITEM))
        removeItem(p, Item(TheFeud.JEWELS_ITEM))
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_FEUD), TheFeud.TRAITOR_HUNT)
        crack()
        assertFalse(inInventory(p, TheFeud.JEWELS_ITEM))
    }

    /** What the client is told of the safe's model (packet 36, the animation after the component) and the sounds (a packet of six bytes, its code put in by hand). */
    private fun anims(p: Player) = (p.session as MockSession).getPacketsWithOpcode(36).map { (it[4].toInt() and 255) or (it[5].toInt() and 255 shl 8) }
    private fun sounds(p: Player) = (p.session as MockSession).getPacketsWithOpcode(-1).filter { it.size == 6 }
        .map { (it[1].toInt() and 255 shl 8) or (it[2].toInt() and 255) }

    @Test
    fun the_dial_turns_to_each_number_and_back_and_the_door_swings_open_with_their_sounds() = with("safe-shown") { p ->
        search(p)
        wait(1) // packets go out at the tick's end
        (p.session as MockSession).clear()
        turn(p, 1, 1, 2, 3, 5, 8)
        wait(FeudSafe.EMPTIED_TICKS)
        // at rest (65535) between two turns to the same number, or the client would not turn it the second time
        assertEquals(listOf(1893, 65535, 1893, 65535), anims(p).take(4))
        assertEquals(listOf(1893, 1893, 1892, 1891, 1889, 1886, 1883), anims(p).filter { it != 65535 })
        assertEquals(List(6) { 1845 } + 1846, sounds(p).filter { it in 1844..1846 })
    }

    @Test
    fun reset_and_a_wrong_code_clank() = with("safe-clank") { p ->
        search(p)
        wait(1) // packets go out at the tick's end
        (p.session as MockSession).clear()
        button(p, FeudSafe.RESET)
        wait(1)
        assertEquals(listOf(1844), sounds(p))
        turn(p, 9, 9, 9, 9, 9, 9, 9)
        assertEquals(listOf(1844) + List(6) { 1845 } + 1844, sounds(p).filter { it in 1844..1846 })
        assertEquals(6, anims(p).count { it == 1885 }, "pressed again while it turns, it turns again")
    }
}
