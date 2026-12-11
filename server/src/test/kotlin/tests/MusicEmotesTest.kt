package tests

import TestUtils
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.item.Item
import content.event.holiday.Holiday
import content.event.holiday.HolidayUnlocks
import content.system.MusicUnlocks
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.io.FileReader
import java.time.LocalDate

/** Board items x-music-gaps and x-emotes-no-unlock: region music, track and holiday emote unlock paths. */
class MusicEmotesTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test
    fun `every region has one track and the filled squares are there`() {
        val rows = JSONParser().parse(FileReader(File("data/configs/music_regions.json"))) as JSONArray
        val regions = rows.map { (it as JSONObject)["region"].toString().toInt() }
        assertEquals(regions.size, regions.toSet().size, "a region listed twice plays whichever loads last")
        assertTrue(14390 in regions, "Morytania south of Canifis (wiki track map)")
        assertTrue(12847 in regions, "the desert south of Al Kharid")
    }

    @Test
    fun `area tracks unlock on entering without a region of their own`() {
        val p = TestUtils.getMockPlayer("music-area")
        MusicUnlocks.enter(p, 12854)
        assertTrue(p.musicPlayer.hasUnlocked(567), "Dream Theatre in Varrock Palace")
        assertTrue(p.musicPlayer.hasUnlocked(566), "Zombie Invasion")
        MusicUnlocks.login(p)
        for (id in MusicUnlocks.AUTOMATIC) assertTrue(p.musicPlayer.hasUnlocked(id), "automatic track $id")
    }

    /** Tutorial Island unlocks none of them: they come as it ends. */
    @Test
    fun `automatic tracks wait for the end of Tutorial Island`() {
        val p = TestUtils.getMockPlayer("music-tutorial")
        p.flagTutComplete(false)
        MusicUnlocks.login(p)
        for (id in MusicUnlocks.AUTOMATIC) assertFalse(p.musicPlayer.hasUnlocked(id), "automatic track $id on the island")
        p.flagTutComplete(true)
        MusicUnlocks.login(p)
        for (id in MusicUnlocks.AUTOMATIC) assertTrue(p.musicPlayer.hasUnlocked(id), "automatic track $id off it")
    }

    @Test
    fun `an earned holiday event teaches its emote and owes its tracks`() {
        val p = TestUtils.getMockPlayer("emote-holiday")
        assertFalse(p.emoteManager.isUnlocked(Emotes.SCARED))
        Holiday.earn(p, 6722) // zombie head: Halloween 2005
        assertTrue(p.emoteManager.isUnlocked(Emotes.SCARED))
        Holiday.earn(p, 14595) // Santa costume: Christmas 2008
        assertTrue(p.emoteManager.isUnlocked(Emotes.FREEZE))
        assertTrue(593 in HolidayUnlocks.tracksOwed(p), "The Dance of the Snow Queen")
    }

    @Test
    fun `a zombie costume piece teaches the zombie emotes on the click`() {
        val p = TestUtils.getMockPlayer("emote-zombie")
        assertFalse(Emotes.ZOMBIE_WALK in HolidayUnlocks.emotesOwed(p))
        p.inventory.add(Item(7594))
        HolidayUnlocks.claim(p, Emotes.ZOMBIE_WALK)
        assertTrue(p.emoteManager.isUnlocked(Emotes.ZOMBIE_WALK))
    }

    @Test
    fun `Diango teaches Give Thanks only at Thanksgiving`() {
        val p = TestUtils.getMockPlayer("emote-thanks")
        HolidayUnlocks.diango(p, LocalDate.of(2026, 11, 10))
        assertFalse(p.emoteManager.isUnlocked(Emotes.GIVE_THANKS))
        HolidayUnlocks.diango(p, LocalDate.of(2026, 11, 26))
        assertTrue(p.emoteManager.isUnlocked(Emotes.GIVE_THANKS))
    }
}
