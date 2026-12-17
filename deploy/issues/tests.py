#!/usr/bin/env python3
"""Beta's manual tests, which are GitHub issues (server platform.beta): `just tests`, `just tests new`.

    tests.py list                 the three kinds Beta shows (Check, Verify a fix, Help reproduce) with their ages, then
                                  the failed, cant-repro and setup-error issues to look at
    tests.py new <draft.json|->   open a Check: a `manual-test` issue whose body Beta parses (check, covers, area, where,
                                  numbered steps, a fenced setup block); a .jsonl of drafts opens one each
    tests.py check [n ...]        dry-run each open Check's setup on a dev account (login, setup, logout, as `bugs.py
                                  stage` does); a refused one, or one with a named place and no tile, gets `setup-error`
                                  and a comment; one that passes loses the label
    tests.py push [build]         `apply`, then the open Checks, Verifies and Help reproduces to Beta (POST /api/beta/issues
                                  with the host's operator token, read there), each with whether [build] (default HEAD:
                                  the ship's) holds its Covers commit (git, here) and a report's state.json setup and
                                  repro.json; then `check` of the new Checks when DEV_PORT is set. Beta holds no
                                  GitHub key: this is how it learns its tests
    tests.py apply                Beta's results waiting in the bucket (test-<issue>-<stamp>.zip, server platform.beta.Beta)
                                  put on their issues with this Mac's gh login: the files committed to tests/<n>/<stamp>/ on
                                  the reports branch, the comment, the label moves, a nits issue; each once
                                  (~/.cache/rs-tests-applied.json)
    tests.py shipped <from> <to>  after a ship's push: each issue a commit in from..to names with "fixes #n" that is an
                                  in-game report or a Check is reopened as `verify` (`failed` taken off), its Covers set to
                                  the fix, with a comment

A draft (first-issues.jsonl's rows): {title, area, check, covers, where: beta | live, place, steps: [...],
setup: {agent layer's setup form} | null}. A Check on the live world names it (**On:** World 6) and is shown without Set
up. From the environment (the justfile sets them): ACADEMY_HOST, ACADEMY_REMOTE,
DEV_PORT; `gh` reads this checkout's repository, or GH_REPO.
"""

from __future__ import annotations

import calendar
import importlib.util
import json
import os
import re
import shutil
import subprocess
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
MANUAL, VERIFY, NEEDS_REPRO, FAILED, CANT_REPRO, SETUP_ERROR = "manual-test", "verify", "needs-repro", "failed", "cant-repro", "setup-error"
LABELS = {MANUAL: "a Check: new work that needs eyes on Beta", VERIFY: "a fix for it shipped: verify on Beta",
          NEEDS_REPRO: "nobody has made it happen again: Help reproduce on Beta", FAILED: "a check or a fix failed on Beta",
          CANT_REPRO: "three players tried and could not reproduce it", "reproduced": "made to happen again; its repro script is attached",
          SETUP_ERROR: "its setup was refused on the dev world",
          "ai-check": "a player's AI ran it on Beta: information, not a person's pass"}
PLACELESS = {"anywhere", "title screen"}
SETUP_KEYS_THAT_PLACE = {"x", "fightCaves", "corp", "inferno", "kbd", "dagannothKings", "kalphiteQueen", "chaosElemental", "randomEvent"}
CHECKED = os.path.expanduser("~/.cache/rs-tests-checked.json")


def gh(*args: str, input: bytes | None = None) -> str:
    if not shutil.which("gh"):
        raise SystemExit("tests: needs the GitHub CLI, signed in to this repository's GitHub: install gh, then gh auth login")
    p = subprocess.run(["gh", *args], capture_output=True, cwd=ROOT, input=input)
    if p.returncode != 0:
        raise SystemExit(f"tests: gh {' '.join(args[:2])} failed: {p.stderr.decode(errors='replace').strip()}: needs the GitHub CLI signed in to this repository's GitHub (gh auth login)")
    return p.stdout.decode()


