package net.runelite.client.plugins.varplog;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.events.VarbitChanged;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPosition;
import rt4.GlRenderer;

/**
 * academy: 2009scape's Varp Log (Ceikry) as a RuneLite plugin, off until turned on (it was ::varplog, for staff): the
 * last varps the world set, with the time, at the top left (five, ten in HD), each also in the client's log.
 */
@Slf4j
@PluginDescriptor(
	name = "Varp Log",
	description = "Lists the varps the world sets as they change",
	tags = {"debug", "varp", "developer"},
	enabledByDefault = false
)
public class VarpLogPlugin extends Plugin
{
	@Inject
	private OverlayManager overlayManager;

	private final Deque<String> updates = new ArrayDeque<>(); // "[HH:mm:ss] id => value", oldest first
	private final SimpleDateFormat time = new SimpleDateFormat("HH:mm:ss");

	private final Overlay overlay = new Overlay(this)
	{
		{
			setPosition(OverlayPosition.DYNAMIC);
			setLayer(OverlayLayer.ABOVE_WIDGETS);
		}

		@Override
		public Dimension render(Graphics2D g)
		{
			g.setFont(FontManager.getRunescapeSmallFont());
			g.setColor(Color.YELLOW);
			g.drawString("Varp Updates:", 10, 30);
			int y = 30;
			for (String update : updates)
			{
				g.drawString(update, 10, y += 15);
			}
			return null;
		}
	};

	@Override
	protected void startUp()
	{
		updates.clear();
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		String at = time.format(new Date());
		add(updates, "[" + at + "] " + e.getVarpId() + " => " + e.getValue(), GlRenderer.enabled ? 10 : 5);
		log.info("[VARP Update]{} {}->{}", at, e.getVarpId(), e.getValue());
	}

	/** The newest last, the oldest dropped past max. */
	static void add(Deque<String> updates, String update, int max)
	{
		while (updates.size() >= max)
		{
			updates.removeFirst();
		}
		updates.addLast(update);
	}
}
