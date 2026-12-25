"""The seat server (R40): every RL-driven bot's step of a tick, a call a checkpoint, on the CPU.

A world with `rl_seats_url` set (platform.rl.Seats) sends, once a tick, every seated bot's row in duel_macro's space
(POST /act, Env.packAll's binary layout: a u32 count N, a u32 length and that much JSON, a list of N {seat, world, policy,
new}, a seat keyed by its world's id and its own; then N rows of float32, the observation's entries in the contract's order and the privileged block; then N rows
of int8 masks) and gets each row's act back as JSON ({"acts": [[...] or null, ...], "ms": ...}) before the tick ends.
A row's `policy` is a key "<kit>:<tier>" (main:novice ... main:champion, and the pure's, tribrid's and NH's): with --wall,
the tiers the live wall stands in each kit, picked as the wall picks them (arena.wall_tiers over its own arena arguments:
its ladder, gate lines, league and tier pool, R34's unengaged order), so a bot fights with whatever stands on the wall;
--policy key=checkpoint adds or overrides one. Rows of one checkpoint go through it in one call. A key nobody loaded
answers null for its rows, and the world fights those with the scripted fighter (Pvp.kt), as it does every row whose
answer has not come by the next tick's start.

The nets play as the wall's champions do (rs_rl.arena: --reaction-delay 1 on a paced world): each click lands on the
tick after the observation it was chosen on, so a net trained under reaction delays reads its last choice as on its
way. A seat's `new` starts that queue over (a new fight).

Live play as training data (--log-dir, rs_rl.livelog): a row whose meta says `log` (its world's rl_log_live, on for the dev world) is
kept with its seat's episode (the observation flat, the privileged block, the mask, the act, the fate of the act before
as the world tells it: policy, start, late, null or scripted), its first row's meta (game, opponent kind, both sides' gear,
tick and clicks) and the checkpoint; POST /end {seat, world, ...outcome} writes it, as does a new fight on the seat (outcome
null), FORGET batches without it, or MAX_STEPS. Written off the request's thread, so a tick's answer never waits on a disk.

A minigame's whole play (R40/R41: a Group Finder place filled by RL, platform.rl.Seats.Play; L9: a person's character its
own AI handed over) comes in the same batch: a row whose meta names its `space` (stealingcreation, fog, castlewars, pit,
bounty, wild) is that space's width, and its policy key is the space's name; --game space=checkpoint serves it (an entity
checkpoint drawing only among the options it was trained with, so a checkpoint widened onto a grown space plays as its
place check saw it), --game space=still the place empty (every head's option 0: the place check's control). Each space's
rows are answered by their own policies, the acts in the batch's order. A world sends a space's rows only to a server
started with its --game (its config's `rl_seats_games`, deploy/config.py), since a row of a space nobody serves refuses
the batch.

The one model (R39): a checkpoint named `model` is rl/league/fight.json's `model` (rs_rl.fight.model) under
--runs, so one value there swaps every server's model; --policy default=<checkpoint> plays every duel row whose key
nothing else serves. With fight.json's model cleared, a game's `model` is its table entry's policy (the specialist) and the
duels' default none (the scripted fighter); a game with no entry there (Fist of Guthix, Castle Wars, the Fight Pit, Bounty
Hunter, the Wilderness: the one model is their only policy) is still served, its rows answered null, so the world's
batches go on and a person's session there ends on a server that plays no policy.

python -m rs_rl.seats --port 7840 --wall "<the wall's rs_rl.arena arguments>" [--policy main:novice=<checkpoint>]
    [--policy default=model] [--game stealingcreation=model] [--game fog=model] [--runs /runs] [--device cpu]
GET /status: the policies, rows and batches answered, the compute's p50/p95/max ms (on a GPU, its memory); each minigame
space's own under `spaces`.

The CPU by default, oneDNN off (as the trainers and the arena run): the nets are small, and on the host's GPU, shared with
the trainers, each checkpoint's call waited its turn: the wall's eleven checkpoints a batch took p50 118 ms, p95 253 ms
(r40-duel-live-2), on two CPU threads with oneDNN on 423 ms (a macro net's call 93 ms), with it off 1.3-2 ms a call.
"""
from __future__ import annotations

