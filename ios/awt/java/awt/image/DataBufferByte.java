package java.awt.image;

public final class DataBufferByte extends DataBuffer {
	private final byte[] data;

	public DataBufferByte(byte[] data, int size) {
		this.data = data;
	}

	public byte[] getData() {
		return data;
	}

	@Override
	public int getSize() {
		return data.length;
	}
}
