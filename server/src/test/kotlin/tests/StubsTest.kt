package tests

import TestUtils
import content.data.Quests
import content.interfaces.FairyRing
import content.skill.slayer.Master
import content.area.yanille.YanilleAgilityDungeonListeners
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import content.stubs.DefaultTalk
import content.stubs.EverydayStubs
import content.stubs.GenericContainers
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class StubsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun aChestOpensToTheCachesOpenModelAndShutsBack() {
        Assertions.assertEquals(378, GenericContainers.swap(375, "open"), "the town chest of 2009")
        Assertions.assertEquals(375, GenericContainers.swap(378, "shut"))
        Assertions.assertEquals(12452, GenericContainers.swap(12451, "open"), "the open model is the next id")
        Assertions.assertEquals(2360, GenericContainers.swap(2361, "open"), "or the one before")
        Assertions.assertEquals(-1, GenericContainers.swap(25793, "open"), "no pair: searched where it stands")
    }

    @Test fun everyTalkToHasAnAnswerForWhatTheNpcIs() {
        Assertions.assertEquals(DefaultTalk.Kind.GUARD, DefaultTalk.kind("Tower guard", 0))
        Assertions.assertEquals(DefaultTalk.Kind.CAVE_GOBLIN, DefaultTalk.kind("Cave goblin miner", 0))
        Assertions.assertEquals(DefaultTalk.Kind.GOBLIN, DefaultTalk.kind("Goblin", 0))
        Assertions.assertEquals(DefaultTalk.Kind.DWARF, DefaultTalk.kind("Vigr", 11679), "Keldagrim's people are dwarves whatever their names")
        Assertions.assertEquals(DefaultTalk.Kind.CITIZEN, DefaultTalk.kind("Vigr", 12850))
        Assertions.assertEquals(DefaultTalk.Kind.SILENT, DefaultTalk.kind("null", 0))
        for (kind in DefaultTalk.Kind.values()) {
            if (kind != DefaultTalk.Kind.ANIMAL && kind != DefaultTalk.Kind.SILENT) Assertions.assertTrue(kind.lines.isNotEmpty(), "$kind has lines")
        }
    }

    @Test fun aDungeonStairFindsItsSurfaceTwinUpToTenTilesOff() {
        val down = ClimbActionHandler.getLadder(Scenery(41425, Location.create(2724, 3374, 0)), true)
        Assertions.assertEquals(32048, down?.id, "Legends' Guild basement")
        val up = ClimbActionHandler.getLadder(Scenery(32048, Location.create(2717, 9773, 0)), false)
        Assertions.assertEquals(41425, up?.id)
    }

    @Test fun slayerMastersAskForTheirQuests() {
        val player = TestUtils.getMockPlayer("stubsmasters")
        Assertions.assertEquals(Quests.LOST_CITY, Master.CHAELDAR.questGate(player))
        Assertions.assertEquals(Quests.SHILO_VILLAGE, Master.DURADEL.questGate(player))
        Assertions.assertNull(Master.TURAEL.questGate(player))
        Assertions.assertFalse(Master.CHAELDAR.hasRequirements(player))
        Assertions.assertTrue(Master.DURADEL.refusal(player).contains("Shilo Village"))
    }

    @Test fun theMissingFairyRingCodesLead() {
        Assertions.assertEquals(Location.create(3501, 9821, 3), FairyRing.DLS.tile)
        Assertions.assertEquals(Location.create(2650, 4730, 0), FairyRing.BJR.tile)
        Assertions.assertEquals(FairyRing.values().size - 1, FairyRing.DLS.ordinal, "appended, so saved travel logs keep their meaning")
    }

    @Test fun gangplanksCrossBetweenDockAndDeck() {
        Assertions.assertEquals(1, EverydayStubs.GANGPLANKS.getValue(11211).z, "boarding lands on deck")
        Assertions.assertEquals(0, EverydayStubs.GANGPLANKS.getValue(11210).z, "leaving lands on the dock")
    }

    @Test fun theSailorsTakeAFremennikBetweenRellekkaAndMiscellania() {
        val travel = InteractionListeners.get(1304, IntType.NPC.ordinal, "travel") ?: run { EverydayStubs().defineListeners(); InteractionListeners.get(1304, IntType.NPC.ordinal, "travel")!! }
        TestUtils.getMockPlayer("stubssailor").use { p ->
            for ((sailor, trip) in EverydayStubs.MISCELLANIA_SAILORS) {
                val there = core.game.node.entity.npc.NPC(sailor, p.location)
                val from = p.location
                p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_FREMENNIK_TRIALS), 0)
                travel.invoke(p, there); TestUtils.advanceTicks(8, false)
                Assertions.assertEquals(from, p.location, "an outerlander stays")
                p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_FREMENNIK_TRIALS), 100)
                travel.invoke(p, there); TestUtils.advanceTicks(8, false)
                Assertions.assertEquals(trip.second, p.location)
                Assertions.assertTrue(RegionManager.isTeleportPermitted(trip.second), "${trip.first}'s dock can be stood on")
            }
        }
    }

    @Test fun aCartRideOpensItsConductorsDialogueWithoutAStackTrace() {
        // Ride on a cart printed a NullPointerException each time (its conductor stood nowhere)
        if (InteractionListeners.get(7029, IntType.SCENERY.ordinal, "ride") == null) EverydayStubs().defineListeners()
        TestUtils.getMockPlayer("stubscart").use { p ->
            val err = java.io.ByteArrayOutputStream()
            val was = System.err
            System.setErr(java.io.PrintStream(err, true))
            try {
                InteractionListeners.get(7029, IntType.SCENERY.ordinal, "ride")!!.invoke(p, Scenery(7029, p.location.transform(1, 0, 0)))
            } finally {
                System.setErr(was)
            }
            Assertions.assertFalse(err.toString().contains("NullPointerException"), err.toString().take(300))
        }
    }

    @Test fun anOpenTownChestShuts() {
        if (InteractionListeners.get(378, IntType.SCENERY.ordinal, "shut") == null) YanilleAgilityDungeonListeners().defineListeners()
        TestUtils.getMockPlayer("stubschest").use { p ->
            val at = Location.create(3096, 3266, 0) // Draynor: a closed chest (375) of the map
            GenericContainers.handle(p, RegionManager.getObject(at.x, at.y, 0, 375)!!, "open")
            val open = RegionManager.getObject(at.x, at.y, 0, 378)!!
            InteractionListeners.get(378, IntType.SCENERY.ordinal, "shut")!!.invoke(p, open)
            Assertions.assertNotNull(RegionManager.getObject(at.x, at.y, 0, 375), "the Yanille dungeon's handler for its own 378 no longer swallows the option everywhere")
        }
    }
}
