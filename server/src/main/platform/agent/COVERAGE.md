# Agent tool coverage

One row per thing a person can see or do in the client, and the tool that puts it within an agent's reach. The
harness's capability pass iterates over this table: `id` is stable, `how` is the call to make, `test` is the unit test
that proves it (`AgentToolGapsTest` unless another class is named; `-` where only a run on a world can).
Status: `tool` a named tool or field; `generic` the `interface` tool reads it and `press_button` clicks it, at the
interface ids given; `impossible` with the reason. Interface ids are the 530 cache's and only ids read from this
world's code are written here: where a row names none, the id is the one status reports under `open.interface` or
`overlay` once the screen is open. `interface` with no id lists what is open, and `interface {tab}` reads a side tab.

## Perception

| id | capability | status | how | test |
|---|---|---|---|---|
| P01 | Skill levels, boosted levels, xp, combat level | tool | `observe.skills`, `observe.combatLevel` | - |
| P02 | Hitpoints | tool | status `hitpoints`, `maxHitpoints` | - |
| P03 | Prayer points | tool | `observe.prayer.points`; `prayer` | observeShowsEquipmentBySlotBonusesAndPrayer |
| P04 | Run energy, run toggle, weight | tool | status `runEnergy`, `running`; `observe.effects.weight` | - |
| P05 | Special attack energy and toggle | tool | `observe.special`; `special` | observeShowsEquipmentBySlotBonusesAndPrayer, emotesSpecialAndDiaryAreReadAndClicked |
| P06 | Inventory with slot and each item's options | tool | `observe.inventory[].slot/options` | observeShowsEquipmentBySlotBonusesAndPrayer |
| P07 | Worn equipment by slot | tool | `observe.equipment[].slot/where` | observeShowsEquipmentBySlotBonusesAndPrayer |
| P08 | Equipment bonuses | tool | `observe.bonuses` (non-zero ones); the stats screen is `interface` 667 | observeShowsEquipmentBySlotBonusesAndPrayer |
| P09 | Bank contents, slot order, tabs, placeholders, presets | tool | `bank` (`items[].slot/tab/placeholder`, `viewingTab`, `presets`); the screen is `interface` 762 | theBankShowsTabsAndPlaceholdersAndItsScreenWithdraws |
| P10 | Bank PIN state | generic | `interface` on the open PIN pad; digits with `press_button` | - |
| P11 | GE own offers, history, the offer being set up | tool | `ge_status` (`slots`, `draft`), `ge_history` | theGrandExchangeScreenSetsUpAnOffer |
| P12 | GE prices | tool | `ge_book`, `price` | PricesTest |
| P13 | Shop stock and prices | tool | `shop`; the screen is `interface` 620 (stock on component 23) and 621 (backpack side) | aShopsStockIsReadThroughInterfaceAndBoughtWithItsButton |
| P14 | Reward-point shops (slayer, minigame rewards) | generic | `interface` on the open reward screen; `press_button` with the option it lists | - |
| P15 | Nearby NPCs: options, index, health, who they fight | tool | `observe.nearby.npcs[].index/hp/maxHp/inCombat/target`; `observe {name, all}` lifts the cap | npcsCarryIndexAndHealthAndInteractTakesTheIndex |
| P16 | Nearby players: gear, skull, overhead prayer, in combat | tool | `observe.nearby.players[].skulled/inCombat`; `examine {target: player}` | anItemIsUsedOnAPlayerExaminedAndMoved |
| P17 | Nearby objects, including those without options | tool | `observe.nearby.objects`; `observe {all: true}` | - |
| P18 | Ground items | tool | `observe.nearby.items`; `observe {all: true}` | - |
| P19 | Examine text | tool | `examine` | anItemIsUsedOnAPlayerExaminedAndMoved |
| P20 | Chat: game messages | tool | status `messages` | - |
| P21 | Chat: public, private | tool | `chat` and `pm` events | - |
| P22 | Chat: clan | tool | `chat` event with `clan` (the owner's name); the layer's own Bots channel has none | - |
| P22b | What NPCs call out over their heads | tool | `shout` events; `wait_event {kinds}` | anNpcsShoutNearbyIsAnEvent |
| P22c | A boss's attack on its way (Theatre of Blood), and what each of its rooms holds (the Maiden's blood, the Bloat's round and falling flesh, the Nylocas' styles, Sotetseg's lit path, Xarpus's acid and stare, Verzik's phases, supplies, the vault's chests) | tool | `danger` events, `wait_event {kinds}`; `observe.theatre` | theMaidensRoomIsSeenAndFoughtThroughTheTools |
| P23 | Trade, duel and other requests | tool | `trade_request`, `duel_request`, `request` events; `wait_event {kinds}` | aTradeIsReadFromBothSidesAndAccepted |
| P24 | Dialogue text, choices, speaker | tool | status `open.text/options`; `interface` (where `chatbox`) for every line, the speaker's name included | aDialoguesOptionsAreReadAndChosen |
| P25 | Number and name prompts | tool | status `open.input` | - |
| P26 | Make menus | tool | status `open.make`; an older skill interface is `interface` on the open id | ProductionTest |
| P27 | Any open interface's text, buttons and item grids | tool | `interface` (main, tab, chatbox, overlay; `id`; `tab`) | aShopsStockIsReadThroughInterfaceAndBoughtWithItsButton |
| P28 | Overlays (minigame score, timer, points) | tool | status `overlay`; `interface` (where `overlay`) | observeShowsEffectsHintArrowAndOverlay |
| P29 | World position, place name | tool | status `x, y, z`; `observe.place` | - |
| P30 | Minimap blacked out | tool | `observe.effects.minimapHidden` | - |
| P31 | Minimap icons | impossible | drawn by the client from the map files, never sent; `places`, `find` and `lookup` answer what the icons do | - |
| P32 | Hint arrow | tool | `observe.hintArrow` | observeShowsEffectsHintArrowAndOverlay |
| P33 | Quest list, stage | tool | `quests` | QuestHelperTest |
| P34 | Quest journal as drawn | generic | click the quest in the quest tab (`interface {tab: quests}`, `press_button` 274), read `interface` 275 | - |
| P35 | Diary progress and tasks | tool | `diary` | emotesSpecialAndDiaryAreReadAndClicked |
| P36 | Skill guides | generic | `press_button` on the stats tab (`interface {tab: stats}` lists the skills), then `interface` on the guide that opens | - |
| P37 | Combat: target and its health, who attacks you | tool | `observe.combat`; `damage_dealt`, `kill`, `under_attack` events | aFightTellsItsTargetDamageDealtAndTheKill |
| P38 | Poison, disease, skull, teleblock, Wilderness level, multi-combat, auto-retaliate, stat boosts and drains | tool | `observe.effects` | observeShowsEffectsHintArrowAndOverlay |
| P39 | Prayers available and active, quick-prayers | tool | `prayer`; `observe.prayer` | observeShowsEquipmentBySlotBonusesAndPrayer |
| P40 | Spellbook, autocast spell | tool | `observe.spellbook`, `observe.autocast`; a miss in `cast_spell` lists the spells | observeShowsEquipmentBySlotBonusesAndPrayer |
| P41 | Friends, ignore list, clan members | tool | `friends`, `clan` | emotesSpecialAndDiaryAreReadAndClicked |
| P42 | Death and respawn | tool | `died` event; `observe.effects.dead`; position afterwards | - |
| P43 | Items kept on death, gravestone | generic | `press_button` 387 component 52 opens `interface` 102 (items kept); a gravestone is an object in `observe` | KeptOnDeathTest |
| P44 | Random events | tool | `observe.randomEvent` | - |
| P45 | Emotes unlocked | tool | `emote` (no name) | emotesSpecialAndDiaryAreReadAndClicked |
| P46 | Music unlocked | generic | `interface {tab: music}` | - |
| P47 | Collection log | tool | `collection_log` (total, categories, a category's items and counters) | theCollectionLogIsRead |
| P48 | House: rooms, furniture, building mode | generic | furniture and hotspots are objects in `observe`; the build menu is `interface` 396, rooms 402; house options `interface` 398 | - |
| P49 | Familiar: which, time left, special points, what it carries | tool | `observe.familiar` | - |
| P50 | Slayer task, kill counts | generic | `inventory_option` on the enchanted gem (a dialogue); the rewards screen with `interface` when open | - |
| P51 | Toolbelt, rune pouch, satchel (academy features) | generic | `interface` on each one's open interface | - |
| P52 | Varps, varbits, saved attributes | tool | `vars` (fixture worlds); `wait_event {until: {varbit, value}}` anywhere | fixturesSetPointsAndVarsReadThemBack |
| P53 | Experience gained, kills, damage dealt, interface opened or closed | tool | `xp`, `kill`, `damage_dealt`, `interface` events | eventsTellXpAndInterfacesAndWaitEventTakesThem, aFightTellsItsTargetDamageDealtAndTheKill |
| P54 | Hiscores (the website's rankings, the AI share) | tool | `hiscores` | theHiscoresFindACharacter |

## Action

| id | capability | status | how | test |
|---|---|---|---|---|
| A01 | Walk, long travel | tool | `walk_to`, `travel_to` | - |
| A02 | Run toggle | tool | `run` | - |
| A03 | Rest | impossible | build 530 has no Rest: its run orb (750:1) has the one option "Turn run mode on" and the server only toggles run (MainGameInterface); resting and musicians came later in 2009 | - |
| A04 | Every NPC option, one of several alike | tool | `interact` (`index` picks the NPC) | npcsCarryIndexAndHealthAndInteractTakesTheIndex |
| A05 | Every object and ground-item option | tool | `interact` | - |
| A06 | Every player option | tool | `player_option` | - |
| A07 | Use item on item, NPC, object, ground item | tool | `use_item` | - |
| A08 | Use item on player | tool | `use_item {target: player}` | anItemIsUsedOnAPlayerExaminedAndMoved |
| A09 | Every inventory option | tool | `inventory_option`; a chosen slot: `press_button` 149 component 0 with `slot`, `item` | - |
| A10 | Unequip, Operate, other worn-item options | tool | `inventory_option` Remove/Operate; `press_button` 387 component 28 with `slot`, `item`, `opcode` 81 or 206; the stats screen 667 component 14 | aButtonPressCarriesItsItem |
| A11 | Move, swap, insert items; drag onto a bank tab | tool | `move_item` | anItemIsUsedOnAPlayerExaminedAndMoved |
| A12 | Bank deposit, withdraw, noted; a Group Iron Man's group storage | tool | `bank_deposit`, `bank_withdraw` (`side` group: the group's storage, which `group_ironman` and `bank` list); on the screen: `press_button` 762 component 73 (withdraw) and 763 component 0 (deposit) with `slot`, `item` | theBankShowsTabsAndPlaceholdersAndItsScreenWithdraws, theBankToolsUseTheGroupsStorage |
| A13 | Bank tabs, placeholders, presets, search, deposit-all | generic | `press_button` 762: tab buttons 41 down to 25 (tab n is 41 - 2n), the academy buttons 103-110; read back with `bank` | theBankShowsTabsAndPlaceholdersAndItsScreenWithdraws |
| A14 | GE buy, sell, modify, collect, abort | tool | `ge_offer`, `ge_modify`, `ge_abort`, `ge_collect`; on the screen (105): a slot's Buy 30/46/62/81/100/119 or Sell 31/47/..., `ge_select`, quantity 157-170, price 171-185, Confirm 190; read back with `ge_status.draft` | theGrandExchangeScreenSetsUpAnOffer, aLiveOfferIsModified |
| A15 | Shop buy, sell | tool | `shop_buy`, `shop_sell`; on the screen: `press_button` 620 component 23 / 621 component 0 with the option from `interface` | aShopsStockIsReadThroughInterfaceAndBoughtWithItsButton |
| A16 | Trade: request, offer, remove, accept both screens, decline | tool | `player_option` "Trade with"; `trade {action}` | aTradeIsReadFromBothSidesAndAccepted |
| A17 | Duel: challenge, rules, stake, accept | generic | `player_option` "Challenge"; `duel` reads it; rules and stakes `press_button` on 631 (staked) or 637 (friendly), confirm 626 / 639 | emotesSpecialAndDiaryAreReadAndClicked |
| A18 | Dialogue continue, choose | tool | `dialogue_continue`, `dialogue_choose` | aDialoguesOptionsAreReadAndChosen |
| A19 | Number and name prompts | tool | `input` | - |
| A20 | Any interface button, with slot, item and option | tool | `press_button`; `interface` lists the buttons | aButtonPressCarriesItsItem |
| A21 | Prayers on and off | tool | `prayer {name, on}` | observeShowsEquipmentBySlotBonusesAndPrayer |
| A22 | Quick-prayers: toggle, set up | generic | `press_button` 749 component 1 (option 0 toggle, 1 set up), then the prayers on 271; read back with `prayer.quick` | QuickPrayersTest |
| A23 | Cast spells | tool | `cast_spell` | AgentToolsTest |
| A24 | Autocast set-up | generic | `press_button` on the weapon tab (`interface {tab: combat}`), then the spell on the list that opens; read back with `observe.autocast` | - |
| A25 | Combat style, auto-retaliate | tool | `combat_style`; auto-retaliate `press_button` on the weapon tab; read back with `observe.effects.autoRetaliate` | - |
| A26 | Special attack | tool | `special {on}` | emotesSpecialAndDiaryAreReadAndClicked |
| A27 | Familiar: summon, special, call, dismiss, store and take | tool | `inventory_option` Summon; `familiar_special`; `press_button` 662 (call 51, dismiss 53, take all 67); the store screen with `interface` when open; read back with `observe.familiar` | - |
| A28 | Emotes | tool | `emote {name}` | emotesSpecialAndDiaryAreReadAndClicked |
| A29 | Chat, PM, clan chat | tool | `chat`, `pm`, `clan {say}` | emotesSpecialAndDiaryAreReadAndClicked |
| A30 | Friends, ignore, clan join and leave | tool | `friends {action}`, `clan {action}` | emotesSpecialAndDiaryAreReadAndClicked |
| A31 | Clan rank, kick, chat set-up | generic | `interface` 590 (clan set-up, from the clan tab) and `press_button` | - |
| A32 | Login, logout | tool | `login`, `logout` | - |
| A33 | World hop | impossible | one live world and one dev world on separate ports: `logout`, then `login` on the other | - |
| A34 | Settings (accept aid, chat effects, academy All Settings) | generic | `interface {tab: settings}`, `press_button` | - |
| A35 | Client-only settings (brightness, audio, window mode) | impossible | they change nothing on the server and an agent has no client | - |
| A36 | Skilling make menus | tool | `make` | ProductionTest |
| A37 | House building, rooms, furniture | generic | `interact` Build; the menu is `interface` 396 (furniture) / 402 (rooms), chosen with `press_button` | - |
| A38 | Minigame lobbies, rewards and overlays | generic | world clicks with `interact`; the lobby or reward screen with `interface` and `press_button`; score, timer, wave and points with `interface` (where `overlay`): Castle Wars 57/58/59, Pest Control's lander 407, Duel Arena 631/637; the others by the id status reports | observeShowsEffectsHintArrowAndOverlay |
| A39 | Sliding puzzle the server can solve | tool | `solve_puzzle` | - |
| A40 | Other puzzles (clue puzzle boxes, light boxes) | impossible | not built in this world: no item opens a puzzle board (the 2009 puzzle-box clue people complete their step at once, `server/src/main/content/clue/TextClues.kt`; progress board `m-treasure-trails-clues`) | - |
| A41 | Quest puzzles with a server answer | tool | `quest_helper.clicks`, then `press_button` or `interact` | QuestHelperTest |
| A42 | Mazes, trap floors | tool | `travel_to`; `quest_helper.safe_tiles` | - |
| A43 | Cutscenes | tool | status `busy: locked`; `dialogue_continue` | - |
| A44 | Stage a character (fixture worlds) | tool | `setup` (stats, items, worn, quests, varps, attributes, hitpoints, prayerPoints, runEnergy, specialEnergy, slayerPoints, slayerTask, skillingPoints, skillingTask, unlocks, spellbook, pet, bankPin, house, fightCaves, corp, kbd, dagannothKings, kalphiteQueen, chaosElemental), `state_save`, `state_load`; `guide_draft` (a player's draft guide for `quest_helper`) | fixturesSetPointsAndVarsReadThemBack, setupGivesSkillingAndObserveTellsIt, fixturesGiveAPetWornItemsABankPinAndAHouse, aGuideDraftIsWrittenReadAtOnceListedAndRemoved |
| A45 | Report a bug (the client's ::bug and its key) | tool | `report_bug` (the world saves the character's state and surroundings with the text; no screenshot) | reportBugFilesAReportForTheAgentsCharacter |
| A46 | Quest speedruns (the Questing world) | tool | `questing_start` (quest, standard or open with worn and inventory, source resident, rl or scripted), `questing_status`; a player's AI's `questing` (the window's Set up and Start, abandon, reset) | QuestingTest |
| A47 | Slash commands (/all, /clan, /private, /reply, /bankprivacy, /groupfinder, /help) | tool | `command`; /copilot stays the person's | aSlashCommandRunsAsTypedAndCopilotStaysThePersons |
| A48 | Group Finder: join, invite, loot rule, place, ready, teleport; duel match and fight | tool | `group {action}` | aGroupLeaderInvitesSetsTheLootAndADuelSearchIsLeft |
| A49 | Boss rooms: public room, a private instance for a fee, a team-mate's instance | tool | `interact` on the door, then `dialogue_choose` (a player's own AI is asked as its player is; residents go in by themselves) | aBossDoorAsksAPlayersOwnAi |
| A50 | Questing Reward Shop, Diango's holiday reclaim | tool | `interact` Eliza Trade, `questing_shop {buy}`; Diango's window, `reclaim {item}` | theQuestingShopSellsAndDiangoHandsBack |
| A52 | Rewards for points, tokens or tickets: Slayer and Skilling masters, Pest Control, Barbarian Assault, Mage Training Arena, Soul Wars, Fist of Guthix, Stealing Creation, Dungeoneering, Runecrafting Guild, Vinesweeper, Agility Arena, Questing | tool | the masters' by name: `rewards {of, buy, cancel_task}`; every window: `observe` (`open.window`) and `interface` name its rows, prices and buttons (`platform.agent.RewardWindows`), `press_button` | aRewardsWindowIsReadAndBoughtFromByName, everyRewardsWindowNamesWhatItSells |
| A51 | Beta's test account (Beta only) | tool | `beta_tester` (the kit of platform.beta.Tester; `just beta-tester` runs it) | TesterTest |
