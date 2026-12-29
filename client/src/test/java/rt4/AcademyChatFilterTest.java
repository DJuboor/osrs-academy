package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

public class AcademyChatFilterTest {
	@After
	public void off() {
		AcademyChatFilter.on = false;
		Chat.messages[0] = null;
	}

	/** What a skill, a meal or a potion says each time is routine; a level, a find, a warning or a full pack is not. */
	@Test
	public void routineLinesAreKnownByTheirWords() {
		for (String s : new String[] {"You manage to mine some adamantite.", "You get some yew logs.", "You swing your hatchet at the tree.", "You catch a lobster.",
			"You place the required ores and attempt to create a bar of Bronze.", "You retrieve a bar of bronze.", "You accidentally burn the lobster.",
			"You pick the man's pocket.", "You bury the bones.", "You eat the shark.", "It heals some health.", "<col=0000ff>You drink some of your prayer potion."}) {
			assertTrue(s, AcademyChatFilter.routine(s));
		}
		for (String s : new String[] {"You just found a sapphire!", "You've just advanced a Smithing level! You have reached level 70.", "Your inventory is too full to hold any more logs.",
			"You do not have enough space in your inventory, so you drop the gem on the floor.", "You get some loot.", "Oh dear, you are dead!", "You have been poisoned.", "Welcome to Express."}) {
			assertFalse(s, AcademyChatFilter.routine(s));
		}
	}

	/** Only a game message is hidden, and only with the filter on. */
	@Test
	public void theFilterHidesRoutineGameLinesOnly() {
		Chat.messages[0] = JagString.of("You bury the bones.");
		Chat.types[0] = 0;
		assertFalse(AcademyChatFilter.hides(0));
		AcademyChatFilter.on = true;
		assertTrue(AcademyChatFilter.hides(0));
		Chat.types[0] = 2; // a player's own words
		assertFalse(AcademyChatFilter.hides(0));
	}

	/** The Game tab offers On and Filter after View, and says which it is on. */
	@Test
	public void theGameTabGetsItsOptions() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[AcademyChatFilter.IFACE + 1][];
			Component[] bar = new Component[AcademyChatFilter.LABEL + 1];
			for (int i = 0; i < bar.length; i++) {
				bar[i] = new Component();
				bar[i].id = AcademyChatFilter.IFACE << 16 | i;
			}
			bar[AcademyChatFilter.BUTTON].ops = new JagString[] {JagString.of("View")};
			InterfaceList.components[AcademyChatFilter.IFACE] = bar;
			AcademyChatFilter.loaded(AcademyChatFilter.IFACE);
			assertEquals("Filter", bar[AcademyChatFilter.BUTTON].ops[2].toString());
			assertEquals("Game<br><col=00ff00>On", bar[AcademyChatFilter.LABEL].text.toString());
		} finally {
			InterfaceList.components = saved;
		}
	}
}
