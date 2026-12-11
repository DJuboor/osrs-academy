package net.runelite.client.plugins.questhelper;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/** academy: Quest Helper's step box (QuestHelperOverlay): the quest, the step to do now, what's missing for it. */
class QuestHelperOverlay extends OverlayPanel
{
	private static final Color TITLE = new Color(255, 152, 31);

	private final QuestHelperPlugin plugin;

	@Inject
	private QuestHelperOverlay(QuestHelperPlugin plugin)
	{
		super(plugin);
		this.plugin = plugin;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	@Override
	@SuppressWarnings("unchecked")
	public Dimension render(Graphics2D graphics)
	{
		Map<String, Object> answer = plugin.getHelper();
		if (!plugin.config().showOverlay() || answer == null || plugin.getSelectedQuest() == null)
		{
			return null;
		}
		panelComponent.setPreferredSize(new Dimension(200, 0));
		panelComponent.getChildren().add(TitleComponent.builder().text(String.valueOf(answer.get("quest"))).color(TITLE).build());
		Map<String, Object> step = (Map<String, Object>) answer.get("step");
		if (step == null)
		{
			String done = "done".equals(answer.get("state")) ? "Quest complete." : String.valueOf(answer.getOrDefault("journal", answer.getOrDefault("note", "")));
			panelComponent.getChildren().add(LineComponent.builder().left(done).build());
			return super.render(graphics);
		}
		Map<String, Object> next = (Map<String, Object>) step.get("next");
		if (next != null && next.get("text") != null)
		{
			panelComponent.getChildren().add(LineComponent.builder().left(String.valueOf(next.get("text"))).build());
			panelComponent.getChildren().add(LineComponent.builder().left("Then: " + step.get("text")).leftColor(Color.LIGHT_GRAY).build());
		}
		else
		{
			panelComponent.getChildren().add(LineComponent.builder().left(String.valueOf(step.get("text"))).build());
		}
		return super.render(graphics);
	}
}
