package content.skill.cooking;

import core.game.node.entity.skill.Skills;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.system.task.Pulse;
import core.tools.RandomFunction;

/**
 * Represents a pulse used to ferment wine.
 * @author 'Vexia
 * @date 22/12/2013
 */
public final class WineFermentingPulse extends Pulse {

	/**
	 * Represents the player instance.
	 */
	private final Player player;

	/**
	 * Represents a counter used to time when to ferment.
	 */
	private int count;

	/**
	 * Constructs a new {@code WineFermentingPulse} {@Code Object}
	 * @param delay the delay.
	 */
	public WineFermentingPulse(int delay, final Player player) {
		super(delay);
		this.player = player;
	}

	@Override
	public boolean pulse() {
		if (count++ < 16) {
			count++;
			return false;
		}
		int rand = RandomFunction.random(1, 3);
		boolean carried = player.getInventory().contains(1995, 1);
		if (ferment(rand == 1 ? 1991 : 1993) && rand != 1) {
			player.getSkills().addExperience(Skills.COOKING, 200, carried && rand == 2);
		}
		return true;
	}

	/** academy: one unfermented jug, carried or else in the bank, becomes [made]; one the bank has no slot for stays as it is. */
	private boolean ferment(int made) {
		int slot = player.getInventory().getSlot(new Item(1995, 1));
		if (slot != -1) {
			player.getInventory().replace(new Item(made, 1), slot);
			return true;
		}
		if (!player.getBank().remove(new Item(1995, 1))) {
			return false;
		}
		if (player.getBank().deposit(new Item(made, 1), true)) {
			return true;
		}
		player.getBank().add(new Item(1995, 1));
		return false;
	}

	/**
	 * Gets the player.
	 * @return the player.
	 */
	public Player getPlayer() {
		return player;
	}

}
