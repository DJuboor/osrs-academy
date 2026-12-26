package content.area.varrock;

import core.game.dialogue.DialoguePlugin;
import core.game.node.entity.player.Player;

/**
 * Handles the surok magis dialogue.
 * @author Vexia
 */
public class SurokMagisDialogue extends DialoguePlugin {

	/**
	 * Constructs a new {@Code SurokMagisDialogue} {@Code Object}
	 * @param player the player.
	 */
	public SurokMagisDialogue(Player player) {
		super(player);
	}

	/**
	 * Constructs a new {@Code SurokMagisDialogue} {@Code Object}
	 */
	public SurokMagisDialogue() {
		/**
		 * empty.
		 */
	}

	@Override
	public DialoguePlugin newInstance(Player player) {
		return new SurokMagisDialogue(player);
	}

	@Override
	public boolean open(Object... args) {
		player(player.getUsername() + "! The meddling adventurer.");
		return true;
	}

	@Override
	public boolean handle(int interfaceId, int buttonId) {
		switch (stage) {
		case 0:
			player("Surok! What are you doing here?", "How did you-");
			stage++;
			break;
		case 1:
			npc("Escape from Varrock Palace Library? That cruel", "imprisonment you left me in?");
			stage++;
			break;
		case 2:
			player("Well...er..yes.");
			stage++;
			break;
		case 3:
			npc("Bah! A mere trifle for a powerful mage such as myself.", "There were plenty of other foolish people to help with", "my plans, you would do well to stay out of my way.");
			stage++;
			break;
		case 4:
			player("Stop, Surok! As a member of the Varrock Palace Secret", "Guard, I arrest you! Again!");
			stage++;
			break;
		case 5:
			npc("Ha! I tire of this meaningless drivel. Catch me if you can.");
			stage++;
			break;
		case 6:
			end();
			break;
		}
		return true;
	}

	@Override
	public int[] getIds() {
		return new int[] { 7002, 7136 };
	}
}
