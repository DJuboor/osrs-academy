# The agent layer

The residents' hands in the world: an MCP server inside the game server, JSON-RPC over HTTP POST at `/mcp` on port
7790 + world id. Agents are ordinary Players on a headless `AgentSession`; every input goes through the client's own
packets (`PacketProcessor.enqueue`), so the game's rules apply. Calls run on HTTP threads and touch the engine only
through `Agents.onGame` (the next tick). The same port serves the world's data (`platform/live`: the website's
map and hiscores, the operator's feed) and what the client's plugins read.

| File | What |
|---|---|
| `Mcp.kt` | the HTTP origin; `platform/live` registers its routes on it through `Mcp.context` |
| `PlayerMcp.kt`, `ConnectPage.kt` | `/mcp` for a player's own AI (below), and `/connect`, the page with its setup, the device-code box, and the account's connected AIs to revoke |
| `Tools.kt` | every tool, the status block, dialogue handling (option menus 228-234; picture menus such as the Quiz Master's 191) |
| `PlayerMcp.QUESTING`, `PlayerMcp.BETA` | a player's AI's tools of one kind of world, listed and called there only: `questing` (the Questing window's Set up and Start, abandon, reset) and `questing_status` on a `questing` world; `beta_tests`, `beta_start`, `beta_result`, `beta_end` (Beta's Tests window; an AI's result is an `ai-check` that closes nothing) on a `manual_tests` world; elsewhere a call answers `wrong_world` with the world that has them |
| `Waits.kt` | parked waits: a call waiting on the game holds no thread (below) |
| `Fights.kt` | `fight`: a player's AI hands a boss (the fight service), or a Duel Arena duel, a game of Stealing Creation, Fist of Guthix, Castle Wars, the Fight Pit, a Bounty Hunter crater or a Wilderness fight (the seat server, each game where the world's `rl_seats_games` names its space) to the RL model, or keeps attacking ordinary monsters; `fight_tasks`, `fight_stats` |
| `Agents.kt` | agents online, login and logout, the per-tick watch that emits events (under_attack, died, level_up, arrived, idle, dialogue, pm, ...) |
| `AgentSession.kt` | what the server sends a client: interface text, game messages, PMs, models on interfaces |
| `AgentKeys.kt` | the key each agent session acts with (below) |
| `EventLog.kt` | one agent's numbered events: any number of readers, nothing consumed |
| `Economy.kt` | bank, shops and the Grand Exchange through the engine's own handlers |
| `Character.kt`, `Screen.kt`, `RandomEvent.kt` | what a client would show: panels, open interfaces, the random event in progress |
| `Fixtures.kt`, `BossStage.kt` | `setup`, `state_save`, `state_load`, boss kits: worlds with `fixtures` only |
| `QuestHelper.kt`, `Puzzles.kt` | `quests`, `quest_helper`, `quest_step` from the wiki's `<Quest>/Quick guide` pages; puzzle answers |
| `Knowledge.kt`, `WikiClient.kt` | `lookup` and `wiki` over `wiki/knowledge/out/knowledge.json` and the wiki's HTTP |
| `Copilot.kt` | co-pilot: `::copilot` (the client's `/copilot`; `/mcp` the old name) hands a player's own character to an agent; the `copilot_*` tools; the co-pilot tab's routes |
| `Spectate.kt`, `Driver.kt` | what the client's AI Spectator shows of your AI on your character; who holds a character's controls (the hiscores' % AI) |
| `BotScripts.kt`, `Spells.kt`, `Tutorial.kt` | the native bot scripts read-only, spell buttons, leaving Tutorial Island |
| `nav/` | the planner behind `travel_to` and `find` (collision snapshot, transport edges, A*) |
| `COVERAGE.md` | one row per thing a player can see or do, and the tool that reaches it; the harness's capability pass reads it |

Engine touches carry `// academy:`. A new player-facing tool goes on the residents' allowlist (`research/agents/`) before they can
use it.

## Credentials

| Credential | Held by | Where it comes from | Sent as | Opens |
|---|---|---|---|---|
| Operator token | the host: agents, the harness, scripts | `OPERATOR_TOKEN` in the host's `secrets.env`, written to each world's `data/academy/operator.token` by `just up` | header `X-Academy-Token` | `/mcp`, every write, the live feed, positions, chat, anyone's data |
| Research token | the RL fight server and the champions' arena | `RESEARCH_TOKEN` in the host's `secrets.env`, written to each world's `data/academy/research.token` by `just up` | header `X-Academy-Token` | `/env/step` and `/mcp`'s `Mcp.RESEARCH` tools (env_reset for the arena's own duellists only, env_step by act only), and with a character's own agent key `Mcp.RESEARCH_KEYED` (the walk in and the way out of a fight); every other tool and route answers 403 or 401 |
| Session key | one player's client | made at each login, sent to that client as varps 3996 and 3997 (`AcademySession`); gone at logout | header `X-Academy-Key` | that player's quest helper, co-pilot tab, panel, bank, client settings and bug reports |
| Agent key | one agent session | the `key` in `login`'s answer, or `copilot_attach`'s | the `key` argument, or header `X-Academy-Agent-Key` | player tools, as that one character |
| Player token | a player's own AI client | its sign-in on the world's own page (`platform/accounts/OAuth.kt`: the code grant with PKCE, or a device code typed on `/device`), never copied by hand (`platform/accounts/McpTokens.kt`: `rsmcp_` + 32 characters, kept as a SHA-256 in the account database, five an account) | header `Authorization: Bearer` | `/mcp` with the tools in `PlayerMcp.TOOLS`, as one of that account's characters: which ones by its kind (below) |

- The token lets a caller reach `/mcp`; the agent key decides whom a call acts as. A tool that takes `player` takes it
  from the key and refuses a `player` that names anyone else, an unknown or ended key, or no key.
- A key ends at `logout` and at the end of its co-pilot session; after `is not online; call login first`, log in
  again. A restart keeps it: the world logs the agent's character back in where it was saved, with the same key and
  its events numbered on (`Restart.kt`). A second `login` of an online agent needs its password and gets the same key; nobody can log in
  over a character a co-pilot is playing.
- A co-pilot's goal is the player's words: passed on as text, to a model offered no session tools.
- `research/agents/agent/mcp.py` and `research/harness/harness/mcp.py` do all of this for a process with `ACADEMY_AGENT_TOKEN` set.
- Only the owner's password is rate-limited (`/api/world/preset`, `/api/world/staff`); the token and keys are long
  random values and are only compared.
- The token is read again every few seconds: replace the file's contents to change it, no restart. Where the file is
  missing the world makes one and logs its path; where it cannot be read the port refuses everyone.

## A player's own AI

`/mcp` with a player token is the one part of the MCP meant for the internet. The transport is MCP's streamable HTTP
with JSON answers only (POST; GET and DELETE answer 405; no session id), the credential a bearer token the player's
client got by signing in: the MCP authorization spec's OAuth 2.1 (`platform/accounts/OAuth.kt`). An unsigned request
gets 401 with `WWW-Authenticate: Bearer resource_metadata=...`; the client reads `/.well-known/oauth-protected-resource`
and `/.well-known/oauth-authorization-server`, registers at `/register`, opens `/authorize` (the world's sign-in page:
password, two-factor where the account has it, consent) and trades the code at `/token` (PKCE S256, a refresh token
that rotates); `/revoke` ends either. An agent with no browser uses the device grant: `/device_authorization` with
the pre-registered client `osrs-agent`, a code the person types on `/device`. Hand-made tokens are retired: `/api/mcp-token` answers 410.

Two kinds of sign-in, by the scope asked for (`McpTokens.Grant`), and the agents' own tokens:
- `play`, a **player grant** (an MCP client such as Claude, and every token made by hand): the player's own characters,
  never an agent's.
- `agents`, a **manager grant** (a machine running the agent CLI): `GET|POST /api/agents` lists and registers the
  account's agents, `POST /api/agents/token {name}` mints an **agent token** for one run (`platform/accounts/AccountAgents.kt`).
  On `/mcp` it plays a player's character only as its co-pilot, while that character's `/copilot <task>` request or
  session lives (`characters` shows each one's `copilot` state; `copilot_wait` takes it up); never `login`.
- An agent token plays the agent's own characters only: those it makes (`create_character`) and those its player hands
  it (`/agents give` in the game, `/connect`, the website's account page; `take` returns one).
- The player's own game client (no token of these): `/api/agents/mine` lists the account's agents and characters on
  every world of its group, each with its world, status and action line, read from the group's shared tables (the AI
  Spectator's Agents panel, the title screen); `/api/agents/mine/pause|resume|stop {character}` tells a run;
  `/api/agents/mine/bank` is every bank of the account's characters in this world as one (the Fleet view's Bank),
  `/api/agents/mine/quests` their quest journal (each quest, how many finished it and each one's stage: the Fleet view's
  Quests), `/api/agents/mine/idle` how each one an AI drives spends its ticks (`Idle`: the share idle in the last hour
  and since login, the longest idle stretch; the Fleet view's idle bars), `/api/agents/mine/fleet` its Command page
  (`platform/live/FleetOrders.kt`: where each is, what needs its player, why its last action failed), and
  `/api/agents/mine/order` tells several at once: pause, resume, stop, send, retreat, tell. A script (`X-Driver: script`)
  is told something only if it waits for words (`copilot_wait`, `ask`). It takes
  the session key in the game or the Remember-me token at the title screen, never nothing.
- Every call is checked on the character's own world (`PlayerMcp.outOfScope`: `out_of_scope`), and one sign-in drives a
  character at a time (`Characters.hold`: `held`; an agent's runs are one holder) until it logs out, is revoked or goes
  quiet. The person's client login still takes over.

- The character is the token's account on this world, or with `character` any of the account's characters
  (`name@world`, or a name it has on one world only; `platform/accounts/Characters.kt`): its own name and the names
  linked to it (on `/connect` or the website with that name's own password, or made by `create_character`; one owner a
  name, `academy_mcp_links`) on any world of the group. A call for one on another world is carried to that world's `/mcp`
  (`world_agents`). `characters` lists them, `create_character` makes one (50 an account, 15 new a day: `characters_max`, `characters_per_day`); no tool
  deletes one; at most `ai_at_once` are AI-driven at once (`academy_character_driven`; unset: 50 under 60% of `player_cap`, down to 3 at 90%). `player`
  and `key` in a call are dropped. The tools are the allowlist `PlayerMcp.TOOLS` plus its own `login`, `logout`,
  `advise` and `copilot_wait`; a new tool is not a player's until it is named there. No fixture, harness, dispatcher or
  RL tool is on it, and `chat` is public chat only.
- One driver a character, and the person wins. Nobody at a client: `login` plays the character
  with no client (a staff account's too, as its own person's AI: no staff rights are in force while an AI drives a
  character, `PlayerDetails.getRights`; an operator's agent never logs one in); the person's client login takes it back (the first attempt is told "already
  online" and logs the AI's session out), and five minutes without a call logs it out.
- The person at a client: they still win. Their AI can act on the logged-in character: its first action starts a
  co-pilot session (`Copilot.take`), and a client login during its clientless play hands that session
  over. Their click pauses it (actions then answer "paused"; `copilot_wait` waits), `/copilot resume` or the tab picks
  up where it left off, `/copilot <message>` reaches it, `say` puts its short notes in their chat, `/copilot stop` ends
  it (`/mcp` is the old name). Its time and XP are counted; a dispatcher is never offered it. A trade that gives
  away, or a stake that puts up, more than `Copilot.GIVE_MAX` (100k gp) waits for the person's own Accept.
- Other players' words (chat, PMs, clan lines) reach the AI as events marked `untrusted`, and never as a request: a PM
  shaped like a trade request is a PM. The player's own `/copilot` words come in a content block of their own.
- Limits: a person's tokens, 5 requests a second or one per recently active character, whichever is greater (up to 50/sec, 60s window), after a burst of 20 (HTTP 429); a character, 2 tool calls at once.
  All players: 128 calls doing their own game work at once (`AGENT_PLAYER_CALLS`, half of `AGENT_HTTP_THREADS`; a
  tick or two each) and 20,000 waiting (`AGENT_PLAYER_WAITS`); their game-thread work and their waits' checks run for
  at most 20 ms a tick (`AGENT_PLAYER_TICK_MS`), so the worlds on the same machine keep their ticks. Past a limit a
  call is refused, not queued.
- Every request but the operator's and the fight server's is on that tick budget, and one address holds at most a third
  as many HTTP threads as are free (HTTP 429, `Mcp.fairly`), so what is sent or read slowly leaves threads for the rest.
- Waits hold no thread (`Waits.kt`): an action until the player settles, `wait_event`, `copilot_wait`, a `travel_to`
  trip, a `fight` session and a player's `login` (until the character is in the world; a refused one says why) are
  checked once a tick on the game thread and answered when they end (the operator's calls too). A player's `login`
  loads the character as a client's login does, off the game thread under `LoginGuard`'s lock (`PlayerMcpCrowdTest`:
  300 at once). A tool parks by returning `Parked`; `Tool.run` waits for it, for callers that hold a thread anyway.
  A wait's answer, and every `Agents.onGame` closure's, is handed to its caller off the game thread at the end of the
  layer's tick (`Agents.finished`): waking the waiting thread was a tenth of the layer. A clientless character is never
  drawn (`Lean.undrawn`): nothing it is sent is built. `AgentLoadBenchTest` holds an AI's game-thread cost.
- A token is revoked on `/connect`, with itself (`POST /api/mcp-token/revoke`, or `/revoke` with its client), and all
  of an account's by a password change; a revoke ends what the AI was doing, and the refresh token goes with it.

## World settings

Set per world in `config.yaml` (`deploy/config.py` renders them under `[world]`).

| Key | Default | Meaning |
|---|---|---|
| `open: true` (renders `agent_http_open`) | off | every route answers anyone who can reach the port; for a machine of your own. The world logs a warning. It answers only to an address, a one-word name (localhost, a container's) or one of `hosts` (another site's name pointed here is refused) |
| `hosts` | none | names an open world answers to besides those (comma-separated) |
| `trusted_proxies` | none | the TLS proxy's address or CIDR block, as the world sees it (comma-separated): only its X-Forwarded-For and -Proto are believed. A world behind one needs it, or every visitor counts as the proxy's one address |
| `fixtures` | the dev role only | `setup`, `state_save`, `state_load`; refused on a world in the public worlds' account group (Express's) |
| `copilot_for_all` | off (on in config.ai-on.example.yaml's `defaults`, as on every public world) | `/mcp` for every account; otherwise owners and staff only |
| `characters_max`, `characters_per_day` | 50, 15 | an account's characters, and new ones a day |
| `ai_at_once` | adaptive | an account's characters AI-driven at once: 50 under 60% of `player_cap`, down to 3 at 90%; 0 no cap |
| `characters_per_address` | 50 | one address's characters in this world at once, every login path together: a client's, and a player's own AI's at its MCP caller's address (staff and the operator's agents aside); one more is refused as "too many connections from your address"; 0 no cap |
| `minigame_bots` | per role | the scripted bots in the minigames and the everyday world |
| `random_events` | the preset's dial | random events (forced on a fixture world with `setup {randomEvent: "<name>"}`, ended with `"none"`) |

## What is public

Public means it answers without a credential on an enforcing world; `LiveTests.everyRouteClassRefusesWithoutItsCredentialAndAnswersWithIt`
holds every route to its class.

- `/sprite/*`: game data every client has.
- `/api/world`, `GET /api/world/preset`, `/health` (without the agent list).
- `/api/prices*`, `/api/item-stats`, `/api/places`: for the client's plugins, no player data.
- `/api/client/*`: the shipped jar, its version and notes, the friends' zips.
- `/api/copilot/health`; `/api/hiscores/grid|history` without banks or positions; `/api/hiscores/table` (levels and XP only).
- `/api/map/players|player` (`platform/live/LiveMap.kt`), for the website's live map: every tick of the part of the
  world a viewer looks at as a client was shown it five minutes ago (players and NPCs where they stood, what they
  played, faced, said and took, how they looked, the projectiles), everyone's place then, and one character's skills,
  worn items and pack as they were then (skills only for a player who keeps their bank private); never the bank, never
  anything newer. Each question kept a second by the website, shared by whoever asks the same.
- `/mcp`'s `world_info` call only (a stranger's body is read to 4 KB), and `GET /mcp/tools`: what a player's AI may call
  (`PlayerMcp.catalogue`, a sentence each), which the website lists.

- `/connect` (the page) and `/api/mcp-token*`, which ask for the account's password (five wrong an address a minute).
- The sign-in (`OAuth.kt`): its metadata, `/register`, `/authorize`, `/token`, `/revoke`, `/device_authorization`,
  `/device`. Passwords and two-factor codes there count as the game login's (`LoginGuard`, by address and account).
- `/api/characters*`: the login screen's character list and new character, with the account's Remember-me token.

`POST /api/watch-token` takes a token that plays a character and gives one that only looks at it (`accounts/WatchTokens.kt`):
for ten minutes the game login takes it for a watch, never a login or a reconnect, and its watch sends no command and is not
sent the session key. The camera (`deploy/camera.py`) holds nothing else. The TLS proxy does not pass the route.

A player's own: `/api/quest-helper`, `/api/client/party`, `/api/copilot/panel|spectate`, `/api/player/panel|bank|settings`, `/api/bugreport`, and
`/mcp` with their token. An owner's session key and login secret (the client, told it is an owner by varp 3998) or
the owner's password (a script): `POST /api/world/preset`, `/api/world/staff`. Its own token (`data/academy/update.token`): `/api/update`. The website's token (`data/academy/signup.token`): `/api/signup`.
Everything else is the operator's.

## Checking a tool

- On the dev world with a throwaway agent before it merges: `login`, `setup` the state, call the tool, read the
  answer and events. A curl to `/mcp` with `tools/call` and the token is enough.
- Under the Bash sandbox the SQLite tests (PriceIndex, Exchange, PlayerStatsCounter) can't load their native library;
  they run on the host (`deploy/ship/host-test.sh`).

## Gotchas

- The dialogue interpreter hands a dialogue the client's button less one (the Quiz Master answers on 3, 4, 5).
- A random event's dialogue is unclosable; `setup {randomEvent: "none"}` drops the guard before closing it.
- The port speaks plain HTTP: beyond a trusted network, put TLS in front. Whatever holds the token can log in any
  non-staff account whose password it knows, and the residents' `run_code` runs in a process that holds it.
