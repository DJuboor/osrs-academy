#!/usr/bin/env python3
# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's rows after their sessions: graded, recorded and laid out for the site. No model plays and nothing is paid.

    just bench board [task...]                    the kept bots played again and the tasks refitted (every task by default),
                                                  then web/league.json: the board without its stale rows, the self-check's
                                                  and models short of a task
    just bench record <row>|baseline [task...]    the bot each of the row's scores on web/league.json came from ("gpt-6.3-astra@max"),
                                                  a reference row's checkpoint ("r39-v22-s1-u00168"), or the baseline
                                                  against itself: one graded practice game a task, kept on the dev world as
                                                  a replay (the trading tasks have trades instead)
    just bench export [traces|trades|replays]     web/traces, web/trades and the map's Bench list from the board's sessions
    just bench export baseline <task...>          the baseline's latest recording of each task into web/baselines
    just bench export replays --publish           and that list onto the public host, where the site reads it at once

Every one takes --dry-run, which prints the commands and runs none. They run on config.yaml's host, from this checkout's
research/rl as `just research rl push` leaves it there; a recording needs the dev world to stay up.
"""
import argparse
import json
import os
import pathlib
import re
import shlex
import subprocess
import sys
import tempfile

BENCH = pathlib.Path(__file__).resolve().parent
ROOT = BENCH.parents[3]
BOARD = ROOT / "web/league.json"
REFERENCE = BENCH / "reference.json"  # our checkpoints on the board, by row
TASKS = sorted(p.parent.name for p in BENCH.glob("*/task.toml"))
TRADING = ("flip", "merch", "source", "craft")  # played in the market, not on a world
ALONE = ("jad", "zuk", "graardor", "zilyana", "corp", "kalphite-king", "rise-of-the-six")  # no bot on the other side
WORLD = "http://localhost:7797"  # the dev world's agent HTTP, on its own host
UV = "-v rlpool-uv:/root/.cache/uv -w /rl rlpool-train uv run -q --no-sync python -m"


def published(board: dict) -> dict:
    """The board as the site shows it: no stale row, none of the self-check's, no model short of a task."""
    whole = lambda r: r["kind"] != "bench" or len(r["tasks"]) == len(board["tasks"])  # noqa: E731
    return board | {"rows": [r for r in board["rows"] if not r.get("stale") and r["kind"] != "check" and whole(r)]}


def commit(root: pathlib.Path = ROOT) -> str:
    return subprocess.check_output(["git", "-C", str(root), "rev-parse", "--short", "HEAD"], text=True).strip()


class Host:
    """The Bench's host: every command goes through here, printed instead of run on a dry run."""

    def __init__(self, dry: bool):
        self.dry, self.name, self.tree = dry, os.environ["ACADEMY_HOST"], ROOT.name
        if self.name == "local":
            sys.exit("just bench: config.yaml's host is local (the Bench runs on an ssh host with Docker)")
        self.data = os.environ["ACADEMY_REMOTE"]
        self.head = (f'set -euo pipefail\nexport PATH=$HOME/.local/bin:$PATH\nR={self.data.replace("~", "$HOME", 1)} L=$R/league\n'
                     f'cd "$R/compile/{self.tree}/rl"\n')

    def path(self, p: str) -> str:
        return f"{self.name}:{self.data.removeprefix('~/')}/{p}"

    def local(self, cmd: str) -> None:
        print(f"$ {cmd}", flush=True)
        if not self.dry and (rc := subprocess.run(["bash", "-o", "pipefail", "-c", cmd], cwd=ROOT).returncode):
            sys.exit(rc)

    def run(self, script: str) -> None:
        if self.dry:
            print(f"on {self.name}:\n{self.head}{script}")
        elif rc := subprocess.run(["ssh", "-o", "ServerAliveInterval=20", self.name, "bash -s"], input=self.head + script, text=True).returncode:
            sys.exit(rc)

    def ask(self, cmd: str) -> str:
        return subprocess.run(["ssh", self.name, cmd], stdin=subprocess.DEVNULL, capture_output=True, text=True).stdout.strip()

    def ready(self, kernel: bool = True) -> None:
        """This checkout's research/rl on the host, its Python environment, and its kernel. A copy that is this very commit is
        left alone, and one a grading or a recording runs from is never changed under it."""
        dirty = subprocess.check_output(["git", "-C", str(ROOT), "status", "--porcelain", "--", "research/rl", "server/src/test/kernel-golden"])
        if self.dry or dirty or self.ask(f"cat {self.data}/compile/{self.tree}/rl/COMMIT") != commit():
            if not self.dry and (busy := self.ask(f"docker ps --format '{{{{.Names}}}}' --filter name='^bench[.]{self.tree}[.]'")):
                sys.exit(f"just bench: {busy.splitlines()[0]} runs from {self.name}'s copy of this tree: wait for it, or commit and use another worktree")
            self.local("just research rl push")
        self.run(("(cd kernel && nice cargo build --release --quiet)\n" if kernel else "")
                 + 'docker run --rm -v "$PWD:/rl" -v rlpool-uv:/root/.cache/uv -w /rl rlpool-train uv sync -q\n')


