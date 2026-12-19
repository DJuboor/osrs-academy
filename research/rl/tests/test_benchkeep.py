"""An agent that stops with session time left is sent back to work with its context kept, on every route, and every
stop is recorded: Claude Code by its Stop hook, Codex, Antigravity and OpenCode by the loop around their CLI."""
import io
import json
import os
import pathlib
import shlex
import subprocess
import sys
import time

import pytest

from rs_rl import benchkeep as bk

RL = pathlib.Path(__file__).resolve().parent.parent
INSTRUCTION = "Write /app/bot.py; it's graded at the end."

# each CLI's last message, one JSON event a line as it writes them
SAYS = {
    "codex": '{"type":"item.completed","item":{"type":"agent_message","text":"pass $n"}}',
    "opencode": '{"type":"text","part":{"type":"text","text":"pass $n"}}',
    "agy": '{"step_update":{"conversation_id":"c","step_index":$n,"text_delta":"pass "}}\n'
           '{"step_update":{"conversation_id":"c","step_index":$n,"text_delta":"$n"}}',
}


def harbor_command(agent: str, tmp: pathlib.Path) -> tuple[str, str]:
    """The command Harbor 0.25's agent runs its CLI in (its logs under [tmp]), and that log."""
    q = shlex.quote(INSTRUCTION)
    log = tmp / {"codex": "codex.txt", "opencode": "opencode.txt", "agy": "antigravity-stream.jsonl"}[agent]
    return {
        "codex": ("if [ -s ~/.nvm/nvm.sh ]; then . ~/.nvm/nvm.sh; fi; CODEX_API_KEY= OPENAI_API_KEY= codex exec "
                  "--dangerously-bypass-approvals-and-sandbox --skip-git-repo-check --model gpt-6.1-sol --json "
                  f"--enable unified_exec -c model_reasoning_effort=medium -- {q} 2>&1 </dev/null | tee {log}"),
        "opencode": ("[ -f ~/.nvm/nvm.sh ] && . ~/.nvm/nvm.sh; opencode --model=openrouter/deepseek/x run --format=json "
                     f"--thinking --dangerously-skip-permissions -- {q} 2>&1 </dev/null | stdbuf -oL tee {log}"),
        "agy": ("$HOME/.local/bin/agy --dangerously-skip-permissions --print-timeout 24h --output-format stream-json "
                f'--add-dir "$PWD" --model gemini-helium --effort high --prompt={q} 2>{tmp}/antigravity-cli.err </dev/null '
                f"| stdbuf -oL tee {log}; rc=$?; if [ $rc -ne 0 ]; then tail -c 4096 {tmp}/antigravity-cli.err >&2; fi; exit $rc"),
    }[agent], str(log)


def fake_cli(tmp: pathlib.Path, agent: str, sleep: int = 0) -> pathlib.Path:
    """A stand-in for [agent]'s CLI (and stdbuf): it notes its arguments and says its pass number."""
    bin_ = tmp / "bin"
    bin_.mkdir(exist_ok=True)
    calls = tmp / "calls.txt"
    (bin_ / "stdbuf").write_text('#!/bin/sh\nshift; exec "$@"\n')
    script = (f'#!/bin/bash\nprintf "%s\\n" "$*" >> {calls}\nn=$(wc -l < {calls} | tr -d " ")\n'
              f"echo agy-noise >&2\nsleep {sleep}\ncat <<JSON\n{SAYS[agent]}\nJSON\n")
    for name in ("codex", "opencode"):
        (bin_ / name).write_text(script)
    (tmp / ".local" / "bin").mkdir(parents=True, exist_ok=True)
    (tmp / ".local" / "bin" / "agy").write_text(script)
    for f in [*bin_.iterdir(), tmp / ".local" / "bin" / "agy"]:
        f.chmod(0o755)
    return calls


def run_loop(tmp: pathlib.Path, agent: str, left: float, deadline: int = bk.DEADLINE, sleep: int = 0):
    calls = fake_cli(tmp, agent, sleep)
    command, log = harbor_command(agent, tmp)
    stops = tmp / "stops.jsonl"
    start = time.time() - (deadline - left)
    keep = f"{shlex.quote(sys.executable)} -m rs_rl.benchkeep --start {start} --stops {stops}"
    env = os.environ | {"HOME": str(tmp), "PATH": f"{tmp}/bin:{os.environ['PATH']}", "PYTHONPATH": str(RL)}
    rc = subprocess.run(["bash", "-c", bk.loop(agent, command, INSTRUCTION, log, deadline, keep)], env=env, cwd=tmp,
                        timeout=60).returncode
    return rc, calls.read_text().splitlines(), bk.history(stops), pathlib.Path(log).read_text()


