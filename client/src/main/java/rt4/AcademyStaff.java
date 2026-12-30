package rt4;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Staff's own menu row: "Teleport to" a player named in the chat box, the friends and ignore lists or the clan's members,
 * under the row's first option, so the left click stays. Every character that wears a staff crown has it; the world
 * decides who goes (platform.live.Staff.teleportTo).
 */
public final class AcademyStaff {
	static final short ACTION = 1506;
	private static final String OP = "Teleport to";
	private static final Pattern NAMED = Pattern.compile("(?:Add friend|Remove friend|Delete friend|Message|Add ignore|Remove ignore) (.+)");

	/** 1 where the staff powers are the administrators' alone (the server's platform.live.AdminOnly). */
	static final int LOCK_VARP = 3594;

	/** Whether the staff's side of the client is kept from this player: they are no administrator, on such a world. */
	static boolean hidden() {
		return VarpDomain.varp[LOCK_VARP] == 1 && LoginManager.staffModLevel < 2;
	}

	/** AcademyMenu.apply, each frame while the menu is shut. */
	static void menu() {
		if (hidden() || !crowned()) {
			return;
		}
		for (int i = MiniMenu.size - 1; i > 0; i--) {
			String name = named(MiniMenu.intArgs2[i] >> 16, String.valueOf(MiniMenu.getOp(i)));
			if (name != null) {
				short first = MiniMenu.actions[MiniMenu.size - 1];
				AcademyMenu.addTop(OP, JagString.of("<col=ffffff>" + name), ACTION);
				AcademyMenu.promote(MiniMenu.size - 2); // the row's first option keeps the left click
				MiniMenu.actions[MiniMenu.size - 1] = first; // and what it does: on the clan's list it opens the menu, never kicks
				return;
			}
		}
	}

	private static boolean crowned() {
		Player self = PlayerList.self;
		return LoginManager.staffModLevel > 0 || self != null && (self.nameKind == AcademyNameIcons.MOD || self.nameKind == AcademyNameIcons.ADMIN);
	}

	/** The player whom the row [op] (its option and its base, as the menu shows them) of a component of [iface] names, null for any other row. */
	static String named(int iface, String op) {
		if (iface != 137 && iface != 752 && iface != 550 && iface != 551 && iface != 589) { // chat box and its frame, friends, ignores, clan
			return null;
		}
		Matcher m = NAMED.matcher(op.replaceAll("<[^>]*>", "").trim());
		return m.matches() ? m.group(1).trim() : null;
	}

	static boolean doAction(int i) {
		if (MiniMenu.actions[i] != ACTION) {
			return false;
		}
		String name = String.valueOf(MiniMenu.opBases[i]).replaceAll("<[^>]*>", "").trim();
		AcademyChat.send.accept("::teleto " + name.replaceAll("[\\s\u00a0]+", "_"));
		return true;
	}
}
