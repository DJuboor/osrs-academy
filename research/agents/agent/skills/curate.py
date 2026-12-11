"""The curator: keeps the skill libraries from drifting into sprawl. A pass proposes, and with apply performs:

- retire: a skill unused (no use in `unused_days`, none of its runs since, and no live skill calls it), or failing
  (fewer than `fail_rate` of its last `fail_k` runs verified) and not in use, or failing again after an improve the
  curator ran failed. It moves to `<library>/retired/` (library.retire): the source is kept, never deleted, and
  `just skill restore` brings it back.
- improve: failing but in use (`reuse_min` uses in the window, or another skill calls it): the author's improve
  mode, from its source and its last failure, on a fresh account on a world with fixtures (dev).
- tune: healthy and in use, earning XP over runs long enough to measure (registry.RATE_MIN_S): can it be better? The author's improve mode tries, on a fresh
  account on dev, and the revision stays only if it beats the old source head-to-head by `tune_margin`; otherwise the
  old source goes back. At most once per `tune_days`.
- merge: a cluster of near-duplicates in one library (the save gate's similarity at `skills.duplicate_threshold`,
  or the same argument names, a shared tag and similarity at `shape_similarity`). The model writes one
  parameterized skill and, for each skill it replaces, the arguments that do what that skill did; the draft must
  pass the save gate for every one of those cases (parameterized, not a duplicate of the rest of the library, and
  verified twice from different start states through the author's run path) before it replaces them. The replaced
  skills retire with `replaced_by` {name, args, rename}: an alias, so ctx.skill, skill_run and alt_start on an old
  name run the replacement with those arguments (library.follow). Callers are not rewritten: their source stays
  what passed their own gate.

Rules decide from the registry (`history`: the last runs with time, verdict, runner) and the sources; the curator
writes skills only through the model and the gate. Every pass is a trajectory in runs/<time>-curate-<world>/
(stats, proposals, each action and its outcome); a merge's model session is its own runs/<time>-merge-... and an
improve's the usual runs/<time>-author-...."""

from __future__ import annotations

import json
import logging
import shutil
import statistics
import time
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any

from agent.cfg import cfg_get
from agent.main import fresh_name
from agent.mcp import McpClient
from agent.skills import API_DOC, SKILLS_DIR, library, stats
from agent.skills import author as au
from agent.skills import registry as reg
from agent.skills.runner import run_skill
from agent.tools import truncate

log = logging.getLogger(__name__)
RULES = (
    "apply",
    "window_days",
    "reuse_min",
    "unused_days",
    "fail_k",
    "fail_rate",
    "shape_similarity",
    "iterations",
    "budget_s",
    "tune_days",
    "tune_min_runs",
    "tune_margin",
)

MERGE = """These skills in one library do nearly the same thing:

{members}

Write ONE parameterized skill that covers all of them: what differs between them becomes an argument. It replaces
them, so:
- give it a new NAME, not one of {names};
- do not call any of them through ctx.skill (other library skills are fine);
- after the module, add one ```json block with a case for each skill above: the arguments of your skill that do what
  that skill does with its own defaults, and how that skill's argument names map to yours, e.g.
  {{"chop-oak": {{"args": {{"tree": "Oak"}}, "rename": {{"min_logs": "count"}}}}}}
Every case runs twice, from a saved start state and again from the state its first run left, and must verify both
times before your skill replaces them. Callers of the old names are then routed to yours with these arguments.

Player: {player}. Fresh observation (radius 10):
{obs}

Tools you may call through ctx.tool (name(args; * = required): what it does):
{tools}
{library}
Look around first (a ```json probe list) if you need to; then the module and the cases."""


@dataclass
class Proposal:
    action: str  # retire | improve | tune | merge
    library: str
    skills: list[str]
    why: str


def rules() -> dict[str, Any]:
    out = {k: cfg_get("curator", k) for k in RULES}
    out["merge_similarity"] = float(cfg_get("skills", "duplicate_threshold"))
    return out


def owner_of(where: Path) -> str | None:
    return None if where.name == library.COMMONS else where.name


def called(root: Path) -> set[str]:
    """Every skill a live skill calls through ctx.skill (an old name counts for its replacement): a callee's use is
    its caller's, so it is in use."""
    return {
        library.follow(c, {}, library.dirs(owner_of(d), root))[0]
        for d in stats.libraries(root)
        for n in stats.live(d)
        for c in library.calls((d / f"{n}.py").read_text())
    }


