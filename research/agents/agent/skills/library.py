"""Where skills live, and what the library keeps.

Layout: `skills/commons/` is shared by everyone; `skills/<character>/` is one character's own library, each with its
own `registry.json`. A name resolves own -> commons (ctx.skill, skill_run); a resident's search and skill_run also
reach the other characters' libraries, last, so a skill can earn its place in the commons: it moves there when a
character other than the one whose library holds it runs it and it verifies (an alt's run counts as its owner's).
Without an owner (the CLI's default) the library is the commons alone.

The save gate: a skill is kept only when it is parameterized (`unparameterized`), verified twice from different
start states (the author loop's second run) and not a near-duplicate of one already kept (`duplicate_of`).

Retired skills (the curator's, agent/skills/curate.py) move to `<library>/retired/` with their registry entries, never
deleted. Resolution and search read only the live library, so they are gone from both; a retired skill that a merge
replaced keeps its name as an alias (`follow`), so callers that still use it run the replacement."""

from __future__ import annotations

import ast
import json
import logging
import shutil
import time
from pathlib import Path
from typing import Any

from agent.skills import SKILLS_DIR
from agent.skills import registry as reg

log = logging.getLogger(__name__)
COMMONS = "commons"
RETIRED = "retired"
# words every description has; they say nothing about what a skill does (tokenized like the bags they leave)
STOPWORDS = reg._tokens(
    "a an the to of and or in on at until with for from it is are be by as into then that this its each one any all"
    " up has have contains least default given number"
    # the shape of every gathering loop, not what it gathers: with these counted, rook's cows and bram's willows read
    # as copies of flint's coal skill (0.36 and 0.31 against a 0.3 threshold) and 29 authoring attempts kept 3 skills
    " bank banking banked loop loops cycle cycles inventory full repeat return deposit x y coordinate count"
    " minimum maximum target perform collect"
)


def home(owner: str | None, root: Path = SKILLS_DIR) -> Path:
    """Where `owner`'s new skills land: its own library, or the commons when there is no owner."""
    return Path(root) / (owner or COMMONS)


def dirs(owner: str | None, root: Path = SKILLS_DIR) -> list[Path]:
    """The resolution order for `owner`: its own library, then the commons."""
    return [home(owner, root)] + ([Path(root) / COMMONS] if owner else [])


def others(owner: str | None, root: Path = SKILLS_DIR) -> list[Path]:
    """Every other character's library."""
    root = Path(root)
    if not root.is_dir():
        return []
    skip = {COMMONS, owner}
    return sorted(d for d in root.iterdir() if d.is_dir() and d.name not in skip and d.name[0] not in "._")


def reach(owner: str | None, root: Path = SKILLS_DIR, include_others: bool = False) -> list[Path]:
    return dirs(owner, root) + (others(owner, root) if include_others else [])


def resolve(
    name: str, owner: str | None, root: Path = SKILLS_DIR, include_others: bool = False
) -> Path | None:
    """The library directory that holds `name`, first match in resolution order."""
    return next((d for d in reach(owner, root, include_others) if (d / f"{name}.py").exists()), None)


def label(directory: Path, owner: str | None) -> str:
    return "own" if owner and directory.name == owner else directory.name


def entries(owner: str | None, root: Path = SKILLS_DIR, include_others: bool = False) -> list[dict[str, Any]]:
    """Registry entries in resolution order, each with its `library`; an earlier library shadows a name."""
    seen: set[str] = set()
    out = []
    for d in reach(owner, root, include_others):
        for e in reg.list_skills(d):
            if e["name"] not in seen:
                seen.add(e["name"])
                out.append({**e, "library": label(d, owner)})
    return out


def search(
    query: str, owner: str | None, root: Path = SKILLS_DIR, k: int = 8, include_others: bool = True
) -> list[dict[str, Any]]:
    found = entries(owner, root, include_others)
    return reg.rank(query, found, k) if query.strip() else found


