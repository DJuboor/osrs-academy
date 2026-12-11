"""Run a skill module out of process against a world, with a hard kill at the budget.

`run_skill(...)` blocks and returns a SkillResult; `start_skill(...)` returns a SkillHandle for a skill an alt
runs for a long time (`status()`, `result()`, `stop()`); `run_code(...)` runs a throwaway body the same way and
saves nothing. The child logs the player in if needed and never logs
it out unless `logout=True`: the caller owns the bot.

The child is model-written code, so it gets no secret: a minimal environment (no operator token, player token,
password or model key), the world only through this process's WorldProxy for its one character, and, where this process
is root (the residents' container), an unprivileged user that can neither read this process's environment nor write
the shared library."""

from __future__ import annotations

import ast
import json
import os
import pwd
import shutil
import signal
import subprocess
import sys
import tempfile
import textwrap
import time
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Any

from agent.skills import SKILLS_DIR
from agent.skills.proxy import WorldProxy

CHILD = Path(__file__).resolve().parent / "child.py"
DEFAULT_GRACE_S = 20.0
WORLD_WAIT_S = 300  # a world restart is waited out this long (by the proxy) before a tool call fails
# all a child's environment takes from this one's: no credential passes (C1)
CHILD_ENV = ("PATH", "LANG", "LC_ALL", "TZ", "OSRS_AGENT_CONFIG")
CHILD_USER = "nobody"  # who a child runs as where this process is root
CODE_NAME = "run-code"
# run_code's body becomes run(ctx) of a module the child loads like any skill; run comes last so a traceback's
# line number is the script's own plus a fixed offset
CODE_MODULE = """NAME = "run-code"
DESCRIPTION = "a throwaway script (run_code)"
ARGS = {{}}
TAGS = []
PRECONDITIONS = ""


def verify(before, after):
    return False


def run(ctx):
{body}
"""


@dataclass
class SkillResult:
    ok: bool = False  # run() returned without raising
    verified: bool = False  # verify(before, after) said yes
    note: str | None = None
    log: list[str] = field(default_factory=list)
    messages: list[str] = field(
        default_factory=list
    )  # game messages (chat, PMs) the run's tool calls consumed
    elapsed_s: float = 0.0
    before: dict[str, Any] | None = None
    after: dict[str, Any] | None = None
    error: str | None = None

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)


class SkillHandle:
    def __init__(
        self,
        proc: subprocess.Popen,
        workdir: Path,
        budget_s: float,
        grace_s: float,
        proxy: WorldProxy | None = None,
    ) -> None:
        self._proc, self._dir, self._proxy = proc, workdir, proxy
        self._budget_s, self._grace_s = budget_s, grace_s
        self.started = time.time()
        self._result: SkillResult | None = None

    @property
    def running(self) -> bool:
        return self._proc.poll() is None

    def log(self) -> list[str]:
        path = self._dir / "log.txt"
        return path.read_text().splitlines() if path.exists() else []

    def status(self) -> dict[str, Any]:
        return {
            "running": self.running,
            "elapsed_s": round(time.time() - self.started, 1),
            "log_tail": self.log()[-5:],
        }

    def result(self) -> SkillResult:
        """Wait for the child: it gets budget_s + grace to finish on its own, then SIGTERM, then SIGKILL."""
        if self._result is not None:
            return self._result
        remaining = self._budget_s + self._grace_s - (time.time() - self.started)
        try:
            self._proc.wait(timeout=max(0.0, remaining))
        except subprocess.TimeoutExpired:
            self._terminate("killed: budget spent and the skill did not stop")
        return self._collect("killed: budget spent")

    def pause(self) -> None:
        """Freeze the child (SIGSTOP) while the character acts for itself; resume() continues it."""
        if self.running:
            self._proc.send_signal(signal.SIGSTOP)

    def resume(self) -> None:
        if self.running:
            self._proc.send_signal(signal.SIGCONT)

    def stop(self) -> SkillResult:
        """Ask the child to stop (its finally clauses, after-observation and verify still run), then collect."""
        if self._result is not None:
            return self._result
        if self.running:
            self._terminate("killed: did not stop when asked")
        return self._collect("stopped by the caller")

    def _terminate(self, kill_reason: str) -> None:
        if not self.running:
            return
        self._proc.send_signal(signal.SIGTERM)
        try:
            self._proc.wait(timeout=self._grace_s)
        except subprocess.TimeoutExpired:
            self._proc.kill()
            self._proc.wait()
            self._kill_reason = kill_reason

    def _collect(self, fallback_error: str) -> SkillResult:
        if self._proxy is not None:
            self._proxy.close()
            self._proxy = None
        path = self._dir / "result.json"
        if path.exists():
            self._result = SkillResult(**json.loads(path.read_text()))
        else:
            stderr_path = self._dir / "stderr.txt"
            stderr = stderr_path.read_text(errors="replace")[-2000:] if stderr_path.exists() else ""
            error = getattr(self, "_kill_reason", None) or (
                fallback_error
                if self._proc.returncode is None or self._proc.returncode < 0
                else f"the skill process exited with code {self._proc.returncode} before writing a result"
            )
            if stderr.strip():
                error += "\n" + stderr
            self._result = SkillResult(log=self.log(), error=error)
        self._result.elapsed_s = self._result.elapsed_s or round(time.time() - self.started, 2)
        return self._result