def improve_failed(entry: dict[str, Any]) -> bool:
    """The curator's improve failed after the skill's last save (a save's gate runs are the newest `gate` runs)."""
    failed = (entry.get("curator") or {}).get("improve_failed")
    saved = max((h["t"] for h in entry.get("history", []) if h.get("gate")), default="")
    return bool(failed and failed > saved)


def clusters(
    skills: dict[str, dict[str, Any]], where: Path, r: dict[str, Any]
) -> list[tuple[list[str], str]]:
    """Connected groups of near-duplicates, each with the links that joined it. A skill that calls another builds on
    it (the gate's exemption): that pair is not a link."""
    names = sorted(skills)
    calls = {n: library.calls((where / f"{n}.py").read_text()) for n in names}
    parent = {n: n for n in names}

    def root(n: str) -> str:
        while parent[n] != n:
            n = parent[n]
        return n

    links: list[tuple[str, str, str]] = []
    for i, a in enumerate(names):
        for b in names[i + 1 :]:
            if b in calls[a] or a in calls[b]:
                continue
            ea, eb = skills[a], skills[b]
            s = library.similarity(a, ea, b, eb)
            shape = set(ea.get("args") or {}) == set(eb.get("args") or {}) and bool(
                set(ea.get("tags") or []) & set(eb.get("tags") or [])
            )
            if s >= r["merge_similarity"] or (shape and s >= r["shape_similarity"]):
                parent[root(a)] = root(b)
                links.append((a, b, f"{a}~{b} {s:.2f}" + (" (same args, shared tag)" if shape else "")))
    groups: dict[str, list[str]] = {}
    for n in names:
        groups.setdefault(root(n), []).append(n)
    return [
        (g, "near-duplicates: " + "; ".join(t for a, _, t in links if a in g))
        for g in groups.values()
        if len(g) > 1
    ]


def propose(
    root: Path | str = SKILLS_DIR, r: dict[str, Any] | None = None, now: float | None = None
) -> list[Proposal]:
    """What the curator would do to every library now, from the registry and the sources alone."""
    r, now, root = r or rules(), now or time.time(), Path(root)
    k, in_use = int(r["fail_k"]), called(root)
    out: list[Proposal] = []
    for where in stats.libraries(root):
        skills = stats.live(where)
        taken: set[str] = set()
        for name, e in sorted(skills.items()):
            used = stats.uses_since(e, now - r["window_days"] * stats.DAY) >= r["reuse_min"] or name in in_use
            good = stats.recent_rate(e, k)
            if good is not None and good / k < r["fail_rate"]:
                failing = f"verified {good} of its last {k} runs"
                if used and not improve_failed(e):
                    out.append(Proposal("improve", where.name, [name], f"{failing}, and it is in use"))
                else:
                    why = "an improve since its last save failed" if used else "nobody uses it now"
                    out.append(Proposal("retire", where.name, [name], f"{failing}; {why}"))
                taken.add(name)
                continue
            # a rate is a run of at least reg.RATE_MIN_S; one recorded before runs kept their seconds (no
            # elapsed_s) may be a stop a few seconds in, so it is not one
            rates = [
                h["xp_per_min"]
                for h in e.get("history", [])
                if h.get("xp_per_min") is not None and "elapsed_s" in h and not h.get("gate")
            ]
            tuned = stats.when((e.get("curator") or {}).get("tuned")) or 0.0
            if (
                r.get("tune_days")
                and used
                and len(rates) >= r["tune_min_runs"]
                and statistics.median(rates) > 0  # earning nothing is not working: nothing to make faster
                and now - tuned > r["tune_days"] * stats.DAY
            ):
                out.append(
                    Proposal(
                        "tune",
                        where.name,
                        [name],
                        f"healthy, about {statistics.median(rates):.0f} XP a minute",
                    )
                )
                taken.add(name)
                continue
            last = max(t for t in (stats.when(e.get("created")), stats.last_used(e), 0.0) if t is not None)
            if name not in in_use and now - last > r["unused_days"] * stats.DAY:
                days = "never used" if stats.last_used(e) is None else "unused"
                out.append(
                    Proposal("retire", where.name, [name], f"{days} for {int((now - last) / stats.DAY)} days")
                )
                taken.add(name)
        rest = {n: e for n, e in skills.items() if n not in taken}
        out += [Proposal("merge", where.name, g, why) for g, why in clusters(rest, where, r)]
    return out


