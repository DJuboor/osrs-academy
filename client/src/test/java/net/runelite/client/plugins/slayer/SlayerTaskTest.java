package net.runelite.client.plugins.slayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

public class SlayerTaskTest {
	@Test
	public void varpOrdinalIsTheWorldsTasksOrder() throws IOException {
		// the server's Tasks, in order: the varp carries its ordinal, so a task the table lacks shows no counter
		List<String> world = new ArrayList<>();
		Matcher m = Pattern.compile("(?m)^    ([A-Z_]+)\\s*\\(").matcher(read("../server/src/main/content/skill/slayer/Tasks.java"));
		while (m.find())
		{
			world.add(m.group(1));
		}
		List<String> ours = new ArrayList<>();
		for (Task t : Task.values())
		{
			ours.add(t.name());
		}
		assertEquals(world, ours);
		assertEquals(Task.GARGOYLES, Task.getTask(34));
		assertNull(Task.getTask(world.size()));
		assertTrue(Task.getTask(34).isTarget(1610));
		assertTrue(Task.DESERT_STRYKEWYRMS.isTarget(8973));
	}

	/** Each task counts and marks the world's npcs for it, the early bosses among them. */
	@Test
	public void targetsAreTheWorlds() throws IOException {
		Matcher m = Pattern.compile("(?m)^    ([A-Z_]+)\\s*\\(.*?new int\\[\\]\\s*\\{([^}]*)\\}").matcher(read("../server/src/main/content/skill/slayer/Tasks.java"));
		List<String> missing = new ArrayList<>();
		while (m.find())
		{
			Matcher id = Pattern.compile("(\\d+)\\s*(,|$)").matcher(m.group(2));
			while (id.find())
			{
				if (!Task.valueOf(m.group(1)).isTarget(Integer.parseInt(id.group(1))))
				{
					missing.add(m.group(1) + " " + id.group(1));
				}
			}
		}
		assertEquals(java.util.Collections.emptyList(), missing);
		assertTrue(Task.COWS.isTarget(9123) && Task.HILL_GIANTS.isTarget(9120) && Task.MOSS_GIANTS.isTarget(9121) && Task.SCORPIONS.isTarget(9127));
	}

	@Test
	public void weaknessHealthIsTheBarRoundedUp() {
		// a gargoyle (105 hp) at 10 hp shows 10 * 255 / 105 = 24, at 11 hp 26: the hammer works at 10, not 11
		assertEquals(10, TargetWeaknessOverlay.health(105, 24, 255));
		assertEquals(11, TargetWeaknessOverlay.health(105, 26, 255));
	}

	private static String read(String path) throws IOException
	{
		return new String(Files.readAllBytes(Paths.get(path)));
	}
}
