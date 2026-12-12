package content.minigame.duel;

import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.plugin.Plugin;
import static core.api.ContentAPIKt.*;

/**
 * Handles the challenge option for dueling.
 * @author Vexia
 *
 */
public class ChallengeOptionPlugin extends OptionHandler {

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		DuelArenaActivity.CHALLENGE_OPTION.setHandler(this);
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		Player other = (Player) node;
		if (content.minigame.questing.QuestingRules.closed(player, "The Duel Arena")) return true; // academy
		if (platform.rl.Env.challenged(other, player)) return true; // academy: the RL arena's champion takes a challenge at once
		if (other.getInterfaceManager().isOpened() || other.getExtension(DuelSession.class) != null) {
			player.getPacketDispatch().sendMessage("Other player is busy at the moment.");
			return true;
		}
		if (other.getRequestManager().getTarget() == player && other.getAttribute("duel:partner") == player) {
			player.getRequestManager().request(other, RatedDuel.rated(other) ? RatedDuel.INSTANCE.getREQUEST() : other.getAttribute("duel:staked", false) ? DuelArenaActivity.STAKE_REQUEST : DuelArenaActivity.FRIEND_REQUEST);
			return true;
		}
		player.getInterfaceManager().open(DuelArenaActivity.DUEL_TYPE_SELECT);
		player.setAttribute("duel:staked", false);
		player.setAttribute("duel:partner", other);
                setVarp(player, 283, 1 << 26);
		RatedDuel.dialog(player); // academy: the Rated Duel row and the player's rating
		return true;
	}

}
