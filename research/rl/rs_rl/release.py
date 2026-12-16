"""A released model's files, as the project's site serves them under /research/files (web/serve.py):

    python -m rs_rl.release build --ckpt <run>/checkpoints/u01114.pt --out <dir>

    index.json                      every released model: name, file, bytes, sha256, commit, tasks, licence, card, benchmark
    models/<name>.pt                the checkpoint, byte for byte
    models/<name>.md                its model card: README.md's "The released model" section, so the two cannot differ
    benchmark/<name>.json           its scores with their intervals, from one result row of experiments.jsonl
    LICENSE-weights.txt             the weights' licence (CC BY 4.0) and the attribution to give
    SHA256SUMS                      every file above (`sha256sum -c SHA256SUMS`)

The name is <run>-<update> from the checkpoint's path unless --name says. The checkpoint must load with
torch.load(weights_only=True), or nothing is written. A second model built into the same directory joins the index.

Which checkpoint: the best headline seen so far across runs, not a run's latest (the owner's rule: a checkpoint whose
Bench headline beats the live release's ships):

    python -m rs_rl.release best --rows <bench-score rows> [--than <a row's name>]

ranks every scored row that has all of the Bench's tasks (rs_rl.academy score's <name>/<task>.json) by its headline;
with --than, only the rows rated against the same panel games as that row (each cell's `panel` key), so a row from
before a task, panel or grader changed never outranks the live release on another scale.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
from pathlib import Path

RL = Path(__file__).resolve().parent.parent
SITE = "https://osrs-academy.org/rl"
LICENCE = "CC-BY-4.0"
REPO = "osrs-academy"  # the public repository's name, as the attribution gives it (web: repo_name)
SECTION = "The released model"  # README.md's heading over the card


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        while chunk := f.read(1 << 20):
            h.update(chunk)
    return h.hexdigest()


def card(readme: str, name: str) -> str:
    """README.md's released-model section as a page of its own: the heading the model's name, the fold opened."""
    m = re.search(rf"^## [^\n]*{SECTION}\n(.*?)^---$", readme, re.S | re.M)
    if not m or name not in m[1]:
        raise SystemExit(f"README.md's '{SECTION}' section does not describe {name}")
    body = re.sub(r"^</?details>\n|^<summary>(.*?)</summary>\n", lambda s: f"## {s[1]}\n" if s[1] else "", m[1], flags=re.M)
    return f"# {name}\n{body.rstrip()}\n"


def tasks(text: str) -> list[str]:
    """The ids the card's Plays row names."""
    row = re.search(r"^\| Plays \| (.*) \|$", text, re.M)
    return re.findall(r"`(\w+)`", row[1]) if row else []


def benchmark(experiments: Path, result: str, name: str) -> dict:
    """The model's own column of a result row's `tasks`: a [value, low, high] or a point a task, as the row has them."""
    rows = [json.loads(line) for line in experiments.read_text().splitlines() if f'"{result}"' in line]
    row = next((r for r in rows if r.get("id") == result), None)
    if row is None:
        raise SystemExit(f"{experiments} has no row {result}")
    scores = {}
    for task, seeds in row["tasks"].items():
        for seed, v in seeds.items():
            if f"-{seed}-" in f"-{name}-":
                scores[task] = dict(zip(("value", "low", "high"), v)) if isinstance(v, list) else {"value": v}
    if not scores:
        raise SystemExit(f"{result} has no scores of {name}")
    return {"model": name, "source": f"rl/experiments.jsonl {result}", "date": row["date"], "interval": "95%", "method": row["method"], "scores": scores}


def licence(names: list[str]) -> str:
    return (f"The model weights published at {SITE} ({', '.join(n + '.pt' for n in names)})\n"
            "Copyright (c) 2026 David Juboor\n\n"
            "are licensed under the Creative Commons Attribution 4.0 International licence (CC BY 4.0):\n"
            "https://creativecommons.org/licenses/by/4.0/legalcode\n\n"
            "You may copy, redistribute and adapt them for any purpose, with attribution. Attribute as:\n\n"
            f"    <model name> from {REPO} by David Juboor, {SITE}, CC BY 4.0\n\n"
            "and say if you changed them (a fine-tune, a distillation).\n\n"
            "This licence covers the weights only. The code that trains them is MIT; the kernel it runs on, AGPL-3.0. RuneScape is Jagex Ltd's:\n"
            "nothing here grants a licence to Jagex's names, art or game data.\n")


def commit() -> str:
    """The tree's commit: a host's copy carries it in rl/COMMIT (`just research rl push`), a checkout asks git."""
    stamp = RL / "COMMIT"
    if stamp.exists():
        return stamp.read_text().strip()
    return subprocess.run(["git", "-C", str(RL), "rev-parse", "--short", "HEAD"], capture_output=True, text=True, check=True).stdout.strip()


