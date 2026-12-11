package core.game.node.entity.player.link.diary;

import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import org.rs09.consts.Items;

/**
 * An achievement diary type.
 *
 * @author afaroutdude
 */
// TODO reset all players tasks upon commit to master
// TODO figure out secondary rewards for karamja, and fremennik
public enum DiaryType {
    KARAMJA("Karamja", 11,
            new String[]{"Easy", "Medium", "Hard"},
            new String[][]{
                    {
                            "Pick 5 bananas from the plantation located east of the volcano",
                            "Use the rope swing to travel to the small island north-west of Karamja, where the moss giants are",
                            "Mine some gold from the rocks on the north-west peninsula of Karamja",
                            "Travel to Port Sarim via the dock, east of Musa Point",
                            "Travel to Ardougne via the port near Brimhaven",
                            "Explore Cairn Island to the west of Karamja",
                            "Use the Fishing spots north of the banana plantation",
                            "Collect 5 seaweed from anywhere on Karamja",
                            "Attempt the TzHaar Fight Pits or Fight Cave",
                            "Kill a jogre in the Pothole Dungeon"
                    },
                    {
                            "Claim a ticket from the Agility Arena in Brimhaven",
                            "Discover the hidden wall in the dungeon below the volcano",
                            "Visit the Isle of Crandor via the dungeon below the volcano",
                            "Use Vigroy and Hajedy's cart service",
                            "Earn 100% favour in the village of Tai Bwo Wannai", // academy: 2009's task again, now the Cleanup is built
                            "Cook a spider on a stick",
                            "Charter the Lady of the Waves from Cairn Isle to Port Khazard",
                            "Cut a log from a teak tree",
                            "Cut a log from a mahogany tree",
                            "Catch a karambwan",
                            "Exchange gems, a gout tuber and trading sticks for a machete", // academy: 2009's task again (Safta Doc)
                            "Use the gnome glider to travel to Karamja",
                            "Grow a healthy fruit tree in the patch near Brimhaven",
                            "Trap a horned graahk",
                            "Chop the vines to gain deeper access to Brimhaven Dungeon",
                            "Cross the lava using the stepping stones within Brimhaven Dungeon",
                            "Climb the stairs within Brimhaven Dungeon",
                            "Charter a ship from the shipyard in the far east of Karamja",
                            "Mine a red topaz from a gem rock"
                    },
                    {
                            "Become the Champion of the Fight Pits",
                            "Kill a Ket-Zek in the Fight Caves",
                            "Eat an oomlie wrap",
                            "Craft some nature runes",
                            "Cook a karambwan thoroughly",
                            "Kill a deathwing in the dungeon under the Kharazi Jungle", // academy: 2009's task again, now Legends' Quest has built the dungeon
                            "Use the crossbow shortcut south of the volcano",
                            "Collect five palm leaves",
                            "Be assigned a Slayer task by Duradel or Lapalok in Shilo Village",
                            "Kill a metal dragon in Brimhaven Dungeon"
                    }
            },
            // Karamja gloves 1-3
            // 1k xp 30+, 5k xp any?, 10k xp any?
            new Item[][]{
                    {new Item(Items.KARAMJA_GLOVES_1_11136), new Item(Items.ANTIQUE_LAMP_11137)},
                    {new Item(Items.KARAMJA_GLOVES_2_11138), new Item(Items.ANTIQUE_LAMP_11139)},
                    {new Item(Items.KARAMJA_GLOVES_3_11140), new Item(Items.ANTIQUE_LAMP_11141)}
            },
            "To start marking off tasks in your journal, speak to Pirate<br><br>Jackie the Fruit in Brimhaven, Kaleb Paramay in Shilo<br><br>Village or one of the Jungle Foresters north of the<br><br>Kharazi Jungle.",
            new int[]{1055, 512, 401}
            /**
             * Secondary rewards
             * Easy
             * - cheaper prices on karamja and cheaper ship rides
             * Medium
             * - 10% extra agility xp in arena
             * - 10% extra xp redeeming tickets
             * Hard
             * - Gem mine ladder access // todo
             * - Teleport to underground gem mine // todo
             */
    ),
    // https://2009scape.wiki/w/Varrock_achievements?oldid=891055
    VARROCK("Varrock", 15,
            new String[]{"Easy", "Medium", "Hard"},
            new String[][]{
                    {
                            "Have Thessalia show you what outfits you can wear",
                            "Have Aubury teleport you to the essence mine",
                            "Mine some iron ore in the mining spot south-east of Varrock",
                            "Make a plank at the sawmill",
                            "Enter the second level of the Stronghold of Security",
                            "Jump over the fence south of Varrock",
                            "Chop down a dying tree in the Lumber Yard",
                            "Buy a copy of the Varrock Herald",
                            "Give a stray dog a bone",
                            "Make a bowl on the pottery wheel and fire it in the oven in Barbarian Village",
                            "Enter Edgeville Dungeon using the entrance to the south of Edgeville",
                            "Move your player-owned house portal to a different location using the Varrock estate agent",
                            "Speak to Haig Halen after obtaining at least 50 kudos", // academy: kudos restored
                            "Enter the Earth Altar using an earth tiara or talisman",
                            "Have Elsie tell you a story",
                            "Mine some limestone near Paterdomus, the temple to the east of Varrock",
                            "Catch a trout in the river to the east of Barbarian Village",
                            "Venture through the cobwebbed corridor in Varrock Sewers",
                            "Find the highest point in Varrock"
                    },
                    {
                            "Have the Apothecary in Varrock make you a strength potion",
                            "Enter the Champions' Guild",
                            "Take the Dagon'Hai shortcut to the chaos portal",
                            "Have a full rat pole", // academy: 2009's again since Ratcatchers (a moss giant kill stood in)
                            "Escape from the spider lair in Varrock Sewers with some red spiders' eggs",
                            "Use the spirit tree north of Varrock",
                            "Perform the four emotes from the Stronghold of Security",
                            "Select a colour for a new kitten",
                            "Use the shortcut under the wall, north-west of the Grand Exchange",
                            "Enter the A Soul's Bane rift",
                            "Teleport to the Digsite using a Digsite pendant",
                            "Craft an earth tiara on the Earth Altar",
                            "Pickpocket a guard in the Varrock Palace courtyard",
                            "Use the Teleport to Varrock spell",
                            "Get a Slayer task from Vannaka",
                            "Buy twenty mahogany planks from the Sawmill Operator in one transaction",
                            "Pick a White Tree fruit", // academy: 2009's task again (Garden of Tranquillity); a battlestaff stand-in already ticked stays ticked The list is one line per MediumTasks index: two merges had left both stand-ins in it, shifting the cat medal, the fairy ring and Oziach by two.
                            "Use the hot air balloon to travel from Varrock to somewhere else", // academy: restored by Enlightened Journey (index kept: a stand-in already done stays done)
                            "Earn a cat training medal from Gertrude", // academy: 2009's again since Ratcatchers (a hill giant kill stood in)
                            "Dial to the fairy ring west of Varrock",
                            "Browse through Oziach's Armour Shop"
                    },
                    {
                            "Pick poison ivy from your bush Farming patch in Varrock, west of the Champions' Guild",
                            "Use the pipe shortcut in Varrock Sewers, near the moss giants",
                            "Trade furs with the Fancy Dress Seller for a spottier cape",
                            "Smith an adamantite medium helm on the south-east anvil in Varrock, next to Aubury's Rune Shop",
                            "Speak to Orlando Smith when you have achieved 153 kudos", // academy: kudos restored
                            "Talk to Romily Weaklax and give him a wild pie",
                            "Craft an air battlestaff",
                            "Give your player-owned house a fancy stone or tropical wood finish at the Varrock estate agent's",
                            "Make a Varrock teleport tablet on a mahogany lectern",
                            "Obtain a new set of Family Crest gauntlets from Dimintheis",
                            "Make a waka canoe near Edgeville",
                            "Use the Home Teleport spell in the Ancient Magicks spellbook to teleport to Edgeville",
                            "Use the skull sceptre to teleport to Barbarian Village"
                    }
            },
            new Item[][]{
                    {new Item(11756), new Item(11753)},
                    {new Item(11757), new Item(11754)},
                    {new Item(11758), new Item(11755)}
            },
            "To start marking off tasks in your journal, speak to<br><br>Rat Burgiss south of the city, Reldo in the palace<br><br>library, or Vannaka in the sewers.", // todo made up, can't find source
            // Varrock Armour 1-3
            // 1k xp 30 or higher, 5k xp 40 or higher, 10k 50 or higher
            // Rat Burgiss, Reldo (has an NPC config...), Vannaka
            new int[]{5833, 2660, 1597}
            /**
             * Secondary rewards
             * Easy
             * - chance of smelting two bars at once up to and including steel in edgeville furnace
             * - chance of mining two ores at once when mining ores up to and including coal
             * - better prices when buying and selling in Varrock Area // todo
             * - 16 battlestaffs may be bought from Zaff's staffs store daily (8 + 8)
             * - Option to change Varrock tele location to the GE by talking to Rat Burgiss // todo
             * Medium
             * - chance of smelting two bars at once up to and including Mithril in edgeville furnace
             * - chance of mining two ores at once when mining ores up to and including mithril
             * - chance of smithing at a slightly faster rate // todo
             * - 32 battlestaffs may be bought from Zaff's staffs store daily (8 + 24)
             * - Option to change Varrock tele location to the GE by talking to Reldo // todo
             * Hard
             * - chance of smelting two bars at once up to and including Adamantite in edgeville furnace
             * - chance of mining two ores at once when mining ores up to and including adamantite
             * - access to cook's guild 1st floor bank area
             * - use varrock armour to get into cook's guild rather than chef's hat
             * - 64 battlestaffs may be bought from Zaff's staffs store daily (8 + 56)
             * - Option to change Varrock tele location to the GE by talking to Vannaka // todo
             */
    ),
    // https://2009scape.wiki/w/Lumbridge_achievements?oldid=866361
    LUMBRIDGE("Lumbridge", 2,
            new String[]{"Beginner", "Easy", "Medium"},
            new String[][]{
                    {
                            "Climb to the highest point in Lumbridge",
                            "Raise the flag on the roof of the Lumbridge Bank",
                            "Speak to the Duke of Lumbridge",
                            "Speak with the Doomsayer about the Warning System",
                            "Pass through the Al Kharid gate",
                            "Mine some clay in the mining patch north of the Champions' Guild",
                            "Make some soft clay in Barbarian Village",
                            "Fire a pot in the kiln in the Barbarian Village potter's house",
                            "Enter the courtyard of the spooky mansion in Draynor Village",
                            "Visit the Draynor Village market",
                            "Find out about the Rules of Conduct from the Draynor Town Crier",
                            "Climb to the top of the Wizards' Tower",
                            "Mine some copper in the mining spot to the south-east of Lumbridge Swamp",
                            "Catch some shrimp in the fishing spot to the east of Lumbridge Swamp",
                            "Have the Fishing Tutor send you on an errand",
                            "Look through Father Aereck's selection of gravestones",
                            "Play the organ in the Lumbridge Church",
                            "Find out about the Stronghold of Security from the Lumbridge Guide",
                            "Browse the Lumbridge General Store",
                            "Visit Fred the Farmer's chicken and sheep farm",
                            "Grind some flour in the windmill north of Lumbridge",
                            "Make a pot on the potter's wheel in Barbarian Village", // academy: 2009's, missing until now
                            "Ring the bell in the Lumbridge Church" // academy: 2009's, missing until now
                    },
                    {
                            "Mine some iron ore from the Al Kharid mining spot",
                            "Obtain a cowhide from a cow in the field north-east of Lumbridge",
                            "Have Ellis tan your cowhide to make soft leather at his shop in Al Kharid",
                            "Craft a pair of soft leather gloves",
                            "Catch a pike in the river to the east of Lumbridge Castle",
                            "Smelt a steel bar in the Lumbridge furnace",
                            "Search the shed in Lumbridge Swamp",
                            "Kill a giant rat in Lumbridge Swamp",
                            "Cut down a dead tree in Lumbridge Swamp",
                            "Light a campfire from normal logs in Lumbridge Swamp",
                            "Cook some rat meat on a campfire in Lumbridge Swamp",
                            "Craft a water rune at the Water Altar",
                            "Get a replacement ghostspeak amulet from Father Urhney",
                            "Taunt the demon at the top of the Wizards' Tower",
                            "Have Sedridor teleport you to the essence mine",
                            "Access the bank in Draynor Village",
                            "Have the Wise Old Man check your bank for unnecessary quest-related items",
                            "Discover what the Wise Old Man is watching through his telescope",
                            "Defeat a zombie in the sewers under the jail"
                    },
                    {
                            "Smith a steel longsword on the anvil in the jailhouse sewers",
                            "Take a ride on a gnomecopter",
                            "Use the Teleport to Lumbridge spell",
                            "Light a willow log fire in the Lumbridge Castle courtyard",
                            "Cook a lobster on the range in the Lumbridge Castle kitchen",
                            "Obtain an anti-dragon shield from Duke Horacio",
                            "Cut a willow tree east of Lumbridge Castle",
                            "Smelt a silver bar in the Lumbridge furnace",
                            "Craft a holy symbol in the Lumbridge furnace",
                            "Catch a salmon in the river to the east of Lumbridge Castle",
                            "Mine some silver from the mining spot north of Al Kharid",
                            "Mine some coal in the mining spot south-west of Lumbridge Swamp"
                    }
            },
            // Explorer's Rings 1-3
            // 500 any, 1k xp 30 or higher, 1.5k xp 35 or higher
            new Item[][]{
                    {new Item(13560), new Item(11185)},
                    {new Item(13561), new Item(11186)},
                    {new Item(13562), new Item(11187)}},
            "To start marking off tasks in your journal, speak to<br><br>Explorer Jack near the Lumbridge General Store, Bob<br><br>in his axe store or Ned in his house in Draynor Village.", // todo made up, can't find source
            // Explorer Jack, Bob, Ned // todo more accurate dialogues for these guys
            new int[]{7969, 519, 743}
            /**
             * Secondary Rewards
             * Beginner
             * - Explorer's ring 1 when worn replenishes 50% run energy per charge once a day
             * - Explore emote unlocked
             * Easy
             * - 50% run energy twice a day
             * - Low Level Alchemy 30 times per day without runes
             * - 10% Chance of extra rune (per essence) - air,earth,fire,water
             * Medium
             * - 50% run energy thrice a day
             * - 30 low alch per day
             * - 10% Chance of extra rune (per essence) - air,earth,fire,water
             * - cabbage port
             */

    ),
    // https://2009scape.wiki/w/Falador_achievements?oldid=900390
    FALADOR("Falador", 23,
            new String[]{"Easy", "Medium", "Hard"},
            new String[][]{
                    {
                            "Buy a farming amulet from Sarah on the farm north of Port Sarim",
                            "Buy a stat-boosting beer from a waitress in the Rising Sun Tavern",
                            "Buy a black chainbody from Wayne's Chains, and try it on in the shop",
                            "Climb to the top of the White Knights' Castle",
                            "Discover your family crest from Sir Renitee",
                            "Enter the mole's lair under Falador Park",
                            "Feed Ridgeley, the hairdresser's pet",
                            "Fill a bucket from the pump north of the west Falador bank",
                            "Heal an elemental wizard by casting an appropriate elemental spell on him",
                            "Kill a duck in Falador Park",
                            "Kill a highwayman on the road south of Falador",
                            "Make an air tiara",
                            "Pop a party balloon",
                            "Recharge your Prayer points at the altar south-west of Port Sarim",
                            "Take the boat to Entrana"
                    },
                    {
                            "Craft a fruit basket using the loom at the farm north of Port Sarim",
                            "Crawl under Falador's south wall",
                            "Grapple up, and then jump off the north Falador wall",
                            "Increase your reputation with the White Knights by killing a black knight",
                            "Kill an ice giant in the Asgarnian Ice Dungeon",
                            "Light a bullseye lantern in the Chemist's",
                            "Pickpocket a Falador guard",
                            "Place a scarecrow to protect your sweetcorn as it grows in the patch north of Port Sarim",
                            "Salute Sir Tiffy Cashien while wearing full initiate armour",
                            "Smith blurite crossbow limbs on Thurgo's anvil",
                            "Take a free trip to Musa Point with a Ring of charos (a)", // academy: 2009's task again (Garden of Tranquillity); a Teleport to Falador stand-in already ticked stays ticked
                            "Visit the Port Sarim rat pits"
                    },
                    {
                            "Ascend the Dark Wizards' Tower while wearing full proselyte armour",
                            "Change your family crest to the Saradomin symbol",
                            "Craft 196 or more air runes simultaneously",
                            "Cut down a yew or magic tree that you grew in Falador Park",
                            "Dial to the fairy ring on Mudskipper Point",
                            "Dye a cape pink with pink dye from Betty in Port Sarim",
                            "Enter the Mining Guild",
                            "Kill a mogre at Mudskipper Point",
                            "Kill a skeletal wyvern in the Asgarnian Ice Dungeon",
                            "Summon an ibis in the Port Sarim fish store"
                    }
            },
            // Falador Shields 1-3
            // 1k XP, 5k XP, 10k XP
            new Item[][]{
                    {new Item(14577), new Item(14580)},
                    {new Item(14578), new Item(14581)},
                    {new Item(14579), new Item(14582)}
            },
            "To start marking off tasks in your journal, speak to<br><br>Redbeard Frank outside the bar in Port Sarim, The<br><br>Chemist west of Rimmington, or Sir Vyvin's Squire in the<br><br>Falador Castle courtyard.", // todo made up, can't find source
            // Redbeard Frank, Chemist, Squire
            new int[]{375, 367, 606}
            /**
             * Secondary Rewards
             * Easy
             * - shield 1 restores 25% prayer daily, +3 prayer bonus
             * - shields have emotes when you wield and hit operate
             * Medium
             * - shield 2 restores 50% prayer daily, +5 prayer bonus
             * - 10% extra farming xp north of port sarim
             * Hard
             * - shield 3 restores 100% prayer daily, +7 prayer bonus
             * - can trade Mole Skins in to Wyson in exchange for white lily seeds and birds nest
             */
    ),
    // https://2009scape.wiki/w/Fremennik_achievements?oldid=877418
    FREMENNIK("Fremennik", 19,
            new String[]{"Easy", "Medium", "Hard"},
            new String[][]{
                    {
                            "Kill a cave crawler in the Fremennik Slayer Dungeon",
                            "Kill five rock crabs on the shore near Rellekka or on Waterbirth Island",
                            "Find the highest tree on the Fremennik mainland",
                            "View the rewards in the Barbarian Assault tutorial",
                            "Speak to Otto Godblessed about barbarian training",
                            "Collect three seaweed from the shore north-east of Rellekka",
                            "Find the Hunting Expert on the northern ice plains",
                            "Catch a fish off one of Rellekka's piers",
                            "Recharge your Summoning points near Rellekka's gate",
                            "Kill an adult black unicorn"
                    },
                    {
                            "Learn of the history of the Fremennik and the Outerlanders from Chieftain Brundt",
                            "Watch a shouting match between the Fremennik Isles tower guards",
                            "Interact with a pet rock",
                            "Make three vials in the furnace building at Rellekka",
                            "Make an offering of a raw bass to the Fossegrimen", // academy: 2009's task again (Garden of Tranquillity's Ring of charos (a)); a shark stand-in already ticked stays ticked
                            "Wear yak-hide armour and kill an ice troll",
                            "Make cheese in the dairy churn in Rellekka",
                            "Use a fairy ring to appear on a mountaintop, near the windswept tree",
                            "Look at Yrsa's options for recolouring your boots in her clothes shop in Rellekka",
                            "Successfully hunt a sabre-toothed kyatt",
                            "Steal a fish from the fishing stall in the Rellekka marketplace"
                    },
                    {
                            "Kill three dagannoths in the first layer of the Waterbirth Island Dungeon",
                            "Wear rock-shell, spined or skeletal armour and have the locals use an honorific with your Fremennik name", // academy: 2009's task again (the honorifics from the 2009-2010 wiki); a kurask stand-in already ticked stays ticked
                            "Complete the Barbarian Outpost Agility Course",
                            "Mine pure essence on Lunar Isle", // academy: 2009's again, now Lunar Diplomacy has built the Lunar Isle mine (a wallasalki kill stood in; done stays done)
                            "Make a barbarian pyre ship from arctic pine",
                            "Catch a tuna without a harpoon",
                            "Bake a pie using Magic",
                            "Kill a mithril dragon",
                            "Get mahogany from your Etceterian subjects" // academy: 2009's task again (Managing Miscellania); a leaping sturgeon stand-in already ticked stays ticked
                    }
            },
            // Fremennik sea boots 1-3
            // 5k, 10k, 15k xp
            new Item[][]{
                    {new Item(14571), new Item(14574)},
                    {new Item(14572), new Item(14575)},
                    {new Item(14573), new Item(14576)}
            },
            "", // todo
            // Council Workman, Yrsa, Advisor Ghrim  // TODO dialogues for all these
            new int[]{1287, 1301, 1375}
    ),
    // https://2009scape.wiki/w/Seers%27_Village_achievements?oldid=900527
    // https://www.youtube.com/watch?v=chYdp5HKJAg easy
    SEERS_VILLAGE("Seers' Village", 27,
            new String[]{"Easy", "Medium", "Hard"},
            new String[][]{
                    {
                            "Pick five flax from the flax field",
                            "Walk clockwise around the big mysterious statue",
                            "Have Sir Galahad make you a cup of tea",
                            "Take the poison chalice to King Arthur",
                            "Spin five bow strings",
                            "Fill five pots with flour from the Sinclair Mansion",
                            "Give five locals a glass of cider in the Foresters' Arms",
                            "Plant some jute seeds",
                            "Use the churn in the Sinclair Mansion garden",
                            "Buy a candle from the candle maker",
                            "Pray at the Seers' Village altar",
                            "Catch a mackerel"
                    },
                    {
                            "Use the Sinclair Mansion to Fremennik agility shortcut",
                            "Talk to Thormac the Sorcerer about making mystic staves",
                            "Transport a full load of coal to Seers' Village",
                            "Find the highest point in Seers' Village",
                            "Defeat each type of elemental in the Elemental Workshop",
                            "Teleport to Camelot",
                            "Kill one guard on each tower of the Ranging Guild using a longbow",
                            "Have the Ranging Guild competition judge congratulate you for acquiring over 1,000 archery tickets",
                            "Buy something from the ticket exchange in the Ranging Guild",
                            "Use a familiar to make a fire from maple logs within Seers' Village",
                            "Get a pet fish from Harry",
                            "Catch and cook a bass in Catherby"
                    },
                    {
                            "Teleport to the Ranging Guild",
                            "Cut five sets of yew logs",
                            "Fletch a magic shortbow in the Seers' Village bank",
                            "Enter the Seers' Village courthouse with your Piety prayer turned on",
                            "Use the fairy ring in McGrubor's Wood",
                            "Burn a magic log in Seers' Village",
                            "High Alch a magic shortbow in the Seers' Village bank",
                            "Catch five sharks in Catherby",
                            "Cook five sharks in Catherby using the cooking gauntlets",
                            "Charge five water orbs in one go",
                            "Use the grapple shortcut to get from the water obelisk island to Catherby shore"
                    }
            },
            // Seers Headbad 1-3
            // 1k 30 and up, 5k, 10k xp lamps
            new Item[][]{
                    {new Item(14631), new Item(14633)},
                    {new Item(14631), new Item(14634)},
                    {new Item(14631), new Item(14635)}
            },
            "To start marking off tasks in your journal, speak to<br><br>any seer in Seers' Village, Stankers by the coal<br><br>trucks or Sir Kay in Camelot.", // todo made up, can't find source
            // Seer, Stankers, Sir Kay
            new int[]{388, 383, 241}
            /**
             * Secondary Rewards
             * Easy
             * - 30 flax a day from Flax (Geoffrey)
             * Medium
             * - 60 flax a day from Geoffrey
             * - 10% more experience cutting maples while wearing Seer's Headband
             * - Extra log given when cutting normal trees in Seer's Village
             * Hard ( see https://www.youtube.com/watch?v=64tRpc6oASM )
             * - 120 flax a day from Geoffrey
             * - Significant increase in speed spinning wheel in Seer's village
             * - Enhanced Excalibur - lady of the lake
             */
    );

