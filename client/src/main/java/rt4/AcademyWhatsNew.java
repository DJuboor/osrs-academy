package rt4;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * academy: "What's new", the first time a friend's client runs after an update moved in (AcademyUpdate): the ship lines between
 * the old client and this one, at the top of the game screen for two minutes (this client's overlays take no clicks).
 */
final class AcademyWhatsNew extends OverlayPanel {
	static final long SHOWN_MS = 120_000;
	private final List<String> lines;
	private long until;

	/** The most ship lines shown: the newest, as a client many updates behind would otherwise cover the game. */
	static final int MOST = 5;

	AcademyWhatsNew(List<String> lines) {
		this.lines = shown(lines);
		setPosition(OverlayPosition.TOP_CENTER);
		panelComponent.setPreferredSize(new Dimension(260, 0));
	}

	/** The newest [MOST] lines (the list runs oldest first), and a line counting the rest. */
	static List<String> shown(List<String> lines) {
		if (lines.size() <= MOST) {
			return lines;
		}
		List<String> out = new java.util.ArrayList<>(lines.subList(lines.size() - MOST, lines.size()));
		int rest = lines.size() - MOST;
		out.add("and " + rest + " earlier update" + (rest == 1 ? "" : "s"));
		return out;
	}

	@Override
	public Dimension render(Graphics2D graphics) {
		long now = System.currentTimeMillis();
		if (until == 0) {
			until = now + SHOWN_MS; // from the first frame it is drawn, not from login
		}
		if (now > until) {
			return null;
		}
		panelComponent.getChildren().add(TitleComponent.builder().text("What's new").build());
		for (String line : lines) {
			panelComponent.getChildren().add(LineComponent.builder().left("- " + line).build());
		}
		return super.render(graphics);
	}
}
