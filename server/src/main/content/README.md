# content

Gameplay, by kind, one flat folder per feature: `quest/<quest>`, `skill/<skill>`, `minigame/<game>`, `area/<place>`,
`boss`, `item`, `npc`, `player`, `scenery`, `event`, `activity`, `clue`, `diary`, `travel`, `interfaces`, `bots` (the scripted
bots), `system`, `data` (shared tables), `stubs` (catch-alls for options that have no content of their own). The engine
is `../core/`, this world's platform `../platform/`. What a branch assumed and left to check is in `open-notes.md`.

Handlers are found by classpath scanning (`core.plugin.ClassScanner`), never imported: every concrete
`ContentInterface` (`InteractionListener`, `InterfaceListener`, `MapArea`, `TickListener`, ...) and every
`@Initializable` plugin loads, in class-name order. Where two handlers claim one id, the first loaded wins: take the id
out of the generic one. A listener's `false` does not fall through to a `DialoguePlugin`.

## Building a quest or a piece of content

There is no OSRS server source to port. A quest is assembled from what exists, not written from memory, and the
quest helper's steps, walked on the dev world, are its test.

`archive/` below, and in source comments that say where a line or an id came from, is a folder of public reference
material kept beside the repository, not in it: a checkout of RuneLite's Quest Helper plugin (`quest-helper`), of Lost
City's 2004 content (`LostCity`), RuneLite's id tables and the OSRS wiki's transcripts (`online`), a decoded dump of
the 530 cache (`dumps/530`) and RuneScape's December 2013 cache from OpenRS2 (`rs2013-cache465`). Nothing builds or
runs from it.

- **Steps, ids, requirements:** `archive/quest-helper` has a helper for nearly every quest: each
  step, NPC, object, item, location and varbit stage. Map OSRS ids to 530's.
- **Authentic scripts:** `archive/LostCity/src/server/content/scripts/quests` has 2004 RuneScript for Biohazard,
  Eadgar's Ruse, Holy Grail, Legend's Quest, Watchtower, Shades of Mort'ton and Tai Bwo Wannai Trio. Translate these.
- **Dialogue:** the OSRS wiki's transcripts, verbatim. Long ones are parsed at run time from
  `server/data/academy/transcripts/` (`content/quest/WikiTranscript.kt`, While Guthix Sleeps' `WgsTranscript`) and every
  section key the code names is checked by a script; `server/tools/transcripts/transcript_dialogue.py` generates a
  `DialogueLabeller` script from one (The Feud's `FeudChat`).
- **World:** the 530 cache has each quest's maps, NPCs, objects, items and animations.
  `archive/dumps/530` already decodes it: `config/dump.loc`/`dump.npc` (multi-forms, `multivar`, `multiloc`),
  `config/dump.varbit` (each varbit's varp and bits), `interface/interface_<id>.if3`, `530_interface_names.txt`, and
  `script/[proc,script5].cs2` (the quest list's own config per quest). Grep there before writing a cache reader.
- **Names for ids:** `archive/online/runelite-gameval/` (AnimationID, SpotanimID, ObjectID); for content before 2009
  they are this cache's ids.

## Techniques

- **Cache edits** (new objs, locs, models, OSRS map squares): `server/tools/cache/src/Edits.kt`, applied with
  `just server cache-edit` (`--dry-run` prints before and after); commit the tool's files: the cache is built from
  them (`server/tools/cache/build.sh`), never committed. `osrs_cache.py`'s
  `export_region` copies an OSRS map square out of RuneLite's cache into `server/tools/cache/osrs`, and an `OsrsRegion`
  line in `OsrsMap.kt` ports it whole (`server/tools/cache/README.md` says how such pieces are kept). Check the ported spots with a map test.
- **NPCs the dump calls nameless** may still exist: read the cache's own definition (index 18, archive id>>7, file
  id&127) before deciding an id does not exist. An interface's components come from index 3 the same way.
- **Varbit-wrapped objects** dispatch an option on the shown child's id but item-on-object on the wrapper: register
  options on the children, use-with on the wrapper.
- **Walkways a player mends:** the engine has no per-player clipping, so a mended gap is crossed by queueing the steps
  from a `MapArea`'s `entityStep`. Per-player puzzle pieces are sent with `ConstructScenery` to one client and kept
  virtual in the logic.
- **Reading the map offline:** a throwaway class run against `server/target/classes`, `test-classes` and
  `mvnw dependency:build-classpath` (cwd `server`, after `TestUtils.preTestSetup()` and `Region.load`) prints an
  area's clipping, a puzzle's outcome or an object's varbit children before any code is written.
- **Interfaces without a screenshot:** the 530 cache's interface texts and tooltips name each component.
- **Tiles a 2008 quest drew itself** (instanced bases, caves) have no placements in `dump.json`: check them on the
  dev world before trusting them.
- The engine reads quest stage 100 as complete: a quest config past 100 is renumbered.
