"""A person's duels as a policy (P5): behaviour cloning from their own side, row by row.

The live world writes each duel a person fights against a champion in its kit as one gzip JSONL file in the macro
space (server: platform/rl/People.kt): a header (person, champion, task, build, the space's entry and head sizes), a
row a tick ({t, obs, mask, act, seen}: the observation from the person's seat, its masks, the macro heads their
clicks amounted to) and an end line. They are copied from the live world's logs/people into <run>/humans/rows.

Here: read those rows, put each into the net's input as the trainer's History would, and fit a --arch macro net to the
heads by maximum likelihood under the masks and the space's dependencies (a head's label the masks close is set to 0,
or the row is dropped when 0 is closed too: the macro space cannot say what the person did). The clone is saved as an
actor checkpoint (the trainer's save_actor format, with the person's name), which a trainer takes as an opponent
(rs_rl.duel --humans <dir> --human-frac) and an arena as a ladder entrant h:<person>; the rows also feed the trainer's
small behaviour-cloning term (--human-bc).

Run: uv run --group train python -m rs_rl.clone --rows <run>/humans/rows --person <name> --out <run>/humans/<name>.pt
"""
from __future__ import annotations

import argparse
import gzip
import json
import logging
import pathlib

import numpy as np
import torch

from .duel import History, build, layout, save_whole
from .env import for_task, load_contract
from .nets import dependencies

log = logging.getLogger("rs_rl.clone")
SPACE = "duel_macro"
# a task's kit: the duels a clone for it learns from by default. duel_macro_mixed has none: its side's build is drawn
# from every kit (the observation's kit entry says which), so every kit's duels count; --build picks one or more, a
# clone per kit (the wall's generalist champions record a person's duel in the kit of the stretch they challenged)
BUILD = {"duel_macro": "nh", "duel_nh": "nh", "duel_tribrid": "tribrid", "duel_pure": "pure", "duel_main": "main", "duel_macro_mixed": None}


def read(path: pathlib.Path) -> tuple[dict, list[dict], dict | None]:
    """A recorded duel: its header, its rows and its end line (None for a file cut short)."""
    opener = gzip.open if str(path).endswith(".gz") else open
    with opener(path, "rt") as f:
        lines = [json.loads(line) for line in f if line.strip()]
    end = lines[-1] if len(lines) > 1 and lines[-1].get("end") else None
    return lines[0], lines[1:-1] if end else lines[1:], end


def files(paths: list[str | pathlib.Path]) -> list[pathlib.Path]:
    """Every recorded duel under [paths] (files, or folders searched through)."""
    out: list[pathlib.Path] = []
    for p in map(pathlib.Path, paths):
        out += sorted(p.rglob("*.jsonl.gz")) if p.is_dir() else [p]
    return out


def fights(paths: list[pathlib.Path], contract: dict, build_: str | None = None, person: str | None = None) -> list[dict]:
    """The duels in [paths] that fit [contract]'s space (and [build_]'s kit, or kits comma-separated, and [person]'s
    name, when given), each as its header and its rows' observations, masks and heads in the contract's order."""
    obs = [(e["name"], int(np.prod(e["shape"]))) for e in contract["observation"]]
    heads = [(h["name"], h["n"]) for h in contract["actions"]["heads"]]
    kits = set(build_.split(",")) if build_ else None
    out = []
    for f in paths:
        head, rows, _ = read(f)
        if head.get("space") != SPACE or (kits and head.get("build") not in kits) or (person and head.get("person") != person) or not rows:
            continue
        if [tuple(x) for x in head["obs"]] != obs or [tuple(x) for x in head["heads"]] != heads:
            log.warning("%s: recorded in another version of the space; skipped", f)
            continue
        x = np.array([np.concatenate([r["obs"][n] for n, _ in obs]) for r in rows], np.float32)
        m = np.array([np.concatenate([r["mask"][n] for n, _ in heads]) for r in rows], np.int8)
        a = np.array([r["act"] for r in rows], np.int64)
        out.append({"header": head, "x": x, "m": m, "a": a})
    return out


def clean(a: np.ndarray, m: np.ndarray, heads: list[int], deps: list[list[int]]) -> tuple[np.ndarray, np.ndarray, int]:
    """Labels the net can take: each head's option must be open in its mask and allowed by the earlier heads' choices
    (MacroActor's rule: a head with nothing open takes 0). One that is not becomes 0 where 0 is open; a row where it
    is not is dropped. (labels, rows kept, labels set to 0)."""
    a = a.copy()
    keep = np.ones(len(a), bool)
    off = np.concatenate([[0], np.cumsum(heads)[:-1]])
    fixed = 0
    for i, n in enumerate(heads):
        ok = m[:, off[i]:off[i] + n] != 0
        for head, opt, all_, on, on_opt in deps:
            if head == i:
                hit = a[:, on] == on_opt
                ok[:, opt] &= hit if all_ else ~hit
        ok[:, 0] |= ~ok.any(1)
        bad = ~ok[np.arange(len(a)), a[:, i]]
        zero = bad & ok[:, 0]
        a[zero, i] = 0
        fixed += int(zero.sum())
        keep &= ~(bad & ~ok[:, 0])
    return a, keep, fixed


