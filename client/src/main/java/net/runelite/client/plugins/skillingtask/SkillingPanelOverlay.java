package net.runelite.client.plugins.skillingtask;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/** academy: what the skilling task needs (green once carried or on the toolbelt), what is left of it, places to do it (it counts anywhere) and the full Gatherer's outfit's help. */
class SkillingPanelOverlay extends OverlayPanel
{
	private final SkillingSlayerConfig config;
	private final SkillingSlayerPlugin plugin;

	@Inject
	private SkillingPanelOverlay(SkillingSlayerPlugin plugin, SkillingSlayerConfig config)
	{
		super(plugin);
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.TOP_LEFT);
		setPriority(PRIORITY_LOW);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		SkillingTarget target = plugin.getTarget();
		if (!config.showPanel() || target == null || !plugin.isShown())
		{
			return null;
		}

		panelComponent.getChildren().add(TitleComponent.builder()
			.text(target.getTitle())
			.color(SkillingSlayerPlugin.TITLE)
			.build());
		panelComponent.getChildren().add(LineComponent.builder()
			.left("Left:")
			.leftColor(Color.YELLOW)
			.right(Integer.toString(plugin.getAmount()))
			.build());

		if (!target.getNeeds().isEmpty())
		{
			panelComponent.getChildren().add(LineComponent.builder().left("You need:").leftColor(Color.YELLOW).build());
			for (Need need : target.getNeeds())
			{
				panelComponent.getChildren().add(LineComponent.builder()
					.left(need.getLabel())
					.leftColor(plugin.has(need) ? Color.GREEN : Color.WHITE)
					.build());
			}
		}

		panelComponent.getChildren().add(LineComponent.builder().left("Try:").leftColor(Color.YELLOW).build());
		panelComponent.getChildren().add(LineComponent.builder().left(target.getWhere()).build());
		if (plugin.hasOutfit())
		{
			panelComponent.getChildren().add(LineComponent.builder().left("Gatherer's outfit:").leftColor(Color.YELLOW).build());
			panelComponent.getChildren().add(LineComponent.builder().left("5% count twice").leftColor(Color.GREEN).build());
		}
		return super.render(graphics);
	}
}
