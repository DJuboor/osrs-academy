package net.runelite.client.plugins.aispectator;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Test;

public class AiSpectatorViewTest
{
	/** A route's dots run along each piece between tile centres, one every spacing back from its end, on the plane shown
	 *  and in the scene only; no line joins two pieces (a crossing between them). */
	@Test
	public void aRoutesDotsFollowItsPiecesOnThePlaneShown()
	{
		List<int[]> path = Arrays.asList(new int[] {3200, 3200, 0, 1}, new int[] {3202, 3200, 0, 0}, new int[] {3210, 3210, 1, 1}, new int[] {3210, 3212, 1, 0});
		List<int[]> ground = AiSpectatorView.dots(path, 3150, 3150, 0, 64, 104, null);
		int start = 50 * 128 + 64;
		assertEquals(Arrays.asList(start, start + 64, start + 128, start + 192), ground.stream().map(d -> d[0]).sorted().collect(Collectors.toList()));
		assertTrue("one floor's dots stay on it", ground.stream().allMatch(d -> d[1] == start));
		assertEquals(4, AiSpectatorView.dots(path, 3150, 3150, 1, 64, 104, null).size());
		assertTrue("out of the scene", AiSpectatorView.dots(path, 2000, 2000, 0, 64, 104, null).isEmpty());
	}

	/** The walk under way is drawn from the character's own place (mid-step), its tiles behind it dropped; the dots are
	 *  evenly spaced round a corner and stay where they were on the ground as the character walks on; a character far
	 *  off the line leaves it as sent. */
	@Test
	public void theLineStartsAtTheCharacterWithAnEvenDashThatHoldsStill()
	{
		// four tiles east, then three north: an L of 7 tiles (896 local units)
		List<int[]> path = Arrays.asList(new int[] {3200, 3200, 0, 1}, new int[] {3204, 3200, 0, 0}, new int[] {3204, 3203, 0, 0});
		int x0 = 50 * 128 + 64, cornerX = x0 + 4 * 128;
		List<int[]> all = AiSpectatorView.dots(path, 3150, 3150, 0, 40, 104, null);
		assertEquals("one every 40 along the whole L", 896 / 40, all.size());
		List<Integer> east = all.stream().filter(d -> d[1] == x0).map(d -> d[0]).sorted().collect(Collectors.toList());
		List<Integer> north = all.stream().filter(d -> d[0] == cornerX && d[1] > x0).map(d -> d[1]).sorted().collect(Collectors.toList());
		for (int i = 1; i < east.size(); i++)
		{
			assertEquals(40, east.get(i) - east.get(i - 1), 1);
		}
		for (int i = 1; i < north.size(); i++)
		{
			assertEquals(40, north.get(i) - north.get(i - 1), 1);
		}
		assertEquals("even round the corner", 40, (cornerX - east.get(east.size() - 1)) + (north.get(0) - x0), 1);
		// the character a tile and a half along: nothing behind it, and every dot ahead exactly where it was
		int[] here = {x0 + 192, x0};
		List<int[]> ahead = AiSpectatorView.dots(path, 3150, 3150, 0, 40, 104, here);
		assertTrue(ahead.stream().noneMatch(d -> d[1] == x0 && d[0] < here[0]));
		assertEquals(all.stream().filter(d -> d[1] != x0 || d[0] >= here[0]).map(Arrays::toString).collect(Collectors.toSet()),
			ahead.stream().map(Arrays::toString).collect(Collectors.toSet()));
		// a step off the tiles' centres (mid-step on a diagonal): the line starts there and goes on from the corner
		List<double[]> line = AiSpectatorView.fromHere(Arrays.asList(new double[] {0, 0}, new double[] {512, 0}, new double[] {512, 384}), new int[] {200, 10});
		assertArrayEquals(new double[] {200, 10}, line.get(0), 0);
		assertEquals(3, line.size());
		// eight tiles along a longer walk since the world sent it: still drawn from the character
		assertArrayEquals(new double[] {1024, 0}, AiSpectatorView.fromHere(Arrays.asList(new double[] {0, 0}, new double[] {640, 0}, new double[] {2560, 0}), new int[] {1024, 0}).get(0), 0);
		assertEquals("far off the line: as sent", all.size(), AiSpectatorView.dots(path, 3150, 3150, 0, 40, 104, new int[] {x0 - 1000, x0 - 1000}).size());
	}