def board(h: Host, a: argparse.Namespace) -> None:
    version = re.search(r'^version = "(\d+\.\d+)', (BENCH / "pyproject.toml").read_text(), re.M)[1]  # a version's private seeds are its own
    tasks, out = " ".join(a.what or TASKS), shlex.quote(a.out)
    h.ready()
    h.run(f"python3 -m rs_rl.benchcheck --bench league/bench --seeds $L/seeds-{version} {tasks}\n"
          + (f"cp -f $L/{shlex.quote(a.start)} $L/{out}\n" if a.start else "")
          + f"docker run --rm --name bench.{h.tree}.board --network none --cpu-shares 128 {f'--cpus {a.cpus} ' if a.cpus else ''}--memory 48g "
          + ("--gpus all " if a.gpu else "")
          + f'-v "$PWD:/rl" -v "$L/jobs:/jobs:ro" -v "$L/seeds-{version}:/seeds:ro" -v "$L:/out" -v "$R/rl-runs:/runs:ro" {UV} \\\n'
          f"  rs_rl.academy board --jobs /jobs --tasks league/bench --seeds /seeds --reference league/bench/reference.json --out /out/{out} "
          f"--device {'cuda' if a.gpu else 'cpu'} --only {tasks}\n")
    if h.dry:
        print(f"then web/league.json: {h.path(f'league/{a.out}')} without its stale rows, the self-check's and models short of a task")
        return
    doc = published(json.loads(subprocess.check_output(["ssh", h.name, f"cat {h.data}/league/{out}"])))
    BOARD.write_text(json.dumps(doc, indent=1) + "\n")
    print(f"web/league.json: {len(doc['rows'])} rows, {len(doc['tasks'])} tasks")


