package content

import TestUtils
import content.minigame.dungeoneering.*
import content.minigame.dungeoneering.FloorMusic.Mood
import core.game.node.entity.player.link.music.MusicEntry
import core.game.node.entity.player.link.music.MusicPlayer
import core.game.node.item.Item
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File
import java.util.zip.ZipFile
import kotlin.random.Random

/**
 * Daemonheim's music (FloorMusic; the cache tool's DgMusic634.kt puts 634's tracks in the cache): each theme's ten battle
 * and sixteen calm tracks and each boss's own, in the cache and the music tab; a floor plays calm music in a clear room,
 * battle music where monsters guard, the boss's track in its room; the end screen plays Dungeon Defeated; the surface
 * plays Born to Do This.
 */
class DungeonMusicTest {
    companion object { init { Sweep.boot() } }

    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "server/tools/cache").isDirectory }
    private val all = FloorMusic.BATTLE.values.flatMap { it.toList() } + FloorMusic.CALM.values.flatMap { it.toList() } + FloorMusic.BOSS.values

    @Test fun every_theme_has_its_ten_battle_and_sixteen_calm_tracks_and_every_boss_its_own() {
        for (t in Theme.values()) {
            assertEquals(10, FloorMusic.BATTLE.getValue(t).toSet().size, "$t battle")
            assertEquals(16, FloorMusic.CALM.getValue(t).toSet().size, "$t calm")
        }
        assertEquals(all.size, all.toSet().size, "a track in two sets")
        assertEquals(Boss.values().toSet(), FloorMusic.BOSS.keys)
        val music = File(repo, "server/tools/cache/rs634/music")
        val exported = (ZipFile("$music.zip").use { z -> z.entries().toList().map { it.name } } + File(music, "song").list().orEmpty().map { "song/$it" })
            .filter { it.startsWith("song/") }.map { it.removePrefix("song/").removeSuffix(".dat").toInt() }.toSet()
        assertEquals(emptyList<Int>(), (all + FloorMusic.DUNGEON_DEFEATED + FloorMusic.BORN_TO_DO_THIS).filter { it !in exported })
    }

    /** The battle and boss tracks and Born to Do This are the music tab's rows after 530's, unlocked through three new varps. */
    @Test fun the_music_tab_lists_the_battle_and_boss_tracks() {
        assertEquals("Glacialis I", MusicEntry.forId(832)?.name)
        assertEquals(647, MusicEntry.forId(832)?.index)
        assertEquals("Born to Do This", MusicEntry.forId(FloorMusic.BORN_TO_DO_THIS)?.name)
        for (song in FloorMusic.BATTLE.values.flatMap { it.toList() } + FloorMusic.BOSS.values) assertNotNull(MusicEntry.forId(song), "song $song")
        val ids = MusicPlayer::class.java.getDeclaredField("CONFIG_IDS").apply { isAccessible = true }.get(null) as IntArray
        assertTrue(ids.size * 32 > MusicEntry.getSongs().values.maxOf { it.index }, "every row has its varp bit")
    }

    @Test fun a_new_track_of_the_set_follows_the_last_and_calm_ones_are_named() {
        val rnd = Random(7)
        repeat(200) {
            val last = FloorMusic.BATTLE.getValue(Theme.OCCULT).random(rnd)
            val next = FloorMusic.pick(Theme.OCCULT, Mood.BATTLE, null, rnd, not = last)
            assertNotEquals(last, next); assertTrue(next in FloorMusic.BATTLE.getValue(Theme.OCCULT))
        }
        assertEquals(891, FloorMusic.pick(Theme.OCCULT, Mood.BOSS, Boss.GRAVECREEPER, rnd))
        assertEquals("Glacial I", FloorMusic.name(Theme.FROZEN, 836))
        assertEquals("Twisted XVI", FloorMusic.name(Theme.WARPED, 910))
        assertEquals("Occlude IX", FloorMusic.name(Theme.OCCULT, 871))
    }

    @Test fun a_floor_plays_calm_battle_and_boss_music_and_the_end_its_own() {
        val p = TestUtils.getMockPlayer("dgmusic")
        try {
            p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            val d = Dungeon(DungeonSettings(1, 1, DungeonSize.SMALL, 1), listOf(p), 1L).also { it.start() }
            fun state() = "at ${p.location}, room ${d.map.roomAt(p.location)} of start ${d.layout.start}, track ${p.musicPlayer.currentMusicId} " +
                "(playing ${p.musicPlayer.isPlaying}), set ${p.getAttribute("dg:music", "")}"
            TestUtils.advanceTicks(4, false)
            assertTrue(p.musicPlayer.currentMusicId in FloorMusic.CALM.getValue(d.theme), "the start room is calm: ${state()}")
            val guarded = d.layout.rooms.filter { it != d.layout.start && it != d.layout.boss }.firstOrNull { d.open(it); d.guardians(it) > 0 }
                ?: fail("no room with monsters")
            p.properties.teleportLocation = d.map.tile(guarded, 7, 7)
            TestUtils.advanceTicks(4, false)
            val battle = p.musicPlayer.currentMusicId
            assertTrue(battle in FloorMusic.BATTLE.getValue(d.theme), "monsters guard the room: ${state()}")
            assertTrue(p.musicPlayer.hasUnlocked(battle), "a battle track is unlocked as heard")
            d.open(d.layout.boss)
            p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2)
            TestUtils.advanceTicks(4, false)
            assertEquals(FloorMusic.BOSS.getValue(d.boss!!), p.musicPlayer.currentMusicId, "the boss's track: ${state()}")
            FloorMusic.ended(p)
            assertEquals(FloorMusic.DUNGEON_DEFEATED, p.musicPlayer.currentMusicId)
            assertTrue(p.musicPlayer.hasUnlocked(FloorMusic.BORN_TO_DO_THIS))
        } finally { Dungeon.of(p)?.leave(p, false); p.close() }
    }

    @Test fun battle_music_holds_through_a_fight_and_a_little_after_it() {
        val hold = FloorMusic.BATTLE_HOLD
        assertEquals(Mood.BATTLE, FloorMusic.held(Mood.CALM, Mood.BATTLE, lastFight = 100, now = 100 + hold - 1), "a step back into a cleared room")
        assertEquals(Mood.CALM, FloorMusic.held(Mood.CALM, Mood.BATTLE, lastFight = 100, now = 100 + hold), "quiet long enough")
        assertEquals(Mood.BATTLE, FloorMusic.held(Mood.BATTLE, Mood.CALM, lastFight = 0, now = 500), "monsters guard: at once")
        assertEquals(Mood.BOSS, FloorMusic.held(Mood.CALM, Mood.BOSS, lastFight = 100, now = 101))
        assertEquals(Mood.CALM, FloorMusic.held(Mood.CALM, Mood.CALM, lastFight = 100, now = 101))
    }

    @Test fun a_set_plays_every_track_once_before_any_again_and_never_one_twice_running() {
        val p = TestUtils.getMockPlayer("dgmusicbag")
        try {
            val rnd = Random(7)
            for (theme in Theme.values()) for (mood in listOf(Mood.BATTLE, Mood.CALM)) {
                val set = (if (mood == Mood.BATTLE) FloorMusic.BATTLE else FloorMusic.CALM).getValue(theme).toSet()
                var last = -1
                repeat(4) { turn ->
                    val heard = List(set.size) { FloorMusic.draw(p, theme, mood, null, rnd, last).also { assertNotEquals(last, it, "$theme $mood twice running"); last = it } }
                    assertEquals(set, heard.toSet(), "$theme $mood turn $turn: each once")
                }
            }
        } finally { p.close() }
    }

    @Test fun daemonheims_surface_plays_born_to_do_this() {
        for (region in listOf(13625, 13626, 13627, 13881, 13882, 13883, 14137, 14138))
            assertEquals(FloorMusic.BORN_TO_DO_THIS, RegionManager.forId(region).music, "region $region")
    }
}