	/** The status word: paused; waiting in copilot_wait for its player; acting (a click within three seconds, or walking); else thinking. */
	@Test
	public void theStatusSaysWhatTheAiIsDoing()
	{
		assertEquals("Paused", AiSpectatorView.status("paused", true, 0, true));
		assertEquals("Waiting", AiSpectatorView.status("running", true, 0, false));
		assertEquals("Running", AiSpectatorView.status("running", false, 1200, false));
		assertEquals("Running", AiSpectatorView.status("running", false, 60_000, true));
		assertEquals("Thinking", AiSpectatorView.status("running", false, 4000, false));
	}

	/** The stats: XP an hour over the time played (none before half a minute), short numbers, times, the top skills,
	 *  the loot's worth at the guide price (gains less losses) and the danger line. */
	@Test
	public void theStatsAreWorkedOutFromTheSessionsCounts()
	{
		assertEquals(30_000, AiSpectatorView.perHour(15_000, 30 * 60_000));
		assertEquals(0, AiSpectatorView.perHour(500, 20_000));
		assertEquals("4:05", AiSpectatorView.duration(245_000));
		assertEquals("1:02:03", AiSpectatorView.duration(3_723_000));
		Map<String, Long> xp = new HashMap<>();
		xp.put("Fishing", 300L);
		xp.put("Woodcutting", 9000L);
		xp.put("Cooking", 4000L);
		xp.put("Attack", 0L);
		List<Map.Entry<String, Long>> top = AiSpectatorView.topSkills(xp, 2);
		assertEquals(Arrays.asList("Woodcutting", "Cooking"), Arrays.asList(top.get(0).getKey(), top.get(1).getKey()));
		Map<String, Long> items = new HashMap<>();
		items.put("1519", 10L); // willow logs, gained
		items.put("995", -500L); // coins, spent
		assertEquals(10 * 40 - 500, AiSpectatorView.lootValue(items, id -> id == 1519 ? 40 : id == 995 ? 1 : 0));
		assertTrue(AiSpectatorView.danger(10, 40, 40));
		assertFalse(AiSpectatorView.danger(16, 40, 40));
		assertFalse("dead is no danger to warn of", AiSpectatorView.danger(0, 40, 40));
	}

	/** Numbers in k, m and b: one decimal under 100 of the unit, none from 100 (rounding up into the next width too). */
	@Test
	public void numbersAreShortWithOneDecimalUnderAHundred()
	{
		assertEquals("950", AiSpectatorView.shortNumber(950));
		assertEquals("1.0k", AiSpectatorView.shortNumber(1000));
		assertEquals("12.3k", AiSpectatorView.shortNumber(12_340));
		assertEquals("100k", AiSpectatorView.shortNumber(99_950));
		assertEquals("171k", AiSpectatorView.shortNumber(171_300));
		assertEquals("1.0m", AiSpectatorView.shortNumber(999_600));
		assertEquals("1.7m", AiSpectatorView.shortNumber(1_690_000));
		assertEquals("123m", AiSpectatorView.shortNumber(123_400_000));
		assertEquals("2.1b", AiSpectatorView.shortNumber(2_100_000_000));
		assertEquals("-25.0k", AiSpectatorView.shortNumber(-25_000));
	}

	/** A line fits its width: whole when it does, else cut after the last word that fits (its trailing punctuation
	 *  dropped) with an ellipsis; a single word too long is cut inside. */
	@Test
	public void aLineIsCutAtAWordToFit()
	{
		java.util.function.ToIntFunction<String> px = s -> s.length() * 6; // six pixels a character
		assertEquals("pack full: banking at Draynor", AiSpectatorView.fit("pack full:  banking at Draynor ", 200, px));
		String cut = AiSpectatorView.fit("Heading east to the goblin pen past the general store", 20 * 6, px);
		assertEquals("Heading east to the…", cut);
		assertTrue(px.applyAsInt(cut) <= 20 * 6);
		assertEquals("pack full…", AiSpectatorView.fit("pack full: banking at Draynor", 11 * 6, px));
		assertEquals("Supe…", AiSpectatorView.fit("Supercalifragilistic", 5 * 6, px));
	}

