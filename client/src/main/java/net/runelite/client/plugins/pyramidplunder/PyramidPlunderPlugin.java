package net.runelite.client.plugins.pyramidplunder;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.*;
import net.runelite.client.ui.overlay.components.LineComponent;

@PluginDescriptor(name = "Pyramid Plunder", description = "See time left, the next room requirement and unlooted urns. Orange marks a snake.",
	tags = {"thieving", "sophanem", "urn"}, enabledByDefault = false)
public class PyramidPlunderPlugin extends TickPanelPlugin
{
	@Inject private OverlayManager overlays;
	private volatile List<TileObject> unopened = List.of(), snakes = List.of(), doors = List.of();
	private final Overlay marks = new Overlay(this)
	{
		{
			setLayer(OverlayLayer.ABOVE_SCENE);
			setPosition(OverlayPosition.DYNAMIC);
		}

		private void mark(Graphics2D g, List<TileObject> objects, Color color)
		{
			for (TileObject obj : objects)
			{
				Polygon poly = obj.getCanvasTilePoly();
				if (poly != null) OverlayUtil.renderPolygon(g, poly, color);
			}
		}

		@Override public Dimension render(Graphics2D g)
		{
			mark(g, unopened, Color.CYAN);
			mark(g, snakes, Color.ORANGE);
			mark(g, doors, Color.GREEN);
			return null;
		}
	};

	static String time(int elapsed, int tickMs)
	{
		int seconds = (Math.max(0, 500 - elapsed) * tickMs + 999) / 1000;
		return String.format("%d:%02d", seconds / 60, seconds % 60);
	}

	static boolean lootable(int id)
	{
		return id >= 16501 && id <= 16503 || id >= 16513 && id <= 16515;
	}

	@Override protected List<LineComponent> snapshot()
	{
		// The room varbit survives leaving the pyramid. Require the minigame overlay too.
		Player player = client.getLocalPlayer();
		if (player == null || client.getComponentBounds(428 << 16) == null) { resetSession(); return List.of(); }
		int room = client.getVarbitValue(2377);
		if (room < 1 || room > 8) { resetSession(); return List.of(); }
		LocalPoint here = player.getLocalLocation();
		List<TileObject> free = new ArrayList<>(), danger = new ArrayList<>(), untried = new ArrayList<>();
		for (int x = here.getSceneX() - 8; x <= here.getSceneX() + 8; x++)
		{
			for (int y = here.getSceneY() - 8; y <= here.getSceneY() + 8; y++)
			{
				for (TileObject obj : client.getTileObjects(x, y))
				{
					ObjectComposition def = client.getObjectDefinition(obj.getId());
					if (def == null) continue;
					if (def.getImpostorIds() != null) def = def.getImpostor();
					if (def == null) continue;
					int id = def.getId();
					if (room < 8 && id == 16475) untried.add(obj);
					if (lootable(id)) free.add(obj);
					if (id >= 16509 && id <= 16511) danger.add(obj);
				}
			}
		}
		unopened = free;
		snakes = danger;
		doors = untried;
		List<LineComponent> lines = new ArrayList<>();
		lines.add(line("Room " + room + " / 8", time(client.getVarbitValue(2375), rt4.GlobalJsonConfig.tickMs())));
		lines.add(line("Nearby urns", free.size() + " + " + danger.size() + " snakes"));
		if (room < 8)
		{
			int tried = 0;
			for (int v = 2366; v <= 2369; v++) if (client.getVarbitValue(v) != 0) tried++;
			lines.add(line("Doors tried", tried + " / 4"));
			lines.add(line("Next room", (21 + 10 * room) + " Thieving"));
		}
		return lines;
	}

	@Override protected void resetSession() { unopened = snakes = doors = List.of(); }
	@Override protected void startUp() { super.startUp(); overlays.add(marks); }
	@Override protected void shutDown() { overlays.remove(marks); super.shutDown(); }
}
