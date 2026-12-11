package content.area.wilderness;

import content.data.BossKillCounter;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.equipment.SwitchAttack;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.npc.AbstractNPC;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Initializable;
import core.tools.RandomFunction;
import core.game.node.entity.combat.CombatSwingHandler;
import core.game.node.entity.combat.MultiSwingHandler;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.*;

/**
 * Handles the chaos elemental npc.
 * @author Vexia
 *
 * academy: the 2009 elemental. Sources: the 2009 wiki snapshot (archive/wiki-2009-local/pages/Chaos_Elemental~3613)
 * and the OSRS wiki (Chaos Elemental, its Strategies) where 2009 is silent.
 * - 250 hitpoints; its primary attack (Discord: melee, ranged or magic, one in five swings each) hits up to {@link #MAX_HIT}
 *   and "cannot be blocked with any form of protection prayer" (2009; OSRS has the right overhead block it: 2009 wins).
 * - Confusion teleports the player up to 10 tiles away from it (kept as found; 2009: "a short space to several spaces").
 * - Madness takes off up to {@link #MADNESS_ITEMS} worn items into the pack, the weapon first, each only with a free slot
 *   for it (OSRS; 2009: "unequips items that players are wielding").
 * - Attacks every 4 ticks (npc_configs; OSRS, 2009 gives none). Kept as found: each of its five attacks one swing in five.
 */
@Initializable
public class ChaosElementalNPC extends AbstractNPC {

	/**
	 * academy: Discord's max hit, and the most Madness takes off.
	 */
	public static final int MAX_HIT = 28, MADNESS_ITEMS = 4;

	/**
	 * academy: no protection prayer blocks its attacks (2009 wiki).
	 */
	@Override
	public boolean isIgnoreProtection(CombatStyle style) {
		return true;
	}

	/**
	 * The multi swing handler.
	 */
	private final MultiSwingHandler COMBAT_HANDLER = new ChaosCombatHandler();

	/**
	 * Constructs a new {@Code ChaosElementalNPC} {@Code Object}
	 * @param id the id.
	 * @param location the location.
	 */
	public ChaosElementalNPC(int id, Location location) {
		super(id, location);
	}

