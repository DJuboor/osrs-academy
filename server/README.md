# server

The game server: a fork of **[2009scape](https://gitlab.com/2009scape/2009scape)** (RuneScape build 530, Kotlin and
Java 11) with this world's **platform** on top (the MCP agent layer, the live API, bots, the market, account groups, the
RL environment's engine side) and **content** 2009scape never had.

---

## 🚀 Quick Start

From the repository root; nothing here needs Java installed (the builds run in containers):

```bash
just up express                   # this commit's server built and started as the world `express` (commit first)
just logs express                 # follow its log
just server compile               # main and tests compiled; prints the compiler's errors
just server test 'LoginKeyTest'   # test classes, surefire's syntax: 'FooTest,BarTest', '!X' excludes
just server cache                 # the game cache (data/cache) rebuilt when the cache tool's inputs changed
```

With `host: local` in `config.yaml` the compile and the tests run in a Maven container on this machine (the first run
compiles the whole server); with an ssh host they run there (`deploy/ship/host-test.sh`).

---

## 🏗️ Layout

| Path | What |
|---|---|
| `src/main/core/` | The engine, 2009scape's: the tick, networking, the cache, pathfinding, combat. Edits carry `// academy:` |
| `src/main/platform/` | This world's platform: `agent` (MCP tools, [its README](src/main/platform/agent/README.md)), `live` (HTTP API, hiscores, signup), `bots`, `market`, `scaling` (presets), `accounts`, `rl` ([its README](src/main/platform/rl/README.md)), `clock`, `beta`, `integrations` |
| `src/main/content/` | Gameplay by kind, one flat folder per feature ([its README](src/main/content/README.md)): `quest/`, `skill/`, `minigame/`, `area/`, `boss/`, `item/`, `npc/`, ... |
| `src/test/` | The tests (`kotlin/tests`, `kotlin/core`, `kotlin/content`); `kernel-golden/` holds the replay files the RL kernel is checked against |
| `data/configs/` | Items, NPCs, objects, drops, shops and spawns as JSON: item data lives only here |
| `data/academy/` | The presets (`presets.json`), sprites and fonts (Git LFS), transports, the chat filter |
| `data/cache/` | The game cache: built, never committed |
| `tools/` | The cache tool, the 3D viewer, the market's tables, the transcript and table scripts (below) |
| `worldprops/default.conf` | The server's settings; `deploy/config.py` renders each world's over it |

<details>
<summary>The game cache</summary>

- `data/cache` is not committed. `tools/cache/build.sh` (`just server cache`; `just setup`, `just up` and the tests run
  it before they need it) builds it from `tools/cache/base`, the first commit's build-530 cache (Git LFS, never
  rewritten), by every edit in `tools/cache/src` (new items, models, maps, interfaces), when a hash of its inputs
  (`tools/cache/`, `data/configs/xteas.json`) differs from `data/cache/build.key`. A worktree copies the main checkout's
  when that one has its key.
- Two builds of one tree are byte-identical, versions and CRCs too, so a world's cache moves only where an edit moved
  it and clients download only those groups. `just server cache-edit --compare=<cache>` lists what differs from
  another cache, `--dry-run` an edit's before and after (a JDK 11 here: `ACADEMY_JAVA_HOME`).
- An edit is code in `tools/cache/src/Edits.kt` and its neighbours, never a hand-changed cache file. Ported seqs and
  spots keep their ids from build to build: `tools/cache/ids/` (committed) pins each to the id it was first given.
- What the edits read of other builds' caches is packed in a few archives there; a loose file wins over a packed one.
  [tools/cache/README.md](tools/cache/README.md): looking into one, adding a piece, packing (`just server cache-pack`).

</details>

<details>
<summary>How content loads</summary>

- Handlers are found by classpath scanning, in class-name order: where two claim one id, take the id out of the
  generic one.
- A world's state (players, the exchange, logs) is in `<data_dir>/<world>/data`, kept across builds; the build's own
  data is copied over the rest at each `just up`.
- [DESIGN.md](../DESIGN.md) holds the rules a change must pass (economy, power, quality of life, interfaces).

</details>

---

## 🎨 The 3D viewer

`tools/viewer/` is how a new asset is shown: every set under `sets/` is exported from this tree's cache on each build
and served on port 7820 (`viewer.port`) by the services stack, so what a reviewer sees is what the game draws. Its
home is the review queue, one search over every set, then the sets; a set's page (`/<set>/`) keeps its view in the URL
hash. Report sends the canvas, the comment and the view to the viewer's outbox, which `deploy/host/reports.sh viewer`
moves to the bucket with the worlds' reports (`just bugs inbox`); Looks right and Report on a review entry are kept in
`<data_dir>/viewer/marks.json`.

1. Write `sets/<name>.json` (the format is at the top of `tools/viewer/rsexport.py`; `sets/tier90.json` is an example):
   outfits of identikits and worn objs, an NPC's models with its `recol`, a scene's locs, each with a BAS and seqs;
   `kind` (`npc`, `outfit`, `loc`, `room`, `effect`) for the search; objs under `items` get a spin and their icon.
2. Put the source pictures it names in `sets/<name>/`, at most 640 px on a side.
3. `just viewer local` builds the site into /tmp/viewer-site and serves it on 7820; `just server viewer <spec.json>
   <out dir>` exports one spec on its own.
4. `just viewer review <name>[/<outfit> or /item:<id>] "<why>"` puts it in the review queue; `just viewer reviews` lists it.
5. Commit; the next `just up` (or ship) rebuilds the viewer.

---

## 🧪 Testing

| Check | Command |
|---|---|
| The classes a change touched | `just server test 'FooTest,BarTest'` |
| Everything (the gate) | `just test` at the root |
| A quest guide end to end on the dev world | `just verify "Cook's Assistant"` ([harness](../research/harness/README.md)) |
