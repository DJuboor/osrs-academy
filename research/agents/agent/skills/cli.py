"""`just skill list | search "<q>" | run <name> [--player X] [--args json] | author "<goal>" | stats | curate [--apply]
| restore <name>`.

The library is the commons unless `--owner <character>` names one: then names resolve that character's library,
then the commons, a run counts as the character's (so it may promote another character's skill), and an authored
skill lands in that character's library. `stats` and `curate` cover every library."""

from __future__ import annotations

import argparse
import json
import logging
import sys
from pathlib import Path

from openai import OpenAI

from agent.cfg import cfg_get
from agent.main import fresh_name
from agent.skills import library, stats
from agent.skills.author import author_skill
from agent.skills.curate import Curator, rules
from agent.skills.runner import run_skill


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    owner = argparse.ArgumentParser(add_help=False)
    owner.add_argument("--owner", help="a character's library (default: the commons)")
    sub = parser.add_subparsers(dest="cmd", required=True)
    sub.add_parser("list", parents=[owner], help="every skill in the library with its record")
    p = sub.add_parser("search", parents=[owner], help="skills ranked by token overlap with the query")
    p.add_argument("query")
    p.add_argument("-k", type=int, default=5)
    p = sub.add_parser("run", parents=[owner], help="run one skill as a player (a fresh account by default)")
    p.add_argument("name")
    p.add_argument("--player")
    p.add_argument("--args", default="{}", help="JSON object of skill arguments")
    p.add_argument("--budget", type=float, default=300)
    p.add_argument("--logout", action="store_true")
    p = sub.add_parser(
        "author", parents=[owner], help="the model writes, runs and verifies a skill for this goal"
    )
    p.add_argument("goal")
    p.add_argument("--player")
    p.add_argument("--iterations", type=int, default=4)
    p.add_argument("--budget", type=float, default=240, help="seconds each attempt may run")
    p.add_argument("--improve", help="revise this skill instead of writing a new one")
    p.add_argument(
        "--reference", help="a text file to learn from (e.g. the world's own bot script for the job)"
    )
    sub.add_parser(
        "stats", help="library health per library and overall; appends to runs/library-stats.jsonl"
    )
    p = sub.add_parser("curate", help="propose retire / merge / improve for every library (a dry run)")
    p.add_argument(
        "--apply",
        action="store_true",
        help="perform those config.yaml's curator.apply names (improves and merges verify on dev)",
    )
    p.add_argument(
        "--only",
        default="",
        help="with --apply, perform only these of curator.apply (improve,retire,...); the rest are proposed",
    )
    p.add_argument("--runs-dir", default=None)
    p = sub.add_parser("restore", parents=[owner], help="bring a retired skill back into its library")
    p.add_argument("name")
    a = parser.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    runs_dir = getattr(a, "runs_dir", None) or cfg_get("episode", "runs_dir")

    if a.cmd == "stats":
        r = rules()
        print(
            stats.render(
                stats.measure(runs_dir=runs_dir, window_days=r["window_days"], reuse_min=r["reuse_min"])
            )
        )
        return
    if a.cmd == "restore":
        print(library.restore(a.name, library.home(a.owner)))
        return

    if a.cmd in ("list", "search"):
        hits = library.search(a.query if a.cmd == "search" else "", a.owner, k=getattr(a, "k", 0))
        for e in hits:
            score = f"{e['score']:<6} " if "score" in e else ""
            print(
                f"{score}{e['name']:<28} {e['library']:<10} {e['verified']}/{e['runs']:<4} {e.get('description') or ''}"
            )
        return

    world_url = cfg_get("mcp", "url")
    password = cfg_get("episode", "player_password")
    player = getattr(a, "player", None) or fresh_name("s")
    if a.cmd == "run":
        reach = library.reach(a.owner, include_others=bool(a.owner))
        a.name, args = library.follow(
            a.name, json.loads(a.args), reach
        )  # a merged-away name runs its replacement
        where = library.resolve(a.name, a.owner, include_others=bool(a.owner))
        if where is None:
            sys.exit(f"no skill named {a.name!r} in the library")
        result = run_skill(
            world_url,
            player,
            password,
            a.name,
            args,
            a.budget,
            logout=a.logout,
            skills_dir=where,
            library_dirs=library.dirs(a.owner),
        )
        promoted = library.record_run(a.name, where, result, runner=a.owner, model="cli")
        out = result.to_dict()
        out.pop("before"), out.pop("after")
        print(json.dumps(out, indent=2))
        if promoted:
            print(promoted)
        sys.exit(0 if result.verified else 1)
    world = str(cfg_get("mcp", "world", "") or "")
    llm = OpenAI(
        base_url=cfg_get("llm", "base_url"),
        api_key=cfg_get("llm", "api_key"),
        timeout=cfg_get("llm", "timeout_s"),
    )
    if a.cmd == "curate":
        curator = Curator(
            world_url=world_url,
            llm=llm,
            model=cfg_get("llm", "model"),
            allow=cfg_get("mcp", "tools"),
            password=password,
            runs_dir=runs_dir,
            world_tag=f"-{world or 'dev'}",
        )
        if (
            a.only
        ):  # a narrower pass than config.yaml's: improves on the model while retires wait for the owner
            curator.rules["apply"] = [x for x in a.only.split(",") if curator.performs(x)]
        for d in curator.run(apply=a.apply):
            print(
                f"{d['action']:<8} {d['library']:<10} {', '.join(d['skills'])}: {d['why']} -> {d['outcome']}"
            )
        print(f"curate run: {curator.run_dir}" + ("" if a.apply else " (dry run; --apply performs)"))
        return
    out = author_skill(
        a.goal,
        world_url,
        player,
        password,
        a.iterations,
        llm=llm,
        model=cfg_get("llm", "model"),
        allow=cfg_get("mcp", "tools"),
        runs_dir=runs_dir,
        world_tag=f"-{world}" if world else "",
        owner=a.owner,
        budget_s=a.budget,
        improve=a.improve,
        reference=Path(a.reference).read_text() if a.reference else None,
    )
    print(f"saved skill: {out.skill}" if out.skill else f"not saved: {out.failed}: {out.reason}")
    sys.exit(0 if out.skill else 1)


if __name__ == "__main__":
    main()
