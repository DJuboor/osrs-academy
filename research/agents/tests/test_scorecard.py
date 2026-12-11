"""The account scorecard: its parts from the trajectory and the game, and the weighted headline."""

from __future__ import annotations

import json
from pathlib import Path

from agent.resident import scorecard


def write(path: Path, rows: list[dict]) -> Path:
    path.write_text("".join(json.dumps(r) + "\n" for r in rows))
    return path


def test_events_count_ge_buys_that_served_deaths_and_alt_deliveries(tmp_path: Path):
    # Given a trajectory: two GE buys (one later worn, one never used), a death that cost 20k, an alt's delivery
    traj = write(
        tmp_path / "trajectory.jsonl",
        [
            {
                "t": 10,
                "kind": "tool",
                "name": "ge_offer",
                "args": {"side": "buy", "item": "Rune boots", "quantity": 1, "price": 8000},
                "result": "{}",
            },
            {
                "t": 11,
                "kind": "tool",
                "name": "ge_offer",
                "args": {"side": "buy", "item": "Feather", "quantity": 100, "price": 3},
                "result": "{}",
            },
            {
                "t": 12,
                "kind": "tool",
                "name": "ge_offer",
                "args": {"side": "buy", "item": "Shark", "quantity": 9, "price": 900},
                "result": "error: no coins",
            },
            {
                "t": 20,
                "kind": "tool",
                "name": "equip",
                "args": {"items": ["Rune boots"]},
                "result": "Rune boots: worn",
            },
            {"t": 30, "kind": "death_cost", "value": 20000},
            {
                "t": 40,
                "kind": "tool",
                "name": "alt_give",
                "args": {},
                "result": "ok: tim miner1 gave you Iron ore x100, worth 9,000 gp",
            },
        ],
    )
    ev = scorecard.events([traj], since=0)
    # Then the refused offer is not a buy, the boots served and the feathers did not
    assert [(b["item"], b["served"]) for b in ev.buys] == [("rune boots", True), ("feather", False)]
    assert ev.death_costs == [20000] and ev.alt_value == 9000 and ev.bought_value == 8300


def test_the_headline_weights_the_parts_and_leaves_out_what_is_not_measured():
    ev = scorecard.Events(
        buys=[{"item": "x", "served": True, "t": 0}] * 3, death_costs=[], alt_value=0, bought_value=0
    )
    c = scorecard.card(
        gear_part=0.5,
        gear_text="",
        networth=1_000_000,
        carried=0,
        history=[],
        ledger=None,
        ev=ev,
        has_alts=False,
        now=1e9,
    )
    # gear 0.5 (30), wealth 1.0 (25: only coins carried measured), alts left out, ge 1.0 (10), deaths 1.0 (15)
    assert c["parts"]["alts"]["value"] is None
    assert c["score"] == round(100 * (30 * 0.5 + 25 + 10 + 15) / 80)
    # And a day's 20% rise in net worth tops the trend; carrying 400k quarters its share
    c = scorecard.card(
        gear_part=None,
        gear_text="",
        networth=1_200_000,
        carried=400_000,
        history=[{"t": 1e9 - 86_400, "networth": 1_000_000, "ledger": None}],
        ledger=None,
        ev=ev,
        has_alts=True,
        now=1e9,
    )
    assert c["parts"]["wealth"]["value"] == round((0.4 * 1.0 + 0.3 * 0.25) / 0.7, 3)
    assert c["parts"]["alts"]["value"] == 0.0
