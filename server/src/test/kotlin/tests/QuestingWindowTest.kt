package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.minigame.questing.Kits
import content.minigame.questing.Questing
import content.minigame.questing.QuestingBuilds
import content.minigame.questing.QuestingShop
import content.minigame.questing.QuestingStore
import content.minigame.questing.QuestingWindow
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.sql.DriverManager

/** The Questing windows' texts (content.minigame.questing.QuestingWindow): each page as the client's AcademyQuesting reads it, and its clicks. */
class QuestingWindowTest {
    companion object { init {
        TestUtils.preTestSetup()
        core.game.ge.GEDB.init(File.createTempFile("questing-window-ge", ".db").also { it.deleteOnExit() }.path)
    } }

    private val conf = ServerConfigParser.tomlData
    private val db = File.createTempFile("questing-window", ".db").also { it.deleteOnExit() }

    @BeforeEach fun questingWorld() {
        ServerConfigParser.tomlData = Toml(conf).read("[world]\nquesting = true")
        QuestingStore.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Questing.install()
    }

    @AfterEach fun back() {
        ServerConfigParser.tomlData = conf
        QuestingStore.connect = null
        QuestRepository.stageListener = null
        Questing.runs.clear()
        db.delete()
    }

    private fun page(p: core.game.node.entity.player.Player, page: Int): Pair<List<String>, List<List<String>>> {
        QuestingWindow.state(p).page = page
        val (head, data) = QuestingWindow.texts(p)
        return head.split("|") to data.map { it.split("|") }
    }

    @Test fun everyPageSendsItsHeadAndRows() {
        val p = TestUtils.getMockPlayer("qwin" + System.nanoTime().toString(36).takeLast(5))
        QuestingStore.record(QuestingStore.Record("ardent", "Dragon Slayer", Kits.OPEN, "player",
            mapOf("worn" to listOf(mapOf("id" to 853, "count" to 1)), "inventory" to listOf(mapOf("id" to 379, "count" to 5))), 812_452, "1m", 2201, emptyList(), null)).get()
        QuestingWindow.state(p).quest = "Dragon Slayer"
        val (select, quests) = page(p, QuestingWindow.SELECT)
        assertEquals("0", select[0])
        assertEquals(QuestingWindow.quests().size, quests.count { it[0] == "Q" }, "a row a quest with a kit")
        assertEquals("Very Short", quests.first()[1], "grouped by length, the shortest first")
        val (std, stats) = page(p, QuestingWindow.STANDARD)
        assertEquals("Dragon Slayer", std[1])
        assertEquals(13, stats.count { it[0] == "S" }, "Dragon Slayer's thirteen levels")
        assertTrue(stats.any { it[0] == "I" && it[1] == "995" }, "its coins")
        val (board, rows) = page(p, QuestingWindow.BOARD_PAGE.also { QuestingWindow.state(p).tab = 2 })
        assertEquals("3", board[0])
        assertEquals("Ardent", rows.first { it[0] == "L" }[2])
        // a row's View kit opens its kit, its Copy kit saves it to the builds
        QuestingWindow.click(p, 155, QuestingWindow.ROW)
        assertEquals(QuestingWindow.RUN, QuestingWindow.state(p).page)
        val (run, kit) = page(p, QuestingWindow.RUN)
        assertEquals("Ardent's kit: Dragon Slayer", run[1])
        assertTrue(kit.any { it[0] == "W" && it[2] == "853" })
        QuestingWindow.click(p, 155, QuestingWindow.COPY)
        assertEquals(listOf(379), QuestingBuilds.list(Questing.key(p), "Dragon Slayer").single().kit.inventory.map { it.id })
        val (open, builds) = page(p, QuestingWindow.OPEN)
        assertEquals("2", open[0])
        assertTrue(builds.any { it[0] == "B" && it[2].startsWith("Ardent ") })
        // the shop's cells, a cell a hit: the speedrun tab's 23, the holiday tab's 47 and Jangles
        page(p, QuestingWindow.SHOP_PAGE)
        assertEquals(QuestingShop.SPEEDRUN_ENTRIES.sumOf { it.items.size }, QuestingWindow.state(p).shopCells.size)
        QuestingWindow.state(p).shopTab = QuestingShop.HOLIDAY
        val (_, bands) = page(p, QuestingWindow.SHOP_PAGE)
        assertEquals(48, QuestingWindow.state(p).shopCells.size)
        assertEquals(listOf("2008", "2007", "2006", "2005", "2004", "2003", "Rares"), bands.map { it[1] })
        // the rubber chicken sits on the yo-yo's tier, at its price
        val tier2004 = bands.first { it[1] == "2004" }[4].split(";").map { it.substringBefore(":").toInt() }
        assertTrue(4566 in tier2004 && 4079 in tier2004, "the rubber chicken beside the yo-yo: $tier2004")
        assertEquals(QuestingShop.YEAR_POINTS[2004], QuestingShop.holidayEntry(4566).price)
    }