def record(h: Host, a: argparse.Namespace) -> None:
    if not a.what:
        sys.exit("usage: just bench record <row>|baseline [task...]")
    row, tasks = a.what[0], a.what[1:] or [t for t in TASKS if t not in TRADING]
    if bad := [t for t in tasks if t not in TASKS or t in TRADING]:
        sys.exit(f"just bench record: {bad[0]} is not a task played on a world")
    lines, model, policy = [], "", ""
    if row != "baseline":
        rows = {r["name"].split("/")[-1]: r for r in json.loads(BOARD.read_text())["rows"] if r["kind"] in ("bench", "reference")}
        row = row.split("/")[-1]  # a recording's name takes no slash
        if row not in rows:
            sys.exit(f"just bench record: no row {row} on web/league.json ({', '.join(rows)})")
        if rows[row]["kind"] == "bench":
            model = rows[row]["model"]
        elif not (policy := json.loads(REFERENCE.read_text()).get(row, {}).get("policy", "")):
            sys.exit(f"just bench record: no checkpoint {row} in {REFERENCE.name}")
    for t in tasks:
        job = rows[row]["tasks"][t]["sessions"][-1]["job"] if model else policy or "-"
        lines += [f"{t} {job} {seed} {'alone' if t in ALONE else 'match'}" for seed in a.seed]
    h.ready()
    # a model's bot is run as the grader runs it (its own process as nobody, no network): that needs SYS_ADMIN;
    # a checkpoint (its job: its path under /runs) on the CPU, as the board plays it
    h.run(f"""export ACADEMY_TOKEN=$(cat $R/dev/data/academy/operator.token) R L row={shlex.quote(row)} model={shlex.quote(model)} O="$L/recorded/{row}"
mkdir -p "$O"
one() {{ local task=$1 job=$2 seed=$3 side=$4 bot
  if [ "$row" = baseline ]; then bot=$PWD/league/bench/$task/tests/panel; elif [ -z "$model" ]; then bot=$R/rl-runs; else bot=$(ls -dt "$L/jobs/$job"/*/artifacts/app | head -n 1); fi
  for try in 1 2; do
    docker run --rm --name "bench.{h.tree}.record.${{row//[^A-Za-z0-9._-]/_}}.$task.$seed" --network host --cap-add SYS_ADMIN --cpu-shares 128 -e OMP_NUM_THREADS=1 --memory 16g -e ACADEMY_TOKEN \\
      -v "$PWD:/rl:ro" -v rlpool-uv:/root/.cache/uv -v "$bot:/sub:ro" -w /rl rlpool-train sh -c '
      task=$1 seed=$2 side=$3 row=$4 model=$5 job=$6 panel=league/bench/$1/tests/panel/baseline.py; mkdir -p /tmp/m
      if [ "$row" != baseline ] && [ -z "$model" ]; then bot=/sub/${{job#/runs/}} rival=/tmp/m/baseline.py; set -- --name "$row" --device cpu
      elif [ "$row" != baseline ]; then bot=/tmp/m/bot.py rival=/tmp/m/baseline.py; cp /sub/bot.py $bot; set -- --name "$row" --model "$model"
      elif [ "$side" = alone ]; then bot=/tmp/m/baseline.py rival=; cp $panel $bot; set -- --scripted
      else bot=/tmp/m/baseline-blue.py rival=/tmp/m/baseline-red.py; cp $panel $bot; set -- --scripted; fi
      if [ "$side" = match ]; then cp $panel $rival; set -- "$@" --against $rival; fi
      exec uv run -q --no-sync python -m rs_rl.confirm $bot $task "$@" --seeds league/bench/$task/environment/practice/seeds.json --seed $seed --which practice --graded --url {WORLD}
      ' _ "$task" "$seed" "$side" "$row" "$model" "$job" > "$O/$task-$seed.json" 2> "$O/$task-$seed.err" &&
      {{ python3 -c 'import json, sys; r = json.load(open(sys.argv[1]))["result"]; print(sys.argv[2], "seed", sys.argv[3], r["id"], r["ticks"], "ticks, won by", r.get("winner"))' "$O/$task-$seed.json" "$task" "$seed"; return; }}
  done
  echo "FAILED $task seed $seed: $(tail -n 1 "$O/$task-$seed.err" | cut -c1-200)"; return 1; }}
export -f one
xargs -P {a.at_once} -L 1 bash -c 'one "$@"' _ <<'LIST'
""" + "\n".join(lines) + "\nLIST\n")


def export(h: Host, a: argparse.Namespace) -> None:
    what, tasks = (a.what[:1] or [None])[0], a.what[1:]
    if what not in (None, "traces", "trades", "replays", "baseline") or (what == "baseline") != bool(tasks) or a.publish and what != "replays":
        sys.exit("usage: just bench export [traces|trades|replays [--publish]] | baseline <task...>")
    if bad := [t for t in tasks if t not in TASKS]:
        sys.exit(f"just bench export: no task {bad[0]}")
    parts = [what] if what else ["traces", "trades", "replays"]
    out = f"league/site/{commit()}"  # a commit's own: a trading session is replayed on its market
    h.ready(kernel=False)
    h.run(f'mkdir -p "$R/{out}"\n')
    if what != "baseline":
        h.local(f"rsync -a web/league.json {h.path(out)}/")
    box = f'docker run --rm --network none --cpu-shares 128 --memory 16g -v "$PWD:/rl:ro" -v "$L/jobs:/jobs:ro" -v "$R/{out}:/w" --name bench.{h.tree}.export'
    if "traces" in parts:
        h.run(f'{box} --user "$(id -u):$(id -g)" -w /rl --entrypoint python rlpool-train -m rs_rl.benchtrace --jobs /jobs --board /w/league.json --out /w/traces\n')
        h.local(f"rsync -a --delete {h.path(out)}/traces/ web/traces/")
    if "trades" in parts:
        h.run(f"{box} {UV} rs_rl.tradetrace --jobs /jobs --board /w/league.json --bench league/bench --out /w/trades\n")
        h.local(f"rsync -a --delete {h.path(out)}/trades/ web/trades/")
    if "replays" in parts:
        h.run(f'python3 -m rs_rl.benchkept --url {WORLD} --board "$R/{out}/league.json" --out "$R/{out}/bench-replays"\n')
        if a.publish:
            publish(h, f"{h.data}/{out}/bench-replays")
    if what == "baseline":
        h.run(f'python3 -m rs_rl.benchkept --url {WORLD} --baseline {" ".join(tasks)} --out "$R/{out}/baselines"\n')
        with tempfile.TemporaryDirectory() as got:
            h.local(f"rsync -a {h.path(out)}/baselines/ {got}/")
            if h.dry:
                print("then web/baselines: each task's row in index.json and its replay replaced")
            else:
                baselines(pathlib.Path(got), ROOT / "web/baselines")


