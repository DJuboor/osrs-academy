package rt4;

import static org.junit.Assert.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

public class AcademyNameIconsTest {
	/** A player's appearance block, as the world writes it, ending with the name icon's kind and attributes. */
	static Buffer appearance(String name, int kind, int attributes) {
		Buffer buf = new Buffer(64);
		buf.p1(0); // settings
		buf.p1(-1); // no skull
		buf.p1(-1); // no prayer
		for (int i = 0; i < 12; i++) {
			buf.p1(0); // nothing worn
		}
		for (int i = 0; i < 5; i++) {
			buf.p1(0);
		}
		buf.p2(1426);
		buf.p8(JagString.of(name).encode37());
		buf.p1(60);
		buf.p1(60);
		buf.p1(255);
		buf.p1(0); // no sound
		buf.p1(kind);
		buf.p1(attributes);
		PlayerAppearance.destinationBodyColors = new short[5][1]; // the cache's body colours, not loaded in a test
		return buf;
	}

	private static Player decoded(String name, int kind, int attributes) {
		Player player = new Player();
		player.decodeAppearance(appearance(name, kind, attributes));
		return player;
	}

	@Test
	public void theAppearanceKindPicksTheIconBeforeTheName() {
		AcademyNameIcons.base = 7; // the cache's seven name icons come first
		Player bot = decoded("cogsworth", AcademyNameIcons.BOT, 0);
		Player person = decoded("ardenvale", AcademyNameIcons.HUMAN, 0);
		Player mod = decoded("modmark", AcademyNameIcons.MOD, 0);
		Player unmarked = decoded("old_world", 0, 0);

		assertEquals("<img=13>Cogsworth", AcademyNameIcons.name(bot, bot.username).toString());
		assertEquals("<img=7>Ardenvale", AcademyNameIcons.name(person, person.username).toString());
		assertEquals("<img=0>Modmark", AcademyNameIcons.name(mod, mod.username).toString());
		assertEquals("Old World", AcademyNameIcons.name(unmarked, unmarked.username).toString());
	}

	/** After a crown the ironman's helm, on a chat line and a menu row (from what the appearance said) and on a clan or private line (which brings it). */
	@Test
	public void aCrownIsFollowedByTheIronmansHelm() {
		AcademyNameIcons.base = 7;
		Player iron = decoded("silver_iron", AcademyNameIcons.MOD, 1 | AcademyNameIcons.ATTR_MOBILE);
		assertEquals("<img=0><img=10>Silver Iron", AcademyNameIcons.name(iron, iron.username).toString());
		assertEquals("<img=1><img=16>Gold Group", AcademyNameIcons.name(decoded("gold_group", AcademyNameIcons.ADMIN, AcademyNameIcons.ATTR_GROUP), JagString.of("Gold Group")).toString());
		assertEquals("<img=10>Iron Alone", AcademyNameIcons.name(decoded("iron_alone", AcademyNameIcons.IRONMAN, 1), JagString.of("Iron Alone")).toString()); // one helm, not two
		assertEquals("<img=0><img=11>Far Away", AcademyNameIcons.line(AcademyNameIcons.MOD, AcademyNameIcons.HARDCORE, JagString.of("Far Away")).toString());
		assertEquals("<img=9>Far Away", AcademyNameIcons.line(0, AcademyNameIcons.COPILOT, JagString.of("Far Away")).toString()); // an AI at the controls
		assertEquals("Player · co-pilot on", AcademyNameIcons.label(AcademyNameIcons.COPILOT, 0));
		assertEquals("Far Away", AcademyNameIcons.line(0, 0, JagString.of("Far Away")).toString());

		Mouse.lastMouseX = 115;
		Mouse.lastMouseY = 52;
		AcademyNameIcons.hover = null;
		AcademyNameIcons.drawn(10, 112, 45, 12, 13, JagString.of("<img=0><img=10>Silver Iron: hello"), 14);
		assertEquals("Ironman · on mobile", AcademyNameIcons.hover); // the helm's label is still that player's
	}

	/** The friends' and ignore lists know a chat line's name whatever stands before it. */
	@Test
	public void aLinesNameIsReadWithoutItsIcons() {
		assertEquals("Silver Iron", AcademyNameIcons.bare(JagString.of("<img=0><img=10>Silver Iron")).toString());
		assertEquals("Mira Pocket", AcademyNameIcons.bare(JagString.of("<img=8>Mira Pocket")).toString());
		assertEquals("Plain", AcademyNameIcons.bare(JagString.of("Plain")).toString());
	}

