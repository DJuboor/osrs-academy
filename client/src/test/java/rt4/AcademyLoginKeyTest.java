package rt4;

import static org.junit.Assert.assertEquals;

import java.math.BigInteger;
import org.junit.Test;

public class AcademyLoginKeyTest {
	/** A build's stamp is the world's own modulus in hex; a jar built without one keeps 2009scape's. */
	@Test
	public void theStampIsTheWorldsModulusAndNoStampIs2009scapes() {
		assertEquals(new BigInteger("c0ffee", 16), AcademyLoginKey.parse("C0FFEE\n"));
		assertEquals(GlobalConfig.RSA_MODULUS, AcademyLoginKey.parse(""));
		assertEquals(GlobalConfig.RSA_MODULUS, AcademyLoginKey.parse(null));
	}
}
