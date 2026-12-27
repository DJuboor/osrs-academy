package content.area.tutisland;

import core.cache.def.impl.DataMap;
import core.game.component.CloseEvent;
import core.game.component.Component;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.appearance.BodyPart;
import core.game.node.entity.player.link.appearance.Gender;
import core.tools.RandomFunction;

import static core.api.ContentAPIKt.*;

/**
 * Represents the class used to handle the character design.
 * @author Emperor
 * @author Vexia
 * 
 */
public final class CharacterDesign {

	/**
	 * The client's own lists of each body part's looks (its scripts' enums: head, jaw, torso, arms, wrists, legs, feet), male
	 * then female. Its place in a head's or a jaw's list is from 1; in the others 0 is the list's default look.
	 */
	private static final int[][] LOOKS = { { 701, 703, 1128, 1130, 1132, 1134, 1136 }, { 689, -1, 1129, 1131, 1133, 1135, 1137 } };

	/**
	 * The hair colors.
	 */
	private static final int[] HAIR_COLORS = new int[] {20, 19, 10, 18, 4, 5, 15, 7, 0, 6, 21, 9, 22, 17, 8, 16, 11, 24, 23, 3, 2, 1, 14, 13, 12};

	/**
	 * The torso colors. 
	 */
	private static final int[] TORSO_COLORS = new int[] {24, 23, 2, 22, 12, 11, 6, 19, 4, 0, 9, 13, 25, 8, 15, 26, 21, 7, 20, 14, 10, 28, 27, 3, 5, 18, 17, 1, 16};

	/**
	 * The leg colors.
	 */
	private static final int[] LEG_COLORS = new int[] {26, 24, 23, 3, 22, 13, 12, 7, 19, 5, 1, 10, 14, 25, 9, 0, 21, 8, 20, 15, 11, 28, 27, 4, 6, 18, 17, 2, 16};

	/**
	 * The feet colors.
	 */
	private static final int[] FEET_COLORS = new int[] {0, 1, 2, 3, 4, 5};

	/**
	 * The skin colors.
	 */
	private static final int[] SKIN_COLORS = new int[] {7, 6, 5, 4, 3, 2, 1, 0};

	/**
	 * Method used to open the design.
	 * @param player the player.
	 */
	public static void open(final Player player) {
		player.unlock();
		player.removeAttribute("char-design:accepted");
		player.getPacketDispatch().sendPlayerOnInterface(771, 79); 
		player.getPacketDispatch().sendAnimationInterface(9806, 771, 79);
		player.getAppearance().changeGender(player.getAppearance().getGender());
		Component c = player.getInterfaceManager().openComponent(771);
		if (c != null) {
			c.setCloseEvent(new CloseEvent() {
				@Override
				public boolean close(Player player, Component c) { // Unclosable!
					return player.getAttribute("char-design:accepted", false);
				}
			});
		}
		player.getPacketDispatch().sendInterfaceConfig(771, 22, false);
		player.getPacketDispatch().sendInterfaceConfig(771, 92, false);
		player.getPacketDispatch().sendInterfaceConfig(771, 97, false);
		start(player, player.getAppearance().getGender(), player.getAppearance().getAppearanceCache());
	}

	public static void reopen(final Player player) {
		player.removeAttribute("char-design:accepted");
		player.getPacketDispatch().sendPlayerOnInterface(771, 79);
		player.getPacketDispatch().sendAnimationInterface(9806, 771, 79);
		Component c = player.getInterfaceManager().openComponent(771);
		if (c != null) {
			c.setCloseEvent((player1, c1) -> { // Unclosable!
				return player1.getAttribute("char-design:accepted", false);
			});
		}
		player.getPacketDispatch().sendInterfaceConfig(771, 22, false);
		player.getPacketDispatch().sendInterfaceConfig(771, 92, false);
		player.getPacketDispatch().sendInterfaceConfig(771, 97, false);
		start(player, player.getAppearance().getGender(), player.getAppearance().getAppearanceCache());
	}

