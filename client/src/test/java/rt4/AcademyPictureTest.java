package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AcademyPictureTest {
	private static final int W = 1024, H = 768, ALL = W * H;

	/** A view counts only with the character whole, in the middle, in a world that is there. */
	@Test
	public void aViewIsAPictureOnlyWithTheCharacterInPlainSight() {
		assertNull(AcademyPicture.judge(5000, 4900, W / 2, H / 2, ALL, W, H));
		assertEquals("the character is not drawn", AcademyPicture.judge(0, 0, 0, 0, ALL, W, H));
		assertEquals("something stands before the character", AcademyPicture.judge(5000, 4000, W / 2, H / 2, ALL, W, H));
		assertEquals("the character is not in the middle", AcademyPicture.judge(5000, 5000, 100, H / 2, ALL, W, H));
		assertEquals("there is little but black around the character", AcademyPicture.judge(5000, 5000, W / 2, H / 2, ALL / 10, W, H));
	}
}
