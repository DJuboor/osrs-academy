# rl

RuneScape's 2009 combat as **reinforcement-learning environments**: a **fast Rust kernel** (duels, bosses, the Fight
Cave, the PvP minigames; 450,000 duel steps a second on one laptop core) held tick for tick to the **full game
engine** by replay files both sides run, behind one **Gymnasium** contract, with a **trained model** to fight and compare against.

---

## 🚀 Quick start

Linux (x86-64 or arm64) or macOS, nothing but a C toolchain, [uv](https://docs.astral.sh/uv/),
[Rust](https://rustup.rs) from rustup and [just](https://just.systems) 1.40 or newer (`uv tool install rust-just`).
Ubuntu 24.04's own `cargo` (1.75) and `just` (1.21) are too old. The game server, Java and a GPU are not needed.

```bash
# once, on a fresh box (Debian/Ubuntu: apt-get install -y curl ca-certificates build-essential; macOS: xcode-select --install)
curl -LsSf https://astral.sh/uv/install.sh | sh
curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh -s -- -y --profile minimal
. "$HOME/.cargo/env"; export PATH="$HOME/.local/bin:$PATH"

just research rl setup                    # uv sync (Python 3.12, numpy, gymnasium, torch) and the kernel: well under a minute
just research rl tasks                    # every id, its observation and action heads
just research rl train jad --minutes 3    # a small PPO on the CPU: its return climbs
just research rl eval jad                 # the released model (below), downloaded once into research/rl/models/
```

Without just: `cd research/rl && uv sync && cargo build --release --manifest-path kernel/Cargo.toml`, then `uv run python
-m rs_rl.quickstart tasks|random|train|eval` (`eval --ckpt r39-v22-s1-u00168.pt --task jad`).

| Needs | What |
|---|---|
| Any CPU | everything above; `eval --device cuda` is optional |
| Linux + NVIDIA GPU | the trainers the results came from (`rs_rl.fast`, `rs_rl.mix`): `uv sync` on Linux brings torch's CUDA build |
| Docker, Java 11, a host | the engine-backed environment (below) |

On a fresh Ubuntu 24.04 container `uv sync` took 28 s and the kernel's build 20 s; the three-minute PPO learns to pray
against Jad and outlast the 1,500-tick budget (a random policy dies at tick 100) but not to kill him, which the released
model does (128 of 128 on the CPU). One core steps about 750,000 agent-steps a second, and the kernel is deterministic
under a seed across Linux and macOS.

---

## 📡 The environment API

```python
import gymnasium as gym
import numpy as np
import rs_rl.envs                                    # registers rs/<task>-v0

envs = gym.make_vec("rs/jad-v0", num_envs=1024, threads=4)   # the kernel's own batch: one call steps every fight
obs, info = envs.reset(seed=1)
rng = np.random.default_rng(1)
for _ in range(1000):
    actions = rs_rl.envs.sample(info["mask"], rng)   # an open option a head, a row a player; your policy goes here
    obs, reward, terminated, truncated, info = envs.step(actions)

env = gym.make("rs/jad-v0")                          # one fight, the plain gymnasium.Env loop
```

| Part | What it is |
|---|---|
| Observation | a `Dict` of float32 `Box`es, one a named entry (`self`, `npcs`, `opponent`, `terrain`, ...): partial, as a player sees it |
| Action | a `MultiDiscrete`, one integer a head (`attack`, `prayer`, `food`, `move`, ...); one step is one 600 ms game tick |
| `info["mask"]` | by head, the options open this step: draw under it (a shut option is ignored) |
| `info["privileged"]` | the hidden state, for a critic only, never the actor |
| `info["success"]` | the episode's verdict at its end (the kill, the win) |
| Reset | `reset(seed=s)` replays the same fights; a batch restarts an ended fight at its next step (`NEXT_STEP` autoreset) |
| Players a fight | 1 for the PvM tasks; 2, 4 or a team for PvP: the batch's rows of one fight lie side by side, each its own player |

`research/rl/contract.json` is the whole contract: every entry's columns, every head's options and each task's rules and pay, in
words. `gymnasium.wrappers.FlattenObservation` gives the flat vector; `rs_rl/quickstart.py` is 200 lines of the
loops above, to copy from.

<details>
<summary>The tasks (<code>uv run python -m rs_rl.quickstart tasks</code>)</summary>

| Id (`rs/<task>-v0`) | Players | The fight |
|---|---|---|
| `jad` | 1 | TzTok-Jad alone: read his attack, switch the overhead prayer, kill his healers |
| `caves` | 1 | the whole Fight Cave, 63 waves through Jad (up to 20,000 ticks) |
| `zuk` | 1 | TzKal-Zuk, the Inferno's last wave (unsolved: see the model card) |
| `boss_graardor`, `boss_zilyana`, `boss_kreearra`, `boss_kril` | 1 | a God Wars general and bodyguards |
| `boss_kq`, `boss_dks`, `boss_corp` | 1 | the Kalphite Queen, the Dagannoth Kings, the Corporeal Beast |
| `boss_seat` | 1 | one of ten bosses drawn a fight, on a drawn account, with supplies, a familiar and a way out |
| `boss_seat_hour` | 1 | a game hour (6,000 ticks) of trips to a boss from a bank: kills an hour is the score |
| `duel_macro_mixed` | 2 | a 1v1 duel between drawn builds (pure, tribrid, NH, main; any gear with `reset_args`) |
| `wild`, `bounty`, `fog` | 2 | a Wilderness 1v1 with escape, Bounty Hunter, Fist of Guthix |
| `pit` | 4 | the TzHaar Fight Pit, a free-for-all |
| `castlewars`, `stealingcreation` | teams | Castle Wars and Stealing Creation with roles |
| `clanwars` | teams | Clan Wars: two clans of up to 20, a knock-out war on Plateau |

The single env (`gym.make`) exists for the one-player tasks and for the duel, whose other side is then one of the
kernel's scripted Duel Arena bots. Every env takes `reset_args` (drills, kits, dials: `rs_rl/kernel.py`'s docstrings).

</details>

---

## 🏗️ What is here

The game engine's own tests write the replay files the kernel must reproduce; both sides share `contract.json`, so a
kernel-trained checkpoint plays unchanged in the live game.

| Piece | What |
|---|---|
| `kernel/` | The fast simulator, one Rust crate with no dependencies: N fights stepped a call on a thread pool, loaded by `ctypes` (`rs_rl/kernel.py`); `python -m rs_rl.kernel_speed` measures its duel steps a second |
| `kernel/tests/golden/` | 100 files the game engine's own tests write (`server/src/test/kotlin/core/rl/Kernel*GoldenTest.kt`): fights tick by tick under forced rolls, the formulas, the maps. `cargo test --release` replays them; the server's gate regenerates and compares them |
| `contract.json` | The spaces and tasks, a copy of what a world answers to `env_contract` |
| `rs_rl/envs.py`, `quickstart.py` | The Gymnasium ids and the small loops above |
| `rs_rl/fast.py`, `mix.py`, `unified.py` | The trainers: PPO with the rollout on the device, self-play pools, lessons; `mix` is one network over every task |
| `rs_rl/env.py` | The engine-backed environment: the same contract over worlds that tick only when stepped |
| `rs_rl/league.py`, `versus.py`, `table.py`, `league/` | The eval layer: fixed eval sets and their champions, a tie/beat/loss verdict on intervals, one Bradley-Terry table that can hold people, bots, language-model agents and checkpoints on the duel |
| `rs_rl/read.py` | The released model's read: a reader a task at that read's sizes and seeds, and its score into `versus`' readings |
| `rs_rl/fight.py`, `seats.py` | Serving: a checkpoint playing a character in the live game |
| `league/bench/`, `rs_rl/botview.py`, `grade.py`, `botrun.py`, `knowledge.py`, `academy.py`, `benchpractice.py`, `leagueboard.py` | The OSRS Academy Bench (MIT): Harbor tasks in which a coding agent writes a bot in 30 minutes, the bot view the kernel and the live `ladder_step` share, the grader with the bot in its own process, the game's `lookup` and `wiki` offline, and the board (`web/league.json`; `league/bench/reference.json` adds our released checkpoint as an unranked reference row, played on the host's CPU). `just bench <model>` runs sessions, `just bench board`, `record` and `export` (`league/bench/rows.py`) grade the kept bots again, record their replays and write the site's files, `just league <bot.py>` practises; `league/bench/guide.md` is the bot writer's guide. A task's hidden panel (`tests/panel/panel.json`) also holds each earlier season's best Bench bot (`academy season`); a session's reward plays that panel, and the board plays the reference checkpoint beside it. A session's `academy yardstick` plays the board's panel (the reference checkpoints on the CPU) on the public seeds in a practice service beside the session (`benchpractice.py`: its own container with no network, reached by a Unix socket mounted into the session alone, a few runs at once over every session), and hands back numbers alone. The panel grades only: `grade.panel_of(graded=False)` is the panel every RL path gets (the climb's `academy score`), so RL never trains on, clones or plays a model-written bot; a checkpoint meets one only on the board, whose games feed no RL run |
| `rs_rl/market.py`, `market_items.json`, `trading.py`, `marketparity.py`, `tradetrace.py`, `league/bench/{flip,merch,source,craft}` | The Bench's economy branch: the worlds' Grand Exchange ported to Python (open offers, the tax, buy limits, the guide's band and day step, collection, the GE bots as market makers in front of their backstop; `market_items.json` is the server's own table, written by its `MarketTableTest`), its market makers held to MarketMaker.kt hour by hour (`tests/marketmaker_golden.json`) and the exchange to a session recorded on the dev world (`marketparity record`, `check`); four trading tasks scored per seed, with the board's own `economy` headline; `tradetrace` replays each session's bot on a public practice seed, its net worth each game hour and its trades (`web/trades/<job>.json`, the site's `/bench/economy`): a scored session keeps only each private seed's end |
| `experiments.jsonl` | Every result and pre-registration, one JSON row each. The released model's read is `rs_rl.read`; the other `rl-meas/...` scripts and files its rows cite were scratch on the training host and are not in the repository |
| `pool.sh`, `sched.py` | On a training host: the engine-backed worlds, trainers and arenas in containers; the GPU's run queue (`rl-runs/queue.txt`). `just research rl push` copies `research/rl/` there |

<details>
<summary>How the kernel is held to the engine</summary>

- **Replays.** The engine plays a scripted fight with its random rolls recorded and writes every tick's state; the kernel
  replays the same actions and rolls and must match column by column. `cargo test --release`: about a minute, 115 tests, 64 of them `golden.rs`'s replays.
- **Distributions.** Outcome shares of fixed policies in the kernel against a live world (`tests/test_kernel.py` with
  `RS_KERNEL_WORLD` set).
- **Transfer.** A kernel-trained policy scored on the engine: the released model's sixteen Duel Arena tiers land in the
  same Elo bands on the engine as in the kernel (`experiments.jsonl` `r39-wall-tiers`).
- **Known gaps** (the engine is right where they differ): one rule of players' worlds that a stepped world leaves as
  the kernel has it (`Lockstep.on`): a player walks to a monster that is fighting it but cannot get nearer (three ticks
  on one tile), where the kernel waits; the boss seat's long trip replays to step 1,123 of 1,500 and the Wilderness file to 1,094 of 1,100; the Fight
  Pit's first-out split differs by a few points; the Kalphite King's and the Six's team fights hold in distribution
  only (their content rolls outside a pair's Rolls, so no tick-for-tick replay), and against a world, over eight reads
  a side, the Bench baseline's seats still differ: under noise the King's take about 5% less damage, the Six's land
  more of their damage on Karil and Ahrim and less on Verac (their total alike), and the plain baseline kills the Six
  a little more often (0.16 against 0.11). The Six's dealt under noise swings with the few fights a read starts over,
  so eight reads cannot tell their means (12.7 against 12.2) inside a tenth. The King's max team without the marks
  wins 0.44 in the kernel (300 seeds) against the engine's 0.30 (40). In Stealing Creation a seat dying on a game's
  last tick drops its bones and draws a roll after the game's end in the engine, not in the kernel, so that world's
  next game parts (1 chained game in 60); builder dealt and crafter taken read 11% apart at noise 0.3
  (`r21-sc-tier3-pass`), not read again since `r21-sc-lockstep-restart`'s fixes.

</details>

<details>
<summary>The engine-backed environment</summary>

The kernel covers combat. Everything else in the game (skilling, quests, the click-level space, other players) is the engine's: `rs_rl.env.RsEnv` / `RsSharedVectorEnv` step a world over HTTP with the same contract, at
about 4,000 seat-steps a second for a duel world of 256 seats (`experiments.jsonl` `r8-throughput-1`) where one core
of the kernel steps 450,000-800,000. It needs Docker and a built
server jar; `pool.sh jar <tree>` then `pool.sh up <n> lockstep` start worlds that tick only when stepped
(`server/src/main/platform/rl/README.md`), and `RS_KERNEL_WORLD=http://rlw<i>:<port>` points the parity tests at one.

</details>

---

## 🧠 The released model

`r39-v22-s1-u00168.pt`: one network (4.0M weights, 16 MB, loads with `torch.load(..., weights_only=True)`) that plays
every task of the OSRS Academy Bench. It is the model the project's live game serves at the Duel Arena, at bosses and in its minigames.

The weights are not in the repository: download
`https://osrs-academy.org/research/files/models/r39-v22-s1-u00168.pt` (sha256
`11f2929f64dd239977becf540a941d31ac27c1ad62481b139402c08f3d4da2fc`; `index.json`, `SHA256SUMS` and this card are beside
it under `/research/files/`). The weights are licensed **CC BY 4.0** (`LICENSE-weights.txt` there has the attribution to
give); the code is MIT, the kernel AGPL-3.0 (the Licence in research/rl/README.md). What is hosted is these files and, as the public benchmark, the Duel Arena's wall of
champions in the live game; the simulator is not hosted, it runs on your machine.

```bash
uv run python -m rs_rl.quickstart eval --ckpt r39-v22-s1-u00168.pt --task jad                    # any CPU
uv run python -m rs_rl.quickstart eval --ckpt r39-v22-s1-u00168.pt --task duel_macro_mixed --device cuda
uv run python -m rs_rl.quickstart eval --ckpt r39-v22-s1-u00168.pt --task wild --self-play
```

```python
from rs_rl.env import for_task, load_contract
from rs_rl.unified import entity_policy
policy = entity_policy("r39-v22-s1-u00168.pt", for_task(load_contract(), "jad"), device="cpu")
actions = policy(obs, info["mask"])          # a batch's observation and masks in, its actions out
```

<details>
<summary>Model card</summary>

| | |
|---|---|
| Architecture | `rs_rl.ego.EgoNet` behind `rs_rl.unified.EntityPolicy`: the observation as entity tokens (self, up to 50 actors, area, items, clicks on their way), width 512, one set of action heads over the union of the tasks' heads |
| Trained on | the kernel only, PPO: self-play against its own past versions, the kernel's scripted bots, the Bench panel's hand-written baseline bots and frozen older checkpoints, at 800 ms reaction delays (±35%); kicked (pulled toward a teacher's actions at a floor of 0.3) where a teacher beat it: the Bench panel's baseline bots labelling the policy's own states each tick (Castle Wars, Stealing Creation, the Inferno, Commander Zilyana, the Kalphite King, Rise of the Six), a behaviour clone of the scripted bots (Corp) and earlier RL checkpoints (the duels, the Wilderness, the Fight Pit, the Fight Cave and the bosses from v1.1.0; Fist of Guthix, Bounty Hunter); the whole Inferno from a wave drawn each episode; then distilled on its own states toward each task's teacher (its best scored checkpoint, or the Bench's scripted teacher, `league/bench/<task>/teacher.py`: the Inferno, Commander Zilyana, the Corporeal Beast, the Kalphite King, Rise of the Six), trained again with PPO under those teachers and the loop's hand-written bots (`rs_rl/cwbots.py` at Castle Wars, `scbots.py` at Stealing Creation, `duelbots.py` in four duel kits; `clbots.py` as an opponent at Clan Wars), distilled again, and distilled once more toward specialists: checkpoints trained with PPO on one or two tasks alone (the duels under the Bench's and the live game's rules, with no forced attack; Fist of Guthix beside the panel's baseline; the Kalphite King under his scripted teacher) and a PPO run's best task (Stealing Creation), each taken where it beat the model on seeds drawn for that check |
| Lineage | `r39-v4p-s2` u1114 (itself `r39-kick-s2` → `r39-v2-s2` → `r39-v4p-s2`, 2B samples) → `r39-v6-s1` (250 updates) → `r39-v7-s1` (500) → `r39-v8-s1` (550: Castle Wars, Stealing Creation and Clan Wars show every player the seat can see) → `r39-v8k-s1` (150) → `r39-v10-s1` (16: the whole Inferno as a task, the panel's baseline in the team games) → `r39-v11-s1` (322: the panel's baseline teaching the boss tasks) → `r39-v12-s1` (300: v1.1.0 kicking the duels, the Wilderness, the Fight Pit, the Fight Cave and the bosses; the team games taught on half their games) → `r39-v14-s1` (100: the same, again from `r39-v12-s1` u300) → `r39-v15-s1` (324: the same, from `r39-v14-s1` u100) → `r39-v16d-s1` (322: distilled toward each task's teacher, no policy gradient) → `r39-v17-s1` (250: PPO, with Clan Wars and the table's other duel kits as tasks) → `r39-v18-s1` (150: Castle Wars and Commander Zilyana on the Bench's own games) → `r39-v19-s1` (50: Stealing Creation's blow open on any enemy in view) → `r39-v20-s1` (50: distilled toward each task's best play: the teachers above, `r39-v18-s1` u50 at Clan Wars, and `r39-v16d-s1` u50 at the duels, the Wilderness, Bounty Hunter, Fist of Guthix, the Fight Pit and the Fight Cave) → `r39-v22-s1` (168: distilled toward `r39-v22e-s1` u406 at the duels, `r39-v21-s1` u339 at Stealing Creation, `r39-v22c-s1` u200 at Fist of Guthix and `r39-v22d-s1` u389 at the Kalphite King, its own play elsewhere) |
| Plays | `duel_macro_mixed`, `boss_seat`, `boss_seat_hour`, `jad`, `caves`, `wild`, `bounty`, `fog`, `pit`, `castlewars`, `stealingcreation`, `boss_kalphiteking`, `boss_six`, `zuk` |
| Dials | trained at the game's Express preset (attack speed 2: `--reset-args '{"attack_speed": 2}'`) with the trainers' drawn accounts; `eval` plays each task's defaults unless told |

Scores of this checkpoint on the OSRS Academy Bench (`experiments.jsonl` `r39-v22-u00168-result`, 95% intervals): each task's
rating against its panel of hand-written scripted bots on the Bench's public practice seeds, the panel's ratings held, its
boss trips bringing the pack yak at General Graardor and Commander Zilyana and the unicorn stallion at the Corporeal Beast, as a handed-in
bot chooses its own (with the panel baseline's steel titan at the two, 1,513 and 1,050: a headline of 1246.9). The headline is the mean of the 16 ratings. Scoring the same checkpoint again moves the headline by about 5 points,
so a smaller gap is no real difference. The quick start's `eval` is a different, simpler measure.

| Task | Rating | Against the panel's baseline bot (won-lost-drawn) |
|---|---|---|
| Headline | 1267.9 [1177.5, 1340.9] | |
| Duel, kits | 1,413 [1,353, 1,486] | 116-7-5 |
| Duel, own kit | 1,345 [1,302, 1,438] | 109-13-6 |
| Fight Cave (Jad) | 1,068 [1,019, 1,120] | 54-74: kills Jad more often (mean score 2.72 to 1.99), the baseline faster |
| General Graardor | 1,586 [1,426, 1,628] | 63-1: a score of 11.2 to 4.7 a trip (its kills plus the share of the standing boss taken) |
| Commander Zilyana | 1,312 [1,233, 1,415] | 56-8: a score of 3.1 to 1.8 a trip |
| Corporeal Beast | 1,673 [1,428, 1,673] | 16-0: 12.8 to 9.2 a seed |
| Kalphite King | 1,150 [1,034, 1,260] | 23-9: 27.2 to 25.7 a seed |
| Rise of the Six | 1,056 [974, 1,166] | 21-11: 12.7 to 10.5 a seed |
| TzKal-Zuk (the Inferno) | 1,591 [1,476, 1,619] | 125-1-2: the waves cleared, a mean score of 0.62 to 0.42 |
| Wilderness | 1,094 [1,068, 1,125] | 96-7-25 |
| Bounty Hunter | 1,105 [1,070, 1,145] | 103-25 |
| Fight Pit | 1,067 [1,058, 1,080] | 682-278 |
| Fist of Guthix | 1,248 [1,175, 1,325] | 89-7 |
| Castle Wars | 1,024 [916, 1,163] | 6-10 |
| Stealing Creation | 1,486 [1,336, 1,613] | 15-1 |
| Clan Wars | 1,067 [972, 1,199] | 9-7 |

Known failures:

- **Castle Wars:** its team of twenty loses more games to the baseline's team than it wins (6-10).
- **The Fight Cave:** it kills Jad on nearly every run but slower than the baseline (54-74).
- **Its teachers are near the panel:** the bots that taught it Stealing Creation, four of the duel kits and the boss tasks are built on
  the panel's own baseline bots, so part of its rating there is play learnt from a bot it is rated against.
- **Live play is unmeasured for this checkpoint:** the Bench plays the kernel. A choice there lands on its own tick, in the live game
  on the next: played so in the kernel, it rates 1,321 at the kit duels, 1,334 at the own-kit duels, 1,019 in the Wilderness, 988 at
  Bounty Hunter and 957 in the Fight Pit.

</details>

---

## 🔬 For researchers

- **What it is.** A multi-task combat benchmark cut from a full MMO: the same rules the open-source 2009 game server
  runs, with partial observation, factored actions under masks, tick-exact timing (prayer switches land on one
  600 ms tick), resource management over thousands of steps, 1v1 and team self-play, and human-speed limits (reaction delay, clicks a tick) as dials.
- **What is different here.** (1) The simulator is not a model of the game written beside it: the engine's own tests
  emit the replay files the simulator must reproduce, so a divergence fails a test on one side or the other. (2) The
  fast simulator and the whole game share one contract, so a policy trained in the kernel plays unchanged in a live
  world with people in it. (3) One eval table (`rs_rl.table`) is built to put people, scripted bots, language-model agents and RL
  checkpoints on one scale for the duel. (4) Every run, pre-registration and negative result is a row of `experiments.jsonl`.
  No claim is made that any of this is the first of its kind.
- **Licence.** The Python (`rs_rl`, `tests`, `league`) is MIT (`../../LICENSE-MIT`). The kernel is AGPL-3.0
  (`../../LICENSE`): it ports the server's combat and monster code to the bit, so run a modified kernel as a service and
  you owe its users the source. RuneScape is Jagex Ltd's: the kernel carries numbers taken from the game's data (item and
  monster statistics, formulas, the collision maps of the rooms in `kernel/tests/golden/*_data.txt`) and no art, text or
  client. `../../NOTICE.md` says what is whose; nothing here grants a licence to Jagex's assets. The released
  model's weights are CC BY 4.0 (above). You may redistribute the
  code and your own trained weights under those terms; do not redistribute the game cache or client from the
  rest of this repository as if they were yours to license, and do not use Jagex's names or art to brand your work.
- **Citing.** Until there is a paper, cite the repository:

```bibtex
@misc{runescape_academy_rl,
  author = {Juboor, David},
  title  = {osrs-academy: RuneScape's 2009 combat as reinforcement-learning environments},
  year   = {2026},
  note   = {Software; cite the commit you used}
}
```

---

## 🧪 Testing

`RUN_PRACTICE_ROSTERS=1 uv run pytest tests/test_practice_rosters.py`, with a release kernel, plays every public kit and team budget from both sides.

Run these checks from the repository root. Start with the smallest check that exercises the change.

| Command | Evidence |
| --- | --- |
| `just bench quick` | Local checks on all task manifests, baseline copies, instructions, kit rules, market fixtures and verifier result handling. No SSH, game worlds or model calls. |
| `TRY=1 just bench oracle craft merch` | Hand the baselines to Harbor and check the actual verifier results on the host. Omit the task names to check all tasks. Jobs stay in `jobs-try` and leave the board alone. The oracle skips public practice and runs the full private verifier. Set `BENCH_CONCURRENCY` to change the default of four simultaneous oracle jobs. |
| `just research rl parity-room` | Run Castle Wars with 40 seats in an isolated lockstep server. Two practice seeds and a repeatability check. This profile omits the live feed and replay capture. |
| `PARITY_SEEDS=2 just research rl parity clan-wars` | A small simulator and engine comparison for one task on the committed tree. Use this to catch integration failures. |
| `PARITY_SEEDS=24 just research rl parity` | All combat cases, including familiar variants. The server jar is reused only when the build inputs and image match and its checksum verifies. The fights run each time. |

The parity comparison measures differences in means on independent rolls, with a tolerance based on sampling error.
A pass does not establish equivalence for every policy or tick. Golden tests compare specific recorded engine paths.
For the four economy tasks, the market tests cover the Kotlin fixtures and a recorded trading session.
A baseline interval excluding 1000 calls for investigation. With 20 separate 95% intervals an exclusion can occur
by chance. Keep the seeds fixed when investigating.

Run the following commands from `research/rl`.

```bash
cargo test --release --manifest-path kernel/Cargo.toml     # the engine's golden files replayed
uv run pytest tests/test_envs.py                           # the Gymnasium ids
uv run pytest tests/test_kernel.py                         # the kernel's envs, about two minutes
uv run pytest                                              # everything; tests/test_fast.py trains and takes about 15 minutes
```

`tests/test_fast.py`'s compiled-net tests want the Python headers where uv uses the system's Python (`python3.12-dev`);
run as root with uv's Python under `/root`, the written-bot tests fail (their process drops to `nobody`).