def bugs():
    spec = importlib.util.spec_from_file_location("bugs", os.path.join(ROOT, "deploy", "issues", "bugs.py"))
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


# ---- the body ----

def body(d: dict) -> str:
    """A Check's issue body, as Beta parses it (platform.beta.TestIssues)."""
    lines = [f"**Check:** {d['check']}", f"**Covers:** {d['covers']}", f"**Area:** {d['area']}", f"**Where:** {d.get('place') or 'anywhere'}"]
    on = {"live": "World 6"}.get(d.get("where", "beta"))
    if on:
        lines.append(f"**On:** {on}")
    out = "\n".join(lines) + "\n\n### Steps\n" + "".join(f"{i + 1}. {s}\n" for i, s in enumerate(d["steps"]))
    if on is None:
        out += "\n### Setup\n```json\n" + json.dumps(d.get("setup") or {}) + "\n```\n"
    return out


def parse_setup(text: str) -> dict | None:
    m = re.search(r"^### Setup\s*\n```(?:json)?\s*\n(.*?)\n\s*```", text or "", re.M | re.S)
    return json.loads(m.group(1)) if m else None


def field(text: str, name: str) -> str | None:
    m = re.search(rf"^\*\*{name}:\*\*[ \t]*(.*)$", text or "", re.M)
    return m.group(1).strip() if m else None


def ensure_labels() -> None:
    have = {l["name"] for l in json.loads(gh("label", "list", "--limit", "200", "--json", "name"))}
    for name, about in LABELS.items():
        if name not in have:
            gh("label", "create", name, "--description", about)


def new(drafts: list[dict]) -> list[int]:
    ensure_labels()
    made = []
    for d in drafts:
        for k in ("title", "check", "covers", "area", "steps"):
            if not d.get(k):
                raise SystemExit(f"tests: the draft {d.get('title')!r} has no {k}")
        url = gh("issue", "create", "--title", d["title"], "--body", body(d), "--label", MANUAL).strip()
        n = int(url.rstrip("/").rsplit("/", 1)[1])
        made.append(n)
        print(f"#{n}  {d['title']}")
    return made


# ---- check: each setup on the dev world ----

def unplaced(text: str, setup: dict) -> str | None:
    """Why a setup cannot stand alone: its place is named but it puts the player nowhere (no tile, no boss kit)."""
    place = (field(text, "Where") or "anywhere").lower()
    if place in PLACELESS or SETUP_KEYS_THAT_PLACE & set(setup):
        return None
    return f"no tile for {field(text, 'Where')}: the setup needs x, y, z (or a boss kit) to take the player there"


