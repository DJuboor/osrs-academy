package java.awt.image;

public final class DataBufferInt extends DataBuffer {
	private final int[] data;

	public DataBufferInt(int[] data, int size) {
		this.data = data;
	}

	public DataBufferInt(int size) {
		this(new int[size], size);
	}

	public int[] getData() {
		return data;
	}

	@Override
	public int getSize() {
		return data.length;
	}
}
