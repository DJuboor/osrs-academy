package net.runelite.client.plugins.skillingtask;

import java.util.List;
import lombok.Getter;

/**
 * academy: the Skilling master's targets (the server's content.skill.Target), in its order: the task varp holds a target's
 * ordinal, so the order here is the world's and never sorted. Each has its task's words, an item for its picture, and the
 * place and needs of the server's content.skill.SkillingGuide.
 */
@Getter
enum SkillingTarget
{
	COPPER_ORE("Mine copper ore", 436, "South-east of Varrock, or north of the Wizards' Guild", Need.PICKAXE),
	TIN_ORE("Mine tin ore", 438, "South-east of Varrock, or north of the Wizards' Guild", Need.PICKAXE),
	IRON_ORE("Mine iron ore", 440, "South-east of Varrock, or the Dwarven Mine", Need.PICKAXE),
	SILVER_ORE("Mine silver ore", 442, "The Crafting Guild, or the Rimmington mine", Need.PICKAXE),
	PURE_ESSENCE("Mine pure essence", 7936, "The essence mine: ask Aubury in Varrock", Need.PICKAXE),
	COAL("Mine coal", 453, "North of the Wizards' Guild, or the Dwarven Mine", Need.PICKAXE),
	GOLD_ORE("Mine gold ore", 444, "The Crafting Guild, or the Rimmington mine", Need.PICKAXE),
	MITHRIL_ORE("Mine mithril ore", 447, "North of the Wizards' Guild, or the Mining Guild", Need.PICKAXE),
	ADAMANTITE_ORE("Mine adamantite ore", 449, "The mine in the west of Lumbridge Swamp", Need.PICKAXE),
	RUNITE_ORE("Mine runite ore", 451, "North-east of Neitiznot, or the Heroes' Guild", Need.PICKAXE),
	LOGS("Cut logs", 1511, "Any plain tree, such as those by the Grand Exchange", Need.AXE),
	OAK_LOGS("Cut oak logs", 1521, "The Tree Gnome Stronghold, or Draynor Village", Need.AXE),
	WILLOW_LOGS("Cut willow logs", 1519, "Draynor Village, or north-west of Seers' Village", Need.AXE),
	TEAK_LOGS("Cut teak logs", 6333, "West of Etceteria, or the Kharazi Jungle", Need.AXE),
	MAPLE_LOGS("Cut maple logs", 1517, "Seers' Village, south of the bank", Need.AXE),
	MAHOGANY_LOGS("Cut mahogany logs", 6332, "West of Etceteria, or the Kharazi Jungle", Need.AXE),
	YEW_LOGS("Cut yew logs", 1515, "Edgeville, or the Tree Gnome Stronghold", Need.AXE),
	MAGIC_LOGS("Cut magic logs", 1513, "South of Seers' Village, or the Tree Gnome Stronghold", Need.AXE),
	SHRIMPS("Catch raw shrimps", 317, "South of Al Kharid, Draynor Village or Catherby", Need.SMALL_NET),
	SARDINES("Catch raw sardines", 327, "South of Al Kharid, Draynor Village or Catherby", Need.ROD, Need.BAIT),
	HERRING("Catch raw herring", 345, "South of Al Kharid, Draynor Village or Catherby", Need.ROD, Need.BAIT),
	ANCHOVIES("Catch raw anchovies", 321, "South of Al Kharid, Draynor Village or Catherby", Need.SMALL_NET),
	TROUT("Catch raw trout", 335, "Lumbridge, Barbarian Village or Shilo Village", Need.FLY_ROD, Need.FEATHERS),
	PIKE("Catch raw pike", 349, "Lumbridge, Barbarian Village or Shilo Village", Need.ROD, Need.BAIT),
	SALMON("Catch raw salmon", 331, "Lumbridge, Barbarian Village or Shilo Village", Need.FLY_ROD, Need.FEATHERS),
	TUNA("Catch raw tuna", 359, "Catherby, or the Fishing Guild", Need.HARPOON),
	LOBSTERS("Catch raw lobsters", 377, "Catherby, or the Fishing Guild", Need.LOBSTER_POT),
	BASS("Catch raw bass", 363, "Catherby, or the Fishing Guild", Need.BIG_NET),
	SWORDFISH("Catch raw swordfish", 371, "Catherby, or the Fishing Guild", Need.HARPOON),
	MONKFISH("Catch raw monkfish", 7944, "The Piscatoris Fishing Colony", Need.SMALL_NET),
	SHARKS("Catch raw sharks", 383, "Catherby, or the Fishing Guild", Need.HARPOON),
	CRIMSON_SWIFTS("Catch crimson swifts", 10088, "The Feldip Hills", Need.BIRD_SNARE),
	GOLDEN_WARBLERS("Catch golden warblers", 10090, "By the River Elid, in the desert", Need.BIRD_SNARE),
	COPPER_LONGTAILS("Catch copper longtails", 10091, "The Piscatoris hunter area", Need.BIRD_SNARE),
	CERULEAN_TWITCHES("Catch cerulean twitches", 10089, "The snowy hunter area by Rellekka", Need.BIRD_SNARE),
	TROPICAL_WAGTAILS("Catch tropical wagtails", 10087, "The Feldip Hills", Need.BIRD_SNARE),
	WILD_KEBBITS("Catch wild kebbits", 10113, "The Piscatoris hunter area", Need.KNIFE),
	FERRETS("Catch ferrets", 10092, "The woods by Eagles' Peak", Need.BOX_TRAP),
	SWAMP_LIZARDS("Catch swamp lizards", 10149, "The swamp south-east of Canifis", Need.SMALL_NET, Need.ROPE),
	BARB_TAILED_KEBBITS("Catch barb-tailed kebbits", 10129, "The Feldip Hills", Need.KNIFE),
	PRICKLY_KEBBITS("Catch prickly kebbits", 10105, "The Piscatoris hunter area", Need.KNIFE),
	ORANGE_SALAMANDERS("Catch orange salamanders", 10146, "By the River Elid, in the desert", Need.SMALL_NET, Need.ROPE),
	SABRE_TOOTHED_KEBBITS("Catch sabre-toothed kebbits", 10109, "The snowy hunter area by Rellekka", Need.KNIFE),
	CHINCHOMPAS("Catch chinchompas", 10033, "The Piscatoris hunter area", Need.BOX_TRAP),
	RED_SALAMANDERS("Catch red salamanders", 10147, "The Ourania hunter area, north of the Observatory", Need.SMALL_NET, Need.ROPE),
	RED_CHINCHOMPAS("Catch carnivorous chinchompas", 10034, "The Feldip Hills", Need.BOX_TRAP),
	BLACK_SALAMANDERS("Catch black salamanders", 10148, "The Wilderness, east of the Boneyard (level 19)", Need.SMALL_NET, Need.ROPE),
	POTATOES("Harvest potatoes", 1942, "Allotments: Falador, Catherby, Ardougne, Port Phasmatys", Need.POTATO_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	ONIONS("Harvest onions", 1957, "Allotments: Falador, Catherby, Ardougne, Port Phasmatys", Need.ONION_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	CABBAGES("Harvest cabbages", 1965, "Allotments: Falador, Catherby, Ardougne, Port Phasmatys", Need.CABBAGE_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	GUAM("Harvest grimy guam", 199, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.GUAM_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	TOMATOES("Harvest tomatoes", 1982, "Allotments: Falador, Catherby, Ardougne, Port Phasmatys", Need.TOMATO_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	MARRENTILL("Harvest grimy marrentill", 201, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.MARRENTILL_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	TARROMIN("Harvest grimy tarromin", 203, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.TARROMIN_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	SWEETCORN("Harvest sweetcorn", 5986, "Allotments: Falador, Catherby, Ardougne, Port Phasmatys", Need.SWEETCORN_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	HARRALANDER("Harvest grimy harralander", 205, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.HARRALANDER_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	STRAWBERRIES("Harvest strawberries", 5504, "Allotments: Falador, Catherby, Ardougne, Port Phasmatys", Need.STRAWBERRY_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	RANARR("Harvest grimy ranarr", 207, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.RANARR_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	TOADFLAX("Harvest grimy toadflax", 3049, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.TOADFLAX_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	IRIT("Harvest grimy irit", 209, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.IRIT_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	WATERMELONS("Harvest watermelons", 5982, "Allotments: Falador, Catherby, Ardougne, Port Phasmatys", Need.WATERMELON_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	AVANTOE("Harvest grimy avantoe", 211, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.AVANTOE_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	KWUARM("Harvest grimy kwuarm", 213, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.KWUARM_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	SNAPDRAGON("Harvest grimy snapdragon", 3051, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.SNAPDRAGON_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	CADANTINE("Harvest grimy cadantine", 215, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.CADANTINE_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	LANTADYME("Harvest grimy lantadyme", 2485, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.LANTADYME_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	DWARF_WEED("Harvest grimy dwarf weed", 217, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.DWARF_WEED_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	TORSTOL("Harvest grimy torstol", 219, "Herb patches: Falador, Catherby, Ardougne, Port Phasmatys", Need.TORSTOL_SEEDS, Need.RAKE, Need.DIBBER, Need.SPADE),
	MEN("Pickpocket men or women", 1523, "Lumbridge, Edgeville or Varrock"),
	FARMERS("Pickpocket farmers", 1523, "Lumbridge, Draynor Village or Taverley"),
	HAM_MEMBERS("Pickpocket H.A.M. members", 1523, "The H.A.M. hideout, west of Lumbridge"),
	WARRIORS("Pickpocket warriors", 1523, "The Al Kharid palace, or East Ardougne"),
	ROGUES("Pickpocket rogues", 1523, "The Rogues' Castle, deep in the Wilderness"),
	MASTER_FARMERS("Pickpocket master farmers", 1523, "Draynor Village's market"),
	GUARDS("Pickpocket guards", 1523, "Falador or Varrock"),
	KNIGHTS("Pickpocket Knights of Ardougne", 1523, "East Ardougne's market"),
	WATCHMEN("Pickpocket Yanille watchmen", 1523, "Yanille"),
	PALADINS("Pickpocket paladins", 1523, "East Ardougne"),
	GNOMES("Pickpocket gnomes", 1523, "The Tree Gnome Stronghold"),
	HEROES("Pickpocket heroes", 1523, "East Ardougne"),
	BAKERS_STALLS("Steal from baker's stalls", 1891, "East Ardougne's market, or Keldagrim"),
	TEA_STALLS("Steal from tea stalls", 1978, "Varrock, by the south-east gate"),
	SILK_STALLS("Steal from silk stalls", 950, "East Ardougne's market, or Keldagrim"),
	FUR_STALLS("Steal from fur stalls", 958, "East Ardougne's market, or Rellekka"),
	FISH_STALLS("Steal from fish stalls", 331, "Rellekka, Miscellania or Etceteria"),
	SILVER_STALLS("Steal from silver stalls", 442, "East Ardougne's market"),
	SPICE_STALLS("Steal from spice stalls", 2007, "East Ardougne's market"),
	GEM_STALLS("Steal from gem stalls", 1623, "East Ardougne's market"),
	AIR_RUNES("Craft air runes", 556, "The air altar, south of Falador", Need.ESSENCE, Need.AIR_TALISMAN),
	MIND_RUNES("Craft mind runes", 558, "The mind altar, north of Falador, by Goblin Village", Need.ESSENCE, Need.MIND_TALISMAN),
	WATER_RUNES("Craft water runes", 555, "The water altar, in Lumbridge Swamp", Need.ESSENCE, Need.WATER_TALISMAN),
	EARTH_RUNES("Craft earth runes", 557, "The earth altar, north-east of Varrock", Need.ESSENCE, Need.EARTH_TALISMAN),
	FIRE_RUNES("Craft fire runes", 554, "The fire altar, north of Al Kharid", Need.ESSENCE, Need.FIRE_TALISMAN),
	BODY_RUNES("Craft body runes", 559, "The body altar, west of Barbarian Village", Need.ESSENCE, Need.BODY_TALISMAN),
	COSMIC_RUNES("Craft cosmic runes", 564, "The cosmic altar, in Zanaris", Need.PURE_ESSENCE, Need.COSMIC_TALISMAN),
	CHAOS_RUNES("Craft chaos runes", 562, "The chaos altar, in the Wilderness, or by the Abyss", Need.PURE_ESSENCE, Need.CHAOS_TALISMAN),
	ASTRAL_RUNES("Craft astral runes", 9075, "The astral altar, on Lunar Isle", Need.PURE_ESSENCE),
	NATURE_RUNES("Craft nature runes", 561, "The nature altar, on Karamja, north of Shilo Village", Need.PURE_ESSENCE, Need.NATURE_TALISMAN),
	LAW_RUNES("Craft law runes", 563, "The law altar, on Entrana", Need.PURE_ESSENCE, Need.LAW_TALISMAN),
	DEATH_RUNES("Craft death runes", 560, "The death altar, in the Temple of Light, or by the Abyss", Need.PURE_ESSENCE, Need.DEATH_TALISMAN),
	GNOME_LAPS("Run laps of the Gnome Stronghold course", 88, "The Tree Gnome Stronghold"),
	PYRAMID_LAPS("Run laps of the Agility Pyramid", 6970, "The desert, north-east of Sophanem"),
	BARBARIAN_LAPS("Run laps of the Barbarian Outpost course", 88, "The Barbarian Outpost, north-west of Ardougne"),
	APE_ATOLL_LAPS("Run laps of the Ape Atoll course", 88, "Ape Atoll", Need.GREEGREE),
	WILDERNESS_LAPS("Run laps of the Wilderness course", 88, "The Wilderness, level 50 and up"),
	BURN_LOGS("Burn logs", 1511, "Anywhere you can light a fire", Need.LOGS, Need.TINDERBOX),
	BURN_OAK("Burn oak logs", 1521, "Anywhere you can light a fire", Need.OAK_LOGS, Need.TINDERBOX),
	BURN_WILLOW("Burn willow logs", 1519, "Anywhere you can light a fire", Need.WILLOW_LOGS, Need.TINDERBOX),
	BURN_TEAK("Burn teak logs", 6333, "Anywhere you can light a fire", Need.TEAK_LOGS, Need.TINDERBOX),
	BURN_MAPLE("Burn maple logs", 1517, "Anywhere you can light a fire", Need.MAPLE_LOGS, Need.TINDERBOX),
	BURN_MAHOGANY("Burn mahogany logs", 6332, "Anywhere you can light a fire", Need.MAHOGANY_LOGS, Need.TINDERBOX),
	BURN_YEW("Burn yew logs", 1515, "Anywhere you can light a fire", Need.YEW_LOGS, Need.TINDERBOX),
	BURN_MAGIC("Burn magic logs", 1513, "Anywhere you can light a fire", Need.MAGIC_LOGS, Need.TINDERBOX),
	COOK_SHRIMPS("Cook shrimps", 315, "The range in Catherby, or any range or fire", Need.RAW_SHRIMPS),
	COOK_SARDINES("Cook sardines", 325, "The range in Catherby, or any range or fire", Need.RAW_SARDINE),
	COOK_HERRING("Cook herring", 347, "The range in Catherby, or any range or fire", Need.RAW_HERRING),
	COOK_TROUT("Cook trout", 333, "The range in Catherby, or any range or fire", Need.RAW_TROUT),
	COOK_PIKE("Cook pike", 351, "The range in Catherby, or any range or fire", Need.RAW_PIKE),
	COOK_SALMON("Cook salmon", 329, "The range in Catherby, or any range or fire", Need.RAW_SALMON),
	COOK_TUNA("Cook tuna", 361, "The range in Catherby, or any range or fire", Need.RAW_TUNA),
	COOK_LOBSTERS("Cook lobsters", 379, "The range in Catherby, or any range or fire", Need.RAW_LOBSTER),
	COOK_BASS("Cook bass", 365, "The range in Catherby, or any range or fire", Need.RAW_BASS),
	COOK_SWORDFISH("Cook swordfish", 373, "The range in Catherby, or any range or fire", Need.RAW_SWORDFISH),
	COOK_MONKFISH("Cook monkfish", 7946, "The range in Catherby, or any range or fire", Need.RAW_MONKFISH),
	COOK_SHARKS("Cook sharks", 385, "The range in Catherby, or any range or fire", Need.RAW_SHARK),
	BRONZE("Smelt or smith bronze bars or items", 2349, "Edgeville's furnace, or the anvils in west Varrock", Need.BRONZE_METAL, Need.HAMMER),
	IRON("Smelt or smith iron bars or items", 2351, "Edgeville's furnace, or the anvils in west Varrock", Need.IRON_METAL, Need.HAMMER),
	SILVER("Smelt or smith silver bars", 2355, "Edgeville's furnace", Need.SILVER_METAL),
	STEEL("Smelt or smith steel bars or items", 2353, "Edgeville's furnace, or the anvils in west Varrock", Need.STEEL_METAL, Need.HAMMER),
	GOLD("Smelt or smith gold bars", 2357, "Edgeville's furnace", Need.GOLD_METAL),
	MITHRIL("Smelt or smith mithril bars or items", 2359, "Edgeville's furnace, or the anvils in west Varrock", Need.MITHRIL_METAL, Need.HAMMER),
	ADAMANT("Smelt or smith adamant bars or items", 2361, "Edgeville's furnace, or the anvils in west Varrock", Need.ADAMANT_METAL, Need.HAMMER),
	RUNE("Smelt or smith rune bars or items", 2363, "Edgeville's furnace, or the anvils in west Varrock", Need.RUNE_METAL, Need.HAMMER);

	private final String title;
	private final int icon;
	private final String where;
	private final List<Need> needs;

	SkillingTarget(String title, int icon, String where, Need... needs)
	{
		this.title = title;
		this.icon = icon;
		this.where = where;
		this.needs = List.of(needs);
	}

	/** The target the world's number stands for (its ordinal plus one), or null for none or one this client doesn't know. */
	static SkillingTarget of(int number)
	{
		SkillingTarget[] all = values();
		return number >= 1 && number <= all.length ? all[number - 1] : null;
	}
}
