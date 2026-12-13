package tests

import MockPlayer
import MockSession
import TestUtils
import content.minigame.castlewars.*
import content.minigame.soulwars.*
import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreationLobby
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.net.packet.PacketWriteQueue
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.agent.PlayerMcp
import java.io.File
import java.sql.DriverManager

/**
 * The team minigames' seats for a player's own AI characters (content.minigame.TeamSeats), in Castle Wars, Soul Wars
 * and Stealing Creation: people first, one account's characters on one side, and a cap per account per game.
 */
class TeamSeatsTest {
    companion object { init {
        TestUtils.preTestSetup()
        GameWorld.settings?.enable_castle_wars = true
        GameWorld.settings?.enable_stealing_creation = true
        for (c in listOf(CastleWarsClock(), CastleWarsListeners(), CastleWarsWaitingArea(), CastleWarsGameArea(),
                SoulWarsClock(), SoulWarsListeners(), SoulWarsWaitingArea(), SoulWarsGameArea())) ClassScanner.loadContentInterface(c)
        StealingCreationLobby.defineListeners()
    } }

    private val db = File.createTempFile("team-seats", ".db").also { it.deleteOnExit() }
    private val made = mutableListOf<MockPlayer>()

    @BeforeEach fun fresh() {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        CastleWarsGame.waitTicks = 500; CastleWarsGame.reset()
        SoulWarsGame.lobbyTicks = 500; SoulWarsGame.reset()
        StealingCreationLobby.blue.clear(); StealingCreationLobby.red.clear()
    }

    @AfterEach fun gone() {
        CastleWarsGame.reset(); SoulWarsGame.reset()
        StealingCreationLobby.blue.clear(); StealingCreationLobby.red.clear()
        made.forEach { PlayerMcp.clientless.remove(it.username); it.close() }
        LoginTokens.connect = null; db.delete()
    }

    private fun person(name: String) = TestUtils.getMockPlayer(name).also { made += it }
    /** [name], a character of [account] its AI plays with no client. */
    private fun ai(name: String, account: String) = person(name).also { McpTokens.adopt(account, name); PlayerMcp.clientless.add(name) }

