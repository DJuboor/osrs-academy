"""A comparison's arms head to head against its baseline arm in the kernel (the Arena's Training).

    python -m rs_rl.compare <comparison> [--root DIR] [--pairs 2048] [--every 5000000] [--limit N] [--nets FILE]

The comparison is a row of rl/experiments.jsonl with `arms` (rs_rl.board.records says how its arms are found). Every
seed of every other arm plays the baseline's seed of the same number (cycled where the baseline has fewer):

  equal clock    the arm's final checkpoint against the baseline's final (both spent the same box)
  equal samples  the arm's checkpoint at each multiple of --every own samples (its marks.jsonl) against the baseline's
                 at the same mark; a mark the baseline never reached is saved, not scored

A matchup is the 11-28 three-way comparison's method (rl-meas/r11/r11-arms/h2h.py, as R16's scratch ran it): duel_macro
in the kernel, kits drawn, every fighter under the arms' reaction model (the baseline's start record: reaction_ms and
its jitter), each pair's first fight only, the arm on side 0 in half the pairs and on side 1 in the other half; a win
1, a draw 0.5; the share's 95% interval normal over the fights. The same fights give each side's behaviour measures:
eats chosen at 80% hitpoints or more, hitpoints of healing wasted a fight, specials at a target above 80%, ticks
attacking, each head's entropy. A matchup's generators come from its two checkpoints' names, so a rerun of one gives
its fights again.

Writes rl-runs/<comparison>/compare.json after every matchup (the record, the protocol, what was planned and the saved
marks, the matchups played) and starts where it stopped; rs_rl.board reads it into the Arena's summary. On the worlds'
host in the trainers' image (rl/kernel built, the GPU); --limit keeps a call short. --nets: a file whose Arm(cfg) builds
the checkpoints whose config names an `arch` (the 11-28 comparison's throwaway ego and flat nets, not in the tree:
rl-meas/r11/r11-arms/arms.py).
"""
from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import logging
import os
import pathlib
import sys
import time

from .board import lines, records, seedless, start_records

log = logging.getLogger("rs_rl.compare")
EVERY = 5_000_000
LIVE = 600  # seconds: a run whose metrics moved this recently is still training


# ---- what is played ----
def arms_of(root: pathlib.Path) -> tuple[dict[str, dict], dict[str, dict]]:
    """Every run's start record, and the runs grouped as arms ({name: {"runs", "change", "baseline"}}) as rs_rl.board
    groups them (its --arm, else its name without the seed suffix)."""
    runs, arms = {}, {}
    for d in sorted(root.iterdir()):
        if d.is_dir() and (d / "metrics.jsonl").is_file() and any((d / f).is_file() for f in ("manifest.json", "manifest.jsonl")):
            args = start_records(d)[0]
            runs[d.name] = args
            a = arms.setdefault(str(args.get("arm") or seedless(d.name)), {"runs": [], "change": args.get("change"), "baseline": args.get("baseline")})
            a["runs"].append(d.name)
    return runs, arms


def checkpoints(d: pathlib.Path) -> dict[int, pathlib.Path]:
    return {int(p.stem[1:]): p for p in (d / "checkpoints").glob("u*.pt") if p.stem[1:].isdigit()}


def clocks(d: pathlib.Path, us: set[int]) -> dict[int, tuple[float, float | None]]:
    """Own samples and the trainer's clock at these updates (a resumed trainer's later row counts)."""
    out = {}
    for r in lines(d / "metrics.jsonl"):
        if r.get("update") in us:
            out[r["update"]] = (r.get("samples_total") or 0, r.get("clock_used"))
    return out


def saved_marks(d: pathlib.Path, every: int) -> dict[int, int]:
    """{mark in own samples: update} of the run's checkpoints saved at multiples of [every] (marks.jsonl: a mark is in
    billions of own samples)."""
    ck, out = checkpoints(d), {}
    if (d / "marks.jsonl").is_file():
        for m in lines(d / "marks.jsonl"):
            at = round(m["mark"] * 1e9)
            if at % every == 0 and m["update"] in ck:
                out[at] = m["update"]
    return out