import argparse
import json
import logging
import pathlib
import shlex
import threading
import time
from collections import deque
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from types import SimpleNamespace

import numpy as np

from .duel import flat, layout, load_actor
from .env import Layout, for_task, load_contract
from .latency import Reaction
from .livelog import MAX_STEPS, Episode, LiveLog, from_args

log = logging.getLogger("rs_rl.seats")
TASK = "duel_macro_mixed"  # the wall's space (duel_macro): every tier's checkpoint plays it
SPACE = "duel_macro"  # TASK's space: a row whose meta names no space is one of its
DELAY = 1  # a seat's click lands on the tick after its observation (the world applies it at the next tick's end)
FORGET = 600  # batches after which a seat not seen since is dropped (its queue: one choice)
DEFAULT = "default"  # the policy key of every row whose own key nothing serves
MODEL = "model"  # a checkpoint named so: fight.json's one model
GAMES = {"stealingcreation": "sc"}  # a minigame's space: its entry in fight.json's targets


def seat_of(m: dict) -> tuple[int, int]:
    """A row's (or an end's) seat as the server keys it: its world's id and the seat's. Seat ids count from 1 in each
    world, so two worlds on one server share none of their queues or episodes; a row without a world is world 0's."""
    return int(m.get("world") or 0), int(m["seat"])


class Policy:
    """One checkpoint as (obs, mask, the rows' clicks on their way) -> acts: a macro net, or the combat network (an
    entity checkpoint, through rs_rl.unified's mapping), on [device]."""

    def __init__(self, path: pathlib.Path, contract: dict, device: str, trained_only: bool = False):
        import torch
        self.path, self.contract, self.device = path, contract, device
        saved = torch.load(path, map_location="cpu", weights_only=True)  # a release or a world can supply it: tensors and plain data only (R5)
        # an entity checkpoint: the wall's say so; a trainer's pool file (rs_rl.unified: net, config, update) does not
        self.entity = saved.get("arch") == "entity" or ("net" in saved and "config" in saved)
        if self.entity:
            from .unified import entity_policy
            self.net, self.reaction = entity_policy(str(path), contract, device=device, trained_only=trained_only), 0
            return
        net, k = load_actor(saved, layout(contract))
        if k != 1:
            raise ValueError(f"{path} reads {k} ticks of history; a seat feeds one")
        self.net, self.reaction = net.to(device), int(getattr(net, "reaction", 0) or 0)

    def __call__(self, obs: dict, mask: dict, react: Reaction) -> np.ndarray:
        import torch
        if self.entity:  # its own mapping reads the delay and the clicks on their way (rs_rl.arena's champions)
            return self.net(obs, mask, SimpleNamespace(d=react.d, queue=react.queue))
        x, m = flat(self.contract, obs, mask)
        if self.reaction:
            x = np.concatenate([x, react.pending(self.reaction)], 1)
        with torch.no_grad():
            a, _ = self.net.act(torch.from_numpy(x).to(self.device), torch.from_numpy(m).to(self.device))
        return a.cpu().numpy()


class Still:
    """The place empty (R41's place check's control, eval_place's `still`): every head's option 0, nothing, every row."""

    path, entity = "still", False

    def __call__(self, obs: dict, mask: dict, react: Reaction) -> np.ndarray:
        return np.zeros((len(next(iter(mask.values()))), len(mask)), np.int64)