# -- the save gate -------------------------------------------------------------------------------------------------
def unparameterized(source: str) -> str | None:
    """Why the module is not a general skill, or None. Static and cheap, checked before a draft runs: ARGS names
    at least one argument; each is a keyword parameter of run with a default and is read in run's body; and no
    call passes a literal number as x= or y= (a destination baked into the code: it belongs in ARGS, or comes from
    find, places or the observation)."""
    tree = ast.parse(source)
    args: Any = None
    run: ast.FunctionDef | None = None
    for node in tree.body:
        if isinstance(node, ast.Assign) and any(
            isinstance(t, ast.Name) and t.id == "ARGS" for t in node.targets
        ):
            try:
                args = ast.literal_eval(node.value)
            except ValueError:
                return "ARGS must be a dict literal"
        if isinstance(node, ast.FunctionDef) and node.name == "run":
            run = node
    if not isinstance(args, dict) or not args:
        return (
            "ARGS is empty: a library skill takes arguments for what varies between uses (which target, how many,"
            " where); one fixed errand is run_code work, not a skill"
        )
    if run is None:
        return "the module has no run function"
    positional = run.args.args[len(run.args.args) - len(run.args.defaults) :]
    params = {a.arg for a in positional}
    params |= {a.arg for a, d in zip(run.args.kwonlyargs, run.args.kw_defaults, strict=True) if d is not None}
    if missing := [a for a in args if a not in params]:
        return f"ARGS {missing} are not keyword parameters of run with a default"
    read = {n.id for stmt in run.body for n in ast.walk(stmt) if isinstance(n, ast.Name)}
    if unused := [a for a in args if a not in read]:
        return f"run never uses ARGS {unused}: an argument that changes nothing is not a parameter"
    for fn in (n for n in ast.walk(tree) if isinstance(n, ast.FunctionDef)):
        for call in (c for stmt in fn.body for c in ast.walk(stmt) if isinstance(c, ast.Call)):
            for kw in call.keywords:
                if kw.arg in ("x", "y") and isinstance(kw.value, ast.Constant):
                    return (
                        f"line {kw.value.lineno} passes the literal {kw.arg}={kw.value.value!r}: a destination baked"
                        " into the code; take it as an argument or look it up (find, places, the observation)"
                    )
    return None


def _bag(name: str, entry: dict[str, Any]) -> set[str]:
    words = [
        name.replace("-", " "),
        entry.get("description") or "",
        *(entry.get("tags") or []),
        *(entry.get("args") or {}),
    ]
    return reg._tokens(" ".join(words)) - STOPWORDS


def similarity(name_a: str, a: dict[str, Any], name_b: str, b: dict[str, Any]) -> float:
    """Jaccard overlap of the words of name, description, tags and argument names (plurals and stopwords out)."""
    if name_a == name_b:
        return 1.0
    x, y = _bag(name_a, a), _bag(name_b, b)
    return len(x & y) / len(x | y) if x | y else 0.0


def calls(source: str) -> set[str]:
    """The skills a module calls with ctx.skill("<name>", ...)."""
    return {
        n.args[0].value
        for n in ast.walk(ast.parse(source))
        if isinstance(n, ast.Call)
        and isinstance(n.func, ast.Attribute)
        and n.func.attr == "skill"
        and n.args
        and isinstance(n.args[0], ast.Constant)
    }


def duplicate_of(
    name: str,
    source: str,
    candidates: list[dict[str, Any]],
    threshold: float,
    improving: str | None = None,
) -> tuple[dict[str, Any], float] | None:
    """The kept skill this draft nearly duplicates, with the score, or None. The skill being improved is itself,
    and a skill the draft calls through ctx.skill is one it builds on: neither counts."""
    meta = reg.metadata(source)
    exempt = {improving, *calls(source)}
    scored = [(c, similarity(name, meta, c["name"], c)) for c in candidates if c["name"] not in exempt]
    best = max(scored, key=lambda s: s[1], default=None)
    return best if best and best[1] >= threshold else None


# -- promotion -----------------------------------------------------------------------------------------------------
def record_run(
    name: str, where: Path, result: Any, *, runner: str | None, model: str, root: Path = SKILLS_DIR
) -> str:
    """Count a run of the skill in `where`; promote it to the commons when the runner is a character other than
    the one whose library holds it and the run verified. Returns a line for the caller when it moved."""
    verified = result.get("verified") if isinstance(result, dict) else result.verified
    reg.record(name, result, author=model, runner=runner, skills_dir=where)
    if not (runner and verified and where.parent == Path(root) and where.name not in (COMMONS, runner)):
        return ""
    return promote(name, where, runner, root)


