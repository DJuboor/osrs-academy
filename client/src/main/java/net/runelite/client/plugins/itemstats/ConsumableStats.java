package net.runelite.client.plugins.itemstats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Skill;
import static net.runelite.api.Skill.AGILITY;
import static net.runelite.api.Skill.ATTACK;
import static net.runelite.api.Skill.COOKING;
import static net.runelite.api.Skill.CONSTRUCTION;
import static net.runelite.api.Skill.CRAFTING;
import static net.runelite.api.Skill.DEFENCE;
import static net.runelite.api.Skill.FARMING;
import static net.runelite.api.Skill.FIREMAKING;
import static net.runelite.api.Skill.FISHING;
import static net.runelite.api.Skill.FLETCHING;
import static net.runelite.api.Skill.HERBLORE;
import static net.runelite.api.Skill.HITPOINTS;
import static net.runelite.api.Skill.HUNTER;
import static net.runelite.api.Skill.MAGIC;
import static net.runelite.api.Skill.MINING;
import static net.runelite.api.Skill.PRAYER;
import static net.runelite.api.Skill.RANGED;
import static net.runelite.api.Skill.RUNECRAFT;
import static net.runelite.api.Skill.SLAYER;
import static net.runelite.api.Skill.SMITHING;
import static net.runelite.api.Skill.STRENGTH;
import static net.runelite.api.Skill.SUMMONING;
import static net.runelite.api.Skill.THIEVING;
import static net.runelite.api.Skill.WOODCUTTING;

/**
 * academy: RuneLite's consumable stat changes (its ItemStatChanges' effects and StatChange) at this world's values:
 * hitpoints, prayer and run energy from ItemStatChanges, and the skills' boosts, drains and restores of 2009scape's
 * content.data.consumables.Consumables (generated from its SkillEffect, RestoreEffect, SummoningEffect and DamageEffect
 * parts; the mind bombs, the keg of beer and the overload by hand), capped as the world caps them (Skills.updateLevel:
 * a boost to the real level plus itself, a drain to 0, a restore to the real level). Left out, as from ItemStatChanges:
 * the gambles, whose change is a roll. Also how long the immunities potions give last (RuneLite's PotionDuration).
 */
public final class ConsumableStats
{
	public enum Positivity
	{
		WORSE,
		NO_CHANGE,
		BETTER_CAPPED,
		BETTER_SOMECAPPED,
		BETTER_UNCAPPED,
	}

	/** One stat's change, as RuneLite's StatChange: by how much (relative), before the caps (theoretical), to what (absolute). */
	public static final class StatChange
	{
		public final String stat;
		public final int relative, theoretical, absolute;
		public final Positivity positivity;

		StatChange(String stat, int relative, int theoretical, int absolute, boolean capped)
		{
			this.stat = stat;
			this.relative = relative;
			this.theoretical = theoretical;
			this.absolute = absolute;
			this.positivity = relative > 0 ? (capped ? Positivity.BETTER_CAPPED : Positivity.BETTER_UNCAPPED)
				: relative == 0 ? Positivity.NO_CHANGE : Positivity.WORSE;
		}
	}

	/** The player's levels now: real and boosted (hitpoints and prayer points are the boosted ones), run energy in percent. */
	public interface Levels
	{
		int real(Skill skill);

		int boosted(Skill skill);

		int energy();

		boolean holyWrench();
	}

	/** One skill's part of an effect: the amount (before the cap) and the level it leaves, from the real and current levels. */
	abstract static class Change
	{
		final Skill skill;

		Change(Skill skill)
		{
			this.skill = skill;
		}

		abstract int amount(int real, int current);

		abstract int after(int real, int current);
	}

	// SkillEffect: base + bonus x the real level; up to the real level plus that, or a drain to no lower than 0
	static Change boost(Skill skill, double base, double bonus)
	{
		return new Change(skill)
		{
			@Override
			int amount(int real, int current)
			{
				return (int) (base + bonus * real);
			}

			@Override
			int after(int real, int current)
			{
				int delta = amount(real, current);
				if (delta < 0)
				{
					return Math.max(0, current + delta);
				}
				return current > real + delta ? current : Math.min(current + delta, real + delta);
			}
		};
	}

