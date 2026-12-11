package rt4;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class AcademyWhatsNewTest {
	@Test
	public void aClientManyUpdatesBehindSeesTheNewestFiveAndACount() {
		List<String> lines = Arrays.asList("a", "b", "c", "d", "e", "f", "g", "h");
		assertEquals(Arrays.asList("d", "e", "f", "g", "h", "and 3 earlier updates"), AcademyWhatsNew.shown(lines));
		assertEquals(Arrays.asList("a", "b"), AcademyWhatsNew.shown(Arrays.asList("a", "b")));
	}
}