def promote(name: str, where: Path, runner: str, root: Path = SKILLS_DIR) -> str:
    commons = Path(root) / COMMONS
    if (commons / f"{name}.py").exists():
        log.info("not promoting %s from %s: the commons already has that name", name, where.name)
        return ""
    commons.mkdir(parents=True, exist_ok=True)
    shutil.move(str(where / f"{name}.py"), commons / f"{name}.py")
    mine = reg.load(where)
    entry = mine.pop(name, {})
    entry["promoted"] = {"from": where.name, "by": runner, "t": time.strftime("%Y-%m-%dT%H:%M:%S")}
    reg.save(mine, where)
    shared = reg.load(commons)
    shared[name] = entry
    reg.save(shared, commons)
    log.info("promoted %s from %s's library to the commons (verified by %s)", name, where.name, runner)
    return f"{name} verified for you as well as for {where.name}: promoted to the commons"


def migrate_flat(root: Path = SKILLS_DIR) -> list[str]:
    """Skills from before namespaces (`skills/<name>.py`, `skills/registry.json`) move into the commons; the flat
    copy wins over one already there (it is the live library's). Returns the names moved."""
    root = Path(root)
    flat = sorted(root.glob("*.py"))
    old = root / "registry.json"
    if not flat and not old.exists():
        return []
    commons = root / COMMONS
    commons.mkdir(parents=True, exist_ok=True)
    shared = reg.load(commons)
    shared.update(json.loads(old.read_text()) if old.exists() else {})
    for path in flat:
        shutil.move(str(path), commons / path.name)
    reg.save(shared, commons)
    old.unlink(missing_ok=True)
    log.info("moved %d flat skills into the commons", len(flat))
    return [p.stem for p in flat]


# -- retirement and aliases ----------------------------------------------------------------------------------------
def _stamp() -> str:
    return time.strftime("%Y-%m-%dT%H:%M:%S")


def retire(
    name: str, where: Path, reason: str, *, replaced_by: dict[str, Any] | None = None, run: str | None = None
) -> None:
    """Move `name` from the library in `where` to `where/retired/`: the source and its registry entry, marked with
    when, why, the curate run, and for a merge what replaces it ({name, args, rename}). A name retired before keeps
    its older copy under a dated name."""
    out = where / RETIRED
    out.mkdir(parents=True, exist_ok=True)
    stamp = _stamp()
    gone = reg.load(out)
    if (out / f"{name}.py").exists():
        older = f"{name}.{stamp.replace(':', '')}"
        shutil.move(str(out / f"{name}.py"), out / f"{older}.py")
        if name in gone:
            gone[older] = gone.pop(name)
    shutil.move(str(where / f"{name}.py"), out / f"{name}.py")
    live = reg.load(where)
    entry = live.pop(name, {})
    reg.save(live, where)
    entry["retired"] = {"t": stamp, "reason": reason, **({"run": run} if run else {})}
    if replaced_by:
        entry["replaced_by"] = replaced_by
    gone[name] = entry
    reg.save(gone, out)
    log.info("retired %s from %s: %s", name, where.name, reason)


def restore(name: str, where: Path) -> str:
    """Bring a retired skill back into the library in `where` (its alias goes with it); the replacement, if any,
    stays."""
    out = where / RETIRED
    if not (out / f"{name}.py").exists():
        return f"no retired skill named {name!r} in {where.name}"
    if (where / f"{name}.py").exists():
        return f"{where.name} has a live {name!r}; retire or rename it first"
    shutil.move(str(out / f"{name}.py"), where / f"{name}.py")
    gone = reg.load(out)
    entry = gone.pop(name, {})
    reg.save(gone, out)
    entry.pop("replaced_by", None)
    entry["restored"] = {"t": _stamp(), "retired": entry.pop("retired", None)}
    live = reg.load(where)
    live[name] = entry
    reg.save(live, where)
    return f"restored {name} to {where.name}"


def follow(name: str, args: dict[str, Any], dirs: list[Path]) -> tuple[str, dict[str, Any]]:
    """A name a merge retired, routed to its replacement: the replacement's name and the merge's arguments for
    the old skill, with the caller's own arguments over them (renamed to the replacement's). A live name, or one
    nothing replaced, comes back as it is."""
    for _ in range(5):  # a chain of merges, never a cycle
        if any((d / f"{name}.py").exists() for d in dirs):
            return name, args
        alias = next(
            (
                e["replaced_by"]
                for d in dirs
                if (e := reg.load(d / RETIRED).get(name)) and e.get("replaced_by")
            ),
            None,
        )
        if alias is None:
            return name, args
        rename = alias.get("rename") or {}
        name, args = (
            alias["name"],
            {**(alias.get("args") or {}), **{rename.get(k, k): v for k, v in args.items()}},
        )
    return name, args
