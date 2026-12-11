package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The login sends no machine id, and its block's seeds are SecureRandom's. */
public class AcademyLoginBlockTest {
	@Test
	public void theLoginSendsZerosForRandomDatAndSeedsInRange() throws Exception {
		java.io.File dat = java.io.File.createTempFile("random", ".dat");
		byte[] id = new byte[24];
		java.util.Arrays.fill(id, (byte) 7);
		java.nio.file.Files.write(dat.toPath(), id);
		BufferedFile was = client.uid;
		try {
			client.uid = new BufferedFile(new FileOnDisk(dat, "rw", 25L), 24, 0);
			Buffer b = new Buffer(32);
			client.writeUid(b);
			byte[] sent = new byte[24];
			System.arraycopy(b.data, 0, sent, 0, 24);
			assertArrayEquals("random.dat's id never leaves the machine", new byte[24], sent);
		} finally {
			client.uid = was;
			dat.delete();
		}
		for (int i = 0; i < 100; i++) {
			int n = AcademyLoginKey.nonce(99999999);
			assertTrue(n >= 0 && n < 99999999);
		}
	}
}
