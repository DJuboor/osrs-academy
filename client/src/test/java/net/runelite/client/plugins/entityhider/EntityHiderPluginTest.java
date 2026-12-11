package net.runelite.client.plugins.entityhider;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.api.Projectile;
import net.runelite.client.game.NpcUtil;
import org.junit.Before;
import org.junit.Test;

public class EntityHiderPluginTest
{
	private final Map<String, Object> settings = new HashMap<>();
	private final EntityHiderPlugin plugin = new EntityHiderPlugin();
	private Player local;
	private NPC follower;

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

	private Player player(String name, Object... answers)
	{
		Map<String, Object> map = new HashMap<>();
		map.put("getName", name);
		for (int i = 0; i < answers.length; i += 2)
		{
			map.put((String) answers[i], answers[i + 1]);
		}
		return proxy(Player.class, map);
	}

	private NPC npc(boolean isFollower, int health)
	{
		NPCComposition composition = proxy(NPCComposition.class, Map.of("isFollower", isFollower));
		return proxy(NPC.class, Map.of("getComposition", composition, "getHealthRatio", health));
	}

	private void set(String field, Object value) throws Exception
	{
		Field f = EntityHiderPlugin.class.getDeclaredField(field);
		f.setAccessible(true);
		f.set(plugin, value);
	}

	@Before
	public void setUp() throws Exception
	{
		local = player("me");
		follower = npc(true, -1);
		set("client", proxy(Client.class, Map.of("getLocalPlayer", local, "getFollower", follower)));
		set("config", proxy(EntityHiderConfig.class, settings));
		set("npcUtil", new NpcUtil());
	}

	private boolean draws(Object renderable, boolean drawingUI)
	{
		plugin.updateConfig();
		return plugin.shouldDraw(renderable, drawingUI);
	}

	@Test
	public void playersByGroup()
	{
		// RuneLite's defaults: others hidden, models and 2D; friends, clan mates, ignores and you shown
		assertFalse(draws(player("stranger"), false));
		assertFalse(draws(player("stranger"), true));
		assertTrue(draws(player("pal", "isFriend", true), false));
		assertTrue(draws(player("mate", "isClanMember", true), false));
		assertTrue(draws(player("pest", "isIgnored", true), false));
		assertTrue(draws(local, false));

		settings.put("hideOthers", false);
		settings.put("hideFriends", true);
		settings.put("hideClanChatMembers", true);
		settings.put("hideIgnores", true);
		settings.put("hideLocalPlayer", true);
		assertTrue(draws(player("stranger"), false));
		assertFalse(draws(player("pal", "isFriend", true), false));
		assertFalse(draws(player("mate", "isClanMember", true), false));
		assertFalse(draws(player("pest", "isIgnored", true), false));
		assertFalse(draws(local, false));
		assertTrue(draws(local, true)); // its 2D has its own toggle

		settings.put("hideAttackers", true);
		assertFalse(draws(player("pker", "getInteracting", local), false));
	}

	@Test
	public void npcsPetsDeadNpcsAndProjectiles()
	{
		NPC goblin = npc(false, -1);
		assertTrue(draws(goblin, false));
		settings.put("hideNPCs", true);
		assertFalse(draws(goblin, false));
		assertTrue(draws(goblin, true));
		settings.put("hideNPCs", false);

		NPC theirPet = npc(true, -1);
		settings.put("hidePets", true);
		assertFalse(draws(theirPet, false));
		assertTrue(draws(follower, false)); // your own follower stays

		NPC dying = npc(false, 0);
		assertTrue(draws(dying, false));
		settings.put("hideDeadNpcs", true);
		assertFalse(draws(dying, false));

		Projectile arrow = proxy(Projectile.class, Map.of());
		assertTrue(draws(arrow, false));
		settings.put("hideProjectiles", true);
		assertFalse(draws(arrow, false));
	}
}
