# Notice

The server, the client and the RL kernel are modified versions or ports of open-source projects,
published under the GNU Affero General Public License, version 3 (`LICENSE`). The complete corresponding source is this
repository. A world run from it for other people must offer them that source (AGPL section 13). The repository's
original work is MIT (`LICENSE-MIT`, which lists it).

## What this is built from

| Part | Upstream | Licence | Forked at |
|---|---|---|---|
| Server (`server/`) | 2009scape, https://gitlab.com/2009scape/2009scape | AGPL-3.0 (`LICENSE`, unchanged) | `4082f9d19`, 2026-11-05 |
| Client (`client/`, with `client/lib/`) | 2009scape's rt4-client, https://gitlab.com/2009scape/rt4-client, itself a fork of Pazaz's RT4-Client, https://github.com/Pazaz/RT4-Client | AGPL-3.0 (`LICENSE`, unchanged) | `61b952d2`, 2026-09-17 |
| Client plugin layer and plugins (`client/src/main/java/net/runelite/`, `client/src/main/resources/net/runelite/`) | RuneLite, https://github.com/runelite/runelite | BSD 2-Clause (text below; each ported file keeps its own header) | |
| BA Minigame plugin (`plugins/baminigame/`, code and icons) | BegOSRS's Barbarian Assault Minigame, https://github.com/SkylerPIlot/Ba-Minigame | BSD 2-Clause (each ported file keeps its header) | `5ce2e61`, 2026-09-11 |
| BA Call Highlight plugin (`plugins/bacallhighlight/`) | Rugg0064's BA Call Highlight, https://github.com/rugg0064/ba-call-highlight | BSD 2-Clause (the ported file keeps its header) | `e98baa8`, 2023-07-16 |
| Emote Clue Items plugin (`plugins/emoteclueitems/`, code and icons) | Lars van Soest's Emote Clue Items, https://github.com/larsvansoest/emote-clue-items | BSD 2-Clause (each ported file keeps its header) | `2ab1220`, 2026-01-31 |
| Bank Memory plugin (`plugins/bankmemory/`, code and icons) | LazyFaith's Bank Memory, https://github.com/Lazyfaith/runelite-bank-memory-plugin | BSD 2-Clause (each ported file keeps its header) | `036fc3b`, 2026-09-29 |
| Map renderer (`web/map/renderer/`) | rs-map-viewer by dennisdev, https://github.com/dennisdev/rs-map-viewer | BSD 2-Clause (`web/map/renderer/LICENSE`) | |
| RL kernel (`research/rl/kernel/`) | a port of the server's combat and monster code | AGPL-3.0 (`LICENSE`) | |
| Agents, harness, RL (`research/rl/` but the kernel), deploy, the website (`web/` but the map renderer), the wiki's site and tools | original work | MIT (`LICENSE-MIT`) | |

## What was changed

- **Server.** Everything under `server/src/main/platform/` and `wiki/` is new: the agent layer (an MCP
  server inside the world), world presets and dials, scripted bots for minigames and the market, the route planner,
  quest helper, account groups, the live map's and hiscores' API, the deploy scripts and the wiki. Changes to inherited 2009scape
  files are marked in place with a `// academy:` comment. Quests, minigames and other game content were added under
  `server/src/main/content/`. The game cache (`server/data/cache`) is built by `server/tools/cache` from the first commit's (`server/tools/cache/base`).
- **Client.** Files named `Academy*.java` under `client/src/main/java/rt4/` are new; changes to inherited files are marked
  `// academy:`. RuneLite's plugin API was re-implemented on this client (the files under `net/runelite/` that begin
  `academy:` and carry no RuneLite header), and RuneLite plugins were ported onto it with their headers kept.
- **Map renderer.** `web/map/renderer/src/academy/` and the build configuration were added to rs-map-viewer; the rest is as
  upstream.

How much is new, measured: each `.kt`/`.java` file under `server/src/main/` matched by name against 2009scape at the
fork commit `4082f9d19`; a line counts as new when the upstream file lacks it, `package` and `import` lines left out.

