package core.live

import content.minigame.duel.DuelSession
import content.minigame.duel.RatedDuel
import MockSession
import core.game.component.Component
import core.game.interaction.InterfaceListeners
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.rl.LockstepTest
import core.rl.ReplayTest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.accounts.LoginTokens
import platform.agent.ToolError
import platform.live.Ladder
import platform.live.LadderTicker
import platform.rl.Duel
import platform.rl.Seat
import java.io.File
import java.sql.DriverManager

/**
 * The rated duel's screens (content.minigame.duel.RatedDuel) on the Ladder's rules: a rated challenge taken up puts both
 * into the Ladder; the kit builder's search lists only the Ladder's items, its additions are held to the bracket's budget,
 * its four kit slots keep a kit each; and a sealed kit queues on its bracket's ladder.
 */
class RatedDuelTest {
    companion object {
        private val ticker = LadderTicker()
        init {
            ReplayTest
            core.game.global.action.EquipHandler().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
            RatedDuel.Screens().defineInterfaceListeners()
            GameWorld.tickListeners.add(ticker)
        }
        @AfterAll @JvmStatic fun restore() { GameWorld.tickListeners.remove(ticker); ReplayTest.restore() }
        private var arenaUp = false
        private const val MILLION = "duel-byok/1m"
    }

