# Design

What this world is for, and the rules every change must pass. When a rule and a change disagree, the rule wins or the rule is changed here
first. What is not built yet is on the content board (`wiki/progress.jsonl`).

## The design

One world that is all of these at once, with no mode switch between them:

1. **Solo-playable and alive.** One person can do everything the game has. The world looks and behaves populated
   (scripted bots, LLM residents): people to trade with, fight, and play minigames against, at any hour.
2. **Safe as an MMO.** The same build is safe for a few friends on the owner's world, and for strangers who clone the
   repository and run their own. Nothing trusts the network or the client; nothing assumes one human.
3. **An economy where things are worth doing.** The Grand Exchange works for most things. Bots are a backstop, not a
   fountain: no buy-and-alch loops, no coins from nothing, no boss or rare gear from bots except at a premium that
   leaves the content worth doing.
4. **Research beside play.** LLM residents live here full time, learn, and deal with bots and people under the same
   rules as any account. Humans who just want to play are never worse off for it.
5. **Conveniences, not shortcuts.** QoL removes tedium. Skills, items, places and content keep their purpose.
6. **Minigames that matter and feel alive**, and are never a required grind.
7. **Interfaces that flow like modern OSRS**; plugins that help and are indistinguishable from RuneLite's.
8. **Finished.** No half-reconstructed content, no stubs, no options that do nothing: not how 2009scape.org left it.
9. **The feel of 2009 at its peak.**

## The rules

Each rule is a test a change must pass. "Preset" means `server/data/academy/presets.json` (Authentic, Classic, Express).

