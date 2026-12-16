package net.runelite.client.plugins.aispectator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import static net.runelite.client.plugins.aispectator.AiAgentsModel.Act.HOP;
import static net.runelite.client.plugins.aispectator.AiAgentsModel.Act.LOG_IN;
import static net.runelite.client.plugins.aispectator.AiAgentsModel.Act.PAUSE;
import static net.runelite.client.plugins.aispectator.AiAgentsModel.Act.RESUME;
import static net.runelite.client.plugins.aispectator.AiAgentsModel.Act.STOP;
import static net.runelite.client.plugins.aispectator.AiAgentsModel.Act.TAKE_OVER;
import static net.runelite.client.plugins.aispectator.AiAgentsModel.Act.WATCH;

import java.awt.FontMetrics;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.swing.JLabel;
import net.runelite.client.ui.FontManager;
import org.junit.Test;
import rt4.AcademyAgents;

public class AiAgentsModelTest
{
	/** "You" first, then each agent; each row is its main character by name, its other names in the dropdown. */
	@Test
	public void eachRowIsAMainCharacterWithItsAltsUnderIt()
	{
		List<AiAgentsModel.Entry> entries = AiAgentsModel.entries(view(), "kestrel", 6, false);
		List<String> titles = new ArrayList<>();
		entries.forEach(e -> titles.add(e.title));
		assertEquals(Arrays.asList("You", "woody", "elm"), titles);

		AiAgentsModel.Entry you = entries.get(0);
		assertEquals("one row for a name on several worlds", "kestrel", you.main.name);
		assertEquals(Arrays.asList("Express", "Quest"), worlds(you.main));
		assertEquals("the remembered character's world is picked", "kestrel@express", you.main.pick.c.character);
		assertEquals(Arrays.asList("flint"), names(you.alts));

		AiAgentsModel.Entry woody = entries.get(1);
		assertEquals("the agent's row is the character it plays now, not its oldest", "woody_alt", woody.main.name);
		assertEquals(Arrays.asList("woody"), names(woody.alts));
		assertTrue("its row can be watched", woody.main.pick.watch && woody.main.pick.takeOver);

		AiAgentsModel.Entry elm = entries.get(2);
		assertNull("no characters yet: nothing to watch", elm.main);
		assertTrue(elm.alts.isEmpty());
		assertTrue("no account, no list", AiAgentsModel.entries(null, null, 0, false).isEmpty());
	}

	/** A name's world picked by default is this client's, else its most active; any of its worlds can be picked. */
	@Test
	public void aRowPicksItsWorld()
	{
		AiAgentsModel.Named mod = AiAgentsModel.entries(view(), null, 0, false).get(0).main;
		assertEquals("your co-pilot's world outranks the offline one", "kestrel@quest", mod.pick.c.character);
		assertEquals("kestrel@express", mod.at(6).c.character);
		assertEquals("a world it is not on: the default", mod.pick, mod.at(9));
	}

	/** An agent playing none of its characters has its oldest as the row. */
	@Test
	public void anIdleAgentsRowIsItsOldestCharacter()
	{
		AcademyAgents.View v = view();
		v.agents = Arrays.asList(agent("woody", null, ch("woody", "Quest", 8, "offline", "woody", null), ch("woody_alt", "Express", 6, "offline", "woody", null)));
		assertEquals("woody", AiAgentsModel.entries(v, null, 0, false).get(1).main.name);
	}

	/** In the game "You" is the character this client plays. */
	@Test
	public void youIsTheCharacterYouPlay()
	{
		AiAgentsModel.Entry you = AiAgentsModel.entries(view(), "flint", 6, true).get(0);
		assertEquals("flint", you.main.name);
		assertNull("the one you're on has nothing to log in to", you.main.pick.logIn);
		assertEquals(Arrays.asList("kestrel"), names(you.alts));
	}

	/** A character no AI plays logs in (Hop in the game); one an AI plays has Watch, Take over, Pause / Resume and Stop. */
	@Test
	public void eachWorldHasItsStatusAndButtons()
	{
		List<AiAgentsModel.Entry> title = AiAgentsModel.entries(view(), "kestrel", 6, false);
		AiAgentsModel.Line offline = title.get(0).main.at(6), copilot = title.get(0).main.at(8), online = title.get(0).alts.get(0).pick;
		assertEquals("Offline", offline.status);
		assertEquals("Express", offline.world);
		assertEquals("Log in", offline.logIn);
		assertFalse(offline.watch || offline.takeOver || offline.pause || offline.stop || offline.takeBack);
		assertTrue("one of yours goes to an agent", offline.handOver);
		assertEquals("Online", online.status);
		assertEquals("Log in", online.logIn);

		assertEquals("Running", copilot.status);
		assertTrue("a co-pilot's character is watched", copilot.watch && copilot.takeOver && copilot.pause && copilot.stop);
		assertNull(copilot.logIn);
		assertFalse(copilot.resume);
		assertEquals("chopping willows", copilot.line);

		AiAgentsModel.Line hop = AiAgentsModel.entries(view(), "flint", 6, true).get(0).alts.get(0).at(6);
		assertEquals("in the game it is a hop", "Hop", hop.logIn);

		AiAgentsModel.Line paused = title.get(1).alts.get(0).pick;
		assertTrue(paused.resume && paused.stop && paused.takeBack && paused.watch);
		assertFalse(paused.pause || paused.handOver);
	}

