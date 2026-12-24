package net.runelite.client.plugins.bankedexperience;

import com.google.gson.Gson;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.Experience;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.events.GameTick;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.ImageUtil;

/**
 * academy: the plugin hub's Banked Experience on this world's bank and recipes. The world answers what the player's own
 * bank holds for a skill and what each item makes (/api/banked-xp), so the bank needn't be open; the choices are the
 * player's settings here, and the sums BankedXp's.
 */
@PluginDescriptor(
	name = "Banked Experience",
	description = "What your bank is worth in XP: Herblore, Prayer, Cooking, Smithing, Crafting and Fletching",
	tags = {"panel", "skilling", "bank", "xp", "calculator"}
)
public class BankedExperiencePlugin extends Plugin
{
	static final Skill[] SKILLS = {Skill.HERBLORE, Skill.PRAYER, Skill.COOKING, Skill.SMITHING, Skill.CRAFTING, Skill.FLETCHING};
	private static final long POLL_MS = 1000;
	private static final long EVERY_MS = 5000; // between reads of the bank while a panel shows it

	@Inject
	private Client client;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ConfigManager configManager;

	@Inject
	private BankedExperienceConfig config;

	@Inject
	private ItemManager itemManager;

	@Inject
	private SkillIconManager skillIconManager;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	private BankedCalculatorPanel panel;
	private NavigationButton navButton;
	private ScheduledFuture<?> poller;
	private volatile String playerName;

	/** The skill the panel is on (null: none chosen), when a panel last showed it, and when the next read may go. */
	@Getter
	private volatile Skill skill;
	private volatile long wantedAt;
	private volatile long nextAt;
	private int refusals;
	private String shownState;

	/** The world's last answer for the skill; null until it comes. */
	private volatile BankedXp.Answer answer;
	private volatile String unreachable;

	@Override
	protected void startUp()
	{
		panel = new BankedCalculatorPanel(this, itemManager, skillIconManager);
		navButton = NavigationButton.builder()
			.tooltip("Banked XP")
			.icon(ImageUtil.loadImageResource(getClass(), "banked.png"))
			.priority(6)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		rt4.AcademyPhonePlugins.panel(this, new BankedExperiencePhone(this, (id, amount) -> itemManager.getImage(id, amount, amount > 1))); // the phone has no sidebar: the panel as rows of its plugin sheet
		poller = executor.scheduleWithFixedDelay(this::poll, POLL_MS, POLL_MS, TimeUnit.MILLISECONDS);
	}

	@Override
	protected void shutDown()
	{
		poller.cancel(false);
		clientToolbar.removeNavigation(navButton);
	}

