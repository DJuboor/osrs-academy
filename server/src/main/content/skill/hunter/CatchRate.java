package content.skill.hunter;

import content.skill.skillcapes.SkillcapeFunctions;
import core.ServerConstants;
import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.tools.RandomFunction;

/**
 * How often a creature is caught (academy): Jagex's own numbers, out of 256, at level 1 and at level 99, straight between
 * them, as Mod Ash gave them and the Old School wiki charts them. Above 256 is certain.
 */
public final class CatchRate {

	/** Percent a trap's own bait and smoke add (Mod Ash: "+2% for the smoke, +3% for the bait"). */
	public static final double BAIT = 3, SMOKE = 2;

	/** Percent a magic butterfly net, or bare hands, add (Mod Ash: about 7.8%, 20 in 256). */
	public static final double MAGIC_NET = 20 / 2.56;

	private final int low;
	private final int high;

	public CatchRate(int low, int high) {
		this.low = low;
		this.high = high;
	}

	/** The chance in percent at a Hunter level, before any help. */
	public double percent(int level) {
		return Math.min(100, Math.max(0, (Math.floor(low * (99 - level) / 98.0 + high * (level - 1) / 98.0 + 0.5) + 1) / 2.56));
	}

	/** The chance in percent for a player: their level now, plus [bonus] percent, the Hunter cape and the success dial. */
	public double percent(Player player, double bonus) {
		double chance = percent(player.getSkills().getLevel(Skills.HUNTER)) + bonus;
		if (SkillcapeFunctions.wears(player, Skills.HUNTER)) chance *= 1.1; // the Hunter cape, 10% more catches
		return Math.min(100, chance * ServerConstants.SKILL_SUCCESS_MULTIPLIER);
	}

	/** Rolls for a catch. */
	public boolean roll(Player player, double bonus) {
		return RandomFunction.RANDOM.nextDouble() * 100 < percent(player, bonus);
	}
}
