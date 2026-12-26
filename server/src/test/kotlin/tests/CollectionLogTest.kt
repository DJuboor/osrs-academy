package tests

import MockSession
import TestUtils
import content.data.BossKillCounter
import content.minigame.fistofguthix.FogShop
import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreationShop
import core.api.setAttribute
import core.api.utils.NPCDropTable
import core.api.utils.WeightedItem
import core.cache.def.impl.NPCDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import content.system.CollectionLog
import content.system.CollectionLogInterface
import content.item.Defenders
import content.item.DragonPickaxe
import content.skill.Satchel
import content.skill.SkillingItems
import content.skill.slayer.SuperiorItems
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** OSRS's collection log (content.system): the table, where items are logged (and that holding one is not obtaining it) and the window's texts. */
class CollectionLogTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** The chat lines "New item added to your collection log" sent to [p]. */
    private fun notices(p: Player): List<String> = core.net.packet.PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70) }
        .map { String(it, Charsets.ISO_8859_1) }.filter { CollectionLog.MESSAGE in it }

    /** Every item [table] can drop: its main table, what it always drops, its tertiary table. */
    private fun ids(table: NPCDropTable): List<Int> {
        val tertiary = NPCDropTable::class.java.getDeclaredField("tertiaryDrops").apply { isAccessible = true }.get(table) as List<*>
        return table.map { it.id } + table.guaranteedItems.map { it.id } + tertiary.map { (it as WeightedItem).id }
    }

    @Test
    fun a_boss_unique_drop_logs_once_with_its_count_and_kill_count() {
        val p = TestUtils.getMockPlayer("clog-kq")
        val def = NPCDefinition.forId(1160)
        val real = def.dropTables.table
        try {
            // Given a Kalphite Queen whose table always drops her head
            def.dropTables.table = NPCDropTable().apply { add(WeightedItem(Items.KQ_HEAD_7981, 1, 1, 1.0, false)) }
            val kq = NPC(1160, Location.create(3480, 9490, 0))
            // When she dies to the player twice
            repeat(2) {
                BossKillCounter.addToBossKillCount(p, 1160)
                def.dropTables.drop(kq, p)
            }
            // Then the head is logged twice, announced once, and the category shows both and her kill count
            assertEquals(2, CollectionLog.count(p, Items.KQ_HEAD_7981))
            assertEquals(1, notices(p).size)
            assertTrue("KQ head" in notices(p).single() || "Kq head" in notices(p).single(), notices(p).single())
            val kqCategory = CollectionLog.CATEGORIES.single { it.name == "Kalphite Queen" }
            assertEquals(listOf("Kalphite Queen kills" to 2), kqCategory.counters.mapNotNull { CollectionLog.counter(p, it) })
            assertTrue(Items.KQ_HEAD_7981 in kqCategory.items)
        } finally {
            def.dropTables.table = real
            GroundItemManager.getItems().clear()
            p.close()
        }
    }

    @Test
    fun a_minigame_reward_purchase_logs() {
        val p = TestUtils.getMockPlayer("clog-sc")
        try {
            // Given 30 Stealing Creation points, When the sacred clay platebody is bought, Then it is logged
            setAttribute(p, StealingCreation.REWARD_POINTS, 30)
            assertTrue(StealingCreationShop.buy(p, Items.SACRED_CLAY_PLATEBODY_14094))
            assertEquals(1, CollectionLog.count(p, Items.SACRED_CLAY_PLATEBODY_14094))
            assertEquals(1, notices(p).size)
            // and the window's Stealing Creation category shows 1 of its items
            setAttribute(p, "academy:collection-log:tab", CollectionLog.TABS.indexOf("Minigames"))
            setAttribute(p, "academy:collection-log:cat", CollectionLog.tab(CollectionLog.TABS.indexOf("Minigames")).indexOfFirst { it.name == "Stealing Creation" })
            val sc = CollectionLogInterface.category(p)
            assertEquals("Stealing Creation", sc.name)
            assertEquals(1, CollectionLogInterface.state(p, sc))
            assertEquals("Obtained: <col=ffff00>1/14</col>", CollectionLogInterface.obtainedText(1, sc.items.size))
        } finally {
            p.close()
        }
    }

    @Test
    fun items_held_but_never_obtained_from_their_source_are_not_logged() {
        val p = TestUtils.getMockPlayer("clog-held")
        try {
            // Given uniques that were bought: a whip in the bank, a noted Bandos chestplate in the pack and a fire cape worn
            p.bank.add(Item(Items.ABYSSAL_WHIP_4151))
            p.inventory.add(Item(Items.BANDOS_CHESTPLATE_11724 + 1, 2))
            p.equipment.replace(Item(Items.FIRE_CAPE_6570), EquipmentContainer.SLOT_CAPE)
            // When the log is opened
            CollectionLogInterface.open(p)
            // Then none of them is in it
            assertEquals(0, CollectionLog.count(p, Items.ABYSSAL_WHIP_4151))
            assertEquals(0, CollectionLog.count(p, Items.BANDOS_CHESTPLATE_11724))
            assertEquals(0, CollectionLog.count(p, Items.FIRE_CAPE_6570))
            assertEquals(CollectionLogInterface.IFACE, p.interfaceManager.opened?.id)
        } finally {
            p.close()
        }
    }

    @Test
    fun the_table_covers_the_academy_items_and_matches_its_sources() {
        val all = CollectionLog.ITEMS
        // the academy's own collectibles (server/tools/cache Edits.kt NEW_OBJS)
        val academy = listOf(DragonPickaxe.ID, Defenders.DRAGON, Defenders.AVERNIC, SuperiorItems.IMBUED_HEART, SuperiorItems.ETERNAL_GEM,
            SkillingItems.CAPE, SkillingItems.CAPE_TRIMMED, SkillingItems.HAT, SkillingItems.TOP, SkillingItems.LEGS, SkillingItems.BOOTS, Satchel.ID, content.skill.SkillingRing.GEM)
        assertEquals(emptyList<Int>(), academy.filter { it !in all }, "academy items missing")
        // the minigame lists as the code hands them out
        fun items(name: String) = CollectionLog.CATEGORIES.single { it.name == name }.items
        assertEquals(StealingCreation.SHOP.keys.toList(), items("Stealing Creation"))
        assertEquals(Defenders.CHAIN.toList(), items("Warriors' Guild"))
        // Reggie's shop items (FogShop); the log may list them in any order
        val fog = FogShop.REWARDS.values.map { it.id }.toSet()
        assertEquals(fog, items("Fist of Guthix").toSet())
        // every drop category's items are in its NPCs' tables
        val drops = mapOf("Kalphite Queen" to listOf(1160), "King Black Dragon" to listOf(50), "General Graardor" to listOf(6260, 6261, 6263, 6265),
            "Corporeal Beast" to listOf(8133), "Dagannoth Kings" to listOf(2881, 2882, 2883), "Chaos Elemental" to listOf(3200))
        for ((name, npcs) in drops) {
            val dropped = npcs.flatMap { n -> ids(NPCDefinition.forId(n).dropTables.table) }.toSet()
            assertEquals(emptyList<Int>(), items(name).filter { it !in dropped }, "$name items its NPCs don't drop")
        }
        // the window's limits
        assertTrue(CollectionLog.TABS.indices.all { CollectionLog.tab(it).size <= CollectionLogInterface.MAX_CATS })
        assertTrue(CollectionLog.CATEGORIES.all { it.items.isNotEmpty() && it.items.size <= CollectionLogInterface.MAX_CELLS })
    }

    @Test
    fun every_boss_with_a_kill_count_has_its_section_and_the_phoenix_counts_her_victories() {
        val p = TestUtils.getMockPlayer("clog-bosses")
        val counted = CollectionLog.CATEGORIES.flatMap { it.counters }.toSet()
        // Bork drops nothing only he drops, so he has no section; the Penance Queen's is Barbarian Assault's
        val missing = BossKillCounter.values().filter { it.name !in counted && it != BossKillCounter.BORK }
        assertEquals(emptyList<BossKillCounter>(), missing, "bosses with no collection log section")
        // and every boss's section counts its kills
        val uncounted = CollectionLog.tab(CollectionLog.TABS.indexOf("Bosses")).filter { c -> c.counters.none { CollectionLog.counter(p, it) != null } }
        assertEquals(emptyList<String>(), uncounted.map { it.name }, "boss sections with no kill count")
        val phoenix = CollectionLog.CATEGORIES.single { it.name == "Phoenix" }
        assertEquals(listOf(Items.PHOENIX_QUILL_14616, Items.PHOENIX_EGGLING_14627, Items.PHOENIX_EGGLING_14626), phoenix.items)
        setAttribute(p, content.quest.inpyreneed.PhoenixLair.ATTR_COMPLETIONS, 3)
        assertEquals("Phoenix victories" to 3, CollectionLog.counter(p, "PHOENIX"))
        p.close()
    }
}
