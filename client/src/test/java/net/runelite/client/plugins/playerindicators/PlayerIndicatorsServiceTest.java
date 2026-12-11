package net.runelite.client.plugins.playerindicators;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import java.awt.Color;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Player;
import org.junit.Test;

public class PlayerIndicatorsServiceTest
{
	private final Map<String, Object> settings = new HashMap<>();

	@SuppressWarnings("unchecked")
	private static <T> T proxy(Class<T> type, Map<String, Object> answers)
	{
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, a) ->
		{
			if (answers.containsKey(m.getName()))
			{
				return answers.get(m.getName());
			}
			if (m.isDefault())
			{
				return MethodHandles.privateLookupIn(type, MethodHandles.lookup()).unreflectSpecial(m, type).bindTo(p).invokeWithArguments(a);
			}
			Class<?> r = m.getReturnType();
			return r == boolean.class ? false : r == int.class ? 0 : null;
		});
	}

	private static Player player(String name, Object... answers)
	{
		Map<String, Object> map = new HashMap<>();
		map.put("getName", name);
		for (int i = 0; i < answers.length; i += 2)
		{
			map.put((String) answers[i], answers[i + 1]);
		}
		return proxy(Player.class, map);
	}

	@Test
	public void eachPlayerGetsItsGroupsColor() throws Exception
	{
		Player local = player("me", "getTeam", 1001);
		PlayerIndicatorsConfig config = proxy(PlayerIndicatorsConfig.class, settings);
		Constructor<PlayerIndicatorsService> made = PlayerIndicatorsService.class.getDeclaredConstructor(Client.class, PlayerIndicatorsConfig.class);
		made.setAccessible(true);
		PlayerIndicatorsService service = made.newInstance(proxy(Client.class, Map.of("getLocalPlayer", local)), config);

		// RuneLite's defaults: friends, clan and team highlighted; you and others not
		assertNull(service.getDecorations(local));
		assertEquals(config.getFriendColor(), color(service, player("pal", "isFriend", true, "isClanMember", true)));
		assertEquals(config.getFriendsChatMemberColor(), color(service, player("mate", "isClanMember", true)));
		assertEquals(config.getTeamMemberColor(), color(service, player("ally", "getTeam", 1001)));
		assertNull(service.getDecorations(player("enemy", "getTeam", 1002)));
		assertNull(service.getDecorations(player("stranger")));

		settings.put("highlightOwnPlayer", PlayerIndicatorsConfig.HighlightSetting.ENABLED);
		settings.put("highlightOthers", PlayerIndicatorsConfig.HighlightSetting.ENABLED);
		settings.put("highlightTeamMembers", PlayerIndicatorsConfig.HighlightSetting.DISABLED);
		assertEquals(config.getOwnPlayerColor(), color(service, local));
		assertEquals(config.getOthersColor(), color(service, player("ally", "getTeam", 1001))); // a bot is a player too
		assertEquals(config.getOthersColor(), color(service, player("stranger")));
	}

	private static Color color(PlayerIndicatorsService service, Player player)
	{
		return service.getDecorations(player).getColor();
	}
}
