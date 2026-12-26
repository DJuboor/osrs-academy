package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Queue;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Test;

public class AcademyDriverTest {
	private static final int ID = 9999, VARP = 3990;

	@After
	public void reset() {
		VarbitTypeList.clear();
	}

	/**
	 * `varbits` reads the varbit cache on the client thread: read from the driver's socket thread it raced the game's
	 * own reads of the cache and crashed the test client once.
	 */
	@Test
	public void varbitsReadsTheCacheOnTheClientThread() throws Exception {
		VarbitType t = new VarbitType();
		t.baseVar = VARP;
		t.startBit = 2;
		t.endBit = 5;
		VarbitTypeList.types.put(t, ID);
		AtomicReference<Object> out = new AtomicReference<>();
		Thread driver = new Thread(() -> {
			try {
				out.set(AcademyDriver.run("varbits " + VARP + " " + VARP));
			} catch (Exception e) {
				out.set(e);
			}
		});
		driver.start();
		driver.join(300);
		assertTrue("waits for the client thread", driver.isAlive());
		java.lang.reflect.Field f = AcademyRuneLite.class.getDeclaredField("clientThread");
		f.setAccessible(true);
		Runnable r = ((Queue<Runnable>) f.get(null)).poll();
		r.run(); // the game thread's frame
		driver.join(2000);
		assertEquals(ID + ":" + VARP + "[2..5]", out.get());
	}

	/** Between SD and HD there is no picture to take: `shot` waits for the first finished frame after it. */
	@Test
	public void aShotAskedBetweenSdAndHdWaitsForTheNextFrame() throws Exception {
		java.io.File png = java.io.File.createTempFile("shot", ".png");
		AtomicReference<Object> out = new AtomicReference<>();
		int w = GameShell.canvasWidth, h = GameShell.canvasHeight;
		try {
			GameShell.canvasWidth = 4;
			GameShell.canvasHeight = 3;
			SoftwareRaster.frameBuffer = null;
			Thread driver = new Thread(() -> {
				try {
					out.set(AcademyDriver.run("shot " + png));
				} catch (Exception e) {
					out.set(e);
				}
			});
			driver.start();
			driver.join(200);
			assertTrue("waits: " + out.get(), driver.isAlive());
			FrameBuffer fb = new ImageProducerFrameBuffer();
			fb.width = 4;
			fb.height = 3;
			fb.pixels = new int[12];
			SoftwareRaster.frameBuffer = fb;
			driver.join(5000);
			assertEquals("ok 4x3", out.get());
		} finally {
			SoftwareRaster.frameBuffer = null;
			GameShell.canvasWidth = w;
			GameShell.canvasHeight = h;
			png.delete();
		}
	}
}