	/** A row's icons by state: an AI's character Watch, Take over, Pause or Resume, Stop; nobody's Log in, Hop in the game. */
	@Test
	public void eachStateHasItsIcons()
	{
		List<AiAgentsModel.Entry> title = AiAgentsModel.entries(view(), "kestrel", 6, false);
		assertEquals(Arrays.asList(WATCH, TAKE_OVER, PAUSE, STOP), title.get(0).main.at(8).acts());
		assertEquals(Arrays.asList(WATCH, TAKE_OVER, RESUME, STOP), title.get(1).alts.get(0).pick.acts());
		assertEquals(Arrays.asList(LOG_IN), title.get(0).main.at(6).acts());
		assertEquals(Arrays.asList(HOP), AiAgentsModel.entries(view(), "flint", 6, true).get(0).alts.get(0).at(6).acts());
		assertEquals("your co-pilot on the character you play", Arrays.asList(PAUSE, STOP),
			AiAgentsModel.entries(view(), "kestrel", 8, true).get(0).main.at(8).acts());
		assertEquals("stopping: nothing more to stop", Arrays.asList(WATCH, TAKE_OVER),
			new AiAgentsModel.Line(ch("oakley", "Express", 6, "stopping", "oak", null), true, false, false).acts());
	}

	/** A row says one thing: hitpoints in danger first, else what it is doing, else its state; offline yours are logged out. */
	@Test
	public void eachRowSaysOneStatus()
	{
		AcademyAgents.Char low = ch("brindle", "Express", 6, "running", "woody", "killing hill giants");
		low.hp = 12;
		low.maxHp = 74;
		assertEquals(AiAgentsModel.Kind.DANGER, AiAgentsModel.status(low).kind);
		assertEquals("12/74 hitpoints", AiAgentsModel.status(low).text);

		AiAgentsModel.Status doing = AiAgentsModel.status(hp(ch("brindle", "Express", 6, "running", "woody", "killing hill giants"), 30, 74, 0));
		assertEquals("under a half, outside the Wilderness: not yet", AiAgentsModel.Kind.DOING, doing.kind);
		assertEquals("killing hill giants", doing.text);
		assertEquals("under a half in the Wilderness: danger", AiAgentsModel.Kind.DANGER,
			AiAgentsModel.status(hp(ch("brindle", "Express", 6, "running", "woody", "revenants"), 30, 74, 28)).kind);
		assertEquals("Running", AiAgentsModel.status(ch("oak", "Express", 6, "running", "oak", null)).text);

		assertEquals(AiAgentsModel.Kind.PAUSED, AiAgentsModel.status(hp(ch("ironwren", "Express", 6, "paused", null, "slayer"), 70, 70, 0)).kind);
		assertEquals("a paused one in danger still says so", AiAgentsModel.Kind.DANGER,
			AiAgentsModel.status(hp(ch("ironwren", "Express", 6, "paused", null, "slayer"), 5, 70, 0)).kind);
		assertEquals(AiAgentsModel.Kind.WAITING, AiAgentsModel.status(ch("quillon", "Quest", 8, "waiting", null, "the next task")).kind);
		assertEquals("Logged out", AiAgentsModel.status(ch("fleetview", "Express", 6, "offline", null, null)).text);
		assertEquals(AiAgentsModel.Kind.OFFLINE, AiAgentsModel.status(ch("thornby", "Express", 6, "offline", "woody", null)).kind);
		assertEquals("an offline one's last hitpoints are no danger", AiAgentsModel.Kind.OFFLINE,
			AiAgentsModel.status(hp(ch("thornby", "Express", 6, "offline", "woody", null), 1, 70, 0)).kind);
	}

	/** The watched row's second line: total level and rank, and the places climbed since yesterday. */
	@Test
	public void theWatchedRowSaysTotalAndRank()
	{
		AcademyAgents.Char c = ch("kestrel", "Express", 6, "running", null, "chopping willows");
		assertNull("nothing known, no line", AiAgentsModel.standing(c));
		c.total = 1273;
		c.rank = 1204;
		c.rankYesterday = 1216;
		assertEquals("Total 1,273   Rank 1,204", AiAgentsModel.standing(c));
		assertEquals(12, AiAgentsModel.climbed(c));
		c.rankYesterday = null;
		assertEquals(0, AiAgentsModel.climbed(c));
	}

	private static AcademyAgents.Char hp(AcademyAgents.Char c, int hp, int max, int wilderness)
	{
		c.hp = hp;
		c.maxHp = max;
		c.wilderness = wilderness;
		return c;
	}

