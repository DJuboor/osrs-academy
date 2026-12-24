package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The login box's windows: HOME's characters, the accounts this computer remembers, and what their clicks open. */
public class AcademyLoginScreensTest {
	// the box's frame: the box at (203, 170), its centre column 383; the lists' rows 18 px from row 32
	private static final int CX = 383, BOX_Y = 170, ROW_Y = BOX_Y + AcademyLogin.LIST_TOP + 9, RIGHT = CX + AcademyLogin.LIST_W / 2;

	private int world;

	@Before
	public void zandersHome() {
		world = client.worldListId;
		client.worldListId = 6;
		AcademyLogin.accounts = AcademyAccounts.parse("{}");
		AcademyLogin.memory = new AcademyAccounts.Account("Zander", "T0ken", 0L);
		AcademyLogin.memory.character = "gwen";
		AcademyCharacters.account = "zander";
		AcademyCharacters.state = "";
		AcademyCharacters.list = Arrays.asList(
			new AcademyCharacters.Char("zander", "express", 6, 2, 126, 2000, false, "nobody"),
			new AcademyCharacters.Char("gwen", "express", 6, 2, 3, 34, false, "ai"));
		AcademyLogin.status = "";
		AcademyLogin.scroll = 0;
		AcademyLogin.screen = AcademyLogin.HOME;
	}

	@After
	public void back() {
		client.worldListId = world;
		AcademyLogin.memory = null;
		AcademyLogin.pendingName = null;
		AcademyLogin.deleting = null;
		AcademyLogin.status = "";
		AcademyLogin.screen = AcademyLogin.WELCOME;
		AcademyCharacters.account = "";
		AcademyCharacters.list = Collections.emptyList();
	}

	@Test
	public void homeListsTheLastChosenFirstThenByProgress() {
		List<AcademyCharacters.Char> chars = Arrays.asList(
			new AcademyCharacters.Char("gwen", "express", 6, 2, 3, 34, false, "nobody"),
			new AcademyCharacters.Char("zander", "express", 6, 2, 126, 2000, false, "nobody"),
			new AcademyCharacters.Char("kestrel", "quest", 8, 3, 60, 900, false, "ai"));
		List<String> order = names(AcademyLogin.homeOrder(chars, "kestrel"));
		assertEquals(Arrays.asList("kestrel", "zander", "gwen"), order);
		assertEquals("none chosen: by progress", Arrays.asList("zander", "kestrel", "gwen"), names(AcademyLogin.homeOrder(chars, "nobody")));
	}

	/** Welcome back: the last character in one click, and the list a click away. */
	@Test
	public void welcomeBackPlaysTheLastCharacterOrOpensTheList() {
		AcademyLogin.screen = AcademyLogin.PLAY;
		AcademyLogin.click(CX, BOX_Y + 94);
		assertEquals("gwen", AcademyLogin.pendingName);
		AcademyLogin.pendingName = null;
		AcademyLogin.click(CX, BOX_Y + 150);
		assertEquals(AcademyLogin.HOME, AcademyLogin.screen);
		assertNull(AcademyLogin.pendingName);
	}

	/** The line a phone's keyboard must leave in sight is the one being typed on, field by field. */
	@Test
	public void theTypedLineFollowsTheField() {
		AcademyLogin.screen = AcademyLogin.CREATE;
		AcademyLogin.field = 0;
		int name = AcademyLogin.typedLine();
		assertEquals(BOX_Y + 57, name);
		AcademyLogin.field = 2;
		assertEquals("the third field", name + 44, AcademyLogin.typedLine());
		AcademyLogin.field = 0;
		AcademyLogin.screen = AcademyLogin.HOME;
		assertEquals("nothing is typed there", -1, AcademyLogin.typedLine());
	}