def baselines(got: pathlib.Path, site: pathlib.Path) -> None:
    """The recordings in [got] (rs_rl.benchkept's folder) in place of the same tasks' older ones in web/baselines."""
    rows = json.loads((site / "index.json").read_text())
    new = {i["arena"]: i for i in sorted(json.loads((got / "index.json").read_text()), key=lambda i: i["at"])}  # the newest of each
    for k, old in enumerate(rows):
        if not (i := new.get(old["arena"])) or i["at"] <= old["at"]:
            continue
        rows[k] = {f: i.get(f) for f in old} | {f: old[f] for f in ("title", "why", "icon")}
        (site / f"{old['id']}.json.gz").unlink()
        (site / f"{i['id']}.json.gz").write_bytes((got / f"{i['id']}.json.gz").read_bytes())
        print(f"{old['arena']}: {old['id']} -> {i['id']}")
    (site / "index.json").write_text(json.dumps(rows, indent=2) + "\n")


def publish(h: Host, folder: str) -> None:
    """The map's Bench list onto the public host, the index last: a page never lists a replay that is not there yet."""
    cfg = lambda *x, **env: subprocess.check_output(["uv", "run", "-q", "--script", "deploy/config.py", *x], cwd=ROOT, text=True, env=os.environ | env).strip()  # noqa: E731
    public = cfg("which", "public")
    to, data = (cfg("get", k, RA_CONFIG=public) for k in ("host", "data_dir"))
    there = f"{data}/web/research/bench-replays"
    h.local(f"ssh {h.name} 'tar cf - -C {folder} --exclude index.json .' | ssh {to} 'mkdir -p {there} && tar xf - -C {there}'")
    h.local(f"ssh {h.name} 'cat {folder}/index.json' | ssh {to} 'cat > {there}/index.json.new && mv {there}/index.json.new {there}/index.json'")


def main() -> None:
    p = argparse.ArgumentParser(prog="just bench", description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    verbs = p.add_subparsers(dest="verb", required=True, metavar="board|record|export")
    for verb, run in (("board", board), ("record", record), ("export", export)):
        s = verbs.add_parser(verb, description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
        s.set_defaults(run=run)
        s.add_argument("what", nargs="*", help="a row or a part first, as above, then tasks")
        s.add_argument("--dry-run", action="store_true", help="print the commands, run none")
        if verb == "board":
            s.add_argument("--gpu", action="store_true", help="the reference checkpoints on the GPU (default: the CPU)")
            s.add_argument("--cpus", type=int, help="the most CPUs it takes (default: any that are idle)")
            s.add_argument("--out", default="board.json", help="the full board's file in the host's league/ (default board.json)")
            s.add_argument("--from", dest="start", help="start from this board of league/: its rows of other tasks stay")
        elif verb == "record":
            s.add_argument("--seed", type=int, nargs="+", default=[0], help="the practice seeds (default 0)")
            s.add_argument("--at-once", type=int, default=6, help="the games played side by side (default 6)")
        else:
            s.add_argument("--publish", action="store_true", help="replays: copy them to the public host")
    a = p.parse_args()
    if a.verb == "board" and (bad := [t for t in a.what if t not in TASKS]):
        sys.exit(f"just bench board: no task {bad[0]} ({' '.join(TASKS)})")
    a.run(Host(a.dry_run), a)


if __name__ == "__main__":
    main()
