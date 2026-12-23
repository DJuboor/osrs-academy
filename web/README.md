# web

The public website: what a new player lands on. Home, sign up, download, the world list, the hiscores, the Bench and
the RL model's page, with the small JSON APIs they read. One Python file on the standard library, served by its own container
(`web`, port 7850) beside the wiki; no framework and no build.

## Where things live

| Path | What |
|---|---|
| `serve.py` | the server: the pages, the APIs, the limits, what it asks of the worlds |
| `pages/shell.html`, `pages/<name>.html` | the frame every page shares, and each page's body (`{{link.wiki}}`, `{{reel.player}}`, ... are filled from the config) |
| `static/site.css`, `static/site.js` | the look and the pages' behaviour |
| `static/reel/` | the reels and their posters (`player` on the home page, `research` on `/bench`), served in ranges so they seek |
| `pages/map.html`, `static/map.js` | the live map: the page, the camera, the follow, the panels and the inset |
| `test_serve.py` | `just web test` |
| `map/renderer`, `map/ifaces.js` | the map's 3D renderer (below; built with `just web map` and in the image) and the game panels' layout |
| `server/src/main/platform/live/LiveMap.kt` | the world's side of the map: every tick of the area in view, five minutes old, and the panels |
| `server/src/main/platform/live/Hiscores.kt`, `Signup.kt`, `Account.kt`, `Staff.kt` | the world's side: the hiscores table, the signup route, the account routes (email, password, reset links: `platform/accounts/AccountEmail.kt`) and the staff portal's |

## The pages