    /**
     * The name of the diary.
     */
    private final String name;

    /**
     * The child id.
     */
    private final int child;

    /**
     * Level names
     */
    private final String[] levelNames;

    /**
     * The achievement descriptions.
     */
    private final String[][] achievements;

    /**
     * The item rewards.
     */
    private final Item[][] rewards;

    /**
     * The info to start the diary.
     */
    private final String info;

    /**
     * The npcs for the task levels.
     */
    private final int[] npcs;

    /**
     * Constructs a new {@code DiaryType} {@code Object}
     *
     * @param name         the name of the diary.
     * @param child        the child id.
     * @param achievements the achievements.
     * @param rewards      the rewards.
     * @param info         the info about the diary.
     * @param npcs         the npcs for the task levels.
     */
    DiaryType(String name, int child, String[] levelNames, String[][] achievements, Item[][] rewards, String info, int[] npcs) {
        this.name = name;
        this.child = child;
        this.levelNames = levelNames;
        this.achievements = achievements;
        this.rewards = rewards;
        this.info = info;
        this.npcs = npcs;
    }

    /**
     * Gets the diary type for the child id.
     *
     * @param child the child.
     * @return the diary type.
     */
    public static DiaryType forChild(int child) {
        for (DiaryType type : values()) {
            for (int i = 0; i < 4; i++) {
                if (child == type.getChild() + i) {
                    return type;
                }
            }
        }
        return null;
    }