def inputs(fs: list[dict], heads: list[int], k: int) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """The rows as the trainer's actor reads them (History.view(k): this tick, then the k-1 before it with what was
    done on each), each duel's history starting empty."""
    xs, ms, as_ = [], [], []
    for f in fs:
        if k == 1:
            xs.append(f["x"])
        else:
            h = History(1, f["x"].shape[1], heads, k)
            for x, a in zip(f["x"], f["a"]):
                h.see(x[None])
                xs.append(h.view(k))
                h.did(a[None])
        ms.append(f["m"]); as_.append(f["a"])
    return np.concatenate(xs).astype(np.float32), np.concatenate(ms), np.concatenate(as_)


def rows(paths: list[str | pathlib.Path], contract: dict, k: int, build_: str | None = None, person: str | None = None) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """The cleaned rows of the recorded duels under [paths], as the actor's inputs, masks and labels."""
    heads = [h["n"] for h in contract["actions"]["heads"]]
    fs = fights(files(paths), contract, build_, person)
    if not fs:
        return np.zeros((0, 0), np.float32), np.zeros((0, sum(heads)), np.int8), np.zeros((0, len(heads)), np.int64)
    x, m, a = inputs(fs, heads, k)
    a, keep, fixed = clean(a, m, heads, dependencies(contract) if contract["actions"].get("dependencies") else [])
    log.info("%d duels, %d rows: %d labels set to 0, %d rows dropped (the macro space cannot say them)", len(fs), len(x), fixed, int((~keep).sum()))
    return x[keep], m[keep], a[keep]


def nll(net, x: torch.Tensor, m: torch.Tensor, a: torch.Tensor) -> torch.Tensor:
    """The heads' negative log likelihood under the net, per row."""
    lp, _ = net.evaluate(x, m, a)
    return -lp


def fit(net, x: np.ndarray, m: np.ndarray, a: np.ndarray, epochs: int = 30, lr: float = 1e-3, minibatch: int = 1024, seed: int = 0) -> list[float]:
    """Maximum likelihood of the rows' heads; the macro net's normalisers take the rows in first. Each epoch's mean NLL."""
    g = torch.Generator().manual_seed(seed)
    xt, mt, at = torch.from_numpy(x), torch.from_numpy(m), torch.from_numpy(a)
    if hasattr(net, "observe"):  # the critic's normaliser takes a privileged block it is never shown here: zeros
        net.observe(xt, torch.zeros(len(xt), net.critic_norm.mean.numel() - xt.shape[1]))
    opt = torch.optim.Adam(net.actor.parameters(), lr=lr)
    out = []
    for _ in range(epochs):
        tot = 0.0
        for idx in torch.randperm(len(xt), generator=g).split(minibatch):
            loss = nll(net, xt[idx], mt[idx], at[idx]).mean()
            opt.zero_grad(); loss.backward(); opt.step()
            tot += loss.item() * len(idx)
        out.append(tot / len(xt))
    return out


def agreement(net, x: np.ndarray, m: np.ndarray, a: np.ndarray) -> float:
    """The share of head choices the net, sampling, makes as the person did."""
    with torch.no_grad():
        got, _ = net.act(torch.from_numpy(x), torch.from_numpy(m))
    return float((got.numpy() == a).mean())


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--rows", nargs="+", required=True, help="recorded duels: files, or folders (<run>/humans/rows)")
    ap.add_argument("--person", required=True, help="whose duels: the clone is named after them (the ladder's h:<person>)")
    ap.add_argument("--out", required=True, help="the clone's checkpoint: <run>/humans/<person>.pt")
    ap.add_argument("--task", default=SPACE, help="the trainer's task the clone plays in (its kit picks the duels: duel_macro, the NH's)")
    ap.add_argument("--build", default=None, help="the kit whose duels to take, or kits comma-separated (default: the task's; "
                    "duel_macro_mixed: every kit's, or one a clone: --build pure --out <run>/humans/<person>-pure.pt)")
    ap.add_argument("--history", type=int, default=1, help="ticks the actor sees, as the trainer it joins")
    ap.add_argument("--width", type=int, default=512, help="the macro net's width, as the trainer's")
    ap.add_argument("--epochs", type=int, default=30)
    ap.add_argument("--lr", type=float, default=1e-3)
    ap.add_argument("--minibatch", type=int, default=1024)
    ap.add_argument("--seed", type=int, default=0)
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    torch.manual_seed(args.seed)
    contract = for_task(load_contract(), args.task)
    if contract.get("task", {}).get("space") != SPACE:
        raise SystemExit(f"{args.task} is not in the macro space: the rows are")
    lay = layout(contract)
    kits = args.build or BUILD.get(args.task)
    x, m, a = rows(args.rows, contract, args.history, kits, args.person)
    if not len(x):
        raise SystemExit(f"no rows of {args.person} in {args.rows}")
    net = build("macro", lay, args.history, args.width)
    losses = fit(net, x, m, a, args.epochs, args.lr, args.minibatch, args.seed)
    agree = agreement(net, x, m, a)
    out = pathlib.Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    heads = [h["n"] for h in contract["actions"]["heads"]]
    save_whole({"actor": net.actor.state_dict(), "heads": heads, "obs": x.shape[1], "priv": lay["priv"], "update": 0, "history": args.history,
                "layout": lay, "task": args.task, "arch": "macro", "width": args.width, "person": args.person, "build": kits, "rows": len(x),
                "nll": losses[-1], "agreement": agree}, out)
    log.info("%s: %d rows, NLL %.3f -> %.3f, %.1f%% of head choices as the person's; %s", args.person, len(x), losses[0], losses[-1], 100 * agree, out)


if __name__ == "__main__":
    main()
