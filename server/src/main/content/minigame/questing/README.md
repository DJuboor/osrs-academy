# Questing: quest speedruns

The Questing world (deploy/config.py's `quest` role, world 8, listed as "Questing", activity "Quest Speedruns",
the switcher's teal star): Express's accounts, its own characters (`saves: own`), Express's rules with no quest done at
login (`QuestsComplete` skips it), no ambient bots. A new character skips Tutorial Island to Lumbridge
(`TutorialLoginCheck`, as OSRS's speedrunning worlds do).

- **Kits** (`Kits.kt`, `server/data/questing/kits.json`): a row a quest. Standard is the quest's fixed kit: OSRS's
  speedrun kit for the seven quests OSRS timed (Cook's Assistant, Ernest the Chicken, Vampire Slayer, Black Knights'
  Fortress, Demon Slayer, Prince Ali Rescue, Dragon Slayer; 530 has no stamina potion, so super energy stands in), with
  OSRS's trophy times; every other quest with a quick guide has a kit `derived` from its requirements (its skill levels,
  combat skills 40 where it fights, Agility 30, its items, its quests done, `questPoints` quests done for the run, the
  guide's `{stage:0}` step's tile). A quest with no row is derived from its guide as the world runs, so a new quest is
  listed by itself; the guides are read once at startup off the game thread (`Kits.warm`). Dream Mentor has none: its
  guide starts nowhere. Every kit is completed from what its quest asks (`complete`), whatever its row says: the skills
  and quest points of the game's own requirements (`QuestRequirements`) and of its guide, the quests both name done
  with every prerequisite's own prerequisites, and a derived kit carries the guide's items and recommended items it
  lacks; where the guide fights (a `fight` or an Attack step), the combat skills are 0.4 of its toughest foe's level
  (40 to 75). A kit whose guide fights is dressed (`outfit`): the recommended wearables, then a scimitar and
  helm, chainbody, platelegs and kiteshield of the best metal its Attack and Defence wear (up to rune), amulet of
  strength, leather gloves and boots, in empty slots only; and food up to 10 lobsters, or 15 sharks against a level
  100 foe (the recommended first). Every pack fits 28 (`fit`): stacks noted where they can be, then spare food and
  potions banked, the quest's own items and a fighting kit's food after them, its last five meals last. `QuestingTest.everyKitHoldsWhatItsQuestAsks` sets every kit up and
  checks it against the quest's start check, its requirements and its guide. The skills read are the guide's
  `requirements.skills`: a level its notes state belongs there too, and `everyLevelAGuidesNotesStateIsInItsKit` names any
  the kit lacks, but the optional ones it lists. `length` (OSRS's)
  groups the quest list. Open is Standard's levels, quests and tile with the runner's own worn and carried items:
  tradeable, in the cache, 28 carried, wearable with Standard's levels; bracketed by value (<= 100k, <= 1M, any) at
  the season's price sheet: Express's guide prices, frozen by Express (`world.questing_prices`) the first time it starts in
  a calendar quarter, in table `questing_prices` (`Questing.prices`; until one exists, this world's own).
- **The world's rules** (`QuestingRules.kt`, OSRS's speedrunning worlds'): every account is treated as an ironman (no
  trade, no GE); no PvP; Castle Wars, the Duel Arena, the Party Room, Fight Pits, Trouble Brewing, Clan Wars and
  Bounty Hunter closed (the Rat Pits stay: Ratcatchers needs them); shops never sell out and delete what is sold to
  them; a floor spawn is each player's own (taken, it stays for others and comes back for the taker after its respawn
  time); a run's dropped items are deleted when it ends; fires burn a minute and their ashes, like fired ammo, are the
  owner's alone; off a run, no experience and safe deaths; in a run a death is the normal one (OSRS's rule).
- **A run** (`Questing.kt`): the setup resets the character (every skill 1, Hitpoints 10, no quest done) and applies the kit
  through `Fixtures.setup`'s `kit` path, which holds only for the player being set up on this world. The clock is server
  ticks from the setup to the tick the quest's stage reaches 100 (`QuestRepository.stageListener`). Splits: each
  quest_helper guide step the run passes, else each stage change. A run has its own id (account and setup time).
