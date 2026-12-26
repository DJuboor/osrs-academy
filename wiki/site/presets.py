"""World presets as wiki tables, read from the engine's own table (server/data/academy/presets.json) at build time.

{{Presets}} compares every preset dial by dial; {{Preset|express}} is one preset's dials. A dial not yet in the game
(`live` false) says so, since the table already holds its planned value.
"""

from __future__ import annotations

import html
import json
from pathlib import Path

from render import url

ZERO_MEANS = {"drop_cap": "none", "clue_floor": "none", "payout_cap": "no cap", "ge_bot_hourly_cap": "no cap", "ge_bot_bid": "bots don't buy",
              "mining_ticks": "2009's", "smithing_ticks": "2009's"}


def load(path: Path) -> dict:
    return json.loads(path.read_text()) if path.exists() else {"dials": {}, "presets": {}}


def value(key: str, v, unit: str) -> str:
    if isinstance(v, bool):
        return "on" if v else "off"
    if isinstance(v, dict):  # a dial per name (skill_xp: a skill's own rate)
        return ", ".join(f"{k} x{n:g}" for k, n in v.items()) or "none"
    if v == 0 and key in ZERO_MEANS:
        return ZERO_MEANS[key]
    n = f"{v:,}" if isinstance(v, int) else f"{v:g}"
    if key in ("drop_cap", "clue_floor"):
        return f"1 in {n}"
    return f"{n} {unit}".strip() if unit not in ("", "x", "on/off") else (f"x{n}" if unit == "x" else n)


def template(table: dict):
    dials, presets = table.get("dials", {}), table.get("presets", {})

    def row_head(key: str) -> str:
        d = dials[key]
        planned = "" if d.get("live", True) else ' <span class="pill quiet">planned</span>'
        return f'<td><b>{html.escape(d["label"])}</b>{planned}<br><small>{html.escape(d.get("about", ""))}</small></td>'

    def render(name: str, args: list[str]) -> str | None:
        if name == "presets":
            head = "".join(f'<th><a href="{url(p["label"] + " preset")}">{html.escape(p["label"])}</a></th>' for p in presets.values())
            rows = "".join("<tr>" + row_head(k) + "".join(f"<td>{html.escape(value(k, p['dials'].get(k), dials[k].get('unit', '')))}</td>"
                                                          for p in presets.values()) + "</tr>" for k in dials)
            return f'<div class="table-wrap"><table class="wikitable"><tr><th>Setting</th>{head}</tr>{rows}</table></div>'
        if name == "preset" and args:
            p = presets.get(args[0].strip().lower())
            if not p:
                raise ValueError(f"no preset {args[0]!r} in presets.json")
            rows = "".join("<tr>" + row_head(k) + f"<td>{html.escape(value(k, p['dials'].get(k), dials[k].get('unit', '')))}</td></tr>" for k in dials)
            return (f"<p>{html.escape(p.get('about', '').replace(' (academy/deploy/PRESETS.md)', ''))}</p>"
                    f'<div class="table-wrap"><table class="wikitable"><tr><th>Setting</th><th>{html.escape(p["label"])}</th></tr>{rows}</table></div>')
        return None
    return render
