package rt4;

import java.util.ArrayList;
import java.util.List;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.RuneLite;
import net.runelite.client.events.PickpocketLoot;
import net.runelite.client.game.ItemStack;
import net.runelite.client.game.LootManager;

/**
 * academy: a kill's drops that went straight into a container never land, so the loot tracker (LootManager) can't see them.
 * The world sends them as one game message a kill (the server's content.collectors.ContainerLoot), "academy-loot:x,y,plane|id:amount,...":
 * kept out of the chat box and handed to LootManager as drops landing on that tile. A pickpocket's takings come as
 * "academy-pickpocket:name|level|id:amount,..." and go to the Loot Tracker as OSRS's PICKPOCKET loot.
 */
public final class AcademyLoot {
	static final String PREFIX = "academy-loot:", PICKPOCKET = "academy-pickpocket:";
	private static final java.util.regex.Pattern INTERNAL = java.util.regex.Pattern.compile("academy-[a-z]+(-[a-z]+)*:");

	/** Chat.add's: true when [message] is the world's loot message (and so not shown). */
	public static boolean received(int type, JagString message) {
		if (type != 0 || message == null) {
			return false;
		}
		String text = message.toString();
		Object loot = text.startsWith(PICKPOCKET) ? parsePickpocket(text) : parse(text);
		if (loot == null) {
			// any other line of the world's for this client alone ("academy-<kind>:...") is no chat either, read or not
			return INTERNAL.matcher(text).lookingAt();
		}
		if (RuneLite.isRunning()) {
			RuneLite.eventBus().post(loot);
		}
		return true;
	}

	/** The message's tile and items, or null when it isn't one (or is malformed). */
	public static LootManager.ContainerLoot parse(String text) {
		if (!text.startsWith(PREFIX)) {
			return null;
		}
		try {
			String[] parts = text.substring(PREFIX.length()).split("\\|");
			String[] at = parts[0].split(",");
			return new LootManager.ContainerLoot(new WorldPoint(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2])), items(parts[1]));
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** A pickpocket message's NPC and takings, or null when it isn't one (or is malformed). */
	public static PickpocketLoot parsePickpocket(String text) {
		if (!text.startsWith(PICKPOCKET)) {
			return null;
		}
		try {
			String[] parts = text.substring(PICKPOCKET.length()).split("\\|");
			return new PickpocketLoot(parts[0], Integer.parseInt(parts[1]), items(parts[2]));
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static List<ItemStack> items(String list) {
		List<ItemStack> items = new ArrayList<>();
		for (String item : list.split(",")) {
			String[] f = item.split(":");
			items.add(new ItemStack(Integer.parseInt(f[0]), Integer.parseInt(f[1])));
		}
		return items;
	}

	private AcademyLoot() {
	}
}