def check(port: str, numbers: list[str] | None = None, only_new: bool = False) -> None:
    """Dry-runs the open Checks' setups (those named, or every one; [only_new]: those not checked since their last edit)."""
    rows = json.loads(gh("issue", "list", "--label", MANUAL, "--state", "open", "--limit", "300", "--json", "number,body,labels,updatedAt"))
    if numbers:
        rows = [r for r in rows if str(r["number"]) in numbers]
    seen = {}
    if only_new and os.path.exists(CHECKED):
        seen = json.load(open(CHECKED))
        rows = [r for r in rows if seen.get(str(r["number"])) != r["updatedAt"]]
    tries, verdicts = [], {}
    for r in rows:
        if field(r["body"], "On"):
            continue  # off Beta: nothing to set up
        try:
            setup = parse_setup(r["body"])
        except ValueError as e:
            verdicts[r["number"]] = f"the setup block is not JSON: {e}"
            continue
        if setup is None:
            verdicts[r["number"]] = "no ### Setup block"
            continue
        why = unplaced(r["body"], setup)
        if why:
            verdicts[r["number"]] = why
        elif setup:
            # invulnerable is Beta's own (the dev world refuses it): the rest of the setup is what is tried
            tries.append({"number": r["number"], "setup": {k: v for k, v in setup.items() if k != "invulnerable"}})
        else:
            verdicts[r["number"]] = None
    if tries:
        for t in json.loads(bugs().on_host("setups", port, payload=tries, capture=True)):
            verdicts[t["number"]] = t["error"]
    for r in rows:
        if r["number"] not in verdicts:
            continue
        err, labels = verdicts[r["number"]], {l["name"] for l in r["labels"]}
        n = str(r["number"])
        if err:
            if SETUP_ERROR not in labels:
                gh("issue", "edit", n, "--add-label", SETUP_ERROR)
                gh("issue", "comment", n, "--body", f"**Setup refused** on the dev world (`tests.py check`), so Beta leaves it out until the body is fixed:\n\n```text\n{err}\n```")
            print(f"#{n}  setup-error  {err[:140]}")
        else:
            if SETUP_ERROR in labels:
                gh("issue", "edit", n, "--remove-label", SETUP_ERROR)
            print(f"#{n}  ok")
    if only_new:
        os.makedirs(os.path.dirname(CHECKED), exist_ok=True)
        seen.update({str(r["number"]): r["updatedAt"] for r in rows})
        json.dump(seen, open(CHECKED, "w"))


# ---- shipped: fixes #n become verify ----

def fixed(log: str) -> dict[int, str]:
    """Issue -> the commit (short) whose message says "fixes #n", from `git log --format=%h%x00%B%x01`."""
    out = {}
    for entry in log.split("\x01"):
        if "\x00" not in entry:
            continue
        sha, msg = entry.strip().split("\x00", 1)
        for n in re.findall(r"\bfix(?:es|ed)?\s+#(\d+)", msg, re.I):
            out.setdefault(int(n), sha)
    return out


def with_covers(text: str, sha: str) -> str:
    """The body with its **Covers:** line set to [sha] (a report's gets one at the top)."""
    if re.search(r"^\*\*Covers:\*\*", text or "", re.M):
        return re.sub(r"^\*\*Covers:\*\*.*$", f"**Covers:** {sha}", text, count=1, flags=re.M)
    return f"**Covers:** {sha}\n\n{text or ''}"


def shipped(frm: str, to: str) -> None:
    log = subprocess.run(["git", "log", "--format=%h%x00%B%x01", f"{frm}..{to}"], capture_output=True, text=True, cwd=ROOT, check=True).stdout
    for n, sha in sorted(fixed(log).items()):
        i = json.loads(gh("issue", "view", str(n), "--json", "number,body,labels,state"))
        labels = {l["name"] for l in i["labels"]}
        if not {"in-game", MANUAL} & labels:
            continue
        ensure_labels()
        open(os.path.join(os.environ.get("TMPDIR", "/tmp"), f"verify-{n}.md"), "w").write(with_covers(i["body"], sha))
        gh("issue", "edit", str(n), "--body-file", os.path.join(os.environ.get("TMPDIR", "/tmp"), f"verify-{n}.md"), "--add-label", VERIFY,
           *(["--remove-label", FAILED] if FAILED in labels else []))
        if i["state"] != "OPEN":
            gh("issue", "reopen", str(n))
        gh("issue", "comment", str(n), "--body", f"Shipped in `{to}` ({sha}): verify on Beta.")
        print(f"#{n}  verify  ({sha})")
        # a report from Discord hears of it in its thread (the body's own Report row: the last, after the player's words)
        told = re.findall(r"^\| Report \| \[`([\w-]+)`\].*, from the discord \|$", i["body"], re.M)
        if told:
            try:
                bugs().answer(told[-1], "fixed", "Live now.")
            except SystemExit as e:
                print(e)


# ---- Beta: the issues pushed to it, its results applied (it holds no GitHub key) ----

APPLIED = os.path.expanduser("~/.cache/rs-tests-applied.json")
COULDNT_LIMIT = 3  # platform.beta.TestIssues.COULDNT_LIMIT


