# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A Bench session to read (the site's /bench Traces): its transcript, short, from Harbor's ATIF trajectory.

Each row is one moment of the session in time order: the agent's own words (its reasoning where a step carries it), a
run of tool calls, each a one-line summary, a measurement it took (`academy yardstick` or `academy practice`, by
itself or in a script of its own, read from the calls' outputs, else from its words on them) with the words it said on
reading it, each time the agent stopped with time left (rs_rl.benchkeep: when, and whether it was sent back to work),
and the hand-in. Beside them, what the session's time went to (`spans`: thinking, writing, running), from the
agent's own log. Tool outputs are never kept, only the
measurements and, where the agent says nothing after a call, the output's last line.

The bot itself is published at season end, so its code never shows here: a write to a .py file shows as its name only,
and to bot.py with its version ("wrote bot.py (v3), published at season end"). Code blocks in the agent's words are
left out the same way. Every string is scrubbed of secrets (keys, tokens, long base64 runs) before it is written.

    python -m rs_rl.benchtrace --jobs J --board web/league.json --out DIR   each board session's trace, DIR/<job>.json
    python -m rs_rl.benchtrace --census J/<job> ...                        each session's census, a JSON line
"""
from __future__ import annotations

import argparse
import datetime
import json
import logging
import pathlib
import re
from typing import Any

log = logging.getLogger("rs_rl.benchtrace")
CMD = 200  # characters a command's summary keeps
SAY = 1500  # characters of the agent's words a row keeps
WHY = 800  # characters of a step's reasoning
REPORT = 8000  # characters of the hand-in's report
OUT = 160  # characters of an output's last line
REDACTED = "[redacted]"
SECRETS = [re.compile(p) for p in (
    r"sk-ant-[\w-]+", r"sk-or-[\w-]+", r"sk-(?:proj-)?[\w-]{20,}", r"AIza[\w-]{30,}", r"gh[pousr]_\w{20,}", r"github_pat_\w+",
    r"xox[abprs]-[\w-]+", r"AKIA[0-9A-Z]{16}", r"eyJ[\w-]+\.[\w-]+\.[\w-]+", r"(?i)bearer\s+[\w.~+/=-]+")]
# NAME=value where the name says it holds a secret: the name stays, the value goes
NAMED = re.compile(r"\b([A-Za-z_][A-Za-z0-9_]*(?:TOKEN|KEY|SECRET|PASSWORD|PASSWD|AUTH|CREDENTIALS?)[A-Za-z0-9_]*)(\s*[=:]\s*)(['\"]?)[^\s'\"]+",
                   re.IGNORECASE)
RUN = re.compile(r"[A-Za-z0-9+/=_-]{40,}")  # a long base64 (or hex) run: kept only without both cases and a digit
PY = r"[\w./~-]*\.py\b"
WRITES = [re.compile(p) for p in (
    rf"(?<![0-9&])>>?\s*({PY})", rf"\btee\s+(?:-a\s+)?({PY})", rf"\b(?:cp|mv|install)\s+(?:-\w+\s+)*\S+\s+({PY})\s*(?:$|[;&|)\n])",
    rf"\bsed\s+-i\S*\s+[^\n]*?({PY})\s*(?:$|[;&|\n])", rf"open\(\s*['\"]({PY})['\"]\s*,\s*['\"][wa]", rf"Path\(\s*['\"]({PY})['\"]\s*\)\.write_text")]
ENV = re.compile(r"\b(env|printenv|export|declare|set)\b|environ|secret|\.env\b|auth\.json|credential", re.IGNORECASE)
CODE = re.compile(r"```.*?(?:```|$)", re.DOTALL)


def scrub(s: str) -> str:
    """[s] with every secret it may hold replaced: a known key or token shape, a NAME=value whose name says secret, and
    any long base64 run (mixed case and digits)."""
    for p in SECRETS:
        s = p.sub(REDACTED, s)
    s = NAMED.sub(lambda m: f"{m[1]}{m[2]}{m[3]}{REDACTED}", s)
    return RUN.sub(lambda m: REDACTED if re.search(r"\d", m[0]) and re.search(r"[a-z]", m[0]) and re.search(r"[A-Z]", m[0]) else m[0], s)


def scrubbed(x: Any) -> Any:
    """[x] with every string in it scrubbed."""
    if isinstance(x, str):
        return scrub(x)
    if isinstance(x, list):
        return [scrubbed(v) for v in x]
    if isinstance(x, dict):
        return {k: scrubbed(v) for k, v in x.items()}
    return x


def words(s: str | None, limit: int) -> str:
    """The agent's words for the page: code blocks left out (the bot is published at season end), trimmed."""
    s = CODE.sub("(code)", (s or "").strip()).strip()
    return s if len(s) <= limit else s[:limit - 1].rstrip() + "…"


QUOTED = re.compile(r"""(['"])(?:(?!\1).)*?(?:\b|\\n\s*)(?:class|def)\s+\w+.*?(?:\1|\Z)""", re.DOTALL)  # a quoted string with a class or a function in it


def one_line(s: str, limit: int = CMD) -> str:
    """A command's first line, trimmed; " …" where more followed (a script's body is never kept, nor one in quotes)."""
    lines = QUOTED.sub("(code)", s.strip()).splitlines() or [""]
    first, more = lines[0], len(lines) > 1
    if "<<" in first:
        first, more = first.split("<<")[0].rstrip() + " <<…", False
    if len(first) > limit:
        first = first[:limit - 1].rstrip() + "…"
    return first + (" …" if more else "")


def in_bot(path: str, cwd: str = "/app") -> bool:
    """Whether a .py file is the bot's or one it can import: in the session's /app (a relative one from [cwd], the
    agent's own /app unless its command moved)."""
    return (path if path.startswith("/") else f"{cwd.rstrip('/')}/{path}").startswith("/app/")


def written(cmd: str) -> list[str]:
    """The .py files a shell command writes, as far as its text says; a script that writes through a variable
    (open(p, "w")) counts every .py it names."""
    found = [m[1] for p in WRITES for m in p.finditer(cmd)]
    if not found and re.search(r"""write_text\(|\.write\(|['"]w['"]\s*\)""", cmd):
        read = set(re.findall(rf"""(?:open|Path)\(\s*['"]({PY})['"]\s*\)\.read""", cmd))
        found = [p for p in re.findall(PY, cmd) if p not in read]
    return list(dict.fromkeys(found))


class Versions:
    """bot.py's writes so far: each a new version."""

    def __init__(self) -> None:
        self.bot = 0

    def wrote(self, paths: list[str], cwd: str = "/app") -> str:
        """The line for a write to [paths] (relative ones from [cwd]): never their content."""
        said = []
        for p in paths:
            name = p.rsplit("/", 1)[-1]
            if name == "bot.py" and in_bot(p, cwd):
                self.bot += 1
                said.append(f"bot.py (v{self.bot})")
            else:
                said.append(name)
        bot = any(in_bot(p, cwd) for p in paths)
        return "wrote " + ", ".join(said) + (", published at season end" if bot else "")


JS = r'"(?:[^"\\]|\\.)*"|`(?:[^`\\]|\\.)*`'  # a JavaScript string: quoted or a template
# a command in Codex's exec script: tools.exec_command({cmd: "..."}), or a ["label", "command"] pair of a list it maps
EXEC = [re.compile(rf'\bcmd"?\s*:\s*({JS})'), re.compile(rf'\[\s*"[\w .-]*"\s*,\s*({JS})\s*\]')]
# Antigravity's tools as Claude Code's: its name, then each argument's name from Antigravity's
AGY = {"run_command": ("Bash", {"command": "CommandLine", "description": "toolSummary"}), "read_file": ("Read", {"file_path": "Path"}),
       "write_file": ("Write", {"file_path": "Path", "content": "Content"}),
       "edit_file": ("Edit", {"file_path": "Path", "new_string": "Replacement", "edits": "Edits"})}


def js_string(lit: str) -> str:
    """A JavaScript string literal's text."""
    if lit.startswith("`"):
        return lit[1:-1].replace("\\`", "`").replace("\\\\", "\\")
    try:
        return json.loads(lit.replace("\\'", "'"))
    except ValueError:
        return lit[1:-1]


def calls_of(call: dict) -> list[dict]:
    """A tool call as Claude Code's calls: Codex's exec (a script calling tools.exec_command) a Bash call for each
    command it runs, in its order; an Antigravity tool its like; any other as it is."""
    name, a = call.get("function_name"), call.get("arguments")
    if name == "exec" and isinstance(a, dict) and "input" in a:
        src = str(a["input"])
        found = sorted((m.start(), js_string(m[1])) for p in EXEC for m in p.finditer(src))
        return [{"function_name": "Bash", "arguments": {"command": c}} for _, c in found]
    if name in AGY and isinstance(a, dict):
        to, keys = AGY[name]
        return [{"function_name": to, "arguments": {k: a[v] for k, v in keys.items() if v in a}}]
    return [call]


def plain(out: str) -> str:
    """A call's output as it printed: Codex's exec answers each command's output in a JSON string, escaped."""
    return out.replace("\\n", "\n").replace('\\"', '"').replace("\\t", "\t") if out.startswith("Script ") else out


def call_line(call: dict, v: Versions) -> dict:
    """A tool call as one line: its tool and what it did ("c"), the agent's own description where it gave one ("d")."""
    name, a = call.get("function_name") or "tool", call.get("arguments") or {}
    a = a if isinstance(a, dict) else {"command": str(a)}
    d = one_line(str(a.get("description") or ""), 120)
    if name in ("Write", "Edit", "MultiEdit", "NotebookEdit"):
        p = str(a.get("file_path") or a.get("path") or a.get("notebook_path") or "")
        c = v.wrote([p]) if p.endswith(".py") else f"wrote {p.rsplit('/', 1)[-1] or 'a file'}"
    elif name.lower().startswith("bash"):
        cmd = str(a.get("command") or "")
        py, cd = written(cmd), re.findall(r"\bcd\s+([^\s;&|]+)", cmd)
        c = v.wrote(py, cd[-1] if cd else "/app") if py else one_line(cmd)
    elif name == "Read":
        c = f"read {a.get('file_path', '')}"
    else:
        c = name
    return {"n": name, "c": c} | ({"d": d} if d else {})


# a rating as whoever prints it themselves prints it: the number, then its interval ("1294 [1249, 1334]", "**1330** (1287–1371)")
BOUNDED = re.compile(r"(?<![\w.,-])(-?\d{1,4}(?:\.\d+)?)\**,?\s*[(\[]\s*(-?\d{1,4}(?:\.\d+)?)\s*(?:,|–|-|to|\.\.)\s*(-?\d{1,4}(?:\.\d+)?)\s*[)\]]")


def bounded(s: str) -> list[dict]:
    """The ratings in [s] that stand inside an interval of their own, each once; under 100 a number may be any count."""
    got = [(float(m[1]), float(m[2]), float(m[3])) for m in BOUNDED.finditer(s)]
    return [{"rating": x} for x in dict.fromkeys(v for v, lo, hi in got if lo <= v <= hi and 5 <= hi - lo <= 900 and abs(v) >= 100)]


class Scripts:
    """The files a session wrote that run the yardstick or practice: a call that names one measures too."""

    def __init__(self) -> None:
        self.names: set[str] = set()

    def measures(self, call: dict) -> bool:
        a = call.get("arguments") if isinstance(call.get("arguments"), dict) else {}
        text = " ".join(str(a.get(k) or "") for k in ("command", "content", "new_string"))
        ran = bool(re.search(r"\b(yardstick|practice)\b(?!/)", text)) or any(n in text for n in self.names)
        if ran:
            self.names |= {m.rsplit("/", 1)[-1] for m in [*re.findall(r"(?<![0-9&])>>?\s*([\w./~-]+\.(?:sh|py))\b", text), str(a.get("file_path") or "")] if m}
            # a file its results went to, by its name without the extension too (a script reading it may build the name)
            self.names |= {m.rsplit("/", 1)[-1].rsplit(".", 1)[0] for m in re.findall(r"(?<![0-9&])>>?\s*([\w./~-]+\.(?:json|txt|log))\b", text)} - {""}
        return ran and "command" in a


def measures(cmd: str, out: str, ran: bool = False) -> list[dict]:
    """The measurements in one call's output: each yardstick rating (its headline's "measured ..." where it printed one)
    and each practice run's wins; none unless the call ran the yardstick or practice ([ran]: in a script of the
    session's), or its output is theirs."""
    out = out.split("\n[stdout]\n")[0]
    if not (ran or re.search(r"\b(yardstick|practice)\b", cmd) or re.search(r'["\'](?:against_baseline|measurement|overall)["\']|\brated\s*-?\d', out)):
        return []
    got = [{"rating": float(m[1]), "said": re.sub(r"\s+", " ", re.split(r"(?:quick|full): |\{", m[2])[0]).strip()[:CMD]}
           for m in re.finditer(r"\brated\s*(-?\d+(?:\.\d+)?)\s*\([^)]*\)[^;\n]*;\s*(measured[^\n(]*)", out)]
    if not got:
        seen = []
        for m in re.finditer(r'["\']rating["\']:\s*(-?\d+(?:\.\d+)?)|(?<![\w"\'])rating\s*[:=]?\s*(-?\d+\.\d+|-?\d{2,4}\b)', out, re.IGNORECASE):
            x = float(m[1] or m[2])
            if x not in seen:
                seen.append(x)
        got = bounded(out) or [{"rating": x} for x in seen]
    for m in re.finditer(r'"overall":\s*\{[^}]*?"wins":\s*(\d+),\s*"losses":\s*(\d+)[^}]*?"win_share":\s*(-?[\d.]+)', out):
        got.append({"win": float(m[3]), "said": f"practice: {m[1]} won, {m[2]} lost"})
    return got


def excerpt(cmd: str, out: str) -> str:
    """An output's last line, short, for a call the agent says nothing after: only an `academy` command's (the clock,
    the wiki, a lookup), whose output is the game's public knowledge, never a file's (it may be the bot's code)."""
    if not re.fullmatch(r"(?:cd \S+ && )?academy (?!yardstick|practice)[^|;&<>]*", cmd.strip()) or ENV.search(cmd):
        return ""
    lines = [x.strip() for x in out.split("\n[stdout]\n")[0].splitlines()
             if x.strip() and not x.startswith(("[metadata]", "Shell cwd", "[exited", "[stderr]"))]
    return one_line(lines[-1], OUT).removesuffix(" …") if lines else ""


def clock(stamp: str) -> float:
    return datetime.datetime.fromisoformat(stamp.replace("Z", "+00:00")).timestamp()


def transcript(traj: dict) -> dict:
    """A trajectory as the page reads it: its rows ({"t": seconds from the start, "k": "say" | "run" | "measured" |
    "handin", ...}), its steps, cost and minutes, and the measured metric ("rating" where any was, else "win")."""
    steps = [s for s in traj.get("steps", []) if s.get("timestamp")]
    t0 = clock(steps[0]["timestamp"]) if steps else 0.0
    agent = [s for s in steps if s.get("source") == "agent"]
    last = agent[-1] if agent else None
    told: dict[int, list[str]] = {}  # an agent step's index: the system's words after it (Antigravity's background commands' results)
    for s in steps:
        if s.get("source") == "agent":
            told[len(told)] = []
        elif s.get("source") == "system" and told:
            told[len(told) - 1].append(str(s.get("message") or ""))
    v, rows, pending, scripts, ran, shown = Versions(), [], [], Scripts(), False, set()

    def new(got: list[dict]) -> list[dict]:  # a rating shown already is a result read again (a saved one, printed beside a newer)
        got = [m for m in got if m.get("rating") not in shown]
        shown.update(m["rating"] for m in got if "rating" in m)
        return got
    for i, s in enumerate(agent):
        t = round(clock(s["timestamp"]) - t0)
        say, why = words(s.get("message"), REPORT if s is last else SAY), words(s.get("reasoning_content"), WHY)
        if ran and not pending:  # it measured, and printed it in a way of its own: the words on reading it say what
            pending = bounded(f"{s.get('message') or ''} {s.get('reasoning_content') or ''}")
        ran = False
        if s is last:
            first, _, rest = say.partition("\n\n")
            if pending:
                rows.append({"t": t, "k": "measured", "m": pending})
            rows.append({"t": t, "k": "handin", "text": first} | ({"more": rest} if rest else {}) | ({"why": why} if why else {}))
            pending = []
        elif pending:
            rows.append({"t": t, "k": "measured", "m": pending} | ({"text": say} if say else {}) | ({"why": why} if why else {}))
            pending = []
        elif say or why:
            rows.append({"t": t, "k": "say", "text": say} | ({"why": why} if why else {}))
        calls = s.get("tool_calls") or []
        outs = {r.get("source_call_id"): plain(str(r.get("content") or "")) for r in (s.get("observation") or {}).get("results") or []}
        quiet = i + 1 < len(agent) and not (agent[i + 1].get("message") or "").strip()
        lines = []
        for c in calls:
            each = calls_of(c)
            cmd = "\n".join(str(x["arguments"].get("command") or "") for x in each if isinstance(x.get("arguments"), dict))
            out = outs.get(c.get("tool_call_id"), "")
            measuring = any([scripts.measures(x) for x in each])
            got = measures(cmd, out, measuring)
            pending += new(got)
            ran |= measuring
            lines += [call_line(x, v) for x in each]
            if quiet and not got and len(each) == 1 and c.get("function_name") != "exec" and cmd and (o := excerpt(cmd, out)):
                lines[-1]["o"] = o
        for said in told.get(i, []):
            pending += new(measures("", said))
        if lines:
            if rows and rows[-1]["k"] == "run" and not (say or why):
                rows[-1]["calls"] += lines
            else:
                rows.append({"t": t, "k": "run", "calls": lines})
        if s is last:
            break
    if pending:
        rows.append({"t": rows[-1]["t"] if rows else 0, "k": "measured", "m": pending})
    total = traj.get("final_metrics") or {}
    ended = round(clock(last["timestamp"]) - t0) if last else 0
    rated = any("rating" in m for r in rows if r["k"] == "measured" for m in r["m"])
    return {"steps": total.get("total_steps") or len(steps), "cost_usd": round(total["total_cost_usd"], 4) if total.get("total_cost_usd") is not None else None,
            "seconds": ended, "metric": "rating" if rated else "win", "version": v.bot, "rows": rows}


LEFT = re.compile(r"([\d.]+) minutes left of the session's")


def census(traj: dict) -> dict:
    """A session's marks for reading its instructions against: its agent CLI and version, the seconds to its first bot.py write and first
    yardstick, versus and practice run, when it stopped and the clock's last reading before that, and its failed calls
    (an error result, said by its exception or else its command, or a traceback, by its exception), most repeated first."""
    steps = [s for s in traj.get("steps", []) if s.get("timestamp")]
    t0 = clock(steps[0]["timestamp"]) if steps else 0.0
    v, first, left, failed, stopped = Versions(), dict.fromkeys(("bot", "yardstick", "versus", "practice")), None, {}, 0
    for s in steps:
        if s.get("source") != "agent":
            continue
        stopped = round(clock(s["timestamp"]) - t0)
        outs = {r.get("source_call_id"): r for r in (s.get("observation") or {}).get("results") or []}
        for c0 in s.get("tool_calls") or []:
            for c in calls_of(c0):
                line, a = call_line(c, v)["c"], c.get("arguments") if isinstance(c.get("arguments"), dict) else {}
                cmd = str(a.get("command") or "")
                for k, p in (("bot", r"wrote .*bot\.py \(v1\)"), ("yardstick", r"\bacademy\s+yardstick\b"), ("versus", r"\bacademy\s+versus\b"),
                             ("practice", r"\bacademy\s+practice\b")):
                    if first[k] is None and re.search(p, cmd if k != "bot" else line):
                        first[k] = stopped
            r = outs.get(c0.get("tool_call_id")) or {}
            x = plain(str(r.get("content") or ""))
            left = float(m[-1]) if (m := LEFT.findall(x)) else left
            if (r.get("extra") or {}).get("tool_result_is_error") or "Traceback (most recent call last)" in x:
                exc = re.findall(r"^\s*([\w.]*(?:Error|Exception|Interrupt)\b.*)$", x.split("\n[stdout]\n")[0], re.MULTILINE)
                said = one_line(exc[-1] if exc else line, OUT)
                failed[said] = failed.get(said, 0) + 1
    agent = traj.get("agent") or {}
    return {"agent": f"{agent.get('name')} {agent.get('version')}", "first": first, "stopped": stopped, "left": left, "failed": sum(failed.values()),
            "repeated": sorted(failed.items(), key=lambda x: -x[1])[:5]}


def stops_of(agent_dir: pathlib.Path) -> list[dict]:
    """A session's stops (rs_rl.benchkeep's stops.jsonl beside its trajectory) as rows: {"t": seconds into the session,
    "k": "stop", "f": its fraction, "back": sent back to work, "why", "text": the agent's last words}."""
    f = agent_dir / "stops.jsonl"
    rows = [json.loads(x) for x in f.read_text().splitlines() if x.strip()] if f.is_file() else []
    return [{"t": round(r["elapsed_s"]), "k": "stop", "f": r["fraction"], "back": r["sent_back"], "why": r["why"],
             "text": words(r.get("message"), SAY)} for r in rows]


def with_stops(rows: list[dict], stops: list[dict]) -> list[dict]:
    """A transcript's rows with its stops in time order (a stop after the rows of the same second)."""
    return sorted(rows + stops, key=lambda r: r["t"])


class Timeline:
    """[kind, from, to] spans in seconds from its start, one after the other: the time up to each mark went to its kind."""

    def __init__(self) -> None:
        self.out: list[list] = []
        self.t0 = self.at = None

    def start(self, t: float) -> None:
        if self.at is None:
            self.t0 = self.at = t

    def mark(self, kind: str, t: float) -> None:
        if self.at is None or t <= self.at:
            return
        if self.out and self.out[-1][0] == kind:
            self.out[-1][2] = round(t - self.t0)
        else:
            self.out.append([kind, round(self.at - self.t0), round(t - self.t0)])
        self.at = t

    def spans(self) -> list[list]:
        return [s for s in self.out if s[2] > s[1]]


def spans(lines: list[dict]) -> list[list]:
    """What a session's time went to, from Claude Code's own log: [kind, from, to] in seconds, one after the other. A
    reply's time up to the end of its reasoning is "think", from there to its last word or call "write", and from its
    calls to their last answer "run"."""
    tl = Timeline()
    for d in lines:
        content = (d.get("message") or {}).get("content")
        if not d.get("timestamp") or d.get("isSidechain") or d.get("type") not in ("user", "assistant"):
            continue
        t = clock(d["timestamp"])
        tl.start(t)
        for b in content if isinstance(content, list) else []:
            if d["type"] == "assistant":
                tl.mark("think" if b.get("type") == "thinking" else "write", t)
            elif b.get("type") == "tool_result":
                tl.mark("run", t)
    return tl.spans()


CODEX = {"reasoning": "think", "message": "write", "custom_tool_call": "write", "function_call": "write",
         "custom_tool_call_output": "run", "function_call_output": "run"}  # a rollout item, logged as it ends: what its time went to


def codex_spans(lines: list[dict]) -> list[list]:
    """spans' from Codex's rollout: from the task's start, each item's time up to its end (reasoning "think", the
    reply's words and calls "write", the calls' answers "run")."""
    tl = Timeline()
    for d in lines:
        p, t = d.get("payload") or {}, clock(d["timestamp"]) if d.get("timestamp") else None
        if t is None:
            continue
        if d.get("type") == "event_msg" and p.get("type") == "task_started":
            tl.start(t)
        elif d.get("type") == "response_item" and p.get("type") in CODEX and p.get("role", "assistant") == "assistant":
            tl.mark(CODEX[p["type"]], t)
    return tl.spans()


RAN = re.compile(r"Created At: (\S+)\nCompleted At: (\S+)")


def agy_spans(lines: list[dict]) -> list[list]:
    """spans' from Antigravity's steps: a reply from its start to its first call's ("think" where it reasoned, else
    "write"), each call to its completion "run" (one left running in the background is not waited on)."""
    tl, reply = Timeline(), None
    for d in lines:
        if not d.get("created_at"):
            continue
        t, kind = clock(d["created_at"]), d.get("type")
        if kind == "USER_INPUT":
            tl.start(t)
        elif kind == "PLANNER_RESPONSE":
            if reply:  # a reply with no call ran to this one
                tl.mark(reply, t)
            reply = "think" if d.get("thinking") else "write"
        elif kind == "GENERIC":
            if reply:
                tl.mark(reply, t)
                reply = None
            if d.get("status") == "DONE" and (m := RAN.search(str(d.get("content") or ""))):
                tl.mark("run", clock(m[2]))
    return tl.spans()


def jsonl(f: pathlib.Path | None) -> list[dict]:
    """A log's lines, a dict each; [] without one."""
    rows = []
    for line in f.read_text().splitlines() if f else []:
        try:
            rows.append(json.loads(line))
        except ValueError:
            continue  # a line cut off by the session's end
    return rows


def log_of(trial: pathlib.Path) -> list[dict]:
    """Claude Code's own log of a trial (its longest session file), a dict a line; [] without one."""
    return jsonl(max(trial.glob("sessions/projects/*/*.jsonl"), key=lambda p: p.stat().st_size, default=None))


def spans_of(trial: pathlib.Path) -> list[list]:
    """What a trial's time went to, from its agent's own log: Codex's rollout, Antigravity's steps or Claude Code's."""
    if rollout := max(trial.glob("sessions/*/*/*/rollout-*.jsonl"), key=lambda p: p.stat().st_size, default=None):
        return codex_spans(jsonl(rollout))
    if (agy := trial / "antigravity-cli.trajectory.jsonl").is_file():
        return agy_spans(jsonl(agy))
    return spans(log_of(trial))


def board_jobs(board: dict) -> dict[str, dict]:
    """The board's sessions by job: each its row's model and effort and its task."""
    return {s["job"]: {"model": r.get("model") or r["name"], "effort": r.get("effort") or "", "task": t}
            for r in board.get("rows", []) if r.get("kind") == "bench" for t, x in r.get("tasks", {}).items() for s in x.get("sessions", []) if s.get("job")}


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--jobs", type=pathlib.Path, help="the Bench's Harbor jobs")
    ap.add_argument("--board", type=pathlib.Path, help="the board (web/league.json): its sessions are the ones traced")
    ap.add_argument("--out", type=pathlib.Path, help="the folder of traces, one <job>.json a session")
    ap.add_argument("--census", type=pathlib.Path, nargs="+", help="instead, these jobs' census: a JSON line each")
    a = ap.parse_args()
    if a.census:
        for job in a.census:
            for f in sorted(job.glob("*/agent/trajectory.json")):
                stops = [[r["t"], r["back"]] for r in stops_of(f.parent)]
                print(json.dumps({"job": job.name, **scrubbed(census(json.loads(f.read_text()))), "stops": stops}, ensure_ascii=False))
        return
    if not (a.jobs and a.board and a.out):
        ap.error("--jobs, --board and --out, or --census")
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    a.out.mkdir(parents=True, exist_ok=True)
    for job, meta in sorted(board_jobs(json.loads(a.board.read_text())).items()):
        found = sorted((a.jobs / job).glob("*/agent/trajectory.json"))
        if not found:
            log.info("%s: no trajectory", job)
            continue
        got = transcript(json.loads(found[-1].read_text()))
        got["rows"] = with_stops(got["rows"], stops_of(found[-1].parent))
        got = scrubbed({"job": job, **meta, **got, "spans": spans_of(found[-1].parent)})
        (a.out / f"{job}.json").write_text(json.dumps(got, separators=(",", ":"), ensure_ascii=False) + "\n")
        log.info("%s: %d rows, %d measured", job, len(got["rows"]), sum(r["k"] == "measured" for r in got["rows"]))


if __name__ == "__main__":
    main()
