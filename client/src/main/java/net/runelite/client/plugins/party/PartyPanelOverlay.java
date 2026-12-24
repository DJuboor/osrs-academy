package net.runelite.client.plugins.party;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.ProgressBarComponent;
import net.runelite.client.ui.overlay.components.TextComponent;

/**
 * The Party plugin's member boxes: the name, a hitpoints bar and a prayer bar, each "now/max". A group too big for
 * whole boxes gets a row each, the name on the hitpoints bar over a thin prayer bar, the most hurt first.
 */
class PartyPanelOverlay extends OverlayPanel
{
	/** RuneLite's PartyMemberBox colours. */
	private static final Color HP = new Color(0, 146, 54, 230), HP_LOST = new Color(102, 15, 16, 230);
	private static final Color PRAYER = new Color(0, 149, 151), PRAYER_LOST = Color.BLACK;
	private static final Color AWAY = new Color(160, 160, 160);
	/** Up to this many are whole boxes; more are rows, and past {@link #ROWS} only counted. */
	static final int BOXES = 5, ROWS = 12;

	private final PartyPanelPlugin plugin;

	PartyPanelOverlay(PartyPanelPlugin plugin)
	{
		super(plugin);
		this.plugin = plugin;
		if (!rt4.AcademyPhone.on)
		{
			setPosition(OverlayPosition.BOTTOM_LEFT); // over the chat: the top left is where the minigames' own counters are
		}
		panelComponent.setGap(new Point(0, 3));
	}

	@Override public String getName()
	{
		return "PartyPanelPluginPanel"; // where a player dragged the panel is kept by this name
	}

	@Override public Dimension render(Graphics2D graphics)
	{
		List<PartyPanelPlugin.Member> members = plugin.members();
		if (members.size() < 2) // alone in a group: one's own orbs say it
		{
			return null;
		}
		panelComponent.getChildren().addAll(lines(members));
		return super.render(graphics);
	}

	static List<LayoutableRenderableEntity> lines(List<PartyPanelPlugin.Member> members)
	{
		List<LayoutableRenderableEntity> out = new ArrayList<>();
		if (members.size() <= BOXES)
		{
			members.forEach(m -> out.add(new Box(m, false)));
			return out;
		}
		members.stream().sorted(Comparator.comparingDouble(m -> (double) m.hp / Math.max(1, m.maxHp))).limit(ROWS)
			.forEach(m -> out.add(new Box(m, true)));
		if (members.size() > ROWS)
		{
			out.add(LineComponent.builder().left("Less hurt").right("+" + (members.size() - ROWS)).build());
		}
		return out;
	}

	/** Beside the name of one who is not here: why they can't be seen. */
	static String place(PartyPanelPlugin.Member m)
	{
		return "floor".equals(m.where) ? "other floor" : "away".equals(m.where) ? "away" : "";
	}

	@Setter
	static class Box implements LayoutableRenderableEntity
	{
		private static final int BAR = 16, THIN = 4;
		final PartyPanelPlugin.Member member;
		private final boolean row;
		private Point preferredLocation = new Point();
		private Dimension preferredSize = new Dimension(129, 0);
		@Getter
		private final Rectangle bounds = new Rectangle();

		Box(PartyPanelPlugin.Member member, boolean row)
		{
			this.member = member;
			this.row = row;
		}

		@Override public Dimension render(Graphics2D g)
		{
			int x = preferredLocation.x, y = preferredLocation.y, w = preferredSize.width;
			String place = place(member);
			Color name = place.isEmpty() ? Color.WHITE : AWAY;
			ProgressBarComponent hp = bar(member.hp, member.maxHp, HP, HP_LOST);
			if (row)
			{
				hp.setLeftLabel(member.name);
				hp.setRightLabel(String.valueOf(member.hp)); // the name takes the room of the rest
				hp.setFontColor(name);
			}
			else
			{
				FontMetrics font = g.getFontMetrics();
				text(g, member.name, x, y + font.getHeight(), name);
				text(g, place, x + w - font.stringWidth(place), y + font.getHeight(), AWAY);
				y += font.getHeight() + 2;
				hp.setCenterLabel(member.hp + "/" + member.maxHp);
			}
			hp.setPreferredLocation(new Point(x, y));
			hp.setPreferredSize(new Dimension(w, BAR));
			hp.render(g);
			y += BAR;
			if (row)
			{
				int left = (int) (w * Math.min(1.0, (double) member.prayer / Math.max(1, member.maxPrayer)));
				g.setColor(PRAYER_LOST);
				g.fillRect(x + left, y, w - left, THIN);
				g.setColor(PRAYER);
				g.fillRect(x, y, left, THIN);
				y += THIN;
			}
			else
			{
				ProgressBarComponent prayer = bar(member.prayer, member.maxPrayer, PRAYER, PRAYER_LOST);
				prayer.setCenterLabel(member.prayer + "/" + member.maxPrayer);
				prayer.setPreferredLocation(new Point(x, y + 1));
				prayer.setPreferredSize(new Dimension(w, BAR));
				prayer.render(g);
				y += BAR + 1;
			}
			bounds.setBounds(preferredLocation.x, preferredLocation.y, w, y - preferredLocation.y);
			return bounds.getSize();
		}

		private static ProgressBarComponent bar(int now, int max, Color have, Color lost)
		{
			ProgressBarComponent bar = new ProgressBarComponent();
			bar.setLabelDisplayMode(ProgressBarComponent.LabelDisplayMode.TEXT_ONLY);
			bar.setMaximum(Math.max(1, max));
			bar.setValue(Math.max(0, now));
			bar.setForegroundColor(have);
			bar.setBackgroundColor(lost);
			return bar;
		}

		private static void text(Graphics2D g, String text, int x, int y, Color color)
		{
			TextComponent t = new TextComponent();
			t.setText(text);
			t.setPosition(new Point(x, y));
			t.setColor(color);
			t.render(g);
		}
	}
}
