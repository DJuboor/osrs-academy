package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import net.runelite.client.config.ConfigManager;
import org.junit.Test;

/** What goes to the world of a character's history: as the server's ClientHistory takes it, and never too large for it. */
public class AcademyHistoryTest {
	private final Map<String, String> kept = new HashMap<>();
	private final Map<String, String> history = new HashMap<>();
	private final ConfigManager config = new ConfigManager(null, new Gson()) {
		@Override
		public String getConfiguration(String group, String profile, String key) {
			return kept.get(getWholeKey(group, profile, key));
		}

		@Override
		public void setConfiguration(String group, String profile, String key, String value) {
			kept.put(getWholeKey(group, profile, key), value);
		}

		@Override
		public Map<String, String> history(String profile, boolean banks) {
			Map<String, String> m = new HashMap<>(history);
			if (!banks) {
				m.remove("bankMemory.currentList");
			}
			return m;
		}
	};

	@Test
	public void theBodyNamesThisComputerTheSameEachTime() {
		history.put("a", "b");
		JsonObject o = new Gson().fromJson(AcademyHistory.body(config, "rsprofile.bean"), JsonObject.class);
		assertTrue(o.get("device").getAsString(), o.get("device").getAsString().matches("[0-9a-f]{16}"));
		assertEquals("{\"a\":\"b\"}", o.get("keys").toString());
		assertEquals(o.get("device").getAsString(), AcademyHistory.device(config));
		assertFalse("the world's copy of the settings, for every computer, has it not", kept.keySet().stream().anyMatch(ConfigManager::sharedKey));
	}

	@Test
	public void theBanksStayBehindWhenItIsTooLarge() {
		history.put("a", "b");
		history.put("bankMemory.currentList", "x".repeat(600_000));
		assertFalse(AcademyHistory.body(config, "p").contains("bankMemory"));
		history.put("a", "x".repeat(600_000));
		assertNull(AcademyHistory.body(config, "p"));
	}
}
