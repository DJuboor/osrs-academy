# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A Bench trading session to watch: its bot replayed on one public practice seed, its net worth each game hour and
every trade it made (the site's /bench/economy page).

A scored session keeps only each private seed's end (its score, net worth and trade count); its bot is kept (the trial's
bot.py) and a seed's market is the seed's own, so the bot on a seed again is what it did there. The practice seeds are
the public ones the session itself could play: a private seed's market laid out would be the season's answer key.

    python -m rs_rl.tradetrace --jobs J --board web/league.json --bench league/bench --out DIR   each of the board's, DIR/<job>.json
"""
from __future__ import annotations

import argparse
import json
import logging
import pathlib
from typing import Any

from .market import GE
from .trading import TASKS, YOU, World, said

log = logging.getLogger("rs_rl.tradetrace")
SEED = 0  # the practice seed every session is watched on, so two sessions are seen in the same market


def trace(task: str, player: Any, master: int, j: int = SEED) -> dict:
    """[player] (rs_rl.grade's Player) alone on seed [j] of [master]: its net worth at the start of each game hour and at
    the end ([hour, coins]; a sourcing run also the coins it is down from its start, "spent", which its cost is counted
    from: its trades alone miss what it alchemises and sells to shops), its trades ([minute, "buy" or "sell", item,
    amount, price, the other side: "bots" or "player"]) and the seed's end as the grader counts it, with its line
    (trading.said)."""
    w = World(task, master, j)
    m, hours, spent, trades, seen, new = w.m, [], [], [], len(w.m.trades), [j]
    down = lambda: w.coins0 - m.holdings(YOU)[0]  # noqa: E731
    while not w.over:
        if (m.now - w.start) % GE.HOUR == 0:
            hours.append([(m.now - w.start) // GE.HOUR, w.worth()])
            spent.append([(m.now - w.start) // GE.HOUR, down()])
        w.apply(player.decide([j], new, [w.view()])[0])
        new = []
        w.advance()
        for t in m.trades[seen:]:
            if YOU in (t.seller, t.buyer):
                sell = t.seller == YOU
                other = t.buyer_bot if sell else t.seller_bot
                trades.append([round((t.time - w.start) / 60_000, 1), "sell" if sell else "buy", m.items[t.item].name, t.amount, t.price,
                               "bots" if other else "player"])
        seen = len(m.trades)
    hours.append([round((m.now - w.start) / GE.HOUR, 2), w.worth()])
    spent.append([round((m.now - w.start) / GE.HOUR, 2), down()])
    fact = w.fact()
    one = {"score": [fact["score"]], "return": [fact["score"]]}  # trading.said reads a measure's first figure
    if task == "source":
        one |= {"filled": [fact["filled"]], "cost_vs_ask": [fact["cost"] / fact["reference"]]}
    return {"task": task, "seed": j, "days": TASKS[task].days, "worth": hours, "trades": trades, "fact": fact, "said": said(task, one),
            **({"spent": spent} if task == "source" else {})}


def main() -> None:
    from . import grade as g
    from .benchtrace import board_jobs
    from .leagueboard import sessions
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--jobs", type=pathlib.Path, required=True, help="the Bench's Harbor jobs")
    ap.add_argument("--board", type=pathlib.Path, required=True, help="the board (web/league.json): its sessions are the ones traced")
    ap.add_argument("--bench", type=pathlib.Path, required=True, help="the Bench's tasks (each trading task's environment/practice/seeds.json)")
    ap.add_argument("--out", type=pathlib.Path, required=True, help="the folder of traces, one <job>.json a session (one there already is kept)")
    ap.add_argument("--user", default="nobody", help="the user a bot runs as, where this process may switch to it")
    a = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    a.out.mkdir(parents=True, exist_ok=True)
    shown = board_jobs(json.loads(a.board.read_text()))
    for (_, task), ss in sorted(sessions(a.jobs).items()):
        if task not in TASKS:
            continue
        seeds, _ = g.seeds_of(a.bench / task / "environment" / "practice" / "seeds.json")
        for s in ss:
            out = a.out / f"{s['job']}.json"
            if s["job"] not in shown or out.exists() or not s["bot"].is_file():
                continue
            player = g.Sandboxed(s["name"], s["bot"], task, user=a.user)
            try:
                got = trace(task, player, int(seeds["master"]))
            finally:
                player.close()
            if player.failed:
                log.info("%s: %s", s["job"], player.failed)
                continue
            out.write_text(json.dumps({"job": s["job"], "model": s["model"], "effort": s["effort"], **got}, separators=(",", ":")) + "\n")
            log.info("%s: %s, %d trades", s["job"], got["said"], len(got["trades"]))


if __name__ == "__main__":
    main()
