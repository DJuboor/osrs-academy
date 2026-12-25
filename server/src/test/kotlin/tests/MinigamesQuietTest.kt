package tests

import content.event.holiday.Presents
import content.event.holiday.Seasons
import content.event.random.RandomEventPlaces
import content.event.random.RandomEvents
import content.minigame.Minigames
import content.minigame.greatorbproject.OrbProjUtils
import core.ServerConstants
import core.api.*
import core.game.event.XPGainEvent
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.worldevents.holiday.HolidayRandomEventNPC
import core.game.worldevents.holiday.HolidayRandoms
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** No random event, holiday visitor or Christmas present in a minigame; elsewhere they come as before. */
class MinigamesQuietTest {
    companion object { init { content.Sweep.boot() } } // every zone as a server registers it

    private val field = Location(3255, 3290, 0) // the cows east of Lumbridge

    /** A tile in every minigame with no instance of its own. */
    private val tiles = mapOf(
        "Barbarian Assault's lobby" to Location(2593, 5262, 0),
        "Barrows, the tunnels" to Location(3551, 9694, 0),
        "Blast Furnace" to Location(1945, 4960, 0),
        "Bounty Hunter" to Location(2780, 5700, 0),
        "Brimhaven Agility Arena" to Location(2783, 9568, 3),
        "Burthorpe Games Room" to Location(2207, 4938, 0),
        "Castle Wars" to Location(2400, 3104, 0),
        "Clan Wars, the hall" to Location(3270, 3684, 0),
        "Clan Wars, free for all" to Location(2815, 5560, 0),
        "Duel Arena" to Location(3345, 3251, 0),
        "Fight Pits" to Location(2399, 5150, 0),
        "Fishing Trawler, the pier" to Location(2672, 3170, 0),
        "Fist of Guthix, the lobby" to Location(1700, 5600, 0),
        "Gnome Ball" to Location(2395, 3488, 0),
        "Gnome Restaurant" to Location(2448, 3503, 1),
        "Mage Arena" to Location(3105, 3934, 0),
        "Mage Training Arena, enchanting" to Location(3363, 9640, 0),
        "Mage Training Arena, alchemy" to Location(3365, 9640, 2),
        "Mage Training Arena, graveyard" to Location(3363, 9640, 1),
        "Pest Control, the outpost" to Location(2657, 2645, 0),
        "Pest Control, a lander" to Location(2661, 2640, 0),
        "Puro-Puro" to Location(2590, 4320, 0),
        "Pyramid Plunder" to Location(1927, 4477, 0),
        "Ranging Guild targets" to Location(2672, 3418, 0),
        "Rat Pits" to Location(2908, 5086, 0),
        "Rogues' Den maze" to Location(3000, 5050, 1),
        "Shades of Mort'ton, the temple" to Location(3505, 3315, 0),
        "Shades of Mort'ton, the catacombs" to Location(3493, 9725, 0),
        "Shades of Mort'ton, the town" to Location(3490, 3290, 0),
        "Sorceress's Garden" to Location(2912, 5475, 0),
        "Soul Wars, the camp" to Location(1890, 3177, 0),
        "Soul Wars" to Location(1886, 3231, 0),
        "Stealing Creation, a pen" to Location(3127, 3624, 0),
        "Tai Bwo Wannai Cleanup" to Location(2800, 3080, 0),
        "Tears of Guthix" to Location(3257, 9517, 2),
        "Trouble Brewing" to Location(3815, 2975, 0),
        "Vinesweeper" to Location(1630, 4700, 0),
        "Warriors' Guild, the dummies" to Location(2857, 3551, 0),
        "Warriors' Guild, the cyclopes" to Location(2850, 3540, 2),
        "Werewolf Skullball" to Location(3560, 9890, 0),
    )

    @BeforeEach fun on() { ServerConstants.HOLIDAY_SEASONS = true; Seasons.day = LocalDate.of(2026, 12, 25) }
    @AfterEach fun off() { ServerConstants.HOLIDAY_SEASONS = false; Seasons.day = null }

    /** Stands [p] at [l] with no zone's own entry run (a waiting room dresses who enters it). */
    private fun stand(p: Player, l: Location) {
        val region = RegionManager.forId(l.regionId)
        Region.load(region)
        p.location = l
        p.zoneMonitor.zones.clear()
        p.zoneMonitor.zones.addAll(region.regionZones.filter { it.borders.insideBorder(l) })
    }
    private fun person(name: String) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also { setAttribute(it, "tutorial:complete", true) }
    private fun event(p: Player): Boolean {
        AntiMacro().also { it.nextRandom = RandomEvents.GENIE }.run(p)
        val npc = AntiMacro.getEventNpc(p)
        npc?.terminate(); npc?.clear(); p.removeAttribute(AntiMacro.EVENT_NPC)
        return npc != null
    }
    private fun visitor(p: Player): Boolean {
        HolidayRandoms().run(p)
        val npc = getAttribute<HolidayRandomEventNPC?>(p, HolidayRandoms.EVENT_NPC, null)
        npc?.terminate(); p.removeAttribute(HolidayRandoms.EVENT_NPC)
        return npc != null
    }
    private fun train(p: Player, minutes: Int = 6) = repeat(minutes) { Seasons.xpHook.process(p, XPGainEvent(Skills.COOKING, 500.0)); Presents.settle(p) }

