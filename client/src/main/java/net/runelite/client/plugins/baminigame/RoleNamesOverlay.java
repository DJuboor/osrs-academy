package net.runelite.client.plugins.baminigame;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/** academy: this world's own: each teammate's role above their head in a wave, in the role's colour. */
class RoleNamesOverlay extends Overlay
{
	/** Where Player Indicators writes a name above a head; the role goes a line higher, so that both can be read. */
	private static final int NAME_MARGIN = 40, LINE = 13;

	private final Client client;
	private final BaMinigameConfig config;
	private final BaMinigamePlugin plugin;

	@Inject
	private RoleNamesOverlay(Client client, BaMinigameConfig config, BaMinigamePlugin plugin)
	{
		super(plugin);
		this.client = client;
		this.config = config;
		this.plugin = plugin;
		setPosition(OverlayPosition.DYNAMIC);
		setPriority(PRIORITY_MED);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showRoleNames() || plugin.getRole() == null)
		{
			return null;
		}

		graphics.setFont(FontManager.getRunescapeBoldFont());
		for (Player player : client.getPlayers())
		{
			final Role role = plugin.getRole(player);
			final Point name = role == null ? null
				: player.getCanvasTextLocation(graphics, role.getName(), player.getLogicalHeight() + NAME_MARGIN);
			if (name != null)
			{
				final Point above = new Point(name.getX(), name.getY() - LINE);
				OverlayUtil.renderTextLocation(graphics, above, role.getName(), color(role));
			}
		}

		return null;
	}

	/** The role's colour as its icon has it, light enough to read on the arena's brown floor. */
	static Color color(Role role)
	{
		switch (role)
		{
			case ATTACKER:
				return new Color(255, 70, 70);
			case DEFENDER:
				return new Color(90, 170, 255);
			case HEALER:
				return new Color(70, 225, 70);
			default:
				return role.getColor();
		}
	}
}
