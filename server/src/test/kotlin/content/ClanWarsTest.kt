package content

import TestUtils
import content.minigame.clanwars.ClanWarSettings
import content.minigame.clanwars.ClanWarsActivityPlugin
import content.minigame.clanwars.ClanWarsArena
import content.minigame.clanwars.ClanWarsChallengeRoom
import content.minigame.clanwars.ClanWarsFreeForAll
import content.minigame.clanwars.ClanWarsSetup
import content.minigame.clanwars.ClanWarsVictory
import core.game.activity.ActivityManager
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.scenery.Scenery
import core.game.system.communication.ClanRepository
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Clan Wars: the arenas, a whole war from challenge to result, teleporting from the hall, the free-for-all portals. */
class ClanWarsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ActivityManager.register(ClanWarsActivityPlugin())
            ClassScanner.definePlugin(ClanWarsChallengeRoom())
            // the hall stands inside the Wilderness (levels 20 to 22), as on the server
            core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.WildernessZone.getInstance())
            ClanWarsFreeForAll().defineListeners()
            ClanWarsActivityPlugin.countdownSeconds = 3
        }
        private val HALL = ClanWarsChallengeRoom.clanWarsChallengeRoomBorders
    }

    private fun clan(p: Player, name: String): ClanRepository {
        val c = ClanRepository(p.name).also { it.name = name; ClanRepository.getClans()[p.name] = it }
        p.communication.clan = c
        c.enter(p)
        return c
    }

    private fun until(max: Int, what: String, cond: () -> Boolean) {
        for (i in 0 until max) { if (cond()) return; TestUtils.advanceTicks(1, false) }
        fail<Unit>("not within $max ticks: $what")
    }

    private fun choose(p: Player, button: Int) {
        PacketProcessor.enqueue(Packet.ContinueOption(p, 234, button, -1, 0))
        TestUtils.advanceTicks(1, false)
    }

    @Test
    fun every_arena_has_walkable_starts_and_viewing_rooms_on_its_copy() {
        for (arena in ClanWarsArena.values()) {
            val war = ClanWarsActivityPlugin(ClanWarSettings(arena, ClanWarsVictory.KNOCK_OUT))
            war.configure()
            for ((what, box) in listOf("south start" to arena.southStart, "north start" to arena.northStart, "south view" to arena.southView, "north view" to arena.northView)) {
                val l = war.at(box)
                assertTrue(war.box(box).insideBorder(l.x, l.y, l.z) && RegionManager.isTeleportPermitted(l), "${arena.title} $what: $l")
            }
        }
    }

    @Test
    fun an_arena_built_where_another_map_stood_has_only_its_own_walls() {
        fun walkable(war: ClanWarsActivityPlugin): Set<Pair<Int, Int>> {
            val b = war.box(war.settings.arena.copy)
            return (0 until 64).flatMap { x -> (0 until 64).map { y -> x to y } }
                .filter { (x, y) -> RegionManager.isTeleportPermitted(Location.create(b.southWestX + x, b.southWestY + y, 0)) }.toSet()
        }
        // Given Blasted Forest as it stands on fresh ground, and a copy of another map that has since timed out
        val settings = ClanWarSettings(ClanWarsArena.BLASTED_FOREST, ClanWarsVictory.KNOCK_OUT)
        val fresh = ClanWarsActivityPlugin(settings).also { it.configure() }
        val own = walkable(fresh)
        val old = core.game.world.map.build.DynamicRegion.create(ClanWarsArena.FORSAKEN_MINE.copy)[0]
        old.flagInactive(true)
        // When the next war's arena is built on the place the old copy gave back
        val war = ClanWarsActivityPlugin(settings).also { it.configure() }
        assertEquals(old.baseLocation, war.box(settings.arena.copy).let { Location.create(it.southWestX, it.southWestY, 0) })
        // Then it can be walked exactly where Blasted Forest can: none of the old map's walls stand in it
        val now = walkable(war)
        assertEquals(emptySet<Pair<Int, Int>>(), (own - now) + (now - own), "tiles walkable in one and not the other")
    }

    @Test
    fun a_challenge_shows_the_clans_size_median_and_highest_combat() {
        TestUtils.getMockPlayer("cw-a").use { a -> TestUtils.getMockPlayer("cw-b").use { b ->
            val c = clan(a, "Sizes")
            b.communication.clan = c; c.enter(b)
            assertEquals("Sizes: 2 players, median combat ${(a.properties.currentCombatLevel + b.properties.currentCombatLevel) / 2}, " +
                "highest ${maxOf(a.properties.currentCombatLevel, b.properties.currentCombatLevel)}.", ClanWarsSetup.details(c))
        } }
    }

    @Test
    fun a_solo_clan_picks_an_arena_and_wins_a_knock_out_war_and_returns_to_the_hall() {
        TestUtils.getMockPlayer("cw-solo").use { me -> TestUtils.getMockPlayer("cw-foe").use { foe ->
            clan(me, "Solo"); clan(foe, "Foes")
            me.location = Location(3270, 3680, 0); foe.location = Location(3274, 3680, 0)
            TestUtils.advanceTicks(2, false)
            // Given the challenge accepted, When the solo challenger picks Plateau, knock-out and everyone
            ClanWarsSetup.accepted(foe, me)
            choose(me, 3)
            choose(me, 2)
            choose(me, 6)
            val war = me.communication.clan.clanWar as ClanWarsActivityPlugin
            assertEquals(ClanWarSettings(ClanWarsArena.PLATEAU, ClanWarsVictory.KNOCK_OUT), war.settings)
            // Then both leaders are on Plateau's copy, a fighter each, and no-one may attack before the battle
            TestUtils.advanceTicks(2, false)
            assertEquals(listOf(1, 1), war.fighters.map { it.size })
            assertTrue(war.box(ClanWarsArena.PLATEAU.copy).insideBorder(me.location), "${me.location}")
            assertFalse(war.continueAttack(me, foe, null, false))
            assertFalse(me.teleporter.send(Location(3213, 3424, 0), TeleportManager.TeleportType.NORMAL, 0), "teleported out of a war")
            until(20, "the battle begins") { war.started }
            assertTrue(war.continueAttack(me, foe, null, false))
            // When the foe falls, Then the solo clan wins: the victory scroll, back in the hall, no stray window
            foe.impactHandler.manualHit(me, foe.skills.lifepoints, ImpactHandler.HitsplatType.NORMAL)
            until(30, "the war ends") { war.ended }
            assertEquals(1, war.kills[0])
            // and the war is on the spectator page's rail: the clans, the kills, the winner
            val result = platform.live.Lines.since(0).last { it["event"] == "game_result" && it["match"] == war.id }
            assertEquals(listOf(listOf("Solo", "Foes"), listOf(1, 0), "Solo"), listOf(result["sides"], result["score"], result["winner"]))
            until(5, "both back in the hall") { HALL.insideBorder(me.location) && HALL.insideBorder(foe.location) }
            assertEquals(ClanWarsActivityPlugin.RESULT, me.interfaceManager.opened?.id)
            assertNull(me.communication.clan.clanWar)
            assertNotEquals(650, foe.interfaceManager.opened?.id)
            // and in the hall teleports work again
            assertTrue(me.teleporter.send(Location(3213, 3424, 0), TeleportManager.TeleportType.NORMAL, 0), "teleport from the hall")
        } }
    }

    @Test
    fun the_free_for_all_portals_lead_in_and_back_out() {
        TestUtils.getMockPlayer("cw-ffa").use { p ->
            p.location = Location(3267, 3691, 0)
            TestUtils.advanceTicks(1, false)
            // the red portal warns first (793)
            InteractionListeners.get(ClanWarsFreeForAll.DANGEROUS_PORTAL, IntType.SCENERY.ordinal, "enter")!!.invoke(p, Scenery(ClanWarsFreeForAll.DANGEROUS_PORTAL, Location(3273, 3693, 0)))
            assertEquals(ClanWarsFreeForAll.WARNING, p.interfaceManager.opened?.id)
            p.interfaceManager.close()
            InteractionListeners.get(ClanWarsFreeForAll.SAFE_PORTAL, IntType.SCENERY.ordinal, "enter")!!.invoke(p, Scenery(ClanWarsFreeForAll.SAFE_PORTAL, Location(3267, 3693, 0)))
            TestUtils.advanceTicks(2, false)
            assertTrue(ClanWarsFreeForAll.SAFE.arena.insideBorder(p.location), "${p.location}")
            assertFalse(ClanWarsFreeForAll.SAFE.fighting(p.location), "arrives in the non-combat strip")
            InteractionListeners.get(ClanWarsFreeForAll.EXIT_PORTAL, IntType.SCENERY.ordinal, "leave")!!.invoke(p, Scenery(ClanWarsFreeForAll.EXIT_PORTAL, Location(2814, 5509, 0)))
            TestUtils.advanceTicks(2, false)
            assertTrue(HALL.insideBorder(p.location), "${p.location}")
        }
    }

    @Test
    fun leaving_the_safe_arena_restores_and_cures() {
        TestUtils.getMockPlayer("cw-ffa-cure").use { p ->
            p.location = Location(2815, 5511, 0)
            TestUtils.advanceTicks(1, false)
            core.api.applyPoison(p, p, 40)
            p.skills.lifepoints = 1; p.skills.setPrayerPoints(0.0)
            assertTrue(core.api.isPoisoned(p))
            InteractionListeners.get(ClanWarsFreeForAll.EXIT_PORTAL, IntType.SCENERY.ordinal, "leave")!!.invoke(p, Scenery(ClanWarsFreeForAll.EXIT_PORTAL, Location(2814, 5509, 0)))
            TestUtils.advanceTicks(2, false)
            assertTrue(HALL.insideBorder(p.location), "${p.location}")
            assertFalse(core.api.isPoisoned(p)); assertEquals(p.skills.maximumLifepoints, p.skills.lifepoints); assertEquals(p.skills.getStaticLevel(core.game.node.entity.skill.Skills.PRAYER).toDouble(), p.skills.prayerPoints)
        }
    }

    @Test
    fun a_player_saved_inside_a_free_for_all_arena_logs_in_to_its_overlay() {
        TestUtils.getMockPlayer("cw-ffa-login").use { p ->
            // Given a player whose save is inside the safe arena (a restart skips the logout's walk back to the hall)
            p.location = Location(2815, 5511, 0)
            p.interfaceManager.closeOverlay()
            // When they log in, Then the "On death" overlay is opened a tick later, after the login's window pane
            ClanWarsFreeForAll().login(p)
            TestUtils.advanceTicks(2, false)
            assertEquals(ClanWarsFreeForAll.OVERLAY, p.interfaceManager.overlay?.id)
            assertTrue(p.skullManager.isWilderness)
        }
    }

    @Test
    fun a_kills_war_ends_for_the_other_clan_a_minute_after_one_side_walks_out() {
        TestUtils.getMockPlayer("cw-stay").use { me -> TestUtils.getMockPlayer("cw-gone").use { foe ->
            clan(me, "Stayers"); clan(foe, "Leavers")
            me.location = Location(3270, 3680, 0); foe.location = Location(3274, 3680, 0)
            TestUtils.advanceTicks(2, false)
            // Given a first-to-25-kills war (no clock of its own) under way
            ClanWarsSetup.accepted(foe, me)
            choose(me, 3)
            choose(me, 3)
            choose(me, 6)
            val war = me.communication.clan.clanWar as ClanWarsActivityPlugin
            assertEquals(ClanWarsVictory.KILLS_25, war.settings.victory)
            until(20, "the battle begins") { war.started }
            // When one clan's only fighter leaves the arena, Then the war goes to the other a minute later and both clans are free
            war.leave(foe, false)
            assertFalse(war.ended)
            until((ClanWarsActivityPlugin.ABANDON_SECONDS * 1000L / core.ServerConstants.TICK_MS).toInt() + 5, "the abandoned war ends") { war.ended }
            assertNull(me.communication.clan.clanWar)
            assertNull(foe.communication.clan.clanWar)
        } }
    }
}
