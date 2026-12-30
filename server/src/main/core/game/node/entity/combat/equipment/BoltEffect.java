package core.game.node.entity.combat.equipment;

import core.game.node.entity.skill.Skills;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.ImpactHandler.HitsplatType;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.audio.Audio;
import core.game.world.update.flag.context.Graphics;
import core.tools.RandomFunction;

import static core.api.ContentAPIKt.*;

/**
 * Represents a bolt effect, on a gem's enchanted bolts and its enchanted dragon bolts (academy: OSRS's, content.item.DragonBolts),
 * at OSRS's chance ([chance]).
 * Whether it can work on this hit ([allows]) is apart from the roll ([canFire]), as the zaryte crossbow's Evoke makes it
 * certain; and the zaryte crossbow makes the effects a tenth stronger ([power]), as OSRS's, but for jade's and topaz's.
 * @author Vexia
 * @author Aero
 */
public enum BoltEffect {
	OPAL(9236, 16032, 5, 5, Graphics.create(749), new Audio(2918)) {
		@Override
		public void impact(BattleState state) {
			state.setEstimatedHit(state.getEstimatedHit() + ranged(state, 1 / 10.0));
			super.impact(state);
		}

	},
	JADE(9237, 16033, 6, 6, new Graphics(755), new Audio(2916)) {
		@Override
		public void impact(BattleState state) {
			if (state.getVictim() instanceof Player) {
				Player p = state.getVictim().asPlayer();
				p.lock(2);
			}
			super.impact(state);
		}

		@Override
		public boolean allows(BattleState state) {
			boolean success = false;
			if (state.getVictim() instanceof Player) {
				Player p = state.getVictim().asPlayer();
				double level = p.getSkills().getLevel(Skills.AGILITY);
				double req = 80;
				double successChance = Math.ceil((level * 50 - req * 15) / req / 3 * 4);
				int roll = RandomFunction.random(99);
				success = successChance >= roll;
			}
			return super.allows(state) && !success;
		}

	},
	PEARL(9238, 16034, 6, 6, Graphics.create(750), new Audio(2920)) {
		@Override
		public void impact(BattleState state) {
			state.setEstimatedHit(state.getEstimatedHit() + ranged(state, content.item.BaneWeapons.isFiery(state.getVictim()) ? 1 / 15.0 : 1 / 20.0));
			super.impact(state);
		}

		@Override
		public boolean allows(BattleState state) {
			if (state.getVictim() instanceof Player) {
				if (state.getVictim().asPlayer().getEquipment().contains(1383, 1) || state.getVictim().asPlayer().getEquipment().contains(1395, 1)) {
					return false;
				}
			}
			return super.allows(state);
		}
	},
	TOPAZ(9239, 16035, 0, 4, Graphics.create(757), new Audio(2914)) {
		@Override
		public void impact(BattleState state) {
			if (state.getVictim() instanceof Player) {
				Player p = state.getVictim().asPlayer();
				int level = (int) ((int) p.getSkills().getLevel(Skills.MAGIC) * 0.03);
				p.getSkills().updateLevel(Skills.MAGIC, -level, 0);
			}
			super.impact(state);
		}
	},
	SAPPHIRE(9240, 16036, 0, 5, new Graphics(759, 100), new Audio(2912)) {
		@Override
		public void impact(BattleState state) {
			if (state.getVictim() instanceof Player && state.getAttacker() instanceof Player) {
				Player p = state.getVictim().asPlayer();
				Player player = state.getAttacker().asPlayer();
				int give = (int) (p.getSkills().getPrayerPoints() * 0.05 * power(state));
				if (give > 0) {
					p.getSkills().decrementPrayerPoints(give);
					player.getSkills().incrementPrayerPoints(give);
				}
			}
			super.impact(state);
		}
	},
	EMERALD(9241, 16037, 55, 54, new Graphics(752), new Audio(2919)) {
		@Override
		public void impact(BattleState state) {
			applyPoison(state.getVictim(), state.getAttacker(), (int) (40 * power(state)));
			super.impact(state);
		}
	},
	RUBY(9242, 16038, 6, 11, new Graphics(754), new Audio(2911, 1)) {   // in this case, volume is the number of times to play the sound...
		@Override
		public void impact(BattleState state) {  // hit target for 20% of their HP, hit self for 10% of HP
			int victimPoints = (int) (state.getVictim().getSkills().getLifepoints() * 0.20 * power(state));
			int playerPoints = (int) (state.getAttacker().getSkills().getLifepoints() * 0.10);
			int cap = (int) Math.round(100 * power(state));
			if (victimPoints > cap) { // every target, as OSRS's wiki has it, not only the Corporeal Beast
				victimPoints = cap;
			}
			state.setEstimatedHit(victimPoints);
			state.getAttacker().getImpactHandler().manualHit(state.getVictim(), playerPoints, HitsplatType.NORMAL);
			super.impact(state);
		}

		@Override
		public boolean allows(BattleState state) {
			int playerPoints = (int) (state.getAttacker().getSkills().getLifepoints() * 0.10);
			if (playerPoints < 1) {
				return false;
			}
			return super.allows(state) && state.getAttacker().getSkills().getLifepoints() - playerPoints >= 1;
		}
	},
	DIAMOND(9243, 16039, 10, 5, new Graphics(758), new Audio(2913)) { /* handled in RangeSwingHandler.kt::swing(entity: Entity?, victim: Entity?, state: BattleState?) */ },
	DRAGON(9244, 16040, 6, 6, new Graphics(756), new Audio(2915)) {
		@Override
		public void impact(BattleState state) {
			state.setEstimatedHit(state.getEstimatedHit() + ranged(state, 1 / 5.0));
			super.impact(state);
		}

		@Override
		public boolean allows(BattleState state) {
			if (state.getVictim() instanceof NPC) {
				NPC n = (NPC) state.getVictim();
				if (n.getName().toLowerCase().contains("fire") || n.getName().toLowerCase().contains("dragon")) {
					return false;
				}
			}
			if (state.getVictim() instanceof Player) {
				if (state.getVictim().asPlayer().getEquipment().contains(1540, 1) || state.getVictim().asPlayer().getEquipment().contains(11283, 1) || state.getVictim().hasFireResistance()) {
					return false;
				}
			}
			return super.allows(state);
		}
	},
	ONYX(9245, 16041, 11, 10, new Graphics(753), new Audio(2917)) {
		@Override
		public void impact(BattleState state) {
			int newDamage = (int) (state.getEstimatedHit() * 0.20 * power(state));
			state.setEstimatedHit(state.getEstimatedHit() + newDamage);
			state.getAttacker().getSkills().heal((int) (state.getEstimatedHit() * 0.25));
			super.impact(state);
		}

		@Override
		public boolean allows(BattleState state) {
			if (state.getVictim() instanceof NPC) {
				NPC n = (NPC) state.getVictim();
				if (n.getTask() != null && n.getTask().undead) {
					return false;
				}
			}
			return super.allows(state);
		}
	};

