package rt4;

import org.openrs2.deob.annotation.OriginalArg;
import org.openrs2.deob.annotation.OriginalMember;
import org.openrs2.deob.annotation.Pc;

public class MidiPlayer {
	@OriginalMember(owner = "client!le", name = "k", descriptor = "Z")
	public static boolean jingle = false;
	@OriginalMember(owner = "client!cb", name = "hb", descriptor = "Lclient!le;")
	public static SoundBank soundBank;
	@OriginalMember(owner = "client!bd", name = "i", descriptor = "I")
	public static int state = 0;
	@OriginalMember(owner = "client!uh", name = "P", descriptor = "Lclient!ve;")
	public static Js5 vorbisArchive;
	@OriginalMember(owner = "client!ui", name = "R", descriptor = "I")
	public static int volume;
	@OriginalMember(owner = "client!wi", name = "ab", descriptor = "I")
	public static int songGroupId;
	@OriginalMember(owner = "client!eg", name = "t", descriptor = "I")
	public static int volumeFadeRate;
	@OriginalMember(owner = "client!fl", name = "u", descriptor = "Z")
	public static boolean songLoop;
	@OriginalMember(owner = "client!rb", name = "f", descriptor = "Lclient!ve;")
	public static Js5 instrumentsArchive;
	@OriginalMember(owner = "client!gd", name = "m", descriptor = "Lclient!ve;")
	public static Js5 synthArchive;
	@OriginalMember(owner = "client!le", name = "c", descriptor = "Lclient!rf;")
	public static Song song;
	@OriginalMember(owner = "client!nj", name = "g", descriptor = "Lclient!ve;")
	public static Js5 songArchive;
	@OriginalMember(owner = "client!nj", name = "e", descriptor = "Lclient!va;")
	public static MidiPcmStream stream;
	@OriginalMember(owner = "client!sf", name = "j", descriptor = "I")
	public static int songFileId;

	/**
	 * academy: a new track fades in over about 1.5 seconds ([FADE_IN_CYCLES] logic cycles) rather than starting at full
	 * volume the moment the old one has faded out, as OSRS's music changes; [fadeInTarget] is the volume it rises to (-1:
	 * none), [fadeInNext] whether the track loading now fades in (a song) or starts at once (a jingle, the volume put back).
	 */
	public static final int FADE_IN_CYCLES = 75;
	private static int fadeInTarget = -1;
	private static boolean fadeInNext;

	/** academy: the music rises from where it is to [target] over [FADE_IN_CYCLES]. */
	public static void fadeIn(int target) {
		fadeInTarget = target;
	}

	/** academy: the volume a fade-in rises to (-1: none). */
	public static int getFadeInTarget() {
		return fadeInTarget;
	}

	/** academy: one cycle of a fade-in. */
	private static void fadeInStep() {
		if (fadeInTarget < 0 || state != 0) {
			return;
		}
		int vol = stream.getVolume() + Math.max(1, (fadeInTarget + FADE_IN_CYCLES - 1) / FADE_IN_CYCLES);
		if (vol >= fadeInTarget) {
			vol = fadeInTarget;
			fadeInTarget = -1;
		}
		stream.setVolume(vol);
	}

	@OriginalMember(owner = "client!km", name = "c", descriptor = "(Z)Z")
	public static boolean tryStartLoadedSong() {
		try {
			if (state == 2) {
				if (song == null) {
					song = Song.create(songArchive, songGroupId, songFileId);
					if (song == null) {
						return false;
					}
				}
				if (soundBank == null) {
					soundBank = new SoundBank(synthArchive, vorbisArchive);
				}
				if (stream.isSongReady(song, instrumentsArchive, soundBank)) {
					stream.releaseInstruments();
					if (fadeInNext) { // academy: a track fades in
						stream.setVolume(0);
						fadeInTarget = volume;
					} else {
						stream.setVolume(volume);
					}
					stream.playSong(songLoop, song);
					state = 0;
					song = null;
					soundBank = null;
					songArchive = null;
					return true;
				}
			}
		} catch (@Pc(68) Exception ex) {
			ex.printStackTrace();
			stream.reset();
			songArchive = null;
			song = null;
			state = 0;
			soundBank = null;
		}
		return false;
	}

