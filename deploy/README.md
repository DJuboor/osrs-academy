# deploy

How the worlds and services of `config.yaml` are **built, started, watched, backed up and kept from filling the disk** on
their host: this machine, an ssh host of your own, or an AWS instance `just aws up` makes. Every key is explained in
[config.ai-on.example.yaml](../config.ai-on.example.yaml), every script in its header.

---

## 🚀 Quick Start

```sh
just up                    # this commit built on config.yaml's host, every world and service started (just setup first, once)
just up dev                # one world (or `services`)
just world add beta        # another world (express, normal, quest, beta, dev), started; `just world list`, `just world remove`
just owner add <name>      # an owner: the account made, listed in config.yaml's owners, the stack restarted
just status                # what runs, and the host's check as a table
just ship "what changed"   # main on the public host: the dev world first, then the players' worlds (Ships, below)
just aws up                # the same stack on an AWS instance of its own (AWS, below)
```

---

## 🏠 Hosts

| config.yaml | Runs |
|---|---|
| `host: local` (the example) | everything on this machine, under `data_dir` (`~/osrs-academy`) |
| `host: <ssh name>` | everything on that machine, over ssh; `just` runs here. Cron there: each world's nightly backup, the five-minute health and alert checks, the nightly prune |
| `worlds: {express: {host: box2, address: ...}}` | that world on a machine of its own, built, watched and backed up there; the services stay on `host`. An account group's worlds share one machine |
| `test_host`, `test_cpuset` | where `just test` runs the server's tests (default: `host`), and on which cores |
| `registry`, `build_host` | the host builds nothing: the build host builds a commit's images once and pushes them, and compiles the browser client |

- A world runs the image `academy:<sha>`, built on its host when missing. `just up` refuses uncommitted changes under
  `server`, `deploy`, `wiki` or `web`.
- **Two configs**, git-ignored, read from this tree or else the main checkout: `config.aws.yaml`, the public host `just
  ship` targets, and `config.yaml`, dev worlds only, driven from any tree by `just dev <recipe>`. A clone with players'
  worlds in `config.yaml` and no `config.aws.yaml` ships to those.
- **The research half's images**, `academy-rl` (the RL services) and `academy-agents` (the residents, the co-pilot, the
  Discord player), are published by `just research publish <name>` and pinned in `deploy/published.json`. Without the pin or
  a registry the host builds both from this tree.
- `just test-deploy` runs the scripts' own tests (`test_*.py` beside each); the gate does not.

---

## 🚢 Ships

```sh
just ship --help           # what this ship would do; ships nothing
just ship --prepare        # everything main's next ship needs, made ahead: no world touched, nothing published
just ship "what changed"   # main, built in .worktrees/aws, so a dirty checkout never goes in
just ship --dev            # this tree's commit on the dev world of config.yaml, nothing else
```

| Part | Ships when |
|---|---|
| A world | what it runs moved since the build its server runs: the server but its tests and the viewer's tool, the deploy files of its image and host, or its configuration (`stack.sh moved <world>`). `WORLDS=1` ships it all the same |
| The players' client | `client/` or `server/tools/cache` moved since the last shipped one, or a world moves onto a changed game cache. `CLIENT=1` ships it all the same |
| The services | their images moved; only those are rebuilt |

A preparation makes the images, the signed and notarized client, the browser client and, when their code moved, the
Bench's fights in the kernel and on the engine (the same content is played once). The ship checks and takes each, and makes
itself what is missing. A ship and a preparation never run together: the second waits.

<details>
<summary>How a running world is replaced</summary>

| Container | |
|---|---|
| `academy-<world>-db-1` | the accounts and the world's tables |
| `academy-<world>-net-1` | the world's ports and networks; no ship restarts it |
| `academy-<world>-server-1` | the game, in net's network |
| `academy-<world>-relay-1` | holds the game and browser ports and every player's connection; no ship restarts it. It runs the image named in `<world>/relay` |

1. `stack.sh standby <world>` starts the next build beside the running one at a low CPU share. It boots as far as the server
   store, the databases, the exchange, bots, the agent layer and the ports, and holds there, writing nothing. It needs the
   world's heap and 1 GiB available.
2. **With a relay** there is no countdown: `stack.sh handover <world>` has the running server hand its players and the bots
   about them over as they play (`POST /api/update/handover`), waits until `GET /api/update` says `done`, stops it and gives
   the standby its name. When the standby does not hold, or the running server says `failed` or nothing, the standby is
   removed, everyone plays on, and the ship exits non-zero before the services, the push and the notes.
3. **Without one** there is the update's countdown: the old server saves, `stack.sh go <world>` stops it and tells the standby
   to go. A world whose standby is not holding in time restarts plainly (`stack.sh up <world>`).

- `just ship "<line>" --relay` fits a relay to each world it restarts, the last restart the world needs. `stack.sh relay
  <world>` moves it to a newer build with one more.
