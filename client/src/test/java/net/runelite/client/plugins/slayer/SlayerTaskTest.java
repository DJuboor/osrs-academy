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
