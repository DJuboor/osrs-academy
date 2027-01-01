package content.minigame.mta;

import content.minigame.mta.TelekineticZone;
import core.game.interaction.SpecialGroundItems;
import core.game.node.Node;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.CombatSwingHandler;
import core.game.node.entity.combat.spell.SpellType;
import core.game.node.entity.combat.spell.SpellBlocks;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.SpellBookManager.SpellBook;
import core.game.node.entity.player.link.audio.Audio;
import core.game.node.entity.combat.spell.MagicSpell;
import core.game.node.entity.combat.spell.Runes;
import core.game.node.item.GroundItem;
import core.game.node.item.GroundItemManager;
import core.game.node.item.Item;
import core.game.system.task.Pulse;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Plugin;
import core.game.global.action.PickupHandler;
import core.game.world.GameWorld;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.*;

/**
 * Represents the telekenitic grab spell.
 * @author 'Vexia
 * @author Emperor
 * @version 1.0
 */
public final class TelekineticGrabSpell extends MagicSpell {

	/**
	 * Represents the animation to use.
	 */
	private static final Animation ANIMATION = new Animation(2310);

	/**
	 * Represents the graphics to use.
	 */
	private static final Graphics START_GRAPHIC = new Graphics(142, 88, 15);

	/**
	 * Represents the end graphics to use.
	 */
	private static final Graphics END_GRAPHIC = new Graphics(144);

	/**
	 * Represents the sound to use.
	 */
	private static final Audio SOUND = new Audio(3007, 10, 1);

	/**
	 * Represents the projectile id to use.
	 */
	private static final int PROJECTILE_ID = 143;

	/**
	 * Represents the start height.
	 */
	private static final int START_HEIGHT = 40;

	/**
	 * Represents the end height.
	 */
	private static final int END_HEIGHT = 0;

	/**
	 * Represents the starting delay.
	 */
	private static final int START_DELAY = 41;

	/**
	 * Represents the angle.
	 */
	private static final int ANGLE = 5;

	/**
	 * Represents the spell id.
	 */
	public static final int SPELL_ID = 19;

	/**
	 * Constructs a new {@code TelekineticGrabSpell} {@code Object}.
	 */
	public TelekineticGrabSpell() {
		super(SpellBook.MODERN, 33, 43, ANIMATION, START_GRAPHIC, SOUND, new Item[] { new Item(Runes.AIR_RUNE.getId()), new Item(Runes.LAW_RUNE.getId(), 1) });
	}

	@Override
	public Plugin<SpellType> newInstance(SpellType arg) throws Throwable {
		SpellBook.MODERN.register(SPELL_ID, this);
		return this;
	}

	@Override
	public boolean cast(final Entity entity, final Node target) {
		if (target instanceof NPC && entity instanceof Player) { // academy: King's Ransom: the hair clip of the guard outside the cell
			final Player grabber = (Player) entity;
			if (!content.quest.kingsransom.KingsRansomListeners.telegrabGuard(grabber, (NPC) target) || !meetsRequirements(entity, true, true)) return false;
			entity.lock(2);
			super.visualize(entity, target);
			entity.faceLocation(target.getLocation());
			Projectile.create(target.getLocation(), entity.getLocation(), PROJECTILE_ID, START_HEIGHT, END_HEIGHT, START_DELAY, Projectile.getSpeed(entity, target.getLocation()), ANGLE, 11).send();
			content.quest.kingsransom.KingsRansomListeners.grabbedClip(grabber);
			return true;
		}
		if (!(target instanceof GroundItem)) {
			return false;
		}
		final GroundItem ground = (GroundItem) target;
		if (!canCast(entity, ground)) {
			return false;
		}
		entity.lock(2);
		visualize(entity, target);
		GameWorld.getPulser().submit(getGrabPulse(entity, ground));
		return true;
	}

	@Override
	public void visualize(final Entity entity, final Node target) {
		super.visualize(entity, target);
		entity.faceLocation(target.getLocation());
		getProjectile(entity, (GroundItem) target).send();
	}

