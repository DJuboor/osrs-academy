# web

The public website, **what a new player lands on**: home, sign up, download, the world list, the hiscores, the live map, the Bench
and the RL model's page, with the small JSON APIs they read. One Python file on the standard library, in a container of its
own (`web`, port 7850) beside the wiki; no framework and no build but the map's renderer.

---

## 🚀 Quick Start

```sh
just web serve    # here, on config.yaml's worlds: http://localhost:7850
just web test     # serve.py's tests; `just web test-map` the renderer's, on recorded replays
just web map      # the map renderer's build, which serve and the image serve at /map/renderer/
just web export   # the sprite export: open http://localhost:7850/map/export (?what=items,map); it writes server/data/academy/sprites
```

After Bench runs, `just bench export` writes the Traces (`traces/<job>.json`, every session on `league.json`) and the trading
sessions (`trades/<job>.json`) again from the RL host's jobs, to be committed, and lays out the map's Bench replays there.
`--publish` puts those on the public host; `just bench export baseline <task...>` replaces a task's row in `baselines/`.

---

## 🗂️ Where things live

| Path | What |
|---|---|
| `serve.py` | the server: the pages, the APIs, the limits, what it asks of the worlds |
| `pages/shell.html`, `pages/<name>.html` | the frame every page shares, and each page's body (`{{link.wiki}}`, `{{reel.player}}`, ... are filled from the config) |
| `static/site.css`, `static/site.js`, `static/map.js` | the look, the pages' behaviour, the live map's loader |
| `static/reel/` | the reels and their posters (`player` on the home page, `research` on `/bench`), served in ranges so they seek |
| `map/renderer`, `map/ifaces.js` | the map's 3D renderer (below) and the game panels' layout |
| `server/src/main/platform/live/` | the worlds' side: `LiveMap.kt`, `Hiscores.kt`, `Profiles.kt`, `Signup.kt`, `Account.kt` (with `platform/accounts/AccountEmail.kt`), `Staff.kt` |

The look is the game's own: the cache's UI sprites (`/sprite/ui/<id>.png`: the button 818, the title art 1407, the skill
icons), the game's fonts (`server/data/academy/fonts`), and a panel as its stone tablet: 499's rim drawn whole at its own size
on a card of any size, its marble (461) tiled inside and darkened so every text colour on it passes WCAG AA.

---

## 📄 The pages

| Page | For | Reads |
|---|---|---|
| `/` | who is playing (humans, AI, RL agents, game bots), the event running, the player reel, the ways on | `/api/worlds` |
| `/signup` | an account, its email optional; without a signup token, how to make one in the client | `/api/name`, `POST /api/signup` |
| `/account` | the account's characters, recovery email, two-factor, remembered computers, password, deletion | `POST /api/account/login`, `email`, `password` |
| `/forgot`, `/reset?token=`, `/confirm?token=` | a reset link by mail and the new password; an email's confirmation | `POST /api/account/forgot`, `link`, `reset`, `confirm` |
| `/download` | Mac, Windows, the browser (`web.play`), a world of your own (`web.repo`), each with its first steps, the visitor's own open | `/api/downloads` |
| `/worlds` | who plays each world by kind; online, updating or offline; the host's incidents | `/api/worlds`, every 30 s |
| `/hiscores`, `/player?world=&name=` | the boards (below), and one character's page | `/api/hiscores`, `/api/speedruns`, `/api/player` |
| `/map` | the live map, five minutes behind, and replays (below) | `/api/map/*`, `/api/league/*` |
| `/bench` | the OSRS Academy Bench (below); `/league` and `/ladder` lead here | `league.json`, `/api/ladder` |
| `/rl` | the RL model's releases, their rows on the Bench, training, the simulator's hold on the live game; `/research` leads here | `league.json`'s `releases`, the files under `--research` (`/research/view/<file>` shows each as a page) |
| `/connect` | bring your own AI: its tools, its one MCP address, the setup of each client. Each signs in on the world's own page: no token is copied | a world's public `/mcp/tools`, kept 5 minutes |
| `/credits` | the players whose reports were fixed, a name and one line each, an exploit without its details | `credits.json` (`just bugs credit <n> "<line>"`, or `--exploit`) |
| `/admin` | the staff portal, for an owner, administrator or moderator signed in on `/account`: moderation, roles, world settings, capacity, the audit log ([deploy](../deploy/README.md), Moderation and Capacity) | `POST /api/admin/<action>`, the world's `/api/staff`, which reads the account and its role itself |

