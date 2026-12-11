package net.runelite.client.plugins.questhelper;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.BackgroundComponent;
import net.runelite.client.ui.overlay.components.TextComponent;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.ImageUtil;

/**
 * academy: Quest Helper's widget hints over the interfaces. The step's items in the backpack
 * (QuestStep.renderInventory: highlightStyleInventoryItems, a filled outline by default), and an open puzzle whose
 * answer the world holds as RuneLite's Puzzle Solver shows a sliding puzzle (OSRS's Monkey Madness panel is solved by
 * it): a dot on each of the next four slots to click, large and yellow first to small and red, and "Moves left" above.
 */
class QuestHelperWidgetOverlay extends Overlay
{
	private static final int INVENTORY = 149; // the backpack's interface
	private static final int PUZZLE_INV = 140; // the sliding puzzle's pieces (the world's container)
	private static final int DOT_MARKER_MAX_SIZE = 24, DOT_MARKER_MIN_SIZE = 4, MOVES_TO_SHOW = 4;
	private static final Color DOT_COLOR = Color.YELLOW, DOT_END_COLOR = Color.RED;
	private static final int INFO_BOX_WIDTH = 100, INFO_BOX_OFFSET_Y = 50, INFO_BOX_BORDER = 2;

	private final Client client;
	private final QuestHelperPlugin plugin;
	private final ItemManager itemManager;
	private final Map<Long, Image> fills = new HashMap<>();

	@Inject
	private QuestHelperWidgetOverlay(Client client, QuestHelperPlugin plugin, ItemManager itemManager)
	{
		this.client = client;
		this.plugin = plugin;
		this.itemManager = itemManager;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (plugin.getSelectedQuest() == null)
		{
			return null;
		}
		renderInventory(graphics);
		renderPuzzle(graphics);
		return null;
	}

	private void renderInventory(Graphics2D graphics)
	{
		QuestHelperConfig config = plugin.config();
		Set<String> names = plugin.highlightItems();
		if (names.isEmpty() || config.highlightStyleInventoryItems() == QuestHelperConfig.InventoryItemHighlightStyle.NONE)
		{
			return;
		}
		Color color = config.targetOverlayColor();
		for (WidgetItem item : client.getWidgetItems(INVENTORY))
		{
			Rectangle bounds = item.getCanvasBounds();
			ItemComposition def = bounds == null ? null : itemManager.getItemComposition(item.getId());
			if (def == null || def.getName() == null || !names.contains(def.getName().toLowerCase()))
			{
				continue;
			}
			switch (config.highlightStyleInventoryItems())
			{
				case SQUARE:
					graphics.setColor(ColorUtil.colorWithAlpha(color, 65));
					graphics.fill(bounds);
					graphics.setColor(color);
					graphics.draw(bounds);
					break;
				case OUTLINE:
					outline(graphics, item, color);
					break;
				case FILLED_OUTLINE:
					outline(graphics, item, color);
					Image fill = fill(item, color);
					if (fill != null)
					{
						graphics.drawImage(fill, bounds.x, bounds.y, null);
					}
					break;
				default:
			}
		}
	}

	private void outline(Graphics2D graphics, WidgetItem item, Color color)
	{
		BufferedImage outline = itemManager.getItemOutline(item.getId(), item.getQuantity(), color);
		if (outline != null)
		{
			graphics.drawImage(outline, item.getCanvasBounds().x, item.getCanvasBounds().y, null);
		}
	}

	/** The item's picture filled with the colour at 65 alpha (made once its picture is drawn, a frame or two on). */
	private Image fill(WidgetItem item, Color color)
	{
		long key = ((long) item.getId() << 32) | (item.getQuantity() & 0xFFFFFFFFL);
		if (fills.size() > 64)
		{
			fills.clear();
		}
		if (!fills.containsKey(key))
		{
			fills.put(key, null);
			AsyncBufferedImage image = itemManager.getImage(item.getId(), item.getQuantity(), false);
			image.onLoaded(() -> fills.put(key, ImageUtil.fillImage(image, ColorUtil.colorWithAlpha(color, 65))));
		}
		return fills.get(key);
	}