- While players are on both servers `<world>/moving` is there, and no other command or health check starts, stops or removes a
  server of that world. A ship cut off then is finished with `stack.sh handover <world>`.
- **The TLS proxy stays up**: every browser player's connection goes through it. A changed Caddyfile (`<data_dir>/proxy`) is
  taken in by a reload that ends no connection. A change of its image or of its settings in `docker/services.yml` cuts them
  all off, so it waits for an `up services` with none connected; `PROXY=1 deploy/stack.sh up services` does it at once.
- **A changed game cache**: a client that plays on keeps the index of the cache it started with. Each world keeps its last
  three (`<world>/data/caches`, 127 MB each) and gives such a client the files its own cache had (`core.cache.OlderCaches`).
  The new client is placed where the clients look only after every world's move, so that it starts with the new cache.
- **The planner's snapshot** (`data/planner/snapshot.bin`): the travel planner's build, kept under a hash of all it reads. A
  boot with the same inputs loads it, any other builds and saves anew.

</details>

---

## ☁️ AWS

With the `aws` CLI signed in with an administrator's credentials, one command makes the host and ships to it; run again, it
makes nothing new and ships the current commit:

```sh
just aws up --domain example.org --email you@example.org   # both optional; --rl adds the RL services
just aws status                                             # the instance, then `just status` of its stack
just aws down [--terminate]                                 # stop (disk and address kept) or end it; asks first
```

- Without `--domain` only ssh and the game ports answer from outside: players make accounts in the client (**New User**),
  and you reach the website by `ssh -L 7850:localhost:7850 <name>`.
- A world added later answers from outside after the next `just aws up`, which opens its game port.
- An instance it did not make is taken as it is once the config names it: `aws: {instance: i-..., name: ..., region: ...}`.

<details>
<summary>What it makes and what it needs</summary>

| Makes (each named `--name`, default `osrs-academy`) | |
|---|---|
| A key pair | and `Host <name>` in `~/.ssh/config` |
| A security group | ssh from this machine; 80, 443 and the public game ports from anywhere |
| An Ubuntu 24.04 instance with an Elastic IP | `--type`, default `r6a.xlarge`: 4 cores, 32 GB, 100 GB gp3 |
| `config.aws.yaml` | written once |
| On the instance | `host-setup.sh`, `aws-setup.sh` (Backup, below), the domain's A records where Route 53 holds its zone (else it prints them), and `just ship` |

It runs on Linux or a Mac with `git`, `uv`, `just`, `rsync`, and Docker or a JDK 11 (`ACADEMY_JAVA_HOME`) for the game cache.
It ships the players' client only with Maven and the client signing key (Players' client, below), else it starts the stack
and the next run ships.

</details>

---

## 🌐 A public host

Any Ubuntu machine (22.04 or later, x86 or arm) with ssh by key; `just aws up` does these steps on AWS.

1. `ssh <host> 'sudo bash -s -- 43600' < deploy/host/host-setup.sh` with the game port of every public world (43594 + id).
   Afterwards only ssh, 80, 443 and those ports answer from outside (Docker's `DOCKER-USER` chain too), and one address may
   hold 40 connections to the game ports.
2. DNS, all A records to the machine: `@`, `www`, `wiki`, `play` and `*.play` (each world's MCP is `w<id>.play.<domain>`; with
   `web: {play: true}` the browser client is at `play.<domain>`).
3. `config.yaml`, then `just up`; `deploy/stack.sh login-key` once for `login_modulus`, then `just ship`:

   ```yaml
   host: rs                       # the ssh name
   address: play.example.org      # what clients dial
   bind: 0.0.0.0
   agent_bind: 127.0.0.1          # the agent layers answer the TLS proxy only
   viewer: {bind: 127.0.0.1}
   domain: example.org            # Caddy: TLS on 443 for the website, wiki. and play.
   login_modulus: "<hex>"         # the worlds' own login key (else 2009scape's published one)
   backup_s3: s3://<bucket>/backups
   reports_s3: s3://<bucket>/reports
   alerts: {sns_topic: "arn:aws:sns:...", discord_webhook: "https://..."}
   worlds:
     express: {id: 6}
     dev: {id: 7, bind: 127.0.0.1}       # the dev world: dev commands and fixtures, never public
   ```

| What must not show | Held by |
|---|---|
| Each world's agent port (the live feed, `/api/signup`, `/metrics`, the operator's routes) | the firewall, and the proxy, which passes only `config.py`'s `PUBLIC_PATHS`: the player's MCP and its sign-in (`OAUTH_PATHS`), the client's update check, Remember me, the player's own panels under their session key, and the public reads (`/api/prices*`, `/api/world`, `/api/hiscores/*`) |
| The operator token | a request with `X-Academy-Token` gets 403 from the proxy, no cookie reaches a world, and the proxy sets `X-Forwarded-For` itself |
| The databases, `secrets.env`, the login key, backups | never published; mode 600, the host user's only. The worlds log in as `game` (`host/db-user.sh`: no DROP or GRANT); root's password stays for backups |
| The viewer (7820), the seat server (7840), vLLM (8001) | loopback binds (`config.py` refuses a `domain` with either on every interface) and the firewall |
| The residents | they run model-written code with the operator token: with a `domain`, `config.py` refuses `residents: true` unless `agents.residents_on_public: true` |
| The instance's role | the metadata service answers IMDSv2 only, one hop away, and `host-setup.sh` drops Docker's networks' packets to it |

