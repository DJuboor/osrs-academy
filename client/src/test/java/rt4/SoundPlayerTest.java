package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SoundPlayerTest {
	/** Drop all asks for the drop sound once an item: it plays once, and again when asked for later. */
	@Test
	public void theSameSoundAtTheSameMomentPlaysOnce() {
		int volume = Preferences.soundEffectVolume, loop = client.loop;
		try {
			Preferences.soundEffectVolume = 127;
			SoundPlayer.size = 0;
			client.loop = 1000;
			for (int i = 0; i < 28; i++) {
				SoundPlayer.play(1, 2739, 0);
			}
			assertEquals("28 drops, one sound", 1, SoundPlayer.size);
			SoundPlayer.play(1, 2739, 20);
			assertEquals("a second hit's later sound still plays", 2, SoundPlayer.size);
			SoundPlayer.play(1, 2740, 0);
			assertEquals("another sound still plays", 3, SoundPlayer.size);
			client.loop = 1060;
			SoundPlayer.play(1, 2739, 0);
			assertEquals("two ticks on it plays again", 4, SoundPlayer.size);
		} finally {
			Preferences.soundEffectVolume = volume;
			client.loop = loop;
			SoundPlayer.size = 0;
		}
	}
}