def plan(rec: dict, root: pathlib.Path, every: int = EVERY, now: float | None = None) -> tuple[list[dict], list[dict]]:
    """The matchups of a comparison, equal clock first, and every saved mark of its arms (scored or not)."""
    base = next(a for a in rec["arms"] if a["name"] == rec["baseline"])
    now = time.time() if now is None else now
    point = {}

    def at(run: str, u: int) -> dict:
        if (run, u) not in point:
            x, t = clocks(root / run, {u}).get(u, (None, None))
            point[(run, u)] = {"run": run, "u": u, "x": x, "t": t, "path": str(root / run / "checkpoints" / f"u{u:05d}.pt")}
        return point[(run, u)]

    clock, marks, saved = [], [], []
    for a in rec["arms"]:
        if a is base:
            continue
        for k, run in enumerate(a["runs"]):
            brun = base["runs"][k % len(base["runs"])]
            mine, theirs = checkpoints(root / run), checkpoints(root / brun)
            if not mine or not theirs or any(now - (root / r / "metrics.jsonl").stat().st_mtime < LIVE for r in (run, brun)):
                continue  # a run still training has no final checkpoint yet: a later call plays it
            clock.append({"kind": "clock", "mark": None, "arm": a["name"], **at(run, max(mine)), "vs": {"arm": base["name"], **at(brun, max(theirs))}})
            bm = saved_marks(root / brun, every)
            for mark, u in sorted(saved_marks(root / run, every).items()):
                saved.append({"arm": a["name"], "run": run, "mark": mark, **{k: v for k, v in at(run, u).items() if k in ("u", "x", "t")}})
                if mark in bm:
                    marks.append({"kind": "samples", "mark": mark, "arm": a["name"], **at(run, u), "vs": {"arm": base["name"], **at(brun, bm[mark])}})
    out = clock + sorted(marks, key=lambda m: (m["mark"], m["arm"], m["run"]))
    for m in out:
        m["key"] = f"{m['run']}@u{m['u']}:{m['vs']['run']}@u{m['vs']['u']}"
    return out, saved


def seed_of(key: str) -> int:
    return int(hashlib.sha256(key.encode()).hexdigest()[:8], 16) % (2 ** 31 - 1)


def write(path: pathlib.Path, doc: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".json.tmp")
    tmp.write_text(json.dumps(doc, indent=1, default=str) + "\n")
    os.replace(tmp, path)


def score(rec: dict, root: pathlib.Path, protocol: dict, play, limit: int = 0, every: int = EVERY) -> dict:
    """Plays what compare.json does not hold yet, writing it after each matchup. [play](matchup, protocol, seed) -> its
    result: {fights, share, ci, wins, draws, losses, ticks, unfinished, proxies: {a, b}}."""
    out = root / rec["id"] / "compare.json"
    todo, saved = plan(rec, root, every)
    doc = {"comparison": rec["id"], "record": rec, "protocol": protocol, "matches": []}
    if out.is_file():
        old = json.loads(out.read_text())
        if old.get("protocol") != protocol:
            raise SystemExit(f"{out} was played under another protocol ({old.get('protocol')}): move it aside to start again")
        doc["matches"] = old.get("matches") or []
    done = {m["key"] for m in doc["matches"]}
    doc |= {"planned": len(todo), "saved": saved}
    played = 0
    for m in todo:
        if m["key"] in done:
            continue
        if limit and played >= limit:
            break
        t0 = time.time()
        r = play(m, protocol, seed_of(m["key"]))
        doc["matches"].append({k: v for k, v in m.items() if k != "path"} | {"vs": {k: v for k, v in m["vs"].items() if k != "path"}} | r)
        doc["time"] = round(time.time())
        write(out, doc)
        played += 1
        log.info("%s %s: %.3f [%.3f, %.3f] over %d fights, %.0f s (%d of %d)", m["kind"], m["key"], r["share"], *r["ci"], r["fights"], time.time() - t0, len(doc["matches"]), len(todo))
    write(out, doc)
    return doc