    private fun player() = TestUtils.getMockPlayer("qwin" + System.nanoTime().toString(36).takeLast(5))

    /** The menu is never lost: the Speedrun orb opens it (in a run too), and Close on a page reached from it
     *  (the Reward Shop, the kit select, the board) goes back to it; Close on the menu itself closes. */
    @Test fun theOrbOpensTheMenuAndClosingAPageGoesBackToIt() {
        val p = player()
        content.minigame.questing.QuestingWindowListener().defineInterfaceListeners()
        core.game.interaction.InterfaceListeners.run(p, p.interfaceManager.windowsPane, 155, QuestingWindow.ORB, -1, -1)
        assertEquals(QuestingWindow.IFACE, p.interfaceManager.opened?.id)
        assertEquals(QuestingWindow.SELECT, QuestingWindow.state(p).page)
        for (button in listOf(QuestingWindow.SHOP, QuestingWindow.SETUP, QuestingWindow.BOARD)) {
            QuestingWindow.click(p, 155, button)
            assertTrue(QuestingWindow.state(p).page != QuestingWindow.SELECT)
            QuestingWindow.click(p, 155, QuestingWindow.CLOSE)
            assertEquals(QuestingWindow.SELECT, QuestingWindow.state(p).page, "back to the menu from button $button")
            assertEquals(QuestingWindow.IFACE, p.interfaceManager.opened?.id)
        }
        QuestingWindow.click(p, 155, QuestingWindow.CLOSE)
        assertTrue(p.interfaceManager.opened?.id != QuestingWindow.IFACE, "the menu's own Close closes")
        // Eliza's shop is not the menu: its Close closes
        QuestingWindow.open(p, QuestingWindow.SHOP_PAGE)
        QuestingWindow.click(p, 155, QuestingWindow.CLOSE)
        assertTrue(p.interfaceManager.opened?.id != QuestingWindow.IFACE)
        // in a run the orb still opens it, naming the run's quest for Abandon run
        Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null)
        QuestingWindow.state(p).quest = "Dragon Slayer"
        core.game.interaction.InterfaceListeners.run(p, p.interfaceManager.windowsPane, 155, QuestingWindow.ORB, -1, -1)
        assertEquals(QuestingWindow.IFACE, p.interfaceManager.opened?.id)
        assertEquals("Cook's Assistant", page(p, QuestingWindow.SELECT).first[12])
    }

    /** Abandon run: Abandon ends the run unrecorded, its quest put back, the kit's items gone, in Lumbridge; Reset
     *  sets the same quest and kit up again with the clock from zero. */
    @Test fun abandonEndsTheRunUnrecordedAndResetStartsItAgain() {
        val p = player()
        val first = Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null)
        TestUtils.advanceTicks(2, false)
        val again = Questing.reset(p)
        assertTrue(again !== first && again.startTick > first.startTick, "a new run from zero")
        assertEquals("Cook's Assistant", again.kit.quest.questName)
        p.questRepository.setStageNonmonotonic(QuestRepository.getQuests()[content.data.Quests.COOKS_ASSISTANT]!!, 10)
        assertTrue(Questing.abandon(p))
        assertEquals(null, Questing.runs[Questing.key(p)])
        assertEquals(null, Questing.last[Questing.key(p)], "not recorded")
        assertEquals(0, p.questRepository.getStage(content.data.Quests.COOKS_ASSISTANT))
        assertEquals(0, p.inventory.itemCount())
        assertEquals(core.ServerConstants.HOME_LOCATION, p.properties.teleportLocation)
        assertEquals(false, Questing.abandon(p), "nothing to abandon")
    }
}
