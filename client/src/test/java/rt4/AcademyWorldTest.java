package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Map;
import org.junit.Test;

public class AcademyWorldTest {
	private static final String TABLE = "{\"dials\": {\"xp\": {\"label\": \"XP rate\", \"unit\": \"x\"}, \"drops\": {\"label\": \"Drops\", \"unit\": \"x\"}},"
		+ " \"presets\": {\"authentic\": {\"label\": \"Authentic\", \"dials\": {\"xp\": 1, \"drops\": 1}},"
		+ " \"express\": {\"label\": \"Express\", \"dials\": {\"xp\": 5, \"drops\": 2}}}}";

	@SuppressWarnings("unchecked")
	private static void load(String overrides, String source) throws Exception {
		AcademyWorld.load(new com.google.gson.Gson().fromJson("{\"table\": " + TABLE + ", \"preset\": \"authentic\", \"overrides\": " + overrides + ", \"source\": \"" + source + "\"}", Map.class));
	}

	@Test
	public void editingAPresetsDialShowsItAsCustom() throws Exception {
		load("{}", "config");
		assertEquals(Arrays.asList("authentic", "express"), AcademyWorld.tabs());
		assertEquals("authentic", AcademyWorld.shown());
		assertEquals("authentic", AcademyWorld.inForceTab());

		AcademyWorld.choose("express");
		AcademyWorld.step("xp", -1); // 5 down the ladder to 4
		assertEquals(Arrays.asList("authentic", "express", AcademyWorld.CUSTOM), AcademyWorld.tabs());
		assertEquals(AcademyWorld.CUSTOM, AcademyWorld.shown());
		assertTrue(AcademyWorld.dirty());
		// the POST names the base preset and the changed dial, whole numbers as integers
		Map<String, Object> body = AcademyWorld.request(false, true);
		assertEquals("express", body.get("preset"));
		assertEquals(4L, ((Map<?, ?>) body.get("overrides")).get("xp"));
	}

	@Test
	public void customKeepsItsChangesAcrossTabsAndGoesWhenTheyAreUndone() throws Exception {
		load("{}", "config");
		AcademyWorld.step("drops", 1);
		AcademyWorld.choose("express");
		assertEquals("express", AcademyWorld.shown());
		AcademyWorld.choose(AcademyWorld.CUSTOM);
		assertEquals(AcademyWorld.CUSTOM, AcademyWorld.shown());
		AcademyWorld.step("drops", -1); // back to Authentic's own value: no changes, no Custom tab
		assertEquals("authentic", AcademyWorld.shown());
		assertEquals(Arrays.asList("authentic", "express"), AcademyWorld.tabs());
		assertFalse(AcademyWorld.dirty());
	}

	@Test
	public void overridesInForceLoadAsTheCustomTab() throws Exception {
		load("{\"xp\": 2}", "owner");
		assertEquals(AcademyWorld.CUSTOM, AcademyWorld.shown());
		assertEquals(AcademyWorld.CUSTOM, AcademyWorld.inForceTab());
		assertFalse(AcademyWorld.dirty());
		AcademyWorld.choose("authentic"); // the plain preset differs from what's in force
		assertTrue(AcademyWorld.dirty());
		AcademyWorld.undo();
		assertEquals(AcademyWorld.CUSTOM, AcademyWorld.shown());
		assertFalse(AcademyWorld.dirty());
	}

	@Test
	public void resetAsksOnlyForTheReset() {
		Map<String, Object> body = AcademyWorld.request(true, false);
		assertEquals(true, body.get("reset"));
		assertEquals(false, body.get("restart"));
		assertFalse(body.containsKey("preset"));
	}

	/** The owner panel is asked for only when the world says this player is an owner, signed with the session, never a password. */
	@Test
	public void theOwnerPanelIsAskedWithTheSessionOnlyByAnOwner() throws Exception {
		VarpDomain.varp[3998] = 0;
		assertFalse(AcademySession.owner());
		VarpDomain.varp[3998] = 1;
		assertTrue(AcademySession.owner());
		VarpDomain.varp[3998] = 0;
		VarpDomain.varp[3996] = 0x1234abcd;
		VarpDomain.varp[3997] = 0x0badf00d;
		String secret = AcademySession.newLoginSecret();
		java.net.URLConnection c = new java.net.URL("https://127.0.0.1/api/world/staff").openConnection();
		AcademySession.signLogin(c);
		assertEquals("1234abcd0badf00d", c.getRequestProperty("X-Academy-Key"));
		assertEquals(secret, c.getRequestProperty("X-Academy-Login"));
		VarpDomain.varp[3996] = VarpDomain.varp[3997] = 0;
	}

	@Test
	public void onlyAWorldOwnerMayChangeTheSettings() {
		java.util.Map<String, Object> staff = new java.util.HashMap<>();
		staff.put("owners", java.util.Arrays.asList("owner"));
		staff.put("staff", java.util.Collections.emptyList());
		org.junit.Assert.assertEquals(java.util.Collections.singleton("owner"), AcademyWorld.owners(staff));
		org.junit.Assert.assertTrue(AcademyWorld.owners(null).isEmpty());
	}

	@Test
	public void anOwnerSeesTheReportsOneLineEach() {
		java.util.Map<String, Object> report = new java.util.HashMap<>();
		report.put("time", "2026-11-11T21:04:33Z");
		report.put("reporter", "owner");
		report.put("target", "spammer");
		report.put("rule", "Spamming");
		report.put("muted", true);
		java.util.Map<String, Object> staff = new java.util.HashMap<>();
		staff.put("reports", java.util.Arrays.asList(report));
		java.util.List<java.util.Map<String, Object>> reports = AcademyWorld.reports(staff);
		org.junit.Assert.assertEquals(1, reports.size());
		org.junit.Assert.assertEquals("11-11 21:04  owner -> spammer: Spamming (muted)", AcademyWorld.reportLine(reports.get(0)));
		org.junit.Assert.assertTrue(AcademyWorld.reports(null).isEmpty());
	}
}
