package rt4;

import java.io.File;
import org.junit.Test;

/**
 * The disk cache holds our whole cache: it is 127 MB (its models' index 1.07 MB) and grows with each ship, past 530's
 * caps (100 MB, 1 MB), where a write past the cap fails half done and the next launch deletes the file.
 */
public class CacheCapTest {
	private static void writeAt(long cap, long at) throws Exception {
		File f = File.createTempFile("cachecap", ".dat");
		f.deleteOnExit();
		FileOnDisk file = new FileOnDisk(f, "rw", cap);
		try {
			file.seek(at); // sparse: nothing is written below it
			file.write(new byte[]{1}, 1, 0);
		} finally {
			file.close();
			f.delete();
		}
	}

	@Test
	public void theDataFileTakesTwiceTodaysCache() throws Exception {
		writeAt(SignLink.CACHE_DATA_MAX, 2L * 127_000_000L);
	}

	@Test
	public void anIndexTakesTwiceTodaysModelIndex() throws Exception {
		writeAt(SignLink.CACHE_INDEX_MAX, 2L * 1_070_094L);
	}
}
