# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A Bench session's agent kept at work for the whole session, the same way on every route: an agent that stops while
the session has time left is sent back to work with its context kept, and every stop is recorded.

Claude Code is sent back by a Stop hook (`python -m rs_rl.benchkeep hook`, in the bench image's managed settings) that
blocks the stop while time remains, and ended at the deadline by a watchdog its SessionStart hook starts (`watchdog`),
as the others' runs are by timeout(1); Codex, Antigravity and OpenCode by a loop in the one command the harness runs the
agent in (`loop`), which runs the agent's own resume (`codex exec resume --last`, `agy --continue`, `opencode run
--continue`) with a prompt to go on. The loop stays in that command, so `academy clock` keeps counting from the
session's start. An agent is not sent back within MIN_RUN seconds of its deadline (the task's time less a margin for
the hand-in), nor after FAST stops in a row each within QUICK seconds of the last (a crash loop, not work).

Each stop is a line of /logs/agent/stops.jsonl (the trial's agent/stops.jsonl once Harbor collects it): when it was
(the session's elapsed seconds and their fraction of the session), the agent's last message, whether it was sent back
and why, and a run's exit code where the loop saw one. A run the deadline ended (exit 124) is the session's end, not a
stop. rs_rl.benchtrace shows them in the session's trace and rs_rl.leagueboard on the board. Standard library only
(beside academy's clock): it runs in the session's container.

    python -m rs_rl.benchkeep hook --deadline S         Claude Code's Stop hook: the hook's JSON on stdin
    python -m rs_rl.benchkeep watchdog --deadline S     Claude Code's SessionStart hook: ends its CLI at the deadline
    python -m rs_rl.benchkeep budget --deadline S       the seconds the agent's first run may take
    python -m rs_rl.benchkeep stopped --deadline S --agent A --log L --rc N
                                                        a run ended: the stop recorded; the next run's seconds on
                                                        stdout and exit 0 to send it back, else exit 1
"""
from __future__ import annotations

import argparse
import datetime
import json
import pathlib
import re
import os
import shlex
import signal
import sys
import time

STOPS = pathlib.Path("/logs/agent/stops.jsonl")
SESSION = 30 * 60  # a Bench session's seconds (every task's [agent] timeout_sec)
DEADLINE = SESSION - 120  # by when every agent's runs end (academy.SESSION_MINUTES): two minutes before the harness ends the session
MIN_RUN = 120  # an agent is sent back only with this long left before its deadline
QUICK, FAST = 15, 3  # FAST stops in a row, each within QUICK seconds of the last, end the session's runs
SAID = 600  # characters of the agent's last message a stop keeps
TIMED_OUT = 124  # timeout(1)'s exit code: the deadline ended the run
KEEP = "python3 -m rs_rl.benchkeep"


def prompt(left: float) -> str:
    """What an agent that stopped early is told when it is sent back."""
    return (f"You stopped with {left / 60:.0f} minutes of the session left. Keep working on the task until `academy clock` "
            "shows no time left: what is graded is /app/bot.py as it stands when the session ends.")


def decide(elapsed: float, deadline: float, before: list[dict], now: float, rc: int | None = None) -> tuple[bool, str]:
    """Whether an agent that stopped [elapsed] seconds into the session goes back to work, and why: with at least
    MIN_RUN seconds left before its [deadline], unless the stops [before] (this session's, oldest first, with their
    wall times) and this one make FAST in a row each within QUICK seconds of the last."""
    if rc == TIMED_OUT:
        return False, "the deadline ended it"
    if deadline - elapsed < MIN_RUN:
        return False, f"under {MIN_RUN // 60} minutes left"
    times = [s["t"] for s in before[-(FAST - 1):]] + [now]
    if len(times) == FAST and all(b - a < QUICK for a, b in zip(times, times[1:])):
        return False, f"{FAST} stops within {QUICK} seconds of each other"
    return True, "time left"


def history(path: pathlib.Path) -> list[dict]:
    """The session's stops so far, oldest first."""
    if not path.is_file():
        return []
    return [json.loads(x) for x in path.read_text().splitlines() if x.strip()]


def last_text(log: pathlib.Path) -> str:
    """The agent's last message in its output log (one JSON event a line, as Codex, Antigravity and OpenCode write it):
    Codex's last agent_message, OpenCode's last text part, or Antigravity's last response step's text deltas."""
    if not log.is_file():
        return ""
    lines = log.read_text(errors="replace").splitlines()[-2000:]
    step, deltas = None, []
    for line in reversed(lines):
        try:
            e = json.loads(line)
        except ValueError:
            continue
        if not isinstance(e, dict):
            continue
        item = e.get("item") or {}
        if item.get("type") == "agent_message" and item.get("text"):
            return item["text"]
        part = e.get("part") or {}
        if part.get("type") == "text" and part.get("text"):
            return part["text"]
        su = e.get("step_update") or {}
        if su.get("text_delta"):
            key = (su.get("conversation_id"), su.get("step_index"))
            if step is not None and key != step:
                break
            step = key
            deltas.append(su["text_delta"])
    return "".join(reversed(deltas))


def from_transcript(path: pathlib.Path) -> str:
    """Claude Code's last assistant text in its session transcript."""
    if not path.is_file():
        return ""
    for line in reversed(path.read_text(errors="replace").splitlines()):
        try:
            e = json.loads(line)
        except ValueError:
            continue
        if e.get("type") == "assistant":
            content = (e.get("message") or {}).get("content") or []
            text = "".join(c.get("text", "") for c in content if isinstance(c, dict) and c.get("type") == "text")
            if text:
                return text
    return ""


def stop(agent: str, elapsed: float, deadline: float, said: str, rc: int | None = None, path: pathlib.Path = STOPS,
         now: float | None = None) -> tuple[bool, str]:
    """A stop [elapsed] seconds into the session: decided, appended to [path] and returned (sent back, why)."""
    now = time.time() if now is None else now
    before = history(path)
    back, why = decide(elapsed, deadline, before, now, rc)
    if rc == TIMED_OUT:
        return back, why
    row = {"t": round(now, 3), "at": datetime.datetime.fromtimestamp(now, datetime.UTC).isoformat(timespec="seconds"),
           "agent": agent, "elapsed_s": round(elapsed, 1), "fraction": round(elapsed / SESSION, 3),
           "message": " ".join(said.split())[:SAID], "sent_back": back, "why": why} | ({"rc": rc} if rc is not None else {})
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("a") as f:
        f.write(json.dumps(row) + "\n")
    return back, why


def continue_command(agent: str, command: str, instruction: str) -> str:
    """The harness's command for [agent]'s first run ([command], which holds the quoted [instruction]) made into the
    run that continues its last conversation: its resume flag, the prompt to go on, its output appended."""
    resume = {"codex": ("codex exec ", "codex exec resume --last "), "agy": ("--prompt=", "--continue --prompt="),
              "opencode": ("run --format=json ", "run --format=json --continue ")}[agent]
    out = command.replace(resume[0], resume[1], 1).replace(shlex.quote(instruction), '"$KEEP_PROMPT"')
    out = re.sub(r"\btee (?!-a)", "tee -a ", out)
    return re.sub(r"(?<![0-9&])2>(?!&|>)", "2>>", out)


def loop(agent: str, command: str, instruction: str, log: str, deadline: int = DEADLINE, keep: str = KEEP) -> str:
    """One shell command that runs [agent]'s first run ([command]) and then, each time it stops with time left, its
    continuation (continue_command), each run ended by its deadline, the stops recorded ([keep] is this module's
    command). Its exit status is the last run's, 0 where the deadline ended it."""
    first, cont = shlex.quote(command), shlex.quote(continue_command(agent, command, instruction))
    k = f"{keep} --deadline {int(deadline)}"
    return (f"t=$({k} budget) && timeout -k 30 \"$t\" bash -o pipefail -c {first}; rc=$?; "
            f"while out=$({k} stopped --agent {agent} --log {shlex.quote(log)} --rc $rc); do "
            "t=${out%% *}; export KEEP_PROMPT=\"${out#* }\"; "
            f"timeout -k 30 \"$t\" bash -o pipefail -c {cont}; rc=$?; done; "
            f"[ $rc -eq {TIMED_OUT} ] || (exit $rc)")


class KeepWorking:
    """A Harbor installed agent kept at work for the whole session (mix in before the agent's class): its run command
    (the one holding the instruction) becomes loop's. [keep_agent] names its resume (continue_command), [keep_log] its
    output log in the container; its options' run_timeout_sec, when set, is the deadline."""
    keep_agent: str
    keep_log: str

    async def run(self, instruction, environment, context):
        self._keep_instruction = instruction
        return await super().run(instruction, environment, context)

    async def exec_as_agent(self, environment, command: str, env=None, cwd=None, timeout_sec=None):
        said = getattr(self, "_keep_instruction", None)
        if said and shlex.quote(said) in command:
            deadline = getattr(getattr(self, "options", None), "run_timeout_sec", None) or DEADLINE
            command = loop(self.keep_agent, command, said, self.keep_log, deadline)
        return await super().exec_as_agent(environment, command, env=env, cwd=cwd, timeout_sec=timeout_sec)


def cli_pids(proc: pathlib.Path = pathlib.Path("/proc")) -> list[int]:
    """The Claude Code CLI's processes: a `claude` command run with --output-format (Harbor's run, not a hook's shell)."""
    out = []
    for d in proc.iterdir():
        if d.name.isdigit():
            try:
                argv = (d / "cmdline").read_bytes().split(b"\0")
            except OSError:
                continue
            if any(pathlib.Path(a.decode(errors="replace")).name == "claude" for a in argv[:2]) and any(a.startswith(b"--output-format") for a in argv):
                out.append(int(d.name))
    return out


def watchdog(deadline: float, start: float | None, stops: pathlib.Path, pidfile: pathlib.Path = pathlib.Path("/tmp/benchkeep-watchdog.pid")) -> None:
    """Started once a session (a second SessionStart finds [pidfile]): a detached process that at the [deadline] records
    the session's end and ends the CLI (TERM, then KILL), so Claude Code works the same 28 minutes as the agents whose
    runs timeout(1) ends."""
    if pidfile.exists() or os.fork():
        return
    os.setsid()
    if os.fork():
        os._exit(0)
    pidfile.write_text(str(os.getpid()))
    devnull = os.open(os.devnull, os.O_RDWR)
    for fd in (0, 1, 2):
        os.dup2(devnull, fd)
    time.sleep(max(0.0, deadline - elapsed_now(start)))
    stop("claude-code", elapsed_now(start), deadline, "", TIMED_OUT, stops)
    for sig in (signal.SIGTERM, signal.SIGKILL):
        for pid in cli_pids():
            try:
                os.kill(pid, sig)
            except OSError:
                pass
        time.sleep(10)
    os._exit(0)


def elapsed_now(start: float | None) -> float:
    """Seconds since the session began ([start], else academy's clock: the process the harness ran the agent in)."""
    if start is None:
        from .academy import session_start
        start = session_start()
    return time.time() - start


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(prog="benchkeep")
    p.add_argument("--deadline", type=float, default=DEADLINE, help="seconds into the session by which runs end")
    p.add_argument("--start", type=float, default=None, help="the session's start (epoch seconds; academy's clock by default)")
    p.add_argument("--stops", type=pathlib.Path, default=STOPS)
    sub = p.add_subparsers(dest="cmd", required=True)
    sub.add_parser("hook", help="Claude Code's Stop hook")
    sub.add_parser("watchdog", help="Claude Code's SessionStart hook: ends its CLI at the deadline")
    sub.add_parser("budget", help="the seconds the first run may take")
    s = sub.add_parser("stopped", help="a run ended: record the stop, say whether it goes back")
    s.add_argument("--agent", required=True)
    s.add_argument("--log", type=pathlib.Path, required=True)
    s.add_argument("--rc", type=int, default=None)
    a = p.parse_args(argv)
    elapsed = elapsed_now(a.start)
    left = a.deadline - elapsed
    if a.cmd == "watchdog":
        watchdog(a.deadline, a.start, a.stops)
    elif a.cmd == "budget":
        print(max(1, int(left)))
    elif a.cmd == "hook":
        hook = json.loads(sys.stdin.read() or "{}")
        said = hook.get("last_assistant_message") or from_transcript(pathlib.Path(hook.get("transcript_path") or "/nonexistent"))
        back, _ = stop("claude-code", elapsed, a.deadline, said, path=a.stops)
        if back:
            print(json.dumps({"decision": "block", "reason": prompt(a.deadline - elapsed)}))
    else:
        back, _ = stop(a.agent, elapsed, a.deadline, last_text(a.log), a.rc, a.stops)
        if not back:
            sys.exit(1)
        print(int(left), prompt(left))


if __name__ == "__main__":
    main()
