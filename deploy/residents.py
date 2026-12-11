#!/usr/bin/env -S uv run -q --script
# /// script
# requires-python = ">=3.10"
# dependencies = ["pyyaml"]
# ///
"""The LLM residents (`just residents list|status|add|remove|sync`): config.yaml's `residents:` (an entry with a
`count` and {n} in its name is a template for many) and residents.yaml beside it (what `add` writes). Each enabled
resident becomes <data_dir>/agents/characters/<name>/character.yaml on the worlds' host, which the resident daemon
re-reads every few seconds. Each resident's own password is made once in the host's secrets.env (OSRS_PASSWORDS)
and is never stored on this machine.
"""

from __future__ import annotations

import argparse
import json
import random
import re
import secrets
import subprocess
import sys
import time
from pathlib import Path

import yaml

sys.path.insert(0, str(Path(__file__).resolve().parent))
import config  # noqa: E402  (deploy/config.py: the one config)

ROOT = config.ROOT
GENERATED = ROOT / "residents.yaml"
NAME = r"[a-z0-9][a-z0-9 ]{0,11}"  # an account name as the resident daemon accepts it
KEYS = {"name", "objective", "persona", "traits", "world", "model", "enabled", "character"}


def on(c: dict, cmd: str, stdin: str | None = None) -> str:
    """A shell command on the worlds' host (this machine when host is local)."""
    argv = ["bash", "-c", cmd] if c["host"] == "local" else ["ssh", c["host"], cmd]
    r = subprocess.run(argv, input=stdin, capture_output=True, text=True)
    if r.returncode:
        raise SystemExit(f"residents: on {c['host']}: {r.stderr.strip() or cmd}")
    return r.stdout


def template(t: dict) -> list[dict]:
    """A templated entry as its residents: {n} from 1 to count, objectives in turn, list-valued traits drawn by name."""
    objectives = t.get("objectives") or [t.get("objective")]
    out = []
    for n in range(1, int(t["count"]) + 1):
        name = str(t["name"]).replace("{n}", str(n))
        traits = {k: random.Random(f"{name}/{k}").choice(v) if isinstance(v, list) else v for k, v in (t.get("traits") or {}).items()}
        out.append({**{k: t[k] for k in ("persona", "world", "model", "enabled", "character") if k in t},
                    "name": name, "objective": objectives[(n - 1) % len(objectives)], "traits": traits})
    return out


def generated() -> list[dict]:
    return ((yaml.safe_load(GENERATED.read_text()) or {}).get("list") or []) if GENERATED.is_file() else []


def every(c: dict, added: list[dict] | None = None) -> list[dict]:
    """Every resident, checked: config.yaml's (templates expanded), then residents.yaml's (or `added` in its place)."""
    raw = []
    for r in c.get("residents") or []:
        raw += [(x, "config.yaml template") for x in template(r)] if isinstance(r, dict) and "count" in r else [(r, "config.yaml")]
    raw += [(r, "residents.yaml") for r in (generated() if added is None else added)]
    out, seen = [], {}
    for r, origin in raw:
        name = str(r.get("name", "")).strip().lower() if isinstance(r, dict) else ""
        if not re.fullmatch(NAME, name):
            raise SystemExit(f"residents: the name {name!r} must be 1 to 12 characters of a-z, 0-9 and space")
        if name in seen:
            raise SystemExit(f"residents: {name} is defined twice ({seen[name]} and {origin})")
        seen[name] = origin
        if set(r) - KEYS:
            raise SystemExit(f"residents: {name}: {sorted(set(r) - KEYS)[0]} is not a setting of a resident")
        if not str(r.get("objective") or "").strip():
            raise SystemExit(f"residents: {name} needs an objective (what it is trying to do)")
        world = r.get("world", "express")
        if world not in c["worlds"]:
            raise SystemExit(f"residents: {name}: world must be one of config.yaml's ({', '.join(c['worlds'])}), not {world!r}")
        out.append({"name": name, "objective": r["objective"].strip(), "persona": str(r.get("persona") or r["objective"]).strip(),
                    "traits": {str(k): str(v) for k, v in (r.get("traits") or {}).items()}, "world": world,
                    "model": {k: v for k, v in (r.get("model") or {}).items() if v}, "enabled": r.get("enabled", True),
                    "character": r.get("character") or {}, "origin": origin})
    return out


def passwords(c: dict, names: list[str]) -> dict:
    """Each resident's password from the host's secrets.env (OSRS_PASSWORDS name:password,...); new ones made there."""
    f = f"{c['data_dir']}/secrets.env"
    line = on(c, f"grep '^OSRS_PASSWORDS=' {f} | cut -d= -f2- || true").strip()
    pairs = dict(p.split(":", 1) for p in line.split(",") if ":" in p)
    new = [n for n in names if n not in pairs]
    if new:
        pairs.update({n: secrets.token_hex(8) for n in new})
        value = ",".join(f"{n}:{p}" for n, p in pairs.items())
        on(c, f"umask 077; touch {f}; grep -v '^OSRS_PASSWORDS=' {f} > {f}.new || true; echo 'OSRS_PASSWORDS={value}' >> {f}.new; mv {f}.new {f}")
    return pairs