	// RestoreEffect, SummoningEffect: a drained level back up, never past the real level
	static Change restore(Skill skill, double base, double bonus)
	{
		return new Change(skill)
		{
			@Override
			int amount(int real, int current)
			{
				return (int) (base + real * bonus);
			}

			@Override
			int after(int real, int current)
			{
				return current < real ? Math.min(current + amount(real, current), real) : current;
			}
		};
	}

	// DamageEffect: a share of the hitpoints now and a base (the Zamorak brew), or a fixed hit (the overload's 5 of 10)
	static Change damage(double percent, int base)
	{
		return new Change(HITPOINTS)
		{
			@Override
			int amount(int real, int current)
			{
				return -(int) (percent / 100 * current + base);
			}

			@Override
			int after(int real, int current)
			{
				return Math.max(0, current + amount(real, current));
			}
		};
	}

	// WizardsMindBombEffect, MatureWmbEffect: Magic up by base, one more above level 50
	static Change mindBomb(int base)
	{
		return new Change(MAGIC)
		{
			@Override
			int amount(int real, int current)
			{
				return base + (current > 50 ? 1 : 0);
			}

			@Override
			int after(int real, int current)
			{
				int delta = amount(real, current);
				return current > real + delta ? current : Math.min(current + delta, real + delta);
			}
		};
	}

	// the overload (content.skill.herblore.Overload.boost): set to 5 + 15% over the real level where under it
	static Change overload(Skill skill)
	{
		return new Change(skill)
		{
			@Override
			int amount(int real, int current)
			{
				return 5 + (int) (real * 0.15);
			}

			@Override
			int after(int real, int current)
			{
				return Math.max(current, real + amount(real, current));
			}
		};
	}

	private static final Map<Integer, Change[]> changes = new HashMap<>();
	private static final Map<Integer, int[]> durations = new HashMap<>();

	private ConsumableStats()
	{
	}

	/**
	 * What the item does to each stat it changes, in RuneLite's order (hitpoints, the skills, prayer, run energy);
	 * empty for an item that isn't eaten or drunk.
	 */
	public static List<StatChange> changes(int itemId, Levels l)
	{
		final ItemStatChanges.Levels il = new ItemStatChanges.Levels();
		il.maxHitpoints = l.real(HITPOINTS);
		il.maxPrayer = l.real(PRAYER);
		il.defence = l.real(DEFENCE);
		il.holyWrench = l.holyWrench();
		// stat name -> {before, now, theoretical sum, capped}
		final Map<String, int[]> stats = new LinkedHashMap<>();
		final int heal = ItemStatChanges.restores(itemId, ItemStatChanges.Stat.HITPOINTS, il);
		if (heal != 0)
		{
			final int hp = l.boosted(HITPOINTS), max = l.real(HITPOINTS);
			final int cap = max + ItemStatChanges.overheal(itemId, heal);
			final int after = hp > cap ? hp : Math.min(hp + heal, cap);
			stats.put(HITPOINTS.getName(), new int[]{hp, after, heal, hp + heal > after ? 1 : 0});
		}
		final Change[] parts = changes.get(itemId);
		if (parts != null)
		{
			for (Change c : parts)
			{
				final int[] s = stats.computeIfAbsent(c.skill.getName(), k -> new int[]{l.boosted(c.skill), l.boosted(c.skill), 0, 0});
				final int real = l.real(c.skill), amount = c.amount(real, s[1]), after = c.after(real, s[1]);
				if (amount > 0 && s[1] + amount > after)
				{
					s[3] = 1;
				}
				s[1] = after;
				s[2] += amount;
			}
		}
		final int prayer = ItemStatChanges.restores(itemId, ItemStatChanges.Stat.PRAYER, il);
		if (prayer != 0)
		{
			final int[] s = stats.computeIfAbsent(PRAYER.getName(), k -> new int[]{l.boosted(PRAYER), l.boosted(PRAYER), 0, 0});
			final int after = s[1] > l.real(PRAYER) ? s[1] : Math.min(s[1] + prayer, l.real(PRAYER));
			s[3] |= s[1] + prayer > after ? 1 : 0;
			s[1] = after;
			s[2] += prayer;
		}
		final int energy = ItemStatChanges.restores(itemId, ItemStatChanges.Stat.RUN_ENERGY, il);
		if (energy != 0)
		{
			final int now = l.energy(), after = Math.min(now + energy, 100);
			stats.put("Run Energy", new int[]{now, after, energy, now + energy > after ? 1 : 0});
		}
		final List<StatChange> out = new ArrayList<>();
		for (Map.Entry<String, int[]> e : stats.entrySet())
		{
			final int[] s = e.getValue();
			out.add(new StatChange(e.getKey(), s[1] - s[0], s[2], s[1], s[3] != 0));
		}
		return out;
	}