<details>
<summary>🏆 The hiscores</summary>

The URL holds the view, 25 rows a page, everyone together by default (`who=all`; humans, AI or game bots alone as options).

| Board | |
|---|---|
| Skills | `/api/hiscores?world=&skill=&who=&page=&name=`: overall and each of the 25 skills |
| Richest (`?board=wealth`) | the same with `skill=Wealth`: what is carried, worn, banked and on the Grand Exchange at the guide price (coins at face value, an untradeable 0); only the total is said |
| Speedruns (`?board=speedruns&quest=&name=`) | `/api/speedruns?quest=&name=`, Quest's Standard boards: every quest's record, one quest's fastest runs, or one player's best of each. A run is said as its runner, time and day, never its kit |

- **% AI / Bot** is the share of XP granted while an AI held the controls (`platform.agent.Driver.isAi`), or while the player's own
  script did: its calls say `X-Driver: script` (`PlayerMcp.scriptPlays`), and one that does not say so counts as AI.
- **A player's page**: every skill with its rank, account value with its most valuable stacks, what it wears and its bank's best,
  boss kills, the collection log and the quest speedruns; for a character on the speedrun boards only, those alone.
- Which boards a world keeps is its `boards` in the config (`deploy/config.py`): the rankings on Normal and Express, the
  speedruns on Quest, none on Beta.

</details>

<details>
<summary>🗺️ The live map and its replays</summary>

- **What it draws**: the world in 3D from the game's cache, every player and NPC outside the Wilderness as the client showed them
  (walking, animating, facing, fighting, overhead icons and chat, projectiles), the world map inset and the counts. A followed
  character shows its skills, worn items and pack in the game's own panels; skills only when its bank is private, and never the
  bank. Roofs are never drawn.