	/**
	 * Handles the buttons.
	 */
	public static boolean handleButtons(Player player, int buttonId) {
		switch (buttonId) {
		case 37: // two buttons
		case 40: // one button
			if (player.getSettings().isSingleMouseButton() != (buttonId == 40)) {
				player.getSettings().toggleMouseButton();
			}
			break;
		case 92://hair style left arrow
		case 93://hair style right arrow
			changeLook(player, 0, buttonId == 93);
			break;
		case 97:
		case 98://facial hair style
			changeLook(player, 1, buttonId == 98);
			break;
		case 341:
		case 342://torso style
			changeLook(player, 2, buttonId == 342);
			break;
		case 345:
		case 346://arms style
			changeLook(player, 3, buttonId == 346);
			break;
		case 349:
		case 350://wrists style
			changeLook(player, 4, buttonId == 350);
			break;
		case 353:
		case 354://legs style
			changeLook(player, 5, buttonId == 354);	
			break;
		case 357:
		case 358://feet style
			changeLook(player, 6, buttonId == 358);
			break;
		case 49:
		case 52://change gender
			changeGender(player, buttonId == 49);
			break;
		case 321://randomize body
			randomize(player, false);
			return true;
		case 169:
			randomize(player, true);//randomize hair
			return true;
		case 362://confirm
			confirm(player, true);
			return true;
		}
		if (buttonId >= 100 && buttonId <= 124) {
			changeColor(player, 0, HAIR_COLORS, 100, buttonId);
		}
		if (buttonId >= 189 && buttonId <= 217) {
			changeColor(player, 2, TORSO_COLORS, 189, buttonId);
		}
		if (buttonId >= 248 && buttonId <= 276) {
			changeColor(player, 5, LEG_COLORS, 248, buttonId);
		}
		if (buttonId >= 307 && buttonId <= 312) {
			changeColor(player, 6, FEET_COLORS, 307, buttonId);
		}
		if (buttonId <= 158 && buttonId >= 151) {
			changeColor(player, 4, SKIN_COLORS, 158, buttonId);
		}
		return false;
	}

	/**
	 * Changes the gender of a player: its default looks, until others are chosen.
	 * @param player The player.
	 * @param male If we're changing to male.
	 */
	private static void changeGender(Player player, boolean male) {
		Gender gender = male ? Gender.MALE : Gender.FEMALE;
		start(player, gender, gender.generateCache());
	}

	/**
	 * Starts the choices from the given parts, here and in the client.
	 */
	private static void start(Player player, Gender gender, BodyPart[] parts) {
		player.setAttribute("male", gender == Gender.MALE);
		for (int i = 0; i < parts.length; i++) {
			int[] looks = looks(player, i);
			int at = 0;
			while (at < looks.length && looks[at] != parts[i].getLook()) at++;
			choose(player, i, at == looks.length ? 0 : at);
			player.setAttribute("color-val:" + i, parts[i].getColor());
		}
		show(player);
	}

	/**
	 * Sends the client the choices. It steps through its lists by itself from the places it was last sent, and says only which
	 * arrow was clicked, so both must start from one place; it takes them up when varp 1262 changes.
	 */
	private static void show(Player player) {
		if (player.isArtificial()) return;
		boolean male = player.getAttribute("male", true);
		for (int i = 0; i < LOOKS[0].length; i++) {
			setVarbit(player, 4208 + i, player.getAttribute("look:" + i, 0) + (i < 2 ? 1 : 0));
		}
		int[] coloured = { 0, 2, 5, 6, 4 }; // hair, torso, legs, feet, skin
		for (int i = 0; i < coloured.length; i++) {
			setVarbit(player, 4215 + i, player.getAttribute("color-val:" + coloured[i], 0));
		}
		int time = getVarbit(player, 5010) % 7 + 1; // never the same twice running, so the varp changes
		setVarp(player, 1262, (male ? 1 : 1 << 3) | time << 6 | time << 9);
	}

	/** The looks of a body part, in the client's order. */
	private static int[] looks(Player player, int index) {
		int list = LOOKS[player.getAttribute("male", player.getAppearance().isMale()) ? 0 : 1][index];
		if (list == -1) return new int[] { 1000 }; // no beard
		DataMap looks = DataMap.get(list);
		int from = index < 2 ? 1 : 0;
		int[] ids = new int[looks.dataStore.size() + 1 - from];
		for (int i = 0; i < ids.length; i++) {
			ids[i] = i + from == 0 ? looks.defaultInt : looks.getInt(i + from);
		}
		return ids;
	}

	/** Chooses the look at a place of a body part's list. */
	private static void choose(Player player, int index, int at) {
		player.setAttribute("look:" + index, at);
		player.setAttribute("look-val:" + index, looks(player, index)[at]);
	}

	/**
	 * Changes the look of a player.
	 * @param player The player.
	 * @param index The index.
	 * @param increment If we're incrementing.
	 */
	private static void changeLook(Player player, int index, boolean increment) {
		int count = looks(player, index).length;
		int at = player.getAttribute("look:" + index, 0) + (increment ? 1 : -1);
		// the client's own wrap: back from the first wrists it goes to the last but one
		choose(player, index, at < 0 ? count - (index == 4 ? 2 : 1) : at % count);
	}

	/**
	 * Changes the color of a player.
	 * @param player The player.
	 * @param index The body index.
	 * @param array The color array.
	 */
	private static void changeColor(Player player, int index, int[] array, int startId, int buttonId) {
		player.setAttribute("color-val:" + index, array[Math.abs(buttonId - startId)]);
	}