	/** Whether anything is known of what the item does when eaten or drunk. */
	static boolean knows(int itemId)
	{
		return changes.containsKey(itemId) || durations.containsKey(itemId) || ItemStatChanges.knows(itemId);
	}

	/**
	 * How long the item's immunities last, as RuneLite's PotionDuration tooltip ("Duration: 1:30", or one line a kind
	 * for anti-venom), or null; antifire's are the world's ticks of tickMs.
	 */
	public static String durationTooltip(int itemId, int tickMs)
	{
		final int[] d = durations.get(itemId);
		if (d == null)
		{
			return null;
		}
		if (d.length == 2)
		{
			return "Duration: " + time(d[1] != 0 ? d[0] * tickMs / 1000 : d[0]);
		}
		return "Anti-venom: " + time(d[0]) + "</br>Anti-poison: " + time(d[2]);
	}

	private static String time(int seconds)
	{
		return String.format("%d:%02d", seconds / 60, seconds % 60);
	}

	private static void add(Change[] parts, int... ids)
	{
		for (int id : ids)
		{
			changes.putIfAbsent(id, parts);
		}
	}

	// one immunity: {amount, 1 if it is the world's ticks else 0}; anti-venom's two are two such pairs
	private static void duration(int amount, boolean ticks, int... ids)
	{
		for (int id : ids)
		{
			durations.put(id, new int[]{amount, ticks ? 1 : 0});
		}
	}

	// anti-venom (content.boss.zulrah.AntiVenom): venom immunity, then poison immunity
	private static void antiVenom(int venomSeconds, int poisonMinutes, int... ids)
	{
		for (int id : ids)
		{
			durations.put(id, new int[]{venomSeconds, 0, poisonMinutes * 60, 0});
		}
	}

