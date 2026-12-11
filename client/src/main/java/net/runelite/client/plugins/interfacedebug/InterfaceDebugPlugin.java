package net.runelite.client.plugins.interfacedebug;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPosition;
import rt4.AcademyComponentDraw;
import rt4.Component;

/**
 * academy: 2009scape's Interface Debug (Ceikry) as a RuneLite plugin, off until turned on (it was ::debug_iface, for
 * staff): each drawn component's index in its parent (and its model), coloured by its type, and at the top the varps
 * the labelled components are triggered by. Verbose labels every component.
 */
@PluginDescriptor(
	name = "Interface Debug",
	description = "Labels interface components with their index and model, and lists the varps they read",
	tags = {"debug", "interface", "varp", "developer"},
	enabledByDefault = false
)
public class InterfaceDebugPlugin extends Plugin
{
	@ConfigGroup("interfacedebug")
	public interface InterfaceDebugConfig extends Config
	{
		@ConfigItem(keyName = "verbose", name = "Verbose", description = "Label every component, not only the ones that act")
		default boolean verbose()
		{
			return false;
		}
	}

	/** A label to draw: its text, where, its colour. */
	static final class Label
	{
		final String text;
		final int x, y;
		final Color color;

		Label(String text, int x, int y, Color color)
		{
			this.text = text;
			this.x = x;
			this.y = y;
			this.color = color;
		}
	}

	private static final int MAX_LABELS = 4000; // a frame's worth; more means the overlay is not drawing

	@Inject
	private Client client;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private InterfaceDebugConfig config; // the field PluginManager finds the plugin's config by

	private final List<Label> labels = new ArrayList<>(); // this frame's, from the game thread's draw
	private final Set<Integer> varps = new LinkedHashSet<>();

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
			for (Label l : labels)
			{
				g.setColor(l.color);
				g.drawString(l.text, l.x, l.y);
			}
			labels.clear();
			String header = varpLine(varps);
			g.setColor(Color.YELLOW);
			g.drawString(header, client.getCanvasWidth() / 2 - 100 - g.getFontMetrics().stringWidth(header) / 2, 20); // centred there
			return null;
		}
	};

	@Override
	protected void startUp()
	{
		labels.clear();
		varps.clear();
		AcademyComponentDraw.debug = this::drawn;
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		AcademyComponentDraw.debug = null;
		overlayManager.remove(overlay);
	}

	private void drawn(int index, Component c, int x, int y)
	{
		if (!labelled(c, config.verbose()) || labels.size() >= MAX_LABELS)
		{
			return;
		}
		labels.add(new Label(label(index, c.modelId), x, y, color(c.type)));
		if (c.varpTriggers != null)
		{
			for (int varp : c.varpTriggers)
			{
				varps.add(varp);
			}
		}
	}

	/** Not verbose, as the plugin chose: shown components of type 0 or 9, and of type 5 with no script or trigger. */
	static boolean labelled(Component c, boolean verbose)
	{
		if (verbose)
		{
			return true;
		}
		boolean acts = c.onOptionClick != null || c.onMouseOver != null || c.onHold != null || c.varpTriggers != null
			|| c.onVarcstrTransmit != null || c.onVarcTransmit != null || c.cs1ComparisonOpcodes != null;
		return !c.hidden && (c.type == 0 || c.type == 9 || (c.type == 5 && !acts));
	}

	static String label(int index, int modelId)
	{
		return index + (modelId != 0 ? " (" + modelId + ")" : "");
	}

	/** The type's colour, as the plugin had it: green with red and blue growing with the type. */
	static Color color(int type)
	{
		return new Color(((type * 50) << 16 | 255 << 8 | Math.min(type * 50, 255)) & 0xFFFFFF);
	}

	static String varpLine(Set<Integer> varps)
	{
		StringBuilder sb = new StringBuilder("Varps: [");
		for (int varp : varps)
		{
			sb.append(varp).append(' ');
		}
		return sb.append(']').toString();
	}
}
