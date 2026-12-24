package javax.sound.sampled;

public class AudioFormat {
	private final float sampleRate;
	private final int sampleSizeInBits, channels;
	private final boolean signed, bigEndian;

	public AudioFormat(float sampleRate, int sampleSizeInBits, int channels, boolean signed, boolean bigEndian) {
		this.sampleRate = sampleRate;
		this.sampleSizeInBits = sampleSizeInBits;
		this.channels = channels;
		this.signed = signed;
		this.bigEndian = bigEndian;
	}

	public float getSampleRate() {
		return sampleRate;
	}

	public int getSampleSizeInBits() {
		return sampleSizeInBits;
	}

	public int getChannels() {
		return channels;
	}

	public boolean isBigEndian() {
		return bigEndian;
	}

	public int getFrameSize() {
		return channels * sampleSizeInBits / 8;
	}
}
