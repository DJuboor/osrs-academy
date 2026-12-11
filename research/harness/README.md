# harness

A **model-free verifier**: fixture accounts on the dev world follow every quest's quick guide one step at a time
through the agent's MCP tools, and run every row of the tool coverage table. For each quest and capability it answers
one question: can a script do it through the tools.

---

## 🚀 Quick Start

From the repository root:

```bash
just verify                      # guide format check, every guide, every capability row, the report
just verify "Cook's Assistant"   # one guide (several names may be given)
just verify repros               # each fixed bug's recorded script (repros/<n>.json)
cd harness && uv run pytest -q   # the unit tests; no world needed (in `just test`)
```

`just verify` runs against the dev world only (it refuses Express), on the worlds' host when `config.yaml` names one,
and brings `out/report.md` back. It exits non-zero when anything failed. A passing guide goes into
`wiki/verified-guides.txt`.

---

## 🧪 What it proves

- **Proves**: the step, as `quest_helper` gives it, can be carried out by the calls its form names (`wiki/GUIDES.md`),
  the game moved on (stage, step or route leg changed), and the quest reached `done`; for a capability, the tool or
  the `interface` + `press_button` path did the thing and the read-back shows it.
- **Does not prove** that the client draws any of it: the accounts are headless. The bank, shop and Grand Exchange
  tools call the engine directly, so only the rows that press those screens' own buttons say anything about them.
- Every row is tagged `scripted`: world regression checks that never go into the agents' skills, commons or training
  data. Nothing here imports `research/agents/` or starts a model.

<details>
<summary>How a guide is run</summary>

1. A fresh account: every skill 99, rune gear, food, coins, the guide's items banked and carried, every prerequisite
   quest done, placed at the first step (an activity uses its guide's own `setup` block). Saved as the state
   `hs-<slug>`.
2. Loop on `quest_helper`: for the current step (its route's next leg first) withdraw what it needs, travel when the
   target is more than 10 tiles off, make the call the action form names, pick the step's `dialogue` entries, fight
   when the step has a `fight` or combat started.
3. Judge: the step passes when the stage, step id or leg changed, or the quest is done; else the action repeats (6
   times, or 15 while the step's `expect` says it is not finished). 7 minutes a step, 40 a guide.
4. A step with `judgement`, or with nothing a script can call, is `needs-judgement` and the guide stops there as not
   scriptable. A choice the step's `dialogue` does not list, or an input prompt, fails the step.

A world restart mid-run is waited out (up to 20 minutes): the account is put back at the state saved when its step
began, and the step starts over.

</details>

---

## 🛠️ Running it directly

From `research/harness/`, with `HARNESS_MCP_URL=http://<host>:7797/mcp` and, on a world that enforces credentials,
`ACADEMY_AGENT_TOKEN` (`just verify` reads it from the host):

```bash
uv run python -m harness quests [names] [--lanes 8] [--resume] [--failed] [--draft] [--minutes 40]
uv run python -m harness capabilities [P03 A16 ...]
uv run python -m harness load --steps 4,8,16,24
uv run python -m harness report
```

<details>
<summary>Flags</summary>

- `--lanes N`: N accounts at once; guides that start or mostly run in the same area share a lane, since accounts on
  one world share its spawns.
- `--draft`: each account gets this tree's version of its guide (`guide_draft`), so a guide fix runs before the wiki
  is deployed. Without it the guides are the deployed wiki's.
- `--resume`: skip guides with a row on the world's current build. `--failed`: only guides whose last row failed.
- `HARNESS_TRACE=1` logs every call (long: run one guide with it).

</details>

---

## 📊 The report

`out/report.md` (a table a section), `out/rows.jsonl` (every row, with a failure's last call, messages, screen,
position, attempts and ticks), `out/load.jsonl` (the world's tick during runs).

A failure is a runner bug (fix it here), a guide defect (fix the page under `wiki/pages`, keep `just wiki check` at 0,
deploy the wiki), or a world or tool defect (the row's step, messages and screen are what a fixer needs).

---

## 🏗️ Adding a scenario

- **A capability**: a row in `server/src/main/platform/agent/COVERAGE.md`, then a function in `harness/capabilities.py`
  named after its id in lower case (`p54`). It stages with `c.setup(...)` (`c.b` is a second account), calls with
  `c.call(tool, ...)` and returns `expect(ok, observed, "what should be read back")`; `cannot("why")` when no fixture
  can stage it.
- **A guide or activity**: write the wiki page (`wiki/GUIDES.md`); every `wiki/pages/*/Quick guide.wikitext` is picked up.
- **A new action form**: `steps._action_calls` and a line in `tests/test_harness.py`.

<details>
<summary>Layout</summary>

| File | What |
|---|---|
| `harness/cli.py`, `__main__.py` | the commands above |
| `harness/steps.py` | step form to calls, the dialogue choice, the judge (pure) |
| `harness/conditions.py` | `expect` checked from outside the game (pure) |
| `harness/lanes.py` | which guides run side by side (pure) |
| `harness/guides.py` | the quick guides in this tree: which exist, what the lanes need of each |
| `harness/quest.py`, `capabilities.py`, `load.py` | the quest runner, the capability pass, accounts against tick time |
| `harness/rows.py`, `report.py` | the JSONL rows, resume, `report.md` |
| `harness/session.py`, `mcp.py`, `staging.py` | an account's calls and restarts, the MCP client, the set-up |
| `repros/` | fixed bugs' replay scripts (`just verify repros`, never `just test`) |

</details>