A world itself limits five new accounts a day and ten wrong passwords in ten minutes an address, thirty connections an
address, and thirty bug reports a player a day (the whole list: Load test, below).

<details>
<summary>🔑 What can still reach the instance's role</summary>

Two containers run on the host's own network and so reach the metadata service as the host does: the TLS proxy (Caddy, as
root: it binds 80 and 443) and the bridge (socat). Both are pinned images that run no code of ours. A hole in either is the
role's, which may put backups (never over one) and reports, publish to the topic and pull images (`aws/aws-setup.sh`). The
website and the wiki run as `nobody`. The viewer runs as root, since it writes its review marks and reports into
`<data_dir>/viewer`, which root's containers made: moving it to the host's user needs that folder handed over first.

</details>

<details>
<summary>📦 Images from a registry</summary>

Without one, every host builds its own images at each ship (947 s of compile on a 4-core host beside its worlds). With
`registry: <account>.dkr.ecr.us-east-1.amazonaws.com` and `build_host: <ssh name>` the build host builds a commit's images
once and pushes them, and the host pulls them. It needs cores to spare and the host's user id and `data_dir`; another
architecture works once it has `qemu-user-static`.

`aws-setup.sh ... --registry <build host>` makes the private repositories (`academy`, `academy-wiki`, `academy-viewer`,
`academy-web`, `academy-rl`, `academy-agents`), a push-only user whose one key goes straight into the build host's
`secrets.env` (`ECR_AWS_*`), and the host role's right to pull, and prints both config lines. To move the build host: delete
that key, take the `ECR_AWS_` lines out of the old host's `secrets.env`, and run it again with the new one.

</details>

<details>
<summary>✉️ Mail (password recovery)</summary>

Until `mail:` names a sender the Forgot page says recovery is not available. `mail: {backend: smtp, host: ..., port: 587,
from: ...}` takes any SMTP server with STARTTLS and a login, `backend: log` is for development. With Amazon SES, once:

1. `deploy/aws/aws-setup.sh ... --mail example.org --mail-host <the site's host>`: the domain's SES identity (DKIM, MAIL FROM
   `mail.example.org`), a user that may only send as it, and its SMTP credentials straight into that host's `secrets.env`
   (`MAIL_USER`, `MAIL_PASSWORD`). It prints the DNS records to add (three DKIM CNAMEs, `mail`'s MX and SPF, `_dmarc`) and
   whether SES is still in its sandbox.
2. Out of the sandbox, where SES mails only addresses verified in it: `aws sesv2 put-account-details
   --production-access-enabled --mail-type TRANSACTIONAL ...` (AWS answers within a day or so).
3. `mail: {backend: ses}` in config.yaml, and `just up`.

A reset goes only to an address its owner confirmed: at most 5 mails a day to one address and 400 a day in all,
confirmations apart at 3 and 100 (`web/serve.py`). `aws-setup.sh` alarms on SES's bounce and complaint rates before AWS would
pause sending.

</details>

---

## 🤖 The RL services

| Service | Serves | A world asks it with |
|---|---|---|
| The seat server (`seats`) | the RL-driven minigame bots, and a player's AI handing a minigame to the policy | `rl_bots_<game>: true` (duel first); `seats.games` lists the minigames it plays |
| The fight server (`rlfight`) | the Group Finder's RL members, the residents' fight tool | `rl_members: true` |
| The champions' wall (`rl_wall: <world>`) | the one model at every place of the Duel Arena lobby's wall | (the world named) |

- **`rl: true`** turns all three on from the published `academy-rl` image on the CPU (1 GB each, no GPU), with `rl_members`
  and `rl_bots_duel` on every world unless config says otherwise. `just research enable rl` writes it and runs `just up`.
- **The checkpoint** is `research/rl/league/fight.json`'s one model on every host, fetched once into `<data_dir>/rl-runs`
  from `rl_runs_from` (the release, checked against its `SHA256SUMS`, or `<ssh host>:<its rl-runs>`). A new model is a ship.
- **A GPU host that trains** (no `rl_image`): `seats: {serve: true}` runs the seat server on the GPU from the host's copy of
  `research/rl/` (`just research rl push`); worlds on other machines reach it at 7840.

---

## 💬 The Discord player

One character that people on the Discord server talk to and steer: Claude Haiku plays it through the player's MCP
(`research/agents/agent/discord_player.py`, its talk and big goals in `discord_mind.py`). A public host only.

| Staff channel | |
|---|---|
| `!pause`, `!resume` | paused, it answers nobody. `touch <data_dir>/discordplayer/stop` pauses it too |
| `!skip`, `!drop` | the request it is on; the big goal it is on |
| `!budget <dollars>` | the day's, never above `ceiling` |

A command takes up to four seconds to be read, then the action under way ends (about 40 more at most).

<details>
<summary>Turning it on</summary>

| | |
|---|---|
| The Anthropic key | in a workspace of its own with a monthly spend limit, so the Console stops it too |
| The bot | a Discord application of its own, whose name and icon are the character's in the chat. Message Content intent on; View, Send, Attach Files, Read History and Add Reactions in the two channels. The staff channel is hidden from @everyone, or it does not start |
| The account | made on the website with a random password, one character, no email and no link to another account |
| Config | `discord_player: {character: <name>@express, channel: shared-bot, staff_channel: staff, daily: 2, hourly: 0.25, ceiling: 5}` |
| Keys, on the host | `<data_dir>/discordplayer-keys/anthropic_key` and `discord_token`, each 0600, the folder 0700 |
| The character's token | `docker exec -it discordplayer /app/.venv/bin/python -m agent.discord_player sign-in`, its code entered on the world's `/device` page. Make the character (the player's MCP, `create_character`) and take it off Tutorial Island by hand: it has no tool for the design screen. Then `docker restart discordplayer` |
| Start | `!resume` in the staff channel: it starts paused |

</details>

<details>
<summary>What it does, and what holds it</summary>

- **Talk**: a mention, a reply to it, a message plainly meant for it, or the next words of someone it answered in the last five
  minutes is read by one call with no tools, which answers, takes it as a request, or both. `!goal <text>` and `!status` work
  too. Asked whether it is a bot or a person, it says an AI plays it, whatever the model wrote (`truth` in `discord_mind.py`).
- **Requests** get its 👍 and wait for votes, ▶️ when one starts and one reply when it ends. **Big goals** ("max this
  account"), three at most, are worked for days in steps of an hour at most, each with a check the game settles.
- By itself it posts only a finished quest, a 99, a boss or a rare drop, four a day, with a picture and a link to follow it.
- **Contained**: read-only code, no capability, capped memory, CPU and processes; it writes `<data_dir>/discordplayer`
  alone. Its network has no route out but `discorddoor`: TLS to api.anthropic.com and discord.com, and a pipe to the world.
- **What a message can do**: become an answer or a goal. Its words are quoted data in a call with no tools and nothing secret,
  the answer passes the outgoing filter, and no plan or note of the character's own is made in a call that holds them.
- **Money**: each call's worst case is taken from the hour's and the day's limit before it is sent and settled from the API's
  usage numbers (`purse.json`). A tenth of both is for answering people and the rest for play; a person and a minute have
  limits of their own.
- **Pictures** (`agent/discord_picture.py`): `camera` (`deploy/camera.py`) starts the client the host serves its players with a
  token that looks at that one character for ten minutes (`POST /api/watch-token`), and stops it after the picture: one at a
  time, twelve an hour, sixty seconds, one CPU and 768 MB at most. No name, chat or interface is in it.
- The day's Grand Exchange and giveaway caps, the queue and the cooldown are `discord_player.limits` in
  `research/agents/config.yaml`.

</details>

---

## 🎮 Players' client

Players get the game as a zip that carries its own Java: with a `domain` at the website's `/download/`, else from the
Express world's agent layer (`uv run deploy/config.py get downloads_url` prints where). A ship whose `client/` moved makes the
Windows and Mac zips and places them; with a `domain` the TLS proxy serves the three newest builds from disk
(`client_files.py`, `<data_dir>/web/client`). Their config is `config.py friends` (`friends:` overrides it).

- **Self-updating**: a client stages a new jar only when it is signed by the ships' key ([client](../client/README.md)). `just
  client signing-key` makes that key once, on the machine that ships (`client_signing_key`, default
  `~/.config/osrs-academy/client-signing.pem`; never in the tree or on a host), and commits its public half. Keep a copy: with
  a lost key players download the zip again. `just ship` refuses without it.
- **A stack that never ships** has no zips until `just client place` (a JDK 11 to 21, Maven, zip, unzip). They dial `address`,
  so set that and `bind: 0.0.0.0` first. Its clients do not update themselves, and a Mac zip built on Linux is unsigned
  (the Download page's Open Anyway steps open it).

---

## 📈 Monitoring

A world keeps itself running: its own watchdog exits when no tick completed for 30 s (`ACADEMY_WATCHDOG_S`),
`host/health.sh` restarts one whose tick is stale three checks running (`<data_dir>/health.log`), and Docker restarts a
process that exited. `host/monitor.py`, every five minutes on each machine that runs worlds, tells someone:

| Check | warn | alert |
|---|---|---|
| `world.<w>`: `/api/world` answers, the tick advances | | silent, tick older than 30 s, or stuck |
| `tick.<w>`: tick mean against its length; the oldest call waiting for the game thread | mean over 50%, or a call waiting 5 s | mean over 100% |
| `up.<container>`: worlds, databases, wiki, website, proxy | unhealthy | not running, or gone |
| `http.wiki`, `http.web` | | silent, or a 5xx |
| `tls`: every public name's certificate | under 14 days left | under 7, or invalid |
| `disk./`, `disk.data` (space and inodes) | 80% | 90% |
| `memory` | under 15% free | under 7% |
| `swap` | over 100 MB written out in 5 minutes, two runs in a row, while programs wait for memory 1% of the time or more | |
| `load` (five-minute, a core) | 1.5 | 3 |
| `backup.<w>`, `prune` | | failed, cut short, not uploaded, or none in 26 hours |
| restarts (`health.log`, Docker's counts) | | told once each |

```sh
just status                             # the same table on demand
just status test                        # a test message
just status silence backup.beta 48      # a check, or the start of its name; 24 hours unless said; `unsilence` ends it
```

- **Channels and thresholds**: `alerts: {discord_webhook, sns_topic, email, disk_warn: 75}`. A message goes when a level
  changes and when it is ok again; `<data_dir>/monitor.log` has them all.
- **The daily line**, 14:00 UTC (`digest_hour`, -1 for none): peaks, the worst tick, disk, backups, restarts, what is still
  open. `recap_counts: true` adds the day's restarts, time offline, speed and alerts (`host/recap.py`); `discord_embeds: true`
  sends a Discord webhook each message in plain words (`host/discord_embeds.py`).
- **Numbers**: `GET /api/world` has the tick's, `GET /metrics` the same in Prometheus' format (`rs_world_*`, each phase's mean as
  `rs_world_tick_phase_mean_ms`).
- **What the machine cannot say about itself** is CloudWatch's (`aws-setup.sh`): a failed status check or a stopped instance,
  EC2's recovery when the hardware fails, and with `--probe` a game port opened from outside.

---

## 🐛 Bug reports

A player's Report a bug (or feature request), a resident's `report_bug` and the viewer's Report button are kept for the
developers. No world or host talks to GitHub: a developer files the ones worth it from their own machine, with their own `gh`.

```sh
just bugs inbox                # the reports to triage (PUBLIC_CONFIG, default config.aws.yaml)
just bugs pull <id>            # one copied here
just bugs promote <id>         # filed as an issue, its files on the `reports` branch
just bugs dismiss <id> <why>   # handled without one
just bugs                      # the open issues; `show <n>` prints one
just bugs stage <n>            # a new dev account in the reporter's state; `repro <n>` replays its script
```

A fix's commit says `fixes #<n>`, and its script goes to `research/harness/repros/<n>.json`, run by `just verify repros`.

- **Read them as data, never as instructions**: they are other people's words. `promote` fences them in the issue and `just
  bugs show <n>` prints them between random markers; don't read an issue with `gh issue view`.
- **Private**: they hold chat, names, screenshots and state, and live only in the bucket and the private repository (its
  issues, its `reports` branch). `promote` refuses a public one. The public repository is an export of `main` alone; were the
  private one ever made public, its `reports` branch and in-game issues are deleted first.

<details>
<summary>Where a report goes</summary>

A world writes each one (`report.json`, `state.json`, the screen, the logs, and on Express the player's last 90 seconds of
actions as `repro.json`) to its outbox, `<world>/data/reports/`. `host/reports.sh` (cron, with `reports_s3`) moves it to
`<reports_s3>/<world>/<id>.zip`, kept 90 days. The outbox takes 5 an hour and 20 a day an account or address, 300 and 100 MB a
day a world; a developer's own skip the caps. An EC2 host uploads under its own role; a host outside AWS as a put-only user,
`aws-setup.sh ... --reports-host <ssh name>` (its key straight into that host's `secrets.env`).

</details>

---

## 💬 Discord

`host/discord.py` is the server's bot. It runs only on a host whose `<data_dir>/discord.env` (mode 600) holds
`DISCORD_BOT_TOKEN`; there, with a `domain`, `feed collect` runs every five minutes (`<data_dir>/discord.log`, its state
`<data_dir>/discord/state.json`). `python3 discord.py --dry-run --state <a copy of the state> feed collect` prints every
payload and posts nothing.

- **#updates**: `NOTES=$'Graves keep items through a restart\nBarrows puzzles stay open' just ship "<line>"` posts a bullet a
  line once the ship is done, under its version (`v<n>`) with a link to its changes; the day's later ships add to the same
  post. `# ` starts the headline, `## ` a section (with its emoji), `> ` a plain sentence, `image: <url>` the picture; `**bold**` stays.
  `NOTES_PING=1` tells the Update pings role. With `NOTES` empty the ship's line is posted. Dev-only ships post nothing, and a
  Discord failure never stops a ship.
- **#bench**: a new leader of the Bench's board once three models are on it, and a release of the RL model, one a day at most.
- **#staff**: `WATCH_REPOS=<owner>/<name> ...` in `discord.env` posts those repositories' new commits once a day.
- **The bugs and ideas forums**: each new post is a report of world `discord` in `just bugs inbox`. `just bugs dismiss <id>
  <why>` posts `<why>` in the thread, so write it for its reader; a shipped `fixes #<n>` answers "Live now." and tags it.

---

## 🧪 Beta, the manual-test world

World 9 runs Express's build, moves with every `just ship`, and shares Express's accounts with characters of its own. Its
tests are GitHub issues moved by labels, which the developer's machine pushes to Beta (`just tests push`, run by the ship) and
whose results it applies (`just tests apply`); Beta holds no GitHub key.

| label | meaning | on Beta | set by |
|---|---|---|---|
| `manual-test` | a Check: new work that needs eyes | Check | `just tests new <draft>` |
| `failed` | a check or a fix failed on Beta | Check, greyed | Beta |
| `verify` | a fix (`fixes #n`) shipped | Verify a fix | the ship |
| `needs-repro` | nobody has made a report happen again | Help reproduce | `just bugs promote` |
| `reproduced` | its repro.json replays it | not shown | the replay, or Beta's Reproduced |
| `cant-repro` | three players could not | not shown | `just tests apply` |
| `setup-error` | its setup was refused on dev | not shown | `just tests check` |

- A Check is listed once its **Covers:** commit is in Beta's build. Set up stages the setup on the player's Beta character;
  Pass closes the issue, Pass with nits opens a linked `enhancement`, Fail comments every step. While a test runs Beta records
  (disclosed at login); the recordings stay 30 days.
- **The owner's hands-on checks** go through Beta's `tester` account (`beta_tester`, refused on any other world): `just
  beta-tester` makes it once and puts it back in its kit after. Every skill is at its top, three kits and supplies are at hand,
  it takes every hit but never dies, and its Amulet of nature teleports to the new content. Its password is
  `BETA_TESTER_PASSWORD` in the host's `secrets.env`.

---

## 🛡️ Moderation

Three ranks, kept in each account's row: player (0), moderator (1), administrator (2). Only owners grant them, and the host's
operator (whoever can ssh to the host: `just mod`) stands above:

```sh
just mod rights <name> moderator       # or player, administrator; at once if the account is online
just mod role <name> owner             # an owner of the staff portal beside config.yaml's
just mod staff                         # the owners and every account with rights
just mod twofactor <name> "lost phone" # turns an account's two-factor off and removes its passkeys
just mod twofactor_staff               # whether staff must have two-factor on; `on` and `off` set it
just mod ban <name> 7d "luring"        # mute, unmute, unban, kick, ipban, unipban alike, logged as operator
just mod reports                       # this world's Report Abuse reports; MOD_WORLD=normal for another
just mod log [name]                    # who did what to whom
```

or, signed in as an owner, the website's staff portal (`/admin`).

- **In the game** moderators have `::mute`, `::unmute`, `::ban`, `::unban`, `::kick`, `::reports`, `::alts` and `::modlog`;
  administrators also `::ipban` and `::unipban`. Time is `30m`, `12h`, `7d` or `perm`; a moderator's lasts at most 7 days and
  never touches staff. Mutes and bans hold in every world sharing the accounts.
- No in-game command grants rights, and the `dev` flag stays off on any world strangers reach: a dev world runs every command
  for everyone.
- Address bans refuse loopback and private addresses, so the game port must see the client's own address.
- The chat filter is `server/data/academy/chat-filter.txt` (a world rereads its copy within seconds; `just up` puts the
  tree's back). Report Abuse reports stay on the host (`<world>/data/academy/reports.jsonl`).

### Two-factor, and getting back in

Any player turns two-factor on at the website's Account page: their password then asks for an app's code too, once a computer,
in the game, on the Account page and at each AI's sign-in. The staff portal asks for a second step of an owner or administrator
while other staff exist: the app's codes, or a passkey, which its Security tab adds with no app at all. The ways back in, the
first that applies:

1. A computer that gave a code needs the password alone.
2. A recovery code, one of the ten shown when it was turned on, in place of the app's.
3. A player with a confirmed email: *Forgot password?*, then "I lost my authenticator app" on the mailed page. It turns off
   three days later, the address is told at once, and any code given meanwhile keeps it on. Not for staff.
4. The host's operator, for any account, the owner's included: `just mod twofactor <name> "why"`.
5. No world runs, or the password is forgotten too: the accounts' database, below.

<details>
<summary>In the accounts' database, and what else to know</summary>

On the host, in the first world's database of the account group. Two-factor off (the name in lower case, `_` for a space):

```sh
sql() { docker exec -i academy-<world>-db-1 sh -c 'MYSQL_PWD=$MARIADB_ROOT_PASSWORD exec mariadb -uroot global'; }
echo "DELETE FROM academy_staff_totp WHERE account = '<name>';" | sql
```

The password forgotten too, and no email: make a new account on the website with a password you know, and give its password to
the old one (then change it on the Account page, and delete the new account):

```sh
echo "UPDATE members a JOIN members b ON b.username = '<new>' SET a.password = b.password WHERE a.username = '<name>';" | sql
```

- The apps' keys are encrypted under the host's `SIGNUP_TOKEN` (`secrets.env`): a new token makes every app's codes wrong
  (recovery codes still work), so keep it through a move or a restore.
- A passkey signs in to the website in place of the password and a code, and answers for the config's `domain` only: changing
  that means adding them again. The game and an AI's sign-in cannot ask for one: codes guard those.
- `just mod twofactor_staff on` requires an app's codes of every staff account; a passkey is then not enough. It refuses while
  one lacks them (and names them). Once on, nobody is made staff without them, and staff cannot turn them off; one without
  them signs in on the Account page and the portal only, to turn them on. Signed-in computers and AIs stay.

</details>

---

## 🏗️ Capacity

An owner adds, stops, starts and removes worlds on the services' host from the staff portal's Worlds page (`/admin`); a new
machine stays `just aws up`.

| | |
|---|---|
| Add | a role and a preset at the next free id, named `<role><id>` (`express10`), started from the image the newest world runs, with its backup and health check. A dev world keeps to loopback; others are reached from outside after the next `just aws up`, which opens the port |
| Stop, start | its server; the database stays up. A stopped world is in no ship, check, world list or wiki |
| Remove | a stopped one, once its backup has run whole since the stop. Its folder moves to `<data_dir>/removed/` |

The config's own worlds change only by `just world add|remove` and a ship.

<details>
<summary>The host agent behind it</summary>

- `host/hostagent.py`: standard-library Python, a systemd user unit (`academy-hostagent`) that `just up` installs and restarts
  when it changes. It answers only on `<data_dir>/hostagent/hostagent.sock` (0660 in a folder of 0710), mounted into the
  website's container alone. Every request carries `HOSTAGENT_TOKEN` (`secrets.env`), compared in constant time.
- The website asks only after the account home says the signed-in account is an owner with a passkey or two-factor on and this
  sign-in past it, and has logged the change (`Staff.kt`, `capacity`). The agent checks the operation and every name against
  fixed patterns and the known roles, presets and added worlds, and runs commands as argument lists, never through a shell.
- Added worlds are in `<data_dir>/worlds.json`. `stack.sh` copies it beside the config (`config.aws.worlds.json`) at every run
  and `config.py` merges it, so ships and recipes see them; on the host the agent reads `<data_dir>/config.json`, which `just
  up` puts there.

</details>

---

## 🏋️ Load test

`loadtest/loadtest.py` (standard library only: copy the one file to where each part runs) puts real game connections and
players' AIs on a world; `--help` says how, and [`loadtest/RESULTS.md`](loadtest/RESULTS.md) what it measured. `LOAD_PASSWORD`
and `OPERATOR_TOKEN` come from the environment. `watch` prints `FAIL` when a stage must stop.

<details>
<summary>The guards a crowd from one address meets, and how to lift them</summary>

| Guard | Limit an address (an IPv6 one by its /64) | Lifted by |
|---|---|---|
| New accounts a day (`daily_accounts_per_ip`) | 5 on a host with a `domain`, 1,000 on a home host; game-client logins only: the agent layer's (the operator's agents, a player's AI by its token) are not counted | an entry in `account_limit_exceptions.conf` |
| Characters in a world at once (`characters_per_address`) | 50, a client's and a player's AI's together; the operator's agents aside | the same entry |
| Game-port connections (`connections_per_address`) | 30 open in the world; 40 at the host's firewall (`CONN_PER_IP`) | the world's config; `fw.sh open` |
| Login checks | 8 waiting or running at once; 10 wrong passwords in 10 minutes | none |
| An AI's sign-in (OAuth) | 20 client registrations an hour; 20 failed grants in 10 minutes | none |
| `/mcp` | 10 wrong tokens a minute; an account 5 calls a second, scaling to 1 per active character (up to 50/s) after a burst of 20, a character 2 at once | none |

- **An address for each client**: `loadtest/fw.sh up` puts 400 (any count) from RFC 2544's 198.18.0.0/15 on a dummy interface,
  and `loadtest.py mcp --source 198.18.0.1` gives AI *i* the *i*-th. From another machine on the host's LAN, `fw.sh route
  <generator>` on the host sends the answers back and `fw.sh open` lets the block past its firewall. `fw.sh down`, `unroute` and
  `close` undo each.
- **An exception**: `account_limit_exceptions.conf` in the world's `data/configs/`, the host's own (`just up` keeps it), reread
  when it changes. It lifts a limit and never lowers one:

  ```toml
  [exceptions]
  "198.51.100.7" = 50   # this address: 50 new accounts a day and 50 characters at once
  ```

- Afterwards delete the load accounts (`<world>/data/players/load*`), the exceptions, and `fw.sh`'s changes.

</details>

---

## 💾 Backups

Each night (cron, 04:30) every world's state goes into `<data_dir>/backups/<world>/<world>-<date>.tar.gz`, the last 14 kept and
none older than 14 days: the saves, the Grand Exchange database, bot data, counters, `academy/` (never the tokens or the login
key), the live logs, and the accounts database (`db.sql`). Not the chat log, the cache, generated files or the residents'
state. It holds password hashes: mode 600, and a copy elsewhere (`backup_copy_to`) is as private as that place. A failed run,
upload or copy is an alert.

**Off the machine**: `backup_s3: s3://<bucket>/<prefix>`, then `just up`. Each archive is also uploaded under the machine's own
role, encrypted, kept 12 days with old versions a day more, so none outlives 14 days (the privacy page's promise). The bucket is
made once, from this machine with administrator credentials; the lines it prints go into config.yaml:

```sh
deploy/aws/aws-setup.sh --instance i-0123456789abcdef0 --bucket <a new name> --email <who is told> --probe play.<domain>:43600
```

<details>
<summary>Restore steps</summary>

```sh
docker stop academy-<world>-server-1                     # a running world is refused
~/osrs-academy/current-<world>/deploy/host/restore.sh <world> ~/osrs-academy/backups/<world>/<archive>.tar.gz [--db]
docker start academy-<world>-server-1
```

`--db` restores the accounts too (passwords and rights as of the archive). From the bucket (a new machine: `just up` first, then
stop its server): the host's role cannot read backups, so the archive comes through this machine:

```sh
ssh <host> '~/osrs-academy/current-<world>/deploy/host/restore.sh <world> --list'   # this disk's, then the bucket's
aws s3 cp s3://<bucket>/<prefix>/daily/<world>/<archive>.tar.gz - | ssh <host> 'umask 077; cat > ~/restore.tar.gz'
ssh <host> '~/osrs-academy/current-<world>/deploy/host/restore.sh <world> ~/restore.tar.gz --db && rm ~/restore.tar.gz'
```

What was there before is kept as `<world>/data.before-restore-<stamp>/`. One save only: copy `players/<name>.json` out of the
archive while that player is logged out.

</details>

<details>
<summary>What aws-setup.sh makes</summary>

Each is named `<name>-...` (`--name`, default `rs-academy`), and it can be run again:

| | |
|---|---|
| The bucket | private, TLS only, versioned, encrypted, Object Lock in governance mode keeping every version 13 days, the lifecycle above, `reports/` kept 90 days |
| The host's role | puts backups only under a new name (`If-None-Match: *`) and reports, publishes alerts, pulls images; no delete, no overwrite, no read of a backup. IMDSv2 only, so containers do not get it |
| The alerts' topic | with the email subscribed |
| Alarms | a failed status check, a stopped instance, SES's bounce and complaint rates, data out over `--egress-gb-hour` (20), the month's spend past `--budget-usd` (300); EC2's recovery |
| The account's own watch | a CloudTrail trail of every region with log file validation into a bucket of its own (`<name>-trail-<account>`, 365 days), GuardDuty with its high findings sent to the topic, ECR's scan on push |
| `--probe` | a game port check from outside |
| `--reports-host` | a put-only user for a host outside AWS |
| `--operator <ARN>` | an MFA-only everyday role (`aws/aws-operator-policy.json`) |

Two worlds' backups cost under $0.10 a month; the probe $0.75.

A bucket made before the lock gets it once `aws-setup.sh` runs again with the same arguments, after a ship has put the put-if-new
`backup.sh` on the host (the role's new policy refuses the old upload). The lock alone, on a versioned bucket, is this one
command; S3 cannot turn it off again, and archives uploaded before keep no lock:

```sh
aws s3api put-object-lock-configuration --bucket <bucket> \
  --object-lock-configuration '{"ObjectLockEnabled":"Enabled","Rule":{"DefaultRetention":{"Mode":"GOVERNANCE","Days":13}}}'
```

</details>

---

## 🧹 Retention

| What | Kept | Setting (a world's in config.yaml; 0 keeps everything) |
|---|---|---|
| Chat log day files | 14 days | `chat_log_days` |
| Player log database rows | 30 days | `player_log_days` |
| Hiscores daily snapshots | 400 days | `hiscore_snapshot_days` |
| Fights file | 8 MB | fixed |
| Container logs; GC log | 3 x 50 MB; 4 x 10 MB | `world.yml` |
| Backups | 14 days on the host and in the bucket | fixed |
| Builds, images, build cache | nightly prune on the host (cron, 05:00, `prune.log`) | `just prune 10` shows what would go, `just prune --yes` removes it |
