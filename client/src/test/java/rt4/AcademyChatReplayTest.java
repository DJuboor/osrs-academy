package rt4;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

/**
 * The chat box a client fills when its filter's hidden public lines come back late (the world held them, server
 * ChatFilter) is the one it filled when every line came as it was said: each replayed line lands where it would have.
 */
public class AcademyChatReplayTest {
	private static final long STRANGER = JagString.parse("stranger").encode37();

	@Before
	public void emptyChat() {
		Arrays.fill(Chat.messages, null);
		Arrays.fill(Chat.names, null);
		Arrays.fill(Chat.types, 0);
		Arrays.fill(Chat.times, 0);
	}

	private static JagString name() {
		return JagString.concatenate(new JagString[]{AcademyNameIcons.tag(0), Base37.decode37(STRANGER).toTitleCase()});
	}

	private static List<String> box() {
		List<String> lines = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			lines.add(Chat.types[i] + " " + Chat.names[i] + ": " + Chat.messages[i]);
		}
		return lines;
	}

	private static void pause() throws InterruptedException {
		Thread.sleep(150); // wide of the decoding's time and the clock's grain
	}

	@Test
	public void replayedLinesLandWhereTheyWouldHaveCome() throws InterruptedException {
		String[] said = {"hello there", "anyone selling lobbies"};
		// as before: every line as it was said, between the game's messages
		Chat.add(JagString.EMPTY, 0, JagString.parse("Welcome"));
		pause();
		Chat.add(-1, 2, Font.escape(JagString.parse(said[0]).encodeMessage()), null, name());
		pause();
		Chat.add(JagString.EMPTY, 0, JagString.parse("You catch a shrimp."));
		pause();
		Chat.add(-1, 2, Font.escape(JagString.parse(said[1]).encodeMessage()), null, name());
		pause();
		Chat.add(JagString.EMPTY, 0, JagString.parse("You catch a shrimp."));
		List<String> before = box();

		emptyChat();
		// now: the public lines held back, and sent with their age once the filter shows them
		long[] at = new long[2];
		Chat.add(JagString.EMPTY, 0, JagString.parse("Welcome"));
		pause();
		at[0] = System.currentTimeMillis();
		pause();
		Chat.add(JagString.EMPTY, 0, JagString.parse("You catch a shrimp."));
		pause();
		at[1] = System.currentTimeMillis();
		pause();
		Chat.add(JagString.EMPTY, 0, JagString.parse("You catch a shrimp."));
		pause();
		for (int i = 0; i < 2; i++) {
			long age = System.currentTimeMillis() - at[i];
			assertEquals(true, AcademyChatReplay.replayed(JagString.parse(AcademyChatReplay.MARK + age + ":0:" + STRANGER + ":" + said[i])));
		}
		assertEquals(before, box());
	}

	@Test
	public void otherGameMessagesAreNotReplays() {
		assertEquals(false, AcademyChatReplay.replayed(JagString.parse("You catch a shrimp.")));
	}
}
