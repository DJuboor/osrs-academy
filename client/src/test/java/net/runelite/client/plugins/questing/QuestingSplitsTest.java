package net.runelite.client.plugins.questing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class QuestingSplitsTest
{
	@Test
	public void timesAndDeltasReadAsTheBoardsWriteThem()
	{
		assertEquals("0:36.8", QuestingSplits.time(92, 400));
		assertEquals("1:31.2", QuestingSplits.time(228, 400));
		assertEquals("+0.8", QuestingSplits.delta(78, 76, 400));
		assertEquals("-1.2", QuestingSplits.delta(49, 52, 400));
		assertEquals("+0.0", QuestingSplits.delta(5, 5, 400));
		assertEquals("Start", QuestingSplits.name("start"));
		assertEquals("Deliver cake", QuestingSplits.name("deliver-cake"));
	}

	@Test
	public void aSplitIsColouredAsLiveSplitDoes()
	{
		assertEquals(QuestingSplits.BEST_SEGMENT, QuestingSplits.colour(12, 13, 12, 13, 0));
		assertEquals(QuestingSplits.AHEAD_GAINING, QuestingSplits.colour(49, 52, 37, 30, -1));
		assertEquals(QuestingSplits.AHEAD_LOSING, QuestingSplits.colour(50, 52, 37, 30, -5));
		assertEquals(QuestingSplits.BEHIND_LOSING, QuestingSplits.colour(78, 76, 29, 24, -3));
		assertEquals(QuestingSplits.BEHIND_GAINING, QuestingSplits.colour(78, 76, 29, 24, 4));
	}

	@Test
	public void thePanelHasALineAStepTheOneUnderWayLit()
	{
		Map<String, Object> run = new HashMap<>();
		run.put("tickMs", 400.0);
		run.put("steps", List.of("start", "pot", "bucket", "egg"));
		run.put("splits", Map.of("start", 0.0, "pot", 12.0));
		run.put("step", "bucket");
		run.put("best", Map.of("ticks", 228.0, "splits", Map.of("start", 0.0, "pot", 13.0, "bucket", 52.0, "egg", 76.0)));
		List<QuestingSplits.Line> lines = QuestingSplits.lines(run, 40);
		assertEquals(4, lines.size());
		assertEquals("-0.4", lines.get(1).delta);
		assertEquals("0:04.8", lines.get(1).time);
		assertTrue(lines.get(2).current);
		assertEquals("0:16.0", lines.get(2).time);
		assertFalse(lines.get(3).current);
		assertEquals("0:30.4", lines.get(3).time); // your best's, ahead in grey
		assertEquals(QuestingSplits.AHEAD_GREY, lines.get(3).timeColor);
	}
}
