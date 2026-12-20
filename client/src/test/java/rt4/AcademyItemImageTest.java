package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.image.BufferedImage;
import org.junit.After;
import org.junit.Test;

/** academy: an item picture asked while the cache still loads (a plugin panel built at start) waits for the title screen. */
public class AcademyItemImageTest
{
	private final int before = client.mainLoadState;

	@After
	public void restore()
	{
		client.mainLoadState = before;
	}

	@Test
	public void waitsWhileTheCacheLoads()
	{
		for (int state : new int[]{0, 10, 30, 70, 90, 150})
		{
			client.mainLoadState = state;
			assertFalse("load state " + state, AcademyRuneLiteClient.itemsReady());
			BufferedImage image = new BufferedImage(36, 32, BufferedImage.TYPE_INT_ARGB);
			// no cache in a test: reaching the item list would throw, as it did for panels built at start
			assertFalse(AcademyRuneLiteClient.drawItem(image, 1965, 1, false));
		}
	}

	@Test
	public void readyOnceLoaded()
	{
		client.mainLoadState = 160;
		assertTrue(AcademyRuneLiteClient.itemsReady());
	}
}