	@OriginalMember(owner = "client!ce", name = "a", descriptor = "(II)V")
	public static void playFadeOut() {
		fadeInTarget = -1; // academy
		volume = 0;
		songFileId = -1;
		state = 1;
		volumeFadeRate = 2;
		songLoop = false;
		songArchive = null;
		songGroupId = -1;
	}

	@OriginalMember(owner = "client!v", name = "a", descriptor = "(ZIILclient!ve;ZII)V")
	public static void playFadeOut(@OriginalArg(1) int group, @OriginalArg(3) Js5 archive, @OriginalArg(5) int vol) {
		fadeInTarget = -1; // academy: the old track fades out from where it is, the new one fades in
		fadeInNext = true;
		songArchive = archive;
		songFileId = 0;
		songGroupId = group;
		songLoop = false;
		state = 1;
		volumeFadeRate = 2;
		volume = vol;
	}

	@OriginalMember(owner = "client!ck", name = "a", descriptor = "(ILclient!va;Lclient!ve;Lclient!ve;Lclient!ve;)Z")
	public static boolean init(@OriginalArg(1) MidiPcmStream pcmStream, @OriginalArg(2) Js5 instruments, @OriginalArg(3) Js5 vorbis, @OriginalArg(4) Js5 synth) {
		instrumentsArchive = instruments;
		synthArchive = synth;
		vorbisArchive = vorbis;
		stream = pcmStream;
		return true;
	}

	@OriginalMember(owner = "client!sj", name = "a", descriptor = "(Z)V")
	public static void loop() {
		try {
			fadeInStep(); // academy
			if (state == 1) {
				@Pc(16) int volume = stream.getVolume();
				if (volume > 0 && stream.isValid()) {
					volume -= volumeFadeRate;
					if (volume < 0) {
						volume = 0;
					}
					stream.setVolume(volume);
					return;
				}
				stream.reset();
				stream.clearInstruments();
				song = null;
				soundBank = null;
				if (songArchive == null) {
					state = 0;
				} else {
					state = 2;
				}
			}
		} catch (@Pc(62) Exception ex) {
			ex.printStackTrace();
			stream.reset();
			songArchive = null;
			song = null;
			state = 0;
			soundBank = null;
		}
	}

	@OriginalMember(owner = "client!kk", name = "a", descriptor = "(I)Z")
	public static boolean isPlaying() {
		return state != 0 || stream.isValid();
	}

	@OriginalMember(owner = "client!jh", name = "a", descriptor = "(Lclient!ve;ZIIZI)V")
	public static void playImmediate(@OriginalArg(0) Js5 archive, @OriginalArg(2) int group, @OriginalArg(5) int vol) {
		fadeInTarget = -1; // academy: starts at once, no fade
		fadeInNext = false;
		songArchive = archive;
		state = 1;
		volume = vol;
		songFileId = 0;
		songGroupId = group;
		songLoop = false;
		volumeFadeRate = 10000;
	}

	@OriginalMember(owner = "client!th", name = "a", descriptor = "(Z)V")
	public static void stop() {
		fadeInTarget = -1; // academy
		stream.reset();
		state = 1;
		songArchive = null;
	}

	@OriginalMember(owner = "client!sj", name = "c", descriptor = "(II)V")
	public static void setVolume(@OriginalArg(0) int vol) {
		if (fadeInTarget >= 0) { // academy: a fade-in under way rises to the new volume instead
			fadeInTarget = vol;
			if (state == 0 && stream.getVolume() > vol) {
				stream.setVolume(vol);
			}
			return;
		}
		if (state == 0) {
			stream.setVolume(vol);
		} else {
			volume = vol;
		}
	}
}
