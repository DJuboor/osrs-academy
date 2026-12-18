package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** Where Java's Desktop cannot open a link (Linux without GNOME's libraries), the system's own opener does. */
public class AcademyWikiTest {
	@Test
	public void eachSystemsOwnOpenerTakesOnlyWebAddresses() {
		String url = "https://wiki.example/w/Cooking";
		assertArrayEquals(new String[] {"xdg-open", url}, AcademyWiki.opener("Linux", url));
		assertArrayEquals(new String[] {"open", url}, AcademyWiki.opener("Mac OS X", url));
		assertArrayEquals(new String[] {"rundll32", "url.dll,FileProtocolHandler", url}, AcademyWiki.opener("Windows 11", url));
		assertNull(AcademyWiki.opener("Linux", "file:///etc/passwd"));
	}
}