class Seats:
    """The policies by key and each seat's last choice; [step] answers one batch."""

    def __init__(self, policies: dict[str, Policy], contract: dict, live: LiveLog | None = None):
        self.policies, self.contract, self.live = policies, contract, live
        self.episodes: dict[tuple[int, int], Episode] = {}  # a logged seat's fight so far, by (world, seat)
        self.writer = ThreadPoolExecutor(1)  # episodes to disk off the request's thread
        self.lay = Layout(contract)
        self.task = contract.get("task", {}).get("name", TASK)
        self.width = sum(s for _, _, s in self.lay.masks)  # a row's int8 masks
        self.heads = [h["n"] for h in contract["actions"]["heads"]]
        self.queues: dict[tuple[int, int], list[np.ndarray]] = {}
        self.seen: dict[tuple[int, int], int] = {}
        self.batches = self.rows = 0
        self.ms: deque[float] = deque(maxlen=2000)
        self.lock = threading.Lock()

    def unpack(self, body: bytes) -> tuple[list[dict], dict, dict, np.ndarray | None]:
        """A world's batch: its rows' meta, observations, masks and privileged blocks; a body of another space's widths is
        refused."""
        n, k = int.from_bytes(body[:4], "little"), int.from_bytes(body[4:8], "little")
        want = 8 + k + n * (4 * self.lay.floats + sum(s for _, _, s in self.lay.masks))
        if len(body) != want:
            raise ValueError(f"a batch of {n} rows is {len(body)} bytes, {TASK}'s rows make {want}: another space")
        if n == 0:
            return [], {}, {}, None
        meta, obs, priv, mask = self.lay.unpack_all(body)
        return meta, obs, mask, priv

    def arrays(self, f: np.ndarray, m: np.ndarray) -> tuple[dict, dict, np.ndarray]:
        """Rows of this space's float32 (n, floats) and int8 masks (n, width) as its observation entries, masks and
        privileged blocks (a Router's share of a batch)."""
        obs, at = {}, 0
        for name, shape, size in self.lay.obs:
            obs[name] = f[:, at:at + size].reshape(len(f), *shape)
            at += size
        mask, at = {}, 0
        for name, shape, size in self.lay.masks:
            mask[name] = m[:, at:at + size].reshape(len(m), *shape)
            at += size
        return obs, mask, f[:, self.lay.floats - self.lay.priv:]

    def step(self, meta: list[dict], obs: dict, mask: dict, priv: np.ndarray | None = None) -> list[list[int] | None]:
        """Each row's act, its checkpoint's rows in one call; null for a row whose policy is not loaded."""
        t = time.perf_counter()
        out: list[list[int] | None] = [None] * len(meta)
        with self.lock:
            self.batches += 1
            for r, m in enumerate(meta):
                seat = seat_of(m)
                if m.get("new") or seat not in self.queues:
                    self.queues[seat] = []
                    if m.get("new") and seat in self.episodes:
                        self.finish(seat, None)  # a new fight on the seat: the last one's end was never told
                self.seen[seat] = self.batches
            by: dict[int, tuple[Policy, list[int]]] = {}  # by checkpoint: one the wall stands in several kits is one call
            for r, m in enumerate(meta):
                if (pol := self.policies.get(str(m.get("policy")), self.policies.get(DEFAULT))) is not None:
                    by.setdefault(id(pol), (pol, []))[1].append(r)
            for pol, rows in by.values():
                seats = [seat_of(meta[r]) for r in rows]
                react = Reaction(len(rows), self.heads, max(3, DELAY), np.random.default_rng(), fixed=DELAY)
                react.queue = [self.queues[s] for s in seats]
                acts = pol({k: v[rows] for k, v in obs.items()}, {k: v[rows] for k, v in mask.items()}, react)
                for r, s, a in zip(rows, seats, acts):
                    self.queues[s] = [np.asarray(a).copy()]  # its click on its way: the next step reads it
                    out[r] = [int(v) for v in a]
            self.rows += len(meta)
            if self.live is not None:
                self.keep(meta, obs, mask, priv, out)
            for s in [s for s, b in self.seen.items() if self.batches - b > FORGET]:
                self.queues.pop(s, None)
                self.seen.pop(s, None)
                if s in self.episodes:
                    self.finish(s, None)
            self.ms.append(1000 * (time.perf_counter() - t))
        return out

    def keep(self, meta: list[dict], obs: dict, mask: dict, priv: np.ndarray | None, out: list) -> None:
        """The logged rows' steps into their seats' episodes (under the lock)."""
        rows = [r for r, m in enumerate(meta) if m.get("log")]
        if not rows:
            return
        x, mk = flat(self.contract, {k: v[rows] for k, v in obs.items()}, {k: v[rows] for k, v in mask.items()})
        for i, r in enumerate(rows):
            m, seat = meta[r], seat_of(meta[r])
            ep = self.episodes.get(seat)
            if ep is None:
                pol = self.policies.get(str(m.get("policy")))
                head = {k: v for k, v in m.items() if k not in ("did", "log", "new")}
                ep = self.episodes[seat] = Episode(head | {"task": self.task, "checkpoint": str(pol.path) if pol else None,
                                                          "obs_width": int(x.shape[1])})  # x: the observation, then the privileged block
            row = x[i] if priv is None else np.concatenate([x[i], priv[r]])
            ep.step(row, mk[i], out[r], len(self.heads), str(m.get("did", "")))
            if len(ep) >= MAX_STEPS:
                self.finish(seat, None)

    def finish(self, seat: tuple[int, int], outcome: dict | None) -> None:
        """[seat]'s episode written with its [outcome], off this thread (under the lock)."""
        ep = self.episodes.pop(seat, None)
        if ep is not None and self.live is not None:
            self.writer.submit(self.live.write, str(ep.meta.get("game") or "seats"), ep, outcome)

    def end(self, body: dict) -> None:
        """A world's word that [body]'s seat's fight is over (POST /end): its episode written with that outcome."""
        with self.lock:
            self.finish(seat_of(body), {k: v for k, v in body.items() if k not in ("seat", "world")})

    def status(self) -> dict:
        ms = np.asarray(self.ms) if self.ms else np.zeros(1)
        out = {"policies": {k: str(p.path) for k, p in self.policies.items()}, "batches": self.batches, "rows": self.rows,
               "seats": len(self.queues), "p50_ms": round(float(np.percentile(ms, 50)), 2),
               "p95_ms": round(float(np.percentile(ms, 95)), 2), "max_ms": round(float(ms.max()), 2)}
        try:
            import torch
            if torch.cuda.is_available():
                out["gpu_allocated_mb"] = round(torch.cuda.memory_allocated() / 2 ** 20, 1)
                out["gpu_reserved_mb"] = round(torch.cuda.memory_reserved() / 2 ** 20, 1)
        except ImportError:
            pass
        return out