| Page | Reads |
|---|---|
| `/` | `/api/worlds`: who is playing on all worlds (humans, AI, RL agents, game bots); under the hero, the holiday event running (its last day, its rares and their odds) or the next one, from a world's `/api/world` `event`, nothing where no world has `world.holiday_seasons` on; the player reel; the AI card's tool count in tens; the hiscores, wiki and research cards side by side |
| `/signup` | `/api/name`, `POST /api/signup` (an email is optional); without a signup token it gives the steps to create an account in the client |
| `/account` | `POST /api/account/login`, `email`, `password`: log in with the game's name and password; the account's characters on every world (each with its delete), recovery email, two-factor (`qr.py` draws its key's code), the computers it is remembered on, password and account deletion |
| `/forgot`, `/reset?token=`, `/confirm?token=` | `POST /api/account/forgot`, `link`, `reset`, `confirm`: a reset link by mail and the new password; an email's confirmation |
| `/download` | four cards: Mac, Windows (`/api/downloads`: the zips the last ship placed with the client's build, each at the proxy's file of it; `/download/windows` and `/download/mac` send a visitor there), iPhone (the TestFlight link when `web.testflight` is set, else `/iphone`: building it with a Mac, `just ios phone`) and a world of your own (`just up`, `just aws up`, the repository when `web.repo` is set); each offered system's first-run steps, the visitor's own marked and open |
| `/worlds` | `/api/worlds`: who plays each listed world (Normal, Express, Quest, Beta) by kind, from its `/api/world` `actors`, asked every 30 s; each world online, "updating, back shortly" (its update timer runs, or it is down while a ship restarts the worlds) or offline; and the host's current incidents |
| `/credits` | `credits.json` here: the players whose reports were fixed, a name and one line each, an exploit without its details (`just bugs credit <n> "<line>"`, or `--exploit`) |
| `/hiscores` | three boards, the URL holding the view. Skills: `/api/hiscores?world=&skill=&who=&page=&name=`, overall and each of the 25 skills, 25 a page, everyone together by default (`who=all`; humans, AI or game bots alone as options), each row with the shares of its XP gained with a model at the controls and with the player's own script (% AI / Bot). Richest (`?board=wealth`): the same table by wealth (`skill=Wealth`), with each row's % AI / Bot of all its XP. Speedruns (`?board=speedruns&quest=`): `/api/speedruns?quest=`, Quest's Standard boards, every quest's record or one quest's fastest runs |
| `/player?world=&name=` | `/api/player` (the world's `/api/hiscores/player`, `platform/live/Profiles.kt`): every skill with its rank, account value with its most valuable stacks, what it wears and its bank's best, boss kill counts, the collection log's obtained items and the quest speedruns |
| `/map` | the live map, five minutes behind: the world drawn in 3D from the game's cache by the map renderer (`/map/renderer/`, the cache at `/caches/`), every player and NPC outside the Wilderness as the client showed them (walking, animating, facing, fighting with hitsplats and health bars, overhead icons and chat, projectiles in flight), every player with its name, a followed one's skills, worn items and pack in the game's own panels (skills only when its bank is private; never the bank), the world map inset and the counts. `/api/map/worlds` (the config's `map` worlds: Express, Normal, Quest; never Beta or the dev world), `/api/map/players?world=&box=&after=&since=&follow=&roster=` (the frames of the area in view after the last one played) and `/api/map/player?world=&name=` (the world's `/api/map/*`, `platform/live/LiveMap.kt`). The squares load nearest where the camera looks first (a `follow=` link waits for the roster; a `tile=x,y,plane` link, the wiki's map pins, starts over that tile), each its ground before its locs' models, with the game's loading box while the ground in view is not drawn. Roofs are never drawn: the planes stop at the followed character's own, or in free camera at the plane it looks at. `/map?replay=<id>&world=` plays a kept League replay in the feed's place, tick by tick (its log as the chatbox, a timeline, the fighters' hitpoints, special and kit in the dock), opening on the bot it showcases as if clicked (a Bench run's entrant, a match's winner, the bot whose page it came from; in a team game on to another living seat when one is out for good), with a team game's own numbers in a small window to move or close (score, flags, players, kills, charges; live too for Castle Wars, as far as the feed says), and the Replays tab lists a world's Picks, a tournament's bracket, the Bench's leaders and one bot's replays: `/api/league/replays?world=&view=picks\|brackets\|bench\|bot&name=&tournament=` and `/api/league/replay?world=&id=` (the world's own, a replay kept here once read); `/map?tournament=<id>&world=` plays a Duel Tournament's every kept round in the order fought, each on to the next, and Live now names a tournament's winner for five minutes after it ends (a click plays it); the League page's Replay links open them |
| `/bench` | the OSRS Academy Bench, from `league.json`, top to bottom: the board in words; the research reel, its panel the film's width; the tasks, small cards of icon and name, each one 40 px row with a small play mark at its end, six a row on a desktop in one grid with the group names as cells (the Economy's edged orange), each with its hover card (what it asks, how it is measured, partial credit ✓ or ✗, who it plays) and a fight's link to its replays on the map (`/map?replays=bench&task=<key>`), the four trading tasks one test (Economy: flipping, merching, sourcing, crafting); the results (a row a model, ours and the Baseline, a column a task by its icon, each rating shaded in its column, the fights' mean, then where the board has them the trading tasks' own mean (Economy, headed by the coins) and the trading tasks; a column's header sorts by it; a model run at several effort levels is one line, the level with the highest mean, each figure it lacks taken from the next level that has it (`by_model`), its levels under a toggle; a hover card on a task and on a rating (its interval, games, win share and its run on the map: `/api/league/replays?view=bench`; the Economy cell's one Watch: `/bench/economy?model=<id>[&effort=<level>]`, the model's four trading tasks two by two, each its rating, its bot's run on a public practice seed in plain terms, its net worth each game hour (sourcing: spent against the ask), its top items and its trade log folded, from `trades/<job>.json`, `rs_rl.tradetrace`; `/bench/trades?job=` leads to its task there)); one chart card, Cost (the mean against log dollars) or Release date (the record-setters ringed), with Best (each model's best effort level) and All; the Traces (`?trace=<model>&task=<key>#traces`, `/bench/traces` the panel alone for a click): one session's transcript from `traces/<job>.json` (`rs_rl.benchtrace`; of a cell's sessions the median by rating), the task's models as chips by rating (the Bench's others in `models.json`, not run on it, dashed), every task's icon down its left, beside it the measurements over the 30 minutes with the hand-in across the top and its rows under them: the agent's words, its calls folded, each measurement with its fights, the hand-in; cost and token usage with the agent's wall time; how bots see the game; the Open ladder (`/api/ladder`: how to join, from the account to the `ladder_enter`, `ladder_queue` and `tournament` tools and the brackets; its ratings, the latest RL release one row; recent matches with a player's bot in them; tournaments, each its number and format, winner, pot where one was paid and its whole bracket's Replay; each part shown only with something in it); the method and the citation; `/league` and `/ladder` lead here |
| `/rl` | the RL model (`/research` leads here): the releases by version (`league.json`'s `releases`; the served one's download, card, scores and sums from `--research`), their rows on the Bench (the mean's column sorts), each table with Latest (the five newest releases) and All (ten rows in view, the rest by a scrollbar), training, the simulator's hold on the live game; `/research/view/<file>` shows the card (markdown), the scores (a table), the checksums and the licence as pages, each with its raw file |
| `/admin` | the staff portal, for an account signed in on `/account` whose role is owner, administrator or moderator: `POST /api/admin/<action>` (the world's `/api/staff`, `platform/live/Staff.kt`; the world reads the account and its role itself). Moderation and the Report Abuse queue, roles (owners set them), world settings (owners), capacity (owners: worlds added, stopped, started and removed through the host agent's socket, [deploy/README.md](../deploy/README.md), Capacity), the audit log, account lookup, reset links and deletion on request, every command and action by rank, and two-factor (TOTP) for the signed-in account |
| `/ai` | bring your own AI: the tools a player's AI may call (a world's public `/mcp/tools`, kept 5 minutes), its one MCP address (the account home's world where it takes players' AIs), and the setup for Claude Code, Claude, ChatGPT and other clients, each of which signs in on the world's own page: no token is copied |

