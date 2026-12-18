package rt4;

import static org.junit.Assert.assertEquals;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.Test;

/** The window's icon: config's client_icon where the build put one in the jar, else the game's own. */
public class AcademyBrandTest {
	@Test
	public void anIconOfItsOwnIsTheWindowsIconElseTheGamesOwn() throws Exception {
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(7, 5, BufferedImage.TYPE_INT_ARGB), "png", png);
		assertEquals(7, AcademyBrand.icon(png.toByteArray()).getWidth(null));
		int games = ImageIO.read(AcademyBrand.class.getResource("/saradomin.png")).getWidth();
		assertEquals(games, AcademyBrand.icon(new byte[0]).getWidth(null));
	}
}