	/**
	 * Method used to get the grab pulse.
	 * @param entity the entity.
	 * @return the {@code Pulse}.
	 */
	public Pulse getGrabPulse(final Entity entity, final GroundItem ground) {
		return new Pulse(getDelay(ground.getLocation().getDistance(entity.getLocation())), entity) {
			@Override
			public boolean pulse() {
				Player player = entity instanceof Player ? (Player) entity : null;
				GroundItem g = ground;
				if (!GroundItemManager.lies(g)) { // academy: the item cast at, not another of its kind
					if (player != null) {
						player.getPacketDispatch().sendMessage("Too late!");
					}
					return true;
				}
				if (g == SpecialGroundItems.AHAB_BEER.asGroundItem()) {
					if (player != null) {
						player.getDialogueInterpreter().open(2692, new NPC(2692), true);
					}
					return true;
				}
				if (player == null) {
					return true;
				}
				boolean teleZone = player.getZoneMonitor().isInZone("Telekinetic Theatre") && g.getId() == 6888;
				if (!g.isActive()) {
					player.getPacketDispatch().sendMessage("Too late!");
					return true;
				}
				if (!teleZone && !player.getInventory().add(new Item(g.getId(), g.getAmount(), g.getCharge()))) { // academy: its room went meanwhile
					player.getPacketDispatch().sendMessage("You don't have enough inventory space.");
					return true;
				}
				playAudio(player, Sounds.VULNERABILITY_IMPACT_3008);
				if (teleZone) {
					TelekineticZone zone = TelekineticZone.getZone(player);
					zone.moveStatue();
					player.lock(getDelay());
				}
				player.getPacketDispatch().sendPositionedGraphics(END_GRAPHIC, ground.getLocation());
				if (!teleZone) {
					if (g.belongings) platform.live.EconomyWatch.passed(player, g.getId(), g.getAmount()); else platform.live.EconomyWatch.found(player, new Item(g.getId(), g.getAmount())); // academy: the staff's Economy tab
					platform.live.GoldWatch.picked("drop", g.getDropper(), player, java.util.List.of(new Item(g.getId(), g.getAmount(), g.getCharge()))); // academy: the staff's Gold tab (world.staff_tools)
					GroundItemManager.destroy(g);
				}
				return true;
			}
		};
	}

	/**
	 * Method used to check if the spell can be casted.
	 * @param entity the entity.
	 * @param item the item to grab.
	 * @return {@code True} if so.
	 */
	public boolean canCast(final Entity entity, final GroundItem item) {
		if (entity.getLocks().isInteractionLocked() || entity.getLocks().isComponentLocked()) {
			return false;
		}
		if (entity instanceof Player) {
			final Player player = (Player) entity;
			if (content.quest.olafsquest.OlafsQuestListeners.saltyAir(player, item)) return false; // academy: Olaf's Quest: the cavern's keys can't be grabbed
			// academy: The Giant Dwarf's right boot stands on Dromund's window table, which blocks projectiles; the quest rules on it
			if (item.getId() == 5063 && item.getLocation().equals(content.quest.thegiantdwarf.TheGiantDwarfListeners.Companion.getRIGHT_BOOT_TILE())) {
				return content.quest.thegiantdwarf.TheGiantDwarfListeners.telegrabBoot(player, item) && hasSpaceFor(player, item) && super.meetsRequirements(entity, true, true);
			}
			if (item.getId() == 9652 && content.quest.darknessofhallowvale.HallowvaleListeners.Companion.isBookTile(item.getLocation())) { // academy: Darkness of Hallowvale's book lies past the laboratory's walled-off tubes, reached only by this spell
				return hasSpaceFor(player, item) && PickupHandler.canTake(player, item, 1) && super.meetsRequirements(entity, true, true);
			}
			if (!CombatSwingHandler.isProjectileClipped(player, item, false)) {
				sendMessage(player, "I can't reach that."); //TODO authentic message?
				return false;
			}
			if (content.boss.early.EarlyBosses.bonesXp(item.getId()) > 0) { // academy: a giant's or Brutus's bones lie where they fell
				sendMessage(player, "I don't think those will fit in my backpack...");
				return false;
			}
			if (!hasSpaceFor(player, item)) {
				sendMessage(player, "You don't have enough inventory space.");
				return false;
			}
			if (!PickupHandler.canTake(player, item, 1)) {
				return false;
			}
		}
		if(SpellBlocks.isBlocked(SPELL_ID,(Node) item)){
			if(entity instanceof Player){
				entity.asPlayer().getDialogueInterpreter().sendDialogue("You can't do that.");
			}
			return false;
		}
		return super.meetsRequirements(entity, true, true);
	}

	/**
	 * Gets the projectile.
	 * @param entity the entity.
	 * @param item the item.
	 * @return the projectile.
	 */
	public Projectile getProjectile(Entity entity, GroundItem item) {
		return Projectile.create(entity.getLocation(), item.getLocation(), PROJECTILE_ID, START_HEIGHT, END_HEIGHT, START_DELAY, Projectile.getSpeed(entity, item.getLocation()), ANGLE, 11);
	}

	/**
	 * Gets the delay from the distance.
	 * @param distance the distance.
	 * @return the delay.
	 */
	public int getDelay(double distance) {
		return (int) (2 + (distance * 0.5));
	}

}
