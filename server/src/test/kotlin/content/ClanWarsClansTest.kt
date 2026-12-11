package content

import TestUtils
import content.minigame.clanwars.CWChallengeOption
import content.minigame.clanwars.ClanWarsActivityPlugin
import content.minigame.clanwars.ClanWarsChallengeRoom
import content.minigame.clanwars.ClanWarsSetup
import core.game.activity.ActivityManager
import core.game.node.entity.player.Player
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.plugin.ClassScanner
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.clanwars.BotClan
import platform.bots.minigames.clanwars.ClanWarsBots
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The Challenge Hall's bot clans: several at once, a war's size, wars among themselves, a clan at war declining. */
class ClanWarsClansTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            // the suite's shared exchange database (as PriceIndexTests): the hall's crowd quotes trades (BotTrade.enlist), and another class's own database is gone once that class ends
            core.game.ge.GEDB.init("ge_test.db")
            ActivityManager.register(ClanWarsActivityPlugin())
            ClassScanner.definePlugin(ClanWarsChallengeRoom())
        }
    }

    @AfterEach
    fun off() {
        for (c in ClanWarsBots.clans) (c.repo?.clanWar as? ClanWarsActivityPlugin)?.finish(null, 2, 2)
        tick(3)
        MinigameBots.enabledOverride = false
        MinigameBots.countOverride.clear()
        ClanWarsBots.clear()
        ClanWarsBots.botWarEverySeconds = 120..300
        ClanWarsActivityPlugin.countdownSeconds = 120
    }

    /** The first clans of the table that [members] fills, and a crowd of [crowd]; bot clans war each other every [rest] seconds. */
    private fun hall(members: Int, crowd: Int, rest: IntRange) {
        // every bot's and the crowd's choices are rolls: one seed, the same hall every run. Unseeded, a war now and then
        // found the crowd too busy to make a person's side up to five in time (two pairs talking trade among themselves,
        // one a step outside the hall's surroundings), and a leader now and then took up no challenge in 180 ticks
        platform.rl.Seed.seed(1)
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride["clanwars"] = members
        MinigameBots.countOverride["clanwars_crowd"] = crowd
        ClanWarsBots.botWarEverySeconds = rest
        ClanWarsActivityPlugin.countdownSeconds = 60
    }

    private fun tick(n: Int = 1) = repeat(n) { ClanWarsBots.tick(); TestUtils.advanceTicks(1, false) }

    private fun until(max: Int, what: String, cond: () -> Boolean) {
        for (i in 0 until max) { if (cond()) return; tick() }
        fail<Unit>("not within $max ticks: $what")
    }

    private fun gathered(c: BotClan) = c.leader != null && ClanWarsBots.members(c).size == c.spec.size

    private fun captain(p: Player, name: String, open: Boolean = false): ClanRepository {
        val c = ClanRepository(p.name).also { it.name = name; ClanRepository.getClans()[p.name] = it }
        if (open) c.joinRequirement = ClanRank.NONE
        p.communication.clan = c
        c.enter(p)
        p.location = Location(3271, 3684, 0)
        return c
    }

    /** [p] challenges a rank-and-file member of [c] and picks Classic, knock-out and the size at [sizeButton]. */
    private fun war(p: Player, c: BotClan, sizeButton: Int): ClanWarsActivityPlugin {
        val member = ClanWarsBots.members(c).first { it !== c.leader }.player
        // a member who wandered off or was busy this moment is asked again, as a person would click again
        var asked = 0
        until(180, "${c.spec.name} takes the challenge") {
            if (asked++ % 60 == 0 && !ClanWarsSetup.isPending(p.communication.clan)) CWChallengeOption.OPTION.handler.handle(p, member, "challenge")
            ClanWarsSetup.isPending(p.communication.clan)
        }
        for (button in intArrayOf(2, 2, sizeButton)) { PacketProcessor.enqueue(Packet.ContinueOption(p, 234, button, -1, 0)); tick() }
        return p.communication.clan.clanWar as ClanWarsActivityPlugin
    }

    @Test
    fun two_clans_stand_in_the_hall_and_two_people_war_one_each_at_once() {
        hall(25, 0, 10_000..10_000)
        val (legion, pures) = ClanWarsBots.clans
        TestUtils.getMockPlayer("cwc-a").use { a -> TestUtils.getMockPlayer("cwc-b").use { b ->
            captain(a, "Alphas"); captain(b, "Betas")
            until(300, "both clans in the hall") { gathered(legion) && gathered(pures) }
            // Given two clans, each with its own leader, chat and levels
            assertNotSame(legion.repo, pures.repo)
            assertNotSame(legion.leader, pures.leader)
            assertEquals(listOf("Dark Legion", "Pure Ownage"), listOf(legion.repo!!.name, pures.repo!!.name))
            assertTrue(ClanWarsBots.members(pures).all { it.player.skills.getStaticLevel(core.game.node.entity.skill.Skills.DEFENCE) == 1 }, "a pure with Defence")
            assertTrue(ClanWarsBots.members(legion).minOf { it.player.properties.currentCombatLevel } > ClanWarsBots.members(pures).maxOf { it.player.properties.currentCombatLevel })
            // When each person challenges a different clan, Then each gets a war of their own
            val wa = war(a, legion, 2)
            val wb = war(b, pures, 2)
            assertNotSame(wa, wb)
            assertSame(wa, legion.repo!!.clanWar)
            assertSame(wb, pures.repo!!.clanWar)
        } }
    }

    @Test
    fun a_five_a_side_war_fields_the_clans_best_five_and_makes_the_persons_side_up_to_five() {
        hall(20, 8, 10_000..10_000)
        val legion = ClanWarsBots.clans[0]
        TestUtils.getMockPlayer("cwc-five").use { me ->
            val mine = captain(me, "Fivers", open = true)
            until(300, "the clan and the crowd in the hall") { gathered(legion) && ClanWarsBots.bots.size == 28 }
            // When the person challenges the twenty-man clan and picks 5 a side
            val war = war(me, legion, 3)
            assertEquals(5, war.settings.size)
            val my = war.sideOf(me)!!
            // Then the clan sends five, its leader and its highest levels, and four from the hall join the person's chat and side
            until(90, "five a side in the arena: ${war.fighters.map { it.size }}") { war.fighters.all { it.size == 5 } }
            val sent = ClanWarsBots.members(legion).filter { it.player in war.fighters[1 - my] }
            val stayed = ClanWarsBots.members(legion) - sent
            assertTrue(legion.leader in sent, "the leader stayed in the hall")
            assertTrue(sent.minOf { it.player.properties.currentCombatLevel } >= stayed.maxOf { it.player.properties.currentCombatLevel }, "not its best five")
            assertEquals(4, war.fighters[my].count { it.isArtificial && it.communication.clan === mine })
            // and nobody else goes in before the battle begins
            until(120, "the battle begins") { war.started }
            assertEquals(listOf(5, 5), war.fighters.map { it.size })
        }
    }

    @Test
    fun bot_clans_keep_a_clan_free_for_a_captain_standing_in_the_hall() {
        hall(25, 0, 1..2)
        TestUtils.getMockPlayer("cwar-waiting").use { p ->
            captain(p, "Waiters")
            val (legion, pures) = ClanWarsBots.clans
            until(300, "both clans gathered") { gathered(legion) && gathered(pures) }
            // Given two clans whose rest is over and a captain who has challenged nobody yet, Then they start no war of
            // their own (it would leave the captain nobody to challenge), and either takes the captain's challenge
            tick(120)
            assertNull(legion.repo?.clanWar, "the two bot clans went to war and left the captain nobody")
            assertNull(pures.challenging); assertNull(legion.challenging)
            war(p, pures, 2)
        }
    }

    @Test
    fun two_bot_clans_go_to_war_with_nobody_about() {
        // Given both clans whole in the hall (the last members walk in seconds apart, and three are enough to war), When their rest is over
        hall(25, 0, 10_000..10_000)
        val (legion, pures) = ClanWarsBots.clans
        until(300, "both clans in the hall") { gathered(legion) && gathered(pures) }
        ClanWarsBots.botWarEverySeconds = 1..2
        legion.nextWar = 0; pures.nextWar = 0
        until(600, "the two clans at war with each other") { legion.repo?.clanWar != null && legion.repo?.clanWar === pures.repo?.clanWar }
        val war = legion.repo!!.clanWar as ClanWarsActivityPlugin
        // as many a side as the smaller clan has: the pure clan's five against the main clan's best five
        assertEquals(5, war.settings.size)
        until(90, "both sides through the portal: ${war.fighters.map { it.size }}") { war.fighters.all { it.size == 5 } }
    }

    @Test
    fun a_bot_called_to_war_from_the_halls_north_end_still_finds_the_portal() {
        hall(25, 0, 10_000..10_000)
        val (legion, pures) = ClanWarsBots.clans
        until(300, "both clans in the hall") { gathered(legion) && gathered(pures) }
        ClanWarsBots.botWarEverySeconds = 1..2
        legion.nextWar = 0; pures.nextWar = 0
        until(600, "the two clans at war with each other") { legion.repo?.clanWar != null && legion.repo?.clanWar === pures.repo?.clanWar }
        val war = legion.repo!!.clanWar as ClanWarsActivityPlugin
        // Given every bot each side fields standing by the hall's north wall, over 20 tiles from the portal at its south end
        for (side in 0..1) for ((i, b) in ClanWarsBots.field(war, side).filter { it.player !in war.fighters[side] }.withIndex()) {
            // its walk dropped first: a queued step goes on from wherever the bot stands, and one placed mid-walk took its
            // old path's steps from the north wall through the hall's wall, out to a pocket of the Classic arena's map with
            // no way back
            b.player.pulseManager.clear(); b.player.walkingQueue.reset()
            b.player.location = Location(3266 + i, 3695, 0)
        }
        // Then they still go through it
        until(90, "both sides through the portal") { war.fighters.all { it.size == 5 } }
    }

    @Test
    fun a_clan_in_a_war_declines_a_challenge() {
        hall(25, 0, 1..2)
        val (legion, pures) = ClanWarsBots.clans
        until(600, "the two clans at war with each other") { legion.repo?.clanWar != null && legion.repo?.clanWar === pures.repo?.clanWar }
        val war = legion.repo!!.clanWar
        TestUtils.getMockPlayer("cwc-late").use { me ->
            val mine = captain(me, "Latecomers")
            tick(2)
            // When a person challenges a member who stayed in the hall, Then no challenge goes out and the war goes on
            val member = ClanWarsBots.members(legion).first { ClanWarsChallengeRoom.clanWarsChallengeRoomBorders.insideBorder(it.player.location) }.player
            CWChallengeOption.OPTION.handler.handle(me, member, "challenge")
            tick(10)
            assertNull(me.requestManager.target)
            assertFalse(ClanWarsSetup.isPending(mine))
            assertNull(mine.clanWar)
            assertSame(war, legion.repo!!.clanWar)
        }
    }
}
