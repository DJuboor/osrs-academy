package net.runelite.client.plugins.party;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import net.runelite.api.*;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import org.junit.Test;
import static org.junit.Assert.*;

public class PartyMarkersPluginTest
{
	private static <T> T stub(Class<T> type, Map<String, Object> answers)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
			(p, method, args) -> answers.get(method.getName())));
	}

	@Test public void onlyGroupMembersInClanChat() throws Exception
	{
		PartyMarkersPlugin plugin = new PartyMarkersPlugin();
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
