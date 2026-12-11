"""The resident's skill library: search it, run a skill on yourself, start one on an alt, run throwaway code,
author a new skill or improve one that failed. A thin layer over `agent.skills` for one character (`owner`): names
resolve own library -> commons -> other characters' libraries, every run is recorded under the owner (an alt's
too) and may promote a fellow character's skill to the commons. Results are rendered for the model; tests inject a
fake with the same methods."""

from __future__ import annotations

import difflib
import json
from pathlib import Path
from typing import Any, Protocol

from agent.cfg import cfg_get
from agent.skills import SKILLS_DIR, author, library, runner


class SkillHandle(Protocol):
    def status(self) -> Any: ...
    def result(self) -> Any: ...
    def stop(self) -> Any: ...


class RecordedHandle:
    """An alt's skill run: recorded (under the alt's owner) once, when its result is first collected."""

    def __init__(self, handle: runner.SkillHandle, record: Any) -> None:
        self._handle, self._record, self._done = handle, record, False

    def status(self) -> Any:
        return self._handle.status()

    def result(self) -> Any:
        return self._finish(self._handle.result())

    def stop(self) -> Any:
        return self._finish(self._handle.stop())

    def pause(self) -> None:
        self._handle.pause()

    def resume(self) -> None:
        self._handle.resume()

    def _finish(self, result: Any) -> Any:
        if not self._done:
            self._done = True
            self._record(result)
        return result


class Skills:
    available = True

    def __init__(
        self,
        world_url: str,
        *,
        llm: Any,
        model: str,
        allow: list[str],
        runs_dir: Path | str,
        world_tag: str = "",
        root: Path | str = SKILLS_DIR,
        owner: str | None = None,
    ) -> None:
        self.world_url, self.llm, self.model, self.allow = world_url, llm, model, allow
        self.runs_dir, self.world_tag, self.root, self.owner = runs_dir, world_tag, Path(root), owner

    def search(self, query: str, k: int = 8) -> str:
        hits = library.search(query, self.owner, self.root, k)
        lines = [
            f"- {e['name']} [{e['library']}] args={json.dumps(e.get('args') or {})} verified"
            f" {e.get('verified', 0)}/{e.get('runs', 0)}: {e.get('description')}"
            for e in hits
        ]
        return "\n".join(lines) or "(no skills)"

    def closest_source(self, script: str) -> tuple[str, float] | None:
        """The library skill whose source is most like this script (difflib ratio over the code), or None."""
        best = None
        for e in library.entries(self.owner, self.root, include_others=True):
            where = self._where(e["name"])
            source = where / f"{e['name']}.py" if where else None
            if source and source.exists():
                ratio = difflib.SequenceMatcher(None, script, source.read_text()).ratio()
                if best is None or ratio > best[1]:
                    best = (e["name"], ratio)
        return best

    def _where(self, name: str) -> Path | None:
        return library.resolve(name, self.owner, self.root, include_others=True)

    def _record(self, name: str, where: Path, result: Any) -> str:
        return library.record_run(name, where, result, runner=self.owner, model=self.model, root=self.root)

    def _follow(self, name: str, args: dict[str, Any]) -> tuple[str, dict[str, Any]]:
        """A name a merge retired runs its replacement (library.follow)."""
        return library.follow(name, args, library.reach(self.owner, self.root, include_others=True))

    def run(self, player: str, password: str, name: str, args: dict[str, Any], budget_s: int) -> str:
        name, args = self._follow(name, args)
        where = self._where(name)
        if where is None:
            return (
                f"error: no skill named {name!r} in the library. skills_search lists what exists; one-off work is"
                " run_code; a reusable routine is skill_author(goal)."
            )
        result = runner.run_skill(
            self.world_url,
            player,
            password,
            name,
            args,
            budget_s,
            skills_dir=where,
            library_dirs=library.dirs(self.owner, self.root),
        )
        promoted = self._record(name, where, result)
        text = _render(result) + _messages(result) + (f"\n{promoted}" if promoted else "")
        if not result.verified:
            text += (
                f"\nThe run did not verify. To fix the skill rather than work around it: skill_author(goal,"
                f" improve={name!r}) starts from its source and this failure."
            )
        return text

    def start(
        self, player: str, password: str, name: str, args: dict[str, Any], budget_s: int
    ) -> SkillHandle:
        name, args = self._follow(name, args)
        where = self._where(name)
        if where is None:
            raise FileNotFoundError(
                f"no skill named {name!r} in the library; skills_search, or skill_author(goal)"
            )
        handle = runner.start_skill(
            self.world_url,
            player,
            password,
            name,
            args,
            budget_s,
            skills_dir=where,
            library_dirs=library.dirs(self.owner, self.root),
        )
        return RecordedHandle(handle, lambda result: self._record(name, where, result))

    def start_code(self, player: str, password: str, script: str, budget_s: int) -> SkillHandle:
        """A script as a background bot on `player` (the character itself, or an alt); nothing is saved."""
        return runner.start_code(
            self.world_url,
            player,
            password,
            script,
            budget_s,
            library_dirs=library.dirs(self.owner, self.root),
        )

    def run_code(self, player: str, password: str, script: str, budget_s: int | None = None) -> str:
        """A throwaway body for run(ctx), run out of process like a skill; nothing is saved."""
        result = runner.run_code(
            self.world_url,
            player,
            password,
            script,
            budget_s or cfg_get("skills", "run_code_budget_s"),
            library_dirs=library.dirs(self.owner, self.root),
        )
        lines = [f"returned: {result.note}" if result.ok else f"error: {_short(result.error or '')}"]
        if result.log:
            lines.append("log (last lines):\n" + "\n".join(result.log[-12:]))
        lines.append(f"changed: {json.dumps(author.obs_diff(result.before, result.after))}")
        lines.append(f"elapsed: {result.elapsed_s} s")
        return "\n".join(lines) + _messages(result)

    def author_skill(
        self,
        goal_text: str,
        player: str,
        password: str,
        improve: str | None = None,
        max_iterations: int = 4,
        seed: str | None = None,
    ) -> str:
        out = author.author_skill(
            goal_text,
            self.world_url,
            player,
            password,
            max_iterations,
            llm=self.llm,
            model=self.model,
            allow=self.allow,
            runs_dir=self.runs_dir,
            world_tag=self.world_tag,
            root=self.root,
            owner=self.owner,
            improve=improve,
            seed=seed,
        )
        if out.skill:
            verb = "improved" if improve else "wrote"
            return (
                f"ok: {verb} skill {out.skill!r}; it verified twice, from two start states, and is in your library."
                " Run it with skill_run or give it to an alt with alt_start"
            )
        advice = {
            author.PARAMETERIZED: "Write the goal as a general routine (what varies is an argument), or do this"
            " one-off with run_code.",
            author.NOT_DUPLICATE: "The library has this already: run that skill, or improve it.",
            author.VERIFIED_TWICE: "Make the goal smaller or clearer, or improve a related skill.",
        }
        return f"error: not saved, it failed the gate's {out.failed!r} rule: {out.reason}. {advice[out.failed or author.VERIFIED_TWICE]}"


