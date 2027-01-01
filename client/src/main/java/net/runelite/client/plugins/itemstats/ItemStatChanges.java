package net.runelite.client.plugins.itemstats;

import java.util.HashMap;
import java.util.Map;

/**
 * academy: the part of RuneLite's ItemStatChanges the Status Bars read, the hitpoints, prayer and run energy an item
 * restores, at this world's values (2009scape's content.data.consumables.Consumables and its effects, by item id; the
 * first entry for an id wins, as the world's putIfAbsent). Like RuneLite's theoretical change: the amount before the
 * level's cap, a random amount's most. Left out: effects that only damage or drain, and the gambles (kebab, super
 * kebab, smelling ugthanki kebab, Zamorak mix), whose outcome is a roll.
 */
public final class ItemStatChanges
{
	public enum Stat
	{
		HITPOINTS,
		PRAYER,
		RUN_ENERGY,
	}

	/** What the effects read: the real hitpoints and prayer levels, the defence level, a holy wrench carried. */
	public static final class Levels
	{
		public int maxHitpoints;
		public int maxPrayer;
		public int defence;
		public boolean holyWrench;
	}

	@FunctionalInterface
	public interface Effect
	{
		int restores(Stat stat, Levels levels);
	}

	public static final int HOLY_WRENCH = 6714;
	private static final int ROCKTAIL = 16529;

	private static final Map<Integer, Effect> effects = new HashMap<>();

	private ItemStatChanges()
	{
	}

	/** What the item restores to the stat, 0 for none or an item that isn't eaten or drunk. */
	public static int restores(int itemId, Stat stat, Levels levels)
	{
		final Effect effect = effects.get(itemId);
		return effect == null ? 0 : effect.restores(stat, levels);
	}

	static boolean knows(int itemId)
	{
		return effects.containsKey(itemId);
	}

	// HealingEffect
	static Effect food(int heal)
	{
		return (stat, l) -> stat == Stat.HITPOINTS ? heal : 0;
	}

	// PercentageHealthEffect
	static Effect percent(int percentage)
	{
		return (stat, l) -> stat == Stat.HITPOINTS ? (int) (l.maxHitpoints * (percentage * 0.01)) : 0;
	}

	// PercentHeal (the Saradomin brew): base and a share of the maximum, past the maximum
	static Effect brew(int base, double percent)
	{
		return new Brew(base, percent);
	}

	private static final class Brew implements Effect
	{
		private final int base;
		private final double percent;

		Brew(int base, double percent)
		{
			this.base = base;
			this.percent = percent;
		}

		@Override
		public int restores(Stat stat, Levels l)
		{
			return stat == Stat.HITPOINTS ? base + (int) Math.floor(l.maxHitpoints * percent) : 0;
		}
	}

	/** How far past the maximum hitpoints the item heals: all it heals (the brew), 10 (rocktail), or 0. */
	public static int overheal(int itemId, int heal)
	{
		return effects.get(itemId) instanceof Brew ? heal : itemId == ROCKTAIL ? 10 : 0;
	}

	// PrayerEffect: of the real prayer level, a holy wrench adding 2%
	static Effect prayer(double base, double bonus)
	{
		return prayer(base, bonus, false);
	}

	static Effect prayer(double base, double bonus, boolean roundUp)
	{
		return (stat, l) ->
		{
			if (stat != Stat.PRAYER)
			{
				return 0;
			}
			final double amount = base + l.maxPrayer * (l.holyWrench ? bonus + 0.02 : bonus);
			return (int) (roundUp ? Math.ceil(amount) : Math.floor(amount));
		};
	}

	// RestoreEffect over all skills (super restore, sanfew): its prayer, no holy wrench
	static Effect restorePrayer(double base, double bonus)
	{
		return (stat, l) -> stat == Stat.PRAYER ? (int) (base + l.maxPrayer * bonus) : 0;
	}

	// EnergyEffect: run energy, in percent
	static Effect energy(int amount)
	{
		return (stat, l) -> stat == Stat.RUN_ENERGY ? amount : 0;
	}

