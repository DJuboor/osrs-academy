package content.skill.hunter;

import core.game.container.impl.EquipmentContainer;
import core.game.node.entity.skill.SkillPulse;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.combat.DeathTask;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.GameWorld;
import core.game.world.update.flag.context.Animation;
import core.tools.RandomFunction;
import core.tools.StringUtils;
import org.rs09.consts.Sounds;

import java.util.Random;

import static core.api.ContentAPIKt.playAudio;
import static core.api.ContentAPIKt.playAudioNearby;

/**
 * Handles the butterfly net catch pulse.
 * @author Vexia
 */
public final class BNetPulse extends SkillPulse<NPC> {

	/**
	 * The swinging animation.
	 */
	private static final Animation ANIMATION = new Animation(6999);

	/**
	 * The net node.
	 */
	private final BNetNode type;

	/**
	 * If we are successfull.
	 */
	private boolean success;

	/**
	 * If the player catches it with their bare hands (academy).
	 */
	private boolean bareHand;

	/**
	 * The ticks passed.
	 */
	private int ticks;

	/**
	 * Constructs a new {@code BNetPulse} {@code Object}.
	 * @param player the player.
	 * @param node the node.
	 * @param type the type.
	 */
	public BNetPulse(Player player, NPC node, BNetNode type) {
		super(player, node);
		this.type = type;
		this.resetAnimation = false;
	}

	@Override
	public boolean checkRequirements() {
		if (player.getSkills().getLevel(Skills.HUNTER) < type.getLevel()) {
			player.sendMessage("You need a Hunter level of at least " + type.getLevel() + " in order to do that.");
			return false;
		}
		if (type == BNetTypes.PIRATE_IMPLING.getNode() && !core.api.ContentAPIKt.isQuestComplete(player, content.data.Quests.ROCKING_OUT)) { // academy: pirate implings are Rocking Out's
			player.sendMessage("You need to complete Rocking Out to catch pirate implings.");
			return false;
		}
                if (type.hasWeapon(player)) {
                        player.getPacketDispatch().sendMessage("Your hands need to be free.");
                        return false;
                }
                bareHand = type.isBareHand(player); // academy: butterflies, at the levels it takes; needs neither net nor jar
                if (bareHand) {
                        return !node.isInvisible() && !DeathTask.isDead(node);
                }
                if (!type.hasNet(player)) {
                        player.sendMessage("You need to be wielding a butterfly net to catch " + (type instanceof ImplingNode ? "implings" : "butterflies") + ".");
                        return false;
                } else if (!type.hasJar(player)) {
                        player.getPacketDispatch().sendMessage("You need to have a" + (StringUtils.isPlusN(type.getJar().getName()) ? "n" : "") + " " + type.getJar().getName().toLowerCase() + ".");
                        return false;
                }
		if (node.isInvisible() || DeathTask.isDead(node)) {
			return false;
		}
		return true;
	}

	@Override
	public void animate() {
		if (ticks < 1) {
			boolean clay = content.minigame.stealingcreation.StealingCreationRewards.toolInUse(player, content.minigame.stealingcreation.StealingCreationRewards.NET) != -1; // academy: a clay net's own swing
			player.animate(clay ? new Animation(content.minigame.stealingcreation.StealingCreationRewards.NET_ANIMATION) : ANIMATION);
			playAudioNearby(player, Sounds.HUNTING_BUTTERFLYNET_2623);
		}
	}

	@Override
	public boolean reward() {
		if (node.isInvisible() || DeathTask.isDead(node)) {
			return true;
		}
		if (++ticks % 2 != 0) {
			return false;
		}
		if (node.getAttribute("dead", 0) > GameWorld.getTicks()) {
			player.sendMessage("Ooops! It's gone.");
			return true;
		}
		if ((success = isSuccessful())) {
			node.finalizeDeath(player);
			type.reward(player, node, bareHand);
			content.skill.LikeSlayer.caught(player, node.getId(), 0); // academy: the Skilling master's task
			boolean butterfly = !(type instanceof ImplingNode); // academy
			if (butterfly) {
				HunterPace.backIn(node, HunterPace.BUTTERFLY_BACK);
			}
			node.setAttribute("dead", GameWorld.getTicks() + (HunterPace.getOn() && butterfly ? HunterPace.BUTTERFLY_BACK : 10));
		} else {
			node.moveStep();
		}
		return true;
	}

	@Override
	public void message(int type) {
		if (type == 0) {
			node.setAttribute("looting", GameWorld.getTicks() + (ANIMATION.getDuration() + 1));
			player.lock(ANIMATION.getDuration());
		}
		this.type.message(player, type, success, bareHand);
	}

	/**
	 * Checks if the player has succesfully caught the impling.
	 * @return {@code True} if succesful, {@code false} if not.
	 */
	private boolean isSuccessful() {
		Item net = player.getEquipment().get(EquipmentContainer.SLOT_WEAPON);
		boolean magic = bareHand || net != null && net.getId() == 11259;
		return type.getRate().roll(player, magic ? CatchRate.MAGIC_NET : 0); // academy: Jagex's rates
	}

}