def _render(value: Any) -> str:
    """Dataclasses, dicts, lists and strings all become readable text for the model."""
    if value is None:
        return "ok"
    if isinstance(value, str):
        return value
    if hasattr(value, "__dataclass_fields__"):
        # a skill result: the error first (an alt's note is cut at 800 chars and the model must see why its script
        # died), the snapshots as what changed, never raw (thorn's alt tracebacks were cut off behind `before`)
        fields = {k: getattr(value, k) for k in value.__dataclass_fields__}
        before, after = fields.pop("before", None), fields.pop("after", None)
        fields.pop("messages", None)
        order = ["error", "note", "ok", "verified", "log", "elapsed_s"]
        lines = [f"{k}: {_short(fields[k])}" for k in order if fields.get(k) not in (None, "", [], {})]
        lines += [
            f"{k}: {_short(v)}" for k, v in fields.items() if k not in order and v not in (None, "", [], {})
        ]
        if before is not None and after is not None:
            lines.append(f"changed: {json.dumps(author.obs_diff(before, after))}")
        return "\n".join(lines)
    if isinstance(value, list):
        return (
            "\n".join(_render(v) if not isinstance(v, (str, int, float)) else str(v) for v in value)
            or "(none)"
        )
    if isinstance(value, dict):
        return "\n".join(f"{k}: {_short(v)}" for k, v in value.items())
    return str(value)


def _short(value: Any, limit: int = 1500) -> str:
    text = value if isinstance(value, str) else repr(value)
    return text if len(text) <= limit else text[:limit] + f"...[{len(text) - limit} more chars]"


def _messages(result: Any) -> str:
    """The chat and PMs a run's own tool calls consumed, as JSON strings: the resident's inbox scans tool results
    for them, and without this line they would be lost with the child process."""
    msgs = getattr(result, "messages", None) or []
    return f"\nmessages: {json.dumps(msgs)}" if msgs else ""
