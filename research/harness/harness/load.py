"""How many accounts the dev world carries: N accounts travel at once and the world's own tick time is read
(/api/world tickMeanMs, tickWorstMs), with the share of travel answers that say the world ran slower than its tick."""

from __future__ import annotations

import logging
import threading
import time
from typing import Any

from harness import rows
from harness.cli import tick
from harness.session import TUTORIAL_SKIP_S, Restarted, Session

log = logging.getLogger("harness")
SECONDS = 90  # per account count
ROUTE = [(3222, 3218), (3208, 3214), (3235, 3295), (3165, 3305)]  # Lumbridge: courtyard, kitchen, chicken farm, mill


def measure(url: str, counts: list[int], writer: rows.Writer) -> list[dict[str, Any]]:
    out = []
    sessions: list[Session] = []
    for n in counts:
        while len(sessions) < n:
            s = Session(url)
            s.login()
            sessions.append(s)
        time.sleep(TUTORIAL_SKIP_S)
        stop = time.time() + SECONDS
        tally = {"calls": 0, "slow": 0, "errors": 0}
        lock = threading.Lock()

        def walk(s: Session, k: int) -> None:
            s.call("setup", stats={"Agility": 99}, runEnergy=100, x=ROUTE[0][0], y=ROUTE[0][1], z=0)
            i = k
            while time.time() < stop:
                i += 1
                x, y = ROUTE[i % len(ROUTE)]
                try:
                    r = s.call("travel_to", x=x, y=y, z=0)
                except Restarted:
                    continue
                with lock:
                    tally["calls"] += 1
                    tally["slow"] += "slower than its tick" in str(r)
                    tally["errors"] += "error" in r

        threads = [threading.Thread(target=walk, args=(s, k), daemon=True) for k, s in enumerate(sessions)]
        for t in threads:
            t.start()
        samples = []
        while time.time() < stop:
            time.sleep(10)
            samples.append(tick(url))
        for t in threads:
            t.join()
        means = [s.get("tickMeanMs") for s in samples if s.get("tickMeanMs") is not None]
        row = {
            "t": round(time.time()), "source": "load", "accounts": n, "tickMeanMs": round(sum(means) / len(means), 1) if means else None,
            "tickWorstMs": max((s.get("tickWorstMs") or 0 for s in samples), default=None), "calls_per_s": round(tally["calls"] / SECONDS, 2),
            "slow": tally["slow"], "errors": tally["errors"],
        }  # fmt: skip
        writer.write(row)
        log.info("load %s", row)
        out.append(row)
    for s in sessions:
        s.logout()
    return out