- **Prerequisites**: any quest can be run; the kit sets its prerequisites done for the run only. Abandon run (the window's
  button in a run, `QuestingWindow.abandon`) asks as OSRS's Abandon Speedrun: Reset (`Questing.reset`, the same quest
  and kit from zero) or Abandon (`Questing.abandon`: unrecorded, the kit's items gone, at home). When a
  run ends (finished, a new setup or an abandon) the quest stages and what the kit set go back to their pre-run values. A
  logout pauses the run, as OSRS's speedrunning worlds do: it is saved with the character (`QuestingSave`) and goes on at
  the next login with the ticks it had, so a client taking over from its AI, a dropped connection and a restart or ship
  (whose downtime is logged-out time) keep it uncounted.
- **Records and points** (`QuestingStore.kt`): tables `questing_runs`, `questing_points`, `questing_awards`,
  `questing_unlocks`, `questing_builds` in the account database, which Express reads too. First clear 5 (any category);
  in Standard each trophy tier once (10, 30, 80, 200, diamond 0); a later Standard clear under bronze that wins no tier
  1, ten a day at most; a personal best nothing. Trophy times are OSRS's in ticks (its seconds / 0.6); an untimed
  quest's come from its first two weeks of Standard runs (diamond = best x 1.1).
- **The shop** (`QuestingShop.kt`): Questing Points buy OSRS's adventurer's outfits and giant stopwatch,
  the Questing cape and hood, of the old credit shop's list what nothing else gives (`RARE_ENTRIES`: Jangles, 1,500; a hard clue gives the partyhats, masks, cracker and santa hat), and Diango's whole holiday list by year (2008 100 to 2003 1,000; `TIER_YEAR` moves the rubber chicken to
  2004's tier); the five trophies are
  claimed free once every quest with trophy times meets the tier. One conditional spend on the ledger. On the main
  world a bought item goes in the pack; on Questing it is recorded, and reaches the main character through
  `Holiday.earned` at its next main-world login (`QuestingShopLogin`) or when Diango's window opens. Diango sells
  nothing for coins; his window lists the whole holiday list, yours bright with a free Take. Eliza (NPC 8729) runs the
  shop in Varrock Square on both worlds. The speedy teleport scroll (obj 16215, 600): its Read turns OSRS's speedy home
  teleport (cache seqs 11348-11351, spots 2109-2110) on and off for the character.
- **The objs** (`QuestingItems.kt`, `server/tools/cache/src/Edits.kt` `QUESTING_OBJS`, 16200-16222): OSRS's own models
  (52800-52848); the Questing cape and hood are the quest point cape's and hood's in teal and play its emote.
- **The windows** (`QuestingWindow.kt`, the client's `AcademyQuesting`, on 530's unused 767): quest select at login, kit select
  (Standard, Open with saved builds and the item search), the leaderboard (also Read on Varrock Square's noticeboard)
  and a run's kit with Copy kit, the shop; the quest tab's speedrun list (the client's `AcademyDiary`) and the Speedrun orb by the minimap (the client's
  `AcademyQuestingOrb`: a click on the window pane's unused child 900, `QuestingWindow.ORB`) open quest select, in a run too.
  Close on a page reached from quest select goes back to it. Saved builds are ten a
  quest per account (`QuestingBuilds.kt`).
- **The run's panel** (the client's `QuestingPlugin`): `GET /api/questing/run?player=` (the player's own route) gives the run,
  its splits, your best and the record split by split, and the next trophy.
- **Who ran it**: player (a client), resident, rl or scripted (an agent says which; scripted runs are on no board), copilot.
  An rl run is an `rl_` character's on a world with `world.questing_rl` (the quest role has it). A run during which
  another account of the same owner (an agent alt's `<owner> <role><n>`) or, for people, the same address is on the
  world is tagged multi: listed on the boards, unranked in Standard and holding no record there.
- **Bug reports** filed on this world carry the run (`Questing.report`): its id, quest, category, kit, ticks, split,
  guide and build, the guide step the player is on with its split and the quest stage at the top of the issue, whether
  the player is off the step's path or the last step's `expect` fails, the run's start in setup form in state.json, and
  the `questing` label; between runs, the last run's id.
- **Agents**: `questing_start` (the operator's), `questing_status`; a player's AI's `questing` runs the window's own Set up and Start (`QuestingWindow.start`), abandon and reset. **Boards**: `GET /api/questing/board?quest=&category=&bracket=&source=&limit=`; `GET /api/questing/records?category=` is every quest's record with who ran it and when (the website's speedrun board, web/README.md).
