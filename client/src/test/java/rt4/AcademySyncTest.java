package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import net.runelite.client.config.ConfigManager;
import org.junit.Test;

/** The desktop's and the phone's settings are one copy on the world. */
public class AcademySyncTest {
	@Test
	public void theRowsGoToTheCopyAndComeBackButNotTheWorldsOwn() {
		boolean trade = AcademyMenu.tradeFirst;
		int key = AcademyHotkeys.keys[0];
		try {
			AcademyMenu.tradeFirst = false;
			AcademyHotkeys.keys[0] = 99; // a key no other tab has
			Map<String, Integer> rows = AcademySettings.shared();
			assertEquals(Integer.valueOf(0), rows.get("Left-click Trade on shopkeepers"));
			assertFalse(rows.containsKey("Accept aid")); // a varp: the world keeps it per player already
			assertFalse(rows.containsKey("Camera zoom")); // each client's own, moved by a pinch or the wheel
			AcademyMenu.tradeFirst = true;
			AcademyHotkeys.keys[0] = 0;
			Map<String, Object> copy = new HashMap<>();
			for (Map.Entry<String, Integer> e : rows.entrySet()) {
				copy.put(e.getKey(), e.getValue().doubleValue()); // as Gson reads the world's JSON
			}
			AcademySettings.take(copy);
			assertFalse(AcademyMenu.tradeFirst);
			assertEquals(99, AcademyHotkeys.keys[0]);
		} finally {
			AcademyMenu.tradeFirst = trade;
			AcademyHotkeys.keys[0] = key;
		}
	}

	@Test
	public void aReadCarriesTheLoginsSecretAsAWriteDoes() throws Exception { // the world reads the copy out to no sniffed key alone
		String secret = AcademySession.newLoginSecret();
		java.net.HttpURLConnection c = AcademySync.open("http://127.0.0.1:1/api/player/settings?name=a", "k");
		assertEquals("k", c.getRequestProperty("X-Academy-Key"));
		assertEquals(secret, c.getRequestProperty("X-Academy-Login"));
	}

	@Test
	public void aCopyTheWorldDidNotTakeIsSentAgainAndOneItCallsWrongIsNot() { // a move to the next server refuses it for a moment
		long now = System.currentTimeMillis() + 10_000;
		AcademySync.answered(200, now);
		AcademySync.changed();
		assertTrue(AcademySync.due(now));
		assertFalse(AcademySync.due(now)); // taken: it is on its way
		AcademySync.answered(401, now);
		assertFalse(AcademySync.due(now + 500));
		assertTrue(AcademySync.due(now + 1000));
		AcademySync.answered(0, now + 1000); // no answer at all: longer apart each time
		assertFalse(AcademySync.due(now + 2500));
		assertTrue(AcademySync.due(now + 3000));
		AcademySync.answered(400, now + 3000);
		assertFalse(AcademySync.due(now + 100_000));
		AcademySync.changed();
		assertTrue(AcademySync.due(now + 100_000)); // the next change goes at once
		AcademySync.answered(200, now + 100_000);
		assertFalse(AcademySync.due(now + 200_000));
	}

	@Test
	public void aPhoneNeverSeedsAnEmptyCopy() { // a fresh phone's defaults would wipe the desktop's settings
		boolean phone = AcademyPhone.on;
		try {
			AcademyPhone.on = true;
			assertFalse(AcademySync.keeps(new HashMap<>()));
			assertTrue(AcademySync.keeps(Map.of("swaps", Map.of())));
			AcademyPhone.on = false;
			assertTrue(AcademySync.keeps(new HashMap<>()));
		} finally {
			AcademyPhone.on = phone;
		}
	}

	@Test
	public void thePluginsConfigIsSharedButNotAnAccountsStateOrAnOverlaysPlace() {
		assertTrue(ConfigManager.sharedKey("grounditems.hiddenItems"));
		assertTrue(ConfigManager.sharedKey("runelite.grounditemsplugin"));
		assertFalse(ConfigManager.sharedKey("xpTracker.rsprofile.zander.state"));
		assertFalse(ConfigManager.sharedKey("runelite.BoostsInfoBoxOverlay_preferredLocation"));
		assertFalse(ConfigManager.sharedKey("runelite.InfoBoxOverlay_originX"));
	}
}
