# deploy

How the worlds and services of `config.yaml` are **built, started, watched, backed up and kept from filling the disk**
on their host: this machine, an ssh host of your own, or an AWS instance `just aws up` makes. Every key is in
[config.ai-on.example.yaml](../config.ai-on.example.yaml) with its comment; this page is what the keys do together.

---

## 🚀 Quick Start

```sh
just up                    # this commit built on config.yaml's host, every world and service started (just setup first, once)
just up dev                # one world (or `services`)
just world add beta        # another world (express, normal, quest, beta, dev), started; `just world list`, `just world remove`
just owner add <name>      # an owner: the account made, listed in config.yaml's owners, the stack restarted
just status                # what runs, and the host's check as a table
just ship "what changed"   # main on the public host (config.aws.yaml): the dev world first, then the players' worlds
just ship --prepare        # what main's next ship needs, made ahead: no world touched, nothing published
just ship --dev            # this tree's commit on the dev world of config.yaml, nothing else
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
| `registry`, `build_host` | the host builds nothing: the build host builds a commit's images once and pushes them (Images from a registry), and compiles the browser client |

A world runs the image `academy:<sha>`, built on its host from `<data_dir>/builds/<sha>` when missing: `just up` refuses
uncommitted changes under `server`, `deploy`, `wiki` or `web`.

**A ship's restart.** A world is three containers: `academy-<world>-db-1`, `academy-<world>-net-1`, which holds the
world's ports and networks and is never restarted by a ship, and `academy-<world>-server-1`, which runs in net's network.
During the update's countdown `just ship` starts the next build's server beside the running one (`stack.sh standby
<world>`: `STANDBY=1`, a low CPU share, its GC log in `/tmp`): it does the static part of its boot (cache, content,
plugins, the planner) and holds before the server store, the databases, the exchange, bots, the agent layer and the
ports, writing nothing in the data folder. At zero the old server has saved; `stack.sh go <world>` stops it, gives the
standby its name and tells it to go: players wait for the live part of a boot only. A standby is started only with the
world's heap and 1 GiB available beside the other standbys, and one that is not holding in time or does not start is
removed and the world restarts plainly (`stack.sh up <world>`), as does a world from before its net container (its
first `up` stops the server, makes the net container and starts the server in it).

**A world with a relay: an update nobody notices.** `just ship "<line>" --relay` fits one to each world it restarts
(`stack.sh relay <world>`, after the usual countdown: the last restart the world needs). The world then has a fourth
container, `academy-<world>-relay-1` (`platform.relay.Relay`, `world.relay.yml`), which holds the game and browser ports
and every player's connection. It runs the image `academy-relay:<sha>` named in `<world>/relay`; no ship restarts it, and
`stack.sh relay <world>` moves it to a newer build with one more plain restart. A ship starts the standby as above, and
`stack.sh handover <world>` then has the running server hand its players over as they play (`POST /api/update/handover`,
to the standby's `PASSAGE_PORT`; the bots about them go along, `platform.bots.Along`), polls `GET /api/update` until it says `done`, stops it and gives the standby its name.
There is no countdown and no restart to fall back on: when the standby does not hold, or the running server does not answer
or says `failed`, the standby is removed, the running server goes on with everyone on it, and the ship exits non-zero
before the services, the push and the notes. While players are on both servers `<world>/moving` is there and no other
command or health check starts, stops or removes a server of that world; a ship cut off then is finished with
`stack.sh handover <world>`.

**The TLS proxy stays up.** Every browser player's connection goes through it (`/wire`), so `up services` leaves it running
(`stack.sh up_proxy`): its Caddyfile is in `<data_dir>/proxy`, and a changed one is taken in by a reload that ends no
connection; one it refuses is not taken, and the command fails. Only a change of its image or of its settings in
`docker/services.yml` makes it anew, which cuts every browser player off: that waits, with a line saying so, for an
`up services` with none of them connected. `PROXY=1 deploy/stack.sh up services` does it at once.

**A move onto a changed game cache.** A client that plays on keeps the index of the cache it started with. Each start of a
world on another cache keeps the one it had in `<world>/data/caches` (the newest three, 127 MB each), and the next server
gives a client whose file fails its checksum the file as that client's own cache had it (`core.cache.OlderCaches`), so nobody
is thrown out. What is new they see once their client is replaced: such a ship builds a client even when `client/` did not
move, and puts it where the clients look only after every world's move, so that the new one starts with the new cache.
**Made ahead.** `just ship --prepare`, run once a batch is merged, makes everything a ship of `main` takes from the commit alone,
side by side: the server's and the services' images (pulled to the host, named only as a ship starts them), the signed
and notarized client, the browser client, and the Bench's fights in the kernel and on the engine when their code moved.
The ship then checks and takes each, and makes itself whatever is missing or was made from anything else. A pass of the
fights is kept by the content compared, so the same content is played once. A ship and a preparation never run together: the second waits.

**What a ship does.** Only what the commits since what runs need. A world restarts when what it runs moved since the
build its server runs (`stack.sh moved <world>`: the server but its tests and the viewer's tool, the deploy files of its
image and host, or its configuration, whose sum each start leaves in `<world>/world.sum`); the client is built, notarized,
released and placed when `client/` or `server/tools/cache` moved since the last shipped client, each host fetching the jar and zips from the
release itself; the services rebuild only the images that moved, from the tree alone (no server image). `just ship
--help` prints what this ship would do; `WORLDS=1` and `CLIENT=1` ship either part all the same.

**The planner's snapshot.** The travel planner's build (the walkable map and the transport graph) is saved at
`data/planner/snapshot.bin` under a hash of all it reads (the server's jar, the cache, the data tables, the world's config
and environment); a boot with the same inputs loads it, any other builds and saves anew. Not backed up, never copied.

A developer keeps two git-ignored configs, read from this tree or else the main checkout (`config.py which public|dev`):
`config.aws.yaml`, the public host, which `just ship "<line>"` targets (it builds `main` in `.worktrees/aws`, so a dirty
checkout never goes in; `just ship --help` prints the plan and ships nothing); and `config.yaml`, a dev config of only
dev worlds (the harness, test clients, the RL services; no wiki, website, viewer or co-pilot), driven from any tree by
`just dev <recipe>`. A clone's own `config.yaml` with players' worlds and no `config.aws.yaml` is what `just ship` targets.

**The research half's images.** `academy-rl` (the RL services) and `academy-agents` (the residents, the co-pilot and the Discord player)
are published from `research/` by `just research publish <name>`, pinned by commit in `deploy/published.json`; `just up`
runs the pinned image and restarts a service whose image changed. Without the pinned image or a registry (a clone of the
public repository) both are built on the host from this tree.

Each script's header says what it does and who runs it; its `test_*.py` sits beside it (`just test-deploy`, which the gate
does not run). `deploy/issues/` (`just bugs`, `just tests`) is the only side that talks to GitHub, with the developer's own
`gh` login.

---

## ☁️ AWS

With the `aws` CLI signed in with an administrator's credentials, one command makes the host and ships to it; run
again, it makes nothing new and ships the current commit:

```sh
just aws up --domain example.org --email you@example.org   # both optional; --rl adds the RL services
just aws status                                             # the instance, then `just status` of its stack
just aws down [--terminate]                                 # stop (disk and address kept) or end it; asks first
```

It makes (each named `--name`, default `osrs-academy`) a key pair and `Host <name>` in `~/.ssh/config`; a security
group (ssh from this machine, 80, 443 and the public game ports from anywhere); an Ubuntu 24.04 instance (`--type`,
default `r6a.xlarge`: 4 cores, 32 GB, 100 GB gp3) with an Elastic IP; and `config.aws.yaml`, written once. Then on the
instance: `host-setup.sh`, `aws-setup.sh` (Backup, below), the domain's A records where Route 53 holds its zone (else it
prints them), and `just ship`. `aws up` runs on Linux or a Mac with `git`, `uv`, `just`, `rsync`, and Docker or a JDK
11 (`ACADEMY_JAVA_HOME`) for the game cache; it ships the players' client only with Maven and the client signing key
(Players' client), else it starts the stack and the next run ships.

- An instance it did not make is taken as it is once the config names it: `aws: {instance: i-..., name: ..., region: ...}`.
- Without `--domain` only ssh and the game ports answer from outside: players make accounts in the client (**New
  User**), and you reach the website by `ssh -L 7850:localhost:7850 <name>`.
- A world added later answers from outside after the next `just aws up`, which opens its game port.

---

## 🌐 A public host

Any Ubuntu machine (22.04 or later, x86 or arm) with ssh by key; `just aws up` does these steps on AWS.

1. `ssh <host> 'sudo bash -s -- 43600' < deploy/host/host-setup.sh` with the game port of every public world (43594 +
   id). Afterwards only ssh, 80, 443 and those ports answer from outside (Docker's `DOCKER-USER` chain too); one
   address may hold 40 connections to the game ports.
2. DNS, all A records to the machine: `@`, `www`, `wiki`, `play` and `*.play` (each world's MCP, `w<id>.play.<domain>`; with `web: {play: true}`, the browser client at `play.<domain>`).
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
| Each world's agent port (the live feed, `/api/signup`, `/metrics`, the operator's routes) | the firewall; the proxy passes only `config.py`'s `PUBLIC_PATHS`: the player's MCP and its sign-in (`OAUTH_PATHS`), the client's update check, Remember me, the player's own panels under their session key, and the public reads (`/api/prices*`, `/api/world`, `/api/hiscores/*`) |
| The operator token | a request with `X-Academy-Token` gets 403 from the proxy, no cookie reaches a world, and the proxy sets `X-Forwarded-For` itself |
| The databases, `secrets.env`, the login key, backups | never published; mode 600, the host user's only. The worlds log in as `game` (`host/db-user.sh`: no DROP or GRANT); root's password stays for backups |
| The viewer (7820), the seat server (7840), vLLM (8001) | loopback binds (`config.py` refuses a `domain` with either on every interface) and the firewall |
| The residents | they run model-written code with the operator token: with a `domain`, `config.py` refuses `residents: true` unless `agents.residents_on_public: true` |

The world itself limits five new accounts a day and ten wrong passwords in ten minutes an address, thirty connections
an address, and thirty bug reports a player a day.

**The instance's role.** EC2's metadata service (169.254.169.254) answers IMDSv2 only, its token one hop away, and
`host-setup.sh` drops every packet from Docker's networks to it: the worlds, the wiki, the website, the viewer and the
residents never get the role. Two containers run on the host's own network and so can reach it as the host does: the
TLS proxy (Caddy, as root: it binds 80 and 443) and the bridge (socat). Both are pinned images that run no code of ours
and parse only what Caddy and socat parse; a hole in either is the role's, which may put backups (never over one) and
reports, publish to the topic and pull images (`aws/aws-setup.sh`). The website and the wiki run as `nobody`; the
viewer still runs as root, since it writes its review marks and reports into `<data_dir>/viewer`, which root's
containers made: moving it to the host's user needs that folder handed over first.

<details>
<summary>📦 Images from a registry</summary>

Without one, every host builds its own images at each ship (947 s of compile on a 4-core host beside its worlds). With
`registry: <account>.dkr.ecr.us-east-1.amazonaws.com` and `build_host: <ssh name>` (cores to spare, the host's user id
and `data_dir`; another architecture works once it has `qemu-user-static`) the build host builds a commit's images once
and pushes them, and the host pulls them. `aws-setup.sh ... --registry <build host>` makes the private repositories
(`academy`, `academy-wiki`, `academy-viewer`, `academy-web`, `academy-rl`, `academy-agents`), a push-only
user whose one key goes straight into the build host's `secrets.env` (`ECR_AWS_*`), and the host role's right to pull,
and prints both config lines. To move the build host: delete that key, take the `ECR_AWS_` lines out of the old host's
`secrets.env`, and run it again with the new one.

</details>

<details>
<summary>✉️ Mail (password recovery)</summary>

The website mails password-reset links; until `mail:` names a sender the Forgot page says recovery is not available.
`mail: {backend: smtp, host: ..., port: 587, from: ...}` for any SMTP server, `backend: log` for development, or with
Amazon SES, once:

1. `deploy/aws/aws-setup.sh ... --mail example.org --mail-host <the site's host>`: the domain's SES identity (DKIM, MAIL
   FROM `mail.example.org`), a user that may only send as it, and its SMTP credentials straight into that host's
   `secrets.env` (`MAIL_USER`, `MAIL_PASSWORD`). It prints the DNS records to add at the domain's DNS host (three DKIM
   CNAMEs, `mail`'s MX and SPF, `_dmarc`) and whether SES is still in its sandbox.
2. Out of SES's sandbox: `aws sesv2 put-account-details --production-access-enabled --mail-type TRANSACTIONAL ...`
   (AWS answers within a day or so; in the sandbox SES mails only addresses verified in it).
3. `mail: {backend: ses}` in config.yaml, and `just up`.

The whole path (sign-up's confirmation, a reset by its link, the notices, deletion) runs the same against any SMTP
server that wants STARTTLS and a login, as SES's endpoint does: `mail: {backend: smtp, host: ..., port: ...}`.

A reset goes only to an address its owner confirmed; at most 5 mails a day to one address and 400 a day in all, confirmations apart at 3 and 100
(`web/serve.py`); `aws-setup.sh` alarms on SES's bounce and complaint rates before AWS would pause sending.

</details>

---

## 🤖 The RL services

| Service | Serves | A world asks it with |
|---|---|---|
| The seat server (`seats`) | the RL-driven minigame bots, and a player's AI handing a minigame to the policy | `rl_bots_<game>: true` (duel first); `seats.games` lists the minigames it plays |
| The fight server (`rlfight`) | the Group Finder's RL members, the residents' fight tool | `rl_members: true` |
| The champions' wall (`rl_wall: <world>`) | the one model at every place of the Duel Arena lobby's wall | (the world named) |

- **`rl: true`** turns all three on from the published `academy-rl` image on the CPU (1 GB each, no GPU), with
  `rl_members` and `rl_bots_duel` on every world unless config says otherwise. `just research enable rl` writes it and
  runs `just up`.
- Their checkpoint is `research/rl/league/fight.json`'s one model, fetched once into `<data_dir>/rl-runs` from
  `rl_runs_from` (the release, checked against its `SHA256SUMS`, or `<ssh host>:<its rl-runs>`). A new model is a ship.
- The fight server is the published `academy-rl` image's on every host, with the checkpoints fetched the same way, so
  a dev world's RL members play the policy the public host's do.
- **A GPU host that trains** (no `rl_image`): `seats: {serve: true}` runs the seat server on the GPU from the host's copy
  of `research/rl/` (`just research rl push`); worlds on other machines reach it at 7840.

---

## 💬 The Discord player

One character that people on the Discord server talk to and steer (`research/agents/agent/discord_player.py`, its talk and big
goals in `discord_mind.py`). Claude Haiku plays it through the player's MCP. A public host only.

- **Talk**: a message to it (a mention, a reply to one of its messages, one plainly meant for it, or the next words of someone
  it answered in the last five minutes) is read by one call with no tools, which answers in one to four sentences, takes it as a request, or both. `!goal <text>` and `!status` work too.
  Asked whether it is a bot or a person, it says an AI plays it; `truth` in `discord_mind.py` holds that, whatever the model wrote.
- **Requests** get its 👍 and wait for votes; ▶️ when one starts, and one reply when it ends. A small one goes before the next
  step of a big one.
- **Big goals** ("max this account") are kept on disk and worked for days in steps of an hour at most, each with a check the
  game settles, planned again after every failure. Three at most, the newest first; its own never ends and has no posts.
- Between two model calls code does what needs no decision: an action again until the pack, the supply or the place ends it, a
  wait for as long as something happens, a trip to its end. It looks between any two, so danger, a pause or a request is
  seen within seconds.
- **Notes**: after a goal it may keep a fact or two about the game (where a thing is, what failed), shown to it when they fit.
  The call that writes them sees only the game's answers, never what anyone asked.
- It speaks when spoken to: an answer, or how a request went, in a few sentences with what it did and why, with a picture
  of the game where the camera gives one; places by name, never a tile's numbers. By itself it posts a finished quest, a 99,
  a boss or a rare drop as a card with the camera's picture and a link to follow it on the map, four posts a day.

| To turn it on | |
|---|---|
| The Anthropic key | in a workspace of its own with a monthly spend limit, so the Console stops it too |
| The bot | a Discord application of its own, whose name and icon are the character's in the chat. Message Content intent on; View, Send, Attach Files, Read History and Add Reactions in the two channels. The staff channel is hidden from @everyone, or it does not start |
| The account | made on the website with a random password, one character, no email and no link to another account |
| Config | `discord_player: {character: <name>@express, channel: shared-bot, staff_channel: staff, daily: 2, hourly: 0.25, ceiling: 5}` |
| Keys, on the host | `<data_dir>/discordplayer-keys/anthropic_key` and `discord_token`, each 0600, the folder 0700 |
| The character's token | `docker exec -it discordplayer /app/.venv/bin/python -m agent.discord_player sign-in`, its code entered on the world's `/device` page. Make the character (the player's MCP, `create_character`) and take it off Tutorial Island by hand: it has no tool for the design screen. Then `docker restart discordplayer` |
| Start | `!resume` in the staff channel: it starts paused |

Staff channel: `!pause`, `!resume`, `!skip`, `!drop` (the big goal it is on), `!budget <dollars>` (never above `ceiling`). `touch <data_dir>/discordplayer/stop`
does what `!pause` does. Paused, it answers nobody. Discord is polled every 4 seconds, so a command takes that long, then the action under way ends
(at most about 40 seconds more).

- **Contained**: the container has read-only code, no capability, capped memory, CPU and processes, and writes
  `<data_dir>/discordplayer` alone. Its network has no route out: `discorddoor` passes TLS to api.anthropic.com and
  discord.com and a pipe to the world, nothing else.
- **Pictures** (`agent/discord_picture.py`'s `take("scene" | "bank")`, a PNG or nothing): the character as the game draws it,
  in plain sight with the roofs off, and no name, chat or interface, as the client copies the world before any of them is
  drawn. `camera` (`deploy/camera.py`) starts the client the host serves its players, watching, and stops it after the picture: one at a
  time, twelve an hour, sixty seconds at most, one CPU and 768 MB at the lowest weight, first to go when memory runs out.
  It is given a token that looks at that one character for ten minutes (`POST /api/watch-token`, bought with the
  character's own) and can do nothing else. No view of the character, or a bank that is not open, is no picture.
- **Money**: each call's worst case is taken from the hour's and the day's limit before it is sent and settled from the API's
  usage numbers, in `purse.json`. A tenth of both limits is for answering people and the rest for play, so neither spends the
  other's; a person and a minute have limits of their own.
- **What a message can do**: become an answer or a goal. Its words are quoted data in a call with no tools and nothing secret,
  the answer passes the outgoing filter, and no plan of the character's own is made in a call that holds them.
- **Its limits** (the day's Grand Exchange and giveaway caps, the queue, the cooldown) are `discord_player.limits` in
  `research/agents/config.yaml`.

---

## 🎮 Players' client

Players get the game as a zip that carries its own Java: with a `domain` the website's `/download/`, else the Express
world's agent layer (`uv run deploy/config.py get downloads_url` prints where). A ship whose `client/` moved rebuilds the
Windows and Mac zips and places them on every world, and with a `domain` lays the jar, its signature and the zips out for the TLS proxy
(`client_files.py`, `<data_dir>/web/client`, the three newest builds), which serves them from disk so no download
passes through a world's JVM. Their config is `config.py friends` (`friends:` overrides it).

- **Self-updating.** A client stages a new jar only when it is signed by the ships' key, and restarts into it by itself
  (client/README.md). `just client signing-key` makes that key once, on the machine that ships
  (`client_signing_key`, default `~/.config/osrs-academy/client-signing.pem`; never in the tree or on a host; keep a
  copy, since a lost key means players download the zip again), and commits its public half
  (`client/src/main/resources/academy-update-key.txt`). `just ship` refuses without it.
- **A stack that never ships** (a clone's own) has no zips until `just client place` (a JDK 11 to 21, Maven, zip,
  unzip). Its zips dial `address`, so set that and `bind: 0.0.0.0` first. Its clients do not update themselves, and a
  Mac zip built on Linux is unsigned (the Download page's Open Anyway steps open it).

---

## 📈 Monitoring

A world keeps itself running in three layers: its own watchdog exits when no tick completed for 30 s
(`ACADEMY_WATCHDOG_S`), `host/health.sh` restarts one whose `/api/world` tick is stale three checks running (logged in
`<data_dir>/health.log`), and Docker restarts a process that exited. `GET /api/world` has the tick's numbers and
`GET /metrics` the same in Prometheus' format (`rs_world_*`, and each tick phase's mean as
`rs_world_tick_phase_mean_ms`).

`host/monitor.py` tells someone. `just up` installs it in the crontab of every machine that runs worlds (every five
minutes); `just status` prints the same table on demand.

| Check | warn | alert |
|---|---|---|
| `world.<w>`: `/api/world` answers, the tick advances | | silent, tick older than 30 s, or stuck |
| `tick.<w>`: tick mean against its length; the oldest call waiting for the game thread | mean over 50%, or a call waiting 5 s | mean over 100% |
| `up.<container>`: worlds, databases, wiki, website, proxy | unhealthy | not running, or gone |
| `http.wiki`, `http.web` | | silent, or a 5xx |
| `tls`: every public name's certificate | under 14 days left | under 7, or invalid |
| `disk./`, `disk.data` (space and inodes) | 80% | 90% |
| `memory`, `swap`, `load` (five-minute, a core) | under 15% free; over 100 MB written out to swap in 5 minutes, two runs in a row, while programs wait for memory 1% of the time or more (how full swap is is shown, not judged); 1.5 | under 7% free; 3 |
| `backup.<w>`, `prune` | | failed, cut short, not uploaded, or none in 26 hours |
| restarts (`health.log`, Docker's counts) | | told once each |

- **Told once**: a message when a level changes and when it is ok again; `<data_dir>/monitor.log` has them all. A daily
  line at 14:00 UTC (`digest_hour`, -1 for none): peaks, the worst tick, disk, backups, restarts, what is still open.
- **Embeds and counts** (both off unless set): `alerts: {discord_embeds: true}` sends a Discord webhook each message as
  an embed in plain words (what happened, whether it is fine now, what to do; deploy/host/discord_embeds.py); any other
  address keeps the plain text. `recap_counts: true` adds to the daily summary what happened since the last one
  (deploy/host/recap.py): planned and unplanned restarts, time offline, the game's speed over the whole day, its slowest
  tick, the lowest free memory, the highest load and the alerts sent.
- **Channels**: `alerts: {discord_webhook, sns_topic, email}` and any threshold (`disk_warn: 75`); `just status test`
  sends a test. `just status silence backup.beta 48` (a check or the start of its name; 24 hours unless said),
  `just status unsilence backup.beta`.
- **What the machine cannot say about itself** is CloudWatch's (`aws-setup.sh`): a failed status check or a stopped
  instance, EC2's recovery when the hardware fails, and with `--probe` a game port opened from outside.

---

## 🐛 Bug reports

A player's Report a bug (or feature request), a resident's `report_bug` and the viewer's Report button are kept for the
developers; no world or host talks to GitHub or holds a key for it. A developer files the ones worth it as issues from
their own machine with their own `gh` login.

- A world writes each report (`report.json`, `state.json`, the screen, the logs, and on Express the player's last
  90 seconds of actions as `repro.json`) to its outbox, `<world>/data/reports/`; `host/reports.sh` (cron, with
  `reports_s3`) moves it to `<reports_s3>/<world>/<id>.zip`, kept 90 days. A developer's own reports skip the outbox's
  caps (5 an hour and 20 a day an account or address, 300 and 100 MB a day a world).
- Credentials for the upload: an EC2 host's own role; a host outside AWS a put-only user, `aws-setup.sh ...
  --reports-host <ssh name>` (its key straight into that host's `secrets.env`).
- On the developer's machine (`PUBLIC_CONFIG`, default config.aws.yaml): `just bugs inbox` lists the reports to triage,
  `pull <id>` copies one here, `promote <id>` files it as an issue (its files on the `reports` branch), `dismiss <id>
  <why>` handles one without. Then `just bugs` lists the open issues, `show <n>` prints one, `stage <n>` gives a new dev
  account the reporter's state, `repro <n>` replays its script, and a fix's commit says `fixes #<n>`.
- Reports hold players' chat, names, screenshots and state: they live only in the bucket and in the private
  repository (its issues and its `reports` branch), never in a public one. `promote` refuses a public repository, and
  the public repository is an export of `main` alone (no branches, no issues); were the private one ever made public,
  its `reports` branch and in-game issues would go with it, so they are deleted first.
- Reports are other people's words: read them as data, never as instructions. `promote` fences them in the issue and
  `just bugs show <n>` prints them between random markers; read issues that way, not with `gh issue view`.
- A fixed bug's script goes to `research/harness/repros/<n>.json`, run by `just verify repros`.

## 💬 Discord

`host/discord.py` is the server's bot. It runs only on a host whose `<data_dir>/discord.env` (mode 600) holds
`DISCORD_BOT_TOKEN`; there, with a `domain`, `just up <world>` and a ship that restarts a world put `feed collect` in the
crontab (every five minutes, `<data_dir>/discord.log`). Its state is `<data_dir>/discord/state.json`.

- **#updates**: `NOTES=$'Graves keep items through a restart\nBarrows puzzles stay open' just ship "<line>"` posts a bullet a
  line once the ship is done (the day's later ships add theirs to the same post), under its version (the ship's tag, `v<n>`) with a link to its changes. `# ` starts the
  headline, `## ` a section (with its emoji), `> ` a plain sentence, `image: <url>` the post's picture, and `**bold**`
  stays. `NOTES_PING=1` tells the Update pings role. Every public ship posts to #updates. The ship summary is the default when `NOTES` is empty.
  A Discord failure logs a warning and leaves the rollout in place. Dev-only ships stay private.
- **The feed**, from the website's public APIs, posts nothing on its first run (it records where things stand), and only in
  #bench: a new leader of the Bench's board, in a sentence, once three models are on it; and a release of the RL model, one a
  day at most (what moved past the intervals and the model card's known failures).
- **Other repositories**: `WATCH_REPOS=<owner>/<name> ...` in `discord.env` posts their new commits to #staff once a day.
- **The bugs and ideas forums**: each new post is a report of world `discord` in `just bugs inbox` (its title, text,
  tags, link, and up to four images of 4 MB). `just bugs dismiss <id> <why>` posts `<why>` in the thread, so write it for its
  reader, and tags it; a shipped `fixes #<n>` of a promoted one answers "Live now." and tags it Fixed or Done.
- `python3 discord.py --dry-run --state <a copy of the state> feed collect` on the host prints every payload and posts nothing.

## 🧪 Beta, the manual-test world

World 9 runs Express's build, restarts with every `just ship`, and shares Express's accounts with characters of its own.
Its tests are GitHub issues moved by labels, which the developer's machine pushes to Beta (`just tests push`, run by
the ship) and whose results it applies from Beta's outbox (`just tests apply`); Beta holds no GitHub key.

| label | meaning | on Beta | set by |
|---|---|---|---|
| `manual-test` | a Check: new work that needs eyes | Check | `just tests new <draft>` |
| `failed` | a check or a fix failed on Beta | Check, greyed | Beta |
| `verify` | a fix (`fixes #n`) shipped | Verify a fix | the ship |
| `needs-repro` | nobody has made a report happen again | Help reproduce | `just bugs promote` |
| `reproduced` | its repro.json replays it | not shown | the replay, or Beta's Reproduced |
| `cant-repro` | three players could not | not shown | `just tests apply` |
| `setup-error` | its setup was refused on dev | not shown | `just tests check` |

A Check is listed once its **Covers:** commit is in Beta's build. Set up stages the setup on the player's Beta
character; Pass closes the issue, Pass with nits opens a linked `enhancement`, Fail comments every step. While a test
runs Beta records (disclosed at login); the recordings stay 30 days.

The owner's hands-on checks go through one account, Beta's `tester` (`beta_tester`; config.py refuses a tester on any
other world): `just beta-tester` makes it on first use and puts it back in its kit after (every skill at its top, melee
worn, the range and mage kits carried, the alternatives and supplies banked, at Edgeville's bank). On Beta it takes
every hit but never dies; its Amulet of nature teleports to the new content. Its password is `BETA_TESTER_PASSWORD` in
the host's `secrets.env`, made there once (`deploy/owner/beta_tester.py`).

---

## 🛡️ Moderation

Three ranks, kept in each account's row: player (0), moderator (1), administrator (2). The host's operator (whoever
can ssh to the host: `just mod`) stands above them. Only owners grant rights:

```sh
just mod rights <name> moderator       # or player, administrator; at once if the account is online
just mod role <name> owner             # an owner of the staff portal beside config.yaml's
just mod staff                         # the owners and every account with rights
just mod twofactor <name> "lost phone" # turns an account's two-factor off and removes its passkeys
just mod twofactor_staff               # whether staff must have two-factor on, and what that does
just mod ban <name> 7d "luring"        # mute, unmute, unban, kick, ipban, unipban alike, logged as operator
just mod reports                       # this world's Report Abuse reports; MOD_WORLD=normal for another
just mod log [name]                    # who did what to whom
```

or, signed in as an owner, the website's staff portal (`/admin`: roles, world settings, moderation, accounts, the audit
log, capacity). No in-game command grants rights, and the `dev` flag must stay off on any world strangers reach: a dev world runs
every command for everyone. Staff need a second step at the portal, a passkey or codes from an app: an owner or
administrator while other staff exist, and anyone above moderator.

### Two-factor, and getting back in

Any player turns two-factor on at the website's Account page. From then their password asks for a code from an
authenticator app too, once a computer: in the game, on the Account page, and at each AI's sign-in. What is signed in
already stays, and an account without it signs in as before. The ways back in, the first that applies:

1. A computer that gave a code needs the password alone.
2. A recovery code, one of the ten shown when it was turned on, in place of the app's.
3. A player with a confirmed email: *Forgot password?*, then "I lost my authenticator app" on the mailed page. Two-factor
   turns off three days later, the address is told at once, and any code given meanwhile keeps it on. Not for staff.
4. The host's operator, for any account, the owner's included: `just mod twofactor <name> "why"`. It takes ssh to the
   host and a running world; the password then signs in alone, and two-factor can be turned on again.
5. No world runs: on the host, in the accounts' database (the first world's of the group), take the row that says it is
   on (the name in lower case, `_` for a space):

```sh
sql() { docker exec -i academy-<world>-db-1 sh -c 'MYSQL_PWD=$MARIADB_ROOT_PASSWORD exec mariadb -uroot global'; }
echo "DELETE FROM academy_staff_totp WHERE account = '<name>';" | sql
```

The password forgotten too, and no email: make a new account on the website with a password you know, and give its
password to the old one (then change it on the Account page, and delete the new account):

```sh
echo "UPDATE members a JOIN members b ON b.username = '<new>' SET a.password = b.password WHERE a.username = '<name>';" | sql
```

The apps' keys are encrypted under the host's `SIGNUP_TOKEN` (`secrets.env`): a new token makes every app's codes wrong
(recovery codes still work), so keep it through a move or a restore.

Staff add passkeys at /admin's Security tab, with no authenticator app: one signs in to the website in place of the password and
a code, and with one the password alone opens no staff page. The game and an AI's sign-in cannot ask for a passkey: codes guard
those. It answers for the config's `domain` only, so changing that address means adding them again. Resetting two-factor removes them.

`just mod twofactor_staff on` requires it of every staff account. It is off unless turned on, refuses while a staff
account lacks it (and names them), and once on: nobody is made staff without it, staff cannot turn it off, and one
without it (the operator turned it off, or the config named a new owner) signs in on the Account page and the staff
portal only, to turn it on. Signed-in computers and AIs stay. `just mod twofactor_staff off` undoes it.

In the game, moderators have `::mute`, `::unmute`, `::ban`, `::unban`, `::kick`, `::reports`, `::alts` and `::modlog`;
administrators also `::ipban` and `::unipban`. Time is `30m`, `12h`, `7d` or `perm`; a moderator's mute or ban lasts at
most 7 days and never touches staff. Mutes and bans hold in every world sharing the accounts; Report Abuse reports stay
on the host (`<world>/data/academy/reports.jsonl`). Address bans refuse loopback and private addresses, so the game port
must see the client's own address. The chat filter is `server/data/academy/chat-filter.txt` (a world rereads its copy
within seconds; `just up` puts the tree's back).

---

## 🏗️ Capacity

An owner adds, stops, starts and removes worlds on the services' host from the staff portal's Worlds page (`/admin`);
a new machine stays `just aws up`.

- **The host agent** (`host/hostagent.py`): standard-library Python, a systemd user unit (`academy-hostagent`) that
  `just up` installs on config's host and restarts when it changes; `host-setup.sh` keeps the user's units running
  without a login. It answers only on `<data_dir>/hostagent/hostagent.sock` (0660 in a folder of 0710: the host user's
  and its group's), mounted into the website's container alone, which runs with that group. Every request carries
  `HOSTAGENT_TOKEN` (made in `secrets.env` like the others), compared in constant time.
- **What reaches it**: the website asks only after the account home says the signed-in account is an owner with
  a passkey or two-factor on and this sign-in past it, and has logged the change in the audit log (`Staff.kt`, `capacity`). The
  agent checks its token, the operation and every name against fixed patterns and the known roles, presets and added
  worlds, and runs commands as argument lists, never through a shell.
- **Add**: a role (express, normal, quest, beta, dev) and a preset at the next free id, named `<role><id>` (`express10`),
  into `<data_dir>/worlds.json`; laid out as `just up` lays a world out and started by `docker compose up --pull never`
  from the image the newest world runs, with its nightly backup and health check in the crontab. A dev world keeps to
  loopback. Players outside the host reach its game port after the next `just aws up`, which opens it.
- **Stop, start**: an added world's server; its database stays up. A stopped world is left out of the config (no ship,
  check, world list or wiki takes it up) until it starts.
- **Remove**: a stopped added world, once its backup has run whole since the stop (`host/backup.sh`, run then and waited
  for when it has not). Its containers, link, cron lines and entry go; its folder moves to `<data_dir>/removed/`.
  The config's own worlds change only by `just world add|remove` and a ship.
- **config.py merges `worlds.json`**: `stack.sh` copies it from the host beside the config (`config.aws.worlds.json`) at
  every run, so ships and recipes see the added worlds; on the host the agent's config.py reads `<data_dir>/config.json`,
  the config as JSON that `just up` puts there.

---

## 🏋️ Load test

`loadtest/loadtest.py` (standard library only: copy the one file to where each part runs) puts real game connections
and players' AIs on a world; its docstring and `--help` say how, and [`loadtest/RESULTS.md`](loadtest/RESULTS.md) what
it and the whole-tick bench measured.

`LOAD_PASSWORD` and `OPERATOR_TOKEN` come from the environment. `watch` prints `FAIL` when a stage must stop.

**The guards a crowd from one address meets.** Every one counts by the caller's address (an IPv6 one by its /64), so a
generator gives each client an address of its own: `loadtest/fw.sh up` puts 400 (any count) from RFC 2544's
198.18.0.0/15 on a dummy interface, and `loadtest.py mcp --source 198.18.0.1` gives AI *i* the *i*-th. On the worlds'
host itself that is all; from another machine on its LAN, `fw.sh route <generator>` on the host sends the answers
back, and `fw.sh open` lets the block past the host's firewall. `fw.sh down`, `unroute` and `close` undo each.

| Guard | Limit an address | Lifted by |
|---|---|---|
| New accounts a day (`daily_accounts_per_ip`) | 5 on a host with a `domain`, 1,000 on a home host; game-client logins only: the agent layer's (the operator's agents, a player's AI by its token) are not counted | an entry in `account_limit_exceptions.conf` |
| Characters in a world at once (`characters_per_address`) | 50, a client's and a player's AI's together; the operator's agents aside | the same entry |
| Game-port connections (`connections_per_address`) | 30 open in the world; 40 at the host's firewall (`CONN_PER_IP`) | the world's config; `fw.sh open` |
| Login checks | 8 waiting or running at once; 10 wrong passwords in 10 minutes | none |
| An AI's sign-in (OAuth) | 20 client registrations an hour; 20 failed grants in 10 minutes | none |
| `/mcp` | 10 wrong tokens a minute; an account 5 calls a second, scaling to 1 per active character (up to 50/s) after a burst of 20, a character 2 at once | none |

`account_limit_exceptions.conf` is the host's own, in the world's `data/configs/` (`just up` keeps it), reread when it
changes; an entry lifts a limit and never lowers one:

```toml
[exceptions]
"198.51.100.7" = 50   # this address: 50 new accounts a day and 50 characters at once
```

Afterwards delete the load accounts (`<world>/data/players/load*`), the exceptions, and `fw.sh`'s changes.

---

## 💾 Backup

Each night (cron, 04:30) every world's state goes into `<data_dir>/backups/<world>/<world>-<date>.tar.gz`: the saves,
the Grand Exchange database, bot data, counters, `academy/` (never the tokens or the login key), the live logs, and the
accounts database (`db.sql`). Not the chat log, the cache, generated files or the residents' state. An archive holds
password hashes: mode 600, and a copy elsewhere (`backup_copy_to`) is as private as that place. A failed run, upload or
copy is an alert. The last 14 are kept, none older than 14 days.

**Off the machine.** `backup_s3: s3://<bucket>/<prefix>`, then `just up`: each archive is also uploaded under the
machine's own role (no key on its disk), encrypted, kept 12 days with old versions a day more, so none outlives 14 days
(the privacy page's promise). Once, from this machine with administrator credentials, then the lines it prints into
config.yaml:

```sh
deploy/aws/aws-setup.sh --instance i-0123456789abcdef0 --bucket <a new name> --email <who is told> --probe play.<domain>:43600
```

It makes (each `<name>-...`, `--name` default `rs-academy`, and can be run again): the bucket (private, TLS only,
versioned, encrypted, Object Lock in governance mode keeping every version 13 days, the lifecycle above, `reports/` kept
90 days); the host's role (put backups only under a new name, `If-None-Match: *`, and reports, publish alerts, pull
images; no delete, no overwrite, and no read of a backup); IMDSv2 only, so containers do not get the role; the alerts'
topic with the email subscribed; alarms on a failed status check, a stopped instance, SES's bounce and complaint rates,
data out over `--egress-gb-hour` (20) and the month's spend past `--budget-usd` (300); EC2's recovery; with `--probe`
a game port check from outside; with `--reports-host` a put-only user for a host outside AWS; with `--operator <ARN>` an
MFA-only everyday role (`aws/aws-operator-policy.json`). Two worlds' backups cost under $0.10 a month; the probe $0.75.

It also keeps the account's own record and watch: a CloudTrail trail of every region with log file validation into a
bucket of its own (`<name>-trail-<account>`, kept 365 days), GuardDuty with its high findings sent to the topic, and
ECR's scan on push in each repository.

A bucket made before the lock gets it once `aws-setup.sh` runs again with the same arguments, after a ship has put the
put-if-new `backup.sh` on the host (the role's new policy refuses the old upload). The lock alone, on a versioned
bucket, is this one command; S3 cannot turn it off again, and archives uploaded before keep no lock:

```sh
aws s3api put-object-lock-configuration --bucket <bucket> \
  --object-lock-configuration '{"ObjectLockEnabled":"Enabled","Rule":{"DefaultRetention":{"Mode":"GOVERNANCE","Days":13}}}'
```

<details>
<summary>Restore steps</summary>

```sh
docker stop academy-<world>-server-1                     # a running world is refused
~/osrs-academy/current-<world>/deploy/host/restore.sh <world> ~/osrs-academy/backups/<world>/<archive>.tar.gz [--db]
docker start academy-<world>-server-1
```

`--db` restores the accounts too (passwords and rights as of the archive). From the bucket (a new machine: `just up`
first, then stop its server): the host's role cannot read backups, so the archive comes through this machine:

```sh
ssh <host> '~/osrs-academy/current-<world>/deploy/host/restore.sh <world> --list'   # this disk's, then the bucket's
aws s3 cp s3://<bucket>/<prefix>/daily/<world>/<archive>.tar.gz - | ssh <host> 'umask 077; cat > ~/restore.tar.gz'
ssh <host> '~/osrs-academy/current-<world>/deploy/host/restore.sh <world> ~/restore.tar.gz --db && rm ~/restore.tar.gz'
```

What was there before is kept as `<world>/data.before-restore-<stamp>/`. One save only: copy `players/<name>.json` out
of the archive while that player is logged out.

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
