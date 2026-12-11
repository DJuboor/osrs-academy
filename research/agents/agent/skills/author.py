"""The author loop: the model writes a skill module for a goal, the runner runs it, `verify` judges, the model
revises on the evidence (traceback, log, before/after diff). Every iteration is logged to runs/ as a trajectory.

A draft is saved only through the gate (agent/skills/library.py): it must be parameterized (checked before it
runs), verify twice from different start states (the saved start state, then the state its first run left), and
not nearly duplicate a skill already kept (then the session stops and names the one to improve)."""

from __future__ import annotations

import ast
import json
import logging
import re
import shutil
import time
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from openai import APIConnectionError, APITimeoutError, InternalServerError, OpenAI

from agent.cfg import cfg_get, llm_slot
from agent.drivers import is_local, require_local
from agent.episode import reasoning_of
from agent.mcp import McpClient, McpTool
from agent.skills import API_DOC, SKILLS_DIR, library
from agent.skills import registry as reg
from agent.skills.child import EXPORTS
from agent.skills.ctx import DENIED, Ctx, ToolError
from agent.skills.runner import SkillResult, run_skill
from agent.tools import stack, truncate

log = logging.getLogger(__name__)
LLM_RETRIES = 4
NAME_RE = re.compile(r"^[a-z][a-z0-9]*(-[a-z0-9]+)*$")
FENCE = re.compile(r"```(?:python|py)\s*\n(.*?)```", re.DOTALL)
PROBE_FENCE = re.compile(r"```json\s*\n(.*?)```", re.DOTALL)
# what the author may call while looking around, before it writes: reads only, the world is not changed
READ_ONLY = {
    "observe",
    "find",
    "places",
    "wiki",
    "lookup",
    "quests",
    "quest_helper",
    "guide",
    "ge_book",
    "ge_history",
}
MAX_PROBES = 5  # calls per probe turn
MAX_PROBE_TURNS = 2  # probe turns per iteration
PROBE_MAX_CHARS = 2500

SYSTEM = """You write skills for a RuneScape-playing agent: small Python modules that act through the game's tools and
verify their own result. Below is the skill API.

Each of your answers is one of two things:
1. A look around, before writing or revising: one ```json block holding a list of up to {max_probes} read-only calls,
   e.g. [{{"tool": "find", "args": {{"name": "Oak"}}}}, {{"tool": "places", "args": {{"name": "Lumbridge"}}}}], and
   nothing else. They run as the player and the answers come back to you. Read-only tools: {read_only}. Use this to
   learn what things are called in this world, where they are, what options they offer and whether they are
   reachable, instead of guessing from memory: this world's map and names differ from the game you remember.
2. The module: exactly one ```python block holding the complete module, nothing else outside it (a sentence or two
   before the block is fine).

{api}
"""

TASK = """Goal for the new skill: {goal}

Player: {player}. Fresh observation (radius 10):
{obs}

Tools you may call through ctx.tool (name(args; * = required): what it does):
{tools}
{related}
Look around first (a ```json probe list) unless the observation already shows everything the skill needs; then write
the module. Make `verify` measure the goal itself from the two observations."""

PROBES = """Probe answers (as {player}):
{results}

Now the module (one ```python block), or another look (one ```json block)."""

FEEDBACK = """The runner ran your module as {player} with a budget of {budget_s} s. Result:
- run() returned without raising: {ok}
- verify(before, after): {verified}
- note: {note}
- error:
{error}
- skill log (last lines):
{log}
- what changed between the before and after observations: {diff}
{hint}
Revise the module (the complete module again, in one ```python block), or look around first (one ```json block of
read-only calls). Keep what worked; fix the cause, not the symptom."""

GATE = """Not run: the library keeps only general skills, and this draft is not parameterized: {reason}.
Revise the module (the complete module again, in one ```python block) so what varies between uses is an argument."""

