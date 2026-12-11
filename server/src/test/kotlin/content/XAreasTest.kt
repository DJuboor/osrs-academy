package content

import TestUtils
import content.area.gnomestronghold.GrandTreeTownsfolk
import content.area.apeatoll.ApeAtollDungeon
import content.area.apeatoll.ApeAtollDungeonListeners
import content.area.keldagrim.KeldagrimTownsfolk
import content.quest.landofthegoblins.LandOfTheGoblins
import content.area.morytania.MosLeHarmlessTownsfolk
import content.area.morytania.PirateDialogue
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The mute towns' talkers and the Ape Atoll dungeon's hazards (branch x-areas). */
class XAreasTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            KeldagrimTownsfolk().defineListeners()
            GrandTreeTownsfolk().defineListeners()
            MosLeHarmlessTownsfolk().defineListeners()
            ApeAtollDungeonListeners().defineListeners()
        }
    }

    @Test
    fun only_the_four_minitask_shopkeepers_answer_through_the_hook() {
        TestUtils.getMockPlayer("xa-keld").use { p ->
            assertFalse(KeldagrimTownsfolk.answer(p, NPC(KeldagrimTownsfolk.WEMUND)))
            assertFalse(KeldagrimTownsfolk.answer(p, NPC(KeldagrimTownsfolk.MYNDILL)))
        }
    }

    @Test
    fun a_gnome_with_no_delivery_owed_just_talks() {
        TestUtils.getMockPlayer("xa-gnome").use { p ->
            assertFalse(GrandTreeTownsfolk.delivery(p, NPC(GrandTreeTownsfolk.PERRDUR)))
        }
    }

    @Test
    fun the_pirates_have_all_thirty_greetings() {
        assertEquals(30, PirateDialogue.LINES.size)
    }

    @Test
    fun every_cache_spike_is_a_trap_and_inside_the_dungeon() {
        assertEquals(61, ApeAtollDungeon.SPIKES.size)
        assertTrue(Location(2691, 9115, 0) in ApeAtollDungeon.SPIKES)
        for (s in ApeAtollDungeon.SPIKES) assertTrue(ApeAtollDungeon.inside(s), "$s")
        for (r in ApeAtollDungeon.ROCK_TILES) assertTrue(ApeAtollDungeon.inside(r), "$r")
        assertFalse(ApeAtollDungeon.inside(Location(2764, 2703, 0)))
    }

    @Test
    fun spikes_and_rocks_never_hit_for_nothing() {
        TestUtils.getMockPlayer("xa-hp").use { p ->
            assertTrue(ApeAtollDungeon.share(p, 7.5) >= 1)
        }
    }

    @Test
    fun the_temple_goblins_include_the_ones_that_were_mute() {
        assertTrue(6405 in LandOfTheGoblins.TEMPLE_GOBLINS)
        assertTrue(6467 in LandOfTheGoblins.TEMPLE_GOBLINS)
    }
}