	/** Its button names the account's own choice before the list has come, and one that exists after. */
	@Test
	public void welcomeBackNamesACharacterTheAccountHas() {
		AcademyLogin.memory.character = "deleted";
		assertEquals("zander", AcademyLogin.last(AcademyLogin.memory));
		AcademyCharacters.list = Collections.emptyList();
		assertEquals("deleted", AcademyLogin.last(AcademyLogin.memory));
	}

	/** Signed in without Remember me, a row plays from the token kept in memory. */
	@Test
	public void aRowClickPlaysItsCharacter() {
		AcademyLogin.click(CX - 100, ROW_Y + AcademyLogin.ROW_H);
		assertEquals("zander", AcademyLogin.pendingName);
		assertEquals(AcademyLogin.HOME, AcademyLogin.screen);
	}

	@Test
	public void aHoveredRowsXOpensDelete() {
		AcademyLogin.click(RIGHT - 15 + 3, ROW_Y);
		assertEquals(AcademyLogin.DELETE, AcademyLogin.screen);
		assertEquals("gwen", AcademyLogin.deleting.name);
		assertNull(AcademyLogin.pendingName);
	}

	@Test
	public void switchAccountListsTheAccountsAndTheirXAsksFirst() {
		AcademyLogin.click(463, BOX_Y + 148);
		assertEquals(AcademyLogin.ACCOUNTS, AcademyLogin.screen);
		AcademyLogin.accounts.played(AcademyLogin.world(), "Zander", 1L);
		AcademyLogin.accounts.played(AcademyLogin.world(), "Woox", 2L);
		AcademyLogin.click(RIGHT - 18 + 3, ROW_Y + AcademyLogin.ROW_H);
		assertEquals(AcademyLogin.CONFIRM, AcademyLogin.screen);
		AcademyLogin.click(463, BOX_Y + 148); // Cancel: nothing is removed
		assertEquals(AcademyLogin.ACCOUNTS, AcademyLogin.screen);
		assertEquals(2, AcademyLogin.accounts.all(AcademyLogin.world()).size());
	}

	@Test
	public void aNewCharacterIsMadeOnTheSelectedWorld() {
		List<AcademyCharacters.World> worlds = Arrays.asList(new AcademyCharacters.World("express", 6, 2), new AcademyCharacters.World("quest", 8, 3));
		assertEquals("quest", AcademyLogin.newCharWorld(worlds, 8).key);
		assertNull("a world that takes none", AcademyLogin.newCharWorld(worlds, 7));
	}

	/** A message is a line under the title, never the title: sentence case, wrapped to two lines where it is long. */
	@Test
	public void aMessageIsASentenceUnderTheTitle() {
		assertEquals(Collections.singletonList("Invalid username or password."), AcademyLogin.lines("invalid username or password", String::length));
		assertEquals(Arrays.asList("That code is not right.", "Each works once."), AcademyLogin.lines("That code is not right.\nEach works once.", String::length));
		String ban = "x".repeat(200) + " " + "y".repeat(100) + " " + "z".repeat(100);
		assertEquals(Arrays.asList("X".concat("x".repeat(199)) + " " + "y".repeat(100), "z".repeat(100) + "."), AcademyLogin.lines(ban, String::length));
		assertEquals(Collections.emptyList(), AcademyLogin.lines("", String::length));
	}

	@Test
	public void aDeletesAnswerSaysWhyNot() {
		assertNull(AcademyLogin.deleteMessage(Collections.singletonMap("ok", true)));
		assertEquals("That password is not right.", AcademyLogin.deleteMessage(Collections.singletonMap("error", "login")));
		java.util.Map<String, Object> refused = new java.util.HashMap<>();
		refused.put("error", "refused");
		refused.put("why", "gwen@express is logged in: log it out first");
		assertEquals("gwen@express is logged in: log it out first", AcademyLogin.deleteMessage(refused));
	}

	private static List<String> names(List<AcademyCharacters.Group> gs) {
		List<String> out = new java.util.ArrayList<>();
		for (AcademyCharacters.Group g : gs) {
			out.add(g.name);
		}
		return out;
	}
}
