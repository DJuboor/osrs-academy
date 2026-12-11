package core.game.node.entity.player.link;

import core.game.component.Component;
import core.game.node.entity.player.Player;

import static core.api.ContentAPIKt.*;


/**
 * The Doomsayer's warning screens: each warning's state is a 3-bit varbit of varps 1045-1047 (clientscript 166 names
 * them), saved with the player. It counts the times the warning was seen up to {@link #CAN_TOGGLE}, from which the
 * player may turn it off ({@link #OFF}) and on again, on the warning itself or at the Doomsayer (interface 583, whose
 * indicators and labels read the same varbits). The 2009 wiki's Doomsayer: "These warning signs may be toggled on/off
 * after the player has seen them roughly 6-8 times."
 * @author Vexia
 */
public final class WarningMessages {

	/** The Wilderness ditch's warning (interface 382, whose "Don't ask me this again" reads index 7). */
	public static final int WILDERNESS_DITCH = 7;

	/** Seen this often, a warning can be turned off. */
	public static final int CAN_TOGGLE = 6;

	/** The warning is off. */
	public static final int OFF = 7;

	/** Each warning's varbit by its index (1-32), from clientscript 166. 5294 and 5295 are one bit: 1 is off. */
	private static final int[] VARBITS = {-1,
		3851, 3852, 3853, 3854, 3855, 3856, 3857, 3858, 3859, 3860,
		3861, 3862, 3863, 3864, 3865, 3866, 3867, 3868, 3869, 3870,
		4199, 5294, 3871, 3872, 3946, 4132, 4307, 4308, 4309, 5366,
		5295, 5396};

	/** The index each of the Doomsayer's toggle buttons (583:50-81) stands for: its indicator's (583:18-49, clientscript 165). */
	private static final int[] BUTTON_INDEX = {1, 13, 4, 3, 6, 5, 2, 11, 14, 15, 16, 20, 9, 17, 10, 12, 8, 7, 19, 18, 23, 24, 25, 26, 21, 27, 28, 29, 30, 22, 31, 32};

	/** The first of the Doomsayer's toggle buttons. */
	private static final int FIRST_BUTTON = 50;

	/**
	 * Method used to open the warning messages.
	 * @param player the player.
	 */
	public void open(final Player player) {
		player.getInterfaceManager().open(new Component(583));
		send(player);
	}

	/** The client's copy of the warnings' varps, for an interface that reads them. */
	public static void send(Player player) {
		for (int varp = 1045; varp <= 1047; varp++) player.getPacketDispatch().sendVarp(varp, getVarp(player, varp));
	}

	/** The warning a Doomsayer button (583) toggles, or -1. */
	public static int indexForButton(int button) {
		int i = button - FIRST_BUTTON;
		return i < 0 || i >= BUTTON_INDEX.length ? -1 : BUTTON_INDEX[i];
	}

	private static boolean oneBit(int index) {
		return index == 22 || index == 31;
	}

	/** 0-5 the times seen, {@link #CAN_TOGGLE} toggleable and on, {@link #OFF} off. */
	public static int state(Player player, int index) {
		int value = getVarbit(player, VARBITS[index]);
		return oneBit(index) ? (value == 1 ? OFF : 0) : value;
	}

	/** True when the player has turned this warning off. */
	public static boolean isOff(Player player, int index) {
		return state(player, index) == OFF;
	}

	/** The warning was shown once more: count it, up to the point it can be turned off. */
	public static void seen(Player player, int index) {
		int state = state(player, index);
		if (oneBit(index) || state >= CAN_TOGGLE) return;
		setVarbit(player, VARBITS[index], state + 1, true);
	}

	/** Turns the warning off, or on again, once it has been seen often enough. */
	public static void toggle(Player player, int index) {
		int state = state(player, index);
		if (state < CAN_TOGGLE) {
			sendMessage(player, "You cannot toggle the warning screen on or off. You need to go to the area it");
			sendMessage(player, "is linked to enough times to have the option to do so.");
			return;
		}
		boolean on = state == OFF;
		setVarbit(player, VARBITS[index], on ? CAN_TOGGLE : OFF, true);
		sendMessage(player, "You have toggled this warning screen " + (on ? "on" : "off") + ". You will " + (on ? "see this interface again." : "no longer see this warning screen."));
	}
}