	/**
	 * academy: a Wilderness boss's aggression never wears off (no tolerance), in a copy of its ground too, which has no
	 * Wilderness zone.
	 */
	@Override
	public void init() {
		super.init();
		if (getAggressiveHandler() != null) {
			getAggressiveHandler().setAllowTolerance(false);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if(!isActive()){
			getProperties().getCombatPulse().stop();
		}
	}

	/**
	 * Constructs a new {@Code ChaosElementalNPC} {@Code Object}
	 */
	public ChaosElementalNPC() {
		this(-1, null);
	}

	@Override
	public CombatSwingHandler getSwingHandler(boolean swing) {
		return COMBAT_HANDLER;
	}

	@Override
	public void sendImpact(BattleState state) {
		if (state.getEstimatedHit() > 28) {
			state.setEstimatedHit(RandomFunction.random(20, 29)); // academy: 28, its max, can land. possibly absolutely mental "haha random" damage adjustment. not sure. - crash
		}
		super.sendImpact(state);
	}

	@Override
	public AbstractNPC construct(int id, Location location, Object... objects) {
		return new ChaosElementalNPC(id, location);
	}

	@Override
	public int[] getIds() {
		return new int[] { 3200 };
	}

	@Override
	public void finalizeDeath(Entity killer) {
		super.finalizeDeath(killer);
		BossKillCounter.addToBossKillCount((Player) killer, this.getId());
	}

	/**
	 * Handles the chaos combat handler.
	 * @author Vexia
	 */
	public static class ChaosCombatHandler extends MultiSwingHandler {

		/**
		 * The projectile animation.
		 */
		private static final Animation PROJECTILE_ANIM = new Animation(3148);

		/**
		 * The primary projectile.
		 */
		private static final Projectile PRIMARY_PROJECTILE = Projectile.create((Entity) null, null, 557, 60, 55, 41, 46, 20, 255);

		/**
		 * The switch attacks.
		 */
		private static final SwitchAttack[] ATTACKS = new SwitchAttack[] { new SwitchAttack(CombatStyle.MELEE.getSwingHandler(), PROJECTILE_ANIM, new Graphics(556), null, PRIMARY_PROJECTILE).setMaximumHit(MAX_HIT), // primary
				new SwitchAttack(CombatStyle.RANGE.getSwingHandler(), PROJECTILE_ANIM, new Graphics(556), null, PRIMARY_PROJECTILE).setMaximumHit(MAX_HIT),// primary
				new SwitchAttack(CombatStyle.MAGIC.getSwingHandler(), PROJECTILE_ANIM, new Graphics(556), null, PRIMARY_PROJECTILE).setMaximumHit(MAX_HIT),// primary
				new SwitchAttack(CombatStyle.MAGIC.getSwingHandler(), PROJECTILE_ANIM, new Graphics(553), null, Projectile.create((Entity) null, null, 554, 60, 55, 41, 46, 20, 255)) {
					@Override
					public boolean canSelect(Entity entity, Entity victim, BattleState state) {
						return true;
					}
				},// tele
				new SwitchAttack(CombatStyle.MAGIC.getSwingHandler(), PROJECTILE_ANIM, new Graphics(550), null, Projectile.create((Entity) null, null, 551, 60, 55, 41, 46, 20, 255)) {
					@Override
					public boolean canSelect(Entity entity, Entity victim, BattleState state) {
						return true;
					}
				} };

		/**
		 * Constructs a new {@Code ChaosCombatHandler} {@Code
		 * Object}
		 */
		public ChaosCombatHandler() {
			super(ATTACKS);
		}

		/**
		 * Whether the last swing was one of the magic specials, the teleport or the disarm (academy: platform.rl.Boss reads it
		 * as the swing goes out).
		 * @return {@code True} if so.
		 */
		public boolean isSpecial() {
			int id = getCurrent().getProjectile().getProjectileId();
			return id == 551 || id == 554;
		}

		@Override
		public void impact(Entity entity, Entity victim, BattleState state) {
			super.impact(entity, victim, state);
			SwitchAttack attack = super.getCurrent();
			if (victim instanceof Player) {
				Player player = victim.asPlayer();
				if (player == null) {
					return;
				}
				if (attack.getProjectile().getProjectileId() == 557) {
					playGlobalAudio(player.getLocation(), Sounds.CHAOS_ELEMENTAL_HIT_351); // C. Elemental Discord Impact SFX
				}
				else if (attack.getProjectile().getProjectileId() == 554) {
					playAudio(player, Sounds.CHAOS_ELEMENTAL_CONFUSION_IMPACT_346); // C. Elemental Confusion Impact SFX
					Location loc = getPathableRandomLocalCoordinate(player, 10, entity.getLocation(), 3);
					player.teleport(loc);
				} else if (attack.getProjectile().getProjectileId() == 551) {
					playGlobalAudio(player.getLocation(), Sounds.CHAOS_ELEMENTAL_MADNESS_IMPACT_353); // C. Elemental Madness Impact SFX
					madness(player, 1 + RandomFunction.random(MADNESS_ITEMS));
				}
			}
		}

		/**
		 * academy: Madness: takes off up to [count] worn items into the pack, the weapon first, then others at random, each only
		 * with room for it in the pack (OSRS wiki: "up to four", "The weapon is always prioritised", none without room; the
		 * count of 1 to 4 is a guess). Returns how many it took.
		 */
		public static int madness(Player player, int count) {
			java.util.List<Item> worn = new java.util.ArrayList<>();
			for (Item i : player.getEquipment().toArray()) {
				if (i != null) worn.add(i);
			}
			java.util.Collections.shuffle(worn, RandomFunction.RANDOM);
			Item weapon = player.getEquipment().get(core.game.container.impl.EquipmentContainer.SLOT_WEAPON);
			if (weapon != null) {
				worn.remove(weapon);
				worn.add(0, weapon);
			}
			int taken = 0;
			for (Item e : worn) {
				if (taken >= count) break;
				if (!player.getInventory().hasSpaceFor(e)) continue;
				if (player.getEquipment().remove(e)) {
					player.getInventory().add(e);
					taken++;
				}
			}
			if (taken > 0) player.lock(1);
			return taken;
		}

		/**
		 * Gets the random loc.
		 * @param entity the entity.
		 * @return the loc.
		 */
		public Location getRandomLoc(Entity entity) {
			Location l = entity.getLocation();
			boolean negative = RandomFunction.random(2) == 1;
			return l.getLocation().transform((negative ? RandomFunction.random(-10, 10) : RandomFunction.random(0, 10)), (negative ? RandomFunction.random(-10, 10) : RandomFunction.random(0, 10)), 0);
		}
	}

}
