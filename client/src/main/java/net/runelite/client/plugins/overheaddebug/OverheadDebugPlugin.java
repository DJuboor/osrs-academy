package net.runelite.client.plugins.overheaddebug;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPosition;
import rt4.AcademyRuneLite;
import rt4.JagString;
import rt4.Npc;
import rt4.NpcType;
import rt4.PathingEntity;
import rt4.Player;

/**
 * academy: 2009scape's Overhead Debug (Ceikry) as a RuneLite plugin, off until turned on (it was ::npcdebug, for
 * staff): over each player its name, over each NPC its name (or its wrapper's), spot animation, BAS, animation and the
 * varbit that picks its form.
 */
@PluginDescriptor(
	name = "Overhead Debug",
	description = "Shows NPCs' animations, BAS and form varbit over their heads, and players' names",
	tags = {"debug", "npcs", "animation", "developer"},
	enabledByDefault = false
)
public class OverheadDebugPlugin extends Plugin
{
	private static final JagString NULL = JagString.parse("null");

	@Inject
	private OverlayManager overlayManager;

	private final List<Object[]> texts = new ArrayList<>(); // {text, x, y}: this frame's, from the scene's overheads

	private final Overlay overlay = new Overlay(this)
	{
		{
			setPosition(OverlayPosition.DYNAMIC);
			setLayer(OverlayLayer.ABOVE_SCENE);
		}

		@Override
		public Dimension render(Graphics2D g)
		{
			g.setFont(FontManager.getRunescapeSmallFont());
			g.setColor(Color.YELLOW);
			for (Object[] t : texts)
			{
				String text = (String) t[0];
				g.drawString(text, (int) t[1] - g.getFontMetrics().stringWidth(text) / 2, (int) t[2]);
			}
			texts.clear();
			return null;
		}
	};

	@Override
	protected void startUp()
	{
		texts.clear();
		AcademyRuneLite.overheads = this::drawn;
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		AcademyRuneLite.overheads = null;
		overlayManager.remove(overlay);
	}

	private void drawn(PathingEntity entity, int x, int y)
	{
		String text = entity instanceof Npc ? npcText((Npc) entity) : entity instanceof Player ? String.valueOf(((Player) entity).username) : null;
		if (text != null && texts.size() < 1000)
		{
			texts.add(new Object[]{text, x, y});
		}
	}

	private static String npcText(Npc npc)
	{
		NpcType type = npc.type;
		if (type == null)
		{
			return null;
		}
		NpcType multi = type.name.strEquals(NULL) && type.multiNpcs != null ? type.getMultiNpc() : null; // only a wrapper has forms
		String name = type.name.strEquals(NULL) ? multi != null ? "Wrapper [" + multi.name + "]" : "Wrapper" : type.name.toString();
		return text(name, npc.spotAnimId, npc.getBasId(), npc.seqId, type.multiNpcVarbit);
	}

	/** "Guard [G: -1] [R: 1426] [A: 808] [Vb: -1]": spot animation, BAS, animation, form varbit. */
	static String text(String name, int spotAnim, int bas, int seq, int varbit)
	{
		return name + " [G: " + spotAnim + "] [R: " + bas + "] [A: " + seq + "] [Vb: " + varbit + "]";
	}
}
