package content.area.draynor

import content.data.Quests
import content.quest.recipefordisaster.Guest
import core.api.isQuestComplete
import core.game.container.Container
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * The quest leftovers the Wise Old Man takes off a player's hands (OSRS Wiki, "Wise Old Man/Recycling Centre"; the few that
 * list lacks are from the RuneScape Wiki's "Wise Old Man/Item cleanup"). An item is here only if nothing at all wants it once
 * the quests named with it are done. Whatever is in doubt stays with the player, even where OSRS takes it:
 * - what is worn, traded, stored in a house's bookcase or costume room, or kept on the steel key ring;
 * - what Rag and Bone Man asks for, and what a later quest may ask for: the shapes and Hazelmere's book of The Eyes of
 *   Glouphrie, the staff of Armadyl, both commorbs;
 * - keys and passes for a door that still asks for them, such as Melzar's coloured keys, Olaf's keys and the KGP ID card;
 * - what makes something a second time: the enchanted bar, lunar ore and suqah leather, the slashed book, the monkey corpse;
 * - what can still be handed in (the rusty casket, the dig site's nuggets and stone tablet), rubbed, eaten or drunk.
 * WiseOldManJunkTest reads the code for new uses of these items: an item it finds one for comes off, or waits for that quest too.
 */
object QuestJunk {
    /** The quests that must all be done before an item is junk, by item. */
    val AFTER = LinkedHashMap<Int, List<Quests>>()

    private fun after(quest: Quests, vararg items: Int) = items.forEach { AFTER[it] = listOf(quest) }
    private fun after(quest: Quests, later: Quests, vararg items: Int) = items.forEach { AFTER[it] = listOf(quest, later) }

    init {
        after(Quests.BLACK_KNIGHTS_FORTRESS, Items.DOSSIER_9589, Items.BROKEN_CAULDRON_9591)
        after(Quests.DEMON_SLAYER, Items.SILVERLIGHT_KEY_2399, Items.SILVERLIGHT_KEY_2400, Items.SILVERLIGHT_KEY_2401)
        after(Quests.DRAGON_SLAYER, Items.MAP_PART_1535, Items.MAP_PART_1536, Items.MAP_PART_1537, Items.CRANDOR_MAP_1538)
        after(Quests.ERNEST_THE_CHICKEN, Items.PRESSURE_GAUGE_271, Items.POISONED_FISH_FOOD_274, Items.RUBBER_TUBE_276, Items.OIL_CAN_277)
        after(Quests.THE_KNIGHTS_SWORD, Items.PORTRAIT_666)
        after(Quests.PIRATES_TREASURE, Items.CHEST_KEY_432, Items.PIRATE_MESSAGE_433)
        after(Quests.PRINCE_ALI_RESCUE, Items.BRONZE_KEY_2418, Items.KEY_PRINT_2423, Items.PASTE_2424)
        after(Quests.ROMEO_JULIET, Items.MESSAGE_755, Items.CADAVA_POTION_756)
        after(Quests.RUNE_MYSTERIES, Items.RESEARCH_PACKAGE_290)
        after(Quests.SHIELD_OF_ARRAV, Items.INTEL_REPORT_761, Items.BROKEN_SHIELD_763, Items.BROKEN_SHIELD_765, Items.CERTIFICATE_769)
        after(Quests.WITCHS_POTION, Items.RATS_TAIL_300)
        after(Quests.ANIMAL_MAGNETISM,
            Items.BAR_MAGNET_10489, Items.UNDEAD_TWIGS_10490, Items.RESEARCH_NOTES_10492, Items.TRANSLATED_NOTES_10493, Items.A_PATTERN_10494,
            Items.A_CONTAINER_10495)
        after(Quests.BETWEEN_A_ROCK,
            Items.BOOK_PAGE_1_4569, Items.BOOK_PAGE_2_4570, Items.BOOK_PAGE_3_4571, Items.PAGES_4572, Items.PAGES_4573, Items.BASE_SCHEMATICS_4574,
            Items.SCHEMATIC_4575, Items.SCHEMATICS_4576, Items.SCHEMATICS_4577, Items.SCHEMATIC_4578)
        after(Quests.BIOHAZARD,
            Items.ETHENEA_415, Items.LIQUID_HONEY_416, Items.SULPHURIC_BROLINE_417, Items.PLAGUE_SAMPLE_418, Items.TOUCH_PAPER_419,
            Items.DISTILLATOR_420, Items.BIRD_FEED_422)
        after(Quests.BIOHAZARD, Quests.ONE_SMALL_FAVOUR, Items.PIGEON_CAGE_424, Items.PIGEON_CAGE_425)
        after(Quests.CABIN_FEVER,
            Items.GUNPOWDER_7108, Items.FUSE_7109, Items.CANISTER_7118, Items.CANNON_BALL_7119, Items.RAMROD_7120, Items.CANNON_BARREL_7145,
            Items.BROKEN_CANNON_7146, Items.REPAIR_PLANK_7148, Items.CANISTER_7149, Items.TACKS_7150)
        after(Quests.CLOCK_TOWER, Items.WHITE_COG_20, Items.BLACK_COG_21, Items.BLUE_COG_22, Items.RED_COG_23)
        after(Quests.CONTACT, Items.PARCHMENT_10585)
        after(Quests.ZOGRE_FLESH_EATERS,
            Items.TORN_PAGE_4809, Items.RUINED_BACKPACK_4810, Items.DRAGON_INN_TANKARD_4811, Items.SITHIK_PORTRAIT_4814, Items.SITHIK_PORTRAIT_4815,
            Items.SIGNED_PORTRAIT_4816, Items.OGRE_ARTEFACT_4818, Items.STRANGE_POTION_4836, Items.OGRE_GATE_KEY_4839)
        after(Quests.CREATURE_OF_FENKENSTRAIN,
            Items.STAR_AMULET_4183, Items.TOWER_KEY_4185, Items.SHED_KEY_4186, Items.MARBLE_AMULET_4187, Items.OBSIDIAN_AMULET_4188,
            Items.GARDEN_BRUSH_4190, Items.EXTENDED_BRUSH_4191, Items.EXTENDED_BRUSH_4192, Items.TORSO_4194, Items.ARMS_4195, Items.LEGS_4196,
            Items.DECAPITATED_HEAD_4197, Items.DECAPITATED_HEAD_4198, Items.PICKLED_BRAIN_4199, Items.CONDUCTOR_MOULD_4200, Items.JOURNAL_4203,
            Items.LETTER_4204)
        after(Quests.DARKNESS_OF_HALLOWVALE,
            Items.MESSAGE_9633, Items.CASTLE_SKETCH_1_9646, Items.CASTLE_SKETCH_2_9647, Items.CASTLE_SKETCH_3_9648, Items.MESSAGE_9649,
            Items.BLOOD_TITHE_POUCH_9650, Items.SEALED_MESSAGE_9653)
        after(Quests.DEATH_PLATEAU,
            Items.COMBINATION_3102, Items.IOU_3103, Items.SECRET_WAY_MAP_3104, Items.STONE_BALL_3109, Items.STONE_BALL_3110, Items.STONE_BALL_3111,
            Items.STONE_BALL_3112, Items.STONE_BALL_3113, Items.CERTIFICATE_3114)
        after(Quests.DESERT_TREASURE,
            Items.FIRE_4653, Items.ETCHINGS_4654, Items.SILVER_POT_4658, Items.BLESSED_POT_4659, Items.SILVER_POT_4660, Items.BLESSED_POT_4661,
            Items.SILVER_POT_4662, Items.BLESSED_POT_4663, Items.SILVER_POT_4664, Items.BLESSED_POT_4665, Items.SILVER_POT_4666,
            Items.BLESSED_POT_4667, Items.GARLIC_POWDER_4668, Items.BLOOD_DIAMOND_4670, Items.ICE_DIAMOND_4671, Items.SMOKE_DIAMOND_4672,
            Items.SHADOW_DIAMOND_4673, Items.GILDED_CROSS_4674)
        after(Quests.DEVIOUS_MINDS, Items.LARGE_POUCH_6819, Items.RELIC_6820, Items.ORB_6821)
        after(Quests.THE_DIG_SITE,
            Items.ANIMAL_SKULL_671, Items.SPECIAL_CUP_672, Items.TEDDY_673, Items.UNSTAMPED_LETTER_682, Items.SEALED_LETTER_683,
            Items.BELT_BUCKLE_684,
            Items.CERAMIC_REMAINS_694, Items.OLD_TOOTH_695, Items.INVITATION_LETTER_696, Items.AMMONIUM_NITRATE_701, Items.NITROGLYCERIN_703,
            Items.MIXED_CHEMICALS_705, Items.MIXED_CHEMICALS_706, Items.CHEMICAL_COMPOUND_707, Items.ARCENIA_ROOT_708)
        after(Quests.THE_DIG_SITE, Quests.HAZEEL_CULT, Items.CHEST_KEY_709)
        after(Quests.DRUIDIC_RITUAL,
            Items.ENCHANTED_BEEF_522, Items.ENCHANTED_RAT_MEAT_523, Items.ENCHANTED_BEAR_MEAT_524, Items.ENCHANTED_CHICKEN_525)
        after(Quests.DWARF_CANNON, Items.DWARF_REMAINS_0, Items.TOOLKIT_1, Items.NULODIONS_NOTES_3)
        after(Quests.DWARF_CANNON, Quests.UNDERGROUND_PASS, Items.RAILING_14)
        after(Quests.EADGARS_RUSE,
            Items.TROLL_THISTLE_3262, Items.DRIED_THISTLE_3263, Items.GROUND_THISTLE_3264, Items.TROLL_POTION_3265, Items.DRUNK_PARROT_3266,
            Items.DIRTY_ROBE_3267, Items.FAKE_MAN_3268, Items.STOREROOM_KEY_3269, Items.ALCO_CHUNKS_3270)
        after(Quests.EAGLES_PEAK, Items.ODD_BIRD_SEED_10178)
        after(Quests.ELEMENTAL_WORKSHOP_I, Items.ROCK_9716)
        after(Quests.ELEMENTAL_WORKSHOP_II,
            Items.CRANE_SCHEMATIC_9718, Items.LEVER_SCHEMATIC_9719, Items.CRANE_CLAW_9720, Items.SCROLL_9721, Items.PIPE_9723, Items.LARGE_COG_9724,
            Items.MEDIUM_COG_9725, Items.SMALL_COG_9726)
        after(Quests.ENLIGHTENED_JOURNEY, Items.BALLOON_STRUCTURE_9933)
        after(Quests.THE_EYES_OF_GLOUPHRIE, Items.MAGIC_GLUE_9592, Items.WEIRD_GLOOP_9593)
        after(Quests.FAIRYTALE_I_GROWING_PAINS, Items.DRAYNOR_SKULL_7408, Items.SYMPTOMS_LIST_7411)
        after(Quests.FAIRYTALE_II_CURE_A_QUEEN, Items.NUFFS_CERTIFICATE_9025)
        after(Quests.FAMILY_CREST, Items.CREST_PART_779, Items.CREST_PART_780, Items.CREST_PART_781, Items.FAMILY_CREST_782)
        after(Quests.THE_FEUD, Items.KEYS_4589, Items.JEWELS_4590, Items.RECEIPT_4603, Items.HAGS_POISON_4604)
        after(Quests.FIGHT_ARENA, Items.KHAZARD_CELL_KEYS_76, Items.KHALI_BREW_77)
        after(Quests.FISHING_CONTEST, Items.FISHING_TROPHY_26)
        after(Quests.FORGETTABLE_TALE, Items.SQUARE_STONE_6119, Items.SQUARE_STONE_6120, Items.LETTER_6121)
        after(Quests.WATERFALL_QUEST, Items.GLARIALS_URN_296, Items.GLARIALS_URN_297)
        after(Quests.GARDEN_OF_TRANQUILITY,
            Items.WHITE_ROSE_SEED_6453, Items.RED_ROSE_SEED_6454, Items.PINK_ROSE_SEED_6455, Items.VINE_SEED_6456, Items.DELPHINIUM_SEED_6457,
            Items.ORCHID_SEED_6458, Items.ORCHID_SEED_6459, Items.SNOWDROP_SEED_6460, Items.WHITE_TREE_SHOOT_6461, Items.WHITE_TREE_SHOOT_6462,
            Items.WHITE_TREE_SHOOT_6463, Items.WHITE_TREE_SAPLING_6464, Items.RUNE_SHARDS_6466, Items.RUNE_DUST_6467, Items.LIST_6479)
        after(Quests.GHOSTS_AHOY,
            Items.PUDDLE_OF_SLIME_4238, Items.MYSTICAL_ROBES_4247, Items.BOOK_OF_HARICANTO_4248, Items.TRANSLATION_MANUAL_4249, Items.MODEL_SHIP_4253,
            Items.MODEL_SHIP_4254, Items.BONE_KEY_4272, Items.CHEST_KEY_4273, Items.MAP_SCRAP_4274, Items.MAP_SCRAP_4275, Items.MAP_SCRAP_4276,
            Items.TREASURE_MAP_4277, Items.PETITION_FORM_4283)
        after(Quests.THE_GIANT_DWARF,
            Items.DWARVEN_BATTLEAXE_5056, Items.DWARVEN_BATTLEAXE_5057, Items.DWARVEN_BATTLEAXE_5058, Items.DWARVEN_BATTLEAXE_5059,
            Items.LEFT_BOOT_5062, Items.RIGHT_BOOT_5063, Items.EXQUISITE_BOOTS_5064, Items.BOOK_ON_COSTUMES_5065, Items.MEETING_NOTES_5066,
            Items.EXQUISITE_CLOTHES_5067)
        after(Quests.THE_GOLEM,
            Items.LETTER_4615, Items.DISPLAY_CABINET_KEY_4617, Items.STATUETTE_4618, Items.BLACK_MUSHROOM_4620, Items.PHOENIX_FEATHER_4621,
            Items.PHOENIX_QUILL_PEN_4623, Items.GOLEM_PROGRAM_4624)
        after(Quests.THE_GOLEM, Quests.SHADOW_OF_THE_STORM, Items.STRANGE_IMPLEMENT_4619)
        after(Quests.THE_GRAND_TREE,
            Items.BARK_SAMPLE_783, Items.GLOUGHS_JOURNAL_785, Items.HAZELMERES_SCROLL_786, Items.LUMBER_ORDER_787, Items.GLOUGHS_KEY_788,
            Items.DACONIA_ROCK_793, Items.INVASION_PLANS_794)
        after(Quests.THE_HAND_IN_THE_SAND,
            Items.SANDY_HAND_6945, Items.BEER_SOAKED_HAND_6946, Items.BERTS_ROTA_6947, Items.SANDYS_ROTA_6948, Items.A_MAGIC_SCROLL_6949,
            Items.MAGICAL_ORB_6950, Items.MAGICAL_ORB_A_6951, Items.BOTTLED_WATER_6953, Items.REDBERRY_JUICE_6954, Items.WIZARDS_HEAD_6957,
            Items.SAND_6958)
        after(Quests.THE_HAND_IN_THE_SAND, Quests.WHILE_GUTHIX_SLEEPS, Items.TRUTH_SERUM_6952)
        after(Quests.HAZEEL_CULT, Items.HAZEEL_SCROLL_2403, Items.CHEST_KEY_2404)
        after(Quests.HEROES_QUEST, Items.THIEVES_ARMBAND_1579, Items.FIRE_FEATHER_1583, Items.ID_PAPERS_1584)
        after(Quests.HOLY_GRAIL, Items.HOLY_TABLE_NAPKIN_15, Items.MAGIC_GOLD_FEATHER_18)
        after(Quests.HOLY_GRAIL, Quests.KINGS_RANSOM, Items.HOLY_GRAIL_19)
        after(Quests.ICTHLARINS_LITTLE_HELPER,
            Items.CANOPIC_JAR_4678, Items.CANOPIC_JAR_4679, Items.CANOPIC_JAR_4680, Items.CANOPIC_JAR_4681, Items.SPHINXS_TOKEN_4691)
        after(Quests.IN_AID_OF_THE_MYREQUE,
            Items.BUCKET_OF_RUBBLE_7622, Items.BUCKET_OF_RUBBLE_7624, Items.BUCKET_OF_RUBBLE_7626, Items.PLASTER_FRAGMENT_7628,
            Items.DUSTY_SCROLL_7629, Items.CRATE_7630)
        after(Quests.LEGENDS_QUEST,
            Items.RADIMUS_NOTES_714, Items.RADIMUS_NOTES_715, Items.SCRAWLED_NOTE_717, Items.A_SCRIBBLED_NOTE_718, Items.SCRUMPLED_NOTE_719,
            Items.SKETCH_720, Items.HOLLOW_REED_727, Items.HOLLOW_REED_728, Items.SMASHED_GLASS_733, Items.YOMMI_TREE_SEEDS_735,
            Items.YOMMI_TREE_SEEDS_736, Items.BRAVERY_POTION_739, Items.CHUNK_OF_CRYSTAL_741, Items.HUNK_OF_CRYSTAL_742, Items.LUMP_OF_CRYSTAL_743,
            Items.HEART_CRYSTAL_744, Items.HEART_CRYSTAL_745, Items.HOLY_FORCE_748, Items.YOMMI_TOTEM_749, Items.GILDED_TOTEM_750)
        after(Quests.THE_LOST_TRIBE, Items.BROOCH_5008, Items.KEY_5010, Items.SILVERWARE_5011, Items.PEACE_TREATY_5012)
        after(Quests.LUNAR_DIPLOMACY,
            Items.WAKING_SLEEP_VIAL_9087, Items.GUAM_VIAL_9088, Items.MARR_VIAL_9089, Items.GUAM_MARR_VIAL_9090, Items.KINDLING_9094,
            Items.SOAKED_KINDLING_9095)
        after(Quests.MAKING_HISTORY, Items.LETTER_6756, Items.LETTER_6757, Items.SCROLL_6758, Items.CHEST_6759)
        after(Quests.MONKEY_MADNESS,
            Items.SPARE_CONTROLS_4002, Items.GNOME_ROYAL_SEAL_4004, Items.NARNODES_ORDERS_4005, Items.EYE_OF_GNOME_4008, Items.MONKEY_MAGIC_4010,
            Items.MONKEY_WRENCH_4018, Items.MONKEY_4033)
        after(Quests.MONKS_FRIEND, Items.CHILDS_BLANKET_90)
        after(Quests.MOUNTAIN_DAUGHTER,
            Items.SAFETY_GUARANTEE_4484, Items.WHITE_PEARL_4485, Items.WHITE_PEARL_SEED_4486, Items.HALF_A_ROCK_4487, Items.CORPSE_OF_WOMAN_4488,
            Items.ASLEIFS_NECKLACE_4489, Items.MUD_4490, Items.MUDDY_ROCK_4492)
        after(Quests.MOURNINGS_END_PART_I,
            Items.MOURNER_LETTER_6071, Items.BROKEN_DEVICE_6081, Items.RED_DYE_BELLOWS_6085, Items.BLUE_DYE_BELLOWS_6086,
            Items.YELLOW_DYE_BELLOWS_6087, Items.GREEN_DYE_BELLOWS_6088, Items.BLUE_TOAD_6089, Items.RED_TOAD_6090, Items.YELLOW_TOAD_6091,
            Items.GREEN_TOAD_6092, Items.ROTTEN_APPLES_6093, Items.APPLE_BARREL_6094, Items.NAPHTHA_APPLE_MIX_6095, Items.TOXIC_NAPHTHA_6096,
            Items.TOXIC_POWDER_6098)
        after(Quests.MURDER_MYSTERY,
            Items.SILVER_CUP_1798, Items.SILVER_CUP_1799, Items.SILVER_BOTTLE_1800, Items.SILVER_BOTTLE_1801, Items.SILVER_BOOK_1802,
            Items.SILVER_BOOK_1803, Items.SILVER_NEEDLE_1804, Items.SILVER_NEEDLE_1805, Items.SILVER_POT_1806, Items.SILVER_POT_1807,
            Items.FLYPAPER_1811, Items.CRIMINALS_DAGGER_1813, Items.CRIMINALS_DAGGER_1814)
        after(Quests.MURDER_MYSTERY, Quests.KINGS_RANSOM, Items.CRIMINALS_THREAD_1808, Items.CRIMINALS_THREAD_1809, Items.CRIMINALS_THREAD_1810)
        after(Quests.MY_ARMS_BIG_ADVENTURE, Items.GOUTWEEDY_LUMP_9901, Items.HARDY_GOUT_TUBERS_9902)
        after(Quests.NATURE_SPIRIT, Items.WASHING_BOWL_2964, Items.MIRROR_2966, Items.JOURNAL_2967, Items.DRUIDIC_SPELL_2968, Items.A_USED_SPELL_2969)
        after(Quests.OBSERVATORY_QUEST, Items.GOBLIN_KITCHEN_KEY_601, Items.LENS_MOULD_602, Items.OBSERVATORY_LENS_603)
        after(Quests.ONE_SMALL_FAVOUR,
            Items.BLUNT_AXE_4415, Items.HERBAL_TINCTURE_4416, Items.STODGY_MATTRESS_4425, Items.COMFY_MATTRESS_4426, Items.IRON_OXIDE_4427,
            Items.BROKEN_VANE_PART_4429, Items.DIRECTIONALS_4430, Items.BROKEN_VANE_PART_4431, Items.ORNAMENT_4432, Items.BROKEN_VANE_PART_4433,
            Items.WEATHERVANE_PILLAR_4434, Items.WEATHER_REPORT_4435, Items.BREATHING_SALTS_4442, Items.CHICKEN_CAGE_4443, Items.SHARPENED_AXE_4444,
            Items.RED_MAHOGANY_LOG_4445)
        after(Quests.ONE_SMALL_FAVOUR, Quests.KINGS_RANSOM, Items.ANIMATE_ROCK_SCROLL_4428)
        after(Quests.PLAGUE_CITY, Items.WARRANT_1503, Items.A_SCRUFFY_NOTE_1508, Items.BOOK_1509, Items.PICTURE_1510)
        after(Quests.RATCATCHERS,
            Items.CAT_ANTIPOISON_6766, Items.POISONED_CHEESE_6768, Items.MUSIC_SCROLL_6769, Items.DIRECTIONS_6770, Items.POT_OF_WEEDS_6771,
            Items.SMOULDERING_POT_6772)
        after(Quests.RECIPE_FOR_DISASTER,
            Items.CORNFLOUR_7463, Items.VANILLA_POD_7465, Items.CORNFLOUR_7466, Items.CINNAMON_7472, Items.BRULEE_7473, Items.BRULEE_7474,
            Items.BRULEE_7475, Items.BRULEE_SUPREME_7476, Items.EVIL_CHICKENS_EGG_7477, Items.DRAGON_TOKEN_7478, Items.DIRTY_BLAST_7497,
            Items.SLOP_OF_COMPROMISE_7511, Items.SOGGY_BREAD_7512, Items.SPICY_MAGGOTS_7513, Items.MUDSKIPPER_HIDE_7532, Items.ROCK_7533,
            Items.CAKE_OF_GUIDANCE_7542, Items.RAW_GUIDE_CAKE_7543, Items.ENCHANTED_EGG_7544, Items.ENCHANTED_MILK_7545, Items.ENCHANTED_FLOUR_7546,
            Items.SNAKE_CORPSE_7576,
            Items.RAW_STUFFED_SNAKE_7577, Items.ODD_STUFFED_SNAKE_7578, Items.SNAKE_OVER_COOKED_7580)
        after(Quests.REGICIDE,
            Items.KINGS_MESSAGE_3206, Items.IORWERTHS_MESSAGE_3207, Items.SULPHUR_3209, Items.QUICKLIME_3213, Items.POT_OF_QUICKLIME_3214,
            Items.GROUND_SULPHUR_3215, Items.BARREL_BOMB_3218, Items.BARREL_BOMB_3219, Items.NAPHTHA_MIX_3222, Items.NAPHTHA_MIX_3223)
        after(Quests.REGICIDE, Quests.MOURNINGS_END_PART_I, Items.BARREL_OF_COAL_TAR_3220, Items.BARREL_OF_NAPHTHA_3221)
        after(Quests.ROYAL_TROUBLE,
            Items.MINING_PROP_7958, Items.HEAVY_BOX_7959, Items.EMPTY_BOX_7960, Items.BURNT_DIARY_7961, Items.BURNT_DIARY_7962,
            Items.BURNT_DIARY_7963,
            Items.BURNT_DIARY_7964, Items.LETTER_7966, Items.ENGINE_7967, Items.SCROLL_7968, Items.PULLEY_BEAM_7969, Items.LONG_PULLEY_BEAM_7970,
            Items.LONGER_PULLEY_BEAM_7971, Items.LIFT_MANUAL_7972, Items.BEAM_7973)
        after(Quests.SCORPION_CATCHER,
            Items.SCORPION_CAGE_456, Items.SCORPION_CAGE_457, Items.SCORPION_CAGE_458, Items.SCORPION_CAGE_459, Items.SCORPION_CAGE_460,
            Items.SCORPION_CAGE_461, Items.SCORPION_CAGE_462, Items.SCORPION_CAGE_463)
        after(Quests.SEA_SLUG, Items.SEA_SLUG_1466, Items.DAMP_STICKS_1467, Items.DRY_STICKS_1468)
        after(Quests.THE_SLUG_MENACE,
            Items.SEA_SLUG_GLUE_9680, Items.DOOR_TRANSCRIPTION_9682, Items.DEAD_SEA_SLUG_9683, Items.PAGE_1_9684, Items.PAGE_2_9685,
            Items.PAGE_3_9686,
            Items.FRAGMENT_1_9687, Items.FRAGMENT_2_9688, Items.FRAGMENT_3_9689, Items.BLANK_WATER_RUNE_9690, Items.BLANK_AIR_RUNE_9692,
            Items.BLANK_EARTH_RUNE_9694, Items.BLANK_MIND_RUNE_9696, Items.BLANK_FIRE_RUNE_9698)
        after(Quests.SHADOW_OF_THE_STORM, Items.DEMONIC_SIGIL_MOULD_6747, Items.DEMONIC_SIGIL_6748)
        after(Quests.SHEEP_HERDER, Items.SHEEP_FEED_279)
        after(Quests.SHILO_VILLAGE,
            Items.BONE_SHARD_604, Items.STONE_PLAQUE_606, Items.TATTERED_SCROLL_607, Items.CRUMPLED_SCROLL_608, Items.RASHILIYIA_CORPSE_609,
            Items.ZADIMUS_CORPSE_610, Items.LOCATING_CRYSTAL_611, Items.LOCATING_CRYSTAL_612, Items.LOCATING_CRYSTAL_613, Items.LOCATING_CRYSTAL_614,
            Items.LOCATING_CRYSTAL_615, Items.BONE_BEADS_618, Items.SWORD_POMMEL_623, Items.BERVIRIUS_NOTES_624, Items.WAMPUM_BELT_625)
        after(Quests.SPIRITS_OF_THE_ELID, Items.STATUETTE_6785, Items.SOLE_6791, Items.BALLAD_6793)
        after(Quests.SWAN_SONG, Items.IRON_SHEET_7941, Items.BONE_SEEDS_7950)
        after(Quests.TAI_BWO_WANNAI_TRIO,
            Items.CRAFTING_MANUAL_3161, Items.KARAMJAN_RUM_3165, Items.MONKEY_SKIN_3167, Items.STUFFED_MONKEY_3169)
        after(Quests.A_TAIL_OF_TWO_CATS, Items.CHORES_6545, Items.RECIPE_6546)
        after(Quests.TEMPLE_OF_IKOV, Items.LEVER_83)
        after(Quests.THRONE_OF_MISCELLANIA,
            Items.AWFUL_ANTHEM_3894, Items.GOOD_ANTHEM_3895, Items.TREATY_3896, Items.GIANT_NIB_3897, Items.GIANT_PEN_3898)
        after(Quests.THE_TOURIST_TRAP,
            Items.SCRUMPLED_PAPER_1847, Items.SHANTAY_DISCLAIMER_1848, Items.PROTOTYPE_DART_1849, Items.TECHNICAL_PLANS_1850,
            Items.PROTOTYPE_DART_TIP_1853, Items.ROCK_1855, Items.SAILING_BOOK_9904)
        after(Quests.WITCHS_HOUSE, Items.BALL_2407, Items.MAGNET_2410, Items.KEY_2411)
        after(Quests.TREE_GNOME_VILLAGE, Items.ORB_OF_PROTECTION_587, Items.ORBS_OF_PROTECTION_588)
        after(Quests.TRIBAL_TOTEM, Items.TOTEM_1857, Items.ADDRESS_LABEL_1858)
        after(Quests.TROLL_STRONGHOLD, Items.PRISON_KEY_3135, Items.CELL_KEY_1_3136, Items.CELL_KEY_2_3137)
        after(Quests.UNDERGROUND_PASS, Items.DOLL_OF_IBAN_1492)
        after(Quests.WANTED, Items.SOLUSS_HAT_6636)
        after(Quests.WATCHTOWER,
            Items.OGRE_RELIC_2372, Items.RELIC_PART_1_2373, Items.RELIC_PART_2_2374, Items.RELIC_PART_3_2375, Items.OGRE_TOOTH_2377,
            Items.TOBANS_KEY_2378, Items.FINGERNAILS_2384, Items.OLD_ROBE_2385, Items.UNUSUAL_ARMOUR_2386, Items.DAMAGED_DAGGER_2387,
            Items.TATTERED_EYE_PATCH_2388, Items.TOBANS_GOLD_2393, Items.SHAMAN_ROBE_2397)
        after(Quests.COLD_WAR, Items.MISSION_REPORT_10597, Items.MISSION_REPORT_10598, Items.MISSION_REPORT_10599)
        after(Quests.THE_FREMENNIK_ISLES, Items.ROYAL_DECREE_10830, Items.EMPTY_TAX_BAG_10831, Items.DECAPITATED_HEAD_10842)
        after(Quests.TOWER_OF_LIFE,
            Items.RIVETS_10866, Items.BINDING_FLUID_10870, Items.PIPE_10871, Items.PIPE_RING_10872, Items.METAL_SHEET_10873,
            Items.COLOURED_BALL_10874,
            Items.VALVE_WHEEL_10875, Items.METAL_BAR_10876)
        after(Quests.THE_GREAT_BRAIN_ROBBERY,
            Items.FUSE_10884, Items.KEG_10885, Items.CRANIAL_CLAMP_10893, Items.BRAIN_TONGS_10894, Items.BELL_JAR_10895, Items.WOLF_WHISTLE_10896,
            Items.SHIPPING_ORDER_10897, Items.KEG_10898, Items.CRATE_PART_10899, Items.SKULL_STAPLE_10904)
        after(Quests.WHAT_LIES_BELOW,
            Items.AN_EMPTY_FOLDER_11003, Items.USED_FOLDER_11006, Items.FULL_FOLDER_11007, Items.RATS_PAPER_11008, Items.SUROKS_LETTER_11010,
            Items.ZAFFS_INSTRUCTIONS_11011)
        after(Quests.OLAFS_QUEST,
            Items.DAMP_PLANKS_11031, Items.CRUDE_CARVING_11032, Items.CRUDER_CARVING_11033, Items.SVENS_LAST_MAP_11034, Items.ROTTEN_BARREL_11045)
        after(Quests.ANOTHER_SLICE_OF_HAM,
            Items.ARMOUR_SHARD_11048, Items.ARTEFACT_11049, Items.ARTEFACT_11051, Items.HELMET_FRAGMENT_11052, Items.ARTEFACT_11053,
            Items.SHIELD_FRAGMENT_11054, Items.ARTEFACT_11055, Items.SWORD_FRAGMENT_11056, Items.ARTEFACT_11057, Items.MACE_11058,
            Items.ARTEFACT_11059)
        after(Quests.DREAM_MENTOR,
            Items.DREAM_VIAL_EMPTY_11151, Items.DREAM_VIAL_WATER_11152, Items.DREAM_VIAL_HERB_11153, Items.DREAM_POTION_11154,
            Items.GROUND_ASTRAL_RUNE_11155, Items.ASTRAL_RUNE_SHARDS_11156, Items.CYRISUSS_CHEST_11158)
        after(Quests.GRIM_TALES,
            Items.GRIFFIN_FEATHER_11196, Items.MIAZRQAS_PENDANT_11197, Items.MUSIC_SHEET_11198, Items.RUPERTS_HELMET_11199,
            Items.SHRINKING_RECIPE_11202, Items.TO_DO_LIST_11203, Items.GOLDEN_GOBLIN_11210, Items.MAGIC_BEANS_11211)
        after(Quests.KINGS_RANSOM, Items.BLACK_KNIGHT_HELM_11678, Items.ADDRESS_FORM_11680, Items.SCRAP_PAPER_11681)
        after(Quests.SWEPT_AWAY,
            Items.BROOM_OINTMENT_14062, Items.NEWT_LABEL_14065, Items.TOAD_LABEL_14066, Items.NEWTS_AND_TOADS_LABEL_14067, Items.BETTYS_WAND_14068,
            Items.MAGIC_SLATE_14069, Items.REPTILE_14070, Items.BLACKBIRD_14071, Items.BAT_14072, Items.SPIDER_14073, Items.RAT_14074,
            Items.SNAIL_14075)
        after(Quests.WHILE_GUTHIX_SLEEPS,
            Items.RUBY_KEY_14462, Items.MOVARIOS_NOTES_VOLUME_1_14464, Items.MOVARIOS_NOTES_VOLUME_2_14465, Items.STRANGE_TELEORB_14534)
        after(Quests.MISSING_MY_MUMMY, 16337 /* Defective spades */, 16341 /* Pyramid journal */)
        after(Quests.THE_CURSE_OF_ARRAV,
            16354 /* Granite tablet */, 16355 /* Slate tablet */, 16356 /* Shale tablet */, 16365 /* Decoder strips */, 16366 /* Notes (a-j) */,
            16367 /* Notes (k-z) */)
        after(Quests.THE_TEMPLE_AT_SENNTISTEN, 16374 /* Battered letter */)
    }

    /** What [container] holds that [player] has no use for any more. A bank placeholder is no item. */
    fun find(player: Player, container: Container): List<Item> {
        val done = HashMap<Quests, Boolean>()
        return container.toArray().filter { item ->
            item != null && item.amount > 0 && AFTER[item.id]?.all { done.getOrPut(it) { isQuestComplete(player, it) } } == true
        }
    }

    /** [items] by the quest they are left over from, a line or more a quest: "Ghosts Ahoy: Bone key, Map scrap x3." */
    fun describe(items: List<Item>): List<String> = items.groupBy { AFTER.getValue(it.id).first() }.flatMap { (quest, left) ->
        val names = left.groupBy { it.name }.map { (name, same) -> same.sumOf { it.amount.toLong() }.let { if (it > 1) "$name x$it" else name } }
        // broken between items where it can be: the chatbox takes about 54 letters a line
        val lines = arrayListOf(StringBuilder("${quest.questName}:"))
        names.forEachIndexed { n, name ->
            val next = name + if (n == names.lastIndex) "." else ","
            if (lines.last().length + 1 + next.length > LINE) lines += StringBuilder(next) else lines.last().append(' ').append(next)
        }
        lines.map { it.toString() }
    }

    private val BOOKS = intArrayOf(Items.STRANGE_BOOK_5507, Items.BOOK_OF_FOLKLORE_5508, Items.BOOK_ON_CHICKENS_7464)

    /** His own books, off his own shelves. The one on chickens can stay until the Evil Chicken's egg has fed Sir Amik. */
    private fun books(player: Player, container: Container) = container.toArray().filterNotNull()
        .filter { it.amount > 0 && it.id in BOOKS && (it.id != Items.BOOK_ON_CHICKENS_7464 || Guest.AMIK.freed(player)) }.map { it.id }.distinct()

    /** "Could you check my bank (or inventory) for junk, please?": he says what he found, and throws it away if told to. */
    class Check(private val bank: Boolean) : DialogueFile() {
        private val place = if (bank) "bank" else "inventory"
        private var found: Set<Int> = emptySet()
        private var pages: List<List<String>> = emptyList()

        override fun handle(componentID: Int, buttonID: Int) {
            val player = player!!
            val container: Container = if (bank) player.bank else player.inventory
            when (stage) {
                0 -> npc("Certainly, but I should warn you that I don't know about", "all items.").also { stage++ }
                1 -> {
                    player.achievementDiaryManager.finishTask(player, DiaryType.LUMBRIDGE, 1, 16)
                    val books = books(player, container)
                    if (books.isEmpty()) return look(player, container, "You seem to have no junk in your $place, sorry.")
                    container.removeAll(books.toIntArray())
                    stage = 2
                    if (books.size == 1) npc(FacialExpression.DISGUSTED, "That's my book! What's it doing in your $place?")
                    else npc(FacialExpression.DISGUSTED, "Those are my books! What are they doing in your $place?")
                }
                2 -> look(player, container, null)
                3 -> page()
                4 -> options("Yes, get rid of it all.", "No, I'll hang on to it.", title = "Throw it away for good?").also { stage++ }
                5 -> {
                    stage = END
                    if (buttonID != 1) { npc("As you wish."); return }
                    // looked up again: only what he named, and only what is still there
                    container.removeAll(find(player, container).map { it.id }.filter { it in found }.distinct().toIntArray())
                    npc("There, all gone. Your $place looks much tidier.")
                }
                else -> end()
            }
        }

        private fun look(player: Player, container: Container, nothing: String?) {
            val junk = find(player, container)
            if (junk.isEmpty()) { stage = END; if (nothing == null) end() else npc(nothing); return }
            found = junk.mapTo(HashSet()) { it.id }
            pages = describe(junk).chunked(4)
            stage = 3
            npc("Here's what you still have from quests you've finished.", "You'll never need any of it again.")
        }

        private fun page() {
            interpreter!!.sendDialogue(*pages.first().toTypedArray())
            pages = pages.drop(1)
            if (pages.isEmpty()) stage = 4
        }
    }

    private const val END = 99
    private const val LINE = 54
}
