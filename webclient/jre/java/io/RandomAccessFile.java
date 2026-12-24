package java.io;

/**
 * A file read and written anywhere in it, made when it is not there (TeaVM's own refuses). The client keeps its cache in
 * these: academy.web.Store holds them in blocks, and in the browser between visits.
 */
public class RandomAccessFile implements DataInput, DataOutput, Closeable {
	private final academy.web.Store.Blocks file;
	private long at;

	public RandomAccessFile(File f, String mode) throws FileNotFoundException {
		file = academy.web.Store.open(f.getAbsolutePath(), mode.startsWith("rw"));
		if (file == null) {
			throw new FileNotFoundException(f.getPath());
		}
	}

	public RandomAccessFile(String name, String mode) throws FileNotFoundException {
		this(new File(name), mode);
	}

	public long length() {
		return file.length();
	}

	public void setLength(long n) {
		file.setLength(n);
	}

	public void seek(long to) {
		at = to;
	}

	public long getFilePointer() {
		return at;
	}

	public int read(byte[] b, int off, int len) throws IOException {
		int n = file.read(at, b, off, len);
		at += Math.max(n, 0);
		return n;
	}

	public int read(byte[] b) throws IOException {
		return read(b, 0, b.length);
	}

	public int read() throws IOException {
		byte[] one = new byte[1];
		return read(one, 0, 1) < 1 ? -1 : one[0] & 0xff;
	}

	@Override
	public void write(byte[] b, int off, int len) throws IOException {
		file.write(at, b, off, len);
		at += len;
	}

	@Override
	public void write(byte[] b) throws IOException {
		write(b, 0, b.length);
	}

	@Override
	public void write(int b) throws IOException {
		write(new byte[] {(byte) b}, 0, 1);
	}

	@Override
	public void close() {
	}

	@Override
	public void readFully(byte[] b) throws IOException {
		readFully(b, 0, b.length);
	}

	@Override
	public void readFully(byte[] b, int off, int len) throws IOException {
		for (int n; len > 0; off += n, len -= n) {
			n = read(b, off, len);
			if (n <= 0) {
				throw new EOFException();
			}
		}
	}

	private long bytes(int n) throws IOException {
		byte[] b = new byte[n];
		readFully(b);
		long v = 0;
		for (byte x : b) {
			v = v << 8 | x & 0xff;
		}
		return v;
	}

	private void put(long v, int n) throws IOException {
		byte[] b = new byte[n];
		for (int i = n - 1; i >= 0; i--, v >>= 8) {
			b[i] = (byte) v;
		}
		write(b);
	}

	@Override
	public int skipBytes(int n) {
		int k = (int) Math.max(0, Math.min(n, length() - at));
		at += k;
		return k;
	}

	@Override
	public boolean readBoolean() throws IOException {
		return bytes(1) != 0;
	}

	@Override
	public byte readByte() throws IOException {
		return (byte) bytes(1);
	}

	@Override
	public int readUnsignedByte() throws IOException {
		return (int) bytes(1);
	}

	@Override
	public short readShort() throws IOException {
		return (short) bytes(2);
	}

	@Override
	public int readUnsignedShort() throws IOException {
		return (int) bytes(2);
	}

	@Override
	public char readChar() throws IOException {
		return (char) bytes(2);
	}

	@Override
	public int readInt() throws IOException {
		return (int) bytes(4);
	}

	@Override
	public long readLong() throws IOException {
		return bytes(8);
	}

	@Override
	public float readFloat() throws IOException {
		return Float.intBitsToFloat(readInt());
	}

	@Override
	public double readDouble() throws IOException {
		return Double.longBitsToDouble(readLong());
	}

	@Override
	public String readLine() {
		throw new UnsupportedOperationException();
	}

	@Override
	public String readUTF() {
		throw new UnsupportedOperationException();
	}

	@Override
	public void writeBoolean(boolean v) throws IOException {
		put(v ? 1 : 0, 1);
	}

	@Override
	public void writeByte(int v) throws IOException {
		put(v, 1);
	}

	@Override
	public void writeShort(int v) throws IOException {
		put(v, 2);
	}

	@Override
	public void writeChar(int v) throws IOException {
		put(v, 2);
	}

	@Override
	public void writeInt(int v) throws IOException {
		put(v, 4);
	}

	@Override
	public void writeLong(long v) throws IOException {
		put(v, 8);
	}

	@Override
	public void writeFloat(float v) throws IOException {
		writeInt(Float.floatToIntBits(v));
	}

	@Override
	public void writeDouble(double v) throws IOException {
		writeLong(Double.doubleToLongBits(v));
	}

	@Override
	public void writeBytes(String s) {
		throw new UnsupportedOperationException();
	}

	@Override
	public void writeChars(String s) {
		throw new UnsupportedOperationException();
	}

	@Override
	public void writeUTF(String s) {
		throw new UnsupportedOperationException();
	}
}
