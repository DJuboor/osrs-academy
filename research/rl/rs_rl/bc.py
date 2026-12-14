"""Behaviour cloning of a panel bot into the one model: a teacher for the tasks where the bot does what the net never does.

record: a hand-written panel bot (the baseline, by default) plays a Bench task as the Bench plays it (grade's arenas;
a match against itself, a score task alone) on the task's practice seeds under another master seed, so none of its
games is one the Bench scores; every [every]th tick of its rows is put into the net's input as the Bench's player puts
it (EntityPolicy: Source.tokens, Source.masks, nothing on its way) and its source actions into the union
(Source.from_source). Only the panel's own bots (panel.json's `panel`) record: no model-written bot enters training.

fit: a copy of a checkpoint fitted to those rows by maximum likelihood under their masks (a row whose action the
masks close is left out), saved as an entity checkpoint like its start, so rs_rl.mix takes it as a kick teacher.

Run: python -m rs_rl.bc record <checkpoint> <task> <out.npz> [--bot baseline] [--every 4] [--master 7]
     python -m rs_rl.bc fit <checkpoint> <out.pt> <rows.npz>... [--epochs 3] [--lr 3e-5]
"""
from __future__ import annotations

import argparse
import logging
import pathlib

import numpy as np
import torch

from . import grade
from .duel import save_whole
from .env import for_task, load_contract
from .unified import EntityPolicy, to_flat

log = logging.getLogger("rs_rl.bc")
CLOSED = -1e3  # a row's log probability below this: an option its masks close (moe.Heads fills a closed option's logit far below)


class Recorder:
    """A player that plays [bot] and keeps every [every]th tick of its rows as the net's (x, mask, union action)."""

    def __init__(self, bot: grade.Player, pol: EntityPolicy, contract: dict, every: int):
        self.bot, self.pol, self.every, self.name = bot, pol, every, bot.name
        self.obs = [(e["name"], tuple(e["shape"])) for e in contract["observation"]]
        self.masks = [(h["name"], int(h["n"])) for h in contract["actions"]["heads"]]
        self.xs, self.ms, self.us = [], [], []

    def __getattr__(self, k):
        return getattr(self.bot, k)

    def act(self, rows, new, obs, masks, tick):
        got = np.asarray(self.bot.act(rows, new, obs, masks, tick))
        if tick % self.every == 0 and len(rows):
            n, o, m, at = len(rows), {}, {}, 0
            for name, shape in self.obs:
                size = int(np.prod(shape))
                o[name], at = obs[:, at:at + size].reshape(n, *shape), at + size
            at = 0
            for name, k in self.masks:
                m[name], at = masks[:, at:at + k].astype(np.int8), at + k
            src = self.pol.src
            self.xs.append(to_flat(src.tokens(o, None)).astype(np.float16))
            self.ms.append(src.masks(m, o).astype(bool))
            self.us.append(src.from_source(got.astype(np.int64), o).astype(np.int16))
        return got


def record(checkpoint: str, task: str, bot: str = "baseline", every: int = 4, master: int = 7, threads: int = 2) -> dict[str, np.ndarray]:
    """[bot]'s rows on [task] (see the module's docstring): x, mask and the union action a row."""
    bench = pathlib.Path(__file__).resolve().parents[1] / "league" / "bench" / task
    panel = {p.name: p for p in grade.panel_of(task, bench / "tests" / "panel", graded=False)}
    if bot not in panel:
        raise ValueError(f"{bot}: not a hand-written panel bot of {task} ({', '.join(panel)})")
    contract = for_task(load_contract(), grade.TASKS[task])
    me = Recorder(panel[bot], EntityPolicy(checkpoint, contract), contract, every)
    seeds, _ = grade.seeds_of(bench / "environment" / "practice" / "seeds.json")
    seeds = dict(seeds) | {"master": master}
    if grade.ARENAS[task].kind == "score":
        grade.play(task, [me], seeds, threads, procs=1)
    else:
        other = next(p for p in grade.panel_of(task, bench / "tests" / "panel", graded=False) if p.name == bot)
        other.name = f"{bot}-other"
        grade.play(task, [other], seeds, threads, against=me, kits=grade.kits_for(task, seeds), procs=1)
    return {"x": np.concatenate(me.xs), "mask": np.concatenate(me.ms), "u": np.concatenate(me.us)}