class Router:
    """A world's batch over several spaces: each row's space is its meta's `space` (duel_macro's without one) and its
    width that space's (Env.packAll's layout, the rows in the batch's order); each space's rows are answered by its own
    Seats in one call, the acts back in the batch's order. A row of a space nobody serves refuses the batch."""

    def __init__(self, spaces: dict[str, Seats]):
        self.spaces = spaces

    def split(self, body: bytes) -> tuple[int, list[tuple[Seats, list[int], tuple]]]:
        """The batch's row count, and each space's rows: its Seats, the rows' places in the batch, their (meta, obs,
        mask, privileged)."""
        n, k = int.from_bytes(body[:4], "little"), int.from_bytes(body[4:8], "little")
        meta = json.loads(body[8:8 + k]) if n else []
        try:
            of = [self.spaces[m.get("space") or SPACE] for m in meta]
        except KeyError as e:
            raise ValueError(f"a row of space {e} nobody serves (--game)") from None
        floats, widths = [s.lay.floats for s in of], [s.width for s in of]
        if len(body) != 8 + k + 4 * sum(floats) + sum(widths):
            raise ValueError(f"a batch of {n} rows is {len(body)} bytes, its spaces' rows make {8 + k + 4 * sum(floats) + sum(widths)}")
        f_at = np.cumsum([8 + k] + [4 * x for x in floats])
        m_at = np.cumsum([int(f_at[-1])] + widths)
        out = []
        for seats in dict.fromkeys(of):
            rows = [r for r in range(n) if of[r] is seats]
            f = np.stack([np.frombuffer(body, "<f4", floats[r], int(f_at[r])) for r in rows])
            m = np.stack([np.frombuffer(body, np.int8, widths[r], int(m_at[r])) for r in rows])
            obs, mask, priv = seats.arrays(f, m)
            out.append((seats, rows, ([meta[r] for r in rows], obs, mask, priv)))
        return n, out

    def act(self, body: bytes) -> list[list[int] | None]:
        n, parts = self.split(body)
        out: list[list[int] | None] = [None] * n
        for seats, rows, batch in parts:
            for r, a in zip(rows, seats.step(*batch)):
                out[r] = a
        return out

    def end(self, body: dict) -> None:
        """A seat's end (POST /end) to the space whose episode it is."""
        for seats in self.spaces.values():
            if seat_of(body) in seats.episodes:
                seats.end(body)

    def status(self) -> dict:
        """The duels' status as it always was, each other space's under `spaces`."""
        out = self.spaces[SPACE].status() if SPACE in self.spaces else {}
        out["spaces"] = {k: s.status() for k, s in self.spaces.items() if k != SPACE}
        return out


