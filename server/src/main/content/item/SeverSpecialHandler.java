package content.item;

import core.game.node.entity.Entity;
import core.game.node.entity.combat.equipment.WeaponInterface;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.MeleeSwingHandler;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.prayer.PrayerType;
import core.game.world.GameWorld;
import core.game.world.update.flag.context.Animation;
import core.game.world.update.flag.context.Graphics;
import core.plugin.Plugin;
import core.plugin.Initializable;
import core.tools.RandomFunction;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.playGlobalAudio;

/**
 * Handles the Sever special attack.
 * @author Emperor
 */
@Initializable
public final class SeverSpecialHandler extends MeleeSwingHandler implements Plugin<Object> {

	/**
	 * The special energy required.
	 */
	private static final int SPECIAL_ENERGY = 55;

	/** academy: the tick until which its victim can't turn on a protection prayer. */
	private static final String NO_PROTECTION = "sever:no-protection";

	/** academy: whether [type] is a protection prayer (or Deflect curse) that a Sever still keeps [player] from turning on. */
	public static boolean blocks(Player player, PrayerType type) {
		if (player.getAttribute(NO_PROTECTION, 0) <= GameWorld.getTicks()) return false;
		String name = type.name();
		if (!name.startsWith("PROTECT_FROM") && !name.startsWith("DEFLECT") || player.getPrayer().get(type)) return false;
		player.sendMessage("You have been injured and can't use protection prayers!");
		return true;
	}

	/**
	 * The attack animation.
	 */
	private static final Animation ANIMATION = new Animation(1872, Priority.HIGH);

	/**
	 * The graphic.
	 */
	private static final Graphics GRAPHIC = new Graphics(347, 96);

	@Override
	public Object fireEvent(String identifier, Object... args) {
		return null;
	}

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		// academy: and the corrupt scimitar's, new and worn: corrupt dragon weapons have their dragon weapon's special
		for (int id : new int[] { 4587, 13477, 13979, 13981 }) CombatStyle.MELEE.getSwingHandler().register(id, this);
		return this;
	}

	/** academy: rolled against the target's slash defence in any style, as in OSRS. */
	@Override
	protected int defenceStyle(Entity attacker) {
		return WeaponInterface.BONUS_SLASH;
	}

	@Override
	public int swing(Entity entity, Entity victim, BattleState state) {
		if (!((Player) entity).getSettings().drainSpecial(SPECIAL_ENERGY))
			return -1;
        state.setStyle(CombatStyle.MELEE);
		int hit = 0;
		if (isAccurateImpact(entity, victim, CombatStyle.MELEE, 1.25, 1.0)) {
			hit = RandomFunction.random(calculateHit(entity, victim, 1.0) + 1);
			if (victim instanceof Player) {
				Player p = (Player) victim;
				// the protection prayers off, on the curses their Deflects (Prayer.toggle turns on or off only the open book's)
				for (PrayerType type : new PrayerType[] { PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_SUMMONING }) {
					PrayerType open = content.skill.prayer.AncientCurses.inOpenBook(p, type);
					if (p.getPrayer().get(open)) {
						p.getPrayer().toggle(open);
					}
				}
				p.setAttribute(NO_PROTECTION, GameWorld.getTicks() + 8); // academy: OSRS's 8 ticks (PrayerType.permitted reads it)
			}
		}
		state.setEstimatedHit(hit);
		return 1;
	}

	@Override
	public void visualize(Entity entity, Entity victim, BattleState state) {
		playGlobalAudio(entity.getLocation(), Sounds.SEVER_2540);
		entity.visualize(ANIMATION, GRAPHIC);
	}
}
