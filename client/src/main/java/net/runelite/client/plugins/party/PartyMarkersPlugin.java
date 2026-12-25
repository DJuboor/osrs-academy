package net.runelite.client.plugins.party;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.*;
import net.runelite.client.ui.overlay.worldmap.ArrowMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.Text;

@PluginDescriptor(name = "Party Markers", description = "Mark nearby Group Finder members. Say rally, door or key in group chat to mark your tile for 20 seconds, on the world map too.",
	tags = {"players", "party", "group", "rally"}, enabledByDefault = false)
public class PartyMarkersPlugin extends Plugin
{
	@Inject private Client client;
	@Inject private OverlayManager overlays;
	@Inject private PartyPlaces places;
	@Inject private WorldMapPointManager worldMapPointManager;
	private final List<Player> nearby = new ArrayList<>();
	private final Map<String, Ping> pings = new HashMap<>();
	/** Pings of members out of sight, until the world has said where they are. */
	private final Map<String, Ping> awaited = new HashMap<>();
	static final int GROUP_CHANNEL = 3467; // GroupFinder.VARP_CLAN
	static final Color PARTY = new Color(0x50EDCF);
	private static class Ping
	{
		private WorldPoint tile;
		private final String label;
		private final long time = System.nanoTime();
		private WorldMapPoint onMap;

		Ping(String label)
		{
			this.label = label;
		}
	}

	private final Overlay markers = new Overlay(this)
	{
		{
			setLayer(OverlayLayer.ABOVE_SCENE);
			setPosition(OverlayPosition.DYNAMIC);
		}

		@Override public Dimension render(Graphics2D graphics)
		{
			if (!inGroup()) return null;
			for (Player p : nearby)
			{
				Polygon tile = p.getCanvasTilePoly();
				if (tile != null) OverlayUtil.renderPolygon(graphics, tile, PARTY);
				Point dot = p.getMinimapLocation();
				if (dot != null) OverlayUtil.renderMinimapLocation(graphics, dot, PARTY);
			}
			for (Ping ping : pings.values())
			{
				LocalPoint at = LocalPoint.fromWorld(client, ping.tile);
				if (at == null) continue;
				Polygon tile = Perspective.getCanvasTilePoly(client, at);
				if (tile != null) OverlayUtil.renderPolygon(graphics, tile, Color.YELLOW);
				Point text = Perspective.getCanvasTextLocation(client, graphics, at, ping.label, 30);
				if (text != null) OverlayUtil.renderTextLocation(graphics, text, ping.label, Color.YELLOW);
				Point dot = Perspective.localToMinimap(client, at);
				if (dot != null) OverlayUtil.renderMinimapLocation(graphics, dot, Color.YELLOW);
			}
			return null;
		}
	};

	private boolean inGroup()
	{
		return (client.getVarpValue(GROUP_CHANNEL) & 1) != 0;
	}

	@Override protected void startUp() { overlays.add(markers); }

	@Override protected void shutDown()
	{
		overlays.remove(markers);
		nearby.clear();
		clearPings();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) { nearby.clear(); clearPings(); }

	@Subscribe
	public void onGameTick(GameTick event)
	{
		nearby.clear();
		if (!inGroup())
		{
			clearPings();
			return;
		}
		Player local = client.getLocalPlayer();
		for (Player p : client.getPlayers())
		{
			if (p != local && p.isClanMember() && p.getName() != null) nearby.add(p);
		}
		long now = System.nanoTime();
		awaited.entrySet().removeIf(e ->
		{
			WorldPoint at = places.of(e.getKey(), e.getValue().time);
			if (at != null)
			{
				mark(e.getKey(), e.getValue(), at);
			}
			return at != null || now - e.getValue().time >= TimeUnit.SECONDS.toNanos(20);
		});
		pings.values().removeIf(p ->
		{
			boolean over = now - p.time >= TimeUnit.SECONDS.toNanos(20);
			if (over)
			{
				worldMapPointManager.remove(p.onMap);
			}
			return over;
		});
	}

	/** [who]'s ping is at [at], on the world map too; it takes the place of their last. */
	private void mark(String who, Ping p, WorldPoint at)
	{
		p.tile = at;
		p.onMap = new ArrowMapPoint(at, p.label, ArrowMapPoint.letter("!", Color.YELLOW), null);
		worldMapPointManager.add(p.onMap);
		Ping last = pings.put(who, p);
		if (last != null)
		{
			worldMapPointManager.remove(last.onMap);
		}
	}

	private void clearPings()
	{
		pings.values().forEach(p -> worldMapPointManager.remove(p.onMap));
		pings.clear();
		awaited.clear();
	}

	private static String name(String raw)
	{
		return Text.removeTags(raw).replace('\u00a0', ' ').replace('_', ' ').trim();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.CLAN_CHAT || !inGroup() || event.getName() == null || event.getMessage() == null) return;
		String word = event.getMessage().trim().toLowerCase(Locale.ROOT);
		if (!word.equals("rally") && !word.equals("door") && !word.equals("key")) return;
		// Only mark a member's current tile, seen or as the world gives it. Chat never supplies coordinates.
		String who = name(event.getName());
		Ping ping = new Ping(who + " · " + word);
		awaited.remove(who);
		for (Player p : client.getPlayers())
		{
			if ((p == client.getLocalPlayer() || p.isClanMember()) && p.getName() != null && who.equalsIgnoreCase(name(p.getName())))
			{
				mark(who, ping, p.getWorldLocation());
				return;
			}
		}
		awaited.put(who, ping);
		places.ask();
	}
}
