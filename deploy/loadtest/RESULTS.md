# Load test results

What one world carries, as measured. Two sources: the load test against the public host (`deploy/loadtest/loadtest.py`, real
connections; `deploy/README.md`, Load test) and the whole-tick bench (`WorldScaleBenchTest`, synthetic characters
through the real tick, on the 20-core test host). The goal is 10,000 characters online in one world inside Express's 400 ms tick, the
worst tick with it.

---

## 🌐 The public host

r6a.xlarge (4 cores, x86), Express (400 ms tick), heap `-Xmx5g`, G1 as it comes.

| Load | Measured |
|---|---|
| 1,000 people + 130 bots | tick mean 64 ms; tick thread 54 ms (pulses 17, render 14, sequence_start 13, path_prefetch 11); worst tick 374 ms, the collector's pauses (70-400 ms under load) |
| + 100 AI-driven characters | +9 ms a tick |
| + 300 policy fights | +35 ms a tick |
| Logins | a password login is a BCrypt check: about 3.5 logins a second on 4 cores, and a 5 a second ramp saturates them; a remembered device's token login skips it |
| Bytes out | 265 B/s a client |

0.054 ms of the tick thread a person: 10,000 on one thread would be 540 ms.

---

## 🧪 The whole-tick bench

`MVN_ARGS="-Dbench=1 -Dbench.heap=10g" deploy/ship/host-test.sh 'WorldScaleBenchTest#wholeTick'` on the test host: 10 of its 20
ARM cores (the tests' cpuset), G1, 10 GB heap, ticks back to back. N characters in X11's mix: 60% people (of every 18:
6 skilling, 3 at the hubs with the Grand Exchange busiest, 5 bossing each in an instanced room that turns over every
two minutes, 3 in minigame lobbies, 1 idle), 15% RL party members, 15% bots, 10% players' AIs calling every 2-5 s.

| N | | Tick mean | p95 | Worst | Tick thread CPU | Worst pause | Heap after a collection |
|---|---|---|---|---|---|---|---|
| 2,000 | before | 117.0 ms | 136.3 | 191.6 | 115.3 | 37 ms | 1.9 GB |
| | after | 72.2 | 89.9 | 116.5 | 66.2 | 33 | 1.4 |
| 5,000 | before | 331.1 | 376.4 | 415.2 | 325.0 | 36 | 2.9 |
| | after | 237.1 | 333.8 | 418.0 | 160.7 | 137 | 2.4 |
| 10,000 | before | 1,014.3 | 1,436.5 | 1,714.2 | 879.1 | 252 | 5.4 |
| | after | 350.9 | 418.7 | 492.0 | 303.6 | 119 | 4.6 |

And with the second round of cuts (a boss's search by chunks with players, the projectile check's kept answer, a
bot's death, chunk lists made on use), one slot of the test host's:

| N | Java, collector | Tick mean | p95 | Worst | Tick thread CPU | Worst pause | Heap after a collection |
|---|---|---|---|---|---|---|---|
| 2,000 | the test image's (OpenJDK 11.0.16), G1 | 54.0 ms | 65.7 | 76.5 | 50.3 | 21 ms | 1.3 GB |
| 5,000 | the same | 123.4 | 151.7 | 179.2 | 111.7 | 53 | 2.2 |
| 10,000 | the same, with two other test runs on its cores | 364.8 | 486.9 | 550.5 | 292.7 | 117 | 4.2 |
| 10,000 | the runtime image's (Temurin 11.0.33), G1 | 288.2 | 367.7 | 532.6 | 236.1 | 110 | 4.2 |
| 10,000 | the runtime image's, Shenandoah | 273.4 | 347.1 | 423.6 | 233.0 | 8 | not read |

"After" is this branch at `cb9d3668c`, the build seen with two real clients on the dev world. It also builds the
autosave's texts each tick, which the "before" people never had (their saves were not marked parsed): 15 ms a tick at
10,000, of the 261 MB a tick allocated there (419 MB before the texts went through one writer). It ran beside another
checkout's tests on the same 10 cores: the same code less its last two commits, on a quieter host, read 327.7 mean,
386.2 p95, 419.2 worst and a 66 ms worst pause at 10,000. Run to run the mean moves by about 7% and the worst tick by
the collector's pause, whose threads wait for a core when the host is busy.

The 10,000 row on the test image's Java shared its cores with two other checkouts' test runs (load 25 on 10 cores)
and reads no better than before the cuts; the 2,000 and 5,000 stages before it and the two runs on the runtime's Java
after it had the cores mostly to themselves. The runtime's own Java runs the tick thread a fifth faster than the test
image's, which every earlier row was measured on.

**10,000 does not fit yet**: on 10 cores the mean is 270-290 ms, the 95th percentile 350-370 and the worst tick over
400. The worst ticks are now the render's build waiting for cores (200-250 ms in a tick against 80 mean) and, under
G1, a collection landing on top of one.

**Collector**: Shenandoah, on the runtime's Java, for a world this size. Same tick thread time as G1 (233 against 236
ms), no pause over 8 ms against G1's 30 ms every four ticks and 110 at worst, 80 concurrent cycles in the run with none
degenerated, 4% more CPU in all, allocation pacing 1.9 s summed over a 227 s run. One run each, on a shared host: the
16-core run decides it. It is not switched on anywhere: today's 4-core public host has no cores to give a concurrent
collector. Java 11 is as far as the runtime goes today: the server store's saves go through Nashorn
(`ServerStore.save`), which Java 15 removed; moving to 17 or 21 (generational ZGC) needs that replaced, the build and
test images moved, and a full gate for the reflection the RL fork and seed code do.

<details>
<summary>The tick's parts at 10,000, mean ms</summary>

| Part | Before | After | On |
|---|---|---|---|
| render: send | 502 | 19 | tick thread |
| render: build | 177 | 74 | all cores |
| pulses | 140 | 113 | tick thread |
| NPCs | 103 | 54 | tick thread |
| player ticks | 25 | 21 | tick thread |
| autosave texts | not run | 15 | all cores |
| sequence end | 19 | 17 | tick thread |
| path prefetch | 16 | 18 | all cores |
| AIs' calls, telemetry, packets in and out, the rest | 30 | 30 | tick thread |

After the second round, on the runtime's Java under G1: pulses 81, render build 80, render send 20, player ticks 18,
NPCs 18, path prefetch 17, autosave 16, sequence end 15, collector 11, the rest 32. No line of the server is now more
than 4% of the tick thread; attribute reads are 7% over a dozen callers.

</details>

<details>
<summary>What was cut, and what each was</summary>

| Cut | Was |
|---|---|
| A still view kept across region loads and reclips elsewhere (`RegionManager.regionEpoch`) | every boss room made and every tree felled rebuilt everyone's view of 169 chunks: 47% of the tick thread |
| A still view with no flagged chunk in its regions skips its chunks | 6% |
| Local entities read straight from the chunks (outside lockstep) | 14%: a boss looks for a target in 361 chunks a tick, each a lookup and a list |
| A full view picks its ten changes without sorting everyone | most of a crowd's render (1,000 about the Grand Exchange) |
| A fighter's path to its target found ahead on all cores (`PathPrefetch`) | a third of the pulses with 800 bossing |
| The tick encodes its packets; one write task a session | a task a packet to the network pool: 4% |
| Scenery makes its attributes when asked | 1 KB an object, a few thousand a boss room: 10% of the garbage, 0.5 GB of a 2,000-character world's heap |
| Autosave texts built on all cores, through one writer | 0.6 ms a save on the tick thread, 200 saves a tick at 10,000 people; 1.7 MB of garbage a save with a full bank (json-simple copies the text for every key) |
| A search for players reads only the chunks that hold one (`Region.playerChunks`, outside lockstep) | a boss's target search, 361 chunks a tick: 20% of the tick thread at 10,000; the NPCs' ticks 54 to 18-24 ms |
| The projectile check keeps its answer while nobody has moved and no clipping changed | 25 lines walked a tick for a boss five tiles a side: 4% |
| A bot's death reads its own tile's drops | every ground item in the world read twice a death: 6% with 1,500 bots fighting |
| A chunk's item list and flag array are made on first use | 345 MB of 3.9 GB live at 10,000 |

</details>

---

## 📦 What one world of 10,000 needs

From the bench at 10,000.

| | Needs | From |
|---|---|---|
| Cores | 16, not yet measured on 16 | 1.0 s of CPU a tick in all (2.6 cores on average), in bursts: the render, the paths and the autosave use every core while the tick thread waits, and a tick is as late as they are. The tick thread alone is 0.23-0.24 s of each 0.4 s on the runtime's Java |
| Heap | 10 GB or more | 3.5 GB live (a fifth of it the 256 chunks of every region ever asked for), 0.25 GB allocated a tick; Shenandoah (above) |
| Logins | 28 a second | a tick takes 11 (a tenth of it); 10,000 back after an update take six minutes, and past a 20 s queue the next is told to try again |
| Bytes out | 3 MB/s (24 Mbit/s) for 6,000 people | 199 B a person a tick in the bench's mix (the public test's walkers: 265 B/s) |