MAX_BODY = 16 << 20


def handler(seats: Router) -> type[BaseHTTPRequestHandler]:
    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"  # one connection a world, kept open from tick to tick
        disable_nagle_algorithm = True  # the headers and the body are two writes: Nagle held the body for the client's delayed ACK

        def reply(self, code: int, out: dict) -> None:
            body = json.dumps(out, separators=(",", ":")).encode()
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self) -> None:  # noqa: N802
            if self.path == "/status":
                return self.reply(200, seats.status())
            self.reply(404, {"error": "GET /status"})

        def do_POST(self) -> None:  # noqa: N802
            n = int(self.headers.get("Content-Length") or 0)
            if not 0 <= n <= MAX_BODY:  # a tick's batch is kilobytes; a negative length read until the peer hung up
                return self.reply(413, {"error": "too big"})
            body = self.rfile.read(n)
            if self.path == "/end":
                try:
                    seats.end(json.loads(body))
                except (ValueError, KeyError, TypeError) as e:
                    return self.reply(400, {"error": str(e)})
                return self.reply(200, {})
            if self.path != "/act":
                return self.reply(404, {"error": "POST /act or /end"})
            t = time.perf_counter()
            try:
                acts = seats.act(body)
            except (ValueError, KeyError) as e:
                return self.reply(400, {"error": str(e)})
            self.reply(200, {"acts": acts, "ms": round(1000 * (time.perf_counter() - t), 2)})

        def log_message(self, *a) -> None:
            pass
    return Handler


def wall(argv: str) -> dict[str, pathlib.Path]:
    """The wall's tiers as policy keys "<kit>:<tier>" to checkpoint files, from the wall's own arena arguments [argv]
    (arena.wall_tiers). A tier the wall leaves empty (as pure's Expert once was) is played by the nearest standing tier
    under it, else over it, so every competence of a kit has a policy and none fights above its tier's neighbours."""
    from . import arena
    out = {}
    for kit, paths in arena.wall_tiers(arena.parser().parse_args(shlex.split(argv))).items():
        for i, tier in enumerate(arena.TIERS):
            near = sorted((j for j, p in enumerate(paths) if p), key=lambda j: (j > i, abs(j - i)))
            if near:
                out[f"{kit}:{tier.lower()}"] = paths[near[0]]
                log.info("wall %s:%s %s%s", kit, tier.lower(), paths[near[0]], "" if near[0] == i else f" (the wall's {arena.TIERS[near[0]]}: none stands at {tier})")
    return out


def policies(keys: dict[str, pathlib.Path], contract: dict, device: str) -> dict[str, Policy]:
    """Each key's checkpoint, a file loaded once however many keys play it."""
    loaded: dict[pathlib.Path, Policy] = {}
    out = {}
    for key, path in keys.items():
        if path not in loaded:
            loaded[path] = Policy(path, contract, device)
        out[key] = loaded[path]
        log.info("policy %s: %s (%s)", key, path, "entity" if out[key].entity else "macro")
    return out


def game_contract(full: dict, space: str) -> dict:
    """The contract as a minigame's space's rows read it (its task's: the first task of that space)."""
    task = next((t["name"] for t in full["tasks"] if t.get("space") == space), None)
    if task is None:
        raise SystemExit(f"--game {space}: no task of the contract plays that space")
    return for_task(full, task)


def game_policy(full: dict, space: str, path: pathlib.Path, device: str) -> Policy | Still:
    """--game's policy: the place empty, or the checkpoint drawing only among the options it was trained with."""
    if str(path) == "still":
        return Still()
    pol = Policy(path, game_contract(full, space), device, trained_only=True)
    log.info("game %s: %s (%s)", space, path, "entity" if pol.entity else "macro")
    return pol


