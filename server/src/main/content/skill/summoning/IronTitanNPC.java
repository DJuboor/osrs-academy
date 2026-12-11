package content.skill.summoning;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.equipment.SwitchAttack;
import core.game.node.entity.combat.equipment.WeaponInterface;
import core.game.node.entity.player.Player;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Initializable;
import core.tools.RandomFunction;
import core.game.node.entity.combat.MultiSwingHandler;

/**
 * Represents the Iron Titan familiar.
 * @author Aero
 */
@Initializable
public class IronTitanNPC extends Familiar {

	/**
	 * If the titan is using its special move.
	 */
	private boolean specialMove;

	/**
	 * The attacks.
	 */
	private static final SwitchAttack[] ATTACKS = { new SwitchAttack(CombatStyle.MELEE.getSwingHandler(), Animation.create(8183)) };
	
	/**
	 * Constructs a new {@code IronTitanNPC} {@code Object}.
	 */
	public IronTitanNPC() {
		this(null, 7375);
	}
	/**
	 * Constructs a new {@code IronTitanNPC} {@code Object}.
	 * @param owner The owner.
	 * @param id The id.
	 */
	public IronTitanNPC(Player owner, int id) {
		super(owner, id, 6000, 12822, 12, WeaponInterface.STYLE_DEFENSIVE);
		super.setCombatHandler(new MultiSwingHandler(true, ATTACKS) {
			@Override
			public int swing(Entity entity, Entity victim, BattleState s) {
				int ticks = super.swing(entity, victim, s);
				if (specialMove) {
					BattleState[] states = new BattleState[3];
					for (int i = 1; i < 3; i++) {
						BattleState state = states[i] = new BattleState(entity, victim);
						int hit = 0;
						if (isAccurateImpact(entity, victim)) {
							int max = calculateHit(entity, victim, 1.0);
							state.setMaximumHit(max);
							hit = rollHit(max); // academy: the shared roll: the max lands
							state.setEstimatedHit(hit);
						}
						state.setEstimatedHit(hit);
						state.setStyle(getCurrent().getStyle());
					}
					states[0] = s;
					s.setTargets(states);
					specialMove = false;
				}
				return ticks;
			}
		});
	}

	@Override
	public Familiar construct(Player owner, int id) {
		return new IronTitanNPC(owner, id);
	}

	@Override
	protected boolean specialMove(FamiliarSpecial special) {
		if (content.skill.summoning.ChargedSpecial.pending(this, specialMove)) { // academy: a charge that never got its swing lapses (content.skill.summoning.ChargedSpecial)
			owner.getPacketDispatch().sendMessage("Your familiar is already charging its attack.");
			return false;
		}
		core.game.node.entity.Entity target = content.skill.summoning.ChargedSpecial.target(this, special); // academy: the cast needs a fight to fire into
		if (target == null) {
			return false;
		}
		specialMove = true;
		visualize(Animation.create(8183), Graphics.create(1450));
		content.skill.summoning.ChargedSpecial.charge(this, target); // academy: the titan goes for the target now, so the charged swing comes
		return true;
	}

	@Override
	public int[] getIds() {
		return new int[] { 7375, 7376 };
	}

}