    /**
     * Gets the npc for the level.
     *
     * @param level the level.
     * @return the npc id.
     */
    public int getNpc(int level) {
        return npcs[level];
    }

    public boolean hasRewardEquipment(Player player) {
        for(Item[] tier : getRewards()) {
            for(Item item : tier) {
                if(!item.getName().toLowerCase().contains("lamp") && player.hasItem(item)) return true;
            }
        }
        return false;
    }

    /**
     * Gets the rewards for the task level.
     *
     * @param level the level.
     * @return the rewards.
     */
    public Item[] getRewards(int level) {
        return rewards[level];
    }

    /**
     * Gets the achievements for the task level.
     *
     * @param level the level.
     * @return the achievements.
     */
    public String[] getAchievements(int level) {
        return achievements[level];
    }

    /**
     * Gets the achievements.
     *
     * @return the achievements
     */
    public String[][] getAchievements() {
        return achievements;
    }

    /**
     * Gets the rewards.
     *
     * @return the rewards
     */
    public Item[][] getRewards() {
        return rewards;
    }

    /**
     * Gets the name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Get the level names
     *
     * @return the level names
     */
    public String[] getLevelNames() {
        return levelNames;
    }

    /**
     * Gets the info.
     *
     * @return the info
     */
    public String getInfo() {
        return info;
    }

    /**
     * Gets the child.
     *
     * @return the child
     */
    public int getChild() {
        return child;
    }

    /**
     * Gets the npcs.
     *
     * @return the npcs
     */
    public int[] getNpcs() {
        return npcs;
    }
}