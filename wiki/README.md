# wiki

The one place for **reference text, for people and agents**: the February 2009 RuneScape Wiki snapshot, this world's
own pages, training guides from the **knowledge store** (facts dumped from the engine), quest **quick guides** that
the harness follows, and the **content board**. Served per world (numbers that depend on a world's dials are filled in
for the world asking) as HTML for people and JSON for the agents' `wiki` and `guide` tools.

---

## 🚀 Quick Start

From the repository root (the served wiki is a service of the stack: `just up services`):

```bash
just wiki test        # the wiki's tests (in `just test`)
just wiki knowledge   # the knowledge store (knowledge/out) from the compiled engine and the snapshot
just wiki build       # the whole wiki into out/wiki.db, locally
just wiki serve       # that build on http://localhost:7810
just wiki check       # every quick guide against GUIDES.md; `--facts knowledge/out/knowledge.json` against the store too
just wiki eval        # the wiki tool's score on tools/score-questions.jsonl (`--url`, `-v`)
```

`tools/guideexpect.py` rewrites the guide pages in place whenever it runs, `--help` included.

---

## 🏗️ Layout

| Path | What |
|---|---|
| `pages/<Title>.wikitext` | this world's pages; `<Quest>/Quick guide` pages carry a `<questhelper>` block ([GUIDES.md](GUIDES.md)) |
| `pages/<Title>.<edition>.wikitext` | the page as a server with one world (`one-world`) or the yearly holidays (`seasons`) has it; `<!--one-world-->` and `<!--seasons-->` spans do the same for a line ([site/edition.py](site/edition.py)) |
| `verified-guides.txt` | guides the harness has passed; the rest show an "Unverified" notice |
| `progress.jsonl` | the content board (below) |
| `knowledge/` | `build.py`, `check.py` and `walks.json` (`just wiki knowledge-walks`); `out/` is generated, never edited |
| `site/` | `build.py` (snapshot + pages + knowledge into one SQLite file), `edition.py` (the pages in a server's own terms: its name, its one world, its holidays), `serve.py`, and the generated pages: training, money making, gear, presets, differences from 2009, the board |
| `tools/` | `snapshot.py` and `dokuwiki.py` (the 2009 and 2009scape wiki fetches), `moves.py` (2009 titles' redirects), `exchange.py` (2009 GE prices), `guidecheck.py`, `guideexpect.py`, `score.py` and `score-questions.jsonl` (`just wiki eval`: the question set and its scorer) |
| `data/` | the snapshot, the 2009scape wiki, moves, 2009 GE prices, `worlds.json` |
| `static/` | CSS, scripts, the two demo reels |

`site/world.py`'s `DEFAULTS` must equal the live preset: a new dial needs an entry there.

---

## 📋 The content board (`progress.jsonl`)

The list of 2009 content this world still lacks and how far each piece has got, served at `/progress` and
`/api/progress` (`site/progress.py`). It is the only place content status is tracked.

- One JSON object a line; `id`, `title`, `kind` and `status` are required. `tests/test_progress.py` refuses a duplicate
  id or an unknown status. Never delete a line: mark it `denied` with a note.
- **Done** means built and passed by the harness on the dev world (`just verify`): its quick guide completes by following
  `quest_helper` alone, or its capability rows pass. A quest without a quick guide isn't done. `released` means live.

<details>
<summary>A line's keys</summary>

| key | value |
|---|---|
| `id` | stable, lower-case: `q-` quest, `mq-` miniquest, `m-` minigame or D&D, `s-` skill, `d-` diary, `r-` random event, `x-` bug in shipped content, `a-` area |
| `kind` | `quest`, `miniquest`, `minigame`, `skill`, `diary`, `random`, `bug`, `area` |
| `status` | `proposed` → `approved` or `denied` → `in progress` → `done` → `released` |
| `priority` | an integer the world's owner sets; lower runs first, unranked items sort last |
| `group` | the region or theme the board groups by |
| `refs` | upstream material: `"MR !2556"`, `"RFI #1373"` or `"#2179"`; rendered as links |
| `unlocks`, `note`, `blocked_by` | what it opens, what to know, the ids that should land first |
| `agent`, `human` | the harness pass and a person's check: a date, or `{"on": ..., "by": ..., "note": ...}` |
| `world` | the world the item was checked on |

</details>