SECOND_RUN = """It verified from the saved start state. A library skill must also work from another state that meets its
PRECONDITIONS, so it ran again at once, from the state the first run left ({start}).
"""

# the save gate's criteria, as skill_author reports which one failed
PARAMETERIZED, VERIFIED_TWICE, NOT_DUPLICATE = "parameterized", "verified twice", "not a duplicate"


@dataclass
class Authored:
    """How an author session ended: the saved skill, or the gate criterion the last draft failed and why."""

    skill: str | None
    failed: str | None = None
    reason: str | None = None


def extract_probes(content: str) -> list[dict[str, Any]] | None:
    """A ```json list of {"tool", "args"} calls, or None."""
    for block in PROBE_FENCE.findall(content or ""):
        try:
            data = json.loads(block)
        except ValueError:
            continue
        if isinstance(data, list) and data and all(isinstance(p, dict) and "tool" in p for p in data):
            return data[:MAX_PROBES]
    return None


def extract_module(content: str) -> str | None:
    blocks = FENCE.findall(content or "")
    if blocks:
        return max(blocks, key=len).strip() + "\n"
    try:
        ast.parse(content or "")
    except SyntaxError:
        return None
    return (content or "").strip() + "\n" or None


def check_module(source: str) -> tuple[str | None, str | None]:
    """(name, problem): a kebab-case NAME and the six exports, or what is missing."""
    try:
        tree = ast.parse(source)
    except SyntaxError as e:
        return None, f"SyntaxError: {e}"
    names = {
        n.id
        for node in tree.body
        if isinstance(node, ast.Assign)
        for n in node.targets
        if isinstance(n, ast.Name)
    }
    names |= {node.name for node in tree.body if isinstance(node, ast.FunctionDef)}
    missing = [e for e in EXPORTS if e not in names]
    if missing:
        return None, f"module lacks {', '.join(missing)}"
    meta = {}
    for node in tree.body:
        if (
            isinstance(node, ast.Assign)
            and isinstance(node.targets[0], ast.Name)
            and node.targets[0].id == "NAME"
        ):
            try:
                meta["NAME"] = ast.literal_eval(node.value)
            except ValueError:
                pass
    name = meta.get("NAME")
    if not isinstance(name, str) or not NAME_RE.match(name) or len(name) > 40:
        return None, 'NAME must be a kebab-case string literal, e.g. NAME = "walk-east"'
    return name, None


def item_counts(obs: dict[str, Any] | None) -> dict[str, int]:
    counts: dict[str, int] = {}
    for item in (obs or {}).get("inventory", []) or []:
        counts[item["name"]] = counts.get(item["name"], 0) + stack(item)
    return counts


def obs_diff(before: dict[str, Any] | None, after: dict[str, Any] | None) -> dict[str, Any]:
    if not before or not after:
        return {"note": "no observations (the skill did not get as far as the before snapshot)"}
    diff: dict[str, Any] = {}
    if (before.get("x"), before.get("y"), before.get("z")) != (
        after.get("x"),
        after.get("y"),
        after.get("z"),
    ):
        diff["position"] = [
            [before.get("x"), before.get("y"), before.get("z")],
            [after.get("x"), after.get("y"), after.get("z")],
        ]
    xp = {
        s: after["skills"][s]["xp"] - before.get("skills", {}).get(s, {}).get("xp", 0)
        for s in after.get("skills", {})
        if after["skills"][s]["xp"] != before.get("skills", {}).get(s, {}).get("xp", 0)
    }
    if xp:
        diff["xp"] = xp
    b, a = item_counts(before), item_counts(after)
    inv = {n: a.get(n, 0) - b.get(n, 0) for n in set(a) | set(b) if a.get(n, 0) != b.get(n, 0)}
    if inv:
        diff["inventory"] = inv
    if before.get("hitpoints") != after.get("hitpoints"):
        diff["hitpoints"] = [before.get("hitpoints"), after.get("hitpoints")]
    if after.get("dialogue") or after.get("open"):
        diff["dialogue_open"] = truncate(json.dumps(after.get("dialogue") or after.get("open")), 300)
    return diff or {"note": "nothing changed"}


