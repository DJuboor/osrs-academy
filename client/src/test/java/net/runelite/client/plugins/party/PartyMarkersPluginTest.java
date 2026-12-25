package net.runelite.client.plugins.party;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import net.runelite.api.*;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import org.junit.Test;
import static org.junit.Assert.*;

public class PartyMarkersPluginTest
{
	private static <T> T stub(Class<T> type, Map<String, Object> answers)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
			(p, method, args) -> answers.get(method.getName())));
	}

	private static void set(PartyMarkersPlugin plugin, String name, Object value) throws Exception
	{
		var f = PartyMarkersPlugin.class.getDeclaredField(name);
		f.setAccessible(true);
		f.set(plugin, value);
	}

	private static PartyPanelPlugin.Member member(String name, int x, int y)
	{
		PartyPanelPlugin.Member m = new PartyPanelPlugin.Member();
		m.name = name;
		m.x = x;
		m.y = y;
		m.z = 0;
		return m;
	}

	/** A member out of sight is marked where the world says they are, once it has said so after their ping. */
	@Test public void aMemberFarAwayIsMarkedWhereTheWorldSays() throws Exception
	{
		PartyMarkersPlugin plugin = new PartyMarkersPlugin();
		PartyPlaces places = new PartyPlaces();
		set(plugin, "places", places);
		set(plugin, "worldMapPointManager", new WorldMapPointManager());
		set(plugin, "client", stub(Client.class, Map.of("getVarpValue", 1, "getPlayers", List.of())));
		var field = PartyMarkersPlugin.class.getDeclaredField("pings");
		field.setAccessible(true);
		Map<?, ?> marks = (Map<?, ?>) field.get(plugin);
		places.told(List.of(member("Far Away", 2000, 2000)), System.nanoTime());
		plugin.onChatMessage(new ChatMessage(ChatMessageType.CLAN_CHAT, "Far_away", "rally", "", 0));
		assertTrue(places.due());
		plugin.onGameTick(null);
		assertTrue(marks.isEmpty()); // where they were before is not where they ask to rally
		places.told(List.of(member("Far Away", 3000, 3100)), System.nanoTime());
		assertFalse(places.due());
		plugin.onGameTick(null);
		assertTrue(marks.containsKey("Far away"));
		plugin.onChatMessage(new ChatMessage(ChatMessageType.CLAN_CHAT, "Stranger", "rally", "", 0));
		places.told(List.of(member("Far Away", 3000, 3100)), System.nanoTime());
		plugin.onGameTick(null);
		assertEquals(1, marks.size());
	}

	@Test public void onlyGroupMembersInClanChat() throws Exception
	{
		PartyMarkersPlugin plugin = new PartyMarkersPlugin();
		set(plugin, "places", new PartyPlaces());
		set(plugin, "worldMapPointManager", new WorldMapPointManager());
		var client = PartyMarkersPlugin.class.getDeclaredField("client");
		client.setAccessible(true);
		Player member = stub(Player.class, Map.of("getName", "Test User", "isClanMember", true, "getWorldLocation", new WorldPoint(3200, 3210, 0)));
		client.set(plugin, stub(Client.class, Map.of("getVarpValue", 1, "getPlayers", List.of(member))));
		var field = PartyMarkersPlugin.class.getDeclaredField("pings");
		field.setAccessible(true);
		Map<?, ?> marks = (Map<?, ?>) field.get(plugin);
		plugin.onChatMessage(new ChatMessage(ChatMessageType.GAMEMESSAGE, "Test User", "rally", "", 0));
		plugin.onChatMessage(new ChatMessage(ChatMessageType.CLAN_CHAT, "Other", "door", "", 0));
		assertTrue(marks.isEmpty());
		plugin.onChatMessage(new ChatMessage(ChatMessageType.CLAN_CHAT, "Test_user", "Rally", "", 0));
		assertTrue(marks.containsKey("Test user"));
		plugin.onGameStateChanged(null);
		assertTrue(marks.isEmpty());
	}
}
