package rt4;

import static org.junit.Assert.assertEquals;

import java.awt.Color;
import java.awt.image.BufferedImage;
import org.junit.Test;

public class AcademyOutlineTest {
	@Test
	public void outlineFadesOutsideTheModelAsRuneLites() {
		// a 1x1 model in the middle of a row: width 4, feather 4 gives 100%, 71%, 43% and 14% at 1 to 4 pixels away
		int w = 11, h = 1;
		byte[] mask = new byte[w * h];
		mask[5] = 1;
		BufferedImage out = AcademyOutline.outline(mask, w, h, 4, Color.CYAN, 4);
		assertEquals(0, out.getRGB(5, 0) >>> 24); // inside the model: nothing
		assertEquals(255, out.getRGB(6, 0) >>> 24);
		assertEquals(182, out.getRGB(7, 0) >>> 24);
		assertEquals(109, out.getRGB(8, 0) >>> 24);
		assertEquals(36, out.getRGB(9, 0) >>> 24);
		assertEquals(0, out.getRGB(10, 0) >>> 24); // past the width
		assertEquals(Color.CYAN.getRGB() & 0xFFFFFF, out.getRGB(4, 0) & 0xFFFFFF);
	}
}
