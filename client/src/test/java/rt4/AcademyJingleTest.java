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

	@Test
	public void turning_the_music_off_ends_a_jingle_and_frees_the_music() {
		AcademyJingle.play(null, 9, 200);
		assertTrue(AcademyJingle.isPaused());
		AcademyJingle.stop();
		assertFalse(AcademyJingle.isPaused());
		assertTrue(AcademyJingle.done());
	}
}