# ---- a matchup in the kernel ----
class Kernel:
    """The kernel, the space and the nets: built once a call (torch, the kernel's library and the GPU are needed here
    and nowhere above)."""

    def __init__(self, protocol: dict, threads: int, device: str, nets: str | None):
        import torch

        from .entity import SIZES, Entity
        from .env import for_task, load_contract
        from .fast import Table, Wire
        from .unified import spaces
        torch.backends.mkldnn.enabled = False
        torch.distributions.Distribution.set_default_validate_args(False)
        self.torch, self.dev, self.threads, self.nets_file = torch, torch.device(device), threads, nets
        self.full = load_contract()
        contract = for_task(self.full, protocol["task"])
        names = (protocol["task"], "boss_pvm1", "jad")  # the trainer's space, widened by the protocol's union
        self.ent = Entity(spaces(self.full, *names, *[u for u in protocol.get("union", ()) if u not in names]))
        src = self.ent.sources[contract["task"]["space"]]
        self.wire, self.to_source = Wire(src, self.dev), Table(lambda u: src.to_source(u, {}, settle=False), SIZES, self.dev)
        self.heads = len(contract["actions"]["heads"])
        self.cache: dict = {}

    def net(self, path: str):
        if path not in self.cache:
            from .moe import build
            from .unified import grown
            ck = self.torch.load(path, map_location="cpu", weights_only=False)
            if ck["config"].get("arch") in ("ego", "flat"):  # the 11-28 throwaway's nets
                net, sd = self.legacy().Arm(ck["config"]), ck["net"]
            else:
                sd, cfg = grown(ck, self.ent)
                net = build(cfg)
            net.load_state_dict(sd, strict=False)
            while len(self.cache) >= 4:  # a matchup's two, and the baseline's next ones
                self.cache.pop(next(iter(self.cache)))
            self.cache[path] = net.to(self.dev).eval()
        return self.cache[path]

    def legacy(self):
        if not self.nets_file:
            raise SystemExit("a checkpoint of the 11-28 throwaway's nets: pass --nets <its arms.py>")
        spec = importlib.util.spec_from_file_location("rs_rl.arms", self.nets_file)
        mod = importlib.util.module_from_spec(spec)
        sys.modules["rs_rl.arms"] = mod
        spec.loader.exec_module(mod)
        return mod

    def act(self, net, x, m):
        """The union actions and each head's entropy of a net's forward."""
        from .fast import policy
        if hasattr(net, "pol"):  # the throwaway's interface
            u, _, ents = net.pol(x, m)[:3]
            return u, ents
        u, _, ents, _ = policy(net, self.wire, x, m)
        return u, ents

    def __call__(self, m: dict, protocol: dict, seed: int) -> dict:
        import numpy as np
        torch = self.torch
        from .entity import CAP, SIZES
        from .fast import Reactions
        from .kernel import KernelDuelEnv
        from .latency import Latency
        from .unified import NAMES
        nets = {"a": self.net(m["path"]), "b": self.net(m["vs"]["path"])}
        pairs, n, dev = protocol["pairs"], 2 * protocol["pairs"], self.dev
        torch.manual_seed(seed)
        env = KernelDuelEnv(n, protocol["task"], self.full, {"engage": True, "attack_speed": protocol["attack_speed"]}, threads=self.threads)
        env.reset(seed=seed)
        rng = np.random.default_rng(seed + 7)
        lat = Latency(inference_ms=protocol["reaction_ms"], tick_ms=600.0, jitter=protocol["jitter"])
        side_a = np.arange(pairs) % 2
        a_rows, b_rows = 2 * np.arange(pairs) + side_a, 2 * np.arange(pairs) + 1 - side_a
        d = np.array([min(lat.sample(rng), CAP) for _ in range(n)], np.int64)
        react = Reactions(n, self.heads, dev)
        prev_done, live = np.zeros(n, bool), np.ones(pairs, bool)
        result, ticks = np.full(pairs, np.nan), np.zeros(pairs, np.int64)
        rows = {"a": torch.from_numpy(a_rows).to(dev), "b": torch.from_numpy(b_rows).to(dev)}
        keys = ("rows", "eats", "eats_high", "wasted", "specs", "specs_high", "attacking")
        px = {s: {k: torch.zeros((), device=dev, dtype=torch.float64) for k in keys} for s in "ab"}
        esum = {s: torch.zeros(len(SIZES), device=dev, dtype=torch.float64) for s in "ab"}
        with torch.no_grad():
            for t in range(1200):
                raw, mask = torch.from_numpy(env.rows).to(dev), torch.from_numpy(env.masks).to(dev)
                dt, done = torch.from_numpy(d).to(dev), torch.from_numpy(prev_done).to(dev)
                held = react.held(dt)
                union = torch.zeros((n, len(SIZES)), dtype=torch.long, device=dev)
                ents = {}
                for s in "ab":
                    r = rows[s]
                    x, mk = self.wire.flat(raw[r], dt[r], held[r], react.uni[r]), self.wire.mask(mask[r])
                    with torch.autocast(dev.type, dtype=torch.bfloat16, enabled=dev.type == "cuda"):
                        union[r], ents[s] = self.act(nets[s], x, mk)
                sent_src = self.to_source(self.wire.settle(union))
                fighting = torch.from_numpy(np.repeat(live, 2) & ~prev_done).to(dev)
                for s in "ab":  # the side's own decisions, in fights still counted (h2h.py's columns of duel_macro)
                    r = rows[s]
                    keep, o, c, v = fighting[r], raw[r], sent_src[r], px[s]
                    heal = 20.0 * (c[:, 4] == 1) + 18.0 * (c[:, 5] == 1)
                    eat = (heal > 0) & keep
                    spec = (c[:, 0] == 3) & (c[:, 1] >= 2) & keep
                    v["rows"] += keep.sum()
                    v["eats"] += eat.sum()
                    v["eats_high"] += (eat & (o[:, 0] >= 0.8 * o[:, 1])).sum()
                    v["wasted"] += ((heal - (o[:, 1] - o[:, 0]) * 99.0).clamp(min=0) * eat).sum()
                    v["specs"] += spec.sum()
                    v["specs_high"] += (spec & (o[:, 316] > 0.8)).sum()
                    v["attacking"] += (o[:, 9] * keep).sum()
                    if ents[s] is not None:
                        esum[s] += (ents[s].double() * keep[:, None]).sum(0)
                sent = react.land(sent_src, union, dt)
                sent[:, 0].masked_fill_(done, -1)
                react.made.masked_fill_(done, 0)
                for row in np.flatnonzero(prev_done):
                    d[row] = min(lat.sample(rng), CAP)
                env.tick(np.ascontiguousarray(sent.to(torch.int32).cpu().numpy()))
                ended = (env.term | env.trunc).astype(bool)
                won = env.info[:, 2] > 0
                for p in np.flatnonzero(live & ended[0::2]):
                    result[p] = 1.0 if won[a_rows[p]] else 0.0 if won[b_rows[p]] else 0.5
                    ticks[p] = t + 1
                    live[p] = False
                prev_done = ended
                if not live.any():
                    break
        env.close()
        s = result[~np.isnan(result)]
        share, half = float(s.mean()), float(1.96 * s.std(ddof=1) / np.sqrt(len(s)))
        out = {"fights": len(s), "unfinished": int(live.sum()), "share": round(share, 4), "ci": [round(share - half, 4), round(share + half, 4)],
               "wins": int((s == 1).sum()), "draws": int((s == 0.5).sum()), "losses": int((s == 0).sum()), "ticks": round(float(ticks[~np.isnan(result)].mean()), 1), "proxies": {}}
        for side in "ab":
            v = {k: float(x) for k, x in px[side].items()}
            out["proxies"][side] = {"eats_a_fight": round(v["eats"] / len(s), 2), "eats_at_80": round(v["eats_high"] / max(v["eats"], 1), 4),
                                    "hp_wasted_a_fight": round(v["wasted"] / len(s), 2), "specs_a_fight": round(v["specs"] / len(s), 2),
                                    "specs_at_80": round(v["specs_high"] / max(v["specs"], 1), 4), "attack_uptime": round(v["attacking"] / max(v["rows"], 1), 4),
                                    "entropy": {NAMES[h]: round(float(esum[side][h]) / max(v["rows"], 1), 4) for h in range(len(SIZES)) if float(esum[side][h]) > 0}}
        return out


