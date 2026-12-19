package content

import TestUtils
import core.game.node.entity.player.link.music.MusicEntry
import core.game.node.entity.player.link.music.MusicPlayer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * An area's music changes as OSRS's does (MusicPlayer.playArea): the first track after login plays at once; a new
 * area's track takes over only after the player has stayed AREA_HOLD_TICKS in it, so walking back and forth over a
 * border changes nothing; a track that ended rests REST_TICKS before it plays again; a track played on purpose (a
 * quest, the music tab) still plays at once.
 */
class MusicAreaTest {
    companion object { init { Sweep.boot() } }

    private val songs = MusicEntry.getSongs().values.filter { it.name.isNotBlank() && it.id != MusicPlayer.DEFAULT_MUSIC_ID }.sortedBy { it.id }
    private val a = songs[0]
    private val b = songs[1]

    /** [n] ticks of the world, the player's music clock with them. */
    private fun ticks(p: core.game.node.entity.player.Player, n: Int) = repeat(n) { TestUtils.advanceTicks(1, true); p.musicPlayer.tick() }

    @Test fun the_first_track_plays_at_once_and_a_new_area_takes_over_after_its_hold() {
        val p = TestUtils.getMockPlayer("musicarea1")
        try {
            val mp = p.musicPlayer
            ticks(p, 3) // the mock player's first steps into the world (its region's music) settle
            assertEquals(MusicPlayer.DEFAULT_MUSIC_ID, mp.currentMusicId, "the first track after login plays at once")
            assertTrue(mp.isPlaying)
            mp.playArea(a); ticks(p, MusicPlayer.AREA_HOLD_TICKS + 1)
            assertEquals(a.id, mp.currentMusicId)
            mp.playArea(b)
            ticks(p, MusicPlayer.AREA_HOLD_TICKS - 2)
            mp.playArea(b) // a step further into b's area
            assertEquals(a.id, mp.currentMusicId, "not yet: the hold")
            ticks(p, 2)
            assertEquals(b.id, mp.currentMusicId, "b's area's track after the hold")
        } finally { p.close() }
    }

    @Test fun walking_back_and_forth_over_a_border_keeps_the_music() {
        val p = TestUtils.getMockPlayer("musicarea2")
        try {
            val mp = p.musicPlayer
            ticks(p, 3) // the mock player's first steps into the world (its region's music) settle
            mp.play(a)
            repeat(10) {
                mp.playArea(b); ticks(p, 2)
                mp.playArea(a); ticks(p, 2)
            }
            assertEquals(a.id, mp.currentMusicId, "never long enough over the border to change")
        } finally { p.close() }
    }

    @Test fun a_track_that_ended_rests_before_it_plays_again() {
        val p = TestUtils.getMockPlayer("musicarea3")
        try {
            val mp = p.musicPlayer
            ticks(p, 3) // the mock player's first steps into the world (its region's music) settle
            mp.play(a)
            mp.isPlaying = false // the client's "track finished"
            mp.playArea(a) // a step in the same area
            ticks(p, MusicPlayer.REST_TICKS - 2)
            assertFalse(mp.isPlaying, "resting")
            ticks(p, 3)
            assertTrue(mp.isPlaying, "the area's track again")
            assertEquals(a.id, mp.currentMusicId)
        } finally { p.close() }
    }

    @Test fun a_track_played_on_purpose_plays_at_once_and_areas_stay_out_while_off() {
        val p = TestUtils.getMockPlayer("musicarea4")
        try {
            val mp = p.musicPlayer
            ticks(p, 3) // the mock player's first steps into the world (its region's music) settle
            mp.play(a)
            mp.play(b)
            assertEquals(b.id, mp.currentMusicId, "a quest's or the music tab's track at once")
            mp.setAreaMusicOff(true)
            mp.playArea(a); ticks(p, MusicPlayer.AREA_HOLD_TICKS + 1)
            assertEquals(b.id, mp.currentMusicId, "no area music while a minigame picks its own")
            mp.setAreaMusicOff(false)
            mp.playArea(a); ticks(p, MusicPlayer.AREA_HOLD_TICKS + 1)
            assertEquals(a.id, mp.currentMusicId)
        } finally { p.close() }
    }
}