def verify_hint(diff: dict[str, Any]) -> str:
    """run() finished and verify said no: an empty diff means the work did not happen; a non-empty one means verify
    may be checking the wrong thing (the shrimp skill looked for "Shrimps" while the diff said "Raw shrimps")."""
    if diff == {"note": "nothing changed"}:
        return "run() finished and verify said no, and nothing changed between the snapshots: it did not do the work (read the log).\n"
    changed = ", ".join(
        f"{k}: {json.dumps(v)}" for k, v in diff.items() if k in ("xp", "inventory", "position")
    )
    return (
        f"run() finished and things changed ({changed or 'see the diff'}) but verify said no. If that change is the "
        "goal, verify checks the wrong thing: names in verify must match the names in the diff exactly.\n"
    )


def signatures(tools: list[McpTool], allow: list[str]) -> str:
    """`name(arg*, arg)` for every allowlisted tool a skill may call (* = required), comma-separated."""
    by_name = {t.name: t for t in tools}
    out = []
    for name in allow:
        tool = by_name.get(name)
        if tool is None or name in DENIED:
            continue
        required = set(tool.input_schema.get("required", []))
        props = [p for p in tool.input_schema.get("properties", {}) if p != "player"]
        out.append(f"{name}({', '.join(p + ('*' if p in required else '') for p in props)})")
    return ", ".join(out)


def tool_reference(mcp: McpClient, allow: list[str]) -> str:
    lines = []
    by_name = {t.name: t for t in mcp.list_tools()}
    for name in allow:
        tool = by_name.get(name)
        if tool is None or name in DENIED:
            continue
        props = tool.input_schema.get("properties", {})
        required = set(tool.input_schema.get("required", []))
        params = ", ".join(f"{p}{'*' if p in required else ''}" for p in props if p != "player")
        lines.append(f"- {name}({params}): {tool.description.strip().splitlines()[0][:220]}")
    return "\n".join(lines)


def slug(text: str) -> str:
    words = re.findall(r"[a-z0-9]+", text.lower())[:4]
    return "-".join(words) or "skill"