	/** PuzzleSolverOverlay's dots and remaining moves, from the world's answer and where the gap is now. */
	@SuppressWarnings("unchecked")
	private void renderPuzzle(Graphics2D graphics)
	{
		Map<String, Object> puzzle = plugin.puzzle();
		if (puzzle == null || !(puzzle.get("next") instanceof List) || !(puzzle.get("interface") instanceof Number) || !(puzzle.get("component") instanceof Number))
		{
			return;
		}
		int component = ((Number) puzzle.get("interface")).intValue() << 16 | ((Number) puzzle.get("component")).intValue();
		Rectangle box = client.getComponentBounds(component);
		if (box == null)
		{
			return;
		}
		List<Integer> next = new ArrayList<>();
		for (Object o : (List<Object>) puzzle.get("next"))
		{
			next.add(((Number) o).intValue());
		}
		int left = puzzle.get("left") instanceof Number ? ((Number) puzzle.get("left")).intValue() : next.size();
		// the world's answer is at most a second old: the moves made since (each puts the gap where it clicked) come off it
		int gap = gap();
		int made = next.indexOf(gap) + 1;
		if (gap >= 0 && made == 0 && !next.isEmpty() && !adjacent(gap, next.get(0)))
		{
			next.clear(); // the gap went another way: the next answer has the moves from there
		}
		next = next.subList(Math.min(made, next.size()), next.size());
		left -= made;
		for (int i = 1; i <= Math.min(MOVES_TO_SHOW, next.size()); i++)
		{
			Rectangle slot = client.getSlotBounds(component, next.get(i - 1));
			if (slot == null)
			{
				continue;
			}
			int size = (int) Math.round(DOT_MARKER_MAX_SIZE - (double) ((i - 1) * (DOT_MARKER_MAX_SIZE - DOT_MARKER_MIN_SIZE)) / (MOVES_TO_SHOW - 1));
			int x = (int) slot.getCenterX() - size / 2 - 1;
			int y = (int) slot.getCenterY() - size / 2 - 1;
			graphics.setColor(ColorUtil.colorLerp(DOT_COLOR, DOT_END_COLOR, (double) (i - 1) / (MOVES_TO_SHOW - 1)));
			graphics.fillOval(x, y, size, size);
			graphics.setColor(Color.BLACK);
			graphics.drawOval(x - 1, y - 1, size + 1, size + 1);
		}
		String info = left <= 0 ? "Solved!" : "Moves left: " + left;
		FontMetrics fm = graphics.getFontMetrics();
		int x = box.x + box.width / 2 - INFO_BOX_WIDTH / 2;
		int y = box.y - INFO_BOX_OFFSET_Y;
		BackgroundComponent background = new BackgroundComponent();
		background.setRectangle(new Rectangle(x, y, INFO_BOX_WIDTH, INFO_BOX_BORDER + fm.getHeight() + INFO_BOX_BORDER));
		background.render(graphics);
		TextComponent text = new TextComponent();
		text.setPosition(new java.awt.Point(x + (INFO_BOX_WIDTH - fm.stringWidth(info)) / 2, y + fm.getHeight()));
		text.setText(info);
		text.render(graphics);
	}

	/** The puzzle's empty slot now, or -1. */
	private int gap()
	{
		ItemContainer pieces = client.getItemContainer(PUZZLE_INV);
		if (pieces == null)
		{
			return -1;
		}
		Item[] items = pieces.getItems();
		for (int i = 0; i < 25; i++)
		{
			if (i >= items.length || items[i].getId() < 0)
			{
				return i;
			}
		}
		return -1;
	}

	private static boolean adjacent(int a, int b)
	{
		return Math.abs(a % 5 - b % 5) + Math.abs(a / 5 - b / 5) == 1;
	}
}
