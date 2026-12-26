package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyFriendsTest {
	/** Share copies the website's download page when the config names a site. */
	@Test
	public void theInviteIsTheWebsitesDownloadPage() {
		assertEquals("Play OSRS Academy with me: https://osrs-academy.org/download",
			AcademyFriends.invite("https://osrs-academy.org", "https://w6.play.osrs-academy.org", "a note"));
	}

	/** Without a site it copies both zips on the agent layer this client's config reaches, and the world's own note. */
	@Test
	public void withoutASiteTheInviteHasBothDownloadsAndTheWorldsNote() {
		GlobalJsonConfig.instance = new com.google.gson.Gson().fromJson(
			"{\"copilot_url\": \"https://play.example:8443/\", \"invite_note\": \"Ask the owner for a share link first.\"}", GlobalJsonConfig.class);
		try {
			String invite = AcademyFriends.invite();
			assertTrue(invite, invite.contains("Windows: https://play.example:8443/api/client/download/windows\n"));
			assertTrue(invite, invite.contains("Mac: https://play.example:8443/api/client/download/mac\n"));
			assertTrue(invite, invite.endsWith("Ask the owner for a share link first."));
			GlobalJsonConfig.instance.invite_note = null;
			assertTrue(AcademyFriends.invite(), AcademyFriends.invite().endsWith("download/mac\n"));
			assertEquals("https://play.example:8443/api/client/download/", AcademyFriends.downloads());
			GlobalJsonConfig.instance.site_url = "https://site.example/";
			assertEquals("Play OSRS Academy with me: https://site.example/download", AcademyFriends.invite());
		} finally {
			GlobalJsonConfig.instance = null;
		}
	}

	/** The faces are OSRS's own sprites (sprites/osrs/1800, 1801): no academy sprite may take their ids (the bank's sort icon once did). */
	@Test
	public void noLabSpriteTakesAnOsrsSpritesId() throws Exception {
		String json = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("sprites/sprites.json")), java.nio.charset.StandardCharsets.UTF_8);
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"(\\d+)\"\\s*:").matcher(json);
		while (m.find()) {
			int id = Integer.parseInt(m.group(1));
			assertFalse("sprite " + id + " is OSRS's " + (id - SpriteLoader.OSRS_BASE),
				id >= SpriteLoader.OSRS_BASE && java.nio.file.Files.isRegularFile(java.nio.file.Paths.get("sprites/osrs/" + (id - SpriteLoader.OSRS_BASE) + ".png")));
		}
	}

	/** On Tutorial Island the co-pilot's tab is off and the Ignore list keeps its own stone, as the island teaches it. */
	@Test
	public void tutorialIslandHasNoCopilotTab() {
		int friends = 746 << 16 | 49;
		try {
			Player.inTutorialIsland = 1;
			assertFalse(AcademyCopilot.on());
			assertEquals("the Friends stone opens the Friends list", friends, AcademyFriends.tabButton(friends));
			Player.inTutorialIsland = 0;
			assertTrue(AcademyCopilot.on());
		} finally {
			Player.inTutorialIsland = 0;
		}
	}

	/** On Tutorial Island the Ignore list's stone is there once the world has opened that tab, not from the first step. */
	@Test
	public void theIgnoreStoneWaitsForItsTab() {
		Component[][] components = InterfaceList.components;
		HashTable open = InterfaceList.openInterfaces;
		int top = InterfaceList.topLevelInterface;
		Component tab = AcademyCopilot.tab, icon = AcademyCopilot.icon;
		try {
			InterfaceList.topLevelInterface = 746;
			InterfaceList.components = new Component[747][];
			InterfaceList.components[746] = new Component[66];
			Component stone = InterfaceList.components[746][50] = new Component(), face = InterfaceList.components[746][65] = new Component();
			AcademyCopilot.tab = new Component();
			AcademyCopilot.icon = new Component();
			InterfaceList.openInterfaces = new HashTable(8);
			Player.inTutorialIsland = 1;
			AcademyCopilot.update();
			assertTrue("not taught yet", stone.hidden && face.hidden && AcademyCopilot.tab.hidden);
			ComponentPointer list = new ComponentPointer();
			list.interfaceId = 551;
			InterfaceList.openInterfaces.put(list, 746L << 16 | 88);
			AcademyCopilot.update();
			assertFalse("its step", stone.hidden || face.hidden);
			Player.inTutorialIsland = 0;
			AcademyCopilot.update();
			assertTrue("the co-pilot's place", stone.hidden && face.hidden && !AcademyCopilot.tab.hidden);
		} finally {
			Player.inTutorialIsland = 0;
			InterfaceList.components = components;
			InterfaceList.openInterfaces = open;
			InterfaceList.topLevelInterface = top;
			AcademyCopilot.tab = tab;
			AcademyCopilot.icon = icon;
		}
	}
}
