package content.skill.thieving;

import core.game.event.ResourceProducedEvent;
import core.game.node.entity.combat.ImpactHandler;
import core.game.node.entity.skill.SkillPulse;
import core.game.node.entity.skill.Skills;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.node.scenery.Scenery;
import core.game.node.scenery.SceneryBuilder;
import core.game.world.GameWorld;
import core.game.world.map.RegionManager;
import core.game.world.update.flag.context.Animation;
import core.tools.RandomFunction;
import core.tools.StringUtils;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.*;
import content.data.Quests;

/**
 * Represents the pulse used to thieve a stall.
 * @author 'Vexia
 */
public final class StallThiefPulse extends SkillPulse<Scenery> {

	/**
	 * Represents the stealing animation.
	 */
	private static final Animation ANIMATION = new Animation(832);

	/**
	 * Represents the stall being thieved.
	 */
	private final Stall stall;

	/**
	 * Represents the ticks passed.
	 */
	private int ticks;

	/**
	 * Constructs a new {@code StallThiefPulse} {@code Object}.
	 * @param player the player.
	 * @param node the node.
	 * @param stall the stall.
	 */
	public StallThiefPulse(Player player, Scenery node, final Stall stall) {
		super(player, node);
		this.stall = stall;
	}

	@Override
	public void start() {
		player.setAttribute("thieveDelay", GameWorld.getTicks());
		super.start();
	}

	@Override
	public boolean checkRequirements() {
		if (stall == null) {
			return false;
		}
		if (player.inCombat()) {
			player.getPacketDispatch().sendMessage("You cant steal from the market stall during combat!");
			return false;
		}
		if (player.getSkills().getLevel(Skills.THIEVING) < stall.getLevel()) {
			player.getPacketDispatch().sendMessage("You need to be level " + stall.getLevel() + " to steal from the " + node.getName().toLowerCase() + ".");
			return false;
		}
		if (player.getInventory().freeSlots() == 0) {
			player.getPacketDispatch().sendMessage("You don't have enough inventory space.");
			return false;
		}
		if (player.getLocation().isInRegion(10553) && !isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS) && stall.full_ids.contains(4278)) {
			sendDialogue(player, "The fur trader is staring at you suspiciously. You cannot steal from his stall while he distrusts you.");
			return false;
		}

		if (player.getLocation().isInRegion(10553) && !isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS) && stall.full_ids.contains(4277)) {
			sendDialogue(player, "The fishmonger is staring at you suspiciously. You cannot steal from his stall while he distrusts you.");
			return false;
		}
		return true;
	}

	@Override
	public boolean hasInactiveNode() {
		if (player.getAttribute("thieveDelay", 0) <= GameWorld.getTicks()) {
			return false;
		}
		return super.hasInactiveNode();
	}

	@Override
	public void animate() {
	}

	@Override
	public boolean reward() {
		if (ticks == 0) {
			player.animate(ANIMATION);
			player.getLocks().lockInteractions(2);
		}
		if (++ticks % 3 != 0) {
			return false;
		}
		final boolean success = success();
		if (success) {
			playAudioNearby(player, Sounds.PICK_2581);
			if (stall == Stall.SILK_STALL) {
				player.getSavedData().getGlobalData().setSilkSteal(platform.clock.GameClock.millis() + 1800000); // academy: game clock
			}
			if (node.isActive()) {
				SceneryBuilder.replace(node, node.transform(stall.getEmpty(node.getId())), platform.scaling.Scaling.resourceRespawn(KeldagrimStalls.delay(node.getId(), stall.getDelay()))); // academy: Keldagrim's own stall timings, faster x the preset's respawn, or the next tick with instant_resources
			}
			final Item item = stall.getRandomLoot();
			if (!content.skill.Satchel.stolen(player, content.skill.Kind.STALL, node.getId(), item)) { // academy: a task's haul to the bank with the Skilling master's satchel
				player.getInventory().add(item);
			}
			int extra = content.skill.RichPickings.extra(player, content.skill.Kind.STALL); // academy: a Rich pickings bumper theft's extra
			for (int i = 0; i < extra; i++) { // academy: the bumper theft's extra loot
				Item more = stall.getRandomLoot();
				if (!content.skill.Satchel.stolen(player, content.skill.Kind.STALL, node.getId(), more)) {
					core.api.ContentAPIKt.addItemOrDrop(player, more.getId(), more.getAmount());
				}
			}
			player.getSkills().addExperience(Skills.THIEVING, KeldagrimStalls.experience(player, node.getId(), stall.getExperience()) * (1 + extra), true); // academy: and its XP; Keldagrim's own stall XP
			content.skill.SkillingTasks.gathered(player, content.skill.Kind.STALL, node.getId(), 1); // academy: the Skilling master's task, one theft
			content.system.ContainerLoot.stall(player, node.getName());
			if (item.getId() == 1987) {
				player.getPacketDispatch().sendMessage("You steal grapes from the grape stall.");
				return true;
			}
			if(stall == Stall.CANDLES) {
				return true;
			}
			player.getPacketDispatch().sendMessage("You steal " + (StringUtils.isPlusN(item.getName()) ? "an" : "a") + " " + item.getName().toLowerCase() + " from the " + stall.name().toLowerCase().replace('_',' ') + ".");
			player.dispatch(new ResourceProducedEvent(item.getId(), item.getAmount(), node, 0));
		}
		return true;
	}

	@Override
	public void message(int type) {
		if(stall == Stall.CANDLES) {
			return;
		}
		if (type == 0) {
			player.getPacketDispatch().sendMessage("You attempt to steal some " + stall.msgItem + " from the " + stall.name().toLowerCase().replace('_', ' '));
		}
	}

	/**
	 * Checks if the thief is successful.
	 * @return {@code True} if so.
	 */
	private boolean success() {
		int mod = 0;
		if (RandomFunction.random(15 + mod) < 4) {
			if(stall == Stall.CANDLES) {
				stun(player, 15, false);
				impact(player, 1, ImpactHandler.HitsplatType.NORMAL);
				player.sendMessage("A higher power smites you");
				return false;
			}
			for (NPC npc : RegionManager.getLocalNPCs(player.getLocation(), 8)) {
				if (!npc.getProperties().getCombatPulse().isAttacking() && (npc.getId() == 32 || npc.getId() == 2236 || KeldagrimStalls.watches(npc.getId()))) { // academy: Keldagrim's Black Guards watch the market
					npc.sendChat("Hey! Get your hands off there!");
					npc.getProperties().getCombatPulse().attack(player);
					return false;
				}
			}
		}
		return true;
	}

}
