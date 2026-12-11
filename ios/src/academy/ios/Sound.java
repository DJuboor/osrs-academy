package academy.ios;

import academy.awt.Host;
import org.robovm.apple.avfoundation.AVAudioEngine;
import org.robovm.apple.avfoundation.AVAudioFormat;
import org.robovm.apple.avfoundation.AVAudioPCMBuffer;
import org.robovm.apple.avfoundation.AVAudioPlayerNode;
import org.robovm.apple.avfoundation.AVAudioSession;
import org.robovm.apple.avfoundation.AVAudioSessionCategory;
import org.robovm.apple.avfoundation.AVAudioTime;
import org.robovm.apple.foundation.NSAutoreleasePool;
import org.robovm.apple.foundation.NSErrorException;
import org.robovm.rt.bro.ptr.FloatPtr;

/**
 * The game's sound: each of the client's lines (the music's, the effects') is a player of one audio engine, fed the
 * samples the client mixes in buffers made once and filled in turn; how much it has played is asked of the player.
 * The session is "ambient": the phone's silent switch and other apps' music are respected. In the simulator, which
 * plays through the Mac's speakers, the engine's volume is nothing unless -Dacademy.sound=on; -Dacademy.sound=off is no sound
 * at all (the client then has no line).
 */
final class Sound implements Host.Audio {
	private static final int CHUNK = 1024; // frames a buffer: four of the client's writes, a twentieth of a second
	private AVAudioEngine engine;

	@Override
	public synchronized Host.AudioLine open(int rate, int channels, int bufferBytes) {
		NSAutoreleasePool pool = new NSAutoreleasePool();
		try {
			if (engine == null) {
				try {
					AVAudioSession.getSharedInstance().setCategory(AVAudioSessionCategory.Ambient);
					AVAudioSession.getSharedInstance().setActive(true);
				} catch (NSErrorException e) {
					System.err.println("academy.ios: audio session: " + e);
				}
				engine = new AVAudioEngine();
				// the simulator plays through the Mac's speakers: silent there unless asked for (-Dacademy.sound=on)
				if (System.getenv("SIMULATOR_UDID") != null && !"on".equals(System.getProperty("academy.sound"))) {
					engine.getMainMixerNode().setOutputVolume(0);
				}
			}
			AVAudioFormat format = new AVAudioFormat((double) rate, channels); // 32-bit floats, a run a channel
			AVAudioPlayerNode node = new AVAudioPlayerNode();
			engine.attachNode(node);
			engine.connect(node, engine.getMainMixerNode(), format);
			Line line = new Line(node, format, channels, bufferBytes / (2 * channels));
			line.wake();
			System.out.println("academy.ios: sound line " + rate + " Hz, " + channels + " channels, " + bufferBytes + " bytes");
			return line;
		} finally {
			pool.close(); // close() drains it; dispose() does not, and the pools then pile up on this thread
		}
	}

	private final class Line implements Host.AudioLine {
		private final AVAudioPlayerNode node;
		private final int channels, capacity; // capacity: the frames it holds at most
		// the buffers, made once and filled in turn (one a chunk made anew grew the app by megabytes a minute), and each
		// one's channels' memory
		private final AVAudioPCMBuffer[] ring;
		private final FloatPtr[][] memory;
		private final float[][] pending;
		private int filled, next;
		private long scheduled, played; // frames since the player last started: handed to it, and played by it
		private long asked, checked;
		private boolean heard;

		Line(AVAudioPlayerNode node, AVAudioFormat format, int channels, int capacity) {
			this.node = node;
			this.channels = channels;
			this.capacity = Math.max(capacity, CHUNK * 2);
			pending = new float[channels][CHUNK];
			ring = new AVAudioPCMBuffer[this.capacity / CHUNK + 4];
			memory = new FloatPtr[ring.length][channels];
			for (int i = 0; i < ring.length; i++) {
				ring[i] = new AVAudioPCMBuffer(format, CHUNK);
				ring[i].setFrameLength(CHUNK);
				FloatPtr.FloatPtrPtr data = ring[i].getFloatChannelData();
				for (int c = 0; c < channels; c++) {
					memory[i][c] = data.next(c).get();
				}
			}
		}

		/**
		 * The engine running and this player playing from nothing: at the start, and again after the system stopped
		 * them (a call, the app put away), when what was handed over is gone.
		 */
		void wake() {
			synchronized (Sound.this) {
				try {
					if (!engine.isRunning()) {
						AVAudioSession.getSharedInstance().setActive(true);
						engine.prepare();
						engine.start();
					}
					node.stop();
					node.play();
				} catch (NSErrorException | RuntimeException e) {
					System.err.println("academy.ios: audio engine: " + e);
				}
			}
			scheduled = played = 0;
		}

		/** How far the player has played, asked of it at most every few milliseconds. */
		private void ask() {
			long now = System.currentTimeMillis();
			if (now - asked < 12) {
				return;
			}
			asked = now;
			NSAutoreleasePool pool = new NSAutoreleasePool();
			try {
				if (now - checked > 1000) {
					checked = now;
					if (!engine.isRunning()) {
						wake();
					}
				}
				AVAudioTime at = node.getLastRenderTime();
				if (at != null) {
					AVAudioTime player = node.convertNodeTimeToPlayerTime(at);
					if (player != null) {
						if (player.isSampleTimeValid()) {
							played = Math.max(played, Math.min(scheduled, player.getSampleTime()));
							if (!heard && played > 0) {
								heard = true;
								System.out.println("academy.ios: sound line playing");
							}
						}
						player.dispose();
					}
					at.dispose();
				}
			} catch (RuntimeException e) {
				System.err.println("academy.ios: sound: " + e);
			} finally {
				pool.close();
			}
		}

		@Override
		public synchronized void write(byte[] b, int off, int len) {
			int frames = len / (2 * channels);
			for (int f = 0; f < frames; f++) {
				for (int c = 0; c < channels; c++) {
					int at = off + (f * channels + c) * 2;
					pending[c][filled] = (short) (b[at] & 255 | b[at + 1] << 8) / 32768f;
				}
				if (++filled == CHUNK) {
					play();
				}
			}
		}

		private void play() {
			filled = 0;
			ask();
			if (scheduled - played > (long) (ring.length - 2) * CHUNK) {
				return; // every buffer still waits to be played: this chunk is dropped
			}
			NSAutoreleasePool pool = new NSAutoreleasePool();
			try {
				for (int c = 0; c < channels; c++) {
					memory[next][c].set(pending[c], 0, CHUNK);
				}
				node.scheduleBuffer(ring[next], null);
				next = (next + 1) % ring.length;
				scheduled += CHUNK;
			} catch (RuntimeException e) {
				System.err.println("academy.ios: sound: " + e);
			} finally {
				pool.close();
			}
		}

		@Override
		public synchronized int available() {
			ask();
			return (int) Math.max(0, capacity - (scheduled - played) - filled) * 2 * channels;
		}

		@Override
		public synchronized void flush() {
			NSAutoreleasePool pool = new NSAutoreleasePool();
			try {
				node.stop(); // drops what it was handed
				node.play();
				filled = 0;
				scheduled = played = 0;
			} finally {
				pool.close();
			}
		}

		@Override
		public synchronized void close() {
			NSAutoreleasePool pool = new NSAutoreleasePool();
			try {
				node.stop();
				synchronized (Sound.this) {
					engine.detachNode(node);
				}
				for (AVAudioPCMBuffer b : ring) {
					b.dispose();
				}
			} finally {
				pool.close();
			}
		}
	}
}
