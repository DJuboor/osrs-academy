"""The subprocess that runs one skill: `python -I child.py`, its spec (JSON) on stdin.

It holds no credential: its world is the parent's WorldProxy, which acts as its one character. Loads the module from the skills dir, logs the player in (never out, unless asked), takes an observation, runs
the skill under an alarm at budget_s, takes another observation, lets the module's `verify` judge, and writes the
result file. SIGTERM from the parent is turned into a SkillStopped so the finally clauses still run."""

from __future__ import annotations

import importlib.util
import json
import signal
import sys
import time
import traceback
from pathlib import Path
from types import ModuleType

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent.parent)]

from agent.mcp import McpClient, McpError
from agent.skills import registry
from agent.skills.ctx import Ctx
from agent.tools import normalize

EXPORTS = ("DESCRIPTION", "ARGS", "TAGS", "PRECONDITIONS", "run", "verify")


class SkillTimeout(BaseException):
    """BaseException so a skill's broad `except Exception` cannot swallow the budget."""


class SkillStopped(BaseException):
    pass


def load_module(skills_dir: Path, name: str) -> ModuleType:
    path = skills_dir / f"{name}.py"
    spec = importlib.util.spec_from_file_location(f"skill_{name.replace('-', '_')}", path)
    if spec is None or spec.loader is None:
        raise ImportError(f"no skill module at {path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    missing = [e for e in EXPORTS if not hasattr(module, e)]
    if missing:
        raise ImportError(f"skill {name} lacks {', '.join(missing)}")
    return module


def main() -> None:
    spec = json.loads(sys.stdin.read())
    result = {
        "ok": False,
        "verified": False,
        "note": None,
        "log": [],
        "elapsed_s": 0.0,
        "before": None,
        "after": None,
        "error": None,
    }
    started = time.time()
    log_file = open(spec["log_path"], "a")  # noqa: SIM115 - lives as long as the process
    sys.stdout = log_file  # a skill's print() lands in the log too
    # a world restart (a deploy) drops the connection and logs the player out: rook's three alts all died at
    # once with an httpx traceback; the proxy waits it out and ctx logs in again
    mcp = McpClient(spec["world_url"], timeout_s=spec.get("tool_timeout_s", 180), token="")
    player, args = spec["player"], spec.get("args") or {}
    ctx = Ctx(mcp, player, deadline=started + spec["budget_s"], log_file=log_file, relogin=True)
    ctx.skill_dirs = [Path(d) for d in spec["library_dirs"]]
    module = None

    def on_alarm(*_: object) -> None:
        raise SkillTimeout(f"budget of {spec['budget_s']}s spent")

    def on_term(*_: object) -> None:
        raise SkillStopped("stopped by the caller")

    signal.signal(signal.SIGALRM, on_alarm)
    signal.signal(signal.SIGTERM, on_term)
    try:
        module = load_module(Path(spec["skills_dir"]), spec["name"])
        login = mcp.call("login", {"username": player})
        if login.startswith("error:"):
            raise RuntimeError(f"login failed: {login}")
        result["before"] = normalize(mcp.call_json("observe", {"player": player, "radius": 10, "peek": True}))
        signal.alarm(max(1, int(spec["budget_s"])))
        try:
            note = module.run(ctx, **args)
            result["ok"] = True
            result["note"] = None if note is None else str(note)
        finally:
            signal.alarm(0)
    except (SkillTimeout, SkillStopped) as e:
        result["error"] = str(e)
    except McpError as e:
        result["error"] = f"world: {e}"
    except BaseException:  # noqa: BLE001 - the traceback is the feedback the author needs
        result["error"] = traceback.format_exc(limit=8)
    try:
        if result["before"] is not None:
            result["after"] = normalize(
                mcp.call_json("observe", {"player": player, "radius": 10, "peek": True})
            )
            if module is not None:
                try:
                    result["verified"] = bool(module.verify(result["before"], result["after"], **args))
                    trains = registry.trained(getattr(module, "TAGS", None))
                    if (
                        result["verified"]
                        and trains
                        and not registry.earned(result["before"], result["after"], trains)
                    ):
                        # its verify saw movement; a training skill that earned no XP in its skills did not do its job
                        result["verified"] = False
                        result["error"] = (result["error"] or "") + (
                            f"\nverify passed, but the run earned no {', '.join(sorted(trains))} XP: a skill tagged"
                            " with skills is verified only when it trains them"
                        )
                except Exception:  # noqa: BLE001
                    result["verified"] = False
                    result["error"] = (
                        (result["error"] or "") + "\nverify raised:\n" + traceback.format_exc(limit=4)
                    )
        if spec.get("logout"):
            mcp.call("logout", {"player": player})
    except Exception as e:  # noqa: BLE001
        result["error"] = (result["error"] or "") + f"\nafter the run: {e}"
    result["log"] = ctx.lines
    result["messages"] = ctx.messages
    result["elapsed_s"] = round(time.time() - started, 2)
    Path(spec["result_path"]).write_text(json.dumps(result))


if __name__ == "__main__":
    main()
