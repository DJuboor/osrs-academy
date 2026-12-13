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
just research rl eval jad                 # the released model (below), downloaded once into research/rl/models/: 0.96 kills
```

Without just: `cd research/rl && uv sync && cargo build --release --manifest-path kernel/Cargo.toml`, then `uv run python
-m rs_rl.quickstart tasks|random|train|eval` (`eval --ckpt r39-v4p-s2-u01114.pt --task jad`).

| Needs | What |
|---|---|
| Any CPU | everything above; `eval --device cuda` is optional |
| Linux + NVIDIA GPU | the trainers the results came from (`rs_rl.fast`, `rs_rl.mix`): `uv sync` on Linux brings torch's CUDA build |
| Docker, Java 11, a host | the engine-backed environment (below) |

On a fresh Ubuntu 24.04 container `uv sync` took 28 s and the kernel's build 20 s; the three-minute PPO learns to pray
against Jad and outlast the 1,500-tick budget (a random policy dies at tick 100) but not to kill him, which the released
model does (0.984 of 128 on the CPU). One core steps about 750,000 agent-steps a second, and the kernel is deterministic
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
| `kernel/` | The fast simulator, one Rust crate with no dependencies: N fights stepped a call on a thread pool, loaded by `ctypes` (`rs_rl/kernel.py`) |
| `kernel/tests/golden/` | 100 files the game engine's own tests write (`server/src/test/kotlin/core/rl/Kernel*GoldenTest.kt`): fights tick by tick under forced rolls, the formulas, the maps. `cargo test --release` replays them; the server's gate regenerates and compares them |
| `contract.json` | The spaces and tasks, a copy of what a world answers to `env_contract` |
| `rs_rl/envs.py`, `quickstart.py` | The Gymnasium ids and the small loops above |
| `rs_rl/fast.py`, `mix.py`, `unified.py` | The trainers: PPO with the rollout on the device, self-play pools, lessons; `mix` is one network over every task |
| `rs_rl/env.py` | The engine-backed environment: the same contract over worlds that tick only when stepped |
| `rs_rl/league.py`, `versus.py`, `table.py`, `league/` | The eval layer: fixed eval sets and their champions, a tie/beat/loss verdict on intervals, one Bradley-Terry table that can hold people, bots, language-model agents and checkpoints on the duel |
| `rs_rl/read.py` | The released model's read: a reader a task at that read's sizes and seeds, and its score into `versus`' readings |
| `rs_rl/fight.py`, `seats.py` | Serving: a checkpoint playing a character in the live game |
| `league/bench/`, `rs_rl/botview.py`, `grade.py`, `botrun.py`, `knowledge.py`, `academy.py`, `leagueboard.py` | The Academy League's Bench (MIT): Harbor tasks in which a coding agent writes a bot in 30 minutes, the bot view the kernel and the live `ladder_step` share, the grader with the bot in its own process, the game's `lookup` and `wiki` offline, and the board (`web/league.json`; `league/bench/reference.json` adds our released checkpoint as an unranked reference row, played on the host's GPU). `just bench <model>` runs sessions, `just league <bot.py>` practises; `league/bench/guide.md` is the bot writer's guide. A task's hidden panel (`tests/panel/panel.json`) also holds each earlier season's best Bench bot (`academy season`); a session's reward plays that panel, and the board plays the reference checkpoint beside it. The panel grades only: `grade.panel_of(graded=False)` is the panel every RL path gets (the climb's `academy score`), so RL never trains on, clones or plays a model-written bot; a checkpoint meets one only on the board, whose games feed no RL run |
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
- **Known gaps** (the engine is right where they differ): the boss seat's long trip replays to step 1,123 of 1,500 and
  the Wilderness file to 1,094 of 1,100; the Fight Pit's first-out split differs by a few points; the Kalphite King's
  and the Six's team fights hold in distribution only (their content rolls outside a pair's Rolls, so no tick-for-tick
  replay), and against a world, over eight reads a side, the Bench baseline's seats still differ: under noise the King's
  take about 5% less damage, the Six's land more of their damage on Karil and Ahrim and less on Verac (their total
  alike), and the plain baseline kills the Six a little more often (0.16 against 0.11). The Six's dealt under noise
  swings with the few fights a read starts over, so eight reads cannot tell their means (12.7 against 12.2) inside a
  tenth. The King's max team without the marks wins 0.67 in the kernel (400 seeds) against the
  engine's 0.78 (40). In Stealing Creation a seat dying on a game's last tick drops its bones
  and draws a roll after the game's end in the engine, not in the kernel, so that world's next game parts (1 chained game
  in 60); builder dealt and crafter taken read 11% apart at noise 0.3 (`r21-sc-tier3-pass`), not read again since
  `r21-sc-lockstep-restart`'s fixes.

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

`r39-v4p-s2-u01114.pt`: one network (3.5M weights, 14 MB, loads with `torch.load(..., weights_only=True)`) that plays
eleven of the ids. It is the model the project's live game serves at the Duel Arena, at bosses and in Stealing Creation.

The weights are not in the repository: download
`https://osrs-academy.org/research/files/models/r39-v4p-s2-u01114.pt` (sha256
`6a744d3a035342c05573601239ca4091cb1b24395cb1cac06f3c856ad46d9ccc`; `index.json`, `SHA256SUMS` and this card are beside
it under `/research/files/`). The weights are licensed **CC BY 4.0** (`LICENSE-weights.txt` there has the attribution to
give); the code is MIT, the kernel AGPL-3.0 (the Licence in research/rl/README.md). What is hosted is these files and, as the public benchmark, the Duel Arena's wall of
champions in the live game; the simulator is not hosted, it runs on your machine.