**Still serial** (the tick thread): the pulses (content code: fights, skilling, bots' scripts), the NPCs' ticks (a
boss's target search is now most of them), the players' ticks, incoming packets, a view's rebuild and packet
encoding, the AIs' game work. Beside it: the network pool is one thread (socket writes and reads), saves are written
by one thread, and a login's load runs one at a time. On all cores beside the render: each entity's end-of-tick
reset, the live map's snaps, a still view's chunk updates.

The pulses and the NPCs' ticks stay on one thread because content shares state no lock guards: the duel and boss
rooms' rolls (`platform.rl.Rolls`, one scope for the whole world), the world's generator, the one pulse queue, the
chunks' entity and item lists, other entities' attributes and combat state. Their split needs each region's entities
to own their state and their effects on others queued and applied in order; what is done instead is their read-only
work found ahead on all cores (`PathPrefetch`) and the end of the tick moved off the tick thread.

With 72 characters beside the world's 2,900 NPCs (`-Dbench.n=72`, spark at load 38-44 on 20 cores, four runs each)
the end of the tick on all cores took the tick thread's CPU from 13.9 to 11.7 ms a tick and put 1.2 ms more on the
render's threads; the tick's wall time, 22.5 and 20.3 ms mean, moved within the busy host's noise. Thousands of
characters on a quiet 16-core host measure what it is worth.

**Not in the bench**: real sockets and the client's packets, RL seat inference (another process), a minigame being
played, the Grand Exchange.

---

## 🚪 Logins

`WorldScaleBenchTest#logins` on the test host, beside 2,000 characters: accounts with a full bank logged in as a client's login
runs once its password is right.

| | Measured |
|---|---|
| The password check | 331 ms of one core (BCrypt, cost 12); a remembered device's token login skips it |
| Off the tick: the player made, its save read | 1.2 ms a login (one at a time) |
| On the tick | 2.6-3.9 ms of the tick thread a login: 0.5 for its step (login listeners, the player's start), the rest its first ticks in the world (first scene, interfaces, settings) |
| Written | 23 kB a login in its first two ticks |
| 300 at once, as after an update | in over 28 ticks, 11 a tick (`platform.accounts.LoginBudget`); those ticks 77 ms mean, 105 worst, against 53 without logins. Unbudgeted they were one tick of about a second |

Beyond the password, a login is the tick's: the budget bounds it at a tenth of a tick, and the 3 ms is what to cut
next for a faster return after an update.

## 16 cores

An AWS c7a.4xlarge (16 x86 cores, 30 GB), nothing else running, `WorldScaleBenchTest` on the runtime's own JVM (Temurin
11, `eclipse-temurin:11-jre-jammy`), 12 GB heap (14 GB at 15,000), 200 ticks a run. Milliseconds a tick.

| Characters | Collector | Mean | p95 | Worst | Worst pause | Live heap |
|---|---|---|---|---|---|---|
| 2,000 | G1 | 37.4 | 43.2 | 63.4 | 20 | 1.4 GB |
| 5,000 | G1 | 87.1 | 100.8 | 109.7 | 16 | 2.5 GB |
| 10,000 | G1 | 182.5 | 214.0 | 222.2 | | |
| 10,000 | G1 (again) | 185.1 | 220.3 | 250.7 | 47 | 4.2 GB |
| 10,000 | Shenandoah | 184.6 | 220.8 | 247.6 | 904 | 4.8 GB |
| 10,000 | Shenandoah (again) | 185.4 | 220.9 | 245.7 | 896 | 4.7 GB |
| 15,000 | Shenandoah | 292.7 | 361.7 | 398.1 | 1,259 | 7.4 GB |

- 10,000 fits a 400 ms tick on 16 cores with about 150 ms to spare at the worst tick.
- G1 stays the collector: the same tick times as Shenandoah, and its pauses stay under 50 ms where Shenandoah's reach
  0.9 s here (on the test host's 10 shared cores Shenandoah looked better; on a box of its own it is not).
- Logins beside 10,000: 300 at once all in after 28 ticks, the ticks meanwhile 205.8 ms mean and 256.4 worst; BCrypt
  250.6 ms of a core each, off the tick.
- 15,000 is the edge of one world on this box (398 ms worst).
- One world of 10,000: a 16-core machine, a 12 GB heap, G1 (the runtime's default: no flag to change).

## A 4-core host running every world (r6a.xlarge)

An r6a.xlarge (4 x86 cores, 32 GB), stood up from the public export, with Express's archive restored and the worlds
production runs started as it runs them: Normal (5 GB heap), Questing and Beta (3 GB), the dev world (3 GB), about
1,900 of their bots ticking (load 3.3 of 4 before the bench). Express's own server was stopped and
`WorldScaleBenchTest#wholeTick` took its place: its heap (5 GB), G1, Temurin 11 (`maven:3.9-eclipse-temurin-11`), main
at 568033e00, 200 ticks back to back a step. Milliseconds a tick.

| Characters | Mean | p95 | Worst | Collections | Worst pause | Heap after a collection |
|---|---|---|---|---|---|---|
| 2,000 | 91.3 | 131.8 | 184.0 | 8 young, 516 ms in all | 96 | 1.3 GB |
| 4,000 | 162.8 | 290.9 | 687.4 | 8 young, 705 ms | 112 | 1.9 GB |
| 6,000 | 307.6 | 497.8 | 1,521.9 | 54 young, 6,197 ms | 806 | 2.7 GB |

- The mean stays under Express's 400 ms tick to 6,000 and under Normal's 600 ms past it, but the worst tick does not:
  over 600 ms at 4,000 (the pulses, the start of the tick and the players' ticks waiting for cores the other worlds
  hold) and 1.5 s at 6,000, where the 5 GB heap collects every four ticks and one pause reached 806 ms.
- This machine as production runs it holds about 2,000-3,000 people in Express with every tick inside 400 ms; the
  four other worlds' bots take most of a core before anyone logs in. One step a size, one run, stopped after 6,000.

## Players' own AIs over MCP

`loadtest.py mcp`: each AI a character of its own, from its own address (`fw.sh up`), on the dev world (4 cores, 100 ms
tick, about 650 bots beside them). Each call is an observe, then 35% a walk, 15% a travel to another town, 20% a click
on something near, 20% a wait for an event, 5% the bank, 5% chat. Latency p50/p95/p99 in ms.

Before: logins waited on the login lock while holding one of the 128 call slots each (a median login of 35 s at 400 AIs,
32% of calls refused busy), and the travel planner's threads took every core from the tick.

| AIs | calls/s | errors | observe | walk_to | travel_to | interact | wait_event | tick mean / worst |
|---|---|---|---|---|---|---|---|---|
| 100 | 20.7 | 0.3% | 186/911/1786 | 3513/9677/14131 | 25785/32191/39498 | 2299/3930/4349 | 3218/3846/4316 | 112-249 / 1411 |
| 200 | 34.4 | 0.2% | 340/1440/2393 | 4816/16011/17109 | 26401/28854/44327 | 2669/4360/5439 | 3286/4200/5570 | 139-316 / 3440 |
| 400 | 64.0 | 32% | 621/2875/4331 | 8512/20199/24432 | 27056/33195/36430 | 3560/6956/9039 | 3330/5669/7329 | 282-374 / 4501 |

After: eight logins wait for the lock and the rest are told busy at once; the planner has half the cores.

| AIs | calls/s | errors | observe | walk_to | travel_to | interact | wait_event | tick mean / worst |
|---|---|---|---|---|---|---|---|---|
| 100 | 21.0 | 0.4% | 111/277/345 | 1865/11590/13341 | 25531/37219/45887 | 1159/3172/3429 | 3092/3246/3321 | 105-147 / 713 |
| 200 | 36.4 | 0.1% | 126/395/1499 | 2779/14935/16633 | 25742/28570/29833 | 1523/4121/5329 | 3154/5440/6191 | 97-183 / 3661 |
| 400 | 56.7 | 11% | 187/3875/5669 | 6749/21416/27810 | 27485/33177/34568 | 2361/8027/10344 | 3392/8908/10211 | 167-333 / 16635 |

Threads stay at about 350 throughout (256 of them the MCP pool): no call holds a thread while it waits. A travel's time is
its walk, not the planner's.

At 400 the world runs out of memory. Its 4 GB heap fills within four minutes of the last AI's login; full collections
follow every few seconds, each keeping more (2.3, 2.8, then 3.8 GB live), the worst tick climbs to 9.6 s by the end of
the hold and to 37 s while the AIs log out, and the server exits on OutOfMemoryError and restarts. Nearly all the
errors (1,191 of 1,204) are calls told the world is busy. Beside it on the host: the GPU model (about one core) and a
test client; load 3.9 when the stage began.