def protocol_of(rec: dict, runs: dict[str, dict], pairs: int, every: int) -> dict:
    """What every matchup of a comparison holds fixed, from its baseline's start record."""
    args = runs[next(a for a in rec["arms"] if a["name"] == rec["baseline"])["runs"][0]]
    if not args.get("duel_kernel"):
        raise SystemExit(f"{rec['id']}: its baseline did not train duels in the kernel; this plays kernel duels only")
    return {"pairs": pairs, "every": every, "task": args.get("duel_task") or "duel_macro_mixed", "attack_speed": float((args.get("attack_speeds") or [2.0])[0]),
            "reaction_ms": float(args.get("reaction_ms") or 800.0), "jitter": float(args.get("reaction_jitter") or 0.35)}


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("comparison", help="its id in rl/experiments.jsonl")
    ap.add_argument("--root", default=str(pathlib.Path(os.environ.get("ACADEMY_REMOTE", pathlib.Path.home() / "osrs-academy")) / "rl-runs"))
    ap.add_argument("--pairs", type=int, default=2048, help="fights a matchup (each pair's first)")
    ap.add_argument("--every", type=int, default=EVERY, help="score the marks at multiples of this many own samples")
    ap.add_argument("--limit", type=int, default=0, help="play at most this many matchups this call (0: all)")
    ap.add_argument("--threads", type=int, default=20, help="the kernel's")
    ap.add_argument("--device", default="cuda")
    ap.add_argument("--nets", help="a file whose Arm(cfg) builds a checkpoint whose config names an `arch`")
    ap.add_argument("--plan", action="store_true", help="print the matchups and play none")
    a = ap.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    root = pathlib.Path(a.root)
    runs, arms = arms_of(root)
    for name, arm in arms.items():  # the comparison's arm entries take their runs from here
        arm["name"] = name
    recs = {r["id"]: r for r in records(list(lines(pathlib.Path(__file__).resolve().parent.parent / "experiments.jsonl")), arms)}
    if a.comparison not in recs:
        raise SystemExit(f"no comparison {a.comparison} with runs (rl/experiments.jsonl's rows with arms: {', '.join(recs) or 'none'})")
    rec = recs[a.comparison]
    for x in rec["arms"]:
        x["runs"] = sorted(arms[x["name"]]["runs"])
    if a.plan:
        todo, saved = plan(rec, root, a.every)
        for m in todo:
            print(m["kind"], m["mark"] or "", m["key"])
        print(f"{len(todo)} matchups, {len(saved)} saved marks")
        return
    protocol = protocol_of(rec, runs, a.pairs, a.every)
    score(rec, root, protocol, Kernel(protocol, a.threads, a.device, a.nets), a.limit, a.every)


if __name__ == "__main__":
    main()