	/**
	 * The item id of the bolt.
	 */
	private final int itemId;

	/**
	 * The item id of the enchanted dragon bolts with the same effect.
	 */
	private final int dragonId;

	/**
	 * OSRS's chances, in percent, that the effect fires against a monster and against a player.
	 */
	private final double pvm, pvp;

	/**
	 * The graphics to send.
	 */
	private final Graphics graphics;

	/**
	 * The sound to send.
	 */
	private final Audio sound;

	/**
	 * Constructs a new {@Code BoltEffect} {@Code Object}
	 * @param itemId the item id.
	 * @param graphics the graphics.
	 * @param sound the sound.
	 */
	BoltEffect(int itemId, int dragonId, double pvm, double pvp, Graphics graphics, Audio sound) {
		this.itemId = itemId;
		this.dragonId = dragonId;
		this.pvm = pvm;
		this.pvp = pvp;
		this.graphics = graphics;
		this.sound = sound;
	}

	/**
	 * Handles the impact.
	 * @param state the battle state.
	 */
	public void impact(BattleState state) {
		Entity victim = state.getVictim();
		if (sound != null) {
			Entity attacker = state.getAttacker();
			if (attacker instanceof Player) {
				playGlobalAudio(attacker.getLocation(), sound.id);
			}
			if (victim instanceof Player) {
				playGlobalAudio(victim.getLocation(), sound.id);
			}
		}
		if (graphics != null) {
			victim.graphics(graphics);
		}
	}
	