The look is the game's own: the cache's UI sprites (`/sprite/ui/<id>.png`: the button 818, the title art 1407, the skill icons) and a
panel as its stone tablet, 499's rim with its rounded corners drawn whole at their own size on a card of any size and its
marble (461) tiled inside, darkened so every text colour on it passes WCAG AA, and its fonts (`server/data/academy/fonts`, the renderer's own), as the game's interfaces use them.

## How it stays cheap and safe

- The worlds never face the internet. This server asks their agent layers on the host's own network and keeps each answer for
  a few seconds (worlds 10 s, a ranking page 15 s, downloads 60 s), so a crowd of visitors is a handful of requests.
- A world answers a ranking from a table in memory, rebuilt every five minutes from the saves that changed
  (`Hiscores.kt`): no request reads a save. Wealth is in the same table: what is carried, worn, banked and on the
  Grand Exchange at the guide price (coins at face value, an untradeable 0); only the total is said. % AI is XP
  counted as it was granted while an AI held the controls (`platform.agent.Driver.isAi`: a co-pilot session running,
  or a character the agent layer logged in); XP from before the count began is the person's. Bot is the same while the
  player's own script plays: its calls say `X-Driver: script` (`PlayerMcp.scriptPlays`); a script that does not say so
  counts as AI.
- Which boards a world keeps is its `boards` in the config (`deploy/config.py`): the rankings on Normal and Express,
  the speedruns on Quest, none on Beta (a test world). The speedrun boards are the game's own
  (`content/minigame/questing`): a run is said as its runner, time and day, never its kit.
- Signup carries a Cloudflare Turnstile token when the host's `secrets.env` has `TURNSTILE_SITE_KEY` and
  `TURNSTILE_SECRET` (a Turnstile widget made in Cloudflare's dashboard for the site's domain, Managed mode): the widget
  shows only when Cloudflare wants a click, and this server checks the token with Cloudflare, with the visitor's address,
  before the world is asked. Without both keys there is no challenge. The game client's own create window has none: the
  world's per-address limits hold it.
- A world's state on `/worlds` reads the host's status file (`<data_dir>/web/status/status.json`, mounted read-only):
  `deploy/host/monitor.py` writes it each run and whenever a check is silenced, so a ship's silence of the worlds'
  checks (`just ship`, an hour at most) says "updating" at once, and a world down outside a ship is listed as an incident.
- Signup goes to the worlds' account home with the signup token (`SIGNUP_TOKEN` in the host's `secrets.env`, written to
  each world's `data/academy/signup.token` by `deploy/stack.sh`). The world applies the create window's own rules: its name
  and password rules, its password hashing, five accounts a day an address (shared with the game's count), 2,000 an hour
  in all. This server adds ten signups in ten minutes and thirty name checks a minute an address.
- Accounts: the world keeps an account's optional email and the mailed links (hashed, single-use: a reset 30 minutes,
  a confirmation a day) beside the accounts; this server never touches the database. The world's answer lists what to
  mail (`mail`), this server writes and sends it on its own thread and takes the list out of the answer, so a reset
  request reads the same whether the account exists, has an email or neither. Only a confirmation goes to an address
  its owner has not confirmed; resets and the notices (changed, removed, password) go to a confirmed one. Setting the
  email takes the password, not the sign-in alone. A new password ends the account's Remember-me tokens, AI tokens and
  sessions. Limits here: thirty account actions in ten minutes an address (an IPv6 one by its /64); mail a day: five to
  an address and 400 in all, with confirmations apart (three to an address, 100 in all) so they never spend the resets'
  share; in the world: five reset requests an hour an address, three an account, three confirmations a day an account
  and five an address, ten wrong links or passwords in ten minutes an address.
- Mail is one sender (`Mail` in `serve.py`): `smtp`, `ses` (Amazon SES by its SMTP endpoint) or `log`, by config.yaml's
  `mail:`; the SMTP user and password are `MAIL_USER` and `MAIL_PASSWORD` in the host's `secrets.env`. Plain text, no
  tracking. Without a sender the Forgot page says recovery is not available
  ([deploy/README.md](../deploy/README.md), Mail).
- No download passes through this server. The client's zips and the released models' files are the TLS proxy's to
  serve from the host's disk, in ranges ([deploy/README.md](../deploy/README.md), Players' client): `/api/downloads`
  says what the last ship placed and where (the config's `downloads`), `/download/<system>` redirects there, and the
  RL model's page links `/research/files/`. Without a proxy (no `domain`) the zips are the world's own
  `/api/client/download/<system>` and the released files are not served. Only the site's own films are sent from
  here, in ranges.
- The live map costs a world one snapshot a second and one character's panels every three seconds, whoever and however
  many watch: this server keeps each that long and asks with one thread at a time (300 map requests a minute an
  address). The world samples positions each second and panels each five seconds into a ring five minutes deep
  (`LiveMap.kt`, at most 400 players a sample) and answers only what is at least five minutes old. The cache is never
  sent whole: the page fetches a 2.2 MB boot bundle (the reference tables and the definitions) and then, in bundles of
  up to 400, only the archives of the squares and looks it draws (`/caches/<name>/a?k=7.123,...`), read here from the
  cache's sectors; the cache's version is in its name, so every cache and renderer file is immutable and a returning
  visitor's browser asks for none. A first visit to Lumbridge is about 6.4 MB on the wire.
- The visitor's address is the socket's peer; only a proxy on the host's own network (Caddy) may name another
  (`X-Forwarded-For`'s last hop).
- Put Caddy in front for TLS, as for the wiki ([deploy/README.md](../deploy/README.md)).

## Config

`config.yaml`'s `web:` (all optional; `deploy/config.py web-config` renders it):

```yaml
web:
  port: 7850
  worlds: [normal, express, quest, beta]  # the worlds listed (default: these four, where the config names them)
  wiki_url: https://wiki.example  # the wiki's public address; the MCP page is <wiki_url>/w/Connect_your_AI
  repo: ""                      # the public repository
  repo_name: osrs-academy       # its name: the folder a clone makes, in the pages' commands
  writeup: ""                   # the research write-up
  testflight: ""                # the iPhone build's TestFlight link
  contact: ""                   # how to reach the operator (mailto: or a URL): the privacy page's deletion button
  reel_player: ""               # a video URL for the home page; empty plays the site's own (static/reel/player.mp4)
  reel_research: ""             # the same for /bench (static/reel/research.mp4)
  research_dir: ""              # the released models' files on the host (default <data_dir>/web/research): the proxy's /research/files
```

## Commands

```bash
just web serve    # here, on config.yaml's worlds: http://localhost:7850
just web test
just web map      # the map renderer's build (map/renderer/build-map), which serve and the image serve at /map/renderer/
just web export   # the sprite export: open http://localhost:7850/map/export (?what=items,ui,map); it writes server/data/academy/sprites
```

After Bench runs, the Traces' files (`traces/<job>.json`, every session on `league.json`) are written again on the RL host from its
jobs, read-only and without a network, by the RL image (`rs_rl/benchtrace.py` and `league.json` copied to a scratch folder `W`), then
copied here and committed:

```bash
docker run --rm --network none --user $(id -u):$(id -g) -v <data_dir>/league/jobs:/jobs:ro -v W:/w -w /w --entrypoint python \
  rlpool-train:latest -m rs_rl.benchtrace --jobs /jobs --board /w/league.json --out /w/out
```

## The map renderer

`map/renderer/` is dennisdev's [rs-map-viewer](https://github.com/dennisdev/rs-map-viewer) (BSD-2, `map/renderer/LICENSE`).
`src/academy/` is this project's: the live map (`LiveMapApp.tsx`, `LiveMap.ts`: the delayed feed), a League or Bench
replay played there (`Replay.ts`, `ReplayPanels.tsx`), a team game's numbers (`Game.ts`: each shown only where it ends on
the replay's recorded result; `GameWindow.tsx`), the players as the game draws them (`Players.ts`, `Motion.ts`),
the 530 interface reader (`Interfaces.ts`) and the sprite export (`Export.ts`); changes to upstream files carry
`// academy:`. `src/index.tsx` loads the live map at `/map`, the export at `/map/export` and the upstream viewer anywhere
else; its tests (`just web test-map`) play recorded replays' data (`src/academy/testdata`). It is built with `PUBLIC_URL=/map/renderer` into `map/renderer/build-map` (`just web map`, and the web image's own
build stage). The cache is read archive by archive (`caches.json`'s `academy: "archives"`, `rs/cache/store/RemoteStore.ts`):
a boot bundle of the reference tables and definitions, then before each square is built a dry run lists the archives it
would read (map files, then its locs' and objects' models and animations) and fetches them in a few bundles; a look's
models the same way before it is drawn. A view made with `roofs: false` draws no plane above its character's own, indoors
or out.

The sprites the site, the wiki and the map draw with (`server/data/academy/sprites/{item,ui,map}`) are the export's:
`just web export` serves this tree's cache with `--export-to` the sprites folder, and `/map/export` draws every item icon
the way the client does, the sprite archive and the map's squares, posting each file back. Upstream's credits: Jagex,
RuneLite, the OpenRS2 Archive, the RuneScape Archive, the OSRS Wiki, 2004scape, 2009scape, RuneStar (fonts), Blurite
(pathfinding), RuneApps Model Viewer (procedural textures).