	// RandomHealthEffect, RandomEnergyEffect: the most it can be
	static Effect range(Effect a, Effect b)
	{
		return (stat, l) -> Math.max(a.restores(stat, l), b.restores(stat, l));
	}

	// MultiEffect
	static Effect combo(Effect... parts)
	{
		return (stat, l) ->
		{
			int sum = 0;
			for (Effect e : parts)
			{
				sum += e.restores(stat, l);
			}
			return sum;
		};
	}

	// DraynorCabbageEffect: 4, or 3 above defence 50
	private static final Effect DRAYNOR_CABBAGE = (stat, l) -> stat == Stat.HITPOINTS ? (l.defence > 50 ? 3 : 4) : 0;

	private static void add(Effect effect, int... ids)
	{
		for (int id : ids)
		{
			effects.putIfAbsent(id, effect);
		}
	}

	static
	{
		// Daemonheim's fish and dishes (the server's content.minigame.dungeoneering.Provisions.HEALS, its tenths), tier by tier
		final int[] fish = {2, 5, 7, 10, 12, 15, 17, 20, 22, 25};
		final int[][] dishes = {{5, 8, 10, 13, 15, 18, 20, 23, 25, 28}, {8, 11, 13, 16, 18, 21, 23, 26, 28, 31}, {14, 17, 19, 22, 24, 27, 29, 32, 34, 37}};
		final int[] dishIds = {19499, 19519, 19539}; // fish and potato, gissel, edicap: 601's 18099, 18119, 18139 + 1400
		for (int t = 0; t < 10; t++)
		{
			add(food(fish[t]), 19559 + 2 * t);
			for (int i = 0; i < 3; i++)
			{
				add(food(dishes[i][t]), dishIds[i] + 2 * t);
			}
		}
		add(food(3), 2142); // COOKED_MEAT
		add(food(3), 315); // SHRIMPS
		add(food(3), 2140); // COOKED_CHICKEN
		add(food(5), 3228); // COOKED_RABBIT
		add(food(1), 319); // ANCHOVIES
		add(food(4), 325); // SARDINE
		add(food(3), 1861); // UGTHANKI_MEAT
		add(food(5), 347); // HERRING
		add(food(6), 355); // MACKEREL
		add(food(6), 9980); // ROAST_BIRD_MEAT
		add(range(food(5), food(7)), 3369); // THIN_SNAIL
		add(food(7), 333); // TROUT
		add(range(food(7), food(11)), 6297); // SPIDER_ON_STICK
		add(food(7), 6299); // SPIDER_ON_SHAFT
		add(food(7), 7223); // ROAST_RABBIT
		add(range(food(6), food(8)), 3371); // LEAN_SNAIL
		add(food(7), 339); // COD
		add(food(8), 351); // PIKE
		add(food(8), 9988); // ROAST_BEAST_MEAT
		add(food(2), 7521, 7523, 7524, 7525, 7526); // COOKED_CRAB_MEAT
		add(range(food(7), food(9)), 3373); // FAT_SNAIL
		add(food(9), 329); // SALMON
		add(range(food(6), food(10)), 3381); // SLIMY_EEL
		add(food(10), 361); // TUNA
		add(food(18), 3144); // COOKED_KARAMBWAN
		add(food(10), 2878); // COOKED_CHOMPY
		add(food(11), 10136); // RAINBOW_FISH
		add(range(food(8), food(12)), 5003); // CAVE_EEL
		add(food(12), 379); // LOBSTER
		add(food(15), 7568); // COOKED_JUBBLY
		add(food(13), 365); // BASS
		add(food(14), 373); // SWORDFISH
		add(food(11), 2149); // LAVA_EEL
		add(food(16), 7946); // MONKFISH
		add(food(20), 385); // SHARK
		add(food(21), 397); // SEA_TURTLE
		add(food(22), 391); // MANTA_RAY
		add(food(20), 16526); // CAVEFISH
		add(food(23), ROCKTAIL);
		add(food(9), 16747); // T_BONE_STEAK
		add(food(3), 3151); // KARAMBWANJI
		add(food(20), 7579); // STUFFED_SNAKE
		add(food(1), 13433); // CRAYFISH
		add(food(6), 4517); // GIANT_FROG_LEGS
		add(food(5), 2309); // BREAD
		add(food(6), 6961); // BAGUETTE
		add(food(6), 6962); // TRIANGLE_SANDWICH
		add(food(6), 6965); // SQUARE_SANDWICH
		add(food(2), 10962); // FROGBURGER
		add(food(19), 1883); // UGTHANKI_KEBAB
		add(food(5), 2325, 2333); // REDBERRY_PIE
		add(food(6), 2327, 2331); // MEAT_PIE
		add(food(7), 2323, 2335); // APPLE_PIE
		add(food(6), 7178, 7180); // GARDEN_PIE
		add(food(6), 7188, 7190); // FISH_PIE
		add(food(8), 7198, 7200); // ADMIRAL_PIE
		add(food(11), 7208, 7210); // WILD_PIE
		add(combo(food(11), energy(10)), 7218, 7220); // SUMMER_PIE
		add(food(11), 2003); // STEW
		add(food(11), 7479); // SPICY_STEW
		add(food(19), 2011); // CURRY
		add(food(11), 4016); // BANANA_STEW
		add(food(7), 2289, 2291); // PLAIN_PIZZA
		add(food(8), 2293, 2295); // MEAT_PIZZA
		add(food(9), 2297, 2299); // ANCHOVY_PIZZA
		add(food(11), 2301, 2303); // PINEAPPLE_PIZZA
		add(food(4), 1891, 1893, 1895); // CAKE
		add(food(5), 1897, 1899, 1901); // CHOCOLATE_CAKE
		add(food(11), 7530); // COOKED_FISHCAKE
		add(energy(50), 9475); // MINT_CAKE
		add(food(1), 1942); // POTATO
		add(food(4), 6701); // BAKED_POTATO
		add(food(2), 7072); // SPICY_SAUCE
		add(food(5), 7062); // CHILLI_CON_CARNE
		add(food(5), 7078); // SCRAMBLED_EGG
		add(food(8), 7064); // EGG_AND_TOMATO
		add(combo(food(1), percent(10)), 5988); // SWEET_CORN
		add(combo(food(1), percent(10)), 7088); // SWEETCORN_BOWL
		add(food(10), 7086); // CHOPPED_TUNA
		add(food(1), 1871); // CHOPPED_ONION
		add(food(7), 6703); // POTATO_WITH_BUTTER
		add(food(14), 7054); // CHILLI_POTATO
		add(food(5), 7084); // FRIED_ONIONS
		add(food(5), 7082); // FRIED_MUSHROOMS
		add(food(16), 6705); // POTATO_WITH_CHEESE
		add(food(11), 7056); // EGG_POTATO
		add(food(11), 7066); // MUSHROOMS_AND_ONIONS
		add(food(20), 7058); // MUSHROOM_POTATO
		add(food(13), 7068); // TUNA_AND_CORN
		add(food(22), 7060); // TUNA_POTATO
		add(food(1), 1957); // ONION
		add(food(1), 1965); // CABBAGE
		add(DRAYNOR_CABBAGE, 1967); // DRAYNOR_CABBAGE
		add(food(6), 12134, 12136, 12138); // EVIL_TURNIP
		add(food(2), 1969); // SPINACH_ROLL
		add(food(1), 2130); // POT_OF_CREAM
		add(food(2), 1985); // CHEESE
		add(food(4), 1977); // CHOCOLATEY_MILK
		add(food(2), 1963); // BANANA
		add(food(2), 3162); // SLICED_BANANA
		add(food(5), 7572); // RED_BANANA
		add(food(5), 7574); // SLICED_RED_BANANA
		add(food(2), 2108); // ORANGE
		add(food(2), 2110); // ORANGE_CHUNKS
		add(food(2), 2112); // ORANGE_SLICES
		add(combo(energy(5), food(8)), 5972); // PAPAYA_FRUIT
		add(food(2), 2116); // PINEAPPLE_CHUNKS
		add(food(2), 2118); // PINEAPPLE_RING
		add(food(2), 2126); // DWELLBERRIES
		add(prayer(1, 0), 247); // JANGERBERRIES
		add(combo(food(1), percent(6)), 5504); // STRAWBERRY
		add(food(2), 1982); // TOMATO
		add(percent(5), 5984); // WATERMELON_SLICE
		add(food(2), 2102); // LEMON
		add(food(2), 2104); // LEMON_CHUNKS
		add(food(2), 2106); // LEMON_SLICES
		add(food(2), 2120); // LIME
		add(food(2), 2122); // LIME_CHUNKS
		add(food(2), 2124); // LIME_SLICES
		add(food(8), 6883); // PEACH
		add(combo(range(energy(5), energy(10)), food(3)), 6469); // WHITE_TREE_FRUIT
		add(energy(30), 464); // STRANGE_FRUIT
		add(food(8), 2217); // TOAD_CRUNCHIES
		add(food(8), 2243); // PREMADE_TD_CRUNCH
		add(food(7), 2213); // SPICY_CRUNCHIES
		add(food(7), 2241); // PREMADE_SY_CRUNCH
		add(food(8), 2205); // WORM_CRUNCHIES
		add(food(8), 2237); // PREMADE_WM_CRUNC
		add(food(7), 2209); // CHOCCHIP_CRUNCHIES
		add(food(7), 2239); // PREMADE_CH_CRUNCH
		add(food(11), 2277); // FRUIT_BATTA
		add(food(11), 2225); // PREMADE_FRT_BATTA
		add(food(11), 2255); // TOAD_BATTA
		add(food(11), 2221); // PREMADE_TD_BATTA
		add(food(11), 2253); // WORM_BATTA
		add(food(11), 2219); // PREMADE_WM_BATTA
		add(food(11), 2281); // VEGETABLE_BATTA
		add(food(11), 2227); // PREMADE_VEG_BATTA
		add(food(11), 2259); // CHEESE_AND_TOMATOES_BATTA
		add(food(11), 2223); // PREMADE_CT_BATTA
		add(food(12), 2191); // WORM_HOLE
		add(food(12), 2233); // PREMADE_WORM_HOLE
		add(food(12), 2195); // VEG_BALL
		add(food(12), 2235); // PREMADE_VEG_BALL
		add(food(15), 2187); // TANGLED_TOADS_LEGS
		add(food(15), 2231); // PREMADE_TTL
		add(food(15), 2229); // PREMADE_CHOC_BOMB
		add(food(3), 2152); // TOAD_LEGS
		add(food(2), 2162); // KING_WORM
		add(food(15), 3801); // KEG_OF_BEER (KegOfBeerEffect)
		add(food(1), 1907, 5801, 5799, 5797, 5795, 5741, 5881, 5879, 5877, 5875); // the mind bombs (WizardsMindBombEffect, MatureWmbEffect)
		add(food(2), 1905); // ASGARNIAN_ALE
		add(food(2), 7744); // ASGARNIAN_ALE_POH
		add(food(1), 5751); // AXEMANS_FOLLY
		add(food(1), 5825, 5823, 5821, 5819); // AXEMANS_FOLLY_KEG
		add(food(2), 5753); // AXEMANS_FOLLY_M
		add(food(2), 5905, 5903, 5901, 5899); // AXEMANS_FOLLY_M_KEG
		add(food(1), 4627); // BANDITS_BREW
		add(food(1), 1917); // BEER
		add(food(1), 7740); // BEER_POH
		add(food(1), 5755); // CHEFS_DELIGHT
		add(food(1), 7754); // CHEFS_DELIGHT_POH
		add(food(1), 5833, 5831, 5829, 5827); // CHEFS_DELIGHT_KEG
		add(food(2), 5757); // CHEFS_DELIGHT_M
		add(food(2), 5913, 5911, 5909, 5907); // CHEFS_DELIGHT_M_KEG
		add(food(2), 5763); // CIDER
		add(food(2), 7752); // CIDER_POH
		add(food(2), 5849, 5847, 5845, 5843); // CIDER_KEG
		add(food(2), 5765); // MATURE_CIDER
		add(food(2), 5929, 5927, 5925, 5923); // CIDER_M_KEG
		add(food(1), 1911); // DRAGON_BITTER
		add(food(1), 7748); // DRAGON_BITTER_POH
		add(food(1), 5809, 5807, 5805, 5803); // DRAGON_BITTER_KEG
		add(food(2), 5745); // DRAGON_BITTER_M
		add(food(2), 5889, 5887, 5885, 5883); // DRAGON_BITTER_M_KEG
		add(food(1), 1913); // DWARVEN_STOUT
		add(food(1), 5777, 5775, 5773, 5771); // DWARVEN_STOUT_KEG
		add(food(1), 5747); // DWARVEN_STOUT_M
		add(food(1), 5857, 5855, 5853, 5851); // DWARVEN_STOUT_M_KEG
		add(food(1), 1909); // GREENMANS_ALE
		add(food(1), 7746); // GREENMANS_ALE_POH
		add(food(1), 5793, 5791, 5789, 5787); // GREENMANS_ALE_KEG
		add(food(1), 5743); // GREENMANS_ALE_M
		add(food(1), 5873, 5871, 5869, 5867); // GREENMANS_ALE_M_KEG
		add(food(5), 2955); // MOONLIGHT_MEAD
		add(food(5), 5817, 5815, 5813, 5811); // MOONLIGHT_MEAD_KEG
		add(food(4), 5749); // MOONLIGHT_MEAD_M
		add(food(4), 5897, 5895, 5893, 5891); // MOONLIGHT_MEAD_M_KEG
		add(food(1), 5759); // SLAYERS_RESPITE
		add(food(1), 5841, 5839, 5837, 5835); // SLAYERS_RESPITE_KEG
		add(food(1), 5761); // SLAYERS_RESPITE_M
		add(food(9), 2084); // FRUIT_BLAST
		add(food(9), 2034); // PREMADE_FR_BLAST
		add(food(9), 9514); // CRAFTED_FR_BLAST
		add(food(9), 2048); // PINEAPPLE_PUNCH
		add(food(9), 2036); // PREMADE_P_PUNCH
		add(food(9), 9512); // CRAFTED_P_PUNCH
		add(food(5), 2054); // WIZARD_BLIZZARD
		add(food(5), 2040); // PREMADE_WIZ_BLZD
		add(food(5), 9508); // CRAFTED_WIZ_BLZD
		add(food(5), 2080); // SHORT_GREEN_GUY
		add(food(5), 2038); // PREMADE_SGG
		add(food(5), 9510); // CRAFTED_SGG
		add(food(5), 2092); // DRUNK_DRAGON
		add(food(5), 2032); // PREMADE_DR_DRAGON
		add(food(5), 9516); // CRAFTED_DR_DRAGON
		add(food(5), 2074); // CHOC_SATURDAY
		add(food(5), 2030); // PREMADE_CHOC_SDY
		add(food(5), 9518); // CRAFTED_CHOC_SDY
		add(food(6), 2064); // BLURBERRY_SPECIAL
		add(food(6), 2028); // PREMADE_BLURB_SP
		add(food(6), 9520); // CRAFTED_BLURB_SP
		add(food(5), 431); // KARAMJAN_RUM
		add(food(2), 2015); // VODKA
		add(range(food(3), food(4)), 2019); // GIN
		add(food(5), 2021); // BRANDY
		add(food(5), 2017); // WHISKY
		add(food(14), 7919); // BOTTLE_OF_WINE
		add(food(11), 1993); // JUG_OF_WINE
		add(food(7), 1989); // HALF_FULL_WINE_JUG
		add(food(3), 712, 1978); // CUP_OF_TEA
		add(food(1), 4237); // NETTLE_WATER
		add(combo(food(3), energy(10)), 4242); // CUP_OF_TEA_NETTLE
		add(combo(food(3), energy(10)), 4243); // CUP_OF_TEA_MILKY_NETTLE
		add(combo(food(3), energy(10)), 4245); // CUP_OF_TEA_NETTLE_PORCELAIN
		add(combo(food(3), energy(10)), 4246); // CUP_OF_TEA_MILKY_NETTLE_PORCELAIN
		add(combo(food(3), energy(10)), 4239); // NETTLE_TEA
		add(combo(food(3), energy(10)), 4240); // NETTLE_TEA_MILKY
		add(food(3), 1973); // CHOCOLATE_BAR
		add(combo(energy(10), range(food(1), food(3))), 10476); // PURPLE_SWEETS_STACKABLE
		add(food(10), 7934); // FIELD_RATION
		add(food(6), 6963); // ROLL
		add(food(5), 7573); // TCHIKI_MONKEY_NUTS
		add(food(5), 7575); // TCHIKI_MONKEY_PASTE
		add(food(14), 2343); // OOMLIE_WRAP
		add(food(3), 11324); // ROE
		add(food(5), 11326); // CAVIAR
		add(food(1), 2128); // EQUA_LEAVES
		add(food(7), 6794); // CHOC_ICE
		add(food(4), 403); // EDIBLE_SEAWEED
		add(range(food(3), food(7)), 5004); // FROG_SPAWN
		add(food(14), 1959); // PUMPKIN
		add(food(14), 1961); // EASTER_EGG
		add(brew(2, .15), 6685, 6687, 6689, 6691); // SARA_BREW
		add(energy(10), 3008, 3010, 3012, 3014); // ENERGY
		add(prayer(7, 0.25), 2434, 139, 141, 143); // PRAYER
		add(restorePrayer(8, 0.25), 3024, 3026, 3028, 3030); // SUPER_RESTO
		add(prayer(0.0, 0.10, true), 2450, 189, 191, 193); // ZAMMY_BREW
		add(combo(energy(5), food(5)), 4417, 4419, 4421, 4423); // GUTH_REST
		add(restorePrayer(8, 0.25), 10925, 10927, 10929, 10931); // SANFEW
		add(energy(20), 3016, 3018, 3020, 3022); // SUPER_ENERGY
		add(combo(prayer(7, 0.25), food(6)), 11465, 11467); // PRAYERMIX
		add(food(3), 11429, 11431); // ATT_MIX
		add(food(3), 11433, 11435); // ANTIP_MIX
		add(food(3), 11437, 11439); // RELIC_MIX
		add(food(3), 11443, 11441); // STR_MIX
		add(food(3), 11449, 11451); // RESTO_MIX
		add(combo(prayer(8, 0.25), food(6)), 11493, 11495); // SUPER_RESTO_MIX
		add(combo(energy(10), food(3)), 11453, 11455); // ENERGY_MIX
		add(food(6), 11457, 11459); // DEF_MIX
		add(food(6), 11461, 11463); // AGIL_MIX
		add(food(6), 11445, 11447); // COMBAT_MIX
		add(food(6), 11469, 11471); // SUPER_ATT_MIX
		add(food(6), 11477, 11479); // FISH_MIX
		add(combo(energy(20), food(6)), 11481, 11483); // SUPER_ENERGY_MIX
		add(food(6), 11517, 11519); // HUNTING_MIX
		add(food(6), 11485, 11487); // SUPER_STR_MIX
		add(food(6), 11501, 11503); // ANTIDOTE_PLUS_MIX
		add(food(6), 11473, 11475); // ANTIP_SUPERMIX
		add(food(6), 11505, 11507); // ANTIFIRE_MIX
		add(food(6), 11489, 11491); // MAGIC_ESS_MIX
		add(food(6), 11497, 11499); // SUPER_DEF_MIX
		add(food(6), 11509, 11511); // RANGING_MIX
		add(food(6), 11513, 11515); // MAGIC_MIX
		add(prayer(7, 0.345), 16520, 16521, 16522, 16523); // SUPER_PRAYER
		add(prayer(7, 0.25), 14207, 14209, 14211, 14213, 14215); // SC_PRAYER
		add(energy(20), 14217, 14219, 14221, 14223, 14225); // SC_ENERGY
	}
}