	/**
	 * Checks if the effect can fire.
	 *
	 * @param state the state.
	 *
	 * @return {@code True} if so.
	 */
	public final boolean canFire(BattleState state) {
		return allows(state) && RandomFunction.RANDOM.nextDouble() < chance(state.getAttacker(), state.getVictim());
	}

	/**
	 * academy: the chance the effect fires on a hit on [victim]: OSRS's (upstream rolled 1 in 13 for every bolt, and onyx's
	 * every 12 ticks at most); against a monster as if rolled the preset's bolt_effects times (platform.scaling.Scaling).
	 */
	public double chance(Entity victim) {
		return chance(null, victim);
	}

	/** academy: [chance] for [attacker]'s bolt, its own bolt_effects where it has one (platform.scaling.Scaling.BOLT_EFFECTS). */
	public double chance(Entity attacker, Entity victim) {
		return victim instanceof NPC ? platform.scaling.Scaling.boltEffectChance(attacker, pvm / 100.0) : pvp / 100.0;
	}

	/**
	 * Whether the effect can work on this hit, the roll aside (the zaryte crossbow's Evoke makes it certain).
	 * @param state the state.
	 * @return {@code True} if so.
	 */
	public boolean allows(BattleState state) {
		// Never fires on slayer monster that player lacks level requirement for. Inauthentic(?)
		// and should be considered a TODO: temporary abuse prevention measure (bolt effect on slayer monsters)
		if (!(state.getVictim() instanceof NPC)) return true;
		if (!(state.getAttacker() instanceof Player) || ((NPC) state.getVictim()).getTask() == null) return true;
		return state.getVictim().asNpc().getTask().levelReq <= state.getAttacker().asPlayer().getSkills().getLevel(Skills.SLAYER);
	}

	/** academy: a [share] of the shooter's Ranged level as it stands, rounded down: what OSRS's opal, pearl and dragonstone bolts add. */
	private static int ranged(BattleState state, double share) {
		return (int) (state.getAttacker().getSkills().getLevel(Skills.RANGE) * share * power(state) + 1e-9);
	}

	/** academy: the zaryte crossbow's wielder, as OSRS's: 1.1 (its bolt effects a tenth stronger), else 1. */
	public static double power(BattleState state) {
		Entity attacker = state.getAttacker();
		if (!(attacker instanceof Player)) return 1.0;
		core.game.node.item.Item weapon = ((Player) attacker).getEquipment().get(3);
		return weapon != null && weapon.getId() == ZARYTE_CROSSBOW ? 1.1 : 1.0;
	}

	/** academy: content.boss.nex.NexIds.ZARYTE_CROSSBOW. */
	public static final int ZARYTE_CROSSBOW = 16012;

	/**
	 * Gets an effect by the id.
	 * @param id the id.
	 * @return the effect.
	 */
	public static BoltEffect forId(int id) {
		for (BoltEffect effect : values()) {
			if (effect.getItemId() == id || effect.dragonId == id) {
				return effect;
			}
		}
		return null;
	}

	/**
	 * Gets the itemId.
	 * @return the itemId
	 */
	public int getItemId() {
		return itemId;
	}
}
