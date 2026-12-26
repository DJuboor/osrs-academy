package net.runelite.client.plugins.skillingtask;

import java.util.Locale;
import lombok.Getter;

/**
 * academy: what a skilling task takes, the server's content.skill.Need in the same order: the name on the panel, and the
 * names of the items that do ("*" at the front: any name ending so, which takes in every metal of pickaxe).
 */
enum Need
{
	PICKAXE("Pickaxe", "*pickaxe", "*adze"),
	AXE("Axe", "* axe", "* hatchet", "*adze"),
	SMALL_NET("Small fishing net", "small fishing net"),
	ROD("Fishing rod", "fishing rod"),
	BAIT("Fishing bait", "fishing bait"),
	FLY_ROD("Fly fishing rod", "fly fishing rod"),
	FEATHERS("Feathers", "feather"),
	HARPOON("Harpoon", "*harpoon"),
	LOBSTER_POT("Lobster pot", "lobster pot"),
	BIG_NET("Big fishing net", "big fishing net"),
	BIRD_SNARE("Bird snare", "bird snare"),
	BOX_TRAP("Box trap", "box trap"),
	ROPE("Rope", "rope"),
	KNIFE("Knife", "knife", "*clay knife"),
	RAKE("Rake", "rake"),
	DIBBER("Seed dibber", "seed dibber"),
	SPADE("Spade", "spade"),
	ESSENCE("Rune or pure essence", "rune essence", "pure essence"),
	PURE_ESSENCE("Pure essence", "pure essence"),
	GREEGREE("Ninja greegree"),
	TINDERBOX("Tinderbox", "tinderbox"),
	HAMMER("Hammer, for the anvil", "hammer", "*clay hammer"),
	POTATO_SEEDS("Potato seeds", "potato seed"),
	ONION_SEEDS("Onion seeds", "onion seed"),
	CABBAGE_SEEDS("Cabbage seeds", "cabbage seed"),
	GUAM_SEEDS("Guam seeds", "guam seed"),
	TOMATO_SEEDS("Tomato seeds", "tomato seed"),
	MARRENTILL_SEEDS("Marrentill seeds", "marrentill seed"),
	TARROMIN_SEEDS("Tarromin seeds", "tarromin seed"),
	SWEETCORN_SEEDS("Sweetcorn seeds", "sweetcorn seed"),
	HARRALANDER_SEEDS("Harralander seeds", "harralander seed"),
	STRAWBERRY_SEEDS("Strawberry seeds", "strawberry seed"),
	RANARR_SEEDS("Ranarr seeds", "ranarr seed"),
	TOADFLAX_SEEDS("Toadflax seeds", "toadflax seed"),
	IRIT_SEEDS("Irit seeds", "irit seed"),
	WATERMELON_SEEDS("Watermelon seeds", "watermelon seed"),
	AVANTOE_SEEDS("Avantoe seeds", "avantoe seed"),
	KWUARM_SEEDS("Kwuarm seeds", "kwuarm seed"),
	SNAPDRAGON_SEEDS("Snapdragon seeds", "snapdragon seed"),
	CADANTINE_SEEDS("Cadantine seeds", "cadantine seed"),
	LANTADYME_SEEDS("Lantadyme seeds", "lantadyme seed"),
	DWARF_WEED_SEEDS("Dwarf weed seeds", "dwarf weed seed"),
	TORSTOL_SEEDS("Torstol seeds", "torstol seed"),
	AIR_TALISMAN("Air talisman or tiara", "air talisman", "air tiara", "air talisman staff", "omni-talisman staff", "omni-tiara"),
	MIND_TALISMAN("Mind talisman or tiara", "mind talisman", "mind tiara", "mind talisman staff", "omni-talisman staff", "omni-tiara"),
	WATER_TALISMAN("Water talisman or tiara", "water talisman", "water tiara", "water talisman staff", "omni-talisman staff", "omni-tiara"),
	EARTH_TALISMAN("Earth talisman or tiara", "earth talisman", "earth tiara", "earth talisman staff", "omni-talisman staff", "omni-tiara"),
	FIRE_TALISMAN("Fire talisman or tiara", "fire talisman", "fire tiara", "fire talisman staff", "omni-talisman staff", "omni-tiara"),
	BODY_TALISMAN("Body talisman or tiara", "body talisman", "body tiara", "body talisman staff", "omni-talisman staff", "omni-tiara"),
	COSMIC_TALISMAN("Cosmic talisman or tiara", "cosmic talisman", "cosmic tiara", "cosmic talisman staff", "omni-talisman staff", "omni-tiara"),
	CHAOS_TALISMAN("Chaos talisman or tiara", "chaos talisman", "chaos tiara", "chaos talisman staff", "omni-talisman staff", "omni-tiara"),
	NATURE_TALISMAN("Nature talisman or tiara", "nature talisman", "nature tiara", "nature talisman staff", "omni-talisman staff", "omni-tiara"),
	LAW_TALISMAN("Law talisman or tiara", "law talisman", "law tiara", "law talisman staff", "omni-talisman staff", "omni-tiara"),
	DEATH_TALISMAN("Death talisman or tiara", "death talisman", "death tiara", "death talisman staff", "omni-talisman staff", "omni-tiara"),
	LOGS("Logs", "logs"),
	OAK_LOGS("Oak logs", "oak logs"),
	WILLOW_LOGS("Willow logs", "willow logs"),
	TEAK_LOGS("Teak logs", "teak logs"),
	MAPLE_LOGS("Maple logs", "maple logs"),
	MAHOGANY_LOGS("Mahogany logs", "mahogany logs"),
	YEW_LOGS("Yew logs", "yew logs"),
	MAGIC_LOGS("Magic logs", "magic logs"),
	RAW_SHRIMPS("Raw shrimps", "raw shrimps"),
	RAW_SARDINE("Raw sardines", "raw sardine"),
	RAW_HERRING("Raw herring", "raw herring"),
	RAW_TROUT("Raw trout", "raw trout"),
	RAW_PIKE("Raw pike", "raw pike"),
	RAW_SALMON("Raw salmon", "raw salmon"),
	RAW_TUNA("Raw tuna", "raw tuna"),
	RAW_LOBSTER("Raw lobsters", "raw lobster"),
	RAW_BASS("Raw bass", "raw bass"),
	RAW_SWORDFISH("Raw swordfish", "raw swordfish"),
	RAW_MONKFISH("Raw monkfish", "raw monkfish"),
	RAW_SHARK("Raw sharks", "raw shark"),
	BRONZE_METAL("Copper and tin ore, or bronze bars", "copper ore", "tin ore", "bronze bar"),
	IRON_METAL("Iron ore or bars", "iron ore", "iron bar"),
	SILVER_METAL("Silver ore", "silver ore"),
	STEEL_METAL("Iron ore and coal, or steel bars", "iron ore", "steel bar"),
	GOLD_METAL("Gold ore", "gold ore"),
	MITHRIL_METAL("Mithril ore and coal, or bars", "mithril ore", "mithril bar"),
	ADAMANT_METAL("Adamantite ore and coal, or bars", "adamantite ore", "adamantite bar"),
	RUNE_METAL("Runite ore and coal, or bars", "runite ore", "runite bar");

	@Getter
	private final String label;
	@Getter
	private final String[] names;

	Need(String label, String... names)
	{
		this.label = label;
		this.names = names;
	}

	boolean takes(String itemName)
	{
		String item = itemName.toLowerCase(Locale.ROOT);
		for (String name : names)
		{
			if (name.startsWith("*") ? item.endsWith(name.substring(1)) : item.equals(name))
			{
				return true;
			}
		}
		return false;
	}
}
