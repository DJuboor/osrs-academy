"""report.md from the rows: a table per section, passed / failed / not scriptable, the failing step and why."""

from __future__ import annotations

from pathlib import Path
from typing import Any

from harness import rows

WORDS = {"pass": "passed", "fail": "failed", "not-scriptable": "not scriptable", "impossible": "impossible"}


def _cell(text: Any, limit: int = 300) -> str:
    return " ".join(str(text if text is not None else "").replace("|", "/").split())[:limit]


def _counts(found: list[dict[str, Any]]) -> str:
    return ", ".join(f"{sum(1 for r in found if r['result'] == k)} {w}" for k, w in WORDS.items() if any(r["result"] == k for r in found)) or "none run"


def build(all_rows: list[dict[str, Any]], load: list[dict[str, Any]] | None = None) -> tuple[str, int]:
    """The report's text and how many rows failed."""
    quests = sorted(rows.latest(all_rows, "quest", "quest").values(), key=lambda r: (r["result"] != "fail", r["result"] != "not-scriptable", r["quest"]))
    caps = sorted(rows.latest(all_rows, "capability", "id").values(), key=lambda r: r["id"])
    builds = sorted({str(r.get("build")) for r in quests + caps})
    out = ["# Verification report", "", f"Scripted, model-free. World build: {', '.join(builds) or 'unknown'}.", ""]
    out += ["## Guides", "", f"{len(quests)} guides: {_counts(quests)}.", "", "| guide | result | steps passed | stage | minutes | failing step | reason |", "|---|---|---|---|---|---|---|"]
    for r in quests:
        at = r.get("stalled_at") or {}
        where = f"{at.get('id')} ({at.get('n')}/{at.get('of')})" if at.get("id") else ""
        out.append(f"| {_cell(r['quest'])} | {WORDS[r['result']]} | {r.get('steps_passed', 0)} | {_cell(r.get('stage'))} | {_cell(r.get('minutes'))} | {_cell(where)} | {_cell(r.get('reason'))} |")
    out += ["", "## Capabilities", "", f"{len(caps)} rows of COVERAGE.md: {_counts(caps)}.", "", "| id | capability | result | call | observed | reason |", "|---|---|---|---|---|---|"]
    for r in caps:
        out.append(f"| {r['id']} | {_cell(r['capability'], 80)} | {WORDS[r['result']]} | {_cell(r.get('tool'), 60)} | {_cell(r.get('observed'), 160)} | {_cell(r.get('reason'))} |")
    if load:  # the world's own tick (/api/world) by how many accounts were running: the `load` command's steps, then samples taken during runs
        out += ["", "## Load", "", "| accounts | source | samples | tick mean ms | tick worst ms | calls/s | slow answers |", "|---|---|---|---|---|---|---|"]
        out += [f"| {r.get('accounts')} | measured | 1 | {r.get('tickMeanMs')} | {r.get('tickWorstMs')} | {r.get('calls_per_s', '')} | {r.get('slow', '')} |" for r in load if r.get("source") == "load"]
        during = [r for r in load if r.get("source") == "run" and r.get("tickMeanMs") is not None]
        for n in sorted({r.get("accounts") for r in during}):
            got = [r for r in during if r.get("accounts") == n]
            worst = sorted(r.get("tickWorstMs") or 0 for r in got)
            out.append(f"| {n} | during runs | {len(got)} | {round(sum(r['tickMeanMs'] for r in got) / len(got), 1)} | {worst[len(worst) // 2]} (median) | | |")
    failed = sum(1 for r in quests + caps if r["result"] == "fail")
    return "\n".join(out) + "\n", failed


def write(out_dir: Path) -> int:
    text, failed = build(rows.read(out_dir / "rows.jsonl"), rows.read(out_dir / "load.jsonl"))
    (out_dir / "report.md").write_text(text)
    return failed
