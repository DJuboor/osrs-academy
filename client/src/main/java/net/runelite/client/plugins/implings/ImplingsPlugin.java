package net.runelite.client.plugins.implings;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.TickPanelPlugin;
import net.runelite.client.ui.overlay.*;
import net.runelite.client.ui.overlay.components.LineComponent;

@PluginDescriptor(name = "Impling Radar", description = "Mark nearby implings in the scene and on the minimap. Track jars and Hunter requirements.",
	tags = {"puro", "hunter", "implings"}, enabledByDefault = false)
public class ImplingsPlugin extends TickPanelPlugin
{
	@Inject private ImplingsConfig config;
	@Inject private OverlayManager overlays;
	private volatile List<NPC> visible = List.of();

	// Both Puro-Puro and wandering forms from BNetTypes. Pirate is specific to this revision.
	static int level(int id)
	{
		switch (id)
		{
			case 1028: case 6055: return 17;
			case 1029: case 6056: return 22;
			case 1030: case 6057: return 28;
			case 1031: case 6058: return 36;
			case 1032: case 6059: return 42;
			case 1033: case 6060: return 50;
			case 1034: case 6061: return 58;
			case 1035: case 6062: return 65;
			case 6053: case 6063: return 74;
			case 7845: case 7846: return 76;
			case 6054: case 6064: return 83;
			default: return 0;
		}
	}

	private final Overlay radar = new Overlay(this)
	{
		{
			setLayer(OverlayLayer.ABOVE_SCENE);
			setPosition(OverlayPosition.DYNAMIC);
		}

		@Override public Dimension render(Graphics2D graphics)
		{
			for (NPC npc : visible)
			{
				int need = level(npc.getId());
				if (need == 0 || npc.getName() == null) continue;
				Color color = need >= 83 ? Color.MAGENTA : need >= 65 ? Color.ORANGE : Color.CYAN;
				Point mini = npc.getMinimapLocation();
				if (mini != null) OverlayUtil.renderMinimapLocation(graphics, mini, color);
				String name = npc.getName();
				Point label = npc.getCanvasTextLocation(graphics, name, 25);
				if (label != null) OverlayUtil.renderTextLocation(graphics, label, name, color);
			}
			return null;
		}
	};

	@Override protected List<LineComponent> snapshot()
	{
		Player me = client.getLocalPlayer();
		if (me == null) { resetSession(); return List.of(); }
		WorldPoint here = me.getWorldLocation();
		int hunter = client.getBoostedSkillLevel(Skill.HUNTER);
		boolean rare = config.rare(), catchable = config.catchable();
		List<NPC> found = new ArrayList<>();
		for (NPC npc : client.getNpcs())
		{
			int need = level(npc.getId());
			if (need == 0 || rare && need < 65 || catchable && need > hunter || npc.getWorldLocation().getPlane() != here.getPlane()) continue;
			found.add(npc);
		}
		found.sort(Comparator.comparingInt((NPC n) -> level(n.getId())).reversed()
			.thenComparingInt(n -> n.getWorldLocation().distanceTo(here)));
		visible = found;
		if (found.isEmpty()) return List.of();
		int jars = 0;
		ItemContainer pack = client.getItemContainer(93);
		if (pack != null) for (Item item : pack.getItems()) if (item.getId() == 11260) jars += item.getQuantity();
		NPC top = found.get(0);
		int need = level(top.getId());
		return List.of(line("Implings", found.size() + " nearby"), line(top.getName(), top.getWorldLocation().distanceTo(here) + " tiles"),
			line(need > hunter ? "Hunter needed" : "Empty jars", Integer.toString(need > hunter ? need : jars)));
	}

	@Override protected void resetSession() { visible = List.of(); }
	@Override protected void startUp() { super.startUp(); overlays.add(radar); }
	@Override protected void shutDown() { overlays.remove(radar); super.shutDown(); }
}
