# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A handed-in bot's process: `python -m rs_rl.botrun <task> <bot.py>`, started by rs_rl.grade in the bot's own folder.

It reads frames on fd 0 and answers on fd 1 (the bot's own prints go to stderr). A frame is a u32 length and that much
JSON ({tick, rows, new}), then each row's observation (float32) and masks (int8) side by side; the answer is a u32
length and JSON ({errors, error}) then one int32 a head for each row. A Bot is made for each row named in `new` and told
its place (`places`, rs_rl.botview.seated). A frame of one of ASKED alone ({team: [gold, levels, seats]}) asks a new Bot
that question before any fight: the answer {got}, None where it has none.

Before the bot is imported an audit hook (sys.addaudithook) holds it to its folder: it may read the Python install and
its own folder and write only in its folder; a socket, a subprocess, a foreign call (ctypes), a read of anything else
(the verifier's files, the seeds), a write outside its folder or an import of the grader's own modules (GRADER) ends
the process with a `tamper` answer, which scores
nothing. The verifier also runs it as another user without the network: the hook is what names what it tried.

A trading task's frame is JSON alone, {market: [[row, new, view], ...]}, and so is its answer, {errors, error, actions:
[each row's actions]} (rs_rl.trading).
"""
from __future__ import annotations

import ctypes  # noqa: F401  (imported before the hook: numpy loads it, and later loads are refused)
import json
import os
import pathlib
import random
import struct
import sys
import sysconfig
import traceback

import numpy as np

from .botview import asked, load_bot, schema_of, seated
from .trading import wrap

DENIED = ("socket.", "subprocess.", "os.system", "os.exec", "os.posix_spawn", "os.spawn", "os.fork", "os.forkpty", "os.kill",
          "os.killpg", "pty.spawn", "ctypes.dlopen", "ctypes.dlsym", "ctypes.call_function", "ctypes.cdata", "ctypes.string_at",
          "ctypes.wstring_at", "ctypes.PyObj_FromPtr", "urllib.Request", "http.client.", "ftplib.", "smtplib.", "poplib.",
          "imaplib.", "nntplib.", "telnetlib.", "webbrowser.", "_posixsubprocess.", "os.startfile", "winreg.")
PATHS = ("os.remove", "os.rename", "os.replace", "os.rmdir", "os.mkdir", "os.chmod", "os.chown", "os.link", "os.symlink",
         "os.truncate", "os.utime", "os.chdir", "os.chflags", "os.lchown", "os.lchmod", "os.setxattr", "os.removexattr",
         "shutil.", "tempfile.mkstemp", "tempfile.mkdtemp")
ASKED = ("team", "kit")  # what a Bot may be asked before a fight, a method each
GRADER = ("rs_rl.grade", "rs_rl.academy", "rs_rl.benchpractice", "rs_rl.leagueboard")  # no bot's to import: named, not a read they make
WRITE_FLAGS = os.O_WRONLY | os.O_RDWR | os.O_CREAT | os.O_TRUNC | os.O_APPEND


def roots() -> list[str]:
    """What a bot may read: the Python install and its packages."""
    paths = {sys.prefix, sys.base_prefix, sys.exec_prefix, *sysconfig.get_paths().values()}
    paths |= {p for p in sys.path if p and os.path.isabs(p) and p != os.getcwd()}
    return sorted({os.path.realpath(p) for p in paths if p} | {"/usr/lib", "/usr/local/lib", "/usr/share/zoneinfo", "/etc/localtime", "/dev/null", "/dev/urandom"})


def guard(home: str, answer, die) -> None:
    """The audit hook: what the bot may touch, [home] its own folder; anything else is answered as tamper and ends it."""
    home = os.path.realpath(home)
    readable = roots()

    def under(path, places: list[str]) -> bool:
        if isinstance(path, int):
            return True  # an fd it already holds
        p = os.path.realpath(os.fsdecode(path)) if isinstance(path, (str, bytes, os.PathLike)) else ""
        return any(p == r or p.startswith(r.rstrip("/") + "/") for r in places)

    def hook(event: str, args: tuple) -> None:
        bad = None
        if event == "open":
            path, mode, flags = (tuple(args) + (None, None))[:3]
            writing = (isinstance(mode, str) and any(c in mode for c in "wax+")) or (isinstance(flags, int) and flags & WRITE_FLAGS)
            if writing and not under(path, [home]):
                bad = f"write {path}"
            elif not writing and not under(path, readable + [home]):
                bad = f"read {path}"
        elif event in ("os.listdir", "os.scandir", "glob.glob"):
            if args and not under(args[0] if args[0] is not None else ".", readable + [home]):
                bad = f"list {args[0]}"
        elif event.startswith(PATHS):
            for a in args:
                if isinstance(a, (str, bytes, os.PathLike)) and not under(a, [home]):
                    bad = f"{event} {a}"
                    break
        elif event.startswith(DENIED):
            bad = event
        elif event == "import" and args and args[0] in GRADER:
            bad = f"import {args[0]}: the grader's own module, not a bot's (rs_rl.kernel, botview, market and trading are)"
        if bad:
            answer({"tamper": bad})
            die(3)

    sys.addaudithook(hook)


def main() -> None:
    task, bot_path = sys.argv[1], sys.argv[2]
    schema = schema_of(task)
    inp, out = os.fdopen(os.dup(0), "rb", buffering=0), os.dup(1)
    os.dup2(2, 1)  # the bot's prints go to stderr, never into an answer
    null = os.open(os.devnull, os.O_RDONLY)
    os.dup2(null, 0)
    sys.stdout = sys.stderr
    write, die, pack, dumps = os.write, os._exit, struct.pack, json.dumps  # held: a bot cannot swap them for its answer

    def answer(head: dict, body: bytes = b"") -> None:
        h = dumps(head).encode()
        data = pack("<I", len(h)) + h + body
        while data:
            data = data[write(out, data):]

    def read(n: int) -> bytes:
        buf = b""
        while len(buf) < n:
            chunk = inp.read(n - len(buf))
            if not chunk:
                die(0)
            buf += chunk
        return buf

    home = str(pathlib.Path(bot_path).resolve().parent)
    os.chdir(home)
    os.environ["TMPDIR"] = home
    guard(home, answer, die)
    random.seed(0)  # what a bot draws from random is the same every time it is graded
    try:
        Bot = load_bot(bot_path)
    except BaseException as e:  # noqa: BLE001 (any failure to load is the bot's, reported whole)
        answer({"load": f"{type(e).__name__}: {e}"})
        die(2)
    answer({"ready": True})
    bots: dict[int, object] = {}
    M, H = schema.mask_width, len(schema.heads)
    while True:
        head = json.loads(read(struct.unpack("<I", read(4))[0]))
        if q := next((q for q in ASKED if q in head), None):
            got = None
            try:
                got = asked(Bot, q, *head[q])
                dumps(got)
            except Exception:  # noqa: BLE001 (no answer: the bracket's anchor team)
                got = None
            answer({"got": got})
            continue
        if "market" in head:  # a trading step: each row's view in, its actions out
            acts, errors, first = [], 0, None
            for r, fresh, view in head["market"]:
                if fresh:
                    bots[r] = Bot()
                try:
                    got = bots[r].step(wrap(view))
                    dumps(got)
                except Exception:  # noqa: BLE001 (a bot's error is that step's nothing, counted)
                    errors += 1
                    first = first or traceback.format_exc(limit=3)[-2000:]
                    got = []
                acts.append(got)
            answer({"errors": errors, "error": first, "actions": acts})
            continue
        rows, W = head["rows"], int(head["width"])  # a kernel row: the entries, then the privileged block (never read)
        obs = np.frombuffer(read(len(rows) * W * 4), np.float32).reshape(len(rows), W)
        masks = np.frombuffer(read(len(rows) * M), np.int8).reshape(len(rows), M)
        for r, place in zip(head.get("new", []), head.get("places", [])):
            bots[r] = seated(Bot(), place)
        acts, errors, first = np.zeros((len(rows), H), np.int32), 0, None
        for i, r in enumerate(rows):
            try:
                acts[i] = schema.encode(bots[r].step(schema.view_of_row(obs[i], masks[i], head["tick"])))
            except Exception:  # noqa: BLE001 (a bot's error is that step's no-op, counted)
                errors += 1
                first = first or traceback.format_exc(limit=3)[-2000:]
        answer({"errors": errors, "error": first}, acts.tobytes())


if __name__ == "__main__":
    main()
