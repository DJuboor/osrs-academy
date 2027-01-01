package rt4;

/**
 * academy: jingles (a level up, a quest's end, a treasure found) as OSRS plays them, over the music rather than in its
 * place. 530 played a jingle on the music's own stream: the track stopped dead and, once the jingle was over, started
 * again from its first bar, so every level up restarted the music. Here the jingle has a stream of its own beside the
 * music's in one mixer: the music pauses where it is while the jingle plays, then fades back in from there
 * ([MidiPlayer#fadeIn]); a different track asked for during the jingle starts afresh instead.
 */
public final class AcademyJingle {
	private static final MixerPcmStream MIXER = new MixerPcmStream();
	private static final MidiPcmStream JINGLE = new MidiPcmStream();
	/** The music's stream, and whether it is out of the mixer (paused) for a jingle. */
	private static MidiPcmStream music;
	private static boolean paused;
	/** The music track that was playing when it paused. */
	private static int pausedGroup = -1;
	/** The jingle asked for while it loads: its archive, group (-1: none) and volume. */
	private static Js5 archive;
	private static int group = -1;
	private static int volume;
	/** Whether the jingle asked for or playing is a sound effect ([playAsEffect]): the music's volume has no say in it. */
	private static boolean effect;
	private static Song song;
	private static SoundBank bank;

	static {
		JINGLE.init();
	}

	private AcademyJingle() {
	}

	/** The stream the music channel plays: the music's and the jingles' together. */
	public static PcmStream mixer(MidiPcmStream musicStream) {
		synchronized (MIXER) {
			MIXER.removeSubStream(JINGLE);
			if (music != null) {
				MIXER.removeSubStream(music);
			}
			music = musicStream;
			MIXER.addSubStream(JINGLE);
			if (!paused) {
				MIXER.addSubStream(musicStream);
			}
		}
		return MIXER;
	}

	/** Plays jingle [jingleGroup] of [js5] at [vol]: the music pauses where it is until it is over. */
	public static void play(Js5 js5, int jingleGroup, int vol) {
		effect = false;
		archive = js5;
		group = jingleGroup;
		volume = vol;
		song = null;
		bank = null;
		JINGLE.reset();
		// The previous song released the sound tables for its programs. A new jingle
		// may need different keys of the same instrument, so reload its definition.
		JINGLE.clearInstruments();
		if (!paused && music != null) {
			pausedGroup = MusicPlayer.groupId;
			MIXER.removeSubStream(music);
			paused = true;
		}
	}

	/** The same for a jingle that is a sound effect: as loud as the sound effects are set, the music on or off. */
	public static void playAsEffect(Js5 js5, int jingleGroup, int soundEffectVolume) {
		play(js5, jingleGroup, effectVolume(soundEffectVolume));
		effect = true;
	}

	/** The sound effects' volume (0 to 127) on the music's scale (0 to 255), which a jingle's stream has. */
	static int effectVolume(int soundEffectVolume) {
		return soundEffectVolume * 255 / 127;
	}

	/** Whether a sound effect's jingle holds the music: a music volume set meanwhile counts once it is over ([resume]). */
	public static boolean isEffect() {
		return effect;
	}

	/** The sound effects' volume was set: a sound effect's jingle follows it, and at 0 ends (the music then resumes). */
	public static void soundEffectVolumeSet(int soundEffectVolume) {
		if (!effect) {
			return;
		}
		volume = effectVolume(soundEffectVolume);
		if (volume == 0) {
			group = -1;
			song = null;
			bank = null;
			JINGLE.reset();
		} else {
			JINGLE.setVolume(volume);
		}
	}

	/** Each logic cycle: starts the jingle once its song and instruments are loaded. */
	public static void tick() {
		if (group == -1) {
			return;
		}
		try {
			if (song == null) {
				song = Song.create(archive, group, 0);
				if (song == null) {
					return;
				}
			}
			if (bank == null) {
				bank = new SoundBank(MidiPlayer.synthArchive, MidiPlayer.vorbisArchive);
			}
			if (JINGLE.isSongReady(song, MidiPlayer.instrumentsArchive, bank)) {
				JINGLE.releaseInstruments();
				JINGLE.setVolume(volume);
				JINGLE.playSong(false, song);
				group = -1;
				song = null;
				bank = null;
			}
		} catch (Exception ex) {
			ex.printStackTrace();
			JINGLE.reset();
			group = -1;
			song = null;
			bank = null;
		}
	}

	/** The jingle asked for has loaded and played out. */
	public static boolean done() {
		return group == -1 && !JINGLE.isValid();
	}

	/**
	 * After the jingle: the paused track fades back in from where it paused, if it is still the one asked for; else
	 * [songGroup] starts afresh (fading in, MidiPlayer).
	 */
	public static void resume(int songGroup, int vol) {
		if (paused && music != null && songGroup == pausedGroup && music.isValid()) {
			music.setVolume(0);
			MidiPlayer.fadeIn(vol);
			unpause();
			return;
		}
		if (paused && music != null) {
			music.reset();
		}
		unpause();
		if (songGroup != -1) {
			MidiPlayer.playFadeOut(songGroup, client.js5Archive6, vol);
		}
	}

	/** No jingle, and the music back in the mixer (the volume set to off, a logout). */
	public static void stop() {
		group = -1;
		song = null;
		bank = null;
		JINGLE.reset();
		unpause();
	}

	private static void unpause() {
		effect = false;
		if (paused && music != null) {
			MIXER.addSubStream(music);
		}
		paused = false;
		pausedGroup = -1;
	}

	/** For tests: whether the music is paused for a jingle. */
	static boolean isPaused() {
		return paused;
	}
}