def sync(c: dict) -> None:
    """Write every enabled resident's character file on the host, and remove those of residents gone."""
    live = [r for r in every(c) if r["enabled"]]
    pw = passwords(c, [r["name"] for r in live])
    home = f"{c['data_dir']}/agents/characters"
    for r in live:
        doc = {"name": r["name"], "world": r["world"], "password": pw[r["name"]],
               "persona": r["persona"], "traits": r["traits"], "standing_goals": f"- {r['objective']}\n",
               "objectives": [{"text": r["objective"]}], "owners": c["owners"],
               "model": {"thinking": True, "max_tokens": 4000, "temperature": 0.3, **r["model"]},
               "limits": {"tokens_per_hour": 300000, "idle_wait_s": 20}}
        for k, v in r["character"].items():
            doc[k] = {**doc[k], **v} if isinstance(v, dict) and isinstance(doc.get(k), dict) else v
        body = "# Written by deploy/residents.py from config.yaml's residents and residents.yaml. Edit those, not this.\n"
        on(c, f"umask 077; mkdir -p {home}/{r['name']} && cat > {home}/{r['name']}/character.yaml",
           body + yaml.safe_dump(doc, sort_keys=False, allow_unicode=True, width=110))
    keep = " ".join(f"'{r['name']}'" for r in live)
    on(c, f"mkdir -p {home}; for d in {home}/*/; do n=$(basename \"$d\"); case \" {keep} \" in *\" '$n' \"*) ;; *) rm -f \"$d/character.yaml\";; esac; done")


def examples() -> list[dict]:
    """The sample crew of research/agents/examples/crew.example.yaml, as residents (the project's own characters are
    kept out of the tree: the owner's in ~/.config/osrs-academy/agents/residents)."""
    roster = yaml.safe_load((ROOT / "research/agents/examples/crew.example.yaml").read_text()) or {}
    # an agent's named characters (its alts it makes itself), or an old roster's members
    members = [{**c, "persona": a.get("persona", ""), "traits": a.get("traits")} for a in roster.get("agents") or []
               for c in a.get("characters") or [] if c.get("character")] + list(roster.get("members") or [])
    return [{"name": str(m["character"]).lower(), "objective": str(m["goal"]).strip(),
             "persona": " ".join(str(m.get("persona", "")).split()), "traits": m.get("traits") or {}, "world": "express"}
            for m in members]


def status(c: dict) -> None:
    home = f"{c['data_dir']}/agents/characters"
    rs = every(c)
    model = c["model"].get("name") or ("self-hosted" if c["model"].get("selfhost") else "none configured, so none run")
    print(f"{len(rs)} residents, {sum(r['enabled'] for r in rs)} enabled; model: {model}")
    for r in rs:
        st = on(c, f"cat {home}/{r['name']}/status.json 2>/dev/null || true").strip()
        st = json.loads(st) if st else {}
        state = "off" if not r["enabled"] else (f"{st.get('state')} {int(time.time() - st.get('t', 0))}s ago" if st else "never started")
        print(f"  {r['name']:<12} {r['world']:<8} {state:<24} {st.get('decisions_per_min', '-')!s:<6} {(st.get('goal') or r['objective'])[:70]}")


def main(argv: list[str]) -> None:
    ap = argparse.ArgumentParser(prog="just residents", description=__doc__.split("\n\n")[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("list", help="every resident: world, on or off, where defined, objective")
    sub.add_parser("status", help="what each is doing")
    sub.add_parser("sync", help="write the character files on the host (`just up` does it)")
    add = sub.add_parser("add", help="one (NAME --objective ...), many (--count N --prefix P --objective ...) or --examples")
    add.add_argument("name", nargs="?")
    add.add_argument("--objective")
    add.add_argument("--count", type=int)
    add.add_argument("--prefix")
    add.add_argument("--world", default="express")
    add.add_argument("--examples", action="store_true")
    rm = sub.add_parser("remove", help="remove residents that `add` made (their accounts and notes stay)")
    rm.add_argument("names", nargs="*")
    rm.add_argument("--prefix")
    a = ap.parse_args(argv)
    c = config.load()
    if a.cmd == "list":
        for r in every(c):
            print(f"  {r['name']:<12} {r['world']:<8} {'on ' if r['enabled'] else 'off'} {r['origin']:<20} {r['objective'][:90]}")
        return
    if a.cmd == "status":
        return status(c)
    if a.cmd == "sync":
        return sync(c)
    mine = generated()
    if a.cmd == "add":
        if a.examples:
            new = examples()
        elif not a.objective:
            raise SystemExit("just residents add: give --objective \"...\" (or --examples)")
        elif a.count:
            prefix = (a.prefix or a.name or "").lower()
            taken = [int(m.group(1)) for r in every(c) if (m := re.fullmatch(re.escape(prefix) + r"(\d+)", r["name"]))]
            first = max(taken, default=0) + 1
            new = [{"name": f"{prefix}{first + i}", "objective": a.objective, "world": a.world} for i in range(a.count)]
        elif a.name:
            new = [{"name": a.name.lower(), "objective": a.objective, "world": a.world}]
        else:
            raise SystemExit("just residents add: give a name, or --count N --prefix P")
        mine = mine + new
    else:
        gone = {n.lower() for n in a.names} | ({r["name"] for r in mine if re.fullmatch(re.escape((a.prefix or "").lower()) + r"\d+", r["name"])} if a.prefix else set())
        if not gone:
            raise SystemExit("just residents remove: give names, or --prefix P")
        mine = [r for r in mine if str(r["name"]).lower() not in gone]
    every(c, added=mine)  # a bad or taken name stops here, before anything is written
    GENERATED.write_text("# Residents added by `just residents add` (same form as config.yaml's residents).\n"
                         + yaml.safe_dump({"list": mine}, sort_keys=False, allow_unicode=True, width=110))
    sync(c)
    print(f"{len([r for r in every(c) if r['enabled']])} residents to run; the daemon picks the change up within seconds")


if __name__ == "__main__":
    main(sys.argv[1:])
