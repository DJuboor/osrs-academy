package core.agent

import MockPlayer
import TestUtils
import content.interfaces.BankInterface
import content.interfaces.StockMarket
import content.interfaces.EmoteTabInterface
import content.interfaces.EquipmentTabInterface
import content.interfaces.PrayerTabInterface
import content.minigame.duel.DuelArenaActivity
import content.minigame.duel.DuelSession
import content.minigame.pestcontrol.PestControlActivityPlugin
import content.system.groupfinder.GroupFinder
import core.api.setVarbit
import core.game.component.Component
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.HintIconManager
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.player.link.request.RequestType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.shops.Shops
import core.game.system.config.ServerConfigParser
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Character
import platform.agent.Knowledge
import platform.agent.ToolError
import platform.agent.Tools
/**
 * The agent tools that show and click what a client's screen does (server/src/main/platform/agent/COVERAGE.md): each test puts a mock
 * player in a state through the game's own code, then reads it and acts on it through the tools alone.
 */
@Suppress("UNCHECKED_CAST")
class AgentToolGapsTest {
    companion object {
        private const val DB = "agent_tool_gaps_test.db"
        @org.junit.jupiter.api.AfterAll @JvmStatic fun cleanup() { java.io.File(DB).delete() }
        var unequipped = -1
        var usedOn = ""
        var wornOption = ""
        /** The ring of kinship, ours (601's 15707): its worn options are the academy's (ItemOps.WORN). */
        const val KINSHIP = 17107
        init {
            TestUtils.preTestSetup()
            java.io.File(DB).delete(); core.game.ge.GEDB.init(DB)
            Shops().defineInterfaceListeners()
            PrayerTabInterface().defineInterfaceListeners()
            EmoteTabInterface().defineInterfaceListeners()
            EquipmentTabInterface().defineInterfaceListeners()
            BankInterface().defineInterfaceListeners()
            StockMarket().defineInterfaceListeners()
            ClassScanner.definePlugin(content.interfaces.TradeInterfacePlugin())
            ClassScanner.definePlugin(content.interfaces.CombatTabInterface())
            ClassScanner.definePlugin(DuelSession(null, null, false)) // the duel screens' buttons
            content.skill.prayer.BoneBuryListener().defineListeners() // the game's own bury: a stand-in here would replace it for every later test
            object : InteractionListener {
                override fun defineListeners() {
                    onUnequip(Items.IRON_MED_HELM_1137) { _, node -> unequipped = node.id; true }
                    onUseWithPlayer(Items.SPADE_952) { _, _, with -> usedOn = with.name; true }
                    onUseWith(core.game.interaction.IntType.SCENERY, Items.SPADE_952, 23291) { _, _, _ -> usedOn = "scenery"; true }
                    on(KINSHIP, core.game.interaction.IntType.ITEM, "teleport to daemonheim") { _, _ -> wornOption = "teleport"; true }
                }
            }.defineListeners()
        }
        private val pool = Executors.newCachedThreadPool { r -> Thread(r).also { it.isDaemon = true } }
    }

    /** A mock player an agent plays: what the server sends it reaches the agent's session, as a co-pilot's does. */
    private fun agent(name: String): MockPlayer {
        val p = TestUtils.getMockPlayer(name)
        Agents.online[name] = Agent(name, live = true)
        p.interfaceManager.openDefaultTabs()
        return p
    }