```bash
uv run python -m rs_rl.quickstart eval --ckpt r39-v4p-s2-u01114.pt --task jad                    # any CPU
uv run python -m rs_rl.quickstart eval --ckpt r39-v4p-s2-u01114.pt --task duel_macro_mixed --device cuda
uv run python -m rs_rl.quickstart eval --ckpt r39-v4p-s2-u01114.pt --task wild --self-play
```

```python
from rs_rl.env import for_task, load_contract
from rs_rl.unified import entity_policy
policy = entity_policy("r39-v4p-s2-u01114.pt", for_task(load_contract(), "jad"), device="cpu")
actions = policy(obs, info["mask"])          # a batch's observation and masks in, its actions out
```

<details>
<summary>Model card</summary>

| | |
|---|---|
| Architecture | `rs_rl.ego.EgoNet` behind `rs_rl.unified.EntityPolicy`: the observation as entity tokens (self, actors, area, items, clicks on their way), width 512, one set of action heads over the union of the tasks' heads |
| Trained on | the kernel only, PPO: self-play against its own past versions, the kernel's scripted bots and frozen older checkpoints; reaction delays of 0-2 ticks drawn a fight |
| Lineage | `r39-kick-s2` (1B samples, kickstarted by distilling this project's own single-task specialists, the distillation weight annealed to zero) → `r39-v2-s2` (0.5B) → `r39-v4p-s2` (0.5B); in v4 a scripted go-and-take plan taught Castle Wars' runners until update 700 of 1,114 |
| Plays | `duel_macro_mixed`, `boss_seat`, `boss_seat_hour`, `jad`, `caves`, `wild`, `bounty`, `fog`, `pit`, `castlewars`, `stealingcreation` |
| Loads on | every id but `boss_graardor`; untrained at `zuk` (0 kills) |
| Dials | trained at the game's Express preset (attack speed 2: `--reset-args '{"attack_speed": 2}'`) with the trainers' drawn accounts; `eval` plays each task's defaults unless told |

Scores of this checkpoint (`experiments.jsonl` `r39-v4-result`, 95% intervals), a different measure from the quick
start's simpler `eval`. `rs_rl.read` reads every kernel row below at that read's sizes and seeds (Duel and Bosses are the
engine's, `rs_rl.pvp score` and `rs_rl.boss` on a lockstep world), and its `score` turns that read's logs into the same
94 readings. The scores are the release tree's: today's kernel, changed since, reads two rows lower, Fist of Guthix at
999-1,091 charges in three reads (999 [918, 1,085]) and Any gear at 0.35 [0.31, 0.40], and the release's own readers
read the same on it (`r39-v4-reread`, `r39-v4-reread-cuda`):

```bash
uv run python -m rs_rl.read wild models/r39-v4p-s2-u01114.pt --out read    # read/wild-<who>.log; --device cpu without a GPU
uv run python -m rs_rl.read score read                                      # read/readings.jsonl, rs_rl.versus' rows
```

| Task | Score | Measure |
|---|---|---|
| Duel | 0.894 [0.877, 0.910] | score against a frozen pool of earlier duel checkpoints, on the engine |
| Bosses | 8.72 [8.37, 9.04] kills a trip, 3 deaths in 96 | General Graardor on the engine, a fixed account |
| Fight Cave | 0.935 [0.919, 0.950] | Jad killed from wave 1, 1,000 runs |
| Jad | 0.956 [0.923, 0.975] | Jad killed of those reaching him from wave 55 on short supplies |
| Wilderness | 0.917 [0.870, 0.948] | kills over kills and deaths against a scripted plan |
| Bounty Hunter | 0.978 [0.939, 0.993] | the same |
| Fist of Guthix | 1,168 [1,057, 1,290] | charges a match |
| Fight Pit | 0.270 [0.215, 0.324] | rounds won of four seats (0.25 is even) |
| Stealing Creation | 0.930 [0.883, 0.969] | games won against a team acting at random |
| Corporeal Beast | 0.938 [0.900, 0.969] | kill in a trip, a party of five |
| Any gear | 0.503 [0.459, 0.544] | the league's held-out-gear column |

Known failures:

- **TzKal-Zuk: no kills.** Neither this model nor three rounds of Zuk specialists has killed him (`r39-v5z-s1-stop`,
  `zuk-spec3-result`, `zuk-spec4-result`: 0 of 256 in every read); a scripted plan killed 1 of 256 from a late start. The task is open.
- **Castle Wars: 0 wins, 0 captures** against a scripted plan; a sibling seed captures 0.2 flags a game.
- **Against the game's scripted Duel Arena bots at their own gear and click budget, live:** it wins 0.324 of 1,249
  matched duels (`r39-serve-result`), where the bar was 0.5.
- **Commander Zilyana:** 0.69 kills an hour; it steps every tick on drawn accounts, which cancels its own attacks.
- **Live Stealing Creation** scores about a quarter of the older specialist's: live opponents build barriers and use ranged, the kernel's did not.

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
  client. `../NOTICE.md` says what is whose; nothing here grants a licence to Jagex's assets. The released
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

```bash
cargo test --release --manifest-path kernel/Cargo.toml     # the engine's golden files replayed
uv run pytest tests/test_envs.py                           # the Gymnasium ids
uv run pytest tests/test_kernel.py                         # the kernel's envs, about two minutes
uv run pytest                                              # everything; tests/test_fast.py trains and takes about 15 minutes
```

`tests/test_fast.py`'s compiled-net tests want the Python headers where uv uses the system's Python (`python3.12-dev`);
run as root with uv's Python under `/root`, the written-bot tests fail (their process drops to `nobody`).
