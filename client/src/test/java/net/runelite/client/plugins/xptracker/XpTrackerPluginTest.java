package net.runelite.client.plugins.xptracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.google.gson.Gson;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.EnumSet;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.StatChanged;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.game.SkillIconManager;
import org.junit.Test;

public class XpTrackerPluginTest
{
	private static final int XP = 1_000_000;
	private final int[] xp = new int[Skill.values().length];

	private static void set(Object o, String field, Object value) throws Exception
	{
		Field f = o.getClass().getDeclaredField(field);
		f.setAccessible(true);
		f.set(o, value);
	}

	private static GameStateChanged state(GameState s)
	{
		GameStateChanged e = new GameStateChanged();
		e.setGameState(s);
		return e;
	}

	@Test
	public void theStatsSentAtARelogAreNotGainedXp() throws Exception
	{
		Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class}, (p, m, a) ->
		{
			switch (m.getName())
			{
				case "getSkillExperience":
					return xp[((Skill) a[0]).ordinal()];
				case "getOverallExperience":
					long total = 0;
					for (int x : xp)
					{
						total += x;
					}
					return total;
				case "getAccountHash":
					return 1L;
				case "getWorldType":
					return EnumSet.noneOf(WorldType.class);
				default:
					return null;
			}
		});
		XpTrackerConfig config = (XpTrackerConfig) Proxy.newProxyInstance(XpTrackerConfig.class.getClassLoader(), new Class<?>[]{XpTrackerConfig.class}, (p, m, a) ->
			MethodHandles.privateLookupIn(XpTrackerConfig.class, MethodHandles.lookup()).unreflectSpecial(m, XpTrackerConfig.class).bindTo(p).invokeWithArguments(a));
		XpState state = new XpState();
		set(state, "xpTrackerConfig", config);
		XpTrackerPlugin plugin = new XpTrackerPlugin();
		set(plugin, "client", client);
		set(plugin, "xpTrackerConfig", config);
		set(plugin, "xpState", state);
		set(plugin, "configManager", new ConfigManager(new EventBus(), new Gson()));
		set(plugin, "initializeTracker", 2); // as startUp
		plugin.setXpPanel(new XpPanel(plugin, config, client, new SkillIconManager()));

		// the first login: the stats come with it
		java.util.Arrays.fill(xp, XP);
		plugin.onGameStateChanged(state(GameState.LOGGED_IN));
		plugin.onGameTick(new GameTick());
		plugin.onGameTick(new GameTick());
		xp[Skill.ATTACK.ordinal()] += 100;
		plugin.onStatChanged(new StatChanged(Skill.ATTACK, XP + 100, 99, 99));
		assertEquals(100, state.getTotalSnapshot().getXpGainedInSession());

		// logout clears the client's stats; the relog goes straight from the login screen to logged in (530 has no
		// LOGGING_IN) and sends every stat again, one at a time
		plugin.onGameStateChanged(state(GameState.LOGIN_SCREEN));
		java.util.Arrays.fill(xp, 0);
		plugin.onGameStateChanged(state(GameState.LOGGED_IN));
		for (Skill skill : Skill.values())
		{
			xp[skill.ordinal()] = skill == Skill.ATTACK ? XP + 100 : XP;
			plugin.onStatChanged(new StatChanged(skill, xp[skill.ordinal()], 99, 99));
		}
		plugin.onGameTick(new GameTick());
		plugin.onGameTick(new GameTick());

		assertEquals(100, state.getTotalSnapshot().getXpGainedInSession());
	}

	/** The skill tooltip has the panel's own figures, for every skill by the name the game gives it. */
	@Test
	public void theTooltipHasThePanelsFiguresForEverySkill() throws Exception
	{
		XpTrackerConfig config = (XpTrackerConfig) Proxy.newProxyInstance(XpTrackerConfig.class.getClassLoader(), new Class<?>[]{XpTrackerConfig.class}, (p, m, a) ->
			MethodHandles.privateLookupIn(XpTrackerConfig.class, MethodHandles.lookup()).unreflectSpecial(m, XpTrackerConfig.class).bindTo(p).invokeWithArguments(a));
		XpState state = new XpState();
		set(state, "xpTrackerConfig", config);
		XpTrackerPlugin plugin = new XpTrackerPlugin();
		set(plugin, "xpState", state);
		for (Skill skill : Skill.values())
		{
			String name = skill == Skill.RUNECRAFT ? "Runecrafting" : skill.getName();
			assertNull(name, plugin.rateOf(name));
			state.updateSkill(skill, XP, -1, -1);
			assertNull(name, plugin.rateOf(name));
			state.updateSkill(skill, XP + 5_000, -1, -1);
			state.tick(skill, 600_000);
			XpSnapshotSingle panel = state.getSkillSnapshot(skill);
			assertEquals(30_000, panel.getXpPerHour());
			rt4.AcademySkillHover.Rate rate = plugin.rateOf(name);
			assertEquals(name, panel.getXpPerHour(), rate.xpHour());
			assertEquals(name, panel.getTimeTillGoalShort(), rate.timeToLevel());
		}
	}
}
