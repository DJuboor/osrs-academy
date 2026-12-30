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
	 * A grab with bare hands (academy): OSRS's hunting_impling_catch (7171), its butterflies' and implings' (server/tools/cache's OsrsAnim).
	 */
	public static final Animation GRAB = new Animation(11164);

	/**
	 * An impling just caught, and how long it stays so (academy): OSRS's ii_impling_caught, two ticks.
	 */
	public static final Animation IMPLING_CAUGHT = new Animation(6615);
	private static final int CAUGHT_TICKS = 2;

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
	 * If the impling caught was looted at once, without a jar (academy).
	 */
	private boolean looted;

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
		ImplingNode impling = type instanceof ImplingNode ? (ImplingNode) type : null; // academy: OSRS's words and rules for implings
		if (impling != null && node.getAttribute("dead", 0) > GameWorld.getTicks()) {
			player.sendMessage("Ooops! It's gone.");
			return false;
		}
		if (player.getSkills().getLevel(Skills.HUNTER) < type.getLevel()) {
			player.sendMessage(impling != null ? impling.levelMessage(player) : "You need a Hunter level of at least " + type.getLevel() + " in order to do that.");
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
		bareHand = type.isBareHand(player); // academy: at the levels it takes; needs no net, and a jar only for an impling in Puro-Puro
		if (bareHand) {
			String refusal = impling == null ? null : impling.bareHandRefusal(player);
			if (refusal != null) {
				player.sendMessage(refusal);
				return false;
			}
			return !node.isInvisible() && !DeathTask.isDead(node);
		}
		if (!type.hasNet(player)) {
			player.sendMessage(impling != null ? impling.levelMessage(player) : "You need to be wielding a butterfly net to catch butterflies.");
			return false;
		} else if (!type.hasJar(player)) {
			player.getPacketDispatch().sendMessage(impling != null ? ImplingNode.NO_JAR : "You need to have a" + (StringUtils.isPlusN(type.getJar().getName()) ? "n" : "") + " " + type.getJar().getName().toLowerCase() + ".");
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
			player.animate(bareHand ? GRAB : clay ? new Animation(content.minigame.stealingcreation.StealingCreationRewards.NET_ANIMATION) : ANIMATION);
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
			boolean butterfly = !(type instanceof ImplingNode); // academy
			int id = node.getId();
			if (butterfly) {
				node.finalizeDeath(player);
			} else {
				caught(player, node);
			}
			looted = !butterfly && ((ImplingNode) type).lootsAtOnce(player, bareHand);
			type.reward(player, node, bareHand);
			content.skill.LikeSlayer.caught(player, id, 0); // academy: the Skilling master's task
			if (butterfly) {
				HunterPace.backIn(node, HunterPace.BUTTERFLY_BACK);
			}
			node.setAttribute("dead", GameWorld.getTicks() + (HunterPace.getOn() && butterfly ? HunterPace.BUTTERFLY_BACK : 10));
		} else {
			node.moveStep();
		}
		return true;
	}

	/**
	 * An impling caught (academy): it stops where it is, plays its caught animation and is gone two ticks later, as in OSRS.
	 */
	private static void caught(Player player, NPC impling) {
		impling.getWalkingQueue().reset();
		impling.lock(CAUGHT_TICKS + 1);
		impling.animate(IMPLING_CAUGHT);
		GameWorld.getPulser().submit(new core.game.system.task.Pulse(CAUGHT_TICKS) {
			@Override
			public boolean pulse() {
				if (impling.isActive() && !impling.isInvisible() && !DeathTask.isDead(impling)) {
					impling.finalizeDeath(player);
				}
				return true;
			}
		});
	}

	@Override
	public void message(int type) {
		if (type == 0) {
			node.setAttribute("looting", GameWorld.getTicks() + (ANIMATION.getDuration() + 1));
			player.lock(ANIMATION.getDuration());
		}
		if (type == 1 && success && looted) {
			player.sendMessage("You manage to catch the impling and acquire some loot.");
			return;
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