	@Subscribe
	public void onGameTick(GameTick tick)
	{
		Player me = client.getLocalPlayer();
		String name = me == null ? null : me.getName();
		if (!Objects.equals(name, playerName))
		{
			playerName = name;
			answer = null;
			nextAt = 0;
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (BankedExperienceConfig.GROUP.equals(e.getGroup()))
		{
			SwingUtilities.invokeLater(panel::rebuild);
		}
	}

	void open(Skill s)
	{
		if (s != skill)
		{
			skill = s;
			answer = null;
			unreachable = null;
		}
		nextAt = 0;
		wanted();
		executor.execute(this::poll);
		SwingUtilities.invokeLater(panel::rebuild);
	}

	/** A panel is showing the skill: its bank is read again now and then for as long as this is called. */
	void wanted()
	{
		wantedAt = System.currentTimeMillis();
	}

	private synchronized void poll()
	{
		Skill s = skill;
		if (client.getGameState() == GameState.LOGIN_SCREEN && playerName != null)
		{
			playerName = null; // no game ticks while logged out: the name would stay
			answer = null;
		}
		if (panel.isShowing())
		{
			wanted();
		}
		String name = playerName;
		long now = System.currentTimeMillis();
		if (s != null && name != null && client.getGameState() == GameState.LOGGED_IN && now - wantedAt < 3 * POLL_MS && now >= nextAt)
		{
			nextAt = now + EVERY_MS;
			try
			{
				BankedXp.Answer got = fetch(name, s);
				if (s != skill || !name.equals(playerName))
				{
					return; // another was chosen meanwhile: its own read follows
				}
				answer = got;
				unreachable = null;
				refusals = 0;
			}
			catch (Exception e)
			{
				unreachable = "The world didn't answer. Trying again.";
				nextAt = now + rt4.AcademySession.retryAfterMs(++refusals);
			}
		}
		// only a change is drawn again: an open drop-down stays open
		String state = s + "|" + name + "|" + (s == null || name == null ? 0 : client.getSkillExperience(s)) + "|" + gson.toJson(answer) + "|" + unreachable;
		if (!state.equals(shownState))
		{
			shownState = state;
			SwingUtilities.invokeLater(panel::rebuild);
		}
	}

	private BankedXp.Answer fetch(String player, Skill s) throws Exception
	{
		HttpURLConnection connection = (HttpURLConnection) new URL(rt4.GlobalJsonConfig.agentUrl() + "/api/banked-xp?player="
			+ URLEncoder.encode(player, "UTF-8") + "&skill=" + s.getName()).openConnection();
		connection.setConnectTimeout(3000);
		connection.setReadTimeout(6000);
		rt4.AcademySession.sign(connection); // the player's own data: the world's session key
		try (InputStream in = rt4.AcademyHttp.capped(connection.getInputStream()))
		{
			return gson.fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), BankedXp.Answer.class);
		}
	}

	/** What stands in the way of the list, or null. */
	String message()
	{
		BankedXp.Answer a = answer;
		return playerName == null ? "Log in to see your bank."
			: a == null ? unreachable != null ? unreachable : "Reading your bank..."
			: a.error != null ? a.error
			: a.items.isEmpty() ? "Couldn't find any items for this skill." : null;
	}

	/** The sums for the last answer and the player's choices; asked for only while there is no message. */
	BankedXp banked()
	{
		BankedXp.Answer a = answer;
		Skill s = skill;
		return new BankedXp(a == null ? new BankedXp.Answer() : a, config.limitToCurrentLevel() ? client.getRealSkillLevel(s) : Experience.MAX_REAL_LEVEL, i ->
		{
			String name = configManager.getConfiguration(BankedExperienceConfig.GROUP, pickKey(i));
			for (int at = 0; at < i.uses.size(); at++)
			{
				if (i.uses.get(at).name.equals(name))
				{
					return at;
				}
			}
			return -1;
		}, i -> configManager.getConfiguration(BankedExperienceConfig.GROUP, ignoreKey(i)) != null);
	}

	/** Bones are all used one way: Prayer's choice is one for every bone. */
	private String pickKey(BankedXp.Item item)
	{
		return "use_" + skill.name() + (skill == Skill.PRAYER ? "" : "_" + item.id);
	}

	private String ignoreKey(BankedXp.Item item)
	{
		return "ignore_" + skill.name() + "_" + item.id;
	}

	void pick(BankedXp.Item item, BankedXp.Use use)
	{
		configManager.setConfiguration(BankedExperienceConfig.GROUP, pickKey(item), use.name);
	}

	void ignore(BankedXp.Item item, boolean ignored)
	{
		if (ignored)
		{
			configManager.setConfiguration(BankedExperienceConfig.GROUP, ignoreKey(item), "true");
		}
		else
		{
			configManager.unsetConfiguration(BankedExperienceConfig.GROUP, ignoreKey(item));
		}
	}

	int xp()
	{
		return client.getSkillExperience(skill);
	}

	int level()
	{
		return client.getRealSkillLevel(skill);
	}

	/** The XP the bank takes the skill to. */
	static int endXp(int xp, double banked)
	{
		return (int) Math.min(Experience.MAX_SKILL_XP, xp + banked);
	}
}