	/** The stats table: the rate column ends at the panel's edge and the XP column a rate's width and a gap before it,
	 *  whatever the numbers; the world's skill names find the client's icons; kills are a total and the top kind. */
	@Test
	public void theStatsTableLinesUp()
	{
		assertArrayEquals(new int[] {146, 194}, AiSpectatorView.columns(200, 6, 40, 8));
		assertEquals(net.runelite.api.Skill.RUNECRAFT, AiSpectatorView.skill("Runecrafting"));
		assertEquals(net.runelite.api.Skill.WOODCUTTING, AiSpectatorView.skill("Woodcutting"));
		assertEquals(net.runelite.api.Skill.DUNGEONEERING, AiSpectatorView.skill("Dungeoneering"));
		Map<String, Integer> kills = new HashMap<>();
		kills.put("Brawler", 4);
		kills.put("Shifter", 4);
		kills.put("Portal", 3);
		assertArrayEquals(new String[] {"11", "Brawler 4"}, AiSpectatorView.kills(kills));
		assertArrayEquals(new String[] {"2", "Goblin"}, AiSpectatorView.kills(Map.of("Goblin", 2)));
		assertNull(AiSpectatorView.kills(new HashMap<>()));
	}

	/** Pause / Resume and Stop show under the mouse or when set to always show, and never in streamer mode. */
	@Test
	public void theControlsHideUnlessHoveredOrSet()
	{
		assertFalse(AiSpectatorView.showControls(false, false, false));
		assertTrue(AiSpectatorView.showControls(false, false, true));
		assertTrue(AiSpectatorView.showControls(false, true, false));
		assertFalse(AiSpectatorView.showControls(true, true, true));
	}

	/** The inventory's changes item by item, and a long line wrapped (the goal's tip) in at most so many lines. */
	@Test
	public void itemChangesAndWrappedLines()
	{
		Map<Integer, Integer> before = new HashMap<>(), after = new HashMap<>();
		before.put(1511, 3);
		before.put(590, 1);
		after.put(590, 1);
		after.put(1519, 2);
		Map<Integer, Integer> d = AiSpectatorView.diff(before, after);
		assertEquals(2, d.size());
		assertEquals(-3, (int) d.get(1511));
		assertEquals(2, (int) d.get(1519));
		assertEquals(Arrays.asList("pack full: banking at", "Draynor"), AiSpectatorView.wrap("pack full: banking at Draynor", 22, 2));
		List<String> cut = AiSpectatorView.wrap("one two three four five six seven", 9, 2);
		assertEquals(2, cut.size());
		assertTrue(cut.get(1), cut.get(1).endsWith("..."));
	}

	/** Over the head one line at a time: the AI's newest, whole or cut at a word, never wrapped onto a second; none of the
	 *  AI's while the game shows the character's own overhead chat. */
	@Test
	public void theOverheadIsOneLine()
	{
		assertEquals("chopping willows", AiSpectatorView.overhead("chopping willows", false, 30, String::length));
		String cut = AiSpectatorView.overhead("pack full: banking at Draynor, then back to the willows by the river", false, 30, String::length);
		assertTrue(cut, cut.length() <= 30 && cut.endsWith(AiSpectatorView.ELLIPSIS) && !cut.contains("\n"));
		assertNull("the game's own overhead is showing", AiSpectatorView.overhead("chopping willows", true, 30, String::length));
		assertNull(AiSpectatorView.overhead(null, false, 30, String::length));
	}

	/** A click is drawn once: an answer's clicks already seen are not again, an old one when the plugin starts is not
	 *  replayed, and a new watch (numbered from 1 again, after a relog) is new. */
	@Test
	public void eachClickIsDrawnOnce()
	{
		AiSpectatorPlugin plugin = new AiSpectatorPlugin();
		plugin.took(view(10_000, click(4, 1_000), click(5, 9_500)), 0);
		assertEquals("the old click is not replayed", 1, plugin.arrived.size());
		plugin.arrived.clear();
		plugin.took(view(10_500, click(5, 9_500), click(6, 10_400)), 0);
		assertEquals(6, plugin.arrived.poll().seq);
		assertTrue(plugin.arrived.isEmpty());
		plugin.took(view(20_000, click(1, 19_900)), 0);
		assertEquals(1, plugin.arrived.poll().seq);
	}

	private static AiSpectatorView view(long now, AiSpectatorView.Action... actions)
	{
		AiSpectatorView v = new AiSpectatorView();
		v.active = true;
		v.state = "running";
		v.now = now;
		v.actions = Arrays.asList(actions);
		return v;
	}

	private static AiSpectatorView.Action click(long seq, long t)
	{
		AiSpectatorView.Action a = new AiSpectatorView.Action();
		a.seq = seq;
		a.t = t;
		a.kind = "npc";
		a.label = "Chop down Willow";
		return a;
	}
}
