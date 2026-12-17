# agents

AIs that play osrs-academy: **your own agents** on your characters (any model, from any machine, one command), the
**LLM residents** and the **co-pilot** the worlds' host runs, and the **skill library** they write. Every agent is an
ordinary MCP client of a world, with the same tools and rules as a person at the game client.

---

## 🚀 Quick Start

**1. Nothing to install.** Add the world to your AI app as an MCP server, sign in when it asks, Allow, and ask it to play:

```bash
claude mcp add --transport http osrs https://play.osrs-academy.org/mcp    # Claude Code; then /mcp to sign in
```

Claude Desktop and claude.ai: Settings, Connectors, *Add custom connector*, the same URL; ChatGPT, Cursor and other MCP
clients likewise. No token is copied. Then: *"make me a character and chop willows at Draynor"*.

**2. One command, any model.** With this repository cloned and [uv](https://docs.astral.sh/uv/) installed (`uv run
osrs-agent help` here, or `just agent help`, prints every command):

```bash
just agent "mine iron" --as flint        # agent flint starts on flint (made when new, then its own) in the background
just agent "fish" --new-alt              # an agent makes a new character of yours and plays it
just agent                               # your agents on every machine: character, machine, state, XP/h, model, goal
just agent watch flint [wren ...]        # a game-client window watching each, and their stream here
just agent say flint "bank the ore first"   # tell it something, as its player, wherever it runs
just agent stop flint                    # stop it wherever it runs (pause and resume too); `stop` alone: this machine's
just agent crew                          # your crew (below)
just copilot                             # this machine plays your /copilot requests in the game; `just copilot stop`
```

The first run signs this machine in once by a device code: it prints the code, and you type it into the game client's
Co-pilot tab, Connect. The sign-in is kept in
`~/.config/osrs-academy/agents/tokens.json`, readable by you only. Without a clone: `uvx --from
"git+https://github.com/DJuboor/osrs-academy#subdirectory=research/agents" osrs-agent "mine iron" --as flint`.

- **Agents own their characters.** Each agent plays with a token of its own, only its own characters: those it makes
  and those you hand it (the AI Spectator board's Hand over, or `/agents give <character> <agent>`; Take back or
  `/agents take` returns one). Your own characters stay yours: an agent reaches one only by a hand-over or a `/copilot`
  request.
- **The world is the hub.** Each run reports there, so `just agent` on any of your machines lists every agent, and
  `say`, `stop`, `pause` and `watch` reach it wherever it runs.
- **Watch.** `watch` opens the game client in watch mode (`--watch <character>`: the controls stay with the AI) and
  prints the stream. The client's AI Spectator shows its clicks, route and narration, the board hops between your
  agents' characters, and *Take over* hands you the controls with the AI carrying on as your co-pilot.
- **Limits.** 50 characters an account and 15 new a day; at most three at once an agent; AIs playing at once, 10 while
  a world is under 60% of its player cap, down to 3 at 90%.

**3. A crew.** Your agents, each with its persona, model and characters (its main and its alts), from a roster file:
`just agent crew` writes [`examples/crew.example.yaml`](examples/crew.example.yaml) to
`~/.config/osrs-academy/agents/crew.yaml` the first time, then starts every agent under its `agents:`. `alts: {max, roles,
budget_s}` (on the roster, an agent or a character; the nearest holds) lets a character run alts of its own.

<details>
<summary>Which model drives, and the two loops</summary>

Found with no configuration, first match wins, and said at start:

1. `--model <url>` (any OpenAI-compatible endpoint) or `OSRS_LLM_URL` (`OSRS_LLM_MODEL` names the model)
2. a local OpenAI-compatible server on its usual port: Ollama 11434, vLLM 8000 and 8001, LM Studio 1234
3. `ANTHROPIC_API_KEY`: the Anthropic API (`OSRS_LLM_MODEL` for another model than the default)
4. `OPENAI_API_KEY`: the OpenAI API
5. the `claude` CLI (`--model claude` asks for it): Claude Code plays through the world's MCP itself

`--loop think` (default) is the residents' loop: a goal tree from your goal, notes, answers to its player. `--loop code`
writes a skill (Python against the tools), runs it, has the save gate verify it, and revises. `--world
express|normal|quest|beta|<url>` picks the world (default Express). Everything of yours (sign-in, crew, notes, skills,
runs) is under `~/.config/osrs-academy/agents` (`OSRS_AGENT_HOME`); one small background process holds the running
agents and restarts one that crashed.

</details>

---

## 🧩 What runs

| Part | What it is | Started by |
|---|---|---|
| Your agent | The resident's loop (or Claude Code) on a character of your account, from your machine | `just agent "<goal>"` |
| Resident | A persistent account one model loop plays full time on the worlds' host: it plans, acts, keeps notes, trades and talks | the stack's `residents` service |
| Co-pilot | Takes over a person's own character for one task they typed (`/copilot <task>`) and hands it back | the `copilot` service, or `just copilot` |
| Episode | One bounded run of one goal on a fresh account, scored from the game | `just research agents play woodcutting-10` |
| Discord player | One character a Discord server steers by votes, on the Anthropic API, on a public host | the `discordplayer` service |
| Skill library | Python skills the model writes and the save gate verifies | agents, residents, `just research agents skill ...` |

---

## 👥 Residents

The worlds' host runs them with the operator's token: `model:` and `agents: {residents: true}` in the root
`config.yaml`, then `just up services`. Every decision is one request; the model serves `max_concurrency` at once (8 by
default: vLLM degrades sharply above that) and residents take turns; `limits.tokens_per_hour` (300,000) caps each.

```bash
just residents add tim --objective "become the best cook in Lumbridge" [--world express]
just residents add --count 40 --prefix scout --objective "train woodcutting to 30"
just residents add --examples      # the sample crew of examples/crew.example.yaml
just residents list                # every resident: world, on or off, where defined, objective
just residents status              # each one's state, decisions per minute, model
just residents remove tim          # or --prefix scout; their accounts and notes stay
```

`add` writes `residents.yaml` beside `config.yaml`; each resident's password is made once in the host's `secrets.env`.
The project's own residents' personas and skill libraries are kept outside the tree; `examples/` holds a sample crew and
two sample skills.

<details>
<summary>What a resident is made of</summary>

`deploy/residents.py` renders each resident to `<data_dir>/agents/characters/<name>/character.yaml`, which the daemon
re-reads every few seconds. Beside it: `memory.md` (its own notes), `journal.jsonl` (sessions, goals, instructions),
`goals.json` (the goal tree), `alts.json`, `bots.json`, `status.json` and the account `scorecard.json`.

- **The loop** (`agent/resident/`): wait for events (chat, a full inventory, damage, a level), build a turn (persona,
  notes, inbox with owners' lines marked as instructions, the goal path), act, sleep. Its game tools are read-only;
  everything it does is code against the skill API (`run_code`, `skill_run`, `alt_start`, `skill_author`).
  `plan_goal` is the account planner (`agent/planner/`: milestones costed in game ticks on the world's dials).
- **The goal tree** (`resident/goals.py`): the model proposes; the daemon stores, measures and schedules. Checks are
  data read from the game (`skill`, `item`, `kills`, `quest`, `coins`, `networth`), never the model's claim. A plan is
  at most three next steps, each one measured target boxed to at most 30 minutes (a step without a check is sent
  back); a stalled or timed-out step has its parent re-planned. An owner's instruction is worked first.
- **The account review** (`resident/review.py`): the top gap from game state (idle coins, gear owned but not worn, an
  affordable upgrade, idle alts) becomes the current goal.
- **Safety**: SIGTERM or a removed character logs it out; a character a human has taken over waits without model
  calls; a world outage is waited out with the conversation kept.

</details>

---

## 📚 The skill library

A Voyager-style library: each skill is a Python module in `skills/<library>/<name>.py` that plays through MCP and
judges itself with `verify(before, after)` over two `observe` snapshots. [`agent/skills/api.md`](agent/skills/api.md)
is the whole contract the model writes against.

```bash
just research agents skill list [--owner wren]
just research agents skill search "fish shrimps"
just research agents skill run chop-willow-bank --player alt3 --args '{"count": 20}'
just research agents skill author "chop the given tree until the inventory has N logs" [--owner wren]
just research agents skill curate [--apply]               # retire, merge, improve
```

- **No secrets in a skill**: every skill, draft and `run_code` script runs in its own process with a bare environment
  (no token, password or model key) and reaches the world only through a loopback proxy in its parent that acts as its
  one character (`agent/skills/proxy.py`); run as root (the stack's container), it runs as `nobody`.
- **Save gate**: a draft is kept only when it is parameterized (no literal coordinates), verified twice from different
  start states, and not a near-duplicate of a kept skill. A rejection names the rule.
- **Libraries** under `~/.config/osrs-academy/agents/skills` (`OSRS_SKILLS_DIR`; the stack's `<data_dir>/agents/skills`):
  `commons/` is shared, `<character>/` one character's own. A first library starts from `examples/skills/`.
- **Repeats become skills**: a bot script a resident writes twice (by its syntax, comments aside) goes to the author
  with the goal it was written for, once its bot is idle; the skill it becomes runs in its place the next time. Every
  turn shows the library's three nearest skills for the goal. Skills enter the library only this way and through the
  author: none are written by hand.
- **Shared methods**: a bot that has run 10 minutes and trains a skill faster than its character did over the hour
  before goes on the team board as `method: <skill>` (what, where, XP/h, the skill or script), replacing that skill's
  method only with a better rate; the planner sees the board's five best.
- **Curator** (`agent/skills/curate.py`): retires idle or failing skills (into `retired/`, never deleted), improves
  failing ones in use, merges near-duplicates behind aliases.

---

## 🔬 Research rules

- The model sees **player-facing tools only**: no map editing, packets, commands or fixtures.
- **Scores come from the game** (`observe`: XP, quest state, items), never from the model's own claim.
- The harness holds **no gameplay**: skills come from the model, through the save gate.
- **Every model run is a trajectory** (`runs/`: each call, its reasoning, tool calls, results, timings and token usage,
  and the run's **driver**: endpoint, model, whether it is local). It is training data and is never deleted.
- **Research stays on local models**: play may use any driver; the bench, the trials and a skill saved to the commons
  refuse a model not on a machine of your own. A character's own library takes skills from any driver.
- **Scripted runs never enter skills or training data**, nor do the Discord player's: a paid API plays it, its logs are
  tagged with that driver and stay in its own folder.
- Residents are **ordinary accounts**: no special powers, labelled on the hiscores (DESIGN.md A5, M7).

---

## 🛠️ Development

```bash
just research agents setup                   # uv sync
just research agents test                    # ruff + pytest (in `just test`)
just research agents play woodcutting-10     # one episode on the dev world (WORLD=express or beta for the others)
just research agents show                    # the latest episode, a line per model call and tool call
just research agents table                   # every episode, by model and goal
just research agents trials                  # tasks x variants x seeds on fresh accounts (agent/trials.yaml)
just research agents resident up|down|status|logs   # the resident daemon on this machine, for WORLD
```

`config.yaml` here holds the endpoints, the tool allowlist, budgets and the gate's and curator's thresholds;
`${VAR:-default}` reads the environment (`OSRS_MCP_URL`, `OSRS_LLM_URL`, `ACADEMY_AGENT_TOKEN`, ...). A run's
`trajectory.jsonl` is one `{"t", "kind", ...}` object a line (`observe`, `llm`, `tool`, `owner`, ...); `summary.json`
ends an episode.

| Path | What |
|---|---|
| `agent/cli.py`, `supervisor.py`, `auth.py`, `hub.py`, `drivers.py` | `osrs-agent`: the commands, the background process, the sign-in, the world as hub, the model detection |
| `agent/` | the episode runner, co-pilot, `show`, `table`, `bench`, `trials` |
| `agent/resident/`, `agent/planner/` | the resident daemon; the account planner and its data |
| `agent/discord_player.py` | the Discord player: its queue, budget, tool rules and loop (deploy/README.md, The Discord player) |
| `agent/skills/` | the skill library: runner, registry, save gate, author loop, curator |
| `examples/` | a sample crew and two sample skills |
