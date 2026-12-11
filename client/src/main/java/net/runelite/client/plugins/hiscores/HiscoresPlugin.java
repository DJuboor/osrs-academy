package net.runelite.client.plugins.hiscores;

import com.google.gson.Gson;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ScheduledExecutorService;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;

/**
 * Hiscores: a character's page from the world's public hiscores (GET /api/hiscores/player?name= on the client's
 * configured world URL, rt4.GlobalJsonConfig.agentUrl: on a public host w&lt;id&gt;.play.&lt;domain&gt;, whose proxy passes
 * /api/hiscores/*), the same page the website's /player shows: skills with their ranks, account value with its top slots,
 * boss kill counts, the collection log and quest speedruns. 'Lookup' on another player's right-click menu opens theirs;
 * the panel's search line any name. The speedruns are those the world's account database holds.
 */
@PluginDescriptor(
	name = "Hiscores",
	description = "Look up a player's hiscores: 'Lookup' on their right-click menu, or search by name in the panel",
	tags = {"hiscores", "lookup", "skills", "wealth", "collection log", "kill count", "speedrun", "panel"}
)
@Slf4j
public class HiscoresPlugin extends Plugin
{
	static final String LOOKUP = "Lookup";
	/** The player option a Lookup goes under: every other player's menu has it. */
	private static final String FOLLOW = "Follow";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private SkillIconManager skillIcons;

	@Inject
	private HiscoresConfig config;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	private HiscoresPanel panel;
	private final HiscoresPhone phone = new HiscoresPhone(this);
	private NavigationButton navButton;

	@Override
	protected void startUp()
	{
		panel = new HiscoresPanel(this::lookup, this::skillIcon);
		navButton = NavigationButton.builder()
			.tooltip("Hiscores")
			.icon(ImageUtil.resizeImage(ImageUtil.loadImageResource(getClass(), "nav_button.png"), 16, 18))
			.priority(6)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		rt4.AcademyPhonePlugins.panel(this, phone);
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(navButton);
		panel = null;
	}

	@Subscribe
	public void onMenuEntryAdded(MenuEntryAdded event)
	{
		MenuEntry entry = event.getMenuEntry();
		Player player = entry.getPlayer();
		if (!config.menuOption() || player == null || player == client.getLocalPlayer() || !FOLLOW.equals(Text.removeTags(entry.getOption())))
		{
			return;
		}
		final String name = player.getName();
		client.createMenuEntry(1) // just above Cancel, under the player's own options
			.setOption(LOOKUP)
			.setTarget(event.getTarget())
			.setType(MenuAction.RUNELITE_PLAYER)
			.onClick(e -> lookup(name));
	}

	/** Shows a character's page: the panel opens and the world is asked (off the game thread). */
	void lookup(String rawName)
	{
		String name = Text.removeTags(rawName == null ? "" : rawName).replace(' ', ' ').trim();
		if (name.isEmpty() || panel == null)
		{
			return;
		}
		phone.loading(name);
		rt4.AcademyPhonePlugins.show(this);
		SwingUtilities.invokeLater(() ->
		{
			if (panel != null)
			{
				panel.loading(name);
				clientToolbar.openPanel(navButton);
			}
		});
		executor.execute(() ->
		{
			String failed;
			HiscoresProfile profile = null;
			try
			{
				HttpURLConnection c = (HttpURLConnection) new URL(HiscoresProfile.url(rt4.GlobalJsonConfig.agentUrl(), name)).openConnection();
				c.setConnectTimeout(5000);
				c.setReadTimeout(10000);
				int status = c.getResponseCode();
				if (status == 200)
				{
					try (InputStream in = c.getInputStream())
					{
						profile = HiscoresProfile.parse(gson, rt4.AcademyHttp.text(in));
					}
				}
				failed = status == 404 || status == 400 ? HiscoresProfile.shown(name) + " is not on the hiscores" : status == 200 ? null : "The world's hiscores are not answering";
			}
			catch (Exception e)
			{
				log.warn("hiscores for {} not read: {}", name, e.toString());
				failed = "The world's hiscores are not answering";
			}
			final String message = failed;
			final HiscoresProfile shown = profile;
			if (shown != null)
			{
				phone.show(shown);
			}
			else
			{
				phone.message(message);
			}
			SwingUtilities.invokeLater(() ->
			{
				if (panel == null)
				{
					return;
				}
				if (shown != null)
				{
					panel.show(shown, this::image);
				}
				else
				{
					panel.message(HiscoresProfile.shown(name), message);
				}
			});
		});
	}

	/** A skill's small icon by its hiscores name: the game's own for Dungeoneering, the combat icon for Combat, the overall icon for Overall. */
	BufferedImage skillIcon(String name)
	{
		for (Skill s : Skill.values())
		{
			if (s.getName().equalsIgnoreCase(name))
			{
				return skillIcons.getSkillImage(s, true);
			}
		}
		BufferedImage dungeoneering = rt4.AcademyRuneLiteClient.dungeoneeringIcon; // a skill RuneLite has no icon for: the game's own
		if ("Dungeoneering".equalsIgnoreCase(name) && dungeoneering != null)
		{
			return ImageUtil.resizeImage(dungeoneering, dungeoneering.getWidth() * 16 / dungeoneering.getHeight(), 16);
		}
		return ImageUtil.loadImageResource(SkillIconManager.class, "/skill_icons_small/" + ("Combat".equalsIgnoreCase(name) ? "combat" : "overall") + ".png");
	}

	/** A stack's picture as the game draws it. */
	AsyncBufferedImage image(HiscoresProfile.Item item)
	{
		AsyncBufferedImage image = new AsyncBufferedImage(clientThread, 36, 32, BufferedImage.TYPE_INT_ARGB);
		clientThread.invokeLater(() ->
		{
			rt4.AcademyRuneLiteClient.drawItem(image, item.id, item.count, item.count > 1);
			image.loaded();
		});
		return image;
	}
}