def cfg(*args: str) -> str:
    p = subprocess.run(["uv", "run", "-q", "--script", os.path.join(ROOT, "deploy", "config.py"), *args], capture_output=True, text=True, cwd=ROOT)
    if p.returncode != 0:
        raise SystemExit(f"tests: config.py {' '.join(args)}: {p.stderr.strip()}")
    return p.stdout.strip()


def holds(covers: str, build: str) -> bool:
    """Whether [build] holds [covers], by this checkout's git (a commit it does not know: not yet)."""
    return subprocess.run(["git", "merge-base", "--is-ancestor", covers, build.removesuffix("-dirty")], cwd=ROOT, capture_output=True).returncode == 0


def beta_issues(build: str) -> list[dict]:
    """The open issues Beta may list, as GitHub's JSON with holds and, for a report, its files' setup and script."""
    b, seen = bugs(), {}
    for label in (MANUAL, VERIFY, NEEDS_REPRO):
        for r in json.loads(gh("issue", "list", "--label", label, "--state", "open", "--limit", "300", "--json", "number,title,body,labels,createdAt")):
            seen[r["number"]] = r
    out = []
    for n, r in sorted(seen.items()):
        i = {"number": n, "title": r["title"], "body": r["body"], "labels": r["labels"], "created_at": r["createdAt"]}
        covers = field(r["body"], "Covers")
        i["holds"] = bool(covers) and holds(covers, build)
        if "/tree/reports/reports/" in (r["body"] or ""):
            try:
                ref = b.report_ref(r)
                i["report_setup"] = json.loads(b.file(ref, "state.json")).get("setup")
                i["report_repro"] = json.loads(b.file(ref, "repro.json"))
            except (SystemExit, ValueError):
                pass  # a report without those files is listed without steps or Set up
        out.append(i)
    return out


def to_beta(payload: dict) -> dict:
    """POSTs [payload] to Beta's /api/beta/issues on its host, with the operator token read there."""
    host, data = cfg("host", "beta"), cfg("get", "data_dir")
    port = next(l.split("=", 1)[1] for l in cfg("env", "beta").splitlines() if l.startswith("AGENT_PORT="))
    cmd = (f"curl -sS --max-time 60 --data-binary @- -H \"X-Academy-Token: $(grep '^OPERATOR_TOKEN=' {data}/secrets.env | cut -d= -f2-)\" "
           f"http://127.0.0.1:{port}/api/beta/issues")
    argv = ["bash", "-c", cmd] if host == "local" else ["ssh", host, cmd]
    p = subprocess.run(argv, input=json.dumps(payload).encode(), capture_output=True)
    if p.returncode != 0:
        raise SystemExit(f"tests: Beta did not take the issues: {p.stderr.decode(errors='replace').strip()}")
    return json.loads(p.stdout or b"{}")


def push(build: str) -> None:
    apply()
    issues = beta_issues(build)
    answer = to_beta({"issues": issues})
    print(f"Beta: {len(issues)} open issues sent, {len(answer.get('listed', []))} listed on {build[:9]}")
    if os.environ.get("DEV_PORT"):
        check(os.environ["DEV_PORT"], only_new=True)