    /** Calls a tool as the MCP does, off the game thread, while this thread runs the world's ticks. */
    private fun call(tool: String, player: String, vararg args: Pair<String, Any?>): Map<String, Any?> {
        val f = pool.submit<Any?> { Tools.all.first { it.name == tool }.run(mapOf("player" to player, *args)) }
        while (!f.isDone) { Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5) }
        return try { f.get() as Map<String, Any?> } catch (e: ExecutionException) { var c: Throwable = e; while (c is ExecutionException) c = c.cause!!; throw c }
    }

    private fun rows(m: Map<String, Any?>, key: String) = m[key] as List<Map<String, Any?>>
    private fun screen(player: String, where: String, vararg args: Pair<String, Any?>) = rows(call("interface", player, *args), "interfaces").first { it["where"] == where }
    private fun events(player: String, kind: String) = Agents.get(player)!!.log.since(0, setOf(kind)).map { it.data }

    /** walk_to is a click's walk: onto a trap floor (the Underground Pass grid of stones) it is refused for travel_to,
     *  which walks only that floor's safe tiles; elsewhere it walks. */
    /** A player's AI asked for "Candle maker" beside the Candle-maker and was told nothing was there; and its
     *  long calls outran its client's minute ("The operation timed out") while the trip went on. */
    @Test fun namesMatchAsWrittenAndLongCallsEndBeforeAClientGivesUp() {
        org.junit.jupiter.api.Assertions.assertEquals(platform.agent.Tools.nameKey("Candle-maker"), platform.agent.Tools.nameKey(" candle  maker"))
        org.junit.jupiter.api.Assertions.assertEquals(platform.agent.Tools.nameKey("Barrel_of flour"), platform.agent.Tools.nameKey("barrel of flour"))
        org.junit.jupiter.api.Assertions.assertNotEquals(platform.agent.Tools.nameKey("Candle"), platform.agent.Tools.nameKey("Candle-maker"))
        org.junit.jupiter.api.Assertions.assertTrue(platform.agent.Tools.CALL_MS <= 45_000, "a call answers before a client's minute")
    }

    /** A co-pilot's call made as its player's client left read "NullPointerException: null". */
    @Test fun aCallWhoseCharacterLeftTheWorldSaysSo() {
        val t = platform.agent.Tool("t", "", emptyMap(), emptyList()) { throw NullPointerException() }
        val e = org.junit.jupiter.api.assertThrows<platform.agent.ToolError> { t.run(mapOf("player" to "nobody_here")) }
        org.junit.jupiter.api.Assertions.assertEquals("gone", e.code)
        TestUtils.getMockPlayer("leaving_now").use { p ->
            platform.agent.Agents.online["leaving_now"] = platform.agent.Agent("leaving_now", live = true)
            core.game.world.repository.Repository.disconnectionQueue.add(p)
            val l = org.junit.jupiter.api.assertThrows<platform.agent.ToolError> { t.run(mapOf("player" to "leaving_now")) }
            org.junit.jupiter.api.Assertions.assertEquals("gone", l.code, "a character on its way out is gone too")
            core.game.world.repository.Repository.disconnectionQueue.remove("leaving_now"); platform.agent.Agents.online.remove("leaving_now")
        }
        org.junit.jupiter.api.assertThrows<IllegalStateException> { platform.agent.Tool("u", "", emptyMap(), emptyList()) { throw IllegalStateException() }.run(mapOf("player" to "nobody_here")) }
        // the MCP and a player's AI call start, not run: there too, and in a parked wait's answer
        val s = org.junit.jupiter.api.assertThrows<platform.agent.ToolError> { t.start(mapOf("player" to "nobody_here")) }
        org.junit.jupiter.api.Assertions.assertEquals("gone", s.code)
        val parked = platform.agent.Tool("w", "", emptyMap(), emptyList()) {
            platform.agent.Parked(java.util.concurrent.CompletableFuture<Any?>().apply { completeExceptionally(NullPointerException()) })
        }.start(mapOf("player" to "nobody_here")) as platform.agent.Parked
        val w = org.junit.jupiter.api.assertThrows<platform.agent.ToolError> { parked.get() }
        org.junit.jupiter.api.Assertions.assertEquals("gone", w.code)
    }

    @Test fun walkToKeepsOffTrapFloorsAndLeavesThemToTravelTo() {
        agent("gapgrid").use { p ->
            p.location = core.game.world.map.Location(2465, 9677, 0) // west of the grid
            val e = assertThrows(ToolError::class.java) { call("walk_to", "gapgrid", "x" to 2471, "y" to 9677) }
            assertTrue(e.message!!.contains("grid of stones") && e.message!!.contains("travel_to"), e.message)
            p.location = core.game.world.map.Location(3222, 3218, 0)
            call("walk_to", "gapgrid", "x" to 3224, "y" to 3218, "maxTicks" to 6)
            assertEquals(3224, p.location.x)
        }
    }

    /** A walk while a new character's designer is open says which button leaves it. */
    @Test fun aWalkInTheCharacterDesignerSaysToPressAccept() {
        agent("gapdesign").use { p ->
            content.area.tutisland.CharacterDesign.open(p)
            val e = assertThrows(ToolError::class.java) { call("walk_to", "gapdesign", "x" to p.location.x + 2, "y" to p.location.y) }
            assertTrue(e.message!!.contains("press_button interface 771, component 362"), e.message)
            // a click on an NPC behind it (Skippy's skip) is refused the same way
            val i = assertThrows(ToolError::class.java) { call("interact", "gapdesign", "target" to "Skippy", "option" to "Talk-to") }
            assertTrue(i.message!!.contains("component 362"), i.message)
            // one left open past a finished tutorial closes with close_interface, keeping its look
            p.setAttribute("tutorial:complete", true)
            call("close_interface", "gapdesign")
            assertNull(p.interfaceManager.opened)
            call("walk_to", "gapdesign", "x" to p.location.x + 1, "y" to p.location.y, "maxTicks" to 4)
        }
    }

    @Test fun aShopsStockIsReadThroughInterfaceAndBoughtWithItsButton() {
        agent("gapshop").use { p ->
            p.inventory.add(Item(Items.COINS_995, 10000))
            TestUtils.getMockShop("Gap shop", true, false, Item(Items.BRONZE_SWORD_1277, 5)).openFor(p)
            val main = screen("gapshop", "main")
            assertEquals(620, main["id"])
            val grid = rows(main, "items").first { it["component"] == 23 }
            val sword = rows(grid, "items").single()
            assertEquals(listOf("Bronze sword", 5, 0), listOf(sword["name"], sword["count"], sword["slot"]))
            val buy = (grid["options"] as List<String>).indexOf("Buy 1")
            assertTrue(buy > 0, "options: ${grid["options"]}")
            val r = call("press_button", "gapshop", "interface" to 620, "component" to 23, "option" to buy, "slot" to 0, "item" to sword["id"])
            assertEquals(1, p.inventory.getAmount(Items.BRONZE_SWORD_1277))
            assertEquals(621, (r["open"] as Map<String, Any?>)["tab"], "the backpack side beside the shop")
            // the side it sells from: the backpack, with the shop's own options on it
            assertTrue(rows(screen("gapshop", "tab"), "items").any { g -> rows(g, "items").any { it["name"] == "Coins" } })
        }
    }

    /** The shop tools act on the shop whose window is open, as a player's clicks do: once it closes (walking away), none. */
    @Test fun aClosedShopNeitherSellsNorBuys() {
        agent("gapclosed").use { p ->
            p.inventory.add(Item(Items.COINS_995, 10000)); p.inventory.add(Item(Items.LOBSTER_379, 1))
            TestUtils.getMockShop("Closed shop", true, false, Item(Items.BRONZE_SWORD_1277, 5)).openFor(p)
            call("shop_buy", "gapclosed", "item" to "Bronze sword")
            assertEquals(1, p.inventory.getAmount(Items.BRONZE_SWORD_1277), "bought while the window is open")
            p.interfaceManager.close()
            assertThrows(ToolError::class.java) { call("shop_buy", "gapclosed", "item" to "Bronze sword") }
            assertThrows(ToolError::class.java) { call("shop_sell", "gapclosed", "item" to "Lobster") }
            assertThrows(ToolError::class.java) { call("shop", "gapclosed") }
            assertEquals(1, p.inventory.getAmount(Items.BRONZE_SWORD_1277)); assertEquals(1, p.inventory.getAmount(Items.LOBSTER_379))
        }
    }

    /** A worn item's own options are listed on observe's equipment and clicked by name: the worn ring of kinship's
     *  Teleport to Daemonheim, which 530's Operate does not run ("You can't operate that"). */
    @Test fun aWornItemsOwnOptionsAreListedAndClicked() {
        agent("gapworn").use { p ->
            p.equipment.replace(Item(KINSHIP), core.api.EquipmentSlot.RING.ordinal)
            val ring = rows(call("observe", "gapworn"), "equipment").first { it["id"] == KINSHIP }
            assertTrue((ring["options"] as List<String>).contains("Teleport to Daemonheim"), "${ring["options"]}")
            call("inventory_option", "gapworn", "item" to "Ring of kinship", "option" to "Teleport to Daemonheim")
            assertEquals("teleport", wornOption)
        }
    }

    /** An object that changes is cast on as the client names it, by the map's own id and not by the form it shows: the
     *  carved tile under the Black Knights' Fortress (While Guthix Sleeps) took no spell from an AI. */
    @Test fun aSpellIsCastOnAnObjectThatChanges() {
        val at = content.quest.whileguthixsleeps.W.BKF_BASEMENT_TILE
        agent("gaptile").use { p ->
            p.location = at.transform(-1, 0, 0); TestUtils.advanceTicks(1, false)
            content.quest.whileguthixsleeps.WgsWorld().startup()
            val tile = core.game.world.map.RegionManager.getObject(at)!!
            val shown = tile.getChild(p)
            assertTrue(shown.id != tile.id, "${tile.id} changes")
            var cast: Any? = null
            content.skill.magic.SpellListeners.add(content.skill.magic.Modern.CHARGE_WATER_ORB, content.skill.magic.SpellListener.OBJECT, intArrayOf(shown.id), "modern", 3) { _, node -> cast = node }
            call("cast_spell", "gaptile", "spell" to "Charge Water Orb", "target" to shown.name)
            assertEquals(tile, cast)
        }
    }

    /** Charge Water Orb found no "Obelisk of Water" beside it: the obelisk has no menu option, and the
     *  spell's object lookup took only things with one. */
    @Test fun aChargeOrbSpellIsCastOnItsObelisk() {
        agent("gaporb").use { p ->
            p.location = core.game.world.map.Location(2842, 3423, 0); TestUtils.advanceTicks(1, false)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.MAGIC, 99); p.skills.setLevel(core.game.node.entity.skill.Skills.MAGIC, 99)
            p.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.UNPOWERED_ORB_567, 1), core.game.node.item.Item(org.rs09.consts.Items.COSMIC_RUNE_564, 3), core.game.node.item.Item(org.rs09.consts.Items.WATER_RUNE_555, 30))
            call("cast_spell", "gaporb", "spell" to "Charge Water Orb", "target" to "Obelisk of Water")
        }
    }

    /** Telekinetic Grab was cast on the wine already carried, not on the one on the ground: nothing happened. */
    @Test fun telekineticGrabTakesTheOneOnTheGround() {
        content.minigame.mta.TelekineticGrabSpell().newInstance(null)
        agent("gapgrab").use { p ->
            p.location = core.game.world.map.Location(3232, 3290, 0); TestUtils.advanceTicks(1, false)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.MAGIC, 99); p.skills.setLevel(core.game.node.entity.skill.Skills.MAGIC, 99)
            val wine = org.rs09.consts.Items.WINE_OF_ZAMORAK_245
            p.inventory.add(core.game.node.item.Item(wine), core.game.node.item.Item(org.rs09.consts.Items.LAW_RUNE_563, 5), core.game.node.item.Item(org.rs09.consts.Items.AIR_RUNE_556, 5))
            core.game.node.item.GroundItemManager.create(core.game.node.item.Item(wine), p.location.transform(2, 0, 0), p)
            val said = call("cast_spell", "gapgrab", "spell" to "Telekinetic Grab", "target" to "Wine of zamorak")
            TestUtils.advanceTicks(10, false)
            assertEquals(2, p.inventory.getAmount(wine), "$said")
        }
    }

    /** The Observatory's telescope shows its constellation only as a model: interface read it as nothing, and the
     *  answer was a guess among twelve. Its picture now reads by model id, the same id a star chart shows by its name. */
    @Test fun aTelescopesConstellationReadsAsTheStarChartsPicture() {
        agent("gapscope").use { p ->
            p.interfaceManager.open(Component(content.quest.observatoryquest.ObservatoryQuest.telescopeInterface))
            p.packetDispatch.sendModelOnInterface(27064, content.quest.observatoryquest.ObservatoryQuest.telescopeInterface, 7, 0)
            val read = (call("interface", "gapscope", "id" to content.quest.observatoryquest.ObservatoryQuest.telescopeInterface)["interfaces"] as List<Map<String, Any?>>).single()
            assertEquals(listOf(mapOf("component" to 7, "model" to 27064)), read["pictures"], read.toString())
        }
    }

    /** The house's teleport windows (the jewellery box, the portal nexus) are drawn by the client from one packed line:
     *  interface read them as that line and no buttons, so an AI could not tell which row went where. Their rows read by
     *  place, and a press on one teleports. */
    @Test fun theHousesTeleportWindowsReadByPlaceAndARowPressTeleports() {
        content.skill.construction.JewelleryBoxListener().defineInterfaceListeners()
        content.skill.construction.PortalNexusListener().defineInterfaceListeners()
        agent("gapnexus").use { p ->
            p.location = core.game.world.map.Location(3222, 3218, 0); TestUtils.advanceTicks(1, false)
            val box = content.skill.construction.JewelleryBox
            box.open(p, box.ORNATE)
            fun buttons(id: Int) = (call("interface", "gapnexus", "id" to id)["interfaces"] as List<Map<String, Any?>>).single()["buttons"] as List<Map<String, Any?>>
            val ge = buttons(box.IFACE).single { it["label"] == "Grand Exchange" }
            assertEquals(listOf("Teleport"), ge["options"])
            call("press_button", "gapnexus", "interface" to box.IFACE, "component" to ge["component"])
            TestUtils.advanceTicks(8, false)
            assertEquals(box.held(box.ORNATE).single { it.name == "Grand Exchange" }.location, p.location)

            val nexus = content.skill.construction.PortalNexus
            p.skills.setStaticLevel(Skills.MAGIC, 40)
            for (id in listOf(1, 3)) nexus.byId(id)!!.let { d -> d.runes.forEach { p.inventory.add(Item(it.id, it.amount)) }; nexus.add(p, nexus.MARBLE, d) }
            nexus.openMenu(p, nexus.MARBLE)
            val falador = buttons(nexus.IFACE).single { it["label"] == "Falador" }
            call("press_button", "gapnexus", "interface" to nexus.IFACE, "component" to falador["component"])
            TestUtils.advanceTicks(10, false)
            assertEquals(core.game.world.map.Location(2965, 3378, 0), p.location)
        }
    }

    /** A book's arrows are pictures with no words of their own, so interface did not list them and no page could be turned. */
    @Test fun aBooksArrowsReadByNameAndTurnItsPages() {
        val books = content.interfaces.BookInterface()
        books.defineInterfaceListeners()
        val of = content.interfaces.BookInterface.Companion
        agent("gapbook").use { p ->
            for (book in listOf(of.FANCY_BOOK_26, of.FANCY_BOOK_2_27, of.FANCY_BOOK_3_49)) {
                val pages = Array(2) { content.interfaces.PageSet(content.interfaces.Page(content.interfaces.BookLine("page ${it + 1}", 97))) }
                of.openBook(p, book) { r, _, _ -> of.pageSetup(r, book, "A book", pages); true }
                fun arrows() = ((call("interface", "gapbook", "id" to book)["interfaces"] as List<Map<String, Any?>>).single()["buttons"] as List<Map<String, Any?>>).filter { it["options"] == listOf("Turn") }.associate { it["label"] to it["component"] }
                assertEquals(setOf("Next page"), arrows().keys, "$book: its first page")
                call("press_button", "gapbook", "interface" to book, "component" to arrows()["Next page"])
                assertEquals(setOf("Previous page"), arrows().keys, "$book: its last page")
            }
        }
    }

    /** Home Teleport's channel reads as busy "teleporting": cast_spell answered "idle" at once while the player still
     *  stood at the Void Knights' Outpost, and the cast looked like nothing. */
    @Test fun aHomeTeleportReadsAsTeleportingUntilItLands() {
        agent("gaphome").use { p ->
            p.location = core.game.world.map.Location(2660, 2660, 0); TestUtils.advanceTicks(1, false)
            content.skill.magic.homeTeleport(p, core.game.world.map.Location(3222, 3218, 0))
            TestUtils.advanceTicks(2, false)
            assertEquals(listOf("teleporting"), Tools.busy(p))
            TestUtils.advanceTicks(20, false)
            assertEquals(core.game.world.map.Location(3222, 3218, 0), p.location)
            assertTrue(Tools.busy(p).isEmpty(), "${Tools.busy(p)}")
        }
    }

    /** A hit drops a home teleport's channel: the caster under attack is told, not left standing in the fight. */
    @Test fun aHomeTeleportCutShortByAnAttackSaysSo() {
        agent("gaphomehit").use { p ->
            p.location = core.game.world.map.Location(2660, 2660, 0); TestUtils.advanceTicks(1, false)
            content.skill.magic.homeTeleport(p, core.game.world.map.Location(3222, 3218, 0))
            TestUtils.advanceTicks(3, false)
            p.setAttribute("combat-time", platform.clock.GameClock.millis() + 10_000) // under attack
            p.scripts.removeWeakScripts() // as an attacker's swing does
            TestUtils.advanceTicks(5, false)
            assertEquals(core.game.world.map.Location(2660, 2660, 0), p.location)
            assertTrue(content.skill.magic.INTERRUPTED in events("gaphomehit", "message").map { it["text"] }, "${events("gaphomehit", "message")}")
        }
    }

    /** A way to pass chat in bulk, as a person holding the continue, never faster: one line a tick, every
     *  line read back, stopping at the question. */
    @Test fun dialogueIsClickedThroughALineATickUpToItsQuestion() {
        agent("gapbulk").use { p ->
            val S = content.area.varrock.Say(org.rs09.consts.NPCs.ORLANDO_SMITH_5965, "")
            core.api.openDialogue(p, content.area.varrock.Script(listOf(
                content.area.varrock.Say(S.npcId, "One."), content.area.varrock.Say(S.npcId, "Two."), content.area.varrock.Say(S.npcId, "Three."),
                content.area.varrock.Choose("Pick", listOf("Yes" to { emptyList<content.area.varrock.Step>() }, "No" to { emptyList<content.area.varrock.Step>() })))))
            TestUtils.advanceTicks(1, false)
            val start = core.game.world.GameWorld.ticks
            val r = call("dialogue_continue", "gapbulk", "times" to 10)
            assertEquals("question", r["stopped"])
            assertEquals(3, (r["read"] as List<*>).size, "${r["read"]}")
            assertTrue((r["read"] as List<*>)[0].toString().contains("One."))
            assertTrue(core.game.world.GameWorld.ticks - start >= 3, "a line a tick at most")
        }
    }

    /** Tutorial Island's hint stays up and has no continue: the tool says so and no click is sent. */
    @Test fun aHintIsNotContinued() {
        agent("gaphint").use { p ->
            content.area.tutisland.sendStageDialog(p, 6)
            val open = call("observe", "gaphint")["open"] as Map<*, *>
            assertTrue("canContinue" !in open && "do what it says" in open["hint"].toString(), "$open")
            for (args in listOf(emptyArray(), arrayOf<Pair<String, Any?>>("times" to 5)))
                assertTrue("do what it says" in assertThrows(ToolError::class.java) { call("dialogue_continue", "gaphint", *args) }.message!!)
        }
    }

    /** A cutscene's player can't walk, so its dialogue isn't closed by a walk: closing it would strand the scene. */
    @Test fun aCutscenesDialogueIsNotClosed() {
        agent("gapscene").use { p ->
            p.dialogueInterpreter.sendDialogue("Gigantic...")
            p.lock()
            val e = assertThrows(ToolError::class.java) { call("close_interface", "gapscene") }
            assertTrue(e.message!!.contains("cutscene"), e.message)
            assertTrue(p.dialogueInterpreter.dialogue != null || p.interfaceManager.chatbox != null, "the line stays open")
            p.unlock()
        }
    }

    @Test fun aDialoguesOptionsAreReadAndChosen() {
        agent("gaptalk").use { p ->
            var picked = -1
            p.dialogueInterpreter.sendOptions("Pick one", "Alpha", "Beta")
            p.dialogueInterpreter.addAction { _, button -> picked = button }
            val text = rows(screen("gaptalk", "chatbox"), "text").map { it["text"] }
            assertTrue(text.containsAll(listOf("Pick one", "Alpha", "Beta")), "$text")
            call("dialogue_choose", "gaptalk", "option" to "Beta")
            assertEquals(3, picked)
        }
    }

    @Test fun anOptionWhoseTextIsANumberIsChosenByItsText() {
        agent("gapnumber").use { p ->
            var picked = -1
            p.dialogueInterpreter.sendOptions("How many years?", "38", "36")
            p.dialogueInterpreter.addAction { _, button -> picked = button }
            call("dialogue_choose", "gapnumber", "option" to "36")
            assertEquals(3, picked, "\"36\" was read as a place, not as the option's text")
            p.dialogueInterpreter.sendOptions("Pick one", "Alpha", "Beta")
            p.dialogueInterpreter.addAction { _, button -> picked = button }
            call("dialogue_choose", "gapnumber", "option" to "1")
            assertEquals(2, picked, "a number that is no option's text is still a place")
        }
    }

    @Test fun aButtonPressCarriesItsItem() {
        agent("gapitem").use { p ->
            unequipped = -1
            p.equipment.replace(Item(Items.IRON_MED_HELM_1137), 0)
            p.interfaceManager.open(Component(667))
            // the equipment screen's Remove runs the item's own unequip rule, found by the item id the click names
            call("press_button", "gapitem", "interface" to 667, "component" to 14, "slot" to 0, "item" to Items.IRON_MED_HELM_1137)
            assertEquals(Items.IRON_MED_HELM_1137, unequipped)
            assertNull(p.equipment[0])
        }
    }

    @Test fun observeShowsEquipmentBySlotBonusesAndPrayer() {
        agent("gapgear").use { p ->
            p.skills.setStaticLevel(Skills.PRAYER, 50); p.skills.setLevel(Skills.PRAYER, 50); p.skills.prayerPoints = 37.0
            p.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), 3)
            core.game.container.impl.EquipmentContainer.updateBonuses(p)
            p.inventory.add(Item(Items.LOBSTER_379), true, 5)
            p.settings.specialEnergy = 60
            val o = call("observe", "gapgear")
            val worn = rows(o, "equipment").single()
            assertEquals(listOf("Rune scimitar", 3, "weapon"), listOf(worn["name"], worn["slot"], worn["where"]))
            assertTrue(((o["bonuses"] as Map<String, Int>)["attackSlash"] ?: 0) > 0, "${o["bonuses"]}")
            val lobster = rows(o, "inventory").single()
            assertEquals(5, lobster["slot"])
            assertTrue((lobster["options"] as List<String>).contains("Eat"), "${lobster["options"]}")
            assertEquals(37, (o["prayer"] as Map<String, Any?>)["points"])
            assertEquals(60, (o["special"] as Map<String, Any?>)["energy"])
            assertEquals("modern", o["spellbook"])

            val on = call("prayer", "gapgear", "name" to "protect from melee")
            assertEquals(true, on["on"])
            assertEquals(listOf("Protect from melee"), (call("observe", "gapgear")["prayer"] as Map<String, Any?>)["active"])
            assertEquals(false, call("prayer", "gapgear", "name" to "Protect from melee", "on" to false)["on"])
            assertTrue(rows(call("prayer", "gapgear"), "prayers").any { it["name"] == "Piety" && it["usable"] == false })
            for (skill in listOf(core.game.node.entity.skill.Skills.PRAYER, core.game.node.entity.skill.Skills.DEFENCE)) p.skills.setStaticLevel(skill, 99)
            fun rigor() = rows(call("prayer", "gapgear"), "prayers").single { it["name"] == "Rigor" }["usable"]
            assertEquals(false, rigor(), "its scroll is not read")
            core.api.setAttribute(p, "/save:prayer:rigor", true)
            assertEquals(true, rigor())
        }
    }

    @Test fun theStatusBlockSaysWhenThePlayerStandsInACopy() {
        // a copy east of the map, where copies go once the west side is full: its tiles look like the overworld's
        val east = core.game.world.map.build.DynamicRegion.copy(12850, core.game.world.map.Location.create(64 shl 6, 2 shl 6, 0))
        agent("gapcopy").use { p ->
            assertNull(call("observe", "gapcopy", "radius" to 1)["instance"])
            p.location = east.baseLocation.transform(20, 20, 0)
            assertEquals(true, call("observe", "gapcopy", "radius" to 1)["instance"])
        }
    }

    /** In a copy, a trip that need not end on its tile stays when already beside it (onto a follower's tile it moved her
     *  off it, round and round); one that must end there walks the step. */
    @Test fun inACopyTravelToBesideTheTileStaysUnlessExact() {
        val east = core.game.world.map.build.DynamicRegion.copy(12850, core.game.world.map.Location.create(65 shl 6, 2 shl 6, 0))
        agent("gapbeside").use { p ->
            val here = east.baseLocation.transform(20, 20, 0)
            p.location = here
            val goal = here.transform(1, 0, 0)
            assertEquals("arrived", call("travel_to", "gapbeside", "x" to goal.x, "y" to goal.y, "budgetTicks" to 6)["result"])
            assertEquals(here, p.location)
            assertEquals("arrived", call("travel_to", "gapbeside", "x" to goal.x, "y" to goal.y, "exact" to true, "budgetTicks" to 6)["result"])
            assertEquals(goal, p.location)
        }
    }

    @Test fun aHintArrowOnABotNamesItAsPlayerOptionFindsIt() {
        // a bot's name is its account's ("/aip12:Gap Foe"); player_option matches the username ("Gap Foe"), as Fist of Guthix's arrow needs
        agent("gaphint").use { p ->
            val bot = core.game.bots.AIPlayer(p.location.transform(1, 0, 0), "Gap Foe")
            try {
                bot.init()
                HintIconManager.registerHintIcon(p, bot)
                assertEquals(bot.username, (call("observe", "gaphint")["hintArrow"] as Map<String, Any?>)["on"])
            } finally { core.game.bots.AIPlayer.deregister(bot.uid) }
        }
    }

    @Test fun observeShowsEffectsHintArrowAndOverlay() {
        agent("gapfx").use { p ->
            p.skullManager.isSkulled = true
            p.skills.setLevel(Skills.ATTACK, p.skills.getStaticLevel(Skills.ATTACK) + 3)
            HintIconManager.registerHintIcon(p, p.location.transform(2, 0, 0))
            PestControlActivityPlugin().openLanderInterface(p)
            val o = call("observe", "gapfx")
            val fx = o["effects"] as Map<String, Any?>
            assertEquals(true, fx["skulled"])
            assertEquals(mapOf("Attack" to 3), fx["boosts"])
            assertEquals(p.location.x + 2, (o["hintArrow"] as Map<String, Any?>)["x"])
            assertEquals(407, o["overlay"])
            // a minigame's overlay is read like any interface: the lander's points and boat
            val text = rows(screen("gapfx", "overlay"), "text").map { it["text"].toString() }
            assertTrue(text.contains("Points: 0") && text.contains("Novice"), "$text")
        }
    }

    /** An AI in a Castle Wars game read "%1 Min" and "Zamorak = %1" (the overlay's numbers are the client's scripts),
     *  and left a waiting room whose countdown had not begun: observe says the side, score, standards and the start. */
    @Test fun observeSaysACastleWarsGamesScoreAndStart() {
        val cw = content.minigame.castlewars.CastleWarsGame
        val sara = content.minigame.castlewars.CastleWarsTeam.SARADOMIN
        agent("gapcw").use { p ->
            cw.reset()
            cw.waiting.getValue(sara).add(p)
            cw.score[sara.other] = 2
            try {
                var game = call("observe", "gapcw")["castleWars"] as Map<String, Any?>
                assertEquals("Saradomin", game["side"])
                assertEquals(mapOf("Saradomin" to 0, "Zamorak" to 2), game["score"])
                assertEquals("safe", (game["standards"] as Map<String, Any?>)["Zamorak"])
                assertEquals("when the other side's room has someone in it", game["startsIn"])
                TestUtils.getMockPlayer("gapcw2").use { other ->
                    cw.waiting.getValue(sara.other).add(other)
                    game = call("observe", "gapcw")["castleWars"] as Map<String, Any?>
                    assertTrue(game["startsIn"].toString().endsWith(" min"), "$game")
                }
            } finally { cw.reset(); cw.score.keys.forEach { cw.score[it] = 0 } }
        }
    }

    /** The loot lines the academy client keeps out of its chat box (a pickpocket's takings) are not the agent's messages either. */
    @Test fun theClientsHiddenLootLinesNeverReachTheAgent() {
        agent("gaploot").use { p ->
            p.packetDispatch.sendMessage("You pick the man's pocket.")
            p.packetDispatch.sendMessage("academy-pickpocket:Man|2|995:3")
            val said = events("gaploot", "message").map { it["text"].toString() }
            assertEquals(listOf("You pick the man's pocket."), said.filter { "pocket" in it || "academy-" in it })
        }
    }

    /** A line for the clan, trade or assist channel carries the client's routing suffix; the agent reads it as drawn. */
    @Test fun aChannelLineReachesTheAgentWithoutItsSuffix() {
        agent("gapclan").use { p ->
            p.packetDispatch.sendMessage("You leave the party.:clan:")
            p.packetDispatch.sendMessage("Sending trade offer...:trade:")
            assertEquals(listOf("You leave the party.", "Sending trade offer..."), events("gapclan", "message").map { it["text"] }.takeLast(2))
            // the loot lines the client hides from its chat (a pickpocket's takings) are no message for the agent either
            content.system.ContainerLoot.pickpocket(p, NPC(org.rs09.consts.NPCs.MAN_1, p.location), listOf(Item(Items.COINS_995, 3)))
            content.system.ContainerLoot.messages(p.location, listOf(Item(Items.COINS_995, 30))).forEach { p.packetDispatch.sendMessage(it) }
            p.packetDispatch.sendMessage("You pick the man's pocket.")
            assertEquals(listOf("Sending trade offer...", "You pick the man's pocket."), events("gapclan", "message").map { it["text"] }.takeLast(2))
        }
    }

    /** Another player's words are data: a PM shaped like a trade request or a group invite stays a PM (no request from
     *  it), and PMs and clan lines are marked untrusted; the game's own request still is one. */
    @Test fun aPrivateMessageIsNeverARequestAndIsMarkedUntrusted() {
        agent("gappm").use { p ->
            val s = Agents.get("gappm")!!.session
            s.capture(core.net.packet.context.MessageContext(p, "evil", 0, core.net.packet.context.MessageContext.RECIEVE_MESSAGE, "x:tradereq:"))
            s.capture(core.net.packet.context.MessageContext(p, "evil", 0, core.net.packet.context.MessageContext.RECIEVE_MESSAGE, "evil invites you to Group 1: Barrows. Open the Group Finder"))
            s.capture(core.net.packet.context.MessageContext(p, "evil", 0, core.net.packet.context.MessageContext.CLAN_MESSAGE, "rook:tradereq:"))
            assertEquals(emptyList<Any>(), events("gappm", "trade_request"))
            assertEquals(emptyList<Any>(), events("gappm", "request"))
            assertEquals(listOf(true, true), events("gappm", "pm").map { it["untrusted"] })
            assertEquals(listOf(true), events("gappm", "chat").map { it["untrusted"] })
            // global chat reaches a player as a game message, colours and all
            core.game.system.communication.GlobalChat.process("evil", "x:tradereq:", 0)
            assertEquals(emptyList<Any>(), events("gappm", "trade_request"))
            assertEquals(mapOf("channel" to "global", "from" to "evil", "text" to "x:tradereq:", "untrusted" to true), events("gappm", "chat").last())
            assertEquals(true, events("gappm", "message").last()["untrusted"])
            p.packetDispatch.sendMessage("Rook:tradereq:")
            assertEquals(listOf("Rook"), events("gappm", "trade_request").map { it["from"] })
        }
    }

    /** A co-pilot at a person's controls gives no more than Copilot.GIVE_MAX away on its own: its Accept of the confirm
     *  screen waits, and the person's own click (the screen is in front of them) accepts it. */
    @Test fun aCoPilotsLargeTradeWaitsForItsPerson() {
        agent("gapgivea").use { a -> agent("gapgiveb").use { b ->
            a.inventory.add(Item(Items.COINS_995, 500_000))
            // the co-pilot takes the controls first (a staff character's open screens close as it does)
            platform.agent.Copilot.command(a, "give the coins away")
            platform.agent.Copilot.attach(platform.agent.Copilot.session("gapgivea")!!.id)
            assertEquals("running", platform.agent.Copilot.session("gapgivea")?.state)
            a.requestManager.request(b, RequestType.TRADE)
            b.requestManager.request(a, RequestType.TRADE)
            call("trade", "gapgivea", "action" to "offer", "item" to "Coins", "amount" to "all")
            call("trade", "gapgiveb", "action" to "accept")
            assertEquals("confirm", call("trade", "gapgivea", "action" to "accept")["screen"])
            assertEquals("running", platform.agent.Copilot.session("gapgivea")?.state, "the co-pilot has the controls")
            call("trade", "gapgiveb", "action" to "accept")
            call("trade", "gapgivea", "action" to "accept")
            assertEquals(0, b.inventory.getAmount(Items.COINS_995), "the AI's Accept waits")
            assertEquals("confirm", call("trade", "gapgivea")["screen"], "the trade still open")
            // the person's own click (no AI's packet) accepts it
            core.net.packet.PacketProcessor.enqueue(core.net.packet.`in`.Packet.IfAction(a, 155, 0, 334, 20, -1))
            TestUtils.advanceTicks(2, false)
            assertEquals(500_000, b.inventory.getAmount(Items.COINS_995))
            platform.agent.Copilot.command(a, "stop")
        } }
    }

    @Test fun anNpcsShoutNearbyIsAnEvent() {
        agent("gapshout").use { p ->
            val at = p.location
            val near = core.game.node.entity.npc.NPC(13447, at.transform(3, 0, 0)); val far = core.game.node.entity.npc.NPC(13447, at.transform(40, 0, 0))
            near.sendChat("Fear the shadow!"); far.sendChat("Not heard")
            val shout = events("gapshout", "shout").single()
            assertEquals(listOf(13447, at.x + 3, at.y, "Fear the shadow!"), listOf("id", "x", "y", "text").map { shout[it] })
        }
    }

    @Test fun theMaidensRoomIsSeenAndFoughtThroughTheTools() {
        val conf = ServerConfigParser.tomlData
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        content.minigame.theatreofblood.Theatre.Listeners().defineListeners()
        content.skill.magic.IceSpells().newInstance(null) // as the plugin scan does
        content.minigame.theatreofblood.Theatre.Creatures().let { core.game.node.entity.npc.NPCBehavior.register(it.ids, it) } // as ClassScanner does
        try {
            agent("gapmaiden").use { p ->
                call("setup", "gapmaiden", "theatre" to mapOf("mode" to "entry"))
                val f = content.minigame.theatreofblood.Theatre.room(p) as content.minigame.theatreofblood.Maiden.Fight
                try {
                    TestUtils.advanceTicks(2, false)
                    val before = call("observe", "gapmaiden", "radius" to 30)
                    assertEquals("Theatre of Blood", (before["place"] as Map<String, Any?>)["name"])
                    assertEquals("outside the barrier", (before["theatre"] as Map<String, Any?>)["you"])
                    val her = (call("observe", "gapmaiden")["theatre"] as Map<String, Any?>)["boss"] as Map<String, Any?> // further off than observe looks by itself
                    assertEquals(listOf(f.maiden.location.x, f.maiden.location.y, 6), listOf(her["x"], her["y"], her["size"]))
                    val door = (before["theatre"] as Map<String, Any?>)["barrier"] as Map<String, Any?> // down the hall's steps and along the corridor
                    call("walk_to", "gapmaiden", "x" to (door["x"] as Int) + 2, "y" to door["y"], "maxTicks" to 60)
                    assertEquals(listOf((door["x"] as Int) + 2, door["y"]), listOf(p.location.x, p.location.y))
                    val near = call("observe", "gapmaiden", "radius" to 30)["nearby"] as Map<String, Any?>
                    assertTrue("Attack" in rows(near, "npcs").first { it["name"] == "The Maiden of Sugadinti" }["options"] as List<String>)
                    assertTrue("Pass" in rows(near, "objects").first { it["name"] == "Barrier" }["options"] as List<String>)
                    call("interact", "gapmaiden", "target" to "Barrier", "option" to "Pass", "maxTicks" to 30)
                    TestUtils.advanceTicks(1, false)
                    assertTrue(f.started && f.inside(p.location))
                    f.throwBlood(listOf(p))
                    val danger = events("gapmaiden", "danger").last { it["what"] == "blood" }
                    val landing = (call("observe", "gapmaiden")["theatre"] as Map<String, Any?>)["bloodLanding"] as Map<String, Any?>
                    assertEquals(danger["tiles"], landing["tiles"])
                    TestUtils.advanceTicks(content.minigame.theatreofblood.Maiden.BLOOD_TICKS + 1, false)
                    val floor = rows(call("observe", "gapmaiden")["theatre"] as Map<String, Any?>, "bloodOnFloor")
                    assertTrue(floor.containsAll(danger["tiles"] as List<Map<String, Any?>>), "$floor")
                    p.properties.teleportLocation = f.maiden.location.transform(16, 2, 0) // every gate within the 15 tiles a spell reaches
                    TestUtils.advanceTicks(2, false)
                    f.call()
                    val far = f.matomenos.maxByOrNull { it.location.getDistance(p.location) }!!
                    val cast = call("cast_spell", "gapmaiden", "spell" to "Ice Barrage", "target" to "Nylocas Matomenos", "x" to far.location.x, "y" to far.location.y, "maxTicks" to 1)
                    assertSame(far, p.properties.combatPulse.lastVictim, "$cast") // one cast: the pulse has let go of it since
                } finally { f.raid.end() }
            }
        } finally { ServerConfigParser.tomlData = conf }
    }

    @Test fun aTradeIsReadFromBothSidesAndAccepted() {
        agent("gaptrada").use { a -> agent("gaptradb").use { b ->
            a.inventory.add(Item(Items.LOBSTER_379, 3))
            a.requestManager.request(b, RequestType.TRADE)
            assertEquals(listOf("gaptrada"), events("gaptradb", "trade_request").map { it["from"].toString().lowercase() })
            b.requestManager.request(a, RequestType.TRADE)
            assertEquals("offer", call("trade", "gaptrada")["screen"])

            call("trade", "gaptrada", "action" to "offer", "item" to "Lobster", "amount" to "all")
            val seen = call("trade", "gaptradb")
            assertEquals("gaptrada", seen["partner"].toString().lowercase())
            assertEquals(3, rows(seen, "theirOffer").filter { it["name"] == "Lobster" }.sumOf { it["count"] as Int })
            // the same offer on the screen itself: the partner's side of interface 335
            assertTrue(rows(screen("gaptradb", "main"), "items").any { g -> rows(g, "items").any { it["name"] == "Lobster" } })

            call("trade", "gaptradb", "action" to "accept")
            val waiting = call("trade", "gaptrada")
            assertEquals(listOf(false, true), listOf(waiting["accepted"], waiting["theyAccepted"]))
            assertEquals("confirm", call("trade", "gaptrada", "action" to "accept")["screen"])
            call("trade", "gaptrada", "action" to "accept")
            assertEquals(false, call("trade", "gaptradb", "action" to "accept")["open"])
            assertEquals(3, b.inventory.getAmount(Items.LOBSTER_379))
            assertEquals(0, a.inventory.getAmount(Items.LOBSTER_379))
        } }
    }

    /** The duel screen lists every rule, ticked or not: each says whether it is on, so a challenge with none ticked is not
     *  read as every rule on (thorn declined rook's duels as "Fun Weapons"); one ticked shows on both sides, and
     *  with both accepting the duel goes on to its confirm screen. */
    @Test fun aDuelsRulesScreenSaysWhichRulesAreOn() {
        agent("gapduela").use { a -> agent("gapduelb").use { b ->
            a.requestManager.request(b, DuelArenaActivity.FRIEND_REQUEST)
            b.requestManager.request(a, DuelArenaActivity.FRIEND_REQUEST)
            assertEquals(637, b.interfaceManager.opened?.id, "the rules screen")
            fun rule(who: String, label: String) = rows(screen(who, "main"), "buttons").first { it["label"] == label }
            for (label in listOf("No Ranged", "Fun Weapons", "No Movement")) assertEquals(false, rule("gapduelb", label)["on"], label)
            call("press_button", "gapduela", "interface" to 637, "component" to 19)
            assertEquals(true, rule("gapduelb", "No Ranged")["on"], "ticked by the other side")
            assertEquals(false, rule("gapduelb", "Fun Weapons")["on"])
            call("press_button", "gapduela", "interface" to 637, "component" to 83)
            call("press_button", "gapduelb", "interface" to 637, "component" to 83)
            assertEquals(639, a.interfaceManager.opened?.id, "both accepted: the confirm screen")
        } }
    }

    /** A bank chest behind a wall is no bank near: bank shows it from there all the same, and a deposit says to travel. */
    @Test fun aBankChestBehindAWallIsNotOpened() {
        agent("gapwall").use { p ->
            p.location = core.game.world.map.Location.create(2935, 3278, 0) // outside the Crafting Guild's wall, a tile from its chest
            assertEquals(false, call("bank", "gapwall")["open"])
            assertTrue("travel_to" in assertThrows(ToolError::class.java) { call("bank_deposit", "gapwall", "item" to "all") }.message!!)
            p.location = core.game.world.map.Location.create(2935, 3280, 0) // inside, beside it
            assertEquals("opening", platform.agent.Economy.openBankNear(Agents.get("gapwall")!!, p))
        }
    }

    /** The bank's potion storage is the AI's too: bank lists it, bank_withdraw takes from it when the bank's slots hold
     *  none (a kind by name, one dose, or vials), bank_deposit puts potions and vials in with potion_storage. */
    @Test fun theBanksPotionStorageIsTheAisToo() {
        agent("gappots").use { p ->
            val prayer = content.interfaces.PotionStore.kind(Items.PRAYER_POTION4_2434)!!
            val store = content.interfaces.PotionStore.of(p)
            store.doses[prayer.key] = 10; store.vials = 4
            p.bank.open()
            @Suppress("UNCHECKED_CAST") val storage = call("bank", "gappots")["potionStorage"] as Map<String, Any?>
            val row = (storage["potions"] as List<Map<String, Any?>>).single()
            assertEquals("Prayer potion", row["name"]); assertEquals(10, row["doses"]); assertEquals(2, row["potions"]); assertEquals(4, storage["vials"])

            call("bank_withdraw", "gappots", "item" to "Prayer potion", "amount" to 1)
            assertEquals(1, p.inventory.getAmount(Items.PRAYER_POTION4_2434), "a full-dose potion from the storage")
            call("bank_withdraw", "gappots", "item" to "Prayer potion(2)", "amount" to 1)
            assertEquals(1, p.inventory.getAmount(Items.PRAYER_POTION2_141), "one of the dose asked for")
            assertEquals(4, store.doses[prayer.key]); assertEquals(2, store.vials)
            assertEquals(4, store.dose(prayer), "the storage's own withdraw dose is left as it was")
            call("bank_withdraw", "gappots", "item" to "Vial", "amount" to 1)
            assertEquals(1, p.inventory.getAmount(Items.VIAL_229))

            call("bank_deposit", "gappots", "item" to "Prayer potion(4)", "potion_storage" to true)
            assertEquals(0, p.inventory.getAmount(Items.PRAYER_POTION4_2434))
            assertEquals(8, store.doses[prayer.key], "back in as doses")
            p.inventory.add(Item(Items.LOBSTER_379, 1))
            assertThrows(ToolError::class.java) { call("bank_deposit", "gappots", "item" to "Lobster", "potion_storage" to true) }
            assertThrows(ToolError::class.java) { call("bank_withdraw", "gappots", "item" to "Super attack", "amount" to 1) }
        }
    }

    /** The rune pouch's runes are in observe while it is carried, and in bank wherever it is. */
    @Test fun theRunePouchsRunesAreSeen() {
        agent("gappouch").use { p ->
            content.skill.slayer.SlayerRewards.of(p).pouch.contents[Items.FIRE_RUNE_554] = 300
            p.bank.open()
            @Suppress("UNCHECKED_CAST") assertEquals(mapOf("Fire rune" to 300), call("bank", "gappouch")["runePouch"])
            assertNull(Character.state(Agents.get("gappouch"), p)["runePouch"], "a pouch not carried casts nothing")
            p.inventory.add(Item(content.skill.slayer.RewardItems.RUNE_POUCH, 1))
            assertEquals(mapOf("Fire rune" to 300), Character.state(Agents.get("gappouch"), p)["runePouch"])
        }
    }

    /** bank_preset lists, saves, loads, renames and deletes the bank's presets as its tabs do. */
    @Test fun theBanksPresetsAreTheAisToo() {
        agent("gapset").use { p ->
            p.bank.open()
            p.inventory.add(Item(Items.LOBSTER_379, 3)); p.inventory.add(Item(Items.COINS_995, 50))
            @Suppress("UNCHECKED_CAST") val saved = call("bank_preset", "gapset", "action" to "save", "preset" to "fishing")["saved"] as Map<String, Any?>
            assertEquals(1, saved["slot"]); assertEquals("Fishing", saved["name"])
            assertEquals(listOf(mapOf("name" to "Lobster", "count" to 3), mapOf("name" to "Coins", "count" to 50)), saved["inventory"])
            call("bank_deposit", "gapset", "item" to "all")
            assertEquals(28, p.inventory.freeSlots(), "all deposited")
            @Suppress("UNCHECKED_CAST") val loaded = call("bank_preset", "gapset", "action" to "load", "preset" to "Fishing")
            assertEquals(3, p.inventory.getAmount(Items.LOBSTER_379), "the preset's items are back: ${loaded["loaded"]}")
            assertEquals(50, p.inventory.getAmount(Items.COINS_995))
            call("bank_preset", "gapset", "action" to "rename", "preset" to "1", "name" to "lobsters")
            @Suppress("UNCHECKED_CAST") val listed = call("bank_preset", "gapset")["presets"] as List<Map<String, Any?>>
            assertEquals("Lobsters", listed.single()["name"])
            assertEquals("Lobsters", call("bank_preset", "gapset", "action" to "delete", "preset" to "lobsters")["deleted"])
            @Suppress("UNCHECKED_CAST") assertTrue((call("bank_preset", "gapset")["presets"] as List<*>).isEmpty())
            assertThrows(ToolError::class.java) { call("bank_preset", "gapset", "action" to "load", "preset" to "nothing") }
        }
    }

    @Test fun theBankShowsTabsAndPlaceholdersAndItsScreenWithdraws() {
        agent("gapbank").use { p ->
            for (id in listOf(Items.COINS_995, Items.DIAMOND_1601, Items.LOBSTER_379)) p.bank.add(Item(id, 5))
            p.bank.replace(Item(Items.RUBY_1603, 0), 3, false) // a placeholder
            val starts = p.bank.tabStartSlot
            starts[1] = 0; for (t in 2..10) starts[t] = 2
            p.bank.open()
            val items = rows(call("bank", "gapbank"), "items").associateBy { it["name"] }
            assertEquals(1, items["Diamond"]!!["tab"])
            assertNull(items["Lobster"]!!["tab"])
            assertEquals(2, items["Lobster"]!!["slot"])
            assertEquals(true, items["Ruby"]!!["placeholder"])

            // the bank's own screen: the grid is read with interface, an item withdrawn and a tab viewed with its buttons
            val grid = rows(screen("gapbank", "main"), "items").first { it["component"] == 73 }
            val lobster = rows(grid, "items").first { it["name"] == "Lobster" }
            call("press_button", "gapbank", "interface" to 762, "component" to 73, "slot" to lobster["slot"], "item" to lobster["id"])
            assertEquals(1, p.inventory.getAmount(Items.LOBSTER_379))
            call("press_button", "gapbank", "interface" to 762, "component" to 39)
            assertEquals(1, call("bank", "gapbank")["viewingTab"])
        }
    }

    /** A walk that ends off its tile says so: "idle" is only for standing on it (residents read idle as arrived). */
    @Test fun aWalkThatEndsOffItsTileIsNotIdle() {
        agent("gapshort").use { p ->
            p.location = core.game.world.map.Location(3222, 3218, 0)
            val far = call("walk_to", "gapshort", "x" to 3222, "y" to 3290, "maxTicks" to 8)
            assertTrue(far["result"] in setOf("stopped_short", "unreachable", "budget"), "${far["result"]}")
            if (far["result"] != "budget") assertTrue(far["reason"].toString().contains("3222,3290"), "${far["reason"]}")
        }
    }

    /** A stack of banknotes has no Eat: of two items with the name the one that takes the option is clicked, and with
     *  only the notes the error says what they are. */
    @Test fun anOptionGoesToTheItemThatTakesItAndBanknotesAreNamed() {
        agent("gapnote").use { p ->
            p.inventory.clear()
            p.inventory.add(Item(Items.LOBSTER_380, 5))
            val e = assertThrows(ToolError::class.java) { call("inventory_option", "gapnote", "item" to "Lobster", "option" to "Eat") }
            assertTrue(e.message!!.contains("banknotes"), e.message)
            p.inventory.add(Item(Items.LOBSTER_379))
            call("inventory_option", "gapnote", "item" to "Lobster", "option" to "Eat", "maxTicks" to 3) // no refusal: the lobster takes it
        }
    }

    /** Food eaten in the middle of something answers after the ticks asked for (0.6 s), not the twenty it waits by itself (12 s). */
    @Test fun anItemsOptionWaitsNoLongerThanAsked() {
        agent("gapeat").use { p ->
            p.inventory.clear(); p.inventory.add(Item(Items.LOBSTER_379))
            p.locks.lockMovement(100_000) // busy for longer than any wait
            val from = System.nanoTime()
            assertEquals("budget", call("inventory_option", "gapeat", "item" to "Lobster", "option" to "Eat", "maxTicks" to 1)["result"])
            assertTrue(System.nanoTime() - from < 8_000_000_000, "it waited on")
        }
    }

    /** With an item and banknotes of it in the pack (batched mining gives the extras noted), use_item takes the item: a
     *  chisel does nothing to a note. */
    @Test fun anItemIsUsedOnTheItemNotOnItsBanknotes() {
        var on = 0
        object : InteractionListener {
            override fun defineListeners() { onUseWith(core.game.interaction.IntType.ITEM, Items.CHISEL_1755, Items.GRANITE_5KG_6983) { _, _, with -> on = with.id; true } }
        }.defineListeners()
        agent("gapnoted").use { p ->
            p.inventory.clear()
            p.inventory.add(Item(Items.GRANITE_5KG_6984, 1)); p.inventory.add(Item(Items.CHISEL_1755)); p.inventory.add(Item(Items.GRANITE_5KG_6983))
            call("use_item", "gapnoted", "item" to "Chisel", "target" to "Granite (5kg)", "maxTicks" to 3)
            assertEquals(Items.GRANITE_5KG_6983, on)
        }
    }

    /** Ladder 12389 is the goblin village's (Recipe for Disaster) and others': away from the village it climbs as any ladder. */
    @Test fun aLadderSharingTheGoblinKitchensIdStillClimbs() {
        content.quest.recipefordisaster.RfdGoblinListeners().defineListeners()
        agent("gapladder").use { p ->
            p.location = core.game.world.map.Location(3115, 3452, 0) // the brass-key shed over Edgeville Dungeon
            call("interact", "gapladder", "target" to "Ladder", "option" to "Climb-down", "maxTicks" to 12)
            assertTrue(p.location.y > 9000, "down in the dungeon, not ${p.location}")
        }
    }

    /** The brass-key shed's door opens from inside without the key (2009's rule: the key is to get in, not out), and
     *  stays locked to someone outside without it. */
    @Test fun theBrassKeyShedLetsYouOutWithoutTheKey() {
        content.area.varrock.VarrockInteractionListener().defineListeners()
        agent("gapshed").use { p ->
            p.inventory.clear()
            p.location = core.game.world.map.Location(3115, 3449, 0) // outside, south of the door
            call("interact", "gapshed", "target" to "Door", "option" to "Open", "x" to 3115, "y" to 3450, "maxTicks" to 6)
            assertTrue(p.location.y <= 3449, "kept out without the key: ${p.location}")
            p.location = core.game.world.map.Location(3115, 3451, 0) // inside, by the ladder up from the dungeon
            call("interact", "gapshed", "target" to "Door", "option" to "Open", "x" to 3115, "y" to 3450, "maxTicks" to 8)
            assertTrue(p.location.y <= 3450, "let out: ${p.location}")
        }
    }

    /** make answers the anvil's own screen: a product by name, as a click on its cell does; noted bars do not count. */
    @Test fun makeSmithsWhatIsAskedForOnTheAnvilsScreen() {
        agent("gapanvil").use { p ->
            p.inventory.clear()
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.SMITHING, 99)
            p.inventory.add(Item(Items.HAMMER_2347), Item(Items.IRON_BAR_2351, 3))
            content.skill.smithing.SmithingBuilder(Item(Items.IRON_BAR_2351)).build(p)
            assertEquals(300, p.interfaceManager.opened?.id)
            val e = assertThrows(ToolError::class.java) { call("make", "gapanvil", "item" to "dragon claws") }
            assertTrue(e.message!!.contains("Iron 2h sword"), e.message)
            call("make", "gapanvil", "item" to "2h sword", "amount" to "1", "maxTicks" to 20)
            assertEquals(1, p.inventory.getAmount(Items.IRON_2H_SWORD_1309))
            assertEquals(0, p.inventory.getAmount(Items.IRON_BAR_2351), "three bars for the sword")
        }
    }

    /** make answers the game's other making screens by name, and observe lists what they make. */
    @Test fun makeAnswersTheSawmillTheTannerAndTheObelisk() {
        agent("gapmake").use { p ->
            fun open() = (call("observe", "gapmake")["open"] as Map<String, Any?>)["make"] as List<String>
            p.inventory.clear()
            p.inventory.add(Item(Items.COINS_995, 5000), Item(Items.OAK_LOGS_1521, 3), Item(Items.COWHIDE_1739, 2))
            p.interfaceManager.open(core.game.component.Component(403))
            assertTrue(open().any { it.startsWith("Oak plank") && "250 coins" in it }, open().toString())
            val e = assertThrows(ToolError::class.java) { call("make", "gapmake") }
            assertTrue("Teak plank" in e.message!!, e.message)
            call("make", "gapmake", "item" to "Oak plank", "amount" to "2", "maxTicks" to 5)
            assertEquals(2, p.inventory.getAmount(Items.OAK_PLANK_8778))
            content.skill.crafting.TanningProduct.open(p, 804)
            call("make", "gapmake", "item" to "Hard leather", "amount" to "all", "maxTicks" to 5)
            assertEquals(2, p.inventory.getAmount(Items.HARD_LEATHER_1743))
            p.inventory.clear()
            content.skill.summoning.SummoningPouch.SPIRIT_WOLF_POUCH.items.forEach { p.inventory.add(Item(it.id, it.amount)) }
            content.skill.summoning.SummoningCreator.open(p, true)
            assertTrue(open().any { it.startsWith("Spirit wolf pouch (level 1:") }, open().toString())
            call("make", "gapmake", "item" to "Spirit wolf pouch", "maxTicks" to 20)
            assertEquals(1, p.inventory.getAmount(12047))
        }
    }

    /** observe tells the Slayer task: what to kill, how many are left and whose task it is. */
    @Test fun observeTellsTheSlayerTask() {
        agent("gapslayer").use { p ->
            assertNull(call("observe", "gapslayer")["slayer"])
            if (p.getAttribute<Any?>("slayer-manager", null) == null) content.skill.slayer.SlayerManager().login(p)
            content.skill.slayer.SlayerManager.getInstance(p).flags.apply { setTask(content.skill.slayer.Tasks.CAVE_CRAWLERS); setTaskAmount(50) }
            val task = call("observe", "gapslayer")["slayer"] as Map<String, Any?>
            assertTrue(task["task"].toString().contains("crawler", true) && task["left"] == 50, task.toString())
        }
    }

    /** A buy offer the inventory's coins do not cover says what it costs and what is carried. */
    @Test fun anOfferRefusedForCoinsSaysWhatIsShort() {
        agent("gapgecoins").use { p ->
            p.inventory.clear()
            p.inventory.add(Item(Items.COINS_995, 40))
            p.location = core.game.world.map.Location(3164, 3485, 0) // by the Grand Exchange's booths
            p.setAttribute("ge-records", core.game.ge.GrandExchangeRecords(p))
            val e = assertThrows(ToolError::class.java) { call("ge_offer", "gapgecoins", "side" to "buy", "item" to "Lobster", "quantity" to 10, "price" to 100) }
            assertTrue(e.message!!.contains("1000 coins") && e.message!!.contains("you carry 40"), e.message)
        }
    }

    @Test fun theGrandExchangeScreenSetsUpAnOffer() {
        agent("gapge").use { p ->
            p.setAttribute("ge-records", core.game.ge.GrandExchangeRecords(p))
            StockMarket.openFor(p)
            call("press_button", "gapge", "interface" to 105, "component" to 30) // the first slot's Buy
            val picked = call("ge_select", "gapge", "item" to "Lobster")
            val first = picked["draft"] as Map<String, Any?>
            assertEquals("Lobster", first["item"])
            call("press_button", "gapge", "interface" to 105, "component" to 164) // +10
            val draft = call("ge_status", "gapge")["draft"] as Map<String, Any?>
            assertEquals(listOf("buy", 0, (first["quantity"] as Int) + 10), listOf(draft["side"], draft["slot"], draft["quantity"]))
        }
    }

    /** Murphy on the Port Khazard pier talks: his Talk-to opened nothing, so a player could not hear how the trawler goes. */
    @Test fun murphyOnThePierTalks() {
        content.quest.recipefordisaster.RfdPiratePeteListeners().defineListeners()
        agent("gapmurphy").use { p ->
            p.location = core.game.world.map.Location(2668, 3163, 0)
            val npc = NPC.create(org.rs09.consts.NPCs.MURPHY_464, p.location.transform(1, 0, 0)); npc.init()
            call("interact", "gapmurphy", "target" to "Murphy", "option" to "Talk-to", "index" to npc.index, "maxTicks" to 5)
            val open = call("observe", "gapmurphy", "kinds" to listOf("npcs"))["open"] as Map<String, Any?>?
            assertTrue(open?.get("text").toString().contains("Good day to you Sir."), "Murphy's talk opened $open")
            npc.clear()
        }
    }

    @Test fun npcsCarryIndexAndHealthAndInteractTakesTheIndex() {
        agent("gapnpc").use { p ->
            val npc = NPC.create(1, p.location.transform(1, 0, 0)); npc.init()
            val row = rows(call("observe", "gapnpc", "name" to npc.name, "kinds" to listOf("npcs"))["nearby"] as Map<String, Any?>, "npcs").first { it["index"] == npc.index }
            assertEquals(npc.skills.lifepoints, row["hp"])
            assertNotNull(call("interact", "gapnpc", "target" to npc.name, "option" to "Talk-to", "index" to npc.index, "maxTicks" to 5)["result"])
            assertThrows(ToolError::class.java) { call("interact", "gapnpc", "target" to npc.name, "option" to "Talk-to", "index" to 32000) }
            npc.clear()
        }
    }

    @Test fun aFightTellsItsTargetDamageDealtAndTheKill() {
        agent("gapfight").use { p ->
            val npc = NPC.create(1, p.location.transform(1, 0, 0)); npc.init()
            p.properties.combatPulse.attack(npc)
            val target = (call("observe", "gapfight")["combat"] as Map<String, Any?>)["target"] as Map<String, Any?>
            assertEquals(listOf(npc.name, npc.index, npc.skills.maximumLifepoints), listOf(target["name"], target["index"], target["maxHp"]))
            npc.impactHandler.manualHit(p, 2, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
            call("observe", "gapfight")
            assertTrue(events("gapfight", "damage_dealt").sumOf { it["damage"] as Int } >= 2, "${events("gapfight", "damage_dealt")}") // its own punches land too
            // what NPC.finalizeDeath tells the killer (its drops and kill counters need stores the test world doesn't have)
            p.dispatch(core.game.event.NPCKillEvent(npc))
            val w = call("wait_event", "gapfight", "kinds" to listOf("kill"), "since" to 0, "maxTicks" to 10)
            assertEquals(listOf("event", npc.name), listOf(w["reason"], events("gapfight", "kill").single()["npc"]))
        }
    }

    @Test fun anItemUsedAtATileGoesToTheThingThereNotACarriedNamesake() {
        agent("gapnamesake").use { p ->
            usedOn = ""
            val at = p.location.transform(1, 0, 0)
            core.game.node.scenery.SceneryBuilder.add(core.game.node.scenery.Scenery(23291, at, 10, 0)) // an "Artefact" dig spot
            p.inventory.add(Item(Items.SPADE_952)); p.inventory.add(Item(11049)) // and an "Artefact" carried
            call("use_item", "gapnamesake", "item" to "Spade", "target" to "Artefact", "x" to at.x, "y" to at.y, "maxTicks" to 10)
            assertEquals("scenery", usedOn)
            usedOn = ""
            call("use_item", "gapnamesake", "item" to "Spade", "target" to "Artefact (23291)", "maxTicks" to 10) // by its id, as interact takes it
            assertEquals("scenery", usedOn)
        }
    }

    @Test fun anItemIsUsedOnAPlayerExaminedAndMoved() {
        agent("gapuse").use { p -> agent("gapother").use { other ->
            usedOn = ""
            p.inventory.add(Item(Items.SPADE_952)); p.inventory.add(Item(Items.LOBSTER_379))
            other.equipment.replace(Item(Items.IRON_MED_HELM_1137), 0)
            call("use_item", "gapuse", "item" to "Spade", "target" to "gapother", "maxTicks" to 10)
            assertEquals("gapother", usedOn)

            assertEquals(core.cache.def.impl.ItemDefinition.forId(Items.SPADE_952).examine, call("examine", "gapuse", "target" to "Spade")["examine"])
            val look = call("examine", "gapuse", "target" to "gapother")
            assertEquals("Iron med helm", rows(look, "equipment").single()["name"])

            val moved = call("move_item", "gapuse", "from" to 0, "to" to 5)
            assertEquals(Items.SPADE_952, p.inventory[5]?.id)
            assertEquals(5, rows(moved, "inventory").first { it["name"] == "Spade" }["slot"])
        } }
    }

    @Test fun emotesSpecialAndDiaryAreReadAndClicked() {
        agent("gapmisc").use { p ->
            assertTrue((call("emote", "gapmisc")["emotes"] as List<String>).contains("Wave"))
            call("emote", "gapmisc", "name" to "wave")
            assertThrows(ToolError::class.java) { call("emote", "gapmisc", "name" to "moonwalk") }

            assertThrows(ToolError::class.java) { call("special", "gapmisc", "on" to true) } // unarmed
            p.equipment.replace(Item(Items.DRAGON_DAGGER_1215), 3)
            p.getExtension<core.game.node.entity.combat.equipment.WeaponInterface>(core.game.node.entity.combat.equipment.WeaponInterface::class.java).updateInterface()
            assertEquals(true, call("special", "gapmisc", "on" to true)["on"])

            p.achievementDiaryManager.getDiary(DiaryType.LUMBRIDGE).finishTask(p, 0, 0)
            val all = rows(call("diary", "gapmisc"), "diaries").first { it["diary"] == "Lumbridge" }
            assertEquals(1, rows(all, "tiers")[0]["done"])
            val tier = rows(call("diary", "gapmisc", "diary" to "lumbridge"), "tiers")[0]
            assertEquals(listOf(true, false), rows(tier, "tasks").take(2).map { it["done"] })

            assertNull(call("clan", "gapmisc")["clan"])
            assertThrows(ToolError::class.java) { call("clan", "gapmisc", "action" to "say", "text" to "hello") }
            assertThrows(ToolError::class.java) { call("clan", "gapmisc", "action" to "join", "name" to "nobody_here") } // a refused join is said
            assertEquals(emptyList<Any>(), call("friends", "gapmisc")["friends"])
            assertEquals(false, call("duel", "gapmisc")["open"])
        }
    }

    @Test fun eventsTellXpAndInterfacesAndWaitEventTakesThem() {
        agent("gapevent").use { p ->
            call("observe", "gapevent") // a tick, so the watch has a baseline
            p.skills.addExperience(Skills.MINING, 50.0)
            p.interfaceManager.open(Component(275))
            setVarbit(p, 2375, 7)
            // the event first, then the condition: with both in one call the condition can hold before the tick that
            // logs the xp, and the result had no xp to list (a race seen under the gate's load)
            val w = call("wait_event", "gapevent", "kinds" to listOf("xp"), "since" to 0, "maxTicks" to 20)
            assertEquals("event", w["reason"])
            val c = call("wait_event", "gapevent", "until" to mapOf("interface" to 275, "varbit" to 2375, "value" to 7), "maxTicks" to 20)
            assertEquals("condition", c["reason"])
            assertEquals("Mining", events("gapevent", "xp").single()["skill"])
            assertEquals(listOf(275 to "opened"), events("gapevent", "interface").map { it["id"] to it["state"] })
            // xp is listed for the caller that named it, and left out of every other result
            assertTrue(rows(w, "events").any { it["kind"] == "xp" })
            assertFalse(rows(call("observe", "gapevent", "since" to 0), "events").any { it["kind"] == "xp" })
        }
    }

    /** A speedrun's setup sets Hitpoints 40 to 10 with the level: no under_attack (Quest world); a hit at the same level is one. */
    @Test fun hitpointsSetLowerWithTheirLevelAreNoHit() {
        agent("gaphpset").use { p ->
            p.skills.setStaticLevel(Skills.HITPOINTS, 40); p.skills.lifepoints = 40
            Agents.tick() // the baseline
            p.skills.setStaticLevel(Skills.HITPOINTS, 10); p.skills.lifepoints = 10
            Agents.tick()
            assertTrue(events("gaphpset", "under_attack").isEmpty(), "${events("gaphpset", "under_attack")}")
            p.skills.lifepoints = 7
            Agents.tick()
            assertEquals(3, events("gaphpset", "under_attack").single()["damage"])
        }
    }

    /** A trap's hit (the Isafdar leaf trap) was logged as by the monster last fought, a quest earlier. */
    @Test fun aTrapsHitNamesNoAttacker() {
        agent("gaptrap").use { p ->
            p.setAttribute("tutorial:complete", true)
            p.skills.lifepoints = 10
            Agents.tick()
            p.setAttribute("combat-attacker", NPC(org.rs09.consts.NPCs.MAN_1, p.location)) // a fight long over
            core.api.impact(p, 1)
            assertNull(Agents.hitBy(p))
            Agents.tick()
            assertNull(events("gaptrap", "under_attack").single()["by"])
        }
    }

    /** Brimhaven Dungeon's vines: Chop-down from the passage's side cuts the vine and walks the player through it. */
    @Test fun theBrimhavenDungeonsVinesChopWithAWieldedAxe() {
        content.area.brimhaven.BrimhavenDungeonListeners().defineListeners()
        agent("gapvine").use { p ->
            p.setAttribute("tutorial:complete", true)
            p.skills.setStaticLevel(Skills.WOODCUTTING, 99)
            p.equipment.replace(Item(org.rs09.consts.Items.IRON_AXE_1349), core.game.container.impl.EquipmentContainer.SLOT_WEAPON)
            p.location = core.game.world.map.Location(2683, 9570, 0); TestUtils.advanceTicks(2, false)
            val r = call("interact", "gapvine", "target" to "Vines", "option" to "Chop-down", "x" to 2683, "y" to 9569, "maxTicks" to 30)
            assertEquals(core.game.world.map.Location(2683, 9568, 0), p.location, "through the cut vine; $r")
        }
    }

    /** A bot's hit named it by its internal entity name ("/aip3096:Ordas128"), not the name players see. */
    @Test fun aBotsHitNamesTheBotAsShown() {
        val bot = core.game.bots.AIPlayer(core.game.world.map.Location(3222, 3218, 0))
        assertTrue(bot.name.startsWith("/aip"), bot.name)
        assertEquals(bot.username, Agents.shownName(bot))
        assertFalse(Agents.shownName(bot).startsWith("/aip"))
    }

    @Test fun fixturesSetPointsAndVarsReadThemBack() {
        val conf = ServerConfigParser.tomlData
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        try {
            agent("gapvars").use { p ->
                p.skills.setStaticLevel(Skills.PRAYER, 40)
                val set = call("setup", "gapvars", "prayerPoints" to 12, "runEnergy" to 30, "specialEnergy" to 50, "slayerPoints" to 150, "slayerTask" to "desert strykewyrms", "spellbook" to "lunar", "varps" to mapOf("1050" to 9), "attributes" to mapOf("gap:flag" to true, "petrate" to 0L))
                assertEquals(listOf(12, 50, 430), listOf(p.skills.prayerPoints.toInt(), p.settings.specialEnergy, p.spellBookManager.spellBook))
                assertEquals(150, content.skill.slayer.SlayerManager.getInstance(p).flags.getPoints())
                assertEquals(content.skill.slayer.Tasks.DESERT_STRYKEWYRMS, content.skill.slayer.SlayerManager.getInstance(p).flags.getTask())
                assertTrue((set["set"] as List<String>).contains("run energy 30"), "${set["set"]}") // it has refilled over the ticks the call waited
                val v = call("vars", "gapvars", "varps" to listOf(1050), "attributes" to listOf("gap:flag", "gap:none"))
                assertEquals(mapOf("1050" to 9), v["varps"])
                assertEquals(mapOf("gap:flag" to true, "gap:none" to null), v["attributes"])
                // a number as JSON gives it (a Long) is kept as the Int the content reads it as (Pet's petrate, once a crash every tick)
                assertEquals(0, p.getAttribute("petrate", 1))
            }
        } finally { ServerConfigParser.tomlData = conf }
    }

    /** slot_floor puts the next logins at high indices of the player list (a fixture: refused on any other world) and puts the floor back. */
    @Test fun slotFloorPutsTheNextLoginsAtHighIndices() {
        val conf = ServerConfigParser.tomlData
        assertThrows(ToolError::class.java) { call("slot_floor", "", "floor" to 3000) } // fixtures are off
        assertEquals(1, core.game.world.repository.Repository.players.floor)
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        try {
            assertEquals(3000, call("slot_floor", "", "floor" to 3000)["floor"])
            TestUtils.getMockPlayer("gapfloor").use { p ->
                assertEquals(3000, p.index)
                assertEquals(mapOf(p.username to 3000), call("slot_floor", "")["high"])
            }
            assertEquals(1, core.game.world.repository.Repository.players.floor)
        } finally { core.game.world.repository.Repository.players.floor = 1; ServerConfigParser.tomlData = conf }
    }

    /** world_dials lends another preset's dials (the tick kept, the engine's settings following) and puts the world's own back. */
    @Test fun worldDialsLendAPresetAndPutTheWorldsOwnBack() {
        val conf = ServerConfigParser.tomlData
        val (name, dials) = platform.scaling.Preset.name to platform.scaling.Preset.dials
        assertThrows(ToolError::class.java) { call("world_dials", "", "preset" to "express") } // fixtures are off
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        try {
            val lent = call("world_dials", "", "preset" to "authentic", "overrides" to mapOf("xp_multiplier" to 7))
            assertEquals("authentic", lent["preset"])
            assertEquals(7.0, core.ServerConstants.XP_MULTIPLIER)
            assertEquals(dials["tick_ms"], platform.scaling.Preset.dials["tick_ms"])
            assertThrows(ToolError::class.java) { call("world_dials", "", "preset" to "nonesuch") }
            call("world_dials", "")
            assertEquals(name to dials, platform.scaling.Preset.name to platform.scaling.Preset.dials)
            assertEquals((dials["xp_multiplier"] as Number).toDouble(), core.ServerConstants.XP_MULTIPLIER)
        } finally { platform.scaling.Preset.unlend(); ServerConfigParser.tomlData = conf }
    }

    /** guide_draft puts a guide in front of quest_helper for one player, a rewrite is read at once, and null removes it. */
    @Test fun aGuideDraftIsWrittenReadAtOnceListedAndRemoved() {
        val conf = ServerConfigParser.tomlData
        agent("gapdraft").use { _ ->
            assertThrows(ToolError::class.java) { call("guide_draft", "gapdraft", "quest" to "Ernest the Chicken", "guide" to mapOf("steps" to emptyList<Any>())) } // fixtures are off
            ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
            try {
                fun step() = (call("quest_helper", "gapdraft", "quest" to "Ernest the Chicken")["step"] as Map<*, *>?)?.get("id")
                val wrote = call("guide_draft", "gapdraft", "quest" to "Ernest the Chicken", "guide" to mapOf("steps" to listOf(mapOf("id" to "one", "text" to "A"))))
                assertEquals("ernest-the-chicken", wrote["draft"])
                assertEquals("one", step())
                // the same file rewritten within one mtime tick, as the guide's text
                call("guide_draft", "gapdraft", "quest" to "Ernest the Chicken", "guide" to """{"steps": [{"id": "two", "text": "B"}]}""")
                assertEquals("two", step())
                assertEquals(listOf("ernest-the-chicken"), call("guide_draft", "gapdraft")["drafts"])
                assertThrows(ToolError::class.java) { call("guide_draft", "gapdraft", "quest" to "Ernest the Chicken", "guide" to "{not json") }
                assertThrows(ToolError::class.java) { call("guide_draft", "gapdraft", "quest" to "Ernest the Chicken", "guide" to mapOf("name" to "no steps")) }
                assertEquals("two", step()) // a refused guide leaves the draft as it was
                val gone = call("guide_draft", "gapdraft", "quest" to "Ernest the Chicken", "guide" to null)
                assertEquals("ernest-the-chicken", gone["removed"])
                assertEquals(emptyList<String>(), gone["drafts"])
                assertFalse(step() == "two")
            } finally { ServerConfigParser.tomlData = conf; java.io.File(core.ServerConstants.DATA_PATH, "academy/quest-helper/drafts/gapdraft").deleteRecursively() }
        }
    }

    @Test fun fixturesGiveAPetWornItemsABankPinAndAHouse() {
        val conf = ServerConfigParser.tomlData
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        try {
            agent("gapstage").use { p ->
                val set = call("setup", "gapstage", "pet" to "Pet kitten", "worn" to listOf(mapOf("item" to "Rune full helm")), "bankPin" to "1234", "house" to listOf("parlour"))
                assertTrue(p.familiarManager.hasFamiliar(), "${set["set"]}")
                assertEquals(Items.RUNE_FULL_HELM_1163, p.equipment[0]?.id) // worn at Defence 1: straight into its slot
                assertTrue(p.bankPinManager.hasPin() && p.bankPinManager.pin == "1234" && !p.bankPinManager.isUnlocked)
                assertTrue(p.houseManager.hasHouse() && p.houseManager.hasRoomAt(0, 5, 3))
                // a staged quest shows its stage's varbits: Zanik waits in the cellar at Death to the Dorgeshuun's first stage
                call("setup", "gapstage", "quests" to mapOf("Death to the Dorgeshuun" to 1))
                assertEquals(1, core.api.getVarbit(p, content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.VB_IN_CELLAR))
                call("setup", "gapstage", "pet" to "none", "bankPin" to "none")
                assertFalse(p.familiarManager.hasFamiliar())
                assertFalse(p.bankPinManager.hasPin())
            }
        } finally { ServerConfigParser.tomlData = conf }
    }

    /** The buttons a client's scripts label are named from the engine's own tables; an inventory item's option is pressed as its click. */
    @Test fun scriptDrawnButtonsAreListedAndAnInventoryOptionIsPressed() {
        agent("gapknown").use { p ->
            val combat = screen("gapknown", "combat", "tab" to "combat")
            assertTrue(rows(combat, "buttons").any { it["label"] == "Auto retaliate" }, "${combat["buttons"]}")
            assertTrue(rows(combat, "buttons").any { it["component"] == 2 && it["label"].toString().contains("accurate") }, "${combat["buttons"]}")
            val stats = screen("gapknown", "stats", "tab" to "stats", "find" to "Mining")
            assertEquals(1, rows(stats, "buttons").size, "${stats["buttons"]}")
            val prayer = screen("gapknown", "prayer", "tab" to "prayer", "find" to "Thick skin")
            assertEquals(1, rows(prayer, "buttons").size, "${prayer["buttons"]}")
            p.inventory.add(Item(Items.BONES_526))
            val bury = p.inventory[0]!!.interaction.options.indexOfFirst { it != null && it.name.equals("Bury", true) }
            call("press_button", "gapknown", "interface" to 149, "component" to 0, "slot" to 0, "item" to Items.BONES_526, "option" to bury)
            TestUtils.advanceTicks(3, false)
            assertEquals(0, p.inventory.getAmount(Items.BONES_526), "the press buried the bones")
        }
    }

    /** A house's build menus read as their rows: the room menu's rooms with level and cost, the furniture menu's pieces with Build. */
    @Test fun aHousesBuildMenusListTheirRoomsAndPieces() {
        agent("gapbuild").use { p ->
            p.interfaceManager.open(Component(402))
            val rooms = rows(screen("gapbuild", "main", "id" to 402), "buttons")
            assertTrue(rooms.any { it["component"] == 160 && it["label"] == "parlour: level 1, 1000 coins" && it["options"] == listOf("Build") }, "$rooms")
            assertEquals(content.skill.construction.ConstructionInterface.MENU_ROOMS.size, rooms.size, "$rooms")
            p.interfaceManager.close()
            content.skill.construction.BuildingUtils.openBuildInterface(p, content.skill.construction.BuildHotspot.SMALL_PLANT_2)
            val grid = (screen("gapbuild", "main", "id" to 396)["items"] as List<Map<String, Any?>>).single()
            assertEquals(listOf("Build"), grid["options"], "$grid")
            assertEquals("Dock leaf", rows(grid, "items").first()["name"], "$grid")
        }
    }

    /** A player's slash commands run as the client sends them; /copilot stays the person's, and an unknown one is refused. */
    @Test fun aSlashCommandRunsAsTypedAndCopilotStaysThePersons() {
        platform.live.HiscoresPrivacyCommands().defineCommands()
        agent("gapslash").use { p ->
            call("command", "gapslash", "line" to "/bankprivacy")
            assertTrue(platform.live.Profiles.bankPrivate(p), "the command ran")
            assertThrows(ToolError::class.java) { call("command", "gapslash", "line" to "/copilot stop") }
            assertThrows(ToolError::class.java) { call("command", "gapslash", "line" to "/teleport") }
            // a match with a champion far off or not there says why, not nothing
            content.system.groupfinder.GroupFinderCommands().defineCommands()
            TestUtils.getMockPlayer("gapzora").use { far ->
                far.setAttribute(platform.rl.Env.CHAMPION, "duel_pure"); far.location = core.game.world.map.Location(3360, 3270, 0)
                p.location = core.game.world.map.Location(3269, 3164, 0)
                val said = call("command", "gapslash", "line" to "/groupfinder match gapzora").toString()
                assertTrue(said.contains("find a match standing near it"), said)
            }
            assertTrue(call("command", "gapslash", "line" to "/groupfinder match nobodyhere").toString().contains("not one of the arena's champions"))
        }
    }

    /** ge_modify changes a live offer as the screen's Modify offer does: the extra coins come from the pack. */
    @Test fun aLiveOfferIsModified() {
        agent("gapgemod").use { p ->
            p.inventory.clear()
            p.inventory.add(Item(Items.COINS_995, 5000))
            p.location = core.game.world.map.Location(3164, 3485, 0)
            p.setAttribute("ge-records", core.game.ge.GrandExchangeRecords(p))
            core.game.ge.GrandExchangeOffer().also { // a buy for 10 at 1 each, as the exchange's thread records a placed one
                it.player = p; it.playerUID = p.details.uid; it.index = 0; it.itemID = Items.LOBSTER_379; it.amount = 10
                it.offeredValue = 1; it.sell = false; it.offerState = core.game.ge.OfferState.REGISTERED; it.timeStamp = platform.clock.GameClock.millis()
                it.writeNew()
            }
            val slot = (call("ge_modify", "gapgemod", "slot" to 0, "quantity" to 20, "price" to 2)["slots"] as List<Map<String, Any?>>).first()
            assertEquals(listOf(20, 2), listOf(slot["quantity"], slot["price"]), "$slot")
            assertEquals(5000 - 30, p.inventory.getAmount(Items.COINS_995), "the 30 more the offer holds")
        }
    }

    /** The Group Finder's leader invites a player beside them and sets the loot rule; a duel match search starts and leaves. */
    @Test fun aGroupLeaderInvitesSetsTheLootAndADuelSearchIsLeft() {
        val was = GroupFinder.agents to GroupFinder.idleBots
        GroupFinder.agents = { emptyList() }; GroupFinder.idleBots = { emptyList() }
        agent("gapgflead").use { lead -> TestUtils.getMockPlayer("gapgfguest", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { guest ->
            try {
                for (p in listOf(lead, guest)) { p.location = core.game.world.map.Location.create(3222, 3218, 0); p.skills.setStaticLevel(Skills.STRENGTH, 99) }
                call("group", "gapgflead", "action" to "join", "activity" to "General Graardor")
                val g = GroupFinder.groupOf(lead)!!
                call("group", "gapgflead", "action" to "invite", "name" to "gapgfguest")
                assertTrue(guest.name in g.asked || g.invited.containsKey(guest.name), "invited")
                call("group", "gapgflead", "action" to "loot", "rule" to "lootshare")
                assertEquals(GroupFinder.LOOT_SHARE, g.loot)
                call("group", "gapgflead", "action" to "leave")
                assertThrows(ToolError::class.java) { call("group", "gapgflead", "action" to "match", "kit" to "wizard") }
            } finally { GroupFinder.clear(); content.system.groupfinder.Match.clear(); GroupFinder.agents = was.first; GroupFinder.idleBots = was.second }
        } }
    }

    /** The group tool's join by activity sets who may fill a new group's places, as the window's ticks do; unset, the
     *  player's own ticks (at first People, Residents, RL agents and Scripted bots). */
    @Test fun aGroupMadeByTheToolTakesTheFillTicks() {
        val was = GroupFinder.agents to GroupFinder.idleBots
        GroupFinder.agents = { emptyList() }; GroupFinder.idleBots = { emptyList() }
        content.system.groupfinder.RlMembers.targetsOverride = mapOf("corp" to content.system.groupfinder.RlMembers.Target("corp", "walk-2/u01912", "not checked"))
        agent("gapgffill").use { lead ->
            try {
                val made = call("group", "gapgffill", "action" to "join", "activity" to "Corporeal Beast", "size" to 5, "fill" to "RL agents")["group"] as Map<*, *>
                assertEquals(listOf("People", "RL agents"), made["fill"], "$made")
                val g = GroupFinder.groupOf(lead)!!
                assertEquals(5, g.size)
                assertTrue(g.has(GroupFinder.Kind.RL) && !g.has(GroupFinder.Kind.RESIDENT) && !g.has(GroupFinder.Kind.COPILOT))
                call("group", "gapgffill", "action" to "leave")
                // the ticks are kept as the window keeps them; a word that names no kind is refused
                assertEquals(listOf("People", "RL agents"), (call("group", "gapgffill", "action" to "join", "activity" to "Corporeal Beast")["group"] as Map<*, *>)["fill"])
                call("group", "gapgffill", "action" to "leave")
                assertThrows(ToolError::class.java) { call("group", "gapgffill", "action" to "join", "activity" to "Corporeal Beast", "fill" to "wizards") }
            } finally { GroupFinder.clear(); content.system.groupfinder.RlMembers.clear(); GroupFinder.agents = was.first; GroupFinder.idleBots = was.second }
        }
    }

    /** collection_log reads the log as its window does: the total, each category's count, and a category's items. */
    @Test fun theCollectionLogIsRead() {
        agent("gapclog").use { p ->
            val c = content.system.CollectionLog.CATEGORIES.first()
            content.system.CollectionLog.obtain(p, c.items.first())
            val all = call("collection_log", "gapclog")
            assertEquals(1, all["filled"])
            assertEquals(1, (all["categories"] as List<Map<String, Any?>>).first { it["name"] == c.name }["have"])
            val one = call("collection_log", "gapclog", "category" to c.name)["items"] as List<Map<String, Any?>>
            assertEquals(1, one.first()["count"])
        }
    }

    /** hiscores reads the website's table: a name finds its rank. */
    @Test fun theHiscoresFindACharacter() {
        val dir = kotlin.io.path.createTempDirectory("gap-hiscores").toFile().also { it.deleteOnExit() }
        val n = core.game.node.entity.skill.Skills.SKILL_NAME.size
        fun char(name: String, level: Int) = platform.live.Academy.Char(name, true, IntArray(n) { level }, DoubleArray(n) { level * 1e3 }, emptyList(), emptyList(), emptyList(), 0, 0, 0, 0, 0)
        platform.live.Hiscores.refresh(java.io.File(dir, "none"), java.io.File(dir, "hiscores.tsv")) { listOf(char("gaphigh", 50), char("gaplow", 10)) }
        val hiscores = Tools.all.first { it.name == "hiscores" }
        fun rank(name: String) = ((hiscores.run(mapOf("name" to name)) as Map<String, Any?>)["found"] as Map<String, Any?>)["rank"] as Int
        assertTrue(rank("gaplow") > rank("gaphigh"))
        assertThrows(ToolError::class.java) { hiscores.run(mapOf("skill" to "Juggling")) }
    }

    /** The Questing Reward Shop is read and bought from with its window open; Diango hands back what was earned. */
    @Test fun theQuestingShopSellsAndDiangoHandsBack() {
        val db = java.io.File.createTempFile("gap-questing", ".db").also { it.deleteOnExit() }
        val sql = { java.sql.DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        content.minigame.questing.QuestingStore.connect = sql
        try {
            agent("gapqshop").use { p ->
                assertThrows(ToolError::class.java) { call("questing_shop", "gapqshop") }
                content.minigame.questing.QuestingStore.balance("gapqshop")
                sql().use { it.createStatement().executeUpdate("INSERT INTO ${content.minigame.questing.QuestingStore.POINTS} (account, earned, spent) VALUES ('gapqshop', 100000, 0)") }
                content.minigame.questing.QuestingWindow.open(p, content.minigame.questing.QuestingWindow.SHOP_PAGE)
                val e = content.minigame.questing.QuestingShop.HOLIDAY_ENTRIES.first { !core.cache.def.impl.ItemDefinition.forId(it.items[0]).isTradeable }
                // observe names the window and its rows, as any that sells for points; its buttons buy
                fun window() = (call("observe", "gapqshop")["open"] as Map<String, Any?>)["window"] as Map<String, Any?>?
                assertEquals("100,000 Questing Points", window()!!["have"])
                val watch = rows(window()!!, "rewards").single { it["name"] == "Giant stopwatch" }
                assertTrue(watch["price"].toString().startsWith("1,200 Questing Points"), "$watch")
                assertTrue(rows(window()!!, "rewards").single { it["name"] == "Bronze speedrun trophy" }["price"].toString().startsWith("free"))
                assertTrue(rows(screen("gapqshop", "main"), "buttons").single { it["component"] == watch["button"] }["label"].toString().startsWith("Giant stopwatch: 1,200"))
                content.minigame.questing.QuestingWindow.click(p, 196, watch["button"] as Int) // option 1
                assertEquals(true, rows(window()!!, "rewards").single { it["name"] == "Giant stopwatch" }["owned"])
                assertEquals("98,800 Questing Points", window()!!["have"])
                content.minigame.questing.QuestingWindow.click(p, 155, content.minigame.questing.QuestingWindow.TAB + 1)
                assertTrue(rows(window()!!, "rewards").any { it["name"] == "Jangles the Monkey Backpack" }, "the Holiday tab's")
                content.minigame.questing.QuestingWindow.open(p, content.minigame.questing.QuestingWindow.SELECT)
                assertNull(window(), "its other pages sell nothing")
                content.minigame.questing.QuestingWindow.open(p, content.minigame.questing.QuestingWindow.SHOP_PAGE)
                sql().use { it.createStatement().executeUpdate("UPDATE ${content.minigame.questing.QuestingStore.POINTS} SET spent = 0") }
                assertEquals(100000, call("questing_shop", "gapqshop")["balance"])
                val after = call("questing_shop", "gapqshop", "buy" to e.id)
                assertEquals(100000 - e.price, after["balance"])
                assertEquals("Owned", (after["rewards"] as List<Map<String, Any?>>).first { it["id"] == e.id }["status"])
                p.inventory.clear()
                content.item.DiangoReclaimInterface.open(p)
                assertTrue((call("reclaim", "gapqshop")["items"] as List<Map<String, Any?>>).any { it["item"] == e.name && it["take"] == true })
                call("reclaim", "gapqshop", "item" to e.name)
                assertEquals(1, p.inventory.getAmount(e.items[0]))
            }
        } finally { content.minigame.questing.QuestingStore.connect = null }
    }

    /** A boss door asks a player's own AI, as it would ask them (it may pay for an instance); a resident goes straight in. */
    @Test fun aBossDoorAsksAPlayersOwnAi() {
        agent("gapdoor").use { p ->
            assertTrue(content.boss.instances.BossInstances.automatic(p))
            platform.agent.PlayerMcp.clientless.add("gapdoor")
            try { assertFalse(content.boss.instances.BossInstances.automatic(p)) } finally { platform.agent.PlayerMcp.clientless.remove("gapdoor") }
        }
    }

    /** A fight session at an ordinary NPC attacks the next one in range when the last dies, until its kill count. The
     *  engine's death path needs stores the test world lacks, so a cow the player attacks dies here as finalizeDeath
     *  would tell the killer (NPCKillEvent) and leaves the world. */
    @Test fun aFightSessionAtCowsTakesTheNextOneUntilItsKills() {
        // the attack option as the engine's own NPC handler starts it (the test world loads none: "Nothing interesting happens")
        object : InteractionListener {
            override fun defineListeners() { on(org.rs09.consts.NPCs.COW_81, core.game.interaction.IntType.NPC, "attack") { pl, n -> pl.properties.combatPulse.attack(n); true } }
        }.defineListeners()
        agent("gapcows").use { p ->
            val cows = (1..3).map { NPC.create(org.rs09.consts.NPCs.COW_81, p.location.transform(it, 0, 0)).also { c -> c.init() } }
            val s = platform.agent.Fights.start("gapcows", "Cow", platform.agent.Fights.Until(2, null, null, false))
            val dead = HashSet<NPC>()
            val hurt = HashSet<NPC>()
            val end = System.currentTimeMillis() + 60_000
            while (s.ended == null && System.currentTimeMillis() < end) {
                Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5)
                val victim = (p.properties.combatPulse.getVictim() as? NPC) ?: cows.firstOrNull { it.getAttribute<Any?>("combat-attacker", null) === p }
                if (victim != null && victim in cows && victim !in dead) {
                    // a hit on it first (its hitpoints read a tick later), then its death in another form, as the Loar
                    // Shade dies a Loar Shadow: the kill still counts
                    if (hurt.add(victim)) { victim.skills.lifepoints -= 2; continue }
                    dead.add(victim)
                    p.properties.combatPulse.stop(); victim.transform(org.rs09.consts.NPCs.CHICKEN_41); victim.clear(); p.dispatch(core.game.event.NPCKillEvent(victim))
                }
            }
            assertEquals("2 kills", s.ended, "${s.view()} at ${p.location}, cows ${cows.map { it.location }}, events ${Agents.get("gapcows")!!.log.since(0).takeLast(12).map { it.kind + " " + it.data }}")
            assertEquals(2, s.kills)
            assertTrue(s.dealt > 0, "the damage dealt is counted: ${s.view()}")
            assertEquals(2, dead.size, "a second cow was engaged after the first")
            while (!s.done.isDone && System.currentTimeMillis() < end + 5000) { Agents.tick(); Thread.sleep(5) } // its record is written on the game thread
            assertEquals(1L, platform.agent.Fights.record(p)["Cow"]?.get("sessions"))
        }
    }

    /** Where the game allows one fight at a time, a session passes the nearest one that is another's for a free one
     *  behind it, and with none free it waits: fifteen refused clicks on the nearest ended it. */
    @Test fun aFightSessionLeavesAnothersFightAlone() {
        object : InteractionListener {
            override fun defineListeners() { on(org.rs09.consts.NPCs.COW_81, core.game.interaction.IntType.NPC, "attack") { pl, n -> pl.properties.combatPulse.attack(n); true } }
        }.defineListeners()
        agent("gapbusy").use { p -> TestUtils.getMockPlayer("gapbusy2").use { rival ->
            core.game.world.map.RegionManager.getLocalNPCs(p.location, 15).filter { it.id == org.rs09.consts.NPCs.COW_81 }.forEach { it.clear() } // another test's
            val (near, far) = (1..2).map { NPC.create(org.rs09.consts.NPCs.COW_81, p.location.transform(it, 0, 0)).also { c -> c.init(); c.isWalks = false; c.isRespawn = false } }
            fun busy(n: NPC) { n.setAttribute("combat-attacker", rival); n.setAttribute("combat-time", platform.clock.GameClock.millis() + 600_000) }
            busy(near)
            val s = platform.agent.Fights.start("gapbusy", "Cow", platform.agent.Fights.Until(1, null, null, false))
            fun run(ticks: Int) = repeat(ticks) { if (s.ended == null) { Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5) } }
            run(10)
            assertSame(far, p.properties.combatPulse.getVictim() ?: far.takeIf { it.getAttribute<Any?>("combat-attacker", null) === p }, "the free cow, not the nearest")
            busy(far); p.properties.combatPulse.stop()
            run(60) // more than fifteen refusals' worth
            assertNull(s.ended, "it waits for one to come free: ${s.ended}")
            platform.agent.Fights.stop("gapbusy"); run(5)
        } }
    }

    /** A rare drop is picked up before the fight goes on, as a player would: on a full pack a worthless thing is dropped for
     *  it, else a piece of food eaten, and nothing dearer is touched. */
    @Test fun aFightSessionMakesRoomForARareDropAndPicksItUp() {
        content.item.ConsumableListener().defineListeners()
        core.game.global.action.DropListener().defineListeners()
        content.item.PickupPlugin().newInstance(null)
        val was = platform.agent.Fights.service
        platform.agent.Fights.service = { _, _ -> java.util.concurrent.CompletableFuture() } // a trip under way
        try {
            agent("gaprare").use { p ->
                val s = platform.agent.Fights.start("gaprare", "King Black Dragon", platform.agent.Fights.Until(null, null, null, false))
                fun visage(): Int {
                    val had = p.inventory.getAmount(11286)
                    val at = p.location.transform(2, 0, 0)
                    val kbd = NPC(50, at)
                    kbd.definition.dropTables.createDrop(Item(11286), p, kbd, at)
                    assertTrue(platform.agent.Fights.fetching("gaprare"), "the policy's clicks wait")
                    var n = 0
                    while (platform.agent.Fights.fetching("gaprare") && n++ < 100) { Agents.tick(); TestUtils.advanceTicks(1, false) }
                    return p.inventory.getAmount(11286) - had
                }
                p.inventory.clear()
                p.inventory.add(Item(Items.VIAL_229)); p.inventory.add(Item(Items.VARROCK_TELEPORT_8007, 3)); p.inventory.add(Item(Items.DEATH_RUNE_560, 2))
                repeat(3) { p.inventory.add(Item(Items.SHARK_385)) }
                while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.RUNE_PLATEBODY_1127))
                assertEquals(1, visage(), "picked up: ${p.inventory}")
                assertEquals(0, p.inventory.getAmount(Items.VIAL_229), "the empty vial made room")
                assertEquals(3, p.inventory.getAmount(Items.SHARK_385))
                assertEquals(1, visage(), "a second one")
                assertEquals(2, p.inventory.getAmount(Items.SHARK_385), "a shark eaten for it")
                assertEquals(3, p.inventory.getAmount(Items.VARROCK_TELEPORT_8007)); assertEquals(2, p.inventory.getAmount(Items.DEATH_RUNE_560))
                assertEquals(22, p.inventory.getAmount(Items.RUNE_PLATEBODY_1127))
                assertTrue(s.ended == null && !s.stop, "the fight goes on: ${s.ended}")
            }
        } finally { platform.agent.Fights.stop("gaprare"); platform.agent.Fights.service = was; platform.agent.Fights.sessions.remove("gaprare"); platform.agent.Fights.halted.clear() }
    }

    /** A session that ends with a drop of worth on the floor says what lies where: after a death nobody stands beside it. */
    @Test fun aFightSessionsEndSaysWhatIsLeftOnTheFloor() {
        val was = platform.agent.Fights.service
        val trip = java.util.concurrent.CompletableFuture<Map<String, Any?>>()
        platform.agent.Fights.service = { _, _ -> trip }
        try {
            agent("gapleft").use { p ->
                val s = platform.agent.Fights.start("gapleft", "King Black Dragon", platform.agent.Fights.Until(null, null, null, false))
                val at = p.location
                core.game.node.item.GroundItemManager.create(Item(Items.RUNE_PLATEBODY_1127), at, p)
                core.game.node.item.GroundItemManager.create(Item(Items.BONES_526), at, p)
                p.location = at.transform(0, 60, 0)
                trip.complete(mapOf("result" to "died"))
                assertTrue(s.ended!!.startsWith("you died; your Rune platebody x1 lies at ${at.x}, ${at.y} for about"), s.ended)
                assertFalse("Bones" in s.ended!!)
            }
        } finally { platform.agent.Fights.service = was; platform.agent.Fights.sessions.remove("gapleft") }
    }

    /** Where one fight at a time is allowed, the cow already on the character is fought, not the nearer one the game
     *  refuses; one that is no target is fought off and counts as no kill. */
    @Test fun aFightSessionFightsWhatIsAlreadyOnIt() {
        object : InteractionListener {
            override fun defineListeners() { on(intArrayOf(org.rs09.consts.NPCs.COW_81, org.rs09.consts.NPCs.CHICKEN_41), core.game.interaction.IntType.NPC, "attack") { pl, n ->
                if (core.game.world.map.zone.MapZone.checkMulti(pl, n as NPC, true)) pl.properties.combatPulse.attack(n); true } }
        }.defineListeners()
        agent("gapsingle").use { p ->
            fun npc(id: Int, east: Int) = NPC.create(id, p.location.transform(east, 0, 0)).also { it.init() }
            val near = npc(org.rs09.consts.NPCs.COW_81, 1); val chicken = npc(org.rs09.consts.NPCs.CHICKEN_41, 2); val far = npc(org.rs09.consts.NPCs.COW_81, 3)
            val on = ArrayDeque(listOf(chicken, far)); val dead = ArrayList<NPC>()
            val s = platform.agent.Fights.start("gapsingle", "Cow", platform.agent.Fights.Until(1, null, null, false))
            val end = System.currentTimeMillis() + 60_000
            while (s.ended == null && System.currentTimeMillis() < end) {
                on.firstOrNull()?.let { m -> // it keeps hitting the character
                    m.properties.combatPulse.setVictim(p); p.setAttribute("combat-attacker", m); p.setAttribute("combat-time", platform.clock.GameClock.millis() + 10_000) }
                Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5)
                val victim = p.properties.combatPulse.getVictim() as? NPC ?: continue
                if (victim in dead) continue
                dead += victim; on.remove(victim)
                p.properties.combatPulse.stop(); victim.clear(); p.dispatch(core.game.event.NPCKillEvent(victim))
            }
            assertEquals(listOf(chicken, far), dead, "${s.view()}")
            assertEquals("1 kills", s.ended); assertEquals(1, s.kills, "the chicken is no cow")
            assertTrue(near.isActive)
        }
    }

    /** A bite that hurts (a bad kebab) or is outweighed by the next hit is still a bite: the session ate one kebab, then
     *  ended "low on hitpoints with no food" with more in the pack, and died. */
    @Test fun aFightSessionEatsEveryFoodThatAHurtingBiteUsesUp() {
        object : InteractionListener {
            override fun defineListeners() { on(Items.KEBAB_1971, core.game.interaction.IntType.ITEM, "eat") { pl, n -> pl.inventory.remove(n as Item); pl.skills.lifepoints -= 1; true } }
        }.defineListeners()
        agent("gapkebab").use { p ->
            p.setAttribute("tutorial:complete", true)
            p.skills.setStaticLevel(Skills.HITPOINTS, 40); p.skills.lifepoints = 10
            p.inventory.add(Item(Items.KEBAB_1971, 3))
            val s = platform.agent.Fights.start("gapkebab", "Nothing here", platform.agent.Fights.Until(null, null, null, false))
            val end = System.currentTimeMillis() + 30_000
            while (s.ended == null && System.currentTimeMillis() < end) { Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5) }
            assertEquals("low on hitpoints with no food", s.ended, "${s.view()}")
            assertEquals(0, p.inventory.getAmount(Items.KEBAB_1971), "every kebab eaten")
            assertEquals(3, s.food)
            assertEquals(3, s.taken, "the hurt counted as damage taken")
        }
    }

    /** A fight session ends when a cutscene locks the player (the last sniper of Another Slice of H.A.M. dying), and
     *  leaves the scene's dialogue open: its next Attack click closed it, and the scene waited on it for ever. */
    @Test fun aFightSessionEndsWhenACutsceneStarts() {
        agent("gapscene").use { p ->
            NPC.create(org.rs09.consts.NPCs.COW_81, p.location.transform(2, 0, 0)).init()
            val s = platform.agent.Fights.start("gapscene", "Cow", platform.agent.Fights.Until(5, null, null, false))
            p.setAttribute("cutscene", "a scene")
            p.lock()
            core.api.sendDialogue(p, "The scene's line.")
            val end = System.currentTimeMillis() + 30_000
            while (s.ended == null && System.currentTimeMillis() < end) { Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5) }
            assertEquals("a cutscene is playing", s.ended)
            assertNotNull(Tools.dialogueBox(p), "the scene's dialogue stays open")
        }
    }

    /** The Mage Training Arena's rooms, and the Telekinetic Theatre's instance, were named by the Duel Arena and Isafdar. */
    @Test fun theArenasRoomsAreNamedTheArena() {
        assertEquals("Mage Training Arena", Knowledge.place(3360, 9640)["name"]) // the Enchantment Chamber
        val theatre = core.game.world.map.build.DynamicRegion.create(13463)
        val inside = core.game.world.map.Location(theatre.borders.southWestX + 20, theatre.borders.southWestY + 20, 0)
        assertEquals("Mage Training Arena", Knowledge.place(inside)["name"])
    }

    /** The hive, the King's lair and the Six's arena, all 2013's squares, were named Isafdar. */
    @Test fun twoThousandThirteensRoomsAreNamedForThemselves() {
        assertEquals("Exiled Kalphite Hive", Knowledge.place(1936, 2233)["name"])
        val lair = core.game.world.map.build.DynamicRegion.create(7715)
        assertEquals("Exiled Kalphite Hive", Knowledge.place(core.game.world.map.Location(lair.borders.southWestX + 30, lair.borders.southWestY + 19, 0))["name"])
        val arena = core.game.world.map.build.DynamicRegion.create(7716)
        assertEquals("Rise of the Six", Knowledge.place(core.game.world.map.Location(arena.borders.southWestX + 33, arena.borders.southWestY + 30, 0))["name"])
    }

    /** The Enchantment Chamber's piles: a second Take-from, from across the room, did nothing. */
    @Test fun theEnchantmentChambersPileGivesAShapeEachTake() {
        content.minigame.mta.MageTrainingArenaPlugin().newInstance(null)
        val pile = (3335..3389).flatMap { x -> (9612..9663).mapNotNull { y -> core.game.world.map.RegionManager.getObject(core.game.world.map.Location(x, y, 0)) } }
            .first { it.id == 10799 }
        agent("gappile").use { p ->
            p.location = core.game.world.map.Location(3363, 9638, 0); TestUtils.advanceTicks(2, false)
            val first = call("interact", "gappile", "target" to pile.name, "option" to "Take-from", "x" to pile.location.x, "y" to pile.location.y, "maxTicks" to 30)
            assertEquals(1, p.inventory.getAmount(6899), "$first")
            p.location = core.game.world.map.Location(3363, 9638, 0); TestUtils.advanceTicks(1, false)
            val again = call("interact", "gappile", "target" to pile.name, "option" to "Take-from", "x" to pile.location.x, "y" to pile.location.y, "maxTicks" to 30)
            assertEquals(2, p.inventory.getAmount(6899), "$again")
        }
    }

    /** places lists a bank only where the bank opens: Draynor's east wall has a booth with no option. */
    @Test fun aBankIsWhereTheBankOpens() {
        assertTrue(Knowledge.bankOpensAt(3091, 3243, 0))
        assertFalse(Knowledge.bankOpensAt(3096, 3242, 0))
    }

    private fun fixtures(run: () -> Unit) {
        val conf = ServerConfigParser.tomlData
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\nfixtures = true")
        try { run() } finally { ServerConfigParser.tomlData = conf }
    }

    /** setup gives the Skilling master's points, a task and unlocks; observe tells them: the task's done and left, both masters' points, what is owned. */
    @Test fun setupGivesSkillingAndObserveTellsIt() = fixtures {
        agent("gapskilling").use { p ->
            assertNull(call("observe", "gapskilling").let { it["skilling"] ?: it["points"] ?: it["unlocks"] })
            call("setup", "gapskilling", "skillingPoints" to 1600, "slayerPoints" to 150, "skillingTask" to "21 golden warblers", "unlocks" to listOf("Rich pickings", "Large herb sack"))
            content.skill.SkillingTasks.of(p).amount -= 4
            val o = call("observe", "gapskilling")
            assertEquals(mapOf("task" to "Catch 21 golden warblers", "left" to 17, "done" to 4), o["skilling"])
            assertEquals(mapOf("slayer" to 150, "skilling" to 1600), o["points"])
            assertEquals(listOf("Rich pickings", "Large herb sack"), o["unlocks"])
            val e = assertThrows(ToolError::class.java) { call("setup", "gapskilling", "unlocks" to listOf("gold acumulator")) }
            assertTrue(e.message!!.contains("nearest: Gold accumulator"), e.message)
        }
    }

    /** The masters' window is named with its rows, prices and what is owned, by observe and interface; rewards buys and cancels by name through it. */
    @Test fun aRewardsWindowIsReadAndBoughtFromByName() = fixtures {
        content.skill.slayer.SlayerRewardsInterfaceListener().defineInterfaceListeners()
        content.skill.SkillingMaster.Listener().defineListeners()
        agent("gaprewards").use { p ->
            call("setup", "gaprewards", "skillingPoints" to 200, "skillingTask" to "21 golden warblers", "unlocks" to listOf("Green thumb"))
            val far = assertThrows(ToolError::class.java) { call("rewards", "gaprewards", "of" to "skilling", "buy" to "Gold accumulator") }
            assertTrue(far.message!!.contains("no Skilling master within 15 tiles"), far.message)
            val listed = call("rewards", "gaprewards", "of" to "skilling")
            assertEquals("200 skilling points", listed["have"])
            assertEquals("150 points", rows(listed, "rewards").single { it["name"] == "Gold accumulator" }["price"])
            assertTrue(rows(listed, "rewards").any { it["name"] == "I'd like more Mining" }, "the Extend tab's too")

            content.skill.slayer.SlayerRewardsInterface.openSkilling(p)
            val w = (call("observe", "gaprewards")["open"] as Map<String, Any?>)["window"] as Map<String, Any?>
            assertEquals(listOf("Skilling master's rewards", "200 skilling points"), listOf(w["name"], w["have"]))
            val gold = rows(w, "rewards").single { it["name"] == "Gold accumulator" }
            assertEquals(true, rows(w, "rewards").single { it["name"] == "Green thumb" }["owned"])
            val main = screen("gaprewards", "main")
            assertEquals("Skilling master's rewards", (main["window"] as Map<String, Any?>)["name"])
            assertTrue(rows(main, "buttons").single { it["component"] == gold["button"] }["label"].toString().startsWith("Gold accumulator: 150 points"), "$main")
            assertFalse(rows(main, "text").any { "|" in it["text"].toString() }, "no text packed for the client's drawing")
            val make = assertThrows(ToolError::class.java) { call("make", "gaprewards") }
            assertTrue(make.message!!.contains("Skilling master's rewards"), make.message)

            assertEquals("50 skilling points", call("rewards", "gaprewards", "of" to "skilling", "buy" to "gold accumulator")["have"])
            assertTrue(content.skill.slayer.Capability.GOLD_ACCUMULATOR.has(p))
            assertNull(p.interfaceManager.opened, "closed behind it")

            // by the master himself, standing near
            val master = NPC.create(content.skill.SkillingMaster.ID, p.location.transform(1, 0, 0)).also { it.init() }
            try {
                val dear = assertThrows(ToolError::class.java) { call("rewards", "gaprewards", "of" to "skilling", "buy" to "Rich pickings") }
                assertTrue(dear.message!!.contains("You need 150 skilling points"), dear.message)
                assertEquals("20 skilling points", call("rewards", "gaprewards", "of" to "skilling", "cancel_task" to true)["have"], "a cancel costs ${content.skill.slayer.SlayerRewardsInterface.CANCEL_PRICE}")
                assertNull(content.skill.SkillingTasks.of(p).active)
                val wrong = assertThrows(ToolError::class.java) { call("rewards", "gaprewards", "of" to "skilling", "buy" to "rich picking") }
                assertTrue(wrong.message!!.contains("yours already") || wrong.message!!.contains("nearest: Rich pickings"), wrong.message)
            } finally { master.clear() }
        }
    }

    /** Every window that sells for points, tokens or tickets is named, with what there is to spend and its rows. */
    @Test fun everyRewardsWindowNamesWhatItSells() {
        agent("gapwindows").use { p ->
            val sold = mapOf(164 to "Rune pouch", 267 to "Void Knight Mace", 491 to "Fighter torso", 197 to "Infinity hat", 809 to "Creeping hand", 732 to "Irit gloves",
                811 to "Volatile clay tool", 1120 to "Scroll of life", 779 to "Air talisman", 686 to "Tomato seed")
            for ((id, name) in sold) {
                val w = platform.agent.RewardWindows.view(p, id)!!
                assertTrue(w["name"].toString().isNotEmpty() && w["have"].toString().first().isDigit(), "$id: $w")
                assertTrue(rows(w, "rewards").any { it["name"].toString().equals(name, true) && it["price"].toString().any(Char::isDigit) }, "$id sells no $name: ${rows(w, "rewards").map { it["name"] }}")
            }
            assertEquals("0 tickets", platform.agent.RewardWindows.view(p, 6)!!["have"])
            assertNull(platform.agent.RewardWindows.view(p, 300))
        }
    }

    /** fight's loot: named drops are picked up between kills while the pack has room; without it a common drop lies where it fell, as with a full pack. */
    @Test fun aFightSessionPicksUpTheDropsItIsToldTo() {
        content.item.PickupPlugin().newInstance(null)
        agent("gaploot").use { p ->
            var row = 0
            fun coins(loot: List<String>): Int {
                val s = platform.agent.Fights.start("gaploot", "Nothing here", platform.agent.Fights.Until(null, null, null, false), loot)
                val had = p.inventory.getAmount(Items.COINS_995)
                val at = p.location.transform(2, row++, 0) // a pile of its own
                val cow = NPC(org.rs09.consts.NPCs.COW_81, at)
                cow.definition.dropTables.createDrop(Item(Items.COINS_995, 7), p, cow, at)
                cow.definition.dropTables.createDrop(Item(Items.COWHIDE_1739), p, cow, at)
                repeat(12) { Agents.tick(); TestUtils.advanceTicks(1, false) }
                platform.agent.Fights.stop("gaploot"); assertTrue(s.ended == null || s.ended != "error", "${s.ended}")
                repeat(5) { Agents.tick(); TestUtils.advanceTicks(1, false) }
                return p.inventory.getAmount(Items.COINS_995) - had
            }
            p.inventory.clear()
            assertEquals(0, coins(emptyList()), "off, as ever")
            assertEquals(7, coins(listOf("coins")))
            assertEquals(0, p.inventory.getAmount(Items.COWHIDE_1739), "only what was named")
            // a drop of several that don't stack falls as one each: every one is picked up
            val s = platform.agent.Fights.start("gaploot", "Nothing here", platform.agent.Fights.Until(null, null, null, false), listOf("Steel bar"))
            val dragon = NPC(org.rs09.consts.NPCs.STEEL_DRAGON_1592, p.location.transform(2, row++, 0))
            dragon.definition.dropTables.createDrop(Item(Items.STEEL_BAR_2353, 5), p, dragon, dragon.location)
            repeat(30) { Agents.tick(); TestUtils.advanceTicks(1, false) }
            assertEquals(5, p.inventory.getAmount(Items.STEEL_BAR_2353), "${s.ended}")
            platform.agent.Fights.stop("gaploot"); repeat(5) { Agents.tick(); TestUtils.advanceTicks(1, false) }
            p.inventory.clear(); while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.SHARK_385))
            assertEquals(0, coins(listOf("coins")))
            assertEquals(28, p.inventory.getAmount(Items.SHARK_385), "nothing given up for a common drop")
        }
        platform.agent.Fights.sessions.remove("gaploot")
    }

    /** A name nothing has is answered with the nearest that exist. */
    @Test fun aWrongNameIsAnsweredWithTheNearest() {
        fun nearest(asked: String, tool: String, vararg args: Pair<String, Any?>) = assertThrows(ToolError::class.java) { call(tool, "gapnames", *args) }.message!!.also { assertTrue(asked in it, it) }
        agent("gapnames").use { p ->
            p.inventory.clear(); p.inventory.add(Item(Items.ADAMANTITE_BAR_2361))
            nearest("nearest: Adamantite bar", "ge_book", "item" to "Adamant bar")
            nearest("Adamantite bar", "price", "item" to "Adamant bar")
            nearest("nearest: Cowhide", "ge_book", "item" to "Cow hide")
            nearest("nearest: Adamantite bar", "use_item", "item" to "Adamant bar", "target" to "Anvil")
            nearest("Cook's Assistant", "quest_helper", "quest" to "Cooks Asistant")
            // find: beside what shares a word of it, or alone
            val pages = platform.agent.Knowledge::class.java.getDeclaredField("pages").also { it.isAccessible = true }
            val was = pages.get(platform.agent.Knowledge)
            pages.set(platform.agent.Knowledge, listOf("Skilling master", "Master Crafter").map { platform.agent.Knowledge.Page(org.json.simple.JSONValue.parse(
                """{"slug": "npc/$it", "kind": "npc", "title": "$it", "facts": {}, "where": [{"x": ${p.location.x}, "y": ${p.location.y}, "z": 0}]}""") as org.json.simple.JSONObject).also { page -> page.fields = listOf(platform.agent.Knowledge.tokens(it) to 4) } })
            try {
                nearest("nearest: Skilling master", "find", "name" to "Skiling mastr")
                assertTrue(call("find", "gapnames", "name" to "Skiling master")["note"].toString().endsWith("nearest: Skilling master"))
                assertNull(call("find", "gapnames", "name" to "Skilling master")["note"])
            } finally { pages.set(platform.agent.Knowledge, was) }
        }
        assertEquals("", platform.agent.Names.near("xyzzy", listOf("Adamantite bar")))
    }

    /** price says which offers fill at once, against the world's bots, beside the guide price. */
    @Test fun priceSaysWhatFills() {
        val row = mapOf("tradeable" to true, "botBuy" to 180, "botSell" to 230, "ask" to null, "bid" to null)
        assertEquals("bots sell it at 230: a buy offer below that waits for a player; bots buy it at 180: a sell offer above that waits for a player", platform.agent.Economy.fills(row))
        assertEquals("bots have none to sell: a buy offer waits for a player, one of whom asks 90; bots don't buy it: a sell offer waits for a player", platform.agent.Economy.fills(row + mapOf("botBuy" to null, "botSell" to null, "ask" to 90)))
        assertEquals("not traded on the Grand Exchange", platform.agent.Economy.fills(mapOf("tradeable" to false)))
        agent("gapprice").use { assertTrue(rows(call("price", "gapprice", "item" to "Lobster"), "items").all { "offer" in it["offers"].toString() || "not traded" in it["offers"].toString() }) }
    }
}
