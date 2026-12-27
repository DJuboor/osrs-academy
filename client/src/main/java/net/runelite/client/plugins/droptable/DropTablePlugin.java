package net.runelite.client.plugins.droptable;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;

/**
 * Drop table lookup: 'Drops' on an attackable NPC's right-click menu (or a name typed in the panel's search) shows its
 * drops in this world, from the wiki (config.json wiki_url): GET /api/page/&lt;Name&gt;?world=&lt;id&gt;, the page's
 * "In this world" Drops table, at the world's drop dials, or for a monster of Daemonheim the page's table for its NPC id
 * (DropTable). Items are pictured by matching their names to the cache's.
 */
@PluginDescriptor(
	name = "Drop Table",
	description = "Look up an NPC's drops in this world: 'Drops' on its right-click menu, or search by name in the panel",
	tags = {"drops", "loot", "wiki", "npc", "rates", "panel"}
)
@Slf4j
public class DropTablePlugin extends Plugin
{
	static final String DROPS = "Drops";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ItemManager itemManager;

	@Inject
	private DropTableConfig config;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	private DropTablePanel panel;
	private final DropTablePhone phone = new DropTablePhone(this); // the phone has no sidebar: the panel as rows of its plugin sheet
	private NavigationButton navButton;
	private Map<String, Integer> itemsBySlug; // the cache's item names as the wiki's slugs, on the client thread
	private String[] itemNames; // the cache's item names by id, read with itemsBySlug

	@Override
	protected void startUp()
	{
		panel = new DropTablePanel(name -> lookup(-1, name));
		navButton = NavigationButton.builder()
			.tooltip("Drop Table")
			.icon(ImageUtil.resizeImage(ImageUtil.loadImageResource(getClass(), "nav_button.png"), 16, 16))
			.priority(7)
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
		NPC npc = entry.getNpc();
		if (!config.menuOption() || entry.getType() != MenuAction.EXAMINE_NPC || npc == null)
		{
			return;
		}
		NPCComposition composition = npc.getTransformedComposition();
		if (composition == null || composition.getCombatLevel() <= 0 || composition.getName() == null)
		{
			return;
		}
		final int id = npc.getId();
		final String name = composition.getName();
		client.createMenuEntry(1) // just above Cancel, under the NPC's own options
			.setOption(DROPS)
			.setTarget(event.getTarget())
			.setType(MenuAction.RUNELITE)
			.onClick(e -> lookup(id, name));
	}

	/** Shows a monster's drops: the panel opens and the wiki is asked (off the game thread). */
	void lookup(int npcId, String rawName)
	{
		String name = Text.removeTags(rawName == null ? "" : rawName).trim();
		if (name.isEmpty() || panel == null)
		{
			return;
		}
		int world = client.getWorld();
		phone.loading(name);
		rt4.AcademyPhonePlugins.show(this); // on the phone the sheet opens on the drops, as the sidebar does here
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
			DropTable table;
			try
			{
				table = fetch(name, npcId, world);
			}
			catch (Exception e)
			{
				log.warn("drops for {} not read: {}", name, e.toString());
				phone.message("The wiki couldn't be reached");
				SwingUtilities.invokeLater(() -> message(name, "The wiki couldn't be reached"));
				return;
			}
			if (table == null)
			{
				phone.message("No drop table for " + name);
				SwingUtilities.invokeLater(() -> message(name, "No drop table for " + name));
				return;
			}
			// each drop by the cache's own name (read on the client thread), so a wiki title that carries an id or options
			// ("Bow string 19152") shows the item's name and picture
			clientThread.invokeLater(() ->
			{
				DropTable shown = table.named(this::cacheName);
				phone.show(shown, world);
				SwingUtilities.invokeLater(() ->
				{
					if (panel != null)
					{
						panel.show(shown, world, this::image);
					}
				});
			});
		});
	}

	/** The cache's name of the item a drop's name stands for, else the name as given; on the client thread. */
	private String cacheName(String name)
	{
		int id = itemId(name);
		return id >= 0 && itemNames[id] != null ? itemNames[id] : name;
	}

	private void message(String name, String text)
	{
		if (panel != null)
		{
			panel.message(name, text);
		}
	}

	private DropTable fetch(String name, int npcId, int world) throws Exception
	{
		String title = URLEncoder.encode(name.replace(' ', '_'), "UTF-8").replace("+", "%20");
		String url = rt4.GlobalJsonConfig.wikiUrl() + "/api/page/" + title + (world > 0 ? "?world=" + world : "");
		HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
		connection.setConnectTimeout(5000);
		connection.setReadTimeout(10000);
		if (connection.getResponseCode() == 404)
		{
			return null;
		}
		try (InputStreamReader in = new InputStreamReader(rt4.AcademyHttp.capped(connection.getInputStream()), StandardCharsets.UTF_8))
		{
			return DropTable.parse(gson.fromJson(in, JsonObject.class), npcId);
		}
	}

	/** A drop's picture: its item, or the cache's item of that name (the wiki's "Gold charm (drop)" is the "Gold charm"). */
	AsyncBufferedImage image(DropTable.Drop drop)
	{
		int amount = 1;
		try
		{
			amount = Integer.parseInt(drop.getQuantity().split("[^0-9]")[0]);
		}
		catch (NumberFormatException ignored)
		{
		}
		final int shown = amount;
		AsyncBufferedImage image = new AsyncBufferedImage(clientThread, 36, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		clientThread.invokeLater(() ->
		{
			int id = drop.getItem() >= 0 ? drop.getItem() : itemId(drop.getName());
			if (id >= 0 && !rt4.AcademyRuneLiteClient.drawItem(image, id, shown, shown > 1))
			{
				return false; // again next frame, until the item's model loads
			}
			image.loaded();
			return true;
		});
		return image;
	}

	private int itemId(String name)
	{
		if (itemsBySlug == null)
		{
			Map<String, Integer> bySlug = new HashMap<>();
			String[] names = rt4.AcademyRuneLiteClient.itemNames();
			for (int id = 0; id < names.length; id++)
			{
				if (names[id] != null)
				{
					bySlug.putIfAbsent(DropTable.slug(names[id]), id);
				}
			}
			itemNames = names;
			itemsBySlug = bySlug;
		}
		return DropTable.itemOf(name, itemsBySlug); // and a wiki title's id or options dropped
	}
}