@pytest.mark.parametrize("agent,resume", [("codex", "exec resume --last "), ("opencode", "run --format=json --continue "),
                                          ("agy", "--continue --prompt=")])
def test_a_cli_that_stops_with_time_left_is_resumed_and_every_stop_is_recorded(tmp_path, agent, resume):
    # Given a CLI that stops at once with 200 s left, Then it is resumed in its own conversation with the prompt to go
    # on, its output appended, until a third stop within seconds of the last ends it
    rc, calls, stops, log = run_loop(tmp_path, agent, left=200)
    assert rc == 0 and len(calls) == 3
    assert resume not in calls[0] and INSTRUCTION in calls[0]
    assert all(resume in c for c in calls[1:])
    assert all("You stopped with" in c and "academy clock" in c and INSTRUCTION not in c for c in calls[1:])
    assert log.count("pass") == 3
    # And each stop says when, what the agent said last and whether it went back
    assert [s["message"] for s in stops] == ["pass 1", "pass 2", "pass 3"]
    assert [s["sent_back"] for s in stops] == [True, True, False] and "3 stops" in stops[-1]["why"]
    assert all(s["agent"] == agent and s["rc"] == 0 and 0.8 < s["fraction"] < 0.9 for s in stops)


def test_a_run_the_deadline_ends_is_the_sessions_end_not_a_stop(tmp_path):
    # Given 2 s to the deadline and a CLI that takes 10, Then its run is ended, nothing recorded and the command succeeds
    rc, calls, stops, _ = run_loop(tmp_path, "codex", left=2, sleep=10)
    assert rc == 0 and len(calls) == 1 and stops == []


def test_claudes_stop_hook_blocks_a_stop_with_time_left_and_records_it(tmp_path, monkeypatch, capsys):
    stops = tmp_path / "stops.jsonl"
    def hook(left, said):
        monkeypatch.setattr(sys, "stdin", io.StringIO(json.dumps({"last_assistant_message": said, "stop_hook_active": False})))
        bk.main(["--start", str(time.time() - (bk.DEADLINE - left)), "--stops", str(stops), "hook"])
        out = capsys.readouterr().out
        return json.loads(out) if out.strip() else None
    # Given ten minutes left, Then the stop is blocked with the prompt to go on
    said = hook(600, "Done: bot.py is ready.")
    assert said["decision"] == "block" and "academy clock" in said["reason"]
    # And with under two minutes left it may stop
    time.sleep(0.01)
    assert hook(60, "Finished.") is None
    rows = bk.history(stops)
    assert [(r["agent"], r["message"], r["sent_back"]) for r in rows] == [
        ("claude-code", "Done: bot.py is ready.", True), ("claude-code", "Finished.", False)]
    # And the bench image runs the hook for every Claude Code session
    managed = (RL / "league" / "bench" / "Dockerfile").read_text()
    assert "/etc/claude-code/managed-settings.json" in managed and '"command": "python3 -m rs_rl.benchkeep hook"' in managed
    assert '"SessionStart": [{"hooks": [{"type": "command", "command": "python3 -m rs_rl.benchkeep watchdog"}]}]' in managed
    assert "benchkeep.py" in (RL / "league" / "bench" / "package.txt").read_text().split()


def test_the_watchdog_ends_only_the_claude_cli(tmp_path):
    # Given a container's processes: Harbor's Claude Code run, a hook's shell naming claude, and the agent's own work
    for pid, argv in {"7": ["claude", "--verbose", "--output-format=stream-json", "--print"],
                      "8": ["/bin/sh", "-c", "claude --output-format=x"], "9": ["python3", "-m", "rs_rl.academy", "yardstick"]}.items():
        (tmp_path / pid).mkdir()
        (tmp_path / pid / "cmdline").write_bytes(b"\0".join(a.encode() for a in argv) + b"\0")
    (tmp_path / "self").mkdir()
    # When the watchdog looks for the CLI at the deadline
    # Then only the CLI is ended
    assert bk.cli_pids(tmp_path) == [7]
