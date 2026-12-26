package content

import TestUtils
import content.minigame.dungeoneering.Boss
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.JournalListeners
import content.minigame.dungeoneering.Journals
import core.cache.def.impl.IfaceDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Daemonheim's journals: where each is found, kept once picked up and never dropped again, read from the tutor's list. */
class JournalsTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); JournalListeners().also { it.defineListeners(); it.defineInterfaceListeners() } } }

    @Test fun every_journal_has_its_text_and_a_book_in_the_journal_window() {
        assertEquals(42, Journals.ALL.size)
        for (s in Journals.Series.values()) for (i in s.ids.indices) {
            assertTrue(Journals.TEXTS[s.ids[i]].orEmpty().isNotEmpty(), "text of ${s.ids[i]}")
            assertEquals("Read", IfaceDefinition.forId(Journals.IFACE, s.book(i)).ops?.firstOrNull { !it.isNullOrEmpty() }, "${s.name} book $i")
            assertEquals(s.firstSlot + i, IfaceDefinition.forId(Journals.IFACE, s.book(i)).overlayer and 0xffff, "${s.name} book $i sits in its slot")
        }
    }

    @Test fun each_is_found_where_the_wiki_says() {
        assertEquals(17108, Journals.chronicle(1)); assertEquals(17108, Journals.chronicle(2)); assertEquals(17125, Journals.chronicle(35))
        assertEquals(17144, Journals.letter(5)); assertEquals(17145, Journals.letter(6)); assertEquals(17149, Journals.letter(29)); assertNull(Journals.letter(30))
        assertEquals(17127, Journals.BOSS[Boss.ICY_BONES])
        assertTrue(Journals.BOSS.values.all { it in Journals.ALL })
        assertEquals(Boss.values().filter { it.lastFloor <= 35 && !Journals.BOSS.containsKey(it) }, emptyList<Boss>(), "a boss of the floors that have them with none")
    }

    @Test fun a_journal_picked_up_is_kept_and_not_dropped_again() {
        val p = TestUtils.getMockPlayer("dgj-keep").also { it.inventory.clear() }
        try {
            val at = p.location
            Journals.drop(p, 17127, at)
            val g = GroundItemManager.getItems().first { it.id == 17127 && it.location == at }
            assertTrue(g.isRemainPrivate, "only its finder sees it")
            InteractionListeners.run(17127, IntType.GROUNDITEM, "take", p, g)
            TestUtils.advanceTicks(3, false)
            assertTrue(p.inventory.containsItem(Item(17127)))
            assertTrue(17127 in Journals.kept(p))
            p.inventory.clear()
            val before = GroundItemManager.getItems().count { it.id == 17127 }
            Journals.drop(p, 17127, at)
            assertEquals(before, GroundItemManager.getItems().count { it.id == 17127 }, "kept: never dropped again")
            Journals.open(p)
            assertEquals(Journals.IFACE, p.interfaceManager.opened?.id)
            Journals.click(p, Journals.Series.MISC.book(1))
            assertEquals(content.diary.DiaryJournal.JOURNAL, p.interfaceManager.opened?.id, "Troll scrawlings read from the list")
        } finally { p.close() }
    }

    @Test fun the_skeletal_horde_leaves_the_skinweavers_journal() {
        val p = TestUtils.getMockPlayer("dgj-horde").also { it.inventory.clear(); it.equipment.clear() }
        val d = Dungeon(DungeonSettings(12, 1, DungeonSize.SMALL, 1), listOf(p), boss = Boss.DIVINE_SKINWEAVER).also { it.start() }
        try {
            TestUtils.advanceTicks(2, false)
            d.open(d.layout.boss)
            fun lies() = GroundItemManager.getItems().firstOrNull { it.id == 17132 && d.map.roomAt(it.location) == d.layout.boss }
            var kills = 0
            while (lies() == null && kills++ < 200) { d.cleared = false; d.bossKilled() } // one kill in four
            val g = lies() ?: fail("not in $kills kills")
            p.location = g.location
            InteractionListeners.run(17132, IntType.GROUNDITEM, "take", p, g)
            TestUtils.advanceTicks(3, false)
            assertTrue(17132 in Journals.kept(p))
            Journals.open(p)
            Journals.click(p, Journals.Series.MISC.book(3)) // the fourth of the miscellaneous ones
            assertEquals(content.diary.DiaryJournal.JOURNAL, p.interfaceManager.opened?.id)
        } finally { d.leave(p, false); p.close() }
    }
}
