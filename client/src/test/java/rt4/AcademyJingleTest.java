package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.zip.ZipFile;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Music changes as OSRS's do: a new track fades in (MidiPlayer.fadeIn), and a jingle plays over the music, which pauses
 * where it is and fades back in from there afterwards (AcademyJingle).
 */
public class AcademyJingleTest {
	private MidiPcmStream music;

	@Before
	public void setUp() {
		music = new MidiPcmStream();
		music.init();
		MidiPlayer.init(music, null, null, null);
		MidiPlayer.state = 0;
		MidiPlayer.jingle = false;
		AcademyJingle.mixer(music);
	}

	@After
	public void tearDown() {
		AcademyJingle.stop();
		MidiPlayer.fadeIn(-1);
		MidiPlayer.state = 0;
		MidiPlayer.jingle = false;
		MusicPlayer.groupId = -1;
	}

	/** A track Daemonheim plays (Adorned XIII, 23 s), as the client's own Song decodes it. */
	private static Song song() throws Exception {
		try (ZipFile music = new ZipFile("../server/tools/cache/rs634/music.zip")) {
			return new Song(new Buffer(music.getInputStream(music.getEntry("song/740.dat")).readAllBytes()));
		}
	}

	private static boolean inMixer(PcmStream mixer, PcmStream stream) {
		for (PcmStream s = mixer.firstSubStream(); s != null; s = mixer.nextSubStream()) {
			if (s == stream) {
				return true;
			}
		}
		return false;
	}

	@Test
	public void a_second_jingle_cannot_reuse_an_instrument_with_a_freed_sound_table() throws Exception {
		java.lang.reflect.Field stream = AcademyJingle.class.getDeclaredField("JINGLE");
		stream.setAccessible(true);
		MidiPcmStream jingle = (MidiPcmStream) stream.get(null);
		java.lang.reflect.Field field = MidiPcmStream.class.getDeclaredField("instrumentCache");
		field.setAccessible(true);
		HashTable programs = (HashTable) field.get(jingle);
		programs.put(new MidiInstrument(new byte[1024]), 1);
		jingle.releaseInstruments();
		assertTrue(programs.get(1) != null);
		AcademyJingle.play(null, 9, 200);
		assertTrue(programs.get(1) == null);
	}

	@Test
	public void a_track_fades_in_over_a_second_and_a_half() {
		music.setVolume(0);
		MidiPlayer.fadeIn(255);
		for (int i = 0; i < MidiPlayer.FADE_IN_CYCLES / 2; i++) {
			MidiPlayer.loop();
		}
		assertTrue("still rising: " + music.getVolume(), music.getVolume() > 0 && music.getVolume() < 255);
		for (int i = MidiPlayer.FADE_IN_CYCLES / 2; i < MidiPlayer.FADE_IN_CYCLES; i++) {
			MidiPlayer.loop();
		}
		assertEquals(255, music.getVolume());
		assertEquals(-1, MidiPlayer.getFadeInTarget());
	}

	@Test
	public void the_volume_set_during_a_fade_in_is_what_it_rises_to() {
		music.setVolume(0);
		MidiPlayer.fadeIn(255);
		MidiPlayer.loop();
		MidiPlayer.setVolume(100);
		for (int i = 0; i < 200; i++) {
			MidiPlayer.loop();
		}
		assertEquals(100, music.getVolume());
	}

	@Test
	public void a_jingle_pauses_the_music_which_fades_back_in_where_it_was() throws Exception {
		music.playSong(false, song());
		music.setVolume(200);
		assertTrue(music.isValid());
		MusicPlayer.groupId = 740;
		PcmStream mixer = AcademyJingle.mixer(music);
		assertTrue(inMixer(mixer, music));

		AcademyJingle.play(null, 9, 200); // a jingle with no archive: it fails to load, as one missing from the cache would
		assertTrue(AcademyJingle.isPaused());
		assertFalse("the paused music is out of the mix", inMixer(mixer, music));
		assertFalse(AcademyJingle.done());
		AcademyJingle.tick();
		assertTrue(AcademyJingle.done());

		AcademyJingle.resume(740, 200);
		assertFalse(AcademyJingle.isPaused());
		assertTrue(inMixer(mixer, music));
		assertTrue("the same track, where it paused", music.isValid());
		assertEquals(0, music.getVolume());
		assertEquals(200, MidiPlayer.getFadeInTarget());
	}