def build(ckpt: Path, out: Path, experiments: Path, readme: Path, result: str, name: str | None = None, at: str | None = None) -> dict:
    """Writes the directory for one checkpoint and returns its index entry."""
    import torch

    name = name or f"{ckpt.resolve().parent.parent.name}-{ckpt.stem}"
    torch.load(ckpt, map_location="cpu", weights_only=True)  # raises on anything but tensors and plain containers
    text, scores = card(readme.read_text(), name), benchmark(experiments, result, name)
    (out / "models").mkdir(parents=True, exist_ok=True)
    (out / "benchmark").mkdir(exist_ok=True)
    file = out / "models" / f"{name}.pt"
    shutil.copyfile(ckpt, file)
    (out / "models" / f"{name}.md").write_text(text)
    (out / "benchmark" / f"{name}.json").write_text(json.dumps(scores, indent=1) + "\n")
    entry = {"name": name, "file": f"models/{name}.pt", "bytes": file.stat().st_size, "sha256": sha256(file), "commit": at or commit(),
             "tasks": tasks(text), "licence": LICENCE, "card": f"models/{name}.md", "benchmark": f"benchmark/{name}.json"}
    index = out / "index.json"
    models = [m for m in (json.loads(index.read_text())["models"] if index.exists() else []) if m["name"] != name] + [entry]
    index.write_text(json.dumps({"models": models}, indent=1) + "\n")
    (out / "LICENSE-weights.txt").write_text(licence([m["name"] for m in models]))
    files = sorted(p for p in out.rglob("*") if p.is_file() and p.name != "SHA256SUMS")
    (out / "SHA256SUMS").write_text("".join(f"{sha256(p)}  {p.relative_to(out).as_posix()}\n" for p in files))
    return entry


def headlines(rows: Path, like: str | None = None) -> list[dict]:
    """Every row under [rows] with a cell for each of the Bench's tasks: its name, checkpoint and headline (the mean of
    the cells' ratings, and of their interval ends), the best first. With [like] (a row's name), only the rows rated
    against the same panel games as it, task by task: a Bench whose task, panel or grader changed rates on another
    scale, and its rows do not compare."""
    from .botview import TASKS
    cells_of = {}
    for d in sorted(p for p in rows.iterdir() if p.is_dir()):
        cells = [d / f"{t}.json" for t in TASKS]
        if all(c.exists() for c in cells):
            cells_of[d.name] = [json.loads(c.read_text()) for c in cells]
    keys = None
    if like:
        keys = [c.get("panel") for c in cells_of[like]]
        if None in keys:
            raise SystemExit(f"release best: {like}'s cells carry no panel key: score it again on this tree")
    out = []
    for name, cs in cells_of.items():
        if keys and [c.get("panel") for c in cs] != keys:
            continue
        mean = lambda k: round(sum(c[k] for c in cs) / len(cs), 1)  # noqa: E731
        out.append({"name": name, "checkpoint": cs[0].get("checkpoint"), "headline": mean("rating"), "lo": mean("lo"), "hi": mean("hi")})
    return sorted(out, key=lambda r: -r["headline"])


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    b = sub.add_parser("build", help="a checkpoint's release directory")
    b.add_argument("--ckpt", type=Path, required=True)
    b.add_argument("--out", type=Path, required=True)
    b.add_argument("--name", help="default <run>-<update> from the checkpoint's path")
    b.add_argument("--result", default="r39-v16d-u00050-result", help="the experiments row its scores come from")
    b.add_argument("--experiments", type=Path, default=RL / "experiments.jsonl")
    b.add_argument("--readme", type=Path, default=RL / "README.md")
    b.add_argument("--commit", help="default this tree's")
    h = sub.add_parser("best", help="the scored rows ranked by headline, the best first")
    h.add_argument("--rows", type=Path, required=True, help="rs_rl.academy score's rows: <name>/<task>.json")
    h.add_argument("--than", help="a row's name (the live release's): print only the rows on its panels whose headline beats it")
    args = ap.parse_args()
    if args.cmd == "best":
        ranked = headlines(args.rows, args.than)
        if args.than:
            bar = next(r["headline"] for r in ranked if r["name"] == args.than)
            ranked = [r for r in ranked if r["headline"] > bar]
        print(json.dumps(ranked, indent=1))
        return
    print(json.dumps(build(args.ckpt, args.out, args.experiments, args.readme, args.result, args.name, args.commit), indent=1))
    print((args.out / "SHA256SUMS").read_text(), end="")


if __name__ == "__main__":
    main()