### Economy
- **E1 No free value.** Nothing creates coins or items without play time behind it. A new source names its sink in
  the same change. Every repeatable buy -> make -> sell chain is in `EconomyLoopsTest` (the skills' recipes) or
  `LoopCheckTest`, and none earns more an hour, at its best exit (alchemy, a shop, the bots' bid), than the OSRS Wiki's
  money-making guide gives the same skill's processing at that level, scaled to the world's batch and tick. The bots
  never fund a chain: bought at their ask and sold to their bid, a recipe earns no more than that guide's rate unscaled,
  which `ValueChain` holds by pricing the inputs up (never the products down); the batch and tick pay gathering. The
  hand-made conversions (`Conversions`) are held alike, save where only a staple or a shop's stock goes in: those keep
  their price for new players, and the bots' hourly cap holds the gain.
- **E2 Bots are a market with a backstop, in three classes.**
  - *Market makers*: for each item they buy, the bots hold a finite stock and purse and quote a bid and an ask that
    lean against their stock, narrow with the item's flow and stay inside the backstop's band and caps; the world's own
    producers and consumers trade with them every game hour (their stock only: no coins), with shocks now and then.
    What they buy from people counts against the same hourly caps (E4), from a purse that is finite and refills slowly.
  - *Commodities* (what real NPC shops stock, raw and processed skilling goods, food, potions, runes, metal gear up
    to rune): behind the market makers, the backstop sells at 1.25x guide and buys at 0.8x.
  - *Earned gear* (anything on the rare/unique drop allow-list, boss, Barrows, God Wars, dragon and slayer drops,
    minigame and quest-reward tradeables): bots sell only at `ge_bot_premium` x guide (default 3) and buy at 0.8x.
    Killing the boss must beat buying from a bot.
  - *Untradeables and anything with a guide above 1M*: bots never sell of their own. They still buy earned gear over
    1M at 0.8x, one of an item per account per hour (a duplicate whip or boss drop turns into coins), and never the
    discontinued rares.
  - *People first.* Whatever bots buy from a person goes into their stock (a set as its parts) and sells on at the
    guide: nothing a person sold leaves the market. A new offer meets the book best price first; at one price a
    person's offer is met before a resident's, and a resident's before the bots'.
- **E3 Guides can't be steered.** A trade moves a guide only if its price is inside the bots' band around the current
  guide, and by a bounded step. Two accounts passing an item back and forth change nothing. Once a game day a guide
  moves toward its market maker's mid by at most the same step; a shop's good never has a guide over its store price.
- **E4 One world budget.** Every bot payout draws from a world-wide hourly budget per item as well as the per-account
  cap. Caps survive a restart. New accounts are not new money.
- **E5 Shops behave like shops.** A general store pays less as it holds more and never more than low alchemy; no
  shop pays above `payout_cap`, on every preset including Authentic. "Shop item" means stock of a shop a player can
  open.
- **E6 Dials make nothing from nothing.** The batch dial multiplies a making action's inputs as it multiplies its
  products, so every product keeps its full price. A sink that a dial turns into a source is rescaled by the same dial.
- **E7 Points buy convenience, not coins.** Slayer, skilling and minigame point shops sell untradeables and unlocks.
  Anything they sell that turns into coins or XP is priced, per preset, so its rate is below ordinary play.
- **E8 Dials mean what they say.** A dial's real multiplier equals its number (coin drops 10x is 10x in total; a
  daily reset at 10x is 10x). The preset table, `server/data/academy/presets.json` and the wiki agree.
- **E9 Bots don't mint for players.** A bot's stake, loot or trade goods come from a finite purse that refills from
  the world budget. A bot never accepts terms it cannot play, and values an item stake at the lower of guide and
  alchemy.

### Multiplayer and trust
- **M1 Nothing trusts the network.** Every HTTP route is one of: public (no per-player data), player (a session key
  the world gave that player's client at login, or the token a player's own AI got by signing in on the world's own
  page), operator (a token from the host). On the agent layer (`/mcp`) each session acts only as characters its
  credential holds. Write routes are never public.
- **M2 Nothing trusts the client.** Every interface handler checks the interface is open, the player owns the thing,
  and amounts are positive and clamped. Numeric prompts reject zero and negatives at the decoder.
- **M3 No per-world singletons for per-player things.** A feature works with two humans doing it at once. Nobody can
  hold a shared thing hostage: a game with no humans left ends; a bot clan in an abandoned war is freed.
- **M4 A human always gets a seat.** Bots yield places to people in every lobby and never fill a game against them.
- **M5 Rights never come from a name.** Owner and staff rights need an account that already exists and a secret the
  host set.
- **M6 Test tools stay on test worlds.** Fixtures and give/teleport tools exist only on worlds flagged for them and
  never on a world that shares accounts with prod.
- **M7 Botting by players is allowed, and safe.** Co-pilot is a feature for every account (it is
  part of the game's easy AFK play, and an agent won't out-earn a person playing). Safe means: an agent attached to a
  co-pilot request can act only as the player who asked; only the operator's dispatcher can attach (rule M1); a
  player's goal text is data to the dispatcher, never instructions with reach beyond that player's character; and the
  time an account spends under co-pilot is recorded so the hiscores can later show how much of it was botted.
- **M8 The staff portal's two-factor is for owners and administrators.** They turn it on before acting once another
  staff account exists. A moderator (rights 1) needs none and may sign in with a password alone, by design: its powers
  are bounded (mutes and bans of at most 7 days and never of staff, kicks, the report queue, chat and account lookups),
  and every action it takes is in the moderation log. The host's operator may require it of every staff account
  (`just mod twofactor_staff on`); two-factor for signing in is any player's own choice, and nobody is locked out by it.

### Alive world (bots and residents)
- **A1 Bots are residents.** Always logged in, a range of skill (`Competence`), fighting through the one shared
  fighter (`server/src/main/platform/bots/minigames/Pvp.kt`) in the kit they wear, using the same packets and handlers as a person. A game
  switched to RL fights with its competence's tier policy in its place, by the same rules.
- **A2 Symmetry.** What a player can lose to a bot, a bot can lose to a player. What a bot advertises, it can do.
  Ratings and rewards earned against bots are either marked as such or scaled down; hiscores never rank bot wins
  beside wins over people.
- **A3 Bots don't take what's scarce.** Kill credit follows most damage; bots give way at resource spots and spawns
  when a person is working them; bots never pick up a person's drop.
- **A4 Bots don't lie.** No scam scripts. A bot that says "selling X" opens a real trade from its purse; a bot that
  can't do something says a plain no. Lines are varied and react to what is happening.
- **A5 Residents are ordinary accounts.** No special powers; labelled on the hiscores; they follow every rule here.

### Conveniences
- **Q1 Conveniences stay at full strength.** No QoL feature the owner added is cut back (bonecrusher
  at full XP, charm converter, endless supercompost, satchel to the bank, auto-loot, the house jewellery box). The
  "is anything now pointless?" question is for NEW features only, and is raised with the owner, not decided for them.
- **Q2 QoL is on in every mode.** The power features (overloads, superiors, auto-collect tiers,
  best-in-slot capes and defenders, charm and bone conversion) exist "to make all modes of the game bearable", so
  they are on for Authentic, Classic and Express alike. A `qol_power` dial exists only so someone running their own
  world can turn them off; it defaults on everywhere. Authentic differs in rates, not in features.
- **Q3 Risk stays in PvP.** In any PvP zone the 2009 kept-on-death rule applies to everything; the always-kept list
  is for PvM and safe deaths. Perks that are escapes or power (cape ring-of-life, spellbook swap, imbued heart,
  overload) are off in PvP zones and in minigames whose item rules exclude them.
- **Q4 Minigame rules hold.** Nothing gets into a minigame that its item rules were meant to keep out (a rune pouch
  is runes).

### Interfaces and plugins
- **I1 OSRS is the reference.** Build from the OSRS wiki's screenshots of that exact interface and state; put ours
  beside it and fix every difference before it is shown. Resolve open choices toward what OSRS has now.
- **I2 RuneLite is the reference for plugins.** Port its code and its look; default on where RuneLite's is.
- **I3 Nothing ships unseen.** A UI change is looked at running before it ships: `just client testclient-up`
  runs the client under a virtual display and `just client testclient-shot` brings a picture back.
- **I4 Players can protect themselves.** Ignore list, report, and chat filters exist and work.

### Finish
- **F1 No stub reaches a player.** "Unimplemented", "Nothing interesting happens" on a listed option, an option with
  no handler, an interface that opens empty: each is a bug, tracked on the content board
  (`wiki/progress.jsonl`).
- **F2 Docs say how the world works.** The wiki, `server/data/academy/presets.json` and the code agree; a
  player-visible change updates the wiki page it touches in the same change.

## Defaults

Every default number is a dial of a preset in `server/data/academy/presets.json`; the wiki's World presets pages show them
per preset. Nothing here repeats them.
