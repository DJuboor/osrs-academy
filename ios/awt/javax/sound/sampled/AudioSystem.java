package javax.sound.sampled;

import academy.awt.Host;

/** Sound through the platform's own (academy.awt.Host.audio): a line of 16-bit little-endian samples, where it has any. */
public final class AudioSystem {
	public static Mixer.Info[] getMixerInfo() {
		return new Mixer.Info[0];
	}

	public static Line getLine(Line.Info info) throws LineUnavailableException {
		Host.Audio audio = Host.audio;
		if (audio == null || !(info instanceof DataLine.Info)) {
			throw new LineUnavailableException("no audio on this platform");
		}
		DataLine.Info data = (DataLine.Info) info;
		AudioFormat format = data.getFormat();
		if (format.getSampleSizeInBits() != 16 || format.isBigEndian()) {
			throw new LineUnavailableException("only 16-bit little-endian samples");
		}
		return new SourceDataLine() {
			private Host.AudioLine line;

			@Override
			public void open() throws LineUnavailableException {
				open(format, data.getMaxBufferSize());
			}

			@Override
			public void open(AudioFormat f, int bufferSize) throws LineUnavailableException {
				try {
					line = audio.open((int) f.getSampleRate(), f.getChannels(), bufferSize);
				} catch (RuntimeException | LinkageError e) {
					throw new LineUnavailableException(String.valueOf(e));
				}
				if (line == null) {
					throw new LineUnavailableException("the platform gave no line");
				}
			}

			@Override
			public void start() {
			}

			@Override
			public void stop() {
			}

			@Override
			public int write(byte[] b, int off, int len) {
				if (line != null) {
					line.write(b, off, len);
				}
				return len;
			}

			@Override
			public int available() {
				return line == null ? 0 : line.available();
			}

			@Override
			public void flush() {
				if (line != null) {
					line.flush();
				}
			}

			@Override
			public void close() {
				if (line != null) {
					line.close();
					line = null;
				}
			}
		};
	}

	private AudioSystem() {
	}
}
