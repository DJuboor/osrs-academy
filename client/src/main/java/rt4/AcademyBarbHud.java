package rt4;

import java.util.ArrayList;
import java.util.List;

/**
 * academy: what the BA Minigame plugin writes into Barbarian Assault's role overlays (485 attacker, 486 collector, 487
 * defender, 488 healer), as RuneLite's writes into OSRS's widgets: the wave's line and icon, the partner's role hidden, the
 * healer's teammates' health hidden, and rows of its own under the role's in the same font and columns. show() is called
 * each frame before the interfaces are drawn, as the world writes the wave's line again; restore() puts all of it back.
 */
public final class AcademyBarbHud {
	/** A line of the plugin's under the role's: an icon (a sprite, or an item's) and a text. */
	public static final class Row {
		final int spriteId, objId;
		final String text;

		private Row(int spriteId, int objId, String text) {
			this.spriteId = spriteId;
			this.objId = objId;
			this.text = text;
		}

		public static Row sprite(int spriteId, String text) {
			return new Row(spriteId, -1, text);
		}

		public static Row item(int objId, String text) {
			return new Row(-1, objId, text);
		}
	}

	/** By overlay from 485: the layer all of these are in, the wave's text and icon, the role's text and icon. */
	private static final int[][] PARTS = {{0, 2, 1, 9, 8}, {0, 2, 1, 8, 7}, {8, 1, 0, 7, 6}, {27, 29, 28, 35, 34}};
	/** The healer overlay's teammates: a layer of their own. */
	private static final int HEALER = 488, TEAMMATES = 0;
	/** A row's height, the wave line's room for its time, a row's text, and the check box in the 17 wide icon's place. */
	private static final int ROW = 20, WAVE_WIDTH = 160, TEXT_WIDTH = 120, CHECK_SIZE = 13, CHECK_INSET = 2;

	private static Component[] changed; // the overlay's: PARTS' five, then the teammates' (or null)
	private static Component wave, icon; // as the cache has them: their place, size and picture
	private static Component[] rows; // the layer's made components: icon and text by turns

	private AcademyBarbHud() {
	}

	/**
	 * The overlay as the plugin has it: the wave's line, its icon's sprite (-1 the game's own), whether the partner's role and
	 * the teammates' health are hidden, and the plugin's rows. Nothing while its interface isn't loaded.
	 */
	public static void show(int overlay, String waveText, int waveSprite, boolean hideRole, boolean hideTeammates, List<Row> added) {
		int[] part = PARTS[overlay - 485];
		Component[] all = InterfaceList.components == null || overlay >= InterfaceList.components.length ? null : InterfaceList.components[overlay];
		if (all == null || all.length <= part[3] || all[part[0]] == null || all[part[3]] == null) {
			restore();
			return;
		}
		if (changed == null || changed[1] != all[part[1]]) {
			restore();
			changed = new Component[] {all[part[0]], all[part[1]], all[part[2]], all[part[3]], all[part[4]], overlay == HEALER ? all[TEAMMATES] : null};
			wave = place(changed[1]);
			icon = place(changed[2]);
		}
		Component layer = changed[0], text = changed[1], sprite = changed[2], role = changed[3], roleIcon = changed[4];
		text(text, waveText);
		if (text.width != WAVE_WIDTH) { // grown to the left: the line is right-aligned
			move(text, wave.x + wave.width - WAVE_WIDTH, wave.y, WAVE_WIDTH, wave.height);
		}
		int picture = waveSprite == -1 ? icon.spriteId : waveSprite;
		if (sprite.spriteId != picture) {
			sprite.spriteId = picture;
			if (waveSprite == -1) {
				move(sprite, icon.x, icon.y, icon.width, icon.height);
			} else {
				move(sprite, icon.x + CHECK_INSET, icon.y, CHECK_SIZE, CHECK_SIZE);
			}
		}
		hide(role, hideRole);
		hide(roleIcon, hideRole);
		if (changed[5] != null) {
			hide(changed[5], hideTeammates);
		}

		if (rows == null || layer.createdComponents != rows || rows.length != added.size() * 2) {
			layer.createdComponents = rows = new Component[added.size() * 2];
			for (int i = 0; i < rows.length; i++) {
				rows[i] = make(layer, i, i % 2 == 0 ? 5 : 4);
			}
		}
		for (int i = 0; i < added.size(); i++) {
			int y = (hideRole ? i : i + 1) * ROW;
			Component at = rows[i * 2], line = rows[i * 2 + 1];
			Row row = added.get(i);
			at.spriteId = row.spriteId;
			at.objId = row.objId;
			boolean item = row.objId != -1; // an item's picture is 36 by 32: small, and a little taller than the icons
			move(at, roleIcon.x, roleIcon.y + y - (item ? 2 : 0), 17, item ? 17 : 13);
			line.font = role.font;
			line.color = role.color;
			line.shadowed = role.shadowed;
			line.halign = 2;
			line.valign = role.valign;
			line.vpadding = role.vpadding;
			move(line, role.x + role.width - TEXT_WIDTH, role.y + y, TEXT_WIDTH, role.height);
			text(line, row.text);
		}
	}

	/** The overlay back as the game has it (its wave's line without the time). */
	public static void restore() {
		if (changed == null) {
			return;
		}
		String line = changed[1].text == null ? "" : changed[1].text.toString();
		if (line.contains(" / ")) {
			text(changed[1], line.substring(0, line.indexOf(" / ")));
		}
		move(changed[1], wave.x, wave.y, wave.width, wave.height);
		changed[2].spriteId = icon.spriteId;
		move(changed[2], icon.x, icon.y, icon.width, icon.height);
		for (int i = 3; i < changed.length; i++) {
			if (changed[i] != null) {
				hide(changed[i], false);
			}
		}
		if (changed[0].createdComponents == rows) {
			changed[0].createdComponents = null;
			InterfaceList.redraw(changed[0]);
		}
		changed = null;
		rows = null;
	}

	private static Component place(Component c) {
		Component at = new Component();
		at.x = c.x;
		at.y = c.y;
		at.width = c.width;
		at.height = c.height;
		at.spriteId = c.spriteId;
		return at;
	}

	private static Component make(Component layer, int index, int type) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.createdComponentId = index;
		c.id = c.overlayer = layer.id;
		c.objDrawText = false;
		return c;
	}

	private static void move(Component c, int x, int y, int width, int height) {
		if (c.x != x || c.y != y || c.width != width || c.height != height) {
			c.x = c.baseX = x;
			c.y = c.baseY = y;
			c.width = c.baseWidth = width;
			c.height = c.baseHeight = height;
			InterfaceList.redraw(c);
		}
	}

	private static void text(Component c, String text) {
		if (c.text == null || !c.text.toString().equals(text)) {
			c.text = JagString.of(text);
			InterfaceList.redraw(c);
		}
	}

	private static void hide(Component c, boolean hidden) {
		if (c.hidden != hidden) {
			c.hidden = hidden;
			InterfaceList.redraw(c);
		}
	}
}