	@Test
	public void a_track_asked_for_during_the_jingle_starts_afresh_after_it() throws Exception {
		music.playSong(false, song());
		MusicPlayer.groupId = 740;
		AcademyJingle.mixer(music);
		AcademyJingle.play(null, 9, 200);
		AcademyJingle.tick();
		AcademyJingle.resume(76, 200);
		assertFalse(AcademyJingle.isPaused());
		assertFalse("the paused track is dropped", music.isValid());
		assertEquals(76, MidiPlayer.songGroupId);
		assertEquals(1, MidiPlayer.state); // loading the new track, which fades in
	}

	private static MidiPcmStream jingle() throws Exception {
		java.lang.reflect.Field stream = AcademyJingle.class.getDeclaredField("JINGLE");
		stream.setAccessible(true);
		return (MidiPcmStream) stream.get(null);
	}

	/** Starts [song] on the jingles' stream as tick() does once a jingle has loaded. */
	private static void started(Song song, int volume) throws Exception {
		java.lang.reflect.Field group = AcademyJingle.class.getDeclaredField("group");
		group.setAccessible(true);
		group.set(null, -1);
		jingle().setVolume(volume);
		jingle().playSong(false, song);
	}

	@Test
	public void a_level_up_as_a_sound_effect_is_as_loud_as_the_sound_effects() {
		assertEquals("full sound effects are as loud as full music", 255, AcademyJingle.effectVolume(127));
		assertEquals(0, AcademyJingle.effectVolume(0));
		assertTrue("the lowest step is still heard", AcademyJingle.effectVolume(1) > 0);
	}

	@Test
	public void with_the_music_off_a_level_up_plays_and_no_music_starts_after_it() throws Exception {
		int musicWas = Preferences.musicVolume;
		try {
			Preferences.musicVolume = 0;
			MusicPlayer.groupId = 740; // the area's track, asked for but not heard
			AcademyJingle.playAsEffect(null, 9, 127);
			MidiPlayer.jingle = true;
			started(song(), 255);
			SoundPlayer.loop();
			assertTrue("it plays on with the music at 0", MidiPlayer.jingle && jingle().isValid());
			jingle().reset(); // played out
			SoundPlayer.loop();
			assertFalse(MidiPlayer.jingle);
			assertFalse(AcademyJingle.isEffect());
			assertFalse("no music", MidiPlayer.isPlaying());
		} finally {
			Preferences.musicVolume = musicWas;
		}
	}

	@Test
	public void the_sound_effects_volume_moves_a_level_up_and_at_nothing_ends_it() throws Exception {
		AcademyJingle.playAsEffect(null, 9, 127);
		started(song(), 255);
		AcademyJingle.soundEffectVolumeSet(64);
		assertEquals(AcademyJingle.effectVolume(64), jingle().getVolume());
		assertFalse(AcademyJingle.done());
		AcademyJingle.soundEffectVolumeSet(0);
		assertTrue("over, so the music resumes", AcademyJingle.done());
	}

	@Test
	public void any_other_jingle_does_not_follow_the_sound_effects() throws Exception {
		AcademyJingle.playAsEffect(null, 28, 127);
		AcademyJingle.play(null, 9, 200); // a quest's end right after a level up
		assertFalse(AcademyJingle.isEffect());
		started(song(), 200);
		AcademyJingle.soundEffectVolumeSet(0);
		assertEquals(200, jingle().getVolume());
		assertFalse(AcademyJingle.done());
	}

	@Test
	public void turning_the_music_off_ends_a_jingle_and_frees_the_music() {
		AcademyJingle.play(null, 9, 200);
		assertTrue(AcademyJingle.isPaused());
		AcademyJingle.stop();
		assertFalse(AcademyJingle.isPaused());
		assertTrue(AcademyJingle.done());
	}
}
