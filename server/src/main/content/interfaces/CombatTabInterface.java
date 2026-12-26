package content.interfaces;

import core.game.component.Component;
import core.game.component.ComponentDefinition;
import core.game.component.ComponentPlugin;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.CombatSwingHandler;
import core.game.node.entity.combat.equipment.WeaponInterface;
import core.game.node.entity.combat.equipment.WeaponInterface.WeaponInterfaces;
import core.game.node.entity.player.Player;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.plugin.Initializable;
import core.plugin.Plugin;

/**
 * Represents the combat tab interface.
 * @author Emperor
 * @author Vexia'
 * @version 1.0
 */
@Initializable
public class CombatTabInterface extends ComponentPlugin {

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		for (WeaponInterfaces inter : WeaponInterfaces.values()) {
			ComponentDefinition.put(inter.getInterfaceId(), this);
		}
		ComponentDefinition.put(92, this);
		return this;
	}

	@Override
	public boolean handle(final Player p, Component component, int opcode, int button, int slot, int itemId) {
		switch (button) {
		case 7:
		case 9:
		case 24:
		case 26:
		case 27:
			GameWorld.getPulser().submit(new Pulse(1, p) {
				@Override
				public boolean pulse() {
					p.getSettings().toggleRetaliating();
					return true;
				}
			});
			break;
		case 11:
		case 10:
		case 8:
		case 85:
			GameWorld.getPulser().submit(new Pulse(1, p) {
				@Override
				public boolean pulse() {
					WeaponInterface inter = p.getExtension(WeaponInterface.class);
					if (inter != null && inter.isSpecialBar()) {
						p.getSettings().toggleSpecialBar();
						if (p.getSettings().isSpecialToggled()) {
							instantSpec(p);
						}
					}
					return true;
				}
			});
			break;
		case 0:
		default:
			WeaponInterface inter = p.getExtension(WeaponInterface.class);
			if (inter == null) {
				return false;
			}
			// academy: Mourning's End Part I: the fixed device's first combat option aims and fires its toad
			if (component.getId() == 80 && button == 2 && content.quest.mourningsendparti.MourningsEndListeners.aimAndFire(p)) {
				return true;
			}
			if (inter.setAttackStyle(button)) {
				inter.rememberStyle(); // academy: this kind of weapon comes back with it
				if (button == 4 || button == 5) {
					inter.openAutocastSelect();
				} else if (p.getProperties().getAutocastSpell() != null) {
					inter.selectAutoSpell(-1, false, true);
				}
				return true;
			}
			return false;
		}
		return true;
	}

	/**
	 * Swings the worn weapon's special at once if it is one that goes out on the bar's click (the granite maul's);
	 * academy: public, so the RL duel's spec head (platform.rl.Duel.act) does what this button does, and a duel sees the swing.
	 * @param p the player, the special bar just turned on.
	 */
	public static void instantSpec(Player p) {
		CombatSwingHandler handler = CombatStyle.MELEE.getSwingHandler().getSpecial(p.getEquipment().getNew(3).getId());
		if (handler == null) {
			return;
		}
		@SuppressWarnings("unchecked")
		Plugin<Object> plugin = (Plugin<Object>) ((Object) handler);
		if (plugin.fireEvent("instant_spec", p) != Boolean.TRUE) {
			return;
		}
		Entity victim = p.getProperties().getCombatPulse().getVictim();
		Object rolls = platform.rl.Rolls.enter(p); // academy: a duel pair's own rolls
		try {
			if (handler.swing(p, victim, null) >= 0) {
				platform.rl.Duel.swing(p, victim, handler, 0);
			}
		} finally {
			platform.rl.Rolls.exit(rolls);
		}
	}
}