| Part | Origin | New in this repository |
|---|---|---|
| `server/src/main/platform/` | new | 97% of 17.7k code lines |
| `server/src/main/content/` | 2009scape, extended | 38%: 665 new files (181k lines), 596 edited, 2,117 as upstream |
| `server/src/main/core/` (engine) | 2009scape | 1%: 153 files edited in place, marked `// academy:` |
| `research/agents/`, `research/harness/`, `research/rl/`, `deploy/`, `wiki/site/`, `web/` (but `web/map/renderer/`) | new | all |
| `web/map/renderer/` | rs-map-viewer | `src/academy/` (7.0k lines) |
| `client/` | rt4-client + RuneLite API | `Academy*.java` and `// academy:` edits |

## Content that is not under the AGPL

- **Game data and art** (`server/tools/cache/base`, `server/data/academy/sprites`, `server/tools/cache/osrs.zip`,
  `server/tools/cache/rs575`, `rs601`, `rs634`, `rs699` and `rs2013`, `server/tools/cache/models`, `client/sprites/`,
  `client/title/`, the RuneScape fonts): RuneScape and Old School RuneScape are
  Jagex Ltd's. These files are Jagex's game assets or are drawn from them; no licence to them is granted here.
- **Wiki text** (`wiki/data/snapshot-2009-02-01.jsonl.gz`, `wiki/data/ge-prices-2009.json`, `wiki/data/moves-2009.json`,
  `server/data/academy/transcripts`): from the RuneScape Wiki (runescape.wiki), CC BY-NC-SA 3.0; each page keeps its
  source revision. `wiki/data/2009scape-wiki.jsonl.gz`: from the 2009scape community wiki, CC BY-SA 4.0; each page links
  its original.

Assets, below, lists every bundled directory of third-party code and assets with its recorded origin.

## RuneLite

The files ported from RuneLite carry headers of this form, each with its own copyright holders:

```
Copyright (c) <year>, <RuneLite contributor>
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this
   list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
(INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

The client jar bundles these files in binary form, so this notice ships with it.

## Libraries

Bundled as files: JOGL and GlueGen (`client/lib/jogl-all*.jar`, `client/lib/gluegen-rt*.jar`; JogAmp, BSD 2-Clause with
third-party notices inside the jars), Gson (`client/lib/gson.jar`; Google, Apache-2.0), ConstLib
(`server/libs/repo/`; 2009scape's own). Fetched at build time and packed into the client jar: FlatLaf (Apache-2.0), Guava
(Apache-2.0), javax.inject (Apache-2.0), SLF4J (MIT), Apache Commons Text and Lang (Apache-2.0), JNA (Apache-2.0; its
Windows x64 library alone). The server's
dependencies are fetched by Maven (`server/pom.xml`), the wiki's and the agents' by uv (`pyproject.toml`), the map
renderer's by npm (`web/map/renderer/package.json`).

## Assets

A record of provenance for review, taken from the trees and from the commit that added each path
(`git log --diff-filter=A -- <path>`; "first" is the earliest adding commit). Nothing here was fetched, judged or
removed. "unknown" means neither the tree nor its history states it. In the client's table a path without `client/`
is under it.

## Server, wiki and map renderer

| Path | What it is | Origin as recorded | Licence |
|---|---|---|---|
| `server/tools/cache/base/` (31 files) | The game cache, RuneScape build 530, as this tree's first commit had it; `server/data/cache` is built from it | Upstream 2009scape: first `ab4b0c12e` 2021-12-20 ceikry "Re-add cache via git LFS". Edited since by `server/tools/cache` (`just server cache-edit`) | Jagex game data; no licence stated |
| `server/data/academy/sprites/item/` (15,938), `ui/` (3) | Every item icon, and three interface sprites (499, 818, 1407), as PNG | Exported from the cache: every item icon drawn the way the client does, and the sprite archive | Jagex game art; no licence stated |
| `server/data/academy/sprites/task/` (20) | The League's task icons | Eight are Old School RuneScape's hiscore icons (sprites 4267, 4282, 4284, 4287, 5629, 5630, 5854, 5859), read from an OSRS cache, chosen as RuneLite's hiscore panel names them (`HiscoreSkill`, BSD 2-Clause); the rest are copies of the item and interface sprites above (items 2347, 4037, 4315, 4675, 6523, 6964, 11169, 12852, 13401, 14107, 16301; interface 901) | Jagex game art; no licence stated |
| `server/data/academy/sprites/map/` (1,231) | The world map as images per map square | Drawn from the cache, as the minimap draws it | Jagex game art; no licence stated |
| `server/tools/cache/osrs.zip` (6,051 pieces) | Old School RuneScape cache entries (items, objects, interfaces, models, animations, sounds, two songs, and the map squares of the Ancient Prison, Zulrah's shrine, Zul-Andra and the six early bosses' lairs with their loc and floor definitions) imported into the 530 cache | Where the files were taken from: not recorded | Jagex game data; no licence stated |
| `server/tools/cache/models/` (159) | Models imported into the cache (cape emblem, minigame pieces and others) | Source of each model: unknown | unknown |
| `server/tools/cache/rs575`, `rs601`, `rs634`, `rs699` (their archives: 22,710 pieces, 68,405, 3,214 and 5,149) | Entries of later RuneScape caches (definitions, models, animations, sprites, map squares, music) that the cache tool ports into the 530 cache: Soul Wars and the curses (build 575), Dungeoneering (601), Korasi's sword and Daemonheim's music with its instruments and samples (634), the Polypore Dungeon (699) and others | Exported by `server/tools/cache/rs575_cache.py`, `rs601_cache.py`, `rs634_music.py` and `rs699_cache.py` from OpenRS2's archive: caches 2269 (9 December 2009), 263 (14 April 2010), 283 (9 December 2010) and 1610 (21 January 2012), as each script and `server/tools/cache/src/Rs575.kt` state | Jagex game data; no licence stated |
| `server/tools/cache/rs2013.zip` (2,065 pieces) and `rs2013/map/` (15) | Models, animations and interface entries of RuneScape's December 2013 cache (build 788): the Kalphite King, Rise of the Six, tier-90 gear | OpenRS2 cache 465 | Jagex game data; no licence stated |
| `server/data/configs/` (25), `server/data/botdata/` (7), `deploy/docker/global.sql` | Item, NPC, object, shop and drop tables; bot names and dialogue; the database schema | Upstream 2009scape, `b452bd670` 2021-03-07 onward; edited here | AGPL-3.0 with the server |
| `server/data/academy/item-values.json`, `wiki/data/ge-prices-2009.json` | Item values; Grand Exchange prices of 1 February 2009 | 2009 GE prices for 2,311 items from the RuneScape Wiki's Exchange pages; OSRS prices for 254 | RuneScape Wiki text and data: CC BY-NC-SA 3.0 (`wiki/tools/exchange.py`) |
| `server/tools/market/osrs-ge.json` | A market price snapshot of Old School RuneScape | Today's OSRS Grand Exchange prices from the OSRS Wiki's price data (prices.runescape.wiki), for items the 2009 Exchange did not list (`server/tools/market/values.py`) | not stated by the source |
| `server/data/academy/transcripts/` (5) | Quest dialogue transcripts as wikitext (King's Ransom, While Guthix Sleeps and others) | The wiki's transcript pages | RuneScape Wiki: CC BY-NC-SA 3.0; the dialogue itself is Jagex's |
| `server/data/academy/familiar-chat.json`, `collection_log.json` | Familiar dialogue; collection log layout | Built by `server/tools/familiar_chat.py`, `server/tools/collection_log.py` | Sources named in those scripts; licence not stated |
| `server/data/academy/transports.json`, `crossings.json`, `presets.json` | Travel links, crossings, world presets | Written here | AGPL-3.0 with the server |
| `wiki/data/snapshot-2009-02-01.jsonl.gz` | The RuneScape Wiki as it stood on 1 February 2009 | Fetched by `wiki/tools/snapshot.py` from runescape.wiki, per-page revision ids kept | CC BY-NC-SA 3.0 (`wiki/tools/snapshot.py`, the site footer in `wiki/site/serve.py`) |
| `wiki/data/moves-2009.json` | Page renames since 2009 | From runescape.wiki's move log by `wiki/tools/moves.py` | CC BY-NC-SA 3.0 |
| `wiki/data/2009scape-wiki.jsonl.gz` | 164 pages of the 2009scape community wiki | 216 pages fetched by hand, 164 kept (`wiki/data/import-audit.md`) | CC BY-SA 4.0 |
| `wiki/pages/` (585) | The wiki's own pages and quest guides | Written here; `server/src/main/content/README.md` names LostCity's 2004 scripts and the Quest Helper plugin's sources as references for quests. Whether any text was carried over: to be confirmed | Own text: with the repository. Any carried-over text: unknown |
| `wiki/static/` | The wiki's stylesheet and scripts, "in the OSRS wiki's skin" | Written here after the OSRS wiki's class names; whether any CSS was copied: unknown | unknown |
| `web/map/renderer/` (312) | rs-map-viewer, a WebGL map renderer, with `src/academy/` added | https://github.com/dennisdev/rs-map-viewer (`web/README.md`) | BSD 2-Clause, `web/map/renderer/LICENSE`, Copyright (c) 2022-2023 dennisdev |
| `web/map/renderer/src/media/RuneScape-*.ttf` (3), copied to `server/data/academy/fonts/` for the website | RuneScape fonts as TrueType | Came with rs-map-viewer | unknown (Jagex's typeface; the conversion's author is not stated) |
| `web/map/renderer/src/media/*.png`, `src/components/rs/**/*.png` (12), `public/favicon.*` | Interface art for the renderer's minimap and world map | Came with rs-map-viewer | unknown (game art) |
| `web/map/renderer/src/mapviewer/data/npc/npc-spawns-2009.json` | The 2009 world's NPC spawn list | Origin not recorded here; its licence file sits beside it | AGPL-3.0 (`npc-spawns-2009.json.LICENSE.txt`) |
| `server/libs/repo/` (ConstLib 1.4.34) | A small constants library of 2009scape's | Upstream: `efaf44fee` 2021-12-19 Woahscam | not stated; 2009scape's own |
| `server/mvnw`, `server/.mvn/wrapper/` | The Maven wrapper 3.3.4 | Maven Central (`org.apache.maven.wrapper:maven-wrapper-distribution:3.3.4`, sha1-checked); the jar and Maven 3.6.3 pinned by SHA-256 in `maven-wrapper.properties` | Apache-2.0 |
| `server/src/main/core/game/system/security/` (BCrypt) | Password hashing | Upstream; the file names its authors (jBCrypt) | ISC-style, in the file header |
| `server/data/botdata/botnames.txt`, `namesandarmor.txt`'s names | 64,494 made-up player-style names for bots | Generated here by a character model of upstream's list of real player names, every one checked to match no real name; the real names are not in this tree | this project's |
| `server/src/main/content/minigame/dungeoneering/` (`MonsterSounds.kt`, `ToxinMaze.kt`, `FloorMusic.kt`, `Critters.kt`, `Guardians.kt`, `Crossings.kt`, `Dungeon.kt`, `Provisions.kt`), `server/tools/cache/src/DgMusic634.kt`, `rs634_music.py`, `rs634/music/` | Daemonheim's monster, food and potion sounds; the toxin maze hurting only the living; 2010's battle, calm, boss and surface music in the cache, the music tab and the floors; 2010's floors and rooms: whole floors multi-combat, the ghosts, coloured ferrets, pondskaters and lodestone power rooms, the step off a lit fire | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `8f25080dd`, `3e31e842d`, `cc2dc45e3`, `e6a93bd89`, `e6c3e9b24`, `f6a6dfa75`, `5639dae73` | AGPL-3.0 |
| `server/src/main/platform/market/Conversions.kt` (poisoning weapons, combining kegs, recharging glory(t) and Pharaoh's sceptre, sacred and olive oil, combination runes, heraldic items), `server/tools/market/values.py` (the poisoned-form and keg rules) | Conversions between items that the Grand Exchange bots paid out on, priced level | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `e924cb224`, `e70da8d3a`, `14d3267d9` | AGPL-3.0 |
| `server/src/main/content/minigame/dungeoneering/` (`Supplies.kt`, `StartRoom.kt`, `Monsters.kt`, `Bosses.kt`, `Bridges.kt`, `Critters.kt`, `DgSpellbook.kt`, `Dungeon.kt`, `DungeonLayout.kt`, `DungeonMap.kt`, `ColouredRecess.kt`, `Poltergeist.kt`, `FurnishedBosses.kt`, `KinshipListeners.kt` and others), `server/data/configs/npc_configs.json`'s Daemonheim monsters | Daemonheim's start room (gear by the party's levels, its tables, fish, early-floor sets, coins and tools), its monsters (count, level, attack rate, targets beyond doors, the hydra's spit, the behemoth's eating), keys a room, the boss room's way out and ladder, the statue bridge, the chisel, staves and spellbook autocast, the coloured recess, the poltergeist's herbs, the Smuggler's values and the ring of kinship's Quick-switch | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `fb27a53cd`, `5f791295c`, `6e1d33e3a`, `7e0dc2b1a`, `a0cbba7ee`, `6a300c330`, `cf42a5c0d`, `dbf354f1d`, `76ce01b8d`, `6239dbaae`, `c7943aec4` | AGPL-3.0 |
| `server/src/main/platform/market/Conversions.kt` (toads, melons, pyre logs and recharging) | Those conversions in the market's loop check | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository) | AGPL-3.0 |
| `client/src/main/java/rt4/` (`client.java`, `AcademyChatWrap.java`, `Model.java`, `RawModel.java`, `SceneGraph.java`, `Loc.java`), `src/main/java/net/runelite/client/plugins/{droptable,hiscores}/`, item sprites in `server/data/academy/sprites/item/` | The frame's redraws marked without walking every interface; long chat lines wrapped; item icons drawn with their textures; a hovered friend's name kept; the map loading past a wide loc on the scene's edge; the drops panel by the cache's names and pictures; the hiscores panel in the Skills tab's order | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `01960b90a`, `97df9321a` | AGPL-3.0 |
| `server/src/main/content/` (`activity/jobs/`, `event/random/`, `system/groupfinder/`), the Woodcutting and Mining client plugins, the Splat icons (`sprites/item/13247-13250.png`), and the engine's friends, store saving, spell casting and bot stepping | Jobs three a day, kept in the save; no random event in a quest's place or by a bank, and Molly's door in Evil Twin; Group Finder's Pest Control places; skilling timers counting everyone online; the Splat icons; the friends list and the server's channel; the stores saved on a warned restart; two casts in one tick each from its caster; a bot's trade facing and its last diagonal step; the Muspah and Arrav quest rows | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository) | AGPL-3.0 |
| `web/static/site.js`, `web/map/renderer/src/academy/LiveMap*`, `wiki/site/render.py` | A wiki tile's pin opening the website's live map; nobody in the Wilderness on the live map; a big button keeping its words when clicked | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository) | AGPL-3.0 |
| `deploy/config.py` `caddyfile()`: the TLS proxy's `admin off` and the wiki's safety headers | The public proxy without its admin API, and the wiki's answers with the headers the website sends | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `c73072c75` | AGPL-3.0 |
| `web/serve.py` `Site.part`, `deploy/config.py` `site_dir` | A site's own pages and static files (`web.site_dir`) in place of the website's of the same name | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `45ef56d8c`, `513585e71`, `4314d9b66`, `d6f941da6` | AGPL-3.0 |
| `deploy/docker/world.subnet.yml`, `deploy/config.py` `env()`'s `WORLD_SUBNET` | A world's Docker network pinned to its config's `subnet` and `bridge`, for a host's firewall rules | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `b2fda1f68` | AGPL-3.0 |
| `server/src/main/platform/accounts/OwnerNetworks.kt`, `deploy/config.py` `caddyfile()`'s `@staff_away` | Owner and administrator logins only from `owner_networks`, the staff portal only from `web.admin_networks` | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `33df40a4b`, `ea01be29f`, `c2e5be83d` | AGPL-3.0 |
| `server/src/main/core/ServerConstants.kt` `STRANGE_BOX`, `UPDATE_CHAT_LINE`, `SHOP_PRICES_FROM_VALUE`; `content/event/random/StrangeBox.kt` `openWithoutPuzzle`; `core/game/shops/Shop.kt` `basePrice` | A world's own dials: no strange box, an update's countdown without its chat line, shops priced from the item's value | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `271c0cbf3`, `a3cea355f`, `bcc9cb780` | AGPL-3.0 with the server |

## Client

| Path | What it is | Origin as recorded | Licence |
|---|---|---|---|
| `client/src/main/java/rt4/` (non-`Academy*` files) | The deobfuscated build-530 client | Upstream: `e2d5c0a1` 2022-04-19 Pazaz "Initial deob and project structure" | AGPL-3.0 as published (`LICENSE`; `21576a7b` 2025-05-21 "Clarify license"); the client it was decompiled from is Jagex's |
| `client/src/main/java/net/runelite/` (432 main files; 362 with a RuneLite header) | RuneLite's plugin API and 41 plugins: agility, barrows, blastfurnace, boosts, cannon, cluescrolls, entityhider, fairyring, fishing, grounditems, groundmarkers, hunter, idlenotifier, interacthighlight, inventorytags, itemcharges, itemprices, itemstats, keyremapping, loottracker, mining, npchighlight, npcunaggroarea, objectindicators, opponentinfo, pestcontrol, playerindicators, puzzlesolver, regenmeter, runecraft, skillcalculator, slayer, statusbars, tileindicators, timersandbuffs, timetracking, woodcutting, worldhopper, worldmap, xpdrop, xptracker | Ported from RuneLite, each file with its header | BSD 2-Clause, header in each ported file |
| The 70 main files there without a header (and 30 tests) | The plugin layer re-implemented for this client (`RuneLite.java`, `PluginManager`, `EventBus`, `ConfigManager`, `ItemManager`, ...), the `droptable` and `questhelper` plugins, small event classes | Written here; 54 say so in an `academy:` comment. None had a header when added (checked against each file's adding commit). Sixteen say nothing: `api/Menu.java`, six `api/events/*`, three `client/events/*`, four `plugins/droptable/*`, `http/api/loottracker/GameItem.java` and `LootRecordType.java`; those that mirror RuneLite's classes by name are to be confirmed | With the repository, unless confirmed copied (then BSD 2-Clause) |
| `client/src/main/resources/net/runelite/` (67) | RuneLite's interface resources: icons, the look-and-feel properties, `runescape.ttf`, `runescape_bold.ttf` | From RuneLite | BSD 2-Clause (RuneLite); the fonts carry their own copyright string inside the file |
| `client/src/main/resources/skill_icons/` (26), `util/` (4), `saradomin.png` | Skill icons and small interface images | From RuneLite's resources | RuneLite ships them under BSD 2-Clause; the art is Jagex's |
| `sprites/osrs/` (272; 90003 and 90004 are the world map's key and overview buttons, cut from OSRS's own), `sprites/skills/` (23), `sprites/sprites.json` | Old School RuneScape item, boss and interface icons | Where each image was taken from (the OSRS wiki or the OSRS cache): not recorded | unknown (Jagex game art; OSRS wiki images are CC BY-NC-SA 3.0 if that is the source) |
| `sprites/academy/` (20) | The co-pilot tab's and quest tab's images | Laid out from OSRS's screen | unknown (made here or cut from screenshots: to be confirmed) |
| `src/main/resources/.../skillcalculator/skill_*.json` | The Skill Calculator's data, made from the world's own tables by a script since removed (it read paths the content has left) | Written here | With the repository |
| `lib/jogl-all*.jar`, `lib/gluegen-rt*.jar` (16) | JOGL 2.6.0 and GlueGen with natives | Maven Central, `org.jogamp.jogl:jogl-all:2.6.0` and `org.jogamp.gluegen:gluegen-rt:2.6.0` | BSD 2-Clause (JogAmp), notices inside the jars |
| `lib/gson.jar` | Gson | Upstream | Apache-2.0 |
| `src/main/java/net/runelite/client/plugins/{bettershiftdrop,escclose,interfacedebug,overheaddebug,varplog}/` (5) | 2009scape's own client plugins Better Shift Drop, Esc Close, Interface Debug, Overhead Debug and Varp Log, rewritten as RuneLite plugins (the rest of `plugin-playground/` was removed) | Upstream: `a6577064` 2022-07-10 ceikry onward; rewritten 2026-12-10 | AGPL-3.0 with the client |
| `src/main/java/rt4/AcademyWindow.java`, `AcademyFps.java`, `AcademyCamera.java`, `AcademyStretch.java`, `AcademySharpStretch.java`, `AcademyHiRes.java`, `src/main/java/net/runelite/client/plugins/{unlockfps,camera,stretchedmode}/` | The game window reopening where and as large as it was closed; the frame rate and the Unlock FPS plugin; the Camera plugin; Stretched Mode with its sharp picture and sharp 3D world | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `8f1b833ae`, `ef02c2ca2`, `660a5c244`, `378022fab`, `066d1aad4`, `dba9edf58`, `65df887d7`, `14b6caad3` | AGPL-3.0 with the client |
| `src/main/java/rt4/AcademyWorldMap.java`, `AcademyWorldMapData.java`; `src/main/java/net/runelite/client/{plugins/worldmap,ui/overlay/worldmap}/`; `src/main/resources/worldmap/{areas,points}.json` | OSRS's floating world map; RuneLite's World Map plugin and world map points (their files keep RuneLite's header); the maps and the places on them | The window's look and measures from OSRS's interface scripts, the places from this world's own data and the 2009 to 2010 game's maps, some names from RuneLite and the OSRS wiki | AGPL-3.0 with the client; RuneLite's files BSD 2-Clause |
| `src/main/java/rt4/AcademyUpdate.java` `loadKey`, `justfile` `build` and `signing-key` | The update key a build's clients trust taken from config (`client_update_key`), so another server's clients take its own builds | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `925557381` | AGPL-3.0 with the client |
| `src/main/java/rt4/AcademyClear.java`; `src/main/java/net/runelite/client/plugins/hiscores/HiscoresPanel.java`'s Runecraft | The standard renderer's scene clear a row at a time on all cores; the hiscores sidebar placing Runecraft by the world's own name | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `05bd9c07d`, `6ba01f9e2` | AGPL-3.0 with the client |
| `title/` (13) | The title screen's art: the background, logo, login box and button as PNG | Taken from an installed client's files; the holidays' `titlebg-*.png` and `flames-*.png` from the Old School RuneScape Wiki, `flames-easter.png` drawn for Rooscape; `web/static/event-*` are copies of the holidays' art | unknown (Jagex game art) |
| `src/main/java/rt4/AcademyBrand.java`, `justfile` `friends-zips`' `named` | The client's name, icon and window class from config (`web.name`, `client_icon`), in its window, zips, apps and folders | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `e7ecc0b8c`, `bbb81f270` | AGPL-3.0 with the client |
| `friends/linux/`, `justfile` `friends-zips`' Linux zip; `src/main/java/rt4/AcademyWiki.java` `opener` | The Linux x64 zip (`client_linux`) that installs itself in `~/.local/share` with an app menu entry; links opened by the system's own opener where Java's cannot | Ported from Rooscape, https://github.com/Roodwick/rooscape (a fork of this repository): `37e1d138d`, `ca1122ad4`, `bbb81f270`, `b3ee9e155` | AGPL-3.0 with the client |

## Agents

No vendored code or art. `examples/skills/` (two skills and their `registry.json`) were written by a model run
(`registry.json` names the model). Python
dependencies are fetched by uv from `pyproject.toml` and `uv.lock`.

The Bench's model routes port parts of RuneBench (https://github.com/MaxBittker/runebench, MIT, Max Bittker):

| Path | What it is | Origin as recorded | Licence |
|---|---|---|---|
| `research/rl/rs_rl/benchagy.py` | The Antigravity CLI on a Google AI sign-in: agy's login file seeded into a session from an env variable | Ported from RuneBench's `agents/agy_adapter.py`, `506b908` | MIT |
| `research/rl/rs_rl/benchkeep.py` | An agent that stops early sent back to work with its context kept (its CLI's own resume) | After RuneBench's restart loops in `agents/agy_adapter.py` and `agents/opencode_adapter.py`, `506b908` | MIT |
| `research/rl/rs_rl/leagueboard.py` `claude_requests`, `cost` | Claude Code's tokens and cost from its own session logs, a request at a time, its one-hour cache writes and long prompts at their prices | After RuneBench's `shared/claude-usage.ts`, `506b908` | MIT |
| `research/rl/rs_rl/benchmodels.py` `opencode_config`, `pin_problems` | An OpenRouter model pinned to its providers with no fallback, and the check that the pin still serves it | After RuneBench's `agents/nemotron_adapter.py` and `agents/deepseek41flash_adapter.py`, `506b908` | MIT |

## No sound or music directories

The tree holds no sound or music files outside the game cache (`server/tools/cache/base`), which carries the game's own, and
Daemonheim's tracks with their instruments and samples from the 2010 cache (`server/tools/cache/rs634/music/`).