	/**
	 * Randomizes the player's look.
	 * @param player the player.
	 */
	public static void randomize(Player player, boolean head) {
		// the body's button leaves the head as it is; a bot's whole look is chosen by it
		for (int i = head || player.isArtificial() ? 0 : 2; i < (head ? 2 : LOOKS[0].length); i++) {
			choose(player, i, RandomFunction.random(looks(player, i).length));
		}
		if (head) {
			randomColor(player, 0, HAIR_COLORS);
			randomColor(player, 4, SKIN_COLORS);
		} else {
			randomColor(player, 2, TORSO_COLORS);
			randomColor(player, 5, LEG_COLORS);
			randomColor(player, 6, FEET_COLORS);
		}
		confirm(player, false);
		show(player);
	}

	private static void randomColor(Player player, int index, int[] array) {
		player.setAttribute("color-val:" + index, array[RandomFunction.random(array.length)]);
	}

	/**
	 * Confirms the character screen.
	 * @param player The player.
	 * @param close If we should close the interface.
	 */
	private static void confirm(Player player, boolean close) {
		if (close) {
			player.setAttribute("char-design:accepted", true);
			player.getInterfaceManager().close();
		}
		player.getAppearance().setGender(player.getAttribute("male", player.getAppearance().isMale()) ? Gender.MALE : Gender.FEMALE);
		for (int i = 0; i < player.getAppearance().getAppearanceCache().length; i++) {
			player.getAppearance().getAppearanceCache()[i].changeLook(player.getAttribute("look-val:" + i, player.getAppearance().getAppearanceCache()[i].getLook()));
			player.getAppearance().getAppearanceCache()[i].changeColor(player.getAttribute("color-val:" + i, player.getAppearance().getAppearanceCache()[i].getColor()));
		}
		player.getAppearance().sync();

	}

	//Male head ids : Script - 701 [0: 1 1: 2 2: 3 3: 4 4: 5 5: 6 6: 7 7: 8 8: 9 91: 10 92: 11 93: 12 94: 13 95: 14 96: 15 97: 16 261: 17 262: 18 263: 19 264: 20 265: 21 266: 22 267: 23 268: 24 ]
	//Female head ids: Script - 689 [45: 1 46: 2 47: 3 48: 4 49: 5 50: 6 51: 7 52: 8 53: 9 54: 10 135: 11 136: 12 137: 13 138: 14 139: 15 140: 16 141: 17 142: 318 143: 19 144: 20 145: 21 146: 22 269: 23 270: 24 271: 25 272: 26 273: 27 274: 28 275: 29 276: 30 277: 31 278: 32 279: 33 280: 34 ]
	//Male jaw ids: Script - 703 [10: 1 11: 2 12: 3 13: 4 14: 5 15: 6 16: 7 17: 8 98: 9 99: 10 100: 11 101: 12 102: 13 103: 14 104: 15 305: 16 306: 17 307: 18 308: 19 ]
	//Male torso ids: Script - 1128 [19: 1 20: 2 21: 3 22: 4 23: 5 24: 6 25: 7 111: 8 112: 9 113: 10 114: 11 115: 12 116: 13 ]
	//Female torso ids: Script - 1129 [57: 1 58: 2 59: 3 60: 4 153: 5 154: 6 155: 7 156: 8 157: 9 158: 10 ]
	//Male arm ids: Script - 1130 [27: 1 28: 2 29: 3 30: 4 31: 5 105: 6 106: 7 107: 8 108: 9 109: 10 110: 11 ]
	//Female arm ids: Script - 1131 [62: 1 63: 2 64: 3 65: 4 147: 5 148: 6 149: 7 150: 8 151: 9 152: 10 ]
	//Male hand ids: Script - 1132 [34: 1 84: 2 117: 3 118: 4 119: 5 120: 6 121: 7 122: 8 123: 9 124: 10 125: 11 126: 12 ]
	//Female hand ids: Script - 1133 [68: 1 127: 2 159: 3 160: 4 161: 5 162: 6 163: 7 164: 8 165: 9 166: 10 167: 11 168: 12 ]
	//Male leg ids: Script - 1134 [37: 1 38: 2 39: 3 40: 4 85: 5 86: 6 87: 7 88: 8 89: 9 90: 10 ]
	//Female leg ids: Script - 1135 [71: 1 72: 2 73: 3 74: 4 75: 5 76: 6 77: 7 128: 8 129: 9 130: 10 131: 11 132: 12 133: 13 134: 14 ]
	//Male feet ids: Script - 1136 [43: 1 ]
	//Female feet ids: Script - 1137 [80: 1 ]

}