	@Test
	public void eachKindHasItsIconAndItsSprite() {
		AcademyNameIcons.base = 7;
		int[] kinds = {AcademyNameIcons.HUMAN, AcademyNameIcons.MOBILE, AcademyNameIcons.COPILOT, AcademyNameIcons.IRONMAN, AcademyNameIcons.HARDCORE,
			AcademyNameIcons.ULTIMATE, AcademyNameIcons.BOT, AcademyNameIcons.RL_AGENT, AcademyNameIcons.RESIDENT};
		String[] files = {"human", "mobile", "copilot", "ironman", "hardcore", "ultimate", "bot", "rl_agent", "resident"};
		for (int i = 0; i < kinds.length; i++) {
			assertEquals("<img=" + (7 + i) + ">", AcademyNameIcons.tag(kinds[i]).toString());
			assertEquals(kinds[i], AcademyNameIcons.kindOf(7 + i));
			assertEquals(50601 + i, AcademyNameIcons.sprite(kinds[i]));
		}
		assertEquals("<img=16>", AcademyNameIcons.tag(AcademyNameIcons.GROUP_IRONMAN).toString()); // Group Iron Man's helm after them
		assertEquals(AcademyNameIcons.GROUP_IRONMAN, AcademyNameIcons.kindOf(16));
		assertEquals(50612, AcademyNameIcons.sprite(AcademyNameIcons.GROUP_IRONMAN));
		assertEquals(0, AcademyNameIcons.kindOf(0)); // the cache's crowns are 530's own
		assertEquals(0, AcademyNameIcons.kindOf(17));
		assertEquals("", AcademyNameIcons.tag(0).toString());
	}

	@Test
	public void theSpritesAreMappedOnceEachToTheirPngs() throws Exception {
		String json = new String(Files.readAllBytes(Paths.get("sprites/sprites.json")), StandardCharsets.UTF_8);
		Matcher m = Pattern.compile("\"(\\d+)\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
		Set<String> ids = new HashSet<>();
		while (m.find()) {
			assertEquals("sprite id " + m.group(1) + " is mapped once", true, ids.add(m.group(1)));
		}
		String[] files = {"human", "mobile", "copilot", "ironman", "hardcore", "ultimate", "bot", "rl_agent", "resident"};
		for (int i = 0; i < files.length; i++) {
			assertEquals(true, json.contains("\"" + (50601 + i) + "\": \"academy/name_icons/" + files[i] + ".png\""));
			assertEquals(true, Files.isRegularFile(Paths.get("sprites/academy/name_icons/" + files[i] + ".png")));
		}
		assertEquals(true, json.contains("\"50612\": \"academy/name_icons/group.png\""));
		assertEquals(true, Files.isRegularFile(Paths.get("sprites/academy/name_icons/group.png")));
	}

	@Test
	public void theLabelSaysEveryAttribute() {
		assertEquals("Scripted bot", AcademyNameIcons.label(AcademyNameIcons.BOT, 0));
		assertEquals("RL agent", AcademyNameIcons.label(AcademyNameIcons.RL_AGENT, 0));
		assertEquals("Resident agent", AcademyNameIcons.label(AcademyNameIcons.RESIDENT, 0));
		assertEquals("Player", AcademyNameIcons.label(AcademyNameIcons.HUMAN, 0));
		assertEquals("Player · on mobile", AcademyNameIcons.label(AcademyNameIcons.MOBILE, AcademyNameIcons.ATTR_MOBILE));
		assertEquals("Player · co-pilot on", AcademyNameIcons.label(AcademyNameIcons.COPILOT, AcademyNameIcons.ATTR_COPILOT));
		assertEquals("Ironman", AcademyNameIcons.label(AcademyNameIcons.IRONMAN, 1));
		assertEquals("Ultimate ironman", AcademyNameIcons.label(AcademyNameIcons.ULTIMATE, 3));
		assertEquals("Hardcore ironman · on mobile · co-pilot on",
			AcademyNameIcons.label(AcademyNameIcons.HARDCORE, 2 | AcademyNameIcons.ATTR_MOBILE | AcademyNameIcons.ATTR_COPILOT));
		assertEquals("Resident agent · hardcore ironman", AcademyNameIcons.label(AcademyNameIcons.RESIDENT, 2));
		assertEquals("Moderator", AcademyNameIcons.label(AcademyNameIcons.MOD, 0));
		assertEquals("Group ironman", AcademyNameIcons.label(AcademyNameIcons.GROUP_IRONMAN, AcademyNameIcons.ATTR_GROUP));
		assertEquals("Resident agent · group ironman", AcademyNameIcons.label(AcademyNameIcons.RESIDENT, AcademyNameIcons.ATTR_GROUP));
	}

	@Test
	public void hoveringAnIconInAChatLineOrAMenuRowLabelsThatPlayer() {
		AcademyNameIcons.base = 7;
		decoded("mira_pocket", AcademyNameIcons.MOBILE, AcademyNameIcons.ATTR_MOBILE); // seen: its attributes are remembered by name
		Mouse.lastMouseX = 105;
		Mouse.lastMouseY = 52;
		AcademyNameIcons.hover = null;

		JagString chat = JagString.of("<img=8>Mira Pocket: <col=0000ff>hello");
		AcademyNameIcons.drawn(8, 90, 50, 12, 13, chat, 6); // somewhere else on the line: not hovered
		assertEquals(null, AcademyNameIcons.hover);
		AcademyNameIcons.drawn(8, 100, 45, 12, 13, chat, 6);
		assertEquals("Player · on mobile", AcademyNameIcons.hover);

		AcademyNameIcons.hover = null;
		JagString menu = JagString.of("Attack <img=13>Cogsworth<col=00ff00> (level-45)");
		AcademyNameIcons.drawn(13, 100, 45, 12, 13, menu, 14); // never seen: the kind alone
		assertEquals("Scripted bot", AcademyNameIcons.hover);
	}
}
