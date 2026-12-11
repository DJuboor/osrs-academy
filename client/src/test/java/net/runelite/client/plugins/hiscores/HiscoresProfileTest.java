package net.runelite.client.plugins.hiscores;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import org.junit.Test;

public class HiscoresProfileTest {
	// the world's /api/hiscores/player?name=hero (platform.live.Profiles), cut down
	private static final String PAGE = "{\"name\":\"big_hero\",\"who\":\"person\",\"tickMs\":400,\"combat\":3,\"questPoints\":1,\"ai\":0,"
		+ "\"skills\":[{\"skill\":\"Overall\",\"level\":30,\"xp\":5000,\"rank\":4},{\"skill\":\"Attack\",\"level\":6,\"xp\":5000,\"rank\":2}],"
		+ "\"wealth\":{\"value\":45500,\"exchange\":0,\"rank\":1,\"top\":[{\"id\":1333,\"name\":\"Rune scimitar\",\"count\":3,\"value\":45000}],\"worn\":[],\"bank\":null,\"bankPrivate\":true},"
		+ "\"kills\":[{\"boss\":\"Zulrah\",\"count\":4}],"
		+ "\"log\":{\"have\":1,\"of\":1215,\"categories\":[{\"tab\":\"Bosses\",\"name\":\"Zulrah\",\"have\":1,\"of\":9,\"items\":[{\"id\":12922,\"name\":\"Tanzanite fang\",\"count\":1,\"value\":0}]}]},"
		+ "\"speedruns\":[{\"quest\":\"Cook's Assistant\",\"ticks\":187,\"rank\":1,\"of\":14}]}";

	@Test
	public void theWorldsPageReadsWhole() {
		HiscoresProfile p = HiscoresProfile.parse(new Gson(), PAGE);
		assertEquals("Big Hero", HiscoresProfile.shown(p.name));
		assertEquals(2, (int) p.skills.get(1).rank);
		assertEquals(45500L, p.wealth.value);
		assertEquals(3, p.wealth.top.get(0).count);
		assertTrue(p.wealth.bankPrivate);
		assertEquals("Zulrah", p.kills.get(0).boss);
		assertEquals(12922, p.log.categories.get(0).items.get(0).id);
		// a run's time at the world's 400 ms tick, as the boards write it
		assertEquals("1:14.8", p.time(p.speedruns.get(0).ticks));
	}

	@Test
	public void aNameIsAskedOfTheConfiguredWorldEncoded() {
		assertEquals("https://w6.play.example.org/api/hiscores/player?name=big+hero", HiscoresProfile.url("https://w6.play.example.org", " big hero "));
		assertTrue(HiscoresProfile.url("http://h:7796", "a&b=c").endsWith("?name=a%26b%3Dc"));
	}
}