class Author:
    def __init__(
        self,
        *,
        goal: str,
        world_url: str,
        player: str,
        password: str,
        llm: OpenAI,
        model: str,
        allow: list[str],
        run_dir: Path,
        root: Path = SKILLS_DIR,
        owner: str | None = None,
        budget_s: float = 240,
        max_tokens: int = 3000,
        temperature: float = 0.3,
        result_max_chars: int = 6000,
        improve: str | None = None,
        seed: str | None = None,
        reference: str | None = None,
    ) -> None:
        self.goal, self.world_url, self.player, self.password = goal, world_url, player, password
        self.improve, self.seed, self.reference = improve, seed, reference
        self.llm, self.model, self.allow = llm, model, allow
        self.root, self.owner, self.budget_s = Path(root), owner, budget_s
        self.library = library.dirs(owner, self.root)  # what ctx.skill resolves: own, then the commons
        self.home = library.home(owner, self.root)  # where a new skill lands
        # an improved skill is rewritten where it lives (own library, the commons or another character's)
        found = library.resolve(improve, owner, self.root, include_others=True) if improve else None
        self.improve_dir = found or self.home
        self.max_tokens, self.temperature, self.result_max_chars = max_tokens, temperature, result_max_chars
        self.run_dir = run_dir
        self.run_dir.mkdir(parents=True, exist_ok=True)
        self._log = (run_dir / "trajectory.jsonl").open("a")
        self.mcp = McpClient(world_url)
        self.messages: list[dict[str, Any]] = []
        self.usage = {"prompt_tokens": 0, "completion_tokens": 0}
        base = str(getattr(llm, "base_url", ""))
        if library.COMMONS in (self.home.name, self.improve_dir.name):
            require_local("a skill for the shared library", base)  # research data: local models only
        self.driver = {"url": base, "model": model, "local": is_local(base)}  # every run records its driver

    def record(self, kind: str, **data: Any) -> None:
        self._log.write(json.dumps({"t": time.time(), "kind": kind, **data}) + "\n")
        self._log.flush()

    def ask(self) -> str:
        t0 = time.time()
        for attempt in range(LLM_RETRIES):
            try:
                with llm_slot():
                    response = self.llm.chat.completions.create(
                        model=self.model,
                        messages=self.messages,
                        max_tokens=self.max_tokens,
                        temperature=self.temperature,
                        extra_body={"chat_template_kwargs": {"enable_thinking": False}},
                    )
                break
            except (APIConnectionError, APITimeoutError, InternalServerError) as e:
                self.record("llm_error", error=type(e).__name__, attempt=attempt + 1)
                if attempt + 1 == LLM_RETRIES:
                    raise
                time.sleep(15 * (attempt + 1))
        choice = response.choices[0]
        if response.usage:
            self.usage["prompt_tokens"] += response.usage.prompt_tokens
            self.usage["completion_tokens"] += response.usage.completion_tokens
        content = choice.message.content or ""
        self.record(
            "llm",
            content=content,
            reasoning=reasoning_of(choice.message),
            tool_calls=[],
            finish_reason=choice.finish_reason,
            usage=response.usage.model_dump() if response.usage else None,
            elapsed_s=round(time.time() - t0, 3),
        )
        self.messages.append({"role": "assistant", "content": content})
        return content

    def library_text(self) -> str:
        """Every verified skill a new one can call with ctx.skill, one line each."""
        lines = [
            f"- {e['name']}({', '.join(e.get('args') or {})}): {e.get('description')}"
            for e in library.entries(self.owner, self.root)
            if e.get("verified")
        ]
        return (
            "Verified skills you can call with ctx.skill(name, **args):\n" + "\n".join(lines) + "\n"
            if lines
            else ""
        )

    def seed_text(self) -> str:
        """A bot script that ran well, offered as the starting point: the skill is that routine made general."""
        return (
            "\nStart from this script, which ran as the character's bot. Keep its routine; make it a skill: a"
            " NAME, arguments for what varies (no target or place baked in), and a verify that checks the"
            f" result.\n```python\n{truncate(self.seed or '', 6000)}\n```\n"
        )

    def reference_text(self) -> str:
        """Reference material to learn from, not to copy: e.g. the world's own scripted bot for this activity, which
        acts through server internals the skill does not have; its places, names and routine still apply."""
        if not self.reference:
            return ""
        return (
            "\nReference: how this world's own scripted bot does a similar job. It runs inside the server, so its calls"
            " (and shortcuts like adding items to the bank directly) are not available to you: use only ctx.tool. Its"
            " tiles, zones, object and item names and its routine are this world's own and worth reusing.\n"
            f"```\n{truncate(self.reference, 6000)}\n```\n"
        )

    def improve_text(self) -> str:
        """The skill to improve: its source and how it last did, so the revision starts from what failed."""
        entry = reg.load(self.improve_dir).get(self.improve or "", {})
        path = self.improve_dir / f"{self.improve}.py"
        if not path.exists():
            return ""
        return (
            f"Improve the skill {self.improve}: keep NAME = {self.improve!r} so the fix replaces it. It has verified "
            f"{entry.get('verified', 0)}/{entry.get('runs', 0)} runs; last note: {entry.get('last_note')}; last "
            f"error: {truncate(str(entry.get('last_error')), 800)}\nIts source:\n```python\n"
            f"{truncate(path.read_text(), 4000)}\n```\n"
        )

    def related_text(self) -> str:
        hits = library.search(self.goal, self.owner, self.root, k=3, include_others=False)
        if not hits:
            return ""
        lines = ["Skills already in the library that look related (reuse their working parts):"]
        for h in hits:
            lines.append(
                f"- {h['name']}: {h.get('description')} args={h.get('args')} verified {h['verified']}/{h['runs']}"
            )
        where = library.resolve(hits[0]["name"], self.owner, self.root)
        best = (where or self.root) / f"{hits[0]['name']}.py"
        if best.exists():
            lines.append(f"Source of {hits[0]['name']}:\n```python\n{truncate(best.read_text(), 3000)}\n```")
        return "\n".join(lines) + "\n"

    def start(self) -> dict[str, Any]:
        """Log in and observe; on a world with fixtures (dev) save the state every draft runs from, so a death or a
        lost tool in one attempt does not poison the next. Returns the observation."""
        login = self.mcp.call("login", {"username": self.player, "password": self.password})
        self.record("login", result=login)
        if login.startswith("error:"):
            raise SystemExit(f"login failed: {login}")
        obs = self.mcp.call_json("observe", {"player": self.player, "radius": 10})
        self.record("observe", obs=obs, when="start")
        self.start_state = None
        if "state_save" in {t.name for t in self.mcp.list_tools()}:
            self.start_state = f"author-{time.strftime('%Y%m%d-%H%M%S')}-{self.player}".lower()[:64]
            self.record(
                "state_save",
                result=self.mcp.call("state_save", {"player": self.player, "name": self.start_state}),
            )
        return obs

    def run(self, max_iterations: int = 4) -> Authored:
        started = time.time()
        obs = self.start()
        shown = {k: v for k, v in obs.items() if k != "events"}
        self.messages = [
            {
                "role": "system",
                "content": SYSTEM.format(
                    api=API_DOC.read_text(), max_probes=MAX_PROBES, read_only=", ".join(sorted(READ_ONLY))
                ),
            },
            {
                "role": "user",
                "content": TASK.format(
                    goal=self.goal,
                    player=self.player,
                    obs=truncate(json.dumps(shown), self.result_max_chars),
                    tools=tool_reference(self.mcp, self.allow),
                    related=self.library_text()
                    + self.reference_text()
                    + (
                        self.improve_text()
                        if self.improve
                        else self.seed_text()
                        if self.seed
                        else self.related_text()
                    ),
                ),
            },
        ]
        drafts = self.run_dir / "drafts"
        drafts.mkdir(exist_ok=True)
        saved: str | None = None
        failed, reason = VERIFIED_TWICE, "no draft ran"
        iterations = 0
        for iterations in range(1, max_iterations + 1):
            for _ in range(MAX_PROBE_TURNS + 1):
                content = self.ask()
                source = extract_module(content)
                probes = extract_probes(content)
                if source is None and probes is not None:
                    self.messages.append({"role": "user", "content": self.probe(probes)})
                    continue
                break
            name, problem = check_module(source) if source else (None, "no ```python block in the answer")
            self.record("draft", iteration=iterations, name=name, source=source, problem=problem)
            if problem:
                failed, reason = VERIFIED_TWICE, f"the last draft could not be loaded: {problem}"
                self.messages.append(
                    {
                        "role": "user",
                        "content": f"That module cannot be loaded: {problem}. Answer with the complete module in one "
                        "```python block, with NAME, DESCRIPTION, ARGS, TAGS, PRECONDITIONS, run and verify.",
                    }
                )
                continue
            assert source and name
            if why := library.unparameterized(source):
                failed, reason = PARAMETERIZED, why
                self.record("gate", iteration=iterations, name=name, failed=failed, reason=reason)
                self.messages.append({"role": "user", "content": GATE.format(reason=why)})
                continue
            if dup := self.duplicate(name, source):
                failed, reason = NOT_DUPLICATE, dup
                self.record("gate", iteration=iterations, name=name, failed=failed, reason=reason)
                break  # the capability is kept already: the caller improves that skill instead
            (drafts / f"{name}.py").write_text(source)
            log.info("iteration %d: running draft %s (budget %ss)", iterations, name, self.budget_s)
            results, why, feedback = self.two_starts(drafts, name, iterations)
            if why:
                failed, reason = VERIFIED_TWICE, why
                self.messages.append({"role": "user", "content": feedback})
                continue
            saved = self.save(name, source, results)
            failed = reason = None
            break
        outcome = Authored(saved, failed, reason)
        summary = {
            "goal": self.goal,
            "player": self.player,
            "model": self.model,
            "driver": self.driver,
            "outcome": "saved" if saved else "rejected",
            "skill": saved,
            "failed": failed,
            "reason": reason,
            "iterations": iterations,
            "elapsed_s": round(time.time() - started, 1),
            "usage": self.usage,
        }
        (self.run_dir / "summary.json").write_text(json.dumps(summary, indent=2))
        self.record("summary", **summary)
        return outcome

    def two_starts(
        self, drafts: Path, name: str, iteration: int, args: dict[str, Any] | None = None
    ) -> tuple[list[SkillResult], str | None, str]:
        """The gate's run criterion: verify from the saved start state, then at once from the state that run left
        (identical start snapshots mean the first run changed nothing). Returns the runs, why it failed (None when
        it passed) and the feedback for the model."""
        if self.start_state:
            self.mcp.call("login", {"username": self.player, "password": self.password})
            loaded = self.mcp.call("state_load", {"player": self.player, "name": self.start_state})
            self.record("state_load", iteration=iteration, result=loaded)
        first = self.run_draft(drafts, name, iteration, "start", args)
        if not first.verified:
            return [first], "no draft verified even once", self.feedback(first)
        second = self.run_draft(drafts, name, iteration, "after the first run", args)
        moved = obs_diff(first.before, second.before)
        if moved == {"note": "nothing changed"}:
            why = (
                "verify said yes although the first run changed nothing (the second run started from the same"
                " state), so verify does not measure the goal"
            )
            feedback = (
                f"Not kept: {why}. Make verify measure the goal itself from the before snapshot, and make run do"
                " the work."
            )
            return [first, second], why, feedback
        if not second.verified:
            why = "it verified from the saved start state but not from the state its first run left"
            return [first, second], why, SECOND_RUN.format(start=json.dumps(moved)) + self.feedback(second)
        return [first, second], None, ""

    def run_draft(
        self, drafts: Path, name: str, iteration: int, start: str, args: dict[str, Any] | None = None
    ) -> SkillResult:
        result = run_skill(
            self.world_url,
            self.player,
            self.password,
            name,
            args or {},
            self.budget_s,
            skills_dir=drafts,
            library_dirs=self.library,
        )
        self.record(
            "skill_run", iteration=iteration, name=name, start=start, args=args or {}, result=result.to_dict()
        )
        log.info(
            "iteration %d (%s): ok=%s verified=%s elapsed=%ss note=%s",
            iteration,
            start,
            result.ok,
            result.verified,
            result.elapsed_s,
            result.note,
        )
        return result

    def duplicate(self, name: str, source: str) -> str | None:
        """Why this draft is a near-duplicate of a kept skill (own, commons or another character's), or None."""
        threshold = float(cfg_get("skills", "duplicate_threshold"))
        kept = library.entries(self.owner, self.root, include_others=True)
        hit = library.duplicate_of(name, source, kept, threshold, improving=self.improve)
        if hit is None:
            return None
        other, score = hit
        where = "" if other["library"] in ("own", library.COMMONS) else f" (in {other['library']}'s library)"
        return (
            f"near-duplicate of {other['name']!r}{where}, similarity {score:.2f} >= {threshold}: improve it instead,"
            f" skill_author(goal, improve={other['name']!r})"
        )

    def probe(self, probes: list[dict[str, Any]]) -> str:
        """Run the model's read-only calls as the player and hand the answers back. The world may have logged the
        bot out since the last run (idle, restart), so log in again first; login is idempotent."""
        self.mcp.call("login", {"username": self.player, "password": self.password})
        ctx = Ctx(self.mcp, self.player, deadline=time.time() + 120)
        results = []
        for p in probes:
            tool, args = str(p.get("tool")), p.get("args") or {}
            if tool not in READ_ONLY or not isinstance(args, dict):
                answer: Any = (
                    f"error: {tool} is not a read-only probe; probes may use {', '.join(sorted(READ_ONLY))}"
                )
            else:
                try:
                    answer = ctx.tool(tool, **args)
                except (ToolError, TypeError) as e:
                    answer = f"error: {e}"
            self.record("probe", tool=tool, args=args, result=answer)
            text = answer if isinstance(answer, str) else json.dumps(answer)
            results.append(f"- {tool}({json.dumps(args)}):\n{truncate(text, PROBE_MAX_CHARS)}")
        return PROBES.format(player=self.player, results="\n".join(results))

    def save(self, name: str, source: str, results: list[SkillResult]) -> str:
        where = self.improve_dir if name == self.improve else self.home
        where.mkdir(parents=True, exist_ok=True)
        (where / f"{name}.py").write_text(source)
        for result in results:
            reg.record(
                name, result, author=self.model, runner=self.owner or self.player, skills_dir=where, gate=True
            )
        shutil.copy(where / f"{name}.py", self.run_dir / f"{name}.py")
        return name

    def feedback(self, result: SkillResult) -> str:
        hint = ""
        if result.error and "budget" in result.error:
            hint = "The skill ran out of time: it must watch ctx.time_left() and stop before the deadline.\n"
        elif "Nothing named" in "\n".join([result.error or "", *result.log]):
            hint = (
                "A target was not within interact's radius: do not guess names or coordinates; ask "
                'ctx.tool("find", name=...) (whole world, with options and reachable), travel_to its x, y, then interact.\n'
            )
        elif result.ok and not result.verified:
            hint = verify_hint(obs_diff(result.before, result.after))
        return FEEDBACK.format(
            player=self.player,
            budget_s=self.budget_s,
            ok=result.ok,
            verified=result.verified,
            note=result.note,
            error=truncate(result.error or "none", 2500),
            log="\n".join(result.log[-15:]) or "(empty)",
            diff=json.dumps(obs_diff(result.before, result.after)),
            hint=hint,
        )


def author_skill(
    goal_text: str,
    world_url: str,
    player: str,
    password: str,
    max_iterations: int = 4,
    *,
    llm: OpenAI,
    model: str,
    allow: list[str],
    runs_dir: Path | str = "runs",
    world_tag: str = "",
    root: Path | str = SKILLS_DIR,
    owner: str | None = None,
    budget_s: float = 240,
    improve: str | None = None,
    seed: str | None = None,
    reference: str | None = None,
) -> Authored:
    """Author a skill for `goal_text` as `player` into `owner`'s library (the commons without one); returns the
    saved skill, or the gate criterion the last draft failed after max_iterations."""
    run_dir = (
        Path(runs_dir) / f"{time.strftime('%Y%m%d-%H%M%S')}-author-{slug(goal_text)}-{player}{world_tag}"
    )
    author = Author(
        goal=goal_text,
        world_url=world_url,
        player=player,
        password=password,
        llm=llm,
        model=model,
        allow=allow,
        run_dir=run_dir,
        root=Path(root),
        owner=owner,
        budget_s=budget_s,
        improve=improve,
        seed=seed,
        reference=reference,
    )
    log.info("authoring %r as %s; run=%s", goal_text, player, run_dir)
    return author.run(max_iterations)
