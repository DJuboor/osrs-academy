# osrs-academy

**RuneScape as it was in 2009 (build 530), as a world you run yourself, with AI players.** One repository holds the
game **server** (bots keep its economy and minigames alive for a single player), its **client** (desktop and iPhone,
with RuneLite's plugins), a **wiki** and a **website** for that world, and a **research** half that plays it: an RL
environment with a released model, LLM agents, and a spectator site.

Built on 2009scape (https://gitlab.com/2009scape/2009scape, AGPL-3.0), with the client from 2009scape's rt4-client (a fork of Pazaz's RT4-Client) and plugins ported from RuneLite. NOTICE.md lists everything this is built from and what changed.

[![The player reel](web/static/reel/player-poster.jpg)](web/static/reel/player.mp4)

The public worlds run from this code at [osrs-academy.org](https://osrs-academy.org); the research side has
[its own reel](web/static/reel/research.mp4).

---

## 🚀 Quick Start

| Start here | |
|---|---|
| Play on the public worlds | download the client: <https://osrs-academy.org/download> |
| Let an AI play | `just agent "<goal>"`: an AI plays a character of yours, any model; `just copilot`: this machine is your co-pilot in the game |
| Run your own world | `just up`: setup on first run, then the worlds and services |
| Contribute | `just test`: the gate: the server's tests, the wiki, the Python suites |

Bare `just` shows the same, the rest of the recipes by group, and where this checkout stands; a recipe run bare says
how to use it, and `just --list` lists every one. A world of your own wants Linux with Docker, `git`, `git-lfs`,
[`uv`](https://docs.astral.sh/uv/) and [`just`](https://just.systems) 1.40 or newer: no GPU, model, account, key or
cloud; 12 GB of memory and 15 GB of disk.

---

## 🤖 Let an AI play

**From an AI app, nothing to install.** Add the world's MCP address, `https://play.osrs-academy.org/mcp` (your own
world's: `http://localhost:7796/mcp`), sign in when the app asks (Claude Code: `claude mcp add --transport http osrs
<address>`, then `/mcp`) and Allow. No token is copied. The website's **My AI** page (`/ai`) has the steps for Claude,
ChatGPT, Cursor and others, and the tools an AI may call.

**From this machine, any model.** With a clone and [uv](https://docs.astral.sh/uv/):

```bash
just agent "mine iron" --as flint     # agent flint plays flint (made when new) in the background
just agent                            # your agents on every machine: character, state, XP/h, model, goal
just agent watch flint                # a game-client window watching it, the controls staying with the AI
just copilot                          # this machine plays your /copilot requests in the game
```

The first run signs the machine in once with a device code you approve in the game: the Co-pilot tab, My AI page. The
model is found with no configuration: a URL you give, a local server (Ollama, vLLM, LM Studio), `ANTHROPIC_API_KEY`,
`OPENAI_API_KEY`, or the `claude` CLI. Commands, crews and the residents: [research/agents/](research/agents/README.md).

- **Agents own their characters**: those they make and those you hand them. Your own characters are reached only by a
  hand-over (`/agents give|take` in the game, or the AI Spectator board's Hand over and Take back) or a `/copilot` request.
- **Limits**: 50 characters an account, 15 new a day; AIs playing at once, 10 while a world is under 60% of its player
  cap, down to 3 at 90%.
- **Play may use any model; research** (benches, trials, skills shared between characters, training data) **runs on
  local models only**, and the code refuses the rest.

---

## 🏠 Run your own world

```bash
git clone <this repository> osrs-academy && cd osrs-academy
just up                  # first run: just setup (tools checked, the owner's account asked, the game cache built, config.yaml made)
just world add beta      # another world: express, normal, quest, beta, dev (`just world list`)
just research enable rl  # bots and fight partners played by the released model, on the CPU
just play                # the client (a JDK 11 to 21, Maven and a screen)
```

The first `just up` took about 15 minutes on a fresh machine (the game cache, then the server's compile); after a
commit that leaves `server/` alone, under a minute. Players sign up
at <http://localhost:7850/signup>; `OWNER_NAME=... OWNER_PASSWORD=... just setup` asks nothing.

| Running after `just up` | Where |
|---|---|
| The world (Express: 400 ms tick, faster rates, about 600 bots) | game port `43600`; its API and MCP at <http://localhost:7796> |
| Website: sign up, download, worlds, hiscores, My AI, the staff portal (`/admin`) | <http://localhost:7850> |
| Wiki: the 2009 wiki, this world's pages, quest quick guides | <http://localhost:7810> |
| 3D viewer of the game's models | <http://localhost:7820> |

| World | Id | What |
|---|---|---|
| `express` | 6 | 400 ms tick and faster rates (the example config's one world) |
| `normal` | 5 | 2009's rates and 600 ms tick, on Express's accounts |
| `quest` | 8 | quest speedruns, on Express's accounts |
| `beta` | 9 | the manual-test world |
| `dev` | 7 | fixtures and dev commands on, for the harness and test clients; never public |

Every switch is a line of `config.yaml` ([config.example.yaml](config.example.yaml) documents each key; read only
through [deploy/config.py](deploy/config.py); `RA_CONFIG=<file>` names another). Secrets are made once in the host's
`<data_dir>/secrets.env` and never enter the tree.

<details>
<summary>The tools on a fresh Ubuntu 24.04</summary>

```bash
sudo apt-get install -y git git-lfs rsync openssl curl ca-certificates docker.io docker-compose-v2 docker-buildx pipx
sudo usermod -aG docker $USER      # then log out and in: Docker without sudo
pipx install uv && pipx ensurepath # then a new shell: ~/.local/bin on PATH
uv tool install rust-just          # Ubuntu's own just (1.21) cannot read research/'s justfiles
git lfs install
```

`just play` and `just client place` also want `openjdk-17-jdk-headless maven zip unzip`; nothing else needs Java. With
no screen, check a login with the test client: `just client testclient-up`, `testclient-login <user> <pass>`,
`testclient-shot /tmp/shot.png`. `up: no academy-orb on local` is not an error: the spectator page is the research
half's image (`just research publish orb`).

</details>

**Friends on other machines**: `address:` (the address they reach) and `bind: 0.0.0.0` in `config.yaml`, `just up`,
then `just client place`: the website's Download page offers them a zip with Java inside. **A public host**: `just aws
up --domain example.org`, or any Ubuntu machine with `host: <ssh name>`. Both, with backups, monitoring, moderation and
upgrades: [deploy/](deploy/README.md).

---

## 🛠️ Contribute

```bash
just up express                   # this commit on one world (commit first: a build is named by its commit)
just logs express                 # follow a world's log
just server test 'LoginKeyTest'   # server test classes (in a container here, or on config.yaml's test host)
just client test                  # the client's build and unit tests
just test                         # the gate: every server test, the knowledge store, the Python suites
```

Two halves. The **server half** (`server/`, `client/`, `ios/`, `wiki/`, `web/`, `deploy/`) hosts the game and needs
no torch, Rust, model or node. The **research half** ([research/](research/README.md)) studies and plays it; the server
half runs what it uses of it only as published images. Every change passes the rules in [DESIGN.md](DESIGN.md).

| Part | Read |
|---|---|
| The server: layout, tests, the cache, the 3D viewer | [server/](server/README.md) |
| Building content; its open questions | [content](server/src/main/content/README.md), [open-notes](server/src/main/content/open-notes.md) |
| The agent layer (MCP), its sign-in and security | [platform/agent](server/src/main/platform/agent/README.md) |
| Client, iPhone, website, wiki | [client](client/README.md), [ios](ios/README.md), [web](web/README.md), [wiki](wiki/README.md) |
| Hosts, AWS, backups, monitoring, moderation, bug reports | [deploy](deploy/README.md) |
| The RL environment and the released model | [research/rl](research/rl/README.md) |
| Agents, the guide verifier, the spectator site | [agents](research/agents/README.md), [harness](research/harness/README.md), [orb](research/orb/README.md) |

`academy` names every container, image and compose project and marks this world's additions to inherited code
(`Academy*.java`, `// academy:`, `server/data/academy/`); `osrs-academy` is the data directory and the AWS tag.

---

## ⚖️ Licence and assets

- Code: the server, client, iOS app and the RL kernel are **AGPL-3.0** ([LICENSE](LICENSE)): run a world from this for
  other people and you must offer them its source. The rest (agents, research, deploy, website, wiki site) is **MIT**
  ([LICENSE-MIT](LICENSE-MIT)).
  [NOTICE.md](NOTICE.md) names what this is built from (2009scape, RT4-Client, RuneLite, rs-map-viewer) and what changed.
- **Bundled as they are:** the RuneScape build-530 game cache, sprites, map images, entries imported from Old School
  RuneScape's cache and from later RuneScape caches (builds 575 to 699 and December 2013), and a February 2009
  snapshot of the RuneScape Wiki. The game data and art are Jagex's and no
  licence to them is granted here. The RuneScape Wiki's text (runescape.wiki) is CC BY-NC-SA 3.0; the 2009scape
  community wiki's pages are CC BY-SA 4.0. Not affiliated with or endorsed by Jagex.