def apply() -> None:
    b = bugs()
    s3, rows = b.outbox("results")
    done = set(json.load(open(APPLIED))) if os.path.exists(APPLIED) else set()
    repo = b.this_repo() if rows else ""
    for r in rows:
        if r["name"] in done:
            continue
        files = b.unzip(b.aws("s3", "cp", "--only-show-errors", b.bucket_url(s3, r["key"]), "-"))
        res = json.loads(files.pop("result.json"))
        n = str(res["issue"])
        where = f"tests/{n}/{res['stamp']}"
        b.commit_files(where, f"Test #{n}", files)
        gh("issue", "comment", n, "--body-file", "-", input=res["comment"].replace("{files}", f"https://github.com/{repo}/blob/{b.BRANCH}/{where}").encode())
        add, remove, close = list(res["move"]["add"]), list(res["move"]["remove"]), res["move"]["close"]
        now = json.loads(gh("issue", "view", n, "--json", "labels,comments"))
        # three different players' Couldn't reproduce: cant-repro (an AI's result is an AI check: it moves no label but its own)
        if res["kind"] == "reproduce" and res["outcome"] == "fail" and not res.get("ai"):
            said = {m.group(1) for c in now["comments"] for m in [re.match(r"^\*\*Couldn't reproduce\*\* by (\S+)", c.get("body") or "")] if m}
            if len(said) >= COULDNT_LIMIT:
                add, remove = [CANT_REPRO], [NEEDS_REPRO]
        have = {l["name"] for l in now["labels"]}
        if "ai-check" in add and "ai-check" not in have:
            ensure_labels()
        if add:
            gh("issue", "edit", n, "--add-label", ",".join(add))
        if have & set(remove):
            gh("issue", "edit", n, "--remove-label", ",".join(sorted(have & set(remove))))
        if res.get("nits"):
            gh("issue", "create", "--title", res["nits"]["title"], "--body-file", "-", "--label", "enhancement", input=res["nits"]["body"].encode())
        if close:
            gh("issue", "close", n, "--reason", "completed")
        print(f"#{n}: {res['outcome']} by {res['by']} applied")
        done.add(r["name"])
        os.makedirs(os.path.dirname(APPLIED), exist_ok=True)
        json.dump(sorted(done), open(APPLIED, "w"))


# ---- list ----

def age(iso: str) -> str:
    s = max(0, time.time() - calendar.timegm(time.strptime(iso[:19], "%Y-%m-%dT%H:%M:%S")))
    return f"{int(s // 86400)}d" if s >= 86400 else f"{int(s // 3600)}h" if s >= 3600 else f"{int(s // 60)}m"


def list_tests() -> None:
    def rows(label: str) -> list:
        return json.loads(gh("issue", "list", "--label", label, "--state", "open", "--limit", "300", "--json", "number,title,labels,createdAt"))
    for title, label, skip in (("Check", MANUAL, {VERIFY, SETUP_ERROR, FAILED}), ("Verify a fix", VERIFY, set()), ("Help reproduce", NEEDS_REPRO, set())):
        rs = [r for r in rows(label) if not skip & {l["name"] for l in r["labels"]}]
        print(f"{title} ({len(rs)})")
        for r in sorted(rs, key=lambda r: r["number"]):
            print(f"  #{r['number']}  {age(r['createdAt'])}  {r['title']}")
    for label in (FAILED, CANT_REPRO, SETUP_ERROR):
        rs = rows(label)
        if rs:
            print(f"{label} ({len(rs)})")
            for r in sorted(rs, key=lambda r: r["number"]):
                print(f"  #{r['number']}  {age(r['createdAt'])}  {r['title']}")


def main(argv: list[str]) -> None:
    if not argv or argv[0] in ("-h", "--help"):
        print(__doc__)
        return
    cmd, args = argv[0], argv[1:]
    if cmd == "list":
        list_tests()
    elif cmd == "new" and len(args) == 1:
        text = sys.stdin.read() if args[0] == "-" else open(args[0]).read()
        drafts = [json.loads(l) for l in text.splitlines() if l.strip()] if args[0].endswith(".jsonl") else [json.loads(text)]
        new(drafts)
    elif cmd == "check":
        check(os.environ.get("DEV_PORT") or sys.exit("tests: DEV_PORT (the dev world's agent port) is not set"), [a.lstrip("#") for a in args] or None)
    elif cmd == "push" and len(args) <= 1:
        push(args[0] if args else subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip())
    elif cmd == "apply" and not args:
        apply()
    elif cmd == "shipped" and len(args) == 2:
        shipped(*args)
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