- **The feed**: `/api/map/worlds` (the config's `map` worlds: Express, Normal, Quest; never Beta or the dev world),
  `/api/map/players?world=&box=&after=&since=&follow=&roster=` (the area in view after the last frame played) and
  `/api/map/player?world=&name=`.
- **Links into it**: `follow=<name>`; `tile=x,y,plane`, the wiki's map pins; `replay=<id>&world=`, a kept replay in the feed's
  place; `tournament=<id>&world=`, every kept round in the order fought.
- **A replay** plays tick by tick with its log as the chatbox, a timeline and the fighters' hitpoints, special and kit, opening on
  the bot it showcases (a Bench run's entrant, a match's winner, the bot whose page it came from). A team game's own numbers
  are in a small window.
- **The Replays tab**: `/api/league/replays?world=&view=picks|brackets|bench|bot&name=&tournament=` and
  `/api/league/replay?world=&id=` (the world's own; one kept here once read). Live now names a tournament's winner for five
  minutes.
- Squares load nearest where the camera looks first, each its ground before its models, with the game's loading box until the
  ground in view is drawn.

</details>

<details>
<summary>📊 The Bench's page, top to bottom</summary>

1. The board in words, and the research reel.
2. **The tasks**: one grid, each a small row with its icon; its hover card says what it asks, how it is measured, partial credit
   and who plays it, and a fight's links to its replays (`/map?replays=bench&task=<key>`). The four trading tasks are one test,
   the Economy.
3. **The results**: a row a model, ours and the Baseline, a column a task, each rating shaded in its column; the fights' mean, then
   the Economy's where the board has it. A column's header sorts by it. A model run at several effort levels is one row, the
   level with the highest mean, what it lacks taken from the next (`by_model`), its levels under a toggle. A rating's hover card
   has its interval, games, win share and run on the map; the Economy's opens `/bench/economy?model=<id>[&effort=<level>]`, its
   four trading tasks two by two (`trades/<job>.json`, `rs_rl.tradetrace`).
4. **The chart**: the mean against cost (log dollars) or release date, each model's best or all.
5. **The Traces** (`?trace=<model>&task=<key>#traces`; `/bench/traces` is the panel alone): one session's transcript
   (`traces/<job>.json`, `rs_rl.benchtrace`; of a cell's sessions the median by rating), beside it the measurements over its 30
   minutes and the hand-in. A model of `models.json` not run on the task is dashed.
6. Cost and token use, how bots see the game, **the Open ladder** (`/api/ladder`: how to join, its ratings, recent matches and
   tournaments, each shown only with something in it), the method and the citation.

</details>

---

## 🔧 Config

`config.yaml`'s `web:` (all optional; `deploy/config.py web-config` renders it):

```yaml
web:
  port: 7850
  worlds: [normal, express, quest, beta]  # the worlds listed (default: these four, where the config names them)
  wiki_url: https://wiki.example  # the wiki's public address; the MCP page is <wiki_url>/w/Connect_your_AI
  repo: ""                      # the public repository
  repo_name: osrs-academy       # its name: the folder a clone makes, in the pages' commands
  writeup: ""                   # the research write-up
  contact: ""                   # how to reach the operator (mailto: or a URL): the privacy page's deletion button
  reel_player: ""               # a video URL for the home page; empty plays the site's own (static/reel/player.mp4)
  reel_research: ""             # the same for /bench (static/reel/research.mp4)
  research_dir: ""              # the released models' files on the host (default <data_dir>/web/research): the proxy's /research/files
```

---

## 🔒 How it stays cheap and safe

- **The worlds never face the internet.** This server asks their agent layers on the host's own network and keeps each answer for
  a few seconds (worlds 10 s, a ranking page 15 s, downloads 60 s), so a crowd of visitors is a handful of requests.
- **A ranking** comes from a table in memory, rebuilt every five minutes from the saves that changed; no request reads a save.
- **No download passes through here**: the TLS proxy serves the client's zips and the released models' files from the host's
  disk ([deploy](../deploy/README.md), Players' client). `/download/<system>` redirects there. Without a proxy (no `domain`) the
  zips are the world's own `/api/client/download/<system>` and the released files are not served.
- **The visitor's address** is the socket's peer; only a proxy on the host's own network (Caddy) may name another
  (`X-Forwarded-For`'s last hop).

| Limit | Here | In the world |
|---|---|---|
| Signups | ten in ten minutes an address | five accounts a day an address (shared with the game's count), 2,000 an hour in all |
| Name checks | thirty a minute an address | |
| Account actions | thirty in ten minutes an address (an IPv6 one by its /64) | five reset requests an hour an address and three an account; three confirmations a day an account and five an address; ten wrong links or passwords in ten minutes an address |
| Mail a day | five to an address and 400 in all; confirmations apart, three and 100, so they never spend the resets' share | |
| The map | 300 requests a minute an address | |

<details>
<summary>Signup and its challenge</summary>

A signup goes to the worlds' account home with the signup token (`SIGNUP_TOKEN` in the host's `secrets.env`, written to each
world's `data/academy/signup.token` by `deploy/stack.sh`), which applies the create window's own rules for names and passwords
and hashes the password.

It carries a Cloudflare Turnstile token when `secrets.env` has `TURNSTILE_SITE_KEY` and `TURNSTILE_SECRET` (a widget made in
Cloudflare's dashboard for the site's domain, Managed mode). This server checks it with Cloudflare, with the visitor's address,
before the world is asked. Without both keys there is no challenge. The game client's own create window has none: the world's
limits hold it.

</details>

<details>
<summary>Accounts and mail</summary>

- The world keeps an account's optional email and the mailed links (hashed, single-use: a reset 30 minutes, a confirmation a
  day); this server never touches the database. The world's answer lists what to mail, this server sends it on its own thread
  and takes the list out of the answer, so a reset request reads the same whether the account exists, has an email or neither.
- Only a confirmation goes to an address its owner has not confirmed; resets and the notices (changed, removed, password) go to
  a confirmed one. Setting the email takes the password, not the sign-in alone. A new password ends the account's Remember-me
  tokens, AI tokens and sessions.
- One sender (`Mail` in `serve.py`): `smtp`, `ses` or `log`, by config.yaml's `mail:`, plain text, no tracking. Without one the
  Forgot page says recovery is not available ([deploy](../deploy/README.md), Mail).

</details>

<details>
<summary>What the live map costs</summary>

- A world gives one snapshot a second and one character's panels every three, however many watch: this server keeps each that
  long and asks with one thread at a time. The world samples positions each second and panels each five into a ring five
  minutes deep (at most 400 players a sample) and answers only what is at least five minutes old.
- The cache is never sent whole: the page fetches a 2.2 MB boot bundle (the reference tables and the definitions), then, in bundles
  of up to 400, only the archives of the squares and looks it draws (`/caches/<name>/a?k=7.123,...`). The cache's version is in
  its name, so every cache and renderer file is immutable and a returning visitor's browser asks for none. A first visit to
  Lumbridge is about 6.4 MB on the wire.

</details>

<details>
<summary>A world's state on /worlds</summary>

It reads the host's status file (`<data_dir>/web/status/status.json`, mounted read-only), which `deploy/host/monitor.py` writes
each run and whenever a check is silenced: a ship's silence of the worlds' checks (an hour at most) says "updating" at once, and a
world down outside a ship is listed as an incident.

</details>

---

## 🧭 The map renderer

`map/renderer/` is dennisdev's [rs-map-viewer](https://github.com/dennisdev/rs-map-viewer) (BSD-2, `map/renderer/LICENSE`), built
with `PUBLIC_URL=/map/renderer` into `map/renderer/build-map` (`just web map`, and the web image's own build stage). Changes to
upstream files carry `// academy:`; `src/academy/` is this project's:

| File | |
|---|---|
| `LiveMapApp.tsx`, `LiveMap.ts` | the live map and its delayed feed |
| `Replay.ts`, `ReplayPanels.tsx` | a League or Bench replay played there |
| `Game.ts`, `GameWindow.tsx` | a team game's numbers, each shown only where it ends on the replay's recorded result |
| `Players.ts`, `Motion.ts` | the players as the game draws them |
| `Interfaces.ts` | the 530 interface reader |
| `Export.ts` | the sprite export |

`src/index.tsx` loads the live map at `/map`, the export at `/map/export` and the upstream viewer anywhere else.

<details>
<summary>How it reads the cache, and where the sprites come from</summary>

- Archive by archive (`caches.json`'s `academy: "archives"`, `rs/cache/store/RemoteStore.ts`): before each square is built a dry
  run lists the archives it would read (map files, then its locs' and objects' models and animations) and fetches them in a few
  bundles; a look's models the same way before it is drawn. A view made with `roofs: false` draws no plane above its character's
  own, indoors or out.
- The interface sprites (`/sprite/ui/<id>.png`) are made from the cache when asked for (`uisprites.py`), so they are always the
  game's; `server/data/academy/sprites/ui` holds the three a world's own sign-in pages draw and the panels' layout
  (`interfaces.json`).
- The item icons and the map's squares (`sprites/{item,map}`) are the export's: `just web export` serves this tree's cache with
  `--export-to` the sprites folder, and `/map/export` draws every item icon the way the client does and the map's squares, posting
  each file back.

Upstream's credits: Jagex, RuneLite, the OpenRS2 Archive, the RuneScape Archive, the OSRS Wiki, 2004scape, 2009scape, RuneStar
(fonts), Blurite (pathfinding), RuneApps Model Viewer (procedural textures).

</details>
