package rt4;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What the phone opens and where its Settings may point it. */
public class AcademyLinksTest {
	@Test
	public void onlyWebLinksToThisConfigsHostsOpen() {
		String site = "https://osrs-academy.org", agent = "https://w6.play.osrs-academy.org";
		assertTrue(AcademyLinks.own("https://wiki.osrs-academy.org/w/Bank", site, agent));
		assertTrue(AcademyLinks.own("https://osrs-academy.org/terms", site, agent));
		assertTrue(AcademyLinks.own("http://10.0.0.5:7810/w/Bank", null, "http://10.0.0.5:7810"));
		assertFalse(AcademyLinks.own("https://evil.example/osrs-academy.org", site, agent));
		assertFalse(AcademyLinks.own("https://osrs-academy.org.evil.example/", site, agent));
		assertFalse(AcademyLinks.own("tel:123", site, agent));
		assertFalse(AcademyLinks.own("javascript:alert(1)", site, agent));
	}

	@Test
	public void plainHttpOffThePlayersNetworkIsCaught() {
		assertTrue(AcademyLinks.plainAway("http://203.0.113.9:7796"));
		assertFalse(AcademyLinks.plainAway("https://203.0.113.9"));
		assertFalse(AcademyLinks.plainAway("http://192.168.1.20:7796"));
		assertFalse(AcademyLinks.plainAway("http://100.101.102.103:7796"));
		assertFalse(AcademyLinks.plainAway("http://box.tailnet.ts.net:7796"));
		assertFalse(AcademyLinks.plainAway("http://172.20.0.1:7796"));
		assertTrue(AcademyLinks.plainAway("http://172.40.0.1:7796"));
	}
}
