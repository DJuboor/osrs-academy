package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import javax.imageio.ImageIO;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** The Windows client's Start menu entry: what it is called, when it is written, and its icon. */
public class AcademyShortcutTest {
	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	@Test
	public void eachServersClientIsAProgramOfItsOwn() {
		assertEquals("OSRSAcademy.Client", AcademyShortcut.appId("OSRS Academy"));
		assertEquals("Rooscape.Client", AcademyShortcut.appId("Rooscape"));
		assertEquals("Bob's World 2", AcademyShortcut.fileName("Bob's: World? 2"));
	}

	@Test
	public void onlyAPlayersFolderRunByItsOwnRuntimeHasAnEntry() throws Exception {
		File dir = tmp.newFolder("Rooscape");
		File java = new File(dir, "runtime/bin/javaw.exe");
		assertTrue(java.getParentFile().mkdirs() && java.createNewFile() && new File(dir, "client.jar").createNewFile());
		assertFalse(AcademyShortcut.bundled(dir, java));
		assertTrue(new File(dir, "config.json").createNewFile());
		assertTrue(AcademyShortcut.bundled(dir, java));
		assertFalse("a Java of the computer's own", AcademyShortcut.bundled(dir, tmp.newFile("javaw.exe")));
	}

	@Test
	public void aMovedFolderIsWrittenAgainAndAnUnchangedOneIsNot() throws Exception {
		File link = new File(tmp.getRoot(), "Rooscape.lnk");
		assertFalse(AcademyShortcut.says(link, "C:\\Games\\Rooscape"));
		Files.write(link.toPath(), ("x" + "C:\\Games\\Rooscape" + "Rooscape.Client").getBytes(StandardCharsets.UTF_16LE));
		assertTrue(AcademyShortcut.says(link, "C:\\Games\\Rooscape", "Rooscape.Client"));
		assertFalse(AcademyShortcut.says(link, "D:\\Rooscape", "Rooscape.Client"));
	}

	@Test
	public void theIconHoldsAPictureOfEachSize() throws Exception {
		BufferedImage art = new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB);
		art.setRGB(150, 100, 0xffffffff);
		byte[] ico = AcademyShortcut.ico(art);
		ByteBuffer b = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN);
		assertEquals(1, b.getShort(2));
		int n = b.getShort(4), end = 6 + 16 * n;
		for (int i = 0; i < n; i++) {
			int at = 6 + 16 * i, size = b.get(at) == 0 ? 256 : b.get(at) & 255, length = b.getInt(at + 8), from = b.getInt(at + 12);
			assertEquals(end, from);
			BufferedImage p = ImageIO.read(new ByteArrayInputStream(ico, from, length));
			assertEquals(size, p.getWidth());
			assertEquals(size, p.getHeight());
			end = from + length;
		}
		assertEquals(ico.length, end);
	}

	@Test
	public void aGuidIsLaidOutAsWindowsReadsIt() {
		assertArrayEquals(new byte[]{1, 0x14, 2, 0, 0, 0, 0, 0, (byte) 0xC0, 0, 0, 0, 0, 0, 0, 0x46}, AcademyShortcut.bytes("00021401-0000-0000-C000-000000000046"));
	}
}