    private val db = File.createTempFile("rated", ".db").also { it.deleteOnExit() }
    private val made = ArrayList<Player>()

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true\nladder = true")
        val connect = LoginTokens.connect
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Ladder.file = File.createTempFile("rated", ".json").also { it.deleteOnExit() }
        Ladder.clear(); Ladder.anchoring = false; Ladder.draw = { Duel.PURE }; Ladder.price = { 1000L }
        LockstepTest.lockstep {
            if (!arenaUp) { core.game.world.map.zone.ZoneBuilder.configure(content.minigame.duel.DuelArenaActivity()); arenaUp = true }
            try { block() } finally {
                made.forEach { Repository.removePlayer(it) }; made.clear()
                Ladder.clear(); Ladder.anchoring = true
                LoginTokens.connect = connect; db.delete()
            }
        }
    }

    private fun person(name: String): Player = TestUtils.getMockPlayer(name).also { q ->
        made.add(q); q.session.lastPing = Long.MAX_VALUE; q.setAttribute("tutorial:complete", true)
    }

    private fun step(n: Int = 1) = platform.rl.Lockstep.step(n)
    private fun fighting(q: Player) = q.getExtension<DuelSession>(DuelSession::class.java)?.fightState == 1

    @Test fun aRatedChallengeTakenUpPutsBothIntoTheLadder() = world {
        val a = person("rdca"); val b = person("rdcb")
        a.setAttribute("duel:partner", b); a.setAttribute("duel:rated", true); a.setAttribute("rated:picked", Ladder.KITS)
        assertTrue(a.requestManager.request(b, RatedDuel.REQUEST))
        assertTrue(b.requestManager.request(a, RatedDuel.REQUEST), "the other accepts as for any duel")
        val o = Ladder.offer(a.username); assertNotNull(o)
        assertEquals(Duel.PURE.name, o!!.kit!!.name, "the kit is drawn at once, for both to see")
        assertTrue(a.interfaceManager.hasMainComponent(RatedDuel.KITS) && b.interfaceManager.hasMainComponent(RatedDuel.KITS), "both on the duel-kits screen")
        InterfaceListeners.run(a, Component(RatedDuel.KITS), 155, RatedDuel.K_ACCEPT, -1, -1)
        assertNull(Ladder.state(a.username)["match"], "one side's Accept starts nothing")
        InterfaceListeners.run(b, Component(RatedDuel.KITS), 155, RatedDuel.K_ACCEPT, -1, -1)
        var n = 0; while (!fighting(a) && n++ < 40) step()
        assertTrue(fighting(a) && Seat.seated(a) && Seat.seated(b), "both Accept: the match, in the drawn kit")
        val m = Ladder.state(a.username)["match"] as Map<*, *>
        assertEquals(Ladder.KITS, m["ladder"])
    }

    @Test fun aRatedOfferIsItsOwnChatLine() {
        val (a, b, c) = listOf("rdla", "rdlb", "rdlc").map { TestUtils.getMockPlayer(it) }
        try {
            fun lines() = core.net.packet.PacketWriteQueue.flush().let { (b.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }
            assertTrue(a.requestManager.request(b, RatedDuel.REQUEST))
            assertTrue(lines().any { it.contains("rdla:duelrated:", ignoreCase = true) }, "the client draws it as \"wishes to duel with you (rated)\": ${lines()}")
            assertTrue(c.requestManager.request(b, content.minigame.duel.DuelArenaActivity.FRIEND_REQUEST))
            assertTrue(lines().any { it.contains("rdlc:duelfriend:", ignoreCase = true) }, "a friendly offer keeps its own: ${lines()}")
        } finally { listOf(a, b, c).forEach { it.close() } }
    }

    @Test fun noKitTakesWhatNeverLeavesDaemonheim() {
        // Primal boots, a bound Primal platebody, a Hexhunter bow and a Novite rapier live only in the dungeon
        for (id in listOf(17759, 17423, 18695, 18335)) assertTrue(id !in Ladder.ALLOWED, "${platform.rl.Duel.def(id).name} ($id)")
        // its rewards, the Salve amulet and Torva are worn outside
        for (id in listOf(19749, 19767, Items.SALVE_AMULET_4081, 16007)) assertTrue(id in Ladder.ALLOWED, "${platform.rl.Duel.def(id).name} ($id)")
        assertTrue(Ladder.search("primal").isEmpty())
    }

    @Test fun theSearchListsOnlyTheLaddersItems() {
        val found = Ladder.search("rune")
        assertTrue(found.isNotEmpty() && found.all { it in Ladder.ALLOWED }, "found $found")
        assertTrue(Items.RUNE_PLATELEGS_1079 in found)
        assertTrue(Items.RUNE_ESSENCE_1436 !in found, "a rune item that is neither worn nor a supply")
        assertTrue(Ladder.search(" ").isEmpty())
        assertTrue(Ladder.search("prayer potion").let { it.size == 1 && it[0] == Items.PRAYER_POTION4_2434 }, "a potion at its full dose only")
    }

    @Test fun anAdditionIsHeldToTheBracketsBudget() = world {
        Ladder.price = { if (it == Items.SHARK_385) 100_000L else 1000L }
        var k = Ladder.add(Ladder.Kit(), Items.ABYSSAL_WHIP_4151, 1, MILLION)
        assertEquals(Items.ABYSSAL_WHIP_4151, k.worn[3]?.first, "a piece is worn in its slot")
        k = Ladder.add(k, Items.SHARK_385, Int.MAX_VALUE, MILLION)
        assertEquals(9, k.pack.size, "Withdraw-All: as many as the budget leaves (the whip's 1,000, 9 sharks at 100,000)")
        val e = assertThrows(ToolError::class.java) { Ladder.add(k, Items.SHARK_385, 1, MILLION) }
        assertTrue("budget" in e.message!!, e.message)
        assertTrue(Ladder.worthOf(k) <= 1_000_000L)
        assertThrows(ToolError::class.java) { Ladder.add(k, Items.RUNE_ESSENCE_1436, 1, MILLION) }
    }

    @Test fun theFourKitSlotsKeepAKitEach() = world {
        val k = Ladder.Kit(mapOf(3 to (Items.ABYSSAL_WHIP_4151 to 1)), listOf(Items.SHARK_385 to 1, Items.SHARK_385 to 1))
        Ladder.saveKit("rdslots", 1, k)
        Ladder.saveKit("rdslots", 4, Ladder.Kit())
        assertEquals(k.text(), Ladder.kits("rdslots")[1]?.text(), "saved and selected back")
        assertEquals(setOf(1, 4), Ladder.kits("rdslots").keys)
        Ladder.saveKit("rdslots", 1, null)
        assertEquals(setOf(4), Ladder.kits("rdslots").keys, "deleted")
        assertThrows(ToolError::class.java) { Ladder.saveKit("rdslots", 5, k) }
    }

    @Test fun aSealedKitQueuesOnItsBracketsLadder() = world {
        val a = person("rdseal")
        RatedDuel.build(a, MILLION)
        a.dialogueInterpreter.actions.removeLast().handle(a, 2) // spend the bracket's 350 levels as a pure
        assertTrue(a.interfaceManager.hasMainComponent(RatedDuel.BUILDER), "the kit builder")
        assertEquals(Ladder.spends(MILLION)["pure"], (a.getAttribute<Ladder.Kit>("rated:kit", null))?.stats, "at the levels chosen")
        a.setAttribute("rated:kit", Ladder.add(Ladder.add(Ladder.Kit(), Items.ABYSSAL_WHIP_4151, 1, MILLION), Items.SHARK_385, 10, MILLION))
        a.interfaceManager.close()
        assertTrue(RatedDuel.sealInstead(a) && a.interfaceManager.hasMainComponent(RatedDuel.SEAL), "the worn tab's Items Kept on Death is the seal")
        InterfaceListeners.run(a, Component(RatedDuel.SEAL), 155, RatedDuel.S_SEAL, -1, -1)
        val q = Ladder.state(a.username)["queued"] as Map<*, *>
        assertEquals(MILLION, q["ladder"]); assertEquals(11_000L, q["kit_worth"], "queued in the sealed kit")
        assertTrue(!RatedDuel.sealInstead(a), "the worn tab is its own again")
    }

    /** A kit left unsealed never shows mid-fight: the builder's preview is everyone's view of the player, so in a duel or
     *  a Ladder seat the worn tab's buttons are their own screens. */
    @Test fun anUnsealedKitsBuilderWaitsOutAFight() = world {
        val a = person("rdmidfight")
        RatedDuel.build(a, MILLION)
        a.dialogueInterpreter.actions.removeLast().handle(a, 2)
        a.interfaceManager.close()
        a.addExtension(DuelSession::class.java, DuelSession(a, person("rdmidfoe"), false))
        assertTrue(!RatedDuel.builderInstead(a) && !RatedDuel.sealInstead(a), "in a duel: the worn tab's own screens")
        assertTrue(a.appearance.preview == null, "no kit shown on the player")
        a.removeExtension(DuelSession::class.java)
        assertTrue(RatedDuel.builderInstead(a), "after it: the builder again")
    }
}
