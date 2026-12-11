package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.junit.Test;

/** A world's answer is read only up to its cap. */
public class AcademyHttpTest {
	@Test
	public void anAnswerOverItsCapIsRefused() throws Exception {
		assertEquals(4, AcademyHttp.capped(new ByteArrayInputStream(new byte[4]), 4).readAllBytes().length);
		try {
			AcademyHttp.capped(new ByteArrayInputStream(new byte[5]), 4).readAllBytes();
			fail("read past the cap");
		} catch (IOException expected) {
			// refused
		}
		assertEquals("", AcademyHttp.text(null));
	}
}
