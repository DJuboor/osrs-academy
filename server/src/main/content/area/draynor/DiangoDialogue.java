package content.area.draynor;

import core.game.dialogue.DialoguePlugin;
import core.game.dialogue.FacialExpression;
import core.game.node.entity.npc.NPC;
import core.plugin.Initializable;
import core.game.node.entity.player.Player;

/**
 * Represents the dialogue plugin used by diango.
 * @author 'Vexia
 * @version 1.1
 */
@Initializable
public final class DiangoDialogue extends DialoguePlugin {

	/**
	 * Constructs a new {@code DiangoDialogue {@code Object}.
	 */
	public DiangoDialogue() {
		/*
		 * empty.
		 */
	}

	/**
	 * Constructs a new {@code DiangoDialogue} {@code Object}.
	 * @param player the player.
	 */
	public DiangoDialogue(Player player) {
		super(player);
	}

	@Override
	public boolean handle(int interfaceId, int buttonId) {
		switch (stage) {
		case 0:
			options("Spinning plates?", "I'd like to check holiday items please!", "Do you sell any old holiday items?"); // academy: the third branch says where they come from now
			stage++;
			break;
		case 1:
			switch (buttonId) {
			case 1:
				player("Spinning plates?");
				stage = 10;
				break;
			case 2:
				player("I'd like to check holiday items please?");
				stage = 20;
				break;
			case 3:
				player("Do you sell any old holiday items?"); // academy
				stage = 30;
				break;
			}
			break;
		case 10:
			interpreter.sendDialogues(npc, FacialExpression.LAUGH, "That's right. There's a funny story behind them, their", "shipment was held up by thieves");
			stage = 11;
			break;
		case 11:
			interpreter.sendDialogues(npc, FacialExpression.LAUGH, "The crate was marked 'Dragon Plates'.", "Apparently they thought it was some kind of armour,", "when really it's just a plate!");
			stage = 12;
			break;
		case 12:
			end();
			npc.openShop(player);
			break;
		case 20:
			npc("Sure thing, let me just see what you're missing.");
			stage++;
			break;
		case 21:
			end(); // academy: end first, the reclaim may answer with a line of its own
			openItemReturn(player);
			break;
		case 30: // academy: no coin sale: holiday items are earned in Questing; he keeps them and hands them back
			npc(content.item.DiangoReclaimInterface.noCoins());
			stage++;
			break;
		case 31:
			end();
			break;
		}
		return true;
	}

	/**
	 * Opens the item return.
	 * @param player the player.
	 */
	private void openItemReturn(Player player) {
		content.event.holiday.HolidayUnlocks.diango(player); // academy: holiday emotes and tracks owed, Give Thanks at Thanksgiving
		try { content.minigame.questing.QuestingShop.INSTANCE.sync(player); } catch (RuntimeException e) { /* academy: no ledger reachable: his own list still opens */ }
		content.item.DiangoReclaimInterface.open(player); // academy: was empty

	}

	@Override
	public DialoguePlugin newInstance(Player player) {
		return new DiangoDialogue(player);
	}

	@Override
	public boolean open(Object... args) {
		npc = (NPC) args[0];
		interpreter.sendDialogues(npc, FacialExpression.HAPPY, "Howdy there, partner! Want to see my spinning plates?", "Or did ya want a holiday item back?");
		stage = 0;
		return true;
	}

	@Override
	public int[] getIds() {
		return new int[] { 970 };
	}
}