    @Test fun noMinigameHasAnEventAVisitorOrAPresent() {
        val wrong = ArrayList<String>()
        person("mq-all").use { p ->
            for ((name, l) in tiles) {
                stand(p, l)
                if (!Minigames.at(p)) { wrong.add("$name is no minigame's place, zones ${p.zoneMonitor.zones.map { it.zone.name }}"); continue }
                if (!RandomEventPlaces.walkedInto(p)) wrong.add("$name: an event follows in")
                if (event(p)) wrong.add("$name: a random event")
                if (visitor(p)) wrong.add("$name: a holiday visitor")
                train(p, 20)
                if (Presents.state(p).let { it.today.sum() + it.minutes.sum() + it.waiting.sum() } > 0) wrong.add("$name: a present")
            }
            assertEquals(emptyList<String>(), wrong)
            stand(p, field)
            assertFalse(Minigames.at(p))
            assertTrue(event(p), "no event in the field"); assertTrue(visitor(p), "no visitor in the field")
            train(p)
            assertTrue(amountInInventory(p, 6199) > 0, "no present in the field")
        }
    }

    @Test fun ordinaryTrainingPlacesStillGivePresents() {
        person("mq-out").use { p ->
            for (l in listOf(Location(3185, 3440, 0), Location(2480, 3437, 0), Location(3087, 3233, 0), Location(3528, 9890, 0),
                Location(1696, 5463, 2), Location(2842, 4834, 0), Location(3496, 3480, 0), Location(2440, 5170, 0))) {
                stand(p, l); assertFalse(Minigames.at(p), "$l, zones ${p.zoneMonitor.zones.map { it.zone.name }}")
            }
        }
    }

    // the zones an instance is given have no fixed tile: they are known by their class
    @Test fun instancedMinigamesAreKnownByTheirZones() {
        val zones = listOf(content.minigame.inferno.Inferno.ArenaZone, content.minigame.riseofthesix.RiseOfTheSix.ArenaZone,
            content.minigame.riseofthesix.RiseOfTheSix.TunnelZone, content.minigame.templetrekking.TrekZone, content.minigame.fistofguthix.FogMatch.Arena,
            content.area.tzhaar.TzhaarFightCavesPlugin())
        for (z in zones) assertTrue(Minigames.zone(z as MapZone), z.name)
        assertFalse(Minigames.zone(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance()))
    }

    @Test fun aPresentEarnedBeforeGoingInWaitsOutside() {
        person("mq-wait").use { p ->
            stand(p, field)
            Presents.state(p).waiting[0] = 1
            Seasons.xpHook.process(p, XPGainEvent(Skills.COOKING, 1.0))
            stand(p, tiles.getValue("Pyramid Plunder"))
            Presents.settle(p); train(p)
            assertEquals(0, amountInInventory(p, 6199)); assertEquals(1, Presents.state(p).waiting[0])
            stand(p, field)
            Seasons.xpHook.process(p, XPGainEvent(Skills.COOKING, 1.0)); Presents.settle(p)
            assertEquals(1, amountInInventory(p, 6199))
        }
    }

    @Test fun aMinigamesExperienceElsewhereNeverCounts() {
        person("mq-paid").use { p ->
            stand(p, field)
            p.hook(Event.XpGained, Seasons.xpHook)
            Minigames.paying(p) { p.skills.addExperience(Skills.COOKING, 500.0) }
            assertEquals(0.0, Presents.state(p).skilling)
            p.skills.addExperience(Skills.COOKING, 500.0)
            assertTrue(Presents.state(p).skilling > 0.0)
            // the runecrafting altars are the Great Orb Project's only for its players
            stand(p, Location(2842, 4834, 0))
            assertFalse(Minigames.at(p))
            setAttribute(p, OrbProjUtils.ATTR_GOP_TEAM, "team")
            assertTrue(Minigames.at(p))
        }
    }

    @Test fun anEventFollowingAPlayerIntoAMinigameLeaves() {
        person("mq-follow").use { p ->
            stand(p, field)
            AntiMacro().also { it.nextRandom = RandomEvents.GENIE }.run(p)
            val npc = AntiMacro.getEventNpc(p)
            assertNotNull(npc)
            stand(p, tiles.getValue("Warriors' Guild, the dummies"))
            npc!!.location = p.location.transform(1, 0, 0)
            npc.tick()
            assertTrue(npc.finalized)
            npc.clear()
            // nor by an All Fired Up beacon, where training still brings presents
            stand(p, Location(2966, 3514, 0))
            assertFalse(event(p)); assertFalse(Minigames.at(p))
        }
    }
}
