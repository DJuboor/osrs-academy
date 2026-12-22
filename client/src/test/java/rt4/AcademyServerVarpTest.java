package rt4;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

/** VarbitChanged comes before activeVarps follows: a plugin that acts on it reads the varp as the world sent it. */
public class AcademyServerVarpTest {
	@Test
	public void theServersValueIsThereWithItsEvent() {
		int id = 3580;
		int before = VarpDomain.varp[id];
		VarpDomain.set(2 | 2 << 4, id);
		assertEquals(2 | 2 << 4, AcademyRuneLiteClient.serverVarp(id));
		assertEquals("the plugins' value waits for the next cycle", 0, new AcademyRuneLiteClient().getVarpValue(id));
		VarpDomain.set(before, id);
		assertEquals(0, AcademyRuneLiteClient.serverVarp(-1));
	}
}