def game_seats(full: dict, space: str, path: pathlib.Path | None, device: str, live: LiveLog | None = None) -> Seats:
    """--game's space as served: its policy under the space's name; with no checkpoint (`model` cleared and no specialist
    of its own) no policy, its rows read by the space's widths and answered null."""
    contract = game_contract(full, space)
    return Seats({space: game_policy(full, space, path, device)} if path is not None else {}, contract, live)


def pairs(given: list[str]) -> dict[str, pathlib.Path]:
    """--policy key=checkpoint."""
    out = {}
    for pair in given:
        key, _, path = pair.partition("=")
        if not key or not path:
            raise SystemExit(f"--policy {pair!r}: key=checkpoint")
        out[key] = pathlib.Path(path)
    return out


def named(path: pathlib.Path, runs: pathlib.Path, space: str | None = None, live: pathlib.Path | None = None) -> pathlib.Path | None:
    """A checkpoint argument's file: [path] itself, or for `model` fight.json's one model under [runs]; with none set, a
    game [space]'s table entry's policy (its specialist), and nothing for a duel's key."""
    from . import fight
    if str(path) != MODEL:
        return path
    live = live or fight.LIVE
    name = fight.model(live) or (fight.targets(live).get(GAMES.get(space or ""), {}).get("policy") if space else None)
    return fight.checkpoint(runs, name) if name else None


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--port", type=int, default=7840)
    ap.add_argument("--wall", default=None, help="the wall's rs_rl.arena arguments (as its container runs them, its run at --run-dir): "
                    "its tiers by kit, <kit>:<tier>, picked as the wall picks them")
    ap.add_argument("--policy", action="append", default=[], help="key=checkpoint: a row's policy key and the file it plays (over --wall's)")
    ap.add_argument("--game", action="append", default=[], help="space=checkpoint: a minigame's whole play in its space "
                    "(stealingcreation=/runs/r21-sc-s1/pool/u650.pt), or space=still: the place empty")
    ap.add_argument("--runs", default="/runs", help="the RL runs' folder, where `model` (fight.json's one model) is found")
    ap.add_argument("--device", default="cpu", help="cpu, or cuda (a GPU nobody else is using)")
    ap.add_argument("--mem-cap-gb", type=float, default=4.0, help="the GPU memory this process may take (unified memory: the host's RAM)")
    ap.add_argument("--log-dir", default=None, help="live play's episodes for training (rs_rl.livelog), of the rows a world marks `log`; "
                    "off without it (rl-runs/live)")
    ap.add_argument("--log-cap-gb", type=float, default=20.0, help="the log folder's cap: the oldest episodes go first past it")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s")
    import torch
    torch.set_num_threads(2)
    torch.backends.mkldnn.enabled = False  # oneDNN costs this host's CPU about 1 ms a linear (duel.main)
    device = args.device if args.device != "cuda" or torch.cuda.is_available() else "cpu"
    if device.startswith("cuda"):
        torch.cuda.set_per_process_memory_fraction(min(1.0, args.mem_cap_gb * 2 ** 30 / torch.cuda.get_device_properties(0).total_memory))
    full = load_contract()
    contract = for_task(full, TASK)
    live = from_args(args.log_dir, args.log_cap_gb)
    runs = pathlib.Path(args.runs)
    keys = {k: p for k, v in pairs(args.policy).items() if (p := named(v, runs)) is not None}
    spaces = {SPACE: Seats(policies((wall(args.wall) if args.wall else {}) | keys, contract, device), contract, live)}
    for space, path in pairs(args.game).items():
        spaces[space] = game_seats(full, space, named(path, runs, space), device, live)
    log.info("seats on :%d, %s, policies %s", args.port, device, ", ".join(f"{k}: {', '.join(s.policies) or 'none'}" for k, s in spaces.items()))
    ThreadingHTTPServer(("0.0.0.0", args.port), handler(Router(spaces))).serve_forever()


if __name__ == "__main__":
    main()