def start_skill(
    world_url: str,
    player: str,
    password: str,
    name: str,
    args: dict[str, Any] | None = None,
    budget_s: float = 300,
    *,
    skills_dir: Path | str = SKILLS_DIR,
    library_dirs: list[Path] | None = None,
    logout: bool = False,
    grace_s: float = DEFAULT_GRACE_S,
    tool_timeout_s: float = 180,
) -> SkillHandle:
    workdir = Path(tempfile.mkdtemp(prefix=f"skill-{name}-"))
    proxy = WorldProxy(
        world_url, player, password, logout=logout, timeout_s=tool_timeout_s, retry_s=WORLD_WAIT_S
    )
    spec = {
        "world_url": proxy.url,
        "player": player,
        "name": name,
        "args": args or {},
        "budget_s": budget_s,
        "skills_dir": str(Path(skills_dir).resolve()),
        # where ctx.skill finds the skills a skill calls, in order (own library, then the commons); a draft or a
        # script runs from its own dir with the library beside it
        "library_dirs": [str(Path(d).resolve()) for d in (library_dirs or [skills_dir])],
        "logout": logout,
        # the proxy waits out a world restart itself: the child waits for it that long and more
        "tool_timeout_s": tool_timeout_s + WORLD_WAIT_S + 30,
        "log_path": str(workdir / "log.txt"),
        "result_path": str(workdir / "result.json"),
    }
    user = child_user()
    if user is not None:
        os.chown(workdir, *user)
    try:
        proc = subprocess.Popen(
            [sys.executable, "-I", str(CHILD)],
            stdin=subprocess.PIPE,
            stdout=subprocess.DEVNULL,
            stderr=(workdir / "stderr.txt").open("w"),
            cwd=str(CHILD.parent.parent.parent),
            env=child_env(workdir),
            **({"user": user[0], "group": user[1], "extra_groups": []} if user is not None else {}),
        )
        # the spec (the proxy's secret address) goes by pipe, never to a file another skill could read
        assert proc.stdin is not None
        proc.stdin.write(json.dumps(spec).encode())
        proc.stdin.close()
    except BaseException:
        proxy.close()
        raise
    return SkillHandle(proc, workdir, budget_s, grace_s, proxy)


def child_env(workdir: Path) -> dict[str, str]:
    """A child's whole environment: a path, a locale and the agent config's location, its home its own run dir."""
    return {k: os.environ[k] for k in CHILD_ENV if k in os.environ} | {"HOME": str(workdir)}


def child_user() -> tuple[int, int] | None:
    """The uid and gid a child runs as: an unprivileged one where this process is root (it reads neither this process's
    /proc environment nor the library it may not write), else None for this process's own."""
    if os.geteuid() != 0:
        return None
    try:
        entry = pwd.getpwnam(CHILD_USER)
    except KeyError:
        return 65534, 65534
    return entry.pw_uid, entry.pw_gid


def run_skill(
    world_url: str,
    player: str,
    password: str,
    name: str,
    args: dict[str, Any] | None = None,
    budget_s: float = 300,
    **kw: Any,
) -> SkillResult:
    return start_skill(world_url, player, password, name, args, budget_s, **kw).result()


def run_code(
    world_url: str,
    player: str,
    password: str,
    script: str,
    budget_s: float = 120,
    **kw: Any,
) -> SkillResult:
    """Run `script` as the body of `run(ctx)` (same child, budget and kill as a skill) and keep nothing: the module
    lives in a temporary directory for the run. The result's note is what the body returned. A script that is the
    whole `def run(ctx):` itself runs as written; wrapped, it would only define a run nobody calls."""
    code_dir = code_dir_for(script, "code-")
    try:
        return run_skill(world_url, player, password, CODE_NAME, {}, budget_s, skills_dir=code_dir, **kw)
    finally:
        shutil.rmtree(code_dir, ignore_errors=True)


def code_dir_for(script: str, prefix: str) -> Path:
    """A temporary directory holding the script as a skill module, readable by the child's user."""
    code_dir = Path(tempfile.mkdtemp(prefix=prefix))
    (code_dir / f"{CODE_NAME}.py").write_text(code_module(script))
    code_dir.chmod(0o755)
    return code_dir


def code_module(script: str) -> str:
    """A script as a skill module: the body of run(ctx), or the whole def run(ctx) when it is written out."""
    code = textwrap.dedent(script).strip()
    if defines_run(code):
        return CODE_MODULE.format(body="    pass") + "\n\n" + code + "\n"
    return CODE_MODULE.format(body=textwrap.indent(code or "pass", "    "))


def defines_run(code: str) -> bool:
    try:
        tree = ast.parse(code)
    except SyntaxError:
        return False
    return any(isinstance(n, ast.FunctionDef) and n.name == "run" for n in tree.body)


class CodeHandle(SkillHandle):
    """A background script's handle: its temporary module directory goes when the result is collected."""

    def __init__(self, handle: SkillHandle, code_dir: Path) -> None:
        self.__dict__.update(handle.__dict__)
        self._code_dir = code_dir

    def _collect(self, fallback_error: str) -> SkillResult:
        try:
            return super()._collect(fallback_error)
        finally:
            shutil.rmtree(self._code_dir, ignore_errors=True)


def start_code(
    world_url: str,
    player: str,
    password: str,
    script: str,
    budget_s: float = 3600,
    **kw: Any,
) -> SkillHandle:
    """run_code in the background: the script runs as a bot on `player` under a long budget while the caller goes
    on; the handle reports, stops, and collects like a skill's (the RuneBench supervisor, for a resident)."""
    code_dir = code_dir_for(script, "bot-")
    return CodeHandle(
        start_skill(world_url, player, password, CODE_NAME, {}, budget_s, skills_dir=code_dir, **kw), code_dir
    )