def extract_cases(content: str) -> dict[str, dict[str, Any]] | None:
    """The ```json block of cases: {old name: {"args": {...}, "rename": {...}}}."""
    for block in au.PROBE_FENCE.findall(content or ""):
        try:
            data = json.loads(block)
        except ValueError:
            continue
        if isinstance(data, dict) and data and all(isinstance(v, dict) for v in data.values()):
            return {
                n: {"args": dict(v.get("args") or {}), "rename": dict(v.get("rename") or {})}
                for n, v in data.items()
            }
    return None


class Curator:
    def __init__(
        self,
        *,
        world_url: str,
        llm: Any,
        model: str,
        allow: list[str],
        password: str,
        root: Path | str = SKILLS_DIR,
        runs_dir: Path | str = "runs",
        world_tag: str = "",
        r: dict[str, Any] | None = None,
    ) -> None:
        self.world_url, self.llm, self.model, self.allow, self.password = (
            world_url,
            llm,
            model,
            allow,
            password,
        )
        self.root, self.runs_dir, self.world_tag = Path(root), Path(runs_dir), world_tag
        self.rules = r or rules()
        self.run_dir = self.runs_dir / f"{time.strftime('%Y%m%d-%H%M%S')}-curate{world_tag}"
        self.run_dir.mkdir(parents=True, exist_ok=True)
        self._log = (self.run_dir / "trajectory.jsonl").open("a")

    def record(self, kind: str, **data: Any) -> None:
        self._log.write(json.dumps({"t": time.time(), "kind": kind, **data}) + "\n")
        self._log.flush()

    def run(self, apply: bool = False, now: float | None = None) -> list[dict[str, Any]]:
        """One pass: measure, propose, and with apply perform each proposal. Returns the proposals with outcomes."""
        health = stats.measure(
            self.root,
            self.runs_dir,
            window_days=self.rules["window_days"],
            reuse_min=self.rules["reuse_min"],
            now=now,
        )
        self.record("stats", stats=health)
        done = []
        for p in propose(self.root, self.rules, now):
            self.record("proposal", **asdict(p))
            acting = apply and self.performs(p.action)
            outcome = self.perform(p) if acting else "proposed"
            if acting:
                self.record(p.action, **asdict(p), outcome=outcome)
            done.append({**asdict(p), "outcome": outcome})
        summary = {"apply": apply, "rules": self.rules, "actions": done}
        (self.run_dir / "summary.json").write_text(json.dumps(summary, indent=2))
        self.record("summary", **summary)
        return done

    def performs(self, action: str) -> bool:
        """config.yaml's `curator.apply`: true for every action, or the list of those a pass performs."""
        allowed = self.rules.get("apply", True)
        return allowed is True or action in (allowed or [])

    def perform(self, p: Proposal) -> Any:
        where = self.root / p.library
        if p.action == "retire":
            library.retire(p.skills[0], where, p.why, run=self.run_dir.name)
            return "retired"
        if not self.fixtures():
            return (
                "skipped: improving and merging verify on a world with fixtures (state_save/state_load: dev)"
            )
        if p.action == "improve":
            return self.improve(where, p.skills[0])
        if p.action == "tune":
            return self.tune(where, p.skills[0])
        return self.merge(where, p.skills)

    def fixtures(self) -> bool:
        if not hasattr(self, "_fixtures"):
            names = {t.name for t in McpClient(self.world_url).list_tools()}
            self._fixtures = {"state_save", "state_load"} <= names
        return self._fixtures

    def improve(self, where: Path, name: str) -> dict[str, Any]:
        entries = reg.load(where)
        player = fresh_name("c")
        out = au.author_skill(
            entries[name].get("description") or name,
            self.world_url,
            player,
            self.password,
            int(self.rules["iterations"]),
            llm=self.llm,
            model=self.model,
            allow=self.allow,
            runs_dir=self.runs_dir,
            world_tag=self.world_tag,
            root=self.root,
            owner=owner_of(where),
            budget_s=self.rules["budget_s"],
            improve=name,
        )
        if not out.skill:
            entries = reg.load(where)
            entries[name].setdefault("curator", {})["improve_failed"] = time.strftime("%Y-%m-%dT%H:%M:%S")
            reg.save(entries, where)
        return {"player": player, "saved": out.skill, "failed": out.failed, "reason": out.reason}

    def measure(self, where: Path, name: str) -> float | None:
        """The skill's XP a minute on a fresh account: the same conditions for the old source and the revision."""
        rates = []
        for _ in range(2):
            result = run_skill(
                self.world_url,
                fresh_name("c"),
                self.password,
                name,
                {},
                self.rules["budget_s"],
                logout=True,
                skills_dir=where,
                library_dirs=library.dirs(owner_of(where)),
            )
            rate = reg.xp_rate(result.to_dict())
            if rate is not None:
                rates.append(rate)
        return statistics.median(rates) if rates and max(rates) > 0 else None

    def tune(self, where: Path, name: str) -> dict[str, Any]:
        """Try to make a working skill better; the revision must beat the old source head-to-head to stay."""
        path = where / f"{name}.py"
        source = path.read_text()
        out: dict[str, Any] = {"kept": False, "reason": None}
        old = self.measure(where, name)
        if old is None:
            out["reason"] = "skipped: it earns no XP on a fresh account, so there is nothing to compare"
        else:
            entries = reg.load(where)
            goal = (
                f"{entries[name].get('description') or name} It works, at {old:.0f} XP a minute on a fresh account: make it"
                " earn faster, doing the same job (less walking, fewer idle waits, a better target for the level)."
            )
            player = fresh_name("c")
            revised = au.author_skill(
                goal,
                self.world_url,
                player,
                self.password,
                int(self.rules["iterations"]),
                llm=self.llm,
                model=self.model,
                allow=self.allow,
                runs_dir=self.runs_dir,
                world_tag=self.world_tag,
                root=self.root,
                owner=owner_of(where),
                budget_s=self.rules["budget_s"],
                improve=name,
            )
            new = self.measure(where, name) if revised.skill else None
            out.update(old=old, new=new, player=player)
            if new is not None and new >= old * self.rules["tune_margin"]:
                out["kept"] = True
            else:
                if revised.skill:
                    shutil.copy(path, self.run_dir / f"{name}.rejected.py")
                path.write_text(source)
                out["reason"] = (
                    f"revision made {new} XP a minute against {old:.0f}" if revised.skill else revised.reason
                )
        entries = reg.load(where)
        entries[name].setdefault("curator", {})["tuned"] = time.strftime("%Y-%m-%dT%H:%M:%S")
        reg.save(entries, where)
        return out

    def merge(self, where: Path, members: list[str]) -> dict[str, Any]:
        """One model session writes the replacement; it replaces the cluster only after every case passes the
        gate. Returns what happened (the replacement's name, or the last reason it was not kept)."""
        owner, player = owner_of(where), fresh_name("c")
        run_dir = (
            self.runs_dir / f"{time.strftime('%Y%m%d-%H%M%S')}-merge-{members[0]}-{player}{self.world_tag}"
        )
        a = au.Author(
            goal=f"merge {', '.join(members)}",
            world_url=self.world_url,
            player=player,
            password=self.password,
            llm=self.llm,
            model=self.model,
            allow=self.allow,
            run_dir=run_dir,
            root=self.root,
            owner=owner,
            budget_s=self.rules["budget_s"],
        )
        obs = a.start()
        entries = reg.load(where)
        shown = [
            f"- {m}: {entries[m].get('description')} args={entries[m].get('args')} verified"
            f" {entries[m].get('verified', 0)}/{entries[m].get('runs', 0)}\n```python\n"
            f"{truncate((where / f'{m}.py').read_text(), 3000)}\n```"
            for m in members
        ]
        a.messages = [
            {
                "role": "system",
                "content": au.SYSTEM.format(
                    api=API_DOC.read_text(),
                    max_probes=au.MAX_PROBES,
                    read_only=", ".join(sorted(au.READ_ONLY)),
                ),
            },
            {
                "role": "user",
                "content": MERGE.format(
                    members="\n".join(shown),
                    names=", ".join(members),
                    player=player,
                    obs=truncate(json.dumps({k: v for k, v in obs.items() if k != "events"}), 6000),
                    tools=au.tool_reference(a.mcp, self.allow),
                    library=a.library_text(),
                ),
            },
        ]
        drafts = run_dir / "drafts"
        drafts.mkdir(exist_ok=True)
        result: dict[str, Any] = {"player": player, "run": run_dir.name, "saved": None, "reason": "no draft"}
        for iteration in range(1, int(self.rules["iterations"]) + 1):
            for _ in range(au.MAX_PROBE_TURNS + 1):
                content = a.ask()
                source, probes = au.extract_module(content), au.extract_probes(content)
                if source is None and probes is not None:
                    a.messages.append({"role": "user", "content": a.probe(probes)})
                    continue
                break
            cases = extract_cases(content)
            name, problem = self.merge_problem(source, cases, members, owner)
            a.record("draft", iteration=iteration, name=name, source=source, cases=cases, problem=problem)
            if problem:
                result["reason"] = problem
                a.messages.append({"role": "user", "content": f"Not run: {problem}. Answer again."})
                continue
            assert source and name and cases
            (drafts / f"{name}.py").write_text(source)
            runs, why = [], None
            for m in members:
                got, why, feedback = a.two_starts(drafts, name, iteration, cases[m]["args"])
                runs += got
                if why:
                    result["reason"] = f"case {m} {json.dumps(cases[m]['args'])}: {why}"
                    a.messages.append({"role": "user", "content": f"Case {m} failed. {feedback}"})
                    break
            if why:
                continue
            self.replace(where, name, source, cases, members, runs, owner or player)
            shutil.copy(where / f"{name}.py", run_dir / f"{name}.py")
            result |= {"saved": name, "reason": None}
            break
        summary = {"goal": a.goal, "player": player, "model": self.model, "members": members, **result}
        (run_dir / "summary.json").write_text(json.dumps(summary, indent=2))
        a.record("summary", **summary)
        return result

    def merge_problem(
        self, source: str | None, cases: dict[str, Any] | None, members: list[str], owner: str | None
    ) -> tuple[str | None, str | None]:
        """(name, why the merged draft cannot run): the module's shape, the save gate's static rules, and cases
        that cover the cluster with the draft's own arguments."""
        if not source:
            return None, "no ```python block in the answer"
        name, problem = au.check_module(source)
        if problem or not name:
            return name, problem
        if name in members:
            return name, f"NAME must be new, not one of {members}"
        if why := library.unparameterized(source):
            return name, why
        if inside := sorted(library.calls(source) & set(members)):
            return name, f"it calls {inside} through ctx.skill, which it replaces"
        args = set(reg.metadata(source).get("args") or {})
        if not cases or set(cases) != set(members):
            return name, f"the ```json block must hold one case for each of {members}"
        if bad := sorted({k for c in cases.values() for k in [*c["args"], *c["rename"].values()]} - args):
            return name, f"cases use {bad}, which are not in ARGS"
        # the rest of the library, less the skills built on the cluster (they call it, so they resemble it)
        rest = [
            e
            for e in library.entries(owner, self.root, include_others=True)
            if e["name"] not in members and not self.calls_any(e["name"], owner, members)
        ]
        if dup := library.duplicate_of(name, source, rest, self.rules["merge_similarity"]):
            return (
                name,
                f"near-duplicate of {dup[0]['name']!r} ({dup[1]:.2f}): cover this cluster, not that skill",
            )
        return name, None

    def calls_any(self, name: str, owner: str | None, members: list[str]) -> bool:
        where = library.resolve(name, owner, self.root, include_others=True)
        return bool(where and library.calls((where / f"{name}.py").read_text()) & set(members))

    def replace(
        self,
        where: Path,
        name: str,
        source: str,
        cases: dict[str, Any],
        members: list[str],
        runs: list[Any],
        runner: str,
    ) -> None:
        (where / f"{name}.py").write_text(source)
        for r in runs:
            reg.record(name, r, author=self.model, runner=runner, skills_dir=where, gate=True)
        for m in members:
            library.retire(
                m,
                where,
                f"merged into {name}",
                replaced_by={"name": name, **cases[m]},
                run=self.run_dir.name,
            )
