package net.runelite.client.plugins.inventoryviewer;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.components.ComponentConstants;

@PluginDescriptor(name = "Inventory Viewer", description = "Keep your backpack visible while using prayers, spells or other tabs",
	tags = {"inventory", "backpack", "pvm"}, enabledByDefault = false)
public class InventoryViewerPlugin extends Plugin
{
	@Inject private Client client;
	@Inject private OverlayManager overlays;
	private final Viewer viewer = new Viewer();
	private static final int SLOTS = 28;
	private Item[] previous = new Item[SLOTS];
	private volatile BufferedImage[] icons;

	@Override protected void startUp()
	{
		overlays.add(viewer);
	}

	@Override protected void shutDown()
	{
		overlays.remove(viewer);
		clear();
	}

	private void clear()
	{
		icons = null;
		previous = new Item[SLOTS];
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		clear();
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		ItemContainer pack = client.getItemContainer(93);
		if (pack == null)
		{
			clear();
			return;
		}
		Item[] slots = pack.getItems();
		BufferedImage[] last = icons;
		BufferedImage[] next = last == null ? new BufferedImage[SLOTS] : last.clone();
		for (int i = 0; i < SLOTS; i++)
		{
			Item item = i < slots.length ? slots[i] : null;
			if (item == null || item.getId() < 0 || item.getQuantity() <= 0)
			{
				next[i] = null;
			}
			else if (next[i] == null || !item.equals(previous[i]))
			{
				BufferedImage image = new BufferedImage(36, 32, BufferedImage.TYPE_INT_ARGB);
				// A missing model retries next tick, with no callbacks queued for a discarded stack.
				next[i] = rt4.AcademyRuneLiteClient.drawItem(image, item.getId(), item.getQuantity(), true) ? image : null;
			}
			previous[i] = item;
		}
		icons = next;
	}

	private final class Viewer extends Overlay
	{
		Viewer()
		{
			super(InventoryViewerPlugin.this);
		}

		@Override public String getName()
		{
			return "InventoryViewerOverlay";
		}

		@Override public Dimension render(Graphics2D g)
		{
			BufferedImage[] items = icons;
			if (items == null || client.getComponentBounds(149 << 16) != null || rt4.AcademyBank.open())
			{
				return null;
			}
			g.setColor(ComponentConstants.STANDARD_BACKGROUND_COLOR);
			g.fillRect(0, 0, 152, 232);
			for (int i = 0; i < items.length; i++)
			{
				if (items[i] != null)
				{
					g.drawImage(items[i], 4 + (i % 4) * 36, 4 + (i / 4) * 32, null);
				}
			}
			return new Dimension(152, 232);
		}
	}
}