    private fun messages(p: MockPlayer): List<String> = PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }

    private fun settle(p: Player) {
        TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun click(p: Player, id: Int, loc: Location, option: String) {
        val handler = InteractionListeners.get(id, IntType.SCENERY.ordinal, option) ?: fail("no handler for $id $option")
        p.setAttribute("interact:option", option.lowercase())
        handler.invoke(p, Scenery(id, loc))
        settle(p)
    }

    // ---- Castle Wars --------------------------------------------------------------------------------------------

    private fun cwPortal(p: Player, team: CastleWarsTeam?) {
        p.location = Location(2442, 3090, 0)
        val id = when (team) { CastleWarsTeam.SARADOMIN -> CastleWars.joinSaradominTeamPortal; CastleWarsTeam.ZAMORAK -> CastleWars.joinZamorakTeamPortal; null -> CastleWars.joinGuthixTeamPortal }
        click(p, id, Location(2438, 3096, 0), "Enter")
    }

    @Test fun castleWarsAPersonTakesTheWaitingPlaceOfAnAiCharacterOnASideThatWouldTurnThemAway() {
        val bot = ai("cwyield1", "cwyield")
        val p = person("cwperson")
        cwPortal(bot, CastleWarsTeam.SARADOMIN)
        assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.waitingTeamOf(bot))
        // Saradomin has one more than Zamorak: a person would be turned away, but its AI character gives them its place
        cwPortal(p, CastleWarsTeam.SARADOMIN)
        settle(bot)
        assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.waitingTeamOf(p), "the person waits for Saradomin")
        assertNull(CastleWarsGame.waitingTeamOf(bot), "the AI character left the room")
        assertTrue(CastleWars.lobbyBankArea.insideBorder(bot.location), "back in the lobby, got ${bot.location}")
    }

    @Test fun castleWarsOneAccountsAiCharactersFollowItsFirstToOneSideAndOneThatWouldOverbalanceItIsRefused() {
        val (a1, a2, a3) = (1..3).map { ai("cwside$it", "cwside") }
        cwPortal(a1, CastleWarsTeam.SARADOMIN)
        assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.waitingTeamOf(a1))
        // the other god's portal is refused, with why; the Guthix portal sends it to its account's side
        cwPortal(a2, CastleWarsTeam.ZAMORAK)
        assertNull(CastleWarsGame.waitingTeamOf(a2))
        assertTrue(messages(a2).any { "play for Saradomin" in it }, "told which side its account plays for")
        cwPortal(a2, null)
        assertEquals(CastleWarsTeam.SARADOMIN, CastleWarsGame.waitingTeamOf(a2), "Guthix keeps the account on one side")
        // two people more on Saradomin: a third would put it four ahead, more than the account's three
        CastleWarsGame.waiting.getValue(CastleWarsTeam.SARADOMIN).addAll(listOf(person("cwsidep1"), person("cwsidep2")))
        cwPortal(a3, null)
        assertNull(CastleWarsGame.waitingTeamOf(a3), "refused, not switched to Zamorak")
        assertTrue(messages(a3).any { "more people" in it })
    }

    @Test fun castleWarsTakesAtMostTenOfOneAccountsCharactersInAGame() {
        val swarm = (1..10).map { ai("cwcap$it", "cwcap") }
        CastleWarsGame.waiting.getValue(CastleWarsTeam.SARADOMIN).addAll(swarm)
        CastleWarsGame.waiting.getValue(CastleWarsTeam.ZAMORAK).addAll((1..10).map { person("cwcapp$it") })
        val eleventh = ai("cwcap11", "cwcap")
        cwPortal(eleventh, null)
        assertNull(CastleWarsGame.waitingTeamOf(eleventh))
        assertTrue(messages(eleventh).any { "At most 10" in it }, "the message names the cap")
        // another account's character still joins
        val other = ai("cwcapother", "cwcapo")
        cwPortal(other, null)
        assertNotNull(CastleWarsGame.waitingTeamOf(other))
    }

    // ---- Soul Wars ----------------------------------------------------------------------------------------------

    private fun swBarrier(p: Player, team: SoulWarsTeam?) {
        p.location = (team ?: SoulWarsTeam.BLUE).lobbyOut
        if (team == null) SoulWarsListeners.joinBalanced(p) else SoulWarsListeners.passLobbyBarrier(p, team)
        settle(p)
    }

    @Test fun soulWarsAPersonTakesTheWaitingPlaceOfAnAiCharacterOnASideThatWouldTurnThemAway() {
        val (b1, b2) = (1..2).map { ai("swyield$it", "swyield") }
        val p = person("swperson")
        swBarrier(b1, SoulWarsTeam.BLUE)
        swBarrier(b2, SoulWarsTeam.BLUE)
        assertEquals(SoulWarsTeam.BLUE, SoulWarsGame.waitingTeamOf(b2))
        swBarrier(p, SoulWarsTeam.BLUE)
        settle(b2)
        assertEquals(SoulWarsTeam.BLUE, SoulWarsGame.waitingTeamOf(p), "the person waits for blue")
        assertNull(SoulWarsGame.waitingTeamOf(b2), "the last AI character to arrive left the room")
        assertEquals(SoulWarsTeam.BLUE, SoulWarsGame.waitingTeamOf(b1))
        assertTrue(SoulWars.CAMP.insideBorder(b2.location), "back in the camp, got ${b2.location}")
    }

    @Test fun soulWarsOneAccountsAiCharactersFollowItsFirstToOneSideAndOneThatWouldOverbalanceItIsRefused() {
        val (a1, a2, a3) = (1..3).map { ai("swside$it", "swside") }
        swBarrier(a1, SoulWarsTeam.RED)
        swBarrier(a2, SoulWarsTeam.BLUE)
        assertNull(SoulWarsGame.waitingTeamOf(a2))
        assertTrue(messages(a2).any { "play for the red team" in it }, "told which side its account plays for")
        swBarrier(a2, null)
        assertEquals(SoulWarsTeam.RED, SoulWarsGame.waitingTeamOf(a2), "the balance portal keeps the account on one side")
        SoulWarsGame.waiting.getValue(SoulWarsTeam.RED).addAll(listOf(person("swsidep1"), person("swsidep2")))
        swBarrier(a3, null)
        assertNull(SoulWarsGame.waitingTeamOf(a3), "refused, not switched to blue")
        assertTrue(messages(a3).any { "more people" in it })
    }

    @Test fun soulWarsTakesAtMostTenOfOneAccountsCharactersInAGame() {
        SoulWarsGame.waiting.getValue(SoulWarsTeam.BLUE).addAll((1..10).map { ai("swcap$it", "swcap") })
        SoulWarsGame.waiting.getValue(SoulWarsTeam.RED).addAll((1..10).map { person("swcapp$it") })
        val eleventh = ai("swcap11", "swcap")
        swBarrier(eleventh, null)
        assertNull(SoulWarsGame.waitingTeamOf(eleventh))
        assertTrue(messages(eleventh).any { "At most 10" in it }, "the message names the cap")
    }

    // ---- Stealing Creation --------------------------------------------------------------------------------------

    private val westStile = Scenery(StealingCreation.WEST_STILES[0], Location(3131, 3624, 0))
    private val eastStile = Scenery(StealingCreation.EAST_STILES[0], Location(3138, 3624, 0))

    /** Climbs [stile] from outside its pen and lets the climb land. */
    private fun stile(p: Player, stile: Scenery) {
        p.location = if (stile === westStile) Location(3133, 3624, 0) else Location(3137, 3624, 0)
        p.setAttribute("interact:option", "climb-over")
        InteractionListeners.get(stile.id, IntType.SCENERY.ordinal, "climb-over")!!.invoke(p, stile)
        TestUtils.advanceTicks(3, false)
        settle(p)
    }

    @Test fun stealingCreationAPenFullOfPeopleAndAnAiCharacterGivesTheAiCharactersPlaceToAPerson() {
        val bot = ai("scyield1", "scyield")
        StealingCreationLobby.blue.addAll((1 until StealingCreation.MAX_TEAM).map { person("scfull$it") })
        StealingCreationLobby.blue.add(bot)
        bot.location = Location(3128, 3624, 0)
        val p = person("scperson")
        stile(p, westStile)
        settle(bot)
        assertTrue(StealingCreation.WEST_PEN.insideBorder(p.location), "the person climbed in, got ${p.location}")
        assertFalse(bot in StealingCreationLobby.blue, "the AI character gave its place")
        assertFalse(StealingCreation.WEST_PEN.insideBorder(bot.location), "and is outside the pen, got ${bot.location}")
    }

    @Test fun stealingCreationOneAccountsAiCharactersWaitInOnePen() {
        val (a1, a2) = (1..2).map { ai("scside$it", "scside") }
        StealingCreationLobby.blue.add(a1)
        stile(a2, eastStile)
        assertFalse(StealingCreation.EAST_PEN.insideBorder(a2.location), "refused the red pen, got ${a2.location}")
        assertTrue(messages(a2).any { "play for the blue team" in it })
        stile(a2, westStile)
        assertTrue(StealingCreation.WEST_PEN.insideBorder(a2.location), "its account's pen takes it, got ${a2.location}")
    }

    @Test fun stealingCreationTakesAtMostFiveOfOneAccountsCharactersInAGame() {
        StealingCreationLobby.blue.addAll((1..5).map { ai("sccap$it", "sccap") })
        val sixth = ai("sccap6", "sccap")
        stile(sixth, westStile)
        assertFalse(StealingCreation.WEST_PEN.insideBorder(sixth.location), "refused, got ${sixth.location}")
        assertTrue(messages(sixth).any { "At most 5" in it }, "the message names the cap")
    }
}
