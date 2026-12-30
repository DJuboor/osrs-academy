package rt4;

import org.openrs2.deob.annotation.OriginalArg;
import org.openrs2.deob.annotation.OriginalMember;

public class MusicPlayer {
	@OriginalMember(owner = "client!s", name = "c", descriptor = "I")
	public static int groupId = -1;
	@OriginalMember(owner = "client!uf", name = "m", descriptor = "I")
	public static int titleSong;

	@OriginalMember(owner = "client!li", name = "a", descriptor = "(ZI)V")
	public static void playSong(@OriginalArg(1) int songId) {
		if (songId == -1 && !MidiPlayer.jingle) {
			MidiPlayer.stop();
		} else if (songId != -1 && (groupId != songId || !MidiPlayer.isPlaying()) && Preferences.musicVolume != 0 && !MidiPlayer.jingle) {
			MidiPlayer.playFadeOut(songId, client.js5Archive6, Preferences.musicVolume);
		}
		groupId = songId;
	}

	@OriginalMember(owner = "client!wj", name = "a", descriptor = "(IIB)V")
	public static void playJingle(@OriginalArg(0) int length, @OriginalArg(1) int jingleGroupId) {
		if (Preferences.musicVolume != 0 && jingleGroupId != -1 && client.js5Archive11.getGroupCapacity(jingleGroupId) != 0) { // academy: one this client's cache has not would hold the music for good
			AcademyJingle.play(client.js5Archive11, jingleGroupId, Preferences.musicVolume); // academy: over the music, which waits (was MidiPlayer.playImmediate)
			MidiPlayer.jingle = true;
		}
	}

	/** academy: the first number of a jingle's packet when the jingle is a sound effect (the server's MusicPacket); 255 otherwise, which 530 never read. */
	public static final int AS_EFFECT = 0;

	/** academy: a jingle that goes by the sound effects' volume, not the music's: a level up's, where the world says so (world.level_up_sound_effect). */
	public static void playEffectJingle(int jingleGroupId) {
		if (Preferences.soundEffectVolume != 0 && jingleGroupId != -1 && client.js5Archive11.getGroupCapacity(jingleGroupId) != 0) {
			AcademyJingle.playAsEffect(client.js5Archive11, jingleGroupId, Preferences.soundEffectVolume);
			MidiPlayer.jingle = true;
		}
	}
}
