package net.runelite.client.plugins;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.components.LineComponent;

/** Compute the panel on the game tick. Drawing a frame should never query containers or item definitions. */
public abstract class TickPanelPlugin extends Plugin
{
	@Inject protected Client client;
	@Inject private OverlayManager overlays;
	private volatile List<LineComponent> lines = List.of();
	private final OverlayPanel panel = new OverlayPanel(this)
	{
		@Override public String getName()
		{
			return TickPanelPlugin.this.getClass().getSimpleName() + "Panel";
		}

		@Override public Dimension render(Graphics2D graphics)
		{
			List<LineComponent> current = lines;
			if (current.isEmpty())
			{
				return null;
			}
			panelComponent.getChildren().addAll(current);
			return super.render(graphics);
		}
	};

	protected abstract List<LineComponent> snapshot();

	protected void resetSession()
	{
	}

	protected static LineComponent line(String label, String value)
	{
		return LineComponent.builder().left(label).right(value).build();
	}

	@Subscribe
	public final void onGameTick(GameTick event)
	{
		lines = snapshot();
	}

	@Subscribe
	public final void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING
			|| event.getGameState() == GameState.CONNECTION_LOST)
		{
			resetSession();
		}
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			lines = List.of();
		}
	}

	@Override protected void startUp()
	{
		overlays.add(panel);
	}

	@Override protected void shutDown()
	{
		overlays.remove(panel);
		resetSession();
		lines = List.of();
	}
}
