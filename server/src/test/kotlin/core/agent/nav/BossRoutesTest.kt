package core.agent.nav

import TestUtils
import content.data.Quests
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.nav.Caps
import platform.agent.nav.Leg
import platform.agent.nav.Nav
import platform.agent.nav.Plan
import platform.agent.nav.PlayerView
import platform.agent.nav.key
import platform.rl.Boss

/**
 * The Group Finder's boss rooms are planned to from the towns a player sets out from: Lumbridge (the world's home) and
 * Edgeville. The traveller is a seasoned player (99s, every quest done, the God Wars hole's rope tied, and what the
 * crossings on the way ask for: a rope, climbing boots, a grapple and crossbow, a blade for the webs). The cap is travel_to's, counted in tiles only.
 */
class BossRoutesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            Nav.init()
        }

        val LUMBRIDGE = Location(3222, 3218, 0)
        val EDGEVILLE = Location(3087, 3495, 0)

        fun seasoned(quests: Map<Quests, Int> = Quests.values().associateWith { 100 }) = PlayerView(IntArray(24) { 99 }, quests, 1_000_000,
            setOf(Items.HAMMER_2347, Items.ROPE_954, Items.MITH_GRAPPLE_9419, Items.RUNE_CROSSBOW_9185, Items.LIT_TORCH_594, Items.CLIMBING_BOOTS_3105), true,
            varbits = mapOf(3932 to 1, 3936 to 1), blade = true)
    }

    private fun plan(from: Location, to: Location, view: PlayerView, reach: Int = 0): Plan =
        Nav.planner!!.plan(from.key(), to.key(), reach, view, emptySet(), Caps(millis = 600_000))

    private fun reaches(name: String, to: Location, view: PlayerView = seasoned(), reach: Int = 0) {
        for (from in listOf(LUMBRIDGE, EDGEVILLE)) {
            val p = plan(from, to, view, reach)
            println("nav: $name from $from: $p ${p.legs?.filterIsInstance<Leg.Cross>()?.map { it.edge.name }}")
            assertTrue(p.found, "$name from $from: $p")
        }
    }

    /** On the tile outside a God Wars chamber's door, where a death's grave lies and a Group Finder member waits (RlMembers.waitAt). */
    private fun gwd(name: String, g: Boss.General) = reaches(name, content.area.trollheim.GodwarsMapzone.outsideChamber(g.centre)!!)

    @Test fun corporealBeastsLairWithSummersEnd() = reaches("Corporeal Beast", Boss.CORP.start)

    @Test fun corporealBeastsLairWithoutSummersEndNamesTheQuest() {
        val view = seasoned(Quests.values().associateWith { if (it == Quests.SUMMERS_END) 0 else 100 })
        // the cave's first room is open to anyone; the passage into the lair asks for Summer's End
        reaches("the Corporeal Beast's cave", Location(2885, 4372, 2), view)
        for (from in listOf(LUMBRIDGE, EDGEVILLE)) {
            val p = plan(from, Boss.CORP.start, view)
            assertFalse(p.found, "$p")
            assertTrue(p.blockers == listOf(Quests.SUMMERS_END.questName), "from $from: ${p.reason}")
        }
    }

    @Test fun graardorsDoor() = gwd("General Graardor", Boss.GRAARDOR)
    @Test fun zilyanasDoor() = gwd("Commander Zilyana", Boss.ZILYANA)
    @Test fun krilsDoor() = gwd("K'ril Tsutsaroth", Boss.KRIL)
    @Test fun kreearrasDoor() = gwd("Kree'arra", Boss.KREEARRA)
    @Test fun kingBlackDragonsLair() = reaches("King Black Dragon", Boss.KBD.start)
    @Test fun kalphiteQueensLair() = reaches("Kalphite Queen", Boss.KQ.start)
    @Test fun theatreOfBloodsEntrance() = reaches("Theatre of Blood", content.minigame.theatreofblood.Lobby.OUTSIDE)
    @Test fun kalphiteKingsSpike() = reaches("Kalphite King", content.boss.kalphiteking.KalphiteKing.OUTSIDE)
    @Test fun dagannothKingsLairFromItsLadders() {
        // by Jarvald's boat to Waterbirth Island and into the dungeon's first cave (past its warning). The lair is the
        // ladders' down from the door-supports' side of the dungeon, which a trip does not reach on its own: the doors
        // out of the first cave open from the front only with something on both their pressure pads (WaterBirthDungeonZone)
        reaches("Waterbirth Island", Location(2544, 3759, 0))
        reaches("the Waterbirth Island dungeon's first cave", Location(2443, 10146, 0))
        val p = plan(Location(2545, 10143, 0), Boss.DKS.start, seasoned())
        assertTrue(p.found, "the ladders down to the Kings: $p")
    }
    @Test fun theSixsWell() = reaches("Rise of the Six", content.minigame.riseofthesix.RiseOfTheSix.OUTSIDE)
}
