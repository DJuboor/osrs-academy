#!/usr/bin/env python3
"""The host's one training queue.

  nohup python3 rl/sched.py >> ~/osrs-academy/rl-runs/sched.log 2>&1 &

Every minute it reads rl-runs/queue.txt, one run a line: `<priority> <tree> <launcher> <run> [need_gb]` (a lower priority number
starts first; ties go in file order; `#` comments). The first pending run starts as soon as the box has room for it:
free memory covers the run's need (default 20 GB, the GB10's unified memory: the GPU's too) and FREE_GB more, and the
GPU averaged under GPU_BUSY percent (85) over the last five minutes: a GPU past that is compute-bound, and another
trainer only splits it and slows the runs ahead of it (five trainers at 88% starved the one model's proof runs).
Launcher `start` resumes a stopped trainer (`docker start rltrain-<run>`, from its last checkpoint). When the GPU is past
that line and the first pending run outranks a running one this queue started, the lowest-ranked runner is stopped and
put back as a `start` line, and the pending run takes its place at once (a swap: the GPU's load stays where it was). No trainer count and no waiting on other queues: a run
that fits starts, from its own tree (`cd compile/<tree> && bash <launcher> <run>`: a path in that tree, or a bare name under rl/launch/ there). A started run's line moves
to queue.done; edit queue.txt at any time to add, drop or reorder runs.

Room is MemFree while a trainer runs, not MemAvailable: on the GB10 the page cache counts against the GPU (NVIDIA's known
issue), so 46 GB "available" with 6 GB free failed two trainers' CUDA start, which then hung idle. With no trainer
running the old rule holds (MemAvailable less RESERVE_GB), so a box whose cache has eaten its free memory still starts one.

CPU is shared by weight, not capped: the worlds and the seat server carry high cpu_shares in their compose files, a trainer
the default, an eval --cpu-shares 128; idle cores go to whoever wants them.
"""
import collections, logging, os, subprocess, time

logging.basicConfig(format='%(asctime)s %(message)s', level=logging.INFO)

ROOT = os.path.expanduser(os.environ.get("ACADEMY_REMOTE", "~/osrs-academy"))  # config.yaml's data_dir on the host, as rl/pool.sh reads it
QUEUE, DONE = f"{ROOT}/rl-runs/queue.txt", f"{ROOT}/rl-runs/queue.done"
RESERVE_GB, GPU_BUSY, SETTLE = int(os.environ.get("RESERVE_GB", 25)), int(os.environ.get("GPU_BUSY", 85)), 1200
FREE_GB = int(os.environ.get("FREE_GB", 5))


def sh(cmd: str) -> str:
    return subprocess.run(cmd, shell=True, capture_output=True, text=True).stdout


def mem_gb(field: str) -> int:
    for line in open("/proc/meminfo"):
        if line.startswith(field + ":"):
            return int(line.split()[1]) // 1048576


def gpu() -> int:
    try:
        return int(sh("nvidia-smi --query-gpu=utilization.gpu --format=csv,noheader,nounits").split()[0])
    except (IndexError, ValueError):
        return 100


def pending() -> list[tuple[int, int, str, str, str, int]]:
    rows = []
    for i, line in enumerate(open(QUEUE) if os.path.exists(QUEUE) else []):
        f = line.split("#")[0].split()
        if len(f) >= 4:
            rows.append((int(f[0]), i, f[1], f[2], f[3], int(f[4]) if len(f) > 4 else 20))
    return sorted(rows)


def started() -> dict[str, tuple[int, str]]:
    """Each run this queue started, its priority and tree (queue.done: the last start of a run wins)."""
    out = {}
    for line in open(DONE) if os.path.exists(DONE) else []:
        f = line.split()
        if len(f) >= 4:
            out[f[3]] = (int(f[1]), f[2])
    return out


def drop(run: str) -> None:
    keep = [l for l in open(QUEUE) if l.split("#")[0].split()[3:4] != [run]]
    open(QUEUE, "w").writelines(keep)


busy, settled = collections.deque(maxlen=5), 0.0
while True:
    busy.append(gpu())
    rows, live = pending(), set(sh("docker ps -a --format '{{.Names}}'").split())
    for _, _, _, launcher, run, _ in rows:  # already started elsewhere (by hand, or a restart of this loop)
        if launcher != "start" and f"rltrain-{run}" in live:
            drop(run)
    rows = [r for r in rows if r[3] == "start" or f"rltrain-{r[4]}" not in live]
    if rows and time.time() >= settled:
        prio, _, tree, launcher, run, need = rows[0]
        load = sum(busy) / len(busy)
        running = [n[8:] for n in sh("docker ps --format '{{.Names}}'").split() if n.startswith("rltrain-")]
        mem = mem_gb("MemFree") - FREE_GB if running else mem_gb("MemAvailable") - RESERVE_GB  # what a new run may take
        ranked = sorted((pr, r, t) for r, (pr, t) in started().items() if r in running and pr > prio)
        swap = load >= GPU_BUSY and ranked
        if swap:
            vp, victim, vtree = ranked[-1]
            sh(f"docker stop -t 120 rltrain-{victim}")
            open(QUEUE, "a").write(f"{vp} {vtree} start {victim}\n")
            logging.info(f"preempt {victim} (p{vp}) for {run} (p{prio})")
        if swap or (mem >= need and load < GPU_BUSY):  # a swap frees the victim's memory for the run
            out = sh(f"docker start rltrain-{run}" if launcher == "start" else f"cd {ROOT}/compile/{tree} && bash {launcher if "/" in launcher else "rl/launch/" + launcher} {run} 2>&1 | tail -2")
            logging.info(f"start {run} (p{prio}, {tree}): room {mem} GB, GPU {load:.0f}%: {out.strip()}")
            drop(run)
            open(DONE, "a").write(f"{time.strftime('%FT%TZ', time.gmtime())} {prio} {tree} {run}\n")
            settled = time.time() + SETTLE  # the new trainer compiles and fills its memory before the next reading
    time.sleep(60)