	static
	{
		add(new Change[]{boost(STRENGTH, 2, 0)}, 16747); // T_BONE_STEAK
		add(new Change[]{boost(FARMING, 3, 0)}, 7178, 7180); // GARDEN_PIE
		add(new Change[]{boost(FISHING, 3, 0)}, 7188, 7190); // FISH_PIE
		add(new Change[]{boost(FISHING, 5, 0)}, 7198, 7200); // ADMIRAL_PIE
		add(new Change[]{boost(SLAYER, 5, 0), boost(RANGED, 4, 0)}, 7208, 7210); // WILD_PIE
		add(new Change[]{boost(AGILITY, 5, 0)}, 7218, 7220); // SUMMER_PIE
		add(new Change[]{boost(ATTACK, 2, 0), boost(STRENGTH, 1, 0), boost(DEFENCE, -1, 0)}, 247); // JANGERBERRIES
		add(new Change[]{boost(STRENGTH, 2, 0), boost(ATTACK, -4, 0)}, 1905); // ASGARNIAN_ALE
		add(new Change[]{boost(STRENGTH, 2, 0), boost(ATTACK, -4, 0)}, 7744); // ASGARNIAN_ALE_POH
		add(new Change[]{boost(STRENGTH, 2, 0), boost(ATTACK, -4, 0)}, 5785, 5783, 5781, 5779); // ASGARNIAN_ALE_KEG
		add(new Change[]{boost(STRENGTH, 3, 0), boost(ATTACK, -6, 0)}, 5739); // ASGARNIAN_ALE_M
		add(new Change[]{boost(STRENGTH, 3, 0), boost(ATTACK, -6, 0)}, 5865, 5863, 5861, 5859); // ASGARNIAN_ALE_M_KEG
		add(new Change[]{boost(WOODCUTTING, 1, 0), boost(STRENGTH, -3, 0), boost(ATTACK, -3, 0)}, 5751); // AXEMANS_FOLLY
		add(new Change[]{boost(WOODCUTTING, 1, 0), boost(STRENGTH, -3, 0), boost(ATTACK, -3, 0)}, 5825, 5823, 5821, 5819); // AXEMANS_FOLLY_KEG
		add(new Change[]{boost(WOODCUTTING, 2, 0), boost(STRENGTH, -4, 0), boost(ATTACK, -4, 0)}, 5753); // AXEMANS_FOLLY_M
		add(new Change[]{boost(WOODCUTTING, 2, 0), boost(STRENGTH, -4, 0), boost(ATTACK, -4, 0)}, 5905, 5903, 5901, 5899); // AXEMANS_FOLLY_M_KEG
		add(new Change[]{boost(THIEVING, 1, 0), boost(ATTACK, 1, 0), boost(STRENGTH, -1, 0), boost(DEFENCE, -6, 0)}, 4627); // BANDITS_BREW
		add(new Change[]{boost(STRENGTH, 0, 0.04), boost(ATTACK, 0, -0.07)}, 1917); // BEER
		add(new Change[]{boost(STRENGTH, 0, 0.04), boost(ATTACK, 0, -0.07)}, 7740); // BEER_POH
		add(new Change[]{boost(ATTACK, -9, 0), boost(STRENGTH, 4, 0)}, 3803); // BEER_TANKARD
		add(new Change[]{boost(STRENGTH, 10, 0), boost(ATTACK, -40, 0)}, 3801); // KEG_OF_BEER
		add(new Change[]{boost(COOKING, 1, 0.05), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 5755); // CHEFS_DELIGHT
		add(new Change[]{boost(COOKING, 1, 0.05), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 7754); // CHEFS_DELIGHT_POH
		add(new Change[]{boost(COOKING, 1, 0.05), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 5833, 5831, 5829, 5827); // CHEFS_DELIGHT_KEG
		add(new Change[]{boost(COOKING, 2, 0.05), boost(ATTACK, -3, 0), boost(STRENGTH, -3, 0)}, 5757); // CHEFS_DELIGHT_M
		add(new Change[]{boost(COOKING, 2, 0.05), boost(ATTACK, -3, 0), boost(STRENGTH, -3, 0)}, 5913, 5911, 5909, 5907); // CHEFS_DELIGHT_M_KEG
		add(new Change[]{boost(FARMING, 1, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 5763); // CIDER
		add(new Change[]{boost(FARMING, 1, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 7752); // CIDER_POH
		add(new Change[]{boost(FARMING, 1, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 5849, 5847, 5845, 5843); // CIDER_KEG
		add(new Change[]{boost(FARMING, 2, 0), boost(ATTACK, -5, 0), boost(STRENGTH, -5, 0)}, 5765); // MATURE_CIDER
		add(new Change[]{boost(FARMING, 2, 0), boost(ATTACK, -5, 0), boost(STRENGTH, -5, 0)}, 5929, 5927, 5925, 5923); // CIDER_M_KEG
		add(new Change[]{boost(STRENGTH, 2, 0), boost(ATTACK, -4, 0)}, 1911); // DRAGON_BITTER
		add(new Change[]{boost(STRENGTH, 2, 0), boost(ATTACK, -4, 0)}, 7748); // DRAGON_BITTER_POH
		add(new Change[]{boost(STRENGTH, 2, 0), boost(ATTACK, -4, 0)}, 5809, 5807, 5805, 5803); // DRAGON_BITTER_KEG
		add(new Change[]{boost(STRENGTH, 3, 0), boost(ATTACK, -6, 0)}, 5745); // DRAGON_BITTER_M
		add(new Change[]{boost(STRENGTH, 3, 0), boost(ATTACK, -6, 0)}, 5889, 5887, 5885, 5883); // DRAGON_BITTER_M_KEG
		add(new Change[]{boost(MINING, 1, 0), boost(SMITHING, 1, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0), boost(DEFENCE, -2, 0)}, 1913); // DWARVEN_STOUT
		add(new Change[]{boost(MINING, 1, 0), boost(SMITHING, 1, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0), boost(DEFENCE, -2, 0)}, 5777, 5775, 5773, 5771); // DWARVEN_STOUT_KEG
		add(new Change[]{boost(MINING, 2, 0), boost(SMITHING, 2, 0), boost(ATTACK, -7, 0), boost(STRENGTH, -7, 0), boost(DEFENCE, -7, 0)}, 5747); // DWARVEN_STOUT_M
		add(new Change[]{boost(MINING, 2, 0), boost(SMITHING, 2, 0), boost(ATTACK, -7, 0), boost(STRENGTH, -7, 0), boost(DEFENCE, -7, 0)}, 5857, 5855, 5853, 5851); // DWARVEN_STOUT_M_KEG
		add(new Change[]{boost(HERBLORE, 1, 0), boost(ATTACK, -3, 0), boost(STRENGTH, -3, 0), boost(DEFENCE, -3, 0)}, 1909); // GREENMANS_ALE
		add(new Change[]{boost(HERBLORE, 1, 0), boost(ATTACK, -3, 0), boost(STRENGTH, -3, 0), boost(DEFENCE, -3, 0)}, 7746); // GREENMANS_ALE_POH
		add(new Change[]{boost(HERBLORE, 1, 0), boost(ATTACK, -3, 0), boost(STRENGTH, -3, 0), boost(DEFENCE, -3, 0)}, 5793, 5791, 5789, 5787); // GREENMANS_ALE_KEG
		add(new Change[]{boost(HERBLORE, 2, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 5743); // GREENMANS_ALE_M
		add(new Change[]{boost(HERBLORE, 2, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 5873, 5871, 5869, 5867); // GREENMANS_ALE_M_KEG
		add(new Change[]{boost(STRENGTH, 3, 0), boost(ATTACK, -6, 0)}, 1915); // GROG
		add(new Change[]{boost(SLAYER, 2, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 5759); // SLAYERS_RESPITE
		add(new Change[]{boost(SLAYER, 2, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 5841, 5839, 5837, 5835); // SLAYERS_RESPITE_KEG
		add(new Change[]{boost(SLAYER, 4, 0), boost(ATTACK, -2, 0), boost(STRENGTH, -2, 0)}, 5761); // SLAYERS_RESPITE_M
		add(new Change[]{mindBomb(2), boost(ATTACK, -3, 0), boost(STRENGTH, -4, 0), boost(DEFENCE, -4, 0)}, 1907); // WIZARDS_MIND_BOMB
		add(new Change[]{mindBomb(2), boost(ATTACK, -3, 0), boost(STRENGTH, -4, 0), boost(DEFENCE, -4, 0)}, 5801, 5799, 5797, 5795); // WIZARDS_MIND_BOMB_KEG
		add(new Change[]{mindBomb(3), boost(ATTACK, -5, 0), boost(STRENGTH, -5, 0), boost(DEFENCE, -5, 0)}, 5741); // MATURE_WMB
		add(new Change[]{mindBomb(3), boost(ATTACK, -5, 0), boost(STRENGTH, -5, 0), boost(DEFENCE, -5, 0)}, 5881, 5879, 5877, 5875); // MATURE_WMB_KEG
		add(new Change[]{boost(STRENGTH, 6, 0), boost(ATTACK, -4, 0)}, 2054); // WIZARD_BLIZZARD
		add(new Change[]{boost(STRENGTH, 6, 0), boost(ATTACK, -4, 0)}, 2040); // PREMADE_WIZ_BLZD
		add(new Change[]{boost(STRENGTH, 6, 0), boost(ATTACK, -4, 0)}, 9508); // CRAFTED_WIZ_BLZD
		add(new Change[]{boost(STRENGTH, 4, 0), boost(ATTACK, -3, 0)}, 2080); // SHORT_GREEN_GUY
		add(new Change[]{boost(STRENGTH, 4, 0), boost(ATTACK, -3, 0)}, 2038); // PREMADE_SGG
		add(new Change[]{boost(STRENGTH, 4, 0), boost(ATTACK, -3, 0)}, 9510); // CRAFTED_SGG
		add(new Change[]{boost(STRENGTH, 7, 0), boost(ATTACK, -4, 0)}, 2092); // DRUNK_DRAGON
		add(new Change[]{boost(STRENGTH, 7, 0), boost(ATTACK, -4, 0)}, 2032); // PREMADE_DR_DRAGON
		add(new Change[]{boost(STRENGTH, 7, 0), boost(ATTACK, -4, 0)}, 9516); // CRAFTED_DR_DRAGON
		add(new Change[]{boost(STRENGTH, 7, 0), boost(ATTACK, -4, 0)}, 2074); // CHOC_SATURDAY
		add(new Change[]{boost(STRENGTH, 7, 0), boost(ATTACK, -4, 0)}, 2030); // PREMADE_CHOC_SDY
		add(new Change[]{boost(STRENGTH, 6, 0), boost(ATTACK, -4, 0)}, 2064); // BLURBERRY_SPECIAL
		add(new Change[]{boost(STRENGTH, 6, 0), boost(ATTACK, -4, 0)}, 2028); // PREMADE_BLURB_SP
		add(new Change[]{boost(STRENGTH, 6, 0), boost(ATTACK, -4, 0)}, 9520); // CRAFTED_BLURB_SP
		add(new Change[]{boost(STRENGTH, 5, 0), boost(ATTACK, -4, 0)}, 431); // KARAMJAN_RUM
		add(new Change[]{boost(DEFENCE, 0, -0.1), boost(ATTACK, 0, -0.05), boost(PRAYER, 0, -0.05), boost(RANGED, 0, -0.05), boost(MAGIC, 0, -0.05), boost(HERBLORE, 0, -0.05), boost(STRENGTH, 3, 0), boost(MINING, 1, 0)}, 7157); // BRAINDEATH_RUM
		add(new Change[]{boost(ATTACK, -4, 0), boost(STRENGTH, 4, 0)}, 2015); // VODKA
		add(new Change[]{boost(STRENGTH, 1, 0), boost(ATTACK, 4, 0)}, 2019); // GIN
		add(new Change[]{boost(ATTACK, 4, 0)}, 2021); // BRANDY
		add(new Change[]{boost(STRENGTH, 3, 0), boost(ATTACK, -4, 0)}, 2017); // WHISKY
		add(new Change[]{boost(ATTACK, -3, 0)}, 7919); // BOTTLE_OF_WINE
		add(new Change[]{boost(ATTACK, -2, 0)}, 1993); // JUG_OF_WINE
		add(new Change[]{boost(ATTACK, -3, 0)}, 1991); // JUG_OF_BAD_WINE
		add(new Change[]{boost(ATTACK, 3, 0)}, 712, 1978); // CUP_OF_TEA
		add(new Change[]{boost(CONSTRUCTION, 1, 0)}, 7730); // CUP_OF_TEA_CLAY
		add(new Change[]{boost(CONSTRUCTION, 1, 0)}, 7731); // CUP_OF_TEA_CLAY_MILKY
		add(new Change[]{boost(CONSTRUCTION, 2, 0)}, 7733); // CUP_OF_TEA_WHITE
		add(new Change[]{boost(CONSTRUCTION, 2, 0)}, 7734); // CUP_OF_TEA_WHITE_MILKY
		add(new Change[]{boost(CONSTRUCTION, 3, 0)}, 7736); // CUP_OF_TEA_GOLD
		add(new Change[]{boost(CONSTRUCTION, 3, 0)}, 7737); // CUP_OF_TEA_GOLD_MILKY
		add(new Change[]{boost(STRENGTH, 3, 0.1)}, 113, 115, 117, 119); // STRENGTH
		add(new Change[]{boost(ATTACK, 3, 0.1)}, 2428, 121, 123, 125); // ATTACK
		add(new Change[]{boost(DEFENCE, 3, 0.1)}, 2432, 133, 135, 137); // DEFENCE
		add(new Change[]{boost(RANGED, 4, 0.1)}, 2444, 169, 171, 173); // RANGING
		add(new Change[]{boost(MAGIC, 4, 0)}, 3040, 3042, 3044, 3046); // MAGIC
		add(new Change[]{boost(STRENGTH, 5, 0.15)}, 2440, 157, 159, 161); // SUPER_STRENGTH
		add(new Change[]{boost(ATTACK, 5, 0.15)}, 2436, 145, 147, 149); // SUPER_ATTACK
		add(new Change[]{boost(DEFENCE, 5, 0.15)}, 2442, 163, 165, 167); // SUPER_DEFENCE
		add(new Change[]{boost(AGILITY, 3, 0)}, 3032, 3034, 3036, 3038); // AGILITY
		add(new Change[]{boost(HUNTER, 3, 0)}, 9998, 10000, 10002, 10004); // HUNTER
		add(new Change[]{restore(DEFENCE, 10, 0.3), restore(ATTACK, 10, 0.3), restore(STRENGTH, 10, 0.3), restore(MAGIC, 10, 0.3), restore(RANGED, 10, 0.3)}, 2430, 127, 129, 131); // RESTORE
		add(new Change[]{boost(ATTACK, 0, -0.1), boost(STRENGTH, 0, -0.1), boost(MAGIC, 0, -0.1), boost(RANGED, 0, -0.1), boost(DEFENCE, 2, 0.2)}, 6685, 6687, 6689, 6691); // SARA_BREW
		add(new Change[]{restore(SUMMONING, 7, 0.25)}, 12140, 12142, 12144, 12146); // SUMMONING
		add(new Change[]{boost(STRENGTH, 3, 0.1), boost(ATTACK, 3, 0.1)}, 9739, 9741, 9743, 9745); // COMBAT
		add(new Change[]{boost(FISHING, 3, 0)}, 2438, 151, 153, 155); // FISHING
		add(new Change[]{restore(ATTACK, 8, 0.25), restore(DEFENCE, 8, 0.25), restore(STRENGTH, 8, 0.25), restore(RANGED, 8, 0.25), restore(MAGIC, 8, 0.25), restore(COOKING, 8, 0.25), restore(WOODCUTTING, 8, 0.25), restore(FLETCHING, 8, 0.25), restore(FISHING, 8, 0.25), restore(FIREMAKING, 8, 0.25), restore(CRAFTING, 8, 0.25), restore(SMITHING, 8, 0.25), restore(MINING, 8, 0.25), restore(HERBLORE, 8, 0.25), restore(AGILITY, 8, 0.25), restore(THIEVING, 8, 0.25), restore(SLAYER, 8, 0.25), restore(FARMING, 8, 0.25), restore(RUNECRAFT, 8, 0.25), restore(HUNTER, 8, 0.25), restore(CONSTRUCTION, 8, 0.25), restore(SUMMONING, 8, 0.25)}, 3024, 3026, 3028, 3030); // SUPER_RESTO
		add(new Change[]{boost(ATTACK, 2, 0.2), boost(STRENGTH, 2, 0.12), boost(DEFENCE, -2, -0.1), damage(10, 2)}, 2450, 189, 191, 193); // ZAMMY_BREW
		add(new Change[]{boost(MAGIC, 3, 0)}, 9021, 9022, 9023, 9024); // MAGIC_ESS
		add(new Change[]{restore(ATTACK, 8, 0.25), restore(DEFENCE, 8, 0.25), restore(STRENGTH, 8, 0.25), restore(RANGED, 8, 0.25), restore(MAGIC, 8, 0.25), restore(COOKING, 8, 0.25), restore(WOODCUTTING, 8, 0.25), restore(FLETCHING, 8, 0.25), restore(FISHING, 8, 0.25), restore(FIREMAKING, 8, 0.25), restore(CRAFTING, 8, 0.25), restore(SMITHING, 8, 0.25), restore(MINING, 8, 0.25), restore(HERBLORE, 8, 0.25), restore(AGILITY, 8, 0.25), restore(THIEVING, 8, 0.25), restore(SLAYER, 8, 0.25), restore(FARMING, 8, 0.25), restore(RUNECRAFT, 8, 0.25), restore(HUNTER, 8, 0.25), restore(CONSTRUCTION, 8, 0.25), restore(SUMMONING, 8, 0.25)}, 10925, 10927, 10929, 10931); // SANFEW
		add(new Change[]{boost(ATTACK, 2, 0.2), boost(STRENGTH, 2, 0.12), boost(DEFENCE, -2, -0.1)}, 11521, 11523); // ZAMMY_MIX
		add(new Change[]{boost(ATTACK, 3, 0.1)}, 11429, 11431); // ATT_MIX
		add(new Change[]{boost(STRENGTH, 3, 0.1)}, 11443, 11441); // STR_MIX
		add(new Change[]{restore(DEFENCE, 10, 0.3), restore(ATTACK, 10, 0.3), restore(STRENGTH, 10, 0.3), restore(MAGIC, 10, 0.3), restore(RANGED, 10, 0.3)}, 11449, 11451); // RESTO_MIX
		add(new Change[]{restore(DEFENCE, 8, 0.25), restore(ATTACK, 8, 0.25), restore(STRENGTH, 8, 0.25), restore(MAGIC, 8, 0.25), restore(RANGED, 8, 0.25), restore(SUMMONING, 8, 0.25)}, 11493, 11495); // SUPER_RESTO_MIX
		add(new Change[]{boost(DEFENCE, 3, 0.1)}, 11457, 11459); // DEF_MIX
		add(new Change[]{boost(AGILITY, 3, 0)}, 11461, 11463); // AGIL_MIX
		add(new Change[]{boost(ATTACK, 3, 0.1), boost(STRENGTH, 3, 0.1)}, 11445, 11447); // COMBAT_MIX
		add(new Change[]{boost(ATTACK, 5, 0.15)}, 11469, 11471); // SUPER_ATT_MIX
		add(new Change[]{boost(FISHING, 3, 0)}, 11477, 11479); // FISH_MIX
		add(new Change[]{boost(HUNTER, 3, 0)}, 11517, 11519); // HUNTING_MIX
		add(new Change[]{boost(STRENGTH, 5, 0.15)}, 11485, 11487); // SUPER_STR_MIX
		add(new Change[]{boost(MAGIC, 3, 0)}, 11489, 11491); // MAGIC_ESS_MIX
		add(new Change[]{boost(DEFENCE, 5, 0.15)}, 11497, 11499); // SUPER_DEF_MIX
		add(new Change[]{boost(RANGED, 4, 0.1)}, 11509, 11511); // RANGING_MIX
		add(new Change[]{boost(MAGIC, 4, 0)}, 11513, 11515); // MAGIC_MIX
		add(new Change[]{boost(ATTACK, 3, 0.2)}, 14227, 14229, 14231, 14233, 14235); // SC_ATTACK
		add(new Change[]{boost(STRENGTH, 3, 0.2)}, 14237, 14239, 14241, 14243, 14245); // SC_STRENGTH
		add(new Change[]{boost(RANGED, 3, 0.1)}, 14247, 14249, 14251, 14253, 14255); // SC_RANGE
		add(new Change[]{boost(DEFENCE, 3, 0.1)}, 14257, 14259, 14261, 14263, 14265); // SC_DEFENCE
		add(new Change[]{boost(MAGIC, 3, 0.1)}, 14267, 14269, 14271, 14273, 14275); // SC_MAGIC
		add(new Change[]{restore(SUMMONING, 7, 0.25)}, 14277, 14279, 14281, 14283, 14285); // SC_SUMMONING

		// content.skill.herblore.Overload: Attack, Strength, Defence, Ranged and Magic, and 5 hits of 10
		add(new Change[]{damage(0, 50), overload(ATTACK), overload(STRENGTH), overload(DEFENCE), overload(RANGED), overload(MAGIC)}, 14713, 14714, 14715, 14716); // OVERLOAD

		duration(90, false, 2446, 175, 177, 179); // ANTIPOISON
		duration(540, false, 5943, 5945, 5947, 5949); // ANTIPOISON_
		duration(720, false, 5952, 5954, 5956, 5958); // ANTIPOISON__
		duration(360, false, 2448, 181, 183, 185); // SUPER_ANTIP
		duration(600, true, 2452, 2454, 2456, 2458); // ANTIFIRE
		duration(90, false, 10925, 10927, 10929, 10931); // SANFEW
		duration(90, false, 11433, 11435); // ANTIP_MIX
		duration(540, false, 11501, 11503); // ANTIDOTE_PLUS_MIX
		duration(360, false, 11473, 11475); // ANTIP_SUPERMIX
		duration(600, true, 11505, 11507); // ANTIFIRE_MIX
		antiVenom(45, 12, 15710, 15711, 15712, 15713); // ANTI_VENOM
		antiVenom(216, 15, 15714, 15715, 15716, 15717); // ANTI_VENOM_PLUS
	}
}