def fit(checkpoint: str, rows: list[dict[str, np.ndarray]], epochs: int = 3, lr: float = 3e-5, batch: int = 2048,
        device: str = "cpu", seed: int = 0) -> tuple[dict, list[float]]:
    """A copy of [checkpoint] fitted to [rows]' union actions by maximum likelihood (EntityNet.evaluate under each row's
    mask): the checkpoint dict to save, and each epoch's mean negative log likelihood over the rows it kept."""
    from .entity import Entity, actors_of, pad
    from .mix import UNION
    from .unified import BOSS_TASK, DUEL_TASK, load_net, spaces
    ck = torch.load(checkpoint, map_location="cpu", weights_only=True)
    ent = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, *ck.get("union", UNION)))  # the union its rows were put in (EntityPolicy's)
    net = load_net(checkpoint, device, ent)
    most = max(actors_of(ent.widths, r["x"].shape[1]) for r in rows)  # each task's rows laid out for the most actor tokens among them
    x = torch.from_numpy(np.concatenate([pad(r["x"], ent.widths, most) for r in rows]).astype(np.float16))  # float32 a batch at a time
    m = torch.from_numpy(np.concatenate([r["mask"] for r in rows]))
    u = torch.from_numpy(np.concatenate([r["u"] for r in rows]).astype(np.int64))
    with torch.no_grad():  # a row whose action its masks close (a closed option's log probability the masks' floor) cannot be fitted
        ok = torch.cat([(net.evaluate(x[i:i + batch].to(device).float(), m[i:i + batch].to(device), u[i:i + batch].to(device))[0] > CLOSED).cpu()
                        for i in range(0, len(x), batch)])
    at = np.cumsum([0] + [len(r["u"]) for r in rows])
    log.info("rows within their masks: %s", ", ".join(f"{int(ok[at[k]:at[k + 1]].sum())} of {at[k + 1] - at[k]}" for k in range(len(rows))))
    x, m, u = x[ok], m[ok], u[ok]
    net.train()
    params = [p for n, p in net.named_parameters() if not n.startswith("critic")]
    opt = torch.optim.Adam(params, lr=lr)
    g, nll = torch.Generator().manual_seed(seed), []
    for _ in range(epochs):
        order, total = torch.randperm(len(x), generator=g), 0.0
        for i in range(0, len(x), batch):
            j = order[i:i + batch]
            loss = -net.evaluate(x[j].to(device).float(), m[j].to(device), u[j].to(device))[0].mean()
            opt.zero_grad()
            loss.backward()
            opt.step()
            total += float(loss.detach()) * len(j)
        nll.append(total / max(1, len(x)))
        log.info("epoch %d: nll %.4f", len(nll), nll[-1])
    net.eval()
    return ck | {"net": {k: v.cpu() for k, v in net.state_dict().items()}, "bc": {"start": str(checkpoint), "rows": len(x), "nll": nll}}, nll


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    r = sub.add_parser("record")
    r.add_argument("checkpoint"), r.add_argument("task"), r.add_argument("out")
    r.add_argument("--bot", default="baseline"), r.add_argument("--every", type=int, default=4), r.add_argument("--master", type=int, default=7)
    f = sub.add_parser("fit")
    f.add_argument("checkpoint"), f.add_argument("out"), f.add_argument("rows", nargs="+")
    f.add_argument("--epochs", type=int, default=3), f.add_argument("--lr", type=float, default=3e-5), f.add_argument("--device", default="cuda")
    a = ap.parse_args()
    if a.cmd == "record":
        got = record(a.checkpoint, a.task, a.bot, a.every, a.master)
        np.savez(a.out, **got)
        log.info("%s: %d rows", a.task, len(got["u"]))
    else:
        if a.device.startswith("cuda"):  # the context before the rows: on spark's unified memory a process already
            torch.zeros(1, device=a.device)  # holding a few GB of rows is refused one (CUDA_ERROR_OUT_OF_MEMORY)
        ck, _ = fit(a.checkpoint, [dict(np.load(p)) for p in a.rows], a.epochs, a.lr, device=a.device)
        save_whole(ck, pathlib.Path(a.out))


if __name__ == "__main__":
    main()
