package content

import TestUtils
import content.minigame.fishingtrawler.FishingTrawlerActivity
import content.minigame.fishingtrawler.FishingTrawlerInteractionHandler
import content.minigame.fishingtrawler.FishingTrawlerSession
import content.scenery.LadderManagingPlugin
import core.game.activity.ActivityManager
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.fishingtrawler.FishingTrawlerBots

/** Fishing Trawler's helpers: there for a person, at work beside one who works, no use to one who doesn't. */
class FishingTrawlerBotsTest {
    companion object {
        private val activity: FishingTrawlerActivity
        private val PIER = Location(2675, 3166, 0)
        private val SHIP = Location(2672, 3170, 1)
        private val AWAY = Location(3222, 3218, 0)

        init {
            TestUtils.preTestSetup()
            for (c in listOf(FishingTrawlerInteractionHandler(), FishingTrawlerSession(), MinigameBotsTicker())) ClassScanner.loadContentInterface(c)
            ClassScanner.definePlugin(LadderManagingPlugin())
            activity = FishingTrawlerActivity().also { ActivityManager.register(it) }
        }
    }

    private val crew get() = FishingTrawlerBots.bots

    private fun only(n: Int) {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride["ft"] = n
    }

    @AfterEach fun off() {
        activity.waiting().toList().forEach { activity.removePlayer(it) }
        MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear()
        FishingTrawlerBots.clear()
    }

    /** A tick, with a mock player's teleport applied and the places people are kept awake as their clients keep them. */
    private fun tick() {
        for (q in Repository.players.toList()) q?.let { RegionManager.forId(it.location.regionId).flagActive() }
        TestUtils.advanceTicks(1, false)
        for (q in Repository.players.toList()) if (q != null && !q.isArtificial) q.properties.teleportLocation?.let { q.location = it; q.properties.teleportLocation = null }
    }

    private fun until(max: Int, what: String, cond: () -> Boolean) {
        repeat(max) { if (cond()) return; tick() }
        fail<Unit>("not within $max ticks: $what\n" + crew.joinToString("\n") { "${it.name} ${it.player.location} ${it.task} side ${it.side} retiring ${it.retiring} busy ${it.busy()}" })
    }

    /** The helpers log in at the pier's end and walk up to the gangplank: a test world's ship leaves 30 ticks after its first passenger. */
    private fun gather() {
        until(60, "three helpers") { crew.size == 3 }
        until(100, "the helpers by the gangplank") { crew.all { it.player.location.withinDistance(Location(2676, 3169, 0), 5) } }
    }

    private fun trip(p: Player) = p.getAttribute<FishingTrawlerSession?>("ft-session", null)

    /** [p] aboard and at sea with the helpers. */
    private fun sail(p: Player): FishingTrawlerSession {
        p.location = PIER
        gather()
        p.location = SHIP
        activity.addPlayer(p)
        until(28, "the helpers aboard") { crew.size == 3 && crew.all { it.player in activity.waiting() } }
        until(300, "the ship sails") { trip(p)?.isActive == true }
        tick()
        val s = trip(p)!!
        assertEquals(4, s.players.size)
        return s
    }

    @Test
    fun they_come_to_the_pier_for_a_person_and_go_when_the_person_does() {
        only(3)
        TestUtils.getMockPlayer("ft-pier").use { p ->
            p.location = AWAY
            repeat(30) { tick() }
            assertEquals(0, crew.size, "helpers with nobody there")
            p.location = PIER
            gather()
            assertTrue(activity.waiting().isEmpty(), "they boarded before the person")
            p.location = SHIP
            activity.addPlayer(p)
            until(28, "the helpers aboard") { crew.size == 3 && crew.all { it.player in activity.waiting() } }
            // back over the plank and away: the ship does not sail with bots alone
            activity.removePlayer(p)
            p.location = AWAY
            until(100, "the helpers gone") { crew.isEmpty() }
            assertTrue(activity.waiting().isEmpty())
        }
    }

    @Test
    fun they_patch_bail_and_mend_the_net_beside_a_person_who_works_and_leave_the_catch_to_them() {
        only(3)
        TestUtils.getMockPlayer("ft-works").use { p ->
            p.inventory.add(Item(Items.BAILING_BUCKET_583))
            val s = sail(p)
            val helpers = crew.toList()
            var patched = false; var bailed = false; var mended = false; var t = 0
            s.netRipped = true
            while (s.isActive && t++ < 1100) {
                // the person's own bucket, every half a minute
                if (t % 50 == 0) p.inventory.getItem(Item(Items.BAILING_BUCKET_583))?.let { InteractionListeners.run(it.id, IntType.ITEM, "bail-with", p, it) }
                if (t % 50 == 10) p.inventory.getItem(Item(Items.BAILING_BUCKET_585))?.let { InteractionListeners.run(it.id, IntType.ITEM, "empty", p, it) }
                tick()
                patched = patched || helpers.any { it.player.inventory.getAmount(Items.SWAMP_PASTE_1941) in 1 until FishingTrawlerBots.PASTE }
                bailed = bailed || helpers.any { it.player.inventory.containsItem(Item(Items.BAILING_BUCKET_585)) }
                mended = mended || s.isActive && helpers.any { it.player.inventory.getAmount(Items.ROPE_954) < FishingTrawlerBots.ROPES }
            }
            assertFalse(s.boatSank, "sank with ${s.timeLeft} ticks left, water ${s.waterAmount}: ${helpers.map { it.task }}")
            assertTrue(patched, "no leak patched")
            assertTrue(bailed, "no water bailed")
            assertTrue(mended, "the net not mended")
            assertTrue(s.fishAmount > 0)
            assertEquals(s.fishAmount, p.getAttribute("/save:ft-rolls", 0), "the whole catch is the person's")
        }
    }

    @Test
    fun a_person_who_only_stands_there_sinks_and_the_helpers_swim_ashore() {
        only(3)
        TestUtils.getMockPlayer("ft-idle").use { p ->
            val s = sail(p)
            val helpers = crew.toList()
            until(1000, "the ship sinks under an idle person") { s.boatSank }
            assertTrue(s.timeLeft > 0)
            until(100, "the helpers ashore") { helpers.none { FishingTrawlerBots.trip(it.player) != null } }
        }
    }

    @Test
    fun one_who_logs_out_waiting_aboard_is_off_the_list_and_on_the_pier() {
        only(0)
        TestUtils.getMockPlayer("ft-gone").use { p ->
            p.location = SHIP
            activity.addPlayer(p)
            p.finishClear()
            assertFalse(p in activity.waiting())
            assertEquals(0, p.location.z)
        }
    }
}
