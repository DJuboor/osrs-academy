package net.runelite.client.plugins.playeralarm;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.client.Notifier;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class PlayerAlarmPluginTest
{
	private final PlayerAlarmPlugin alarm = new PlayerAlarmPlugin();

	private static <T> T stub(Class<T> type, Map<String, Object> answers)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
			(p, method, args) -> answers.get(method.getName())));
	}

	private static Player player(String name, int distance, int plane, int team, boolean friend, int skull)
	{
		return stub(Player.class, Map.of("getName", name, "isFriend", friend, "isClanMember", false,
			"getTeam", team, "getSkullIcon", skull, "getWorldLocation", new WorldPoint(3000 + distance, 3600, plane)));
	}

	private void inject(String name, Object value) throws Exception
	{
		Field field = PlayerAlarmPlugin.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(alarm, value);
	}

	@Test
	public void nearestNewStrangerOnlyAndReentry() throws Exception
	{
		List<String> alerts = new ArrayList<>();
		Player me = player("self", 0, 0, 2, false, -1);
		Map<String, Object> scene = new HashMap<>();
		scene.put("getLocalPlayer", me);
		scene.put("isInWilderness", false);
		scene.put("getPlayers", List.of(me, player("friend", 1, 0, 0, true, 0),
			player("team", 1, 0, 2, false, 0), player("upstairs", 1, 1, 0, false, 0),
			player("far", 11, 0, 0, false, 0), player("edge", 10, 0, 0, false, 0),
			player("near", 3, 0, 0, false, -1)));
		inject("client", stub(Client.class, scene));
		inject("config", new PlayerAlarmConfig() {});
		inject("notifier", new Notifier()
		{
			@Override public void notify(String message) { alerts.add(message); }
		});
		GameTick tick = new GameTick();
		alarm.onGameTick(tick);
		assertEquals(List.of(), alerts);
		scene.put("isInWilderness", true);
		alarm.onGameTick(tick);
		alarm.onGameTick(tick);
		assertEquals(List.of("Nearby: near (3 tiles)"), alerts);
		scene.put("isInWilderness", false);
		alarm.onGameTick(tick);
		scene.put("isInWilderness", true);
		inject("config", new PlayerAlarmConfig()
		{
			@Override public boolean skulled() { return true; }
		});
		alarm.onGameTick(tick);
		assertEquals(List.of("Nearby: near (3 tiles)", "Nearby: edge (10 tiles)"), alerts);
	}
}