	/** Agents with nobody in a world come after the rest, in the world's order. */
	@Test
	public void offlineAgentsSortLast()
	{
		AcademyAgents.View v = view();
		v.agents = Arrays.asList(agent("ash", null, ch("ashen", "Express", 6, "offline", "ash", null)), agent("elm", null),
			agent("woody", "spark", ch("woody", "Quest", 8, "running", "woody", "mining")));
		List<String> titles = new ArrayList<>();
		AiAgentsModel.entries(v, null, 0, false).forEach(e -> titles.add(e.title));
		assertEquals(Arrays.asList("You", "woody", "ash", "elm"), titles);
	}

	private static final FontMetrics FM = new JLabel().getFontMetrics(FontManager.getRunescapeSmallFont());

	/** An action line wraps between words to two lines at most; the rest is cut after a whole word and ended "…". */
	@Test
	public void longTextWrapsToTwoLinesThenEndsInAnEllipsis()
	{
		String text = "walking to the Seers' Village bank to deposit the yew logs before going back to the trees by the church";
		int width = 150;
		List<String> lines = AiAgentsModel.wrap(text, FM, width, 2);
		assertEquals(2, lines.size());
		for (String l : lines)
		{
			assertTrue(l + " fits", FM.stringWidth(l) <= width);
		}
		assertTrue("the last line ends in the ellipsis", lines.get(1).endsWith(AiAgentsModel.ELLIPSIS));
		String kept = lines.get(1).substring(0, lines.get(1).length() - 1);
		assertTrue("both lines break between words", text.startsWith(lines.get(0) + " " + kept + " "));

		assertEquals("short text stays whole", Collections.singletonList("fishing"), AiAgentsModel.wrap("fishing", FM, width, 2));
		List<String> word = AiAgentsModel.wrap("Llanfairpwllgwyngyllgogerychwyrndrobwllllantysiliogogogoch", FM, 60, 2);
		assertEquals("a word wider than the line is cut, never without the ellipsis", 1, word.size());
		assertTrue(word.get(0).endsWith(AiAgentsModel.ELLIPSIS) && FM.stringWidth(word.get(0)) <= 60);
		assertEquals("a name that fits is whole", "Quest Bot", AiAgentsModel.fit("Quest Bot", FM, 100));
	}

	/** The hotkeys watch the next character an AI plays round the end, skipping the one watched and this client's own. */
	@Test
	public void theHotkeysWatchTheNextCharacterAnAiPlays()
	{
		List<AcademyAgents.Char> playing = AcademyAgents.playing(view());
		assertEquals(Arrays.asList("kestrel@quest", "woody@quest", "woody_alt@express"), characters(playing));
		assertEquals("woody@quest", AiAgentsModel.next(playing, "kestrel", null, 8, 1).character);
		assertEquals("round the end", "kestrel@quest", AiAgentsModel.next(playing, "woody_alt", null, 6, 1).character);
		assertEquals("woody_alt@express", AiAgentsModel.next(playing, "kestrel", null, 8, -1).character);
		assertEquals("first from none", "kestrel@quest", AiAgentsModel.next(playing, null, null, 8, 1).character);
		assertEquals("its own character skipped", "woody@quest", AiAgentsModel.next(playing, null, "kestrel", 8, 1).character);
		assertNull(AiAgentsModel.next(playing.subList(0, 1), "kestrel", null, 8, 1));
	}

	private static List<String> names(List<AiAgentsModel.Named> named)
	{
		List<String> out = new ArrayList<>();
		named.forEach(n -> out.add(n.name));
		return out;
	}

	private static List<String> worlds(AiAgentsModel.Named n)
	{
		List<String> out = new ArrayList<>();
		n.worlds.forEach(l -> out.add(l.world));
		return out;
	}

	private static List<String> characters(List<AcademyAgents.Char> chars)
	{
		List<String> out = new ArrayList<>();
		chars.forEach(c -> out.add(c.character));
		return out;
	}

	static AcademyAgents.View view()
	{
		AcademyAgents.View v = new AcademyAgents.View();
		v.account = "kestrel";
		v.own = Arrays.asList(ch("kestrel", "Express", 6, "offline", null, null), ch("kestrel", "Quest", 8, "running", null, "chopping willows"),
			ch("flint", "Express", 6, "online", null, null));
		v.agents = Arrays.asList(agent("woody", "spark", ch("woody", "Quest", 8, "paused", "woody", "mining"),
			ch("woody_alt", "Express", 6, "running", "woody", "fishing")), agent("elm", null));
		return v;
	}

	static AcademyAgents.Char ch(String name, String world, int id, String status, String agent, String line)
	{
		AcademyAgents.Char c = new AcademyAgents.Char();
		c.name = name;
		c.worldName = world;
		c.world = world.toLowerCase();
		c.character = name + "@" + c.world;
		c.worldId = id;
		c.number = id;
		c.status = status;
		c.agent = agent;
		c.line = line;
		return c;
	}

	static AcademyAgents.Agent agent(String name, String machine, AcademyAgents.Char... chars)
	{
		AcademyAgents.Agent a = new AcademyAgents.Agent();
		a.name = name;
		a.machine = machine;
		a.characters = Arrays.asList(chars);
		return a;
	}
}
