#!/usr/bin/env python3
"""What ships says what is true now: no dates of changes, plan or task ids, private issue numbers or people's names in
comments, docs or the content board's notes. Git keeps the history. The gate runs it (deploy/gate.sh); by hand:
`python3 deploy/present.py` prints each line it refuses and exits 1 if there is one.

Read: the comment part of code lines (after //, #, --, or a line opening with *, /* or ///), every line of a .md file,
and the content board's `note` fields. Not read: string literals and code, data (server/data, wiki/data, wiki/pages,
the research logs and league records, test resources), and the files made elsewhere (knowledge/, LICENSE, NOTICE.md's
upstream table). A line that cites a source keeps its date (a wiki page fetched or read on a day, a capture, a game
update), as does a date that is data.

Names (read in whole lines, code and strings too): `.present-names` at the repository's root (one regular expression a line; not exported with the repository) adds
the patterns of people's names the check refuses (`prose <pattern>`: in prose only, where a game's own text may say
the same word); without it, names are not checked."""

import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CODE = {".kt", ".java", ".py", ".sh", ".rs", ".js", ".ts", ".swift", ".yml", ".yaml", ".toml", ".conf", ".sql"}
SKIP = re.compile(r"^(server/data/|wiki/data/|wiki/pages/|wiki/knowledge/|.*/knowledge/|research/rl/experiments\.jsonl"
                  r"|research/rl/provenance\.jsonl|research/rl/league/.*\.json$|.*/src/test/resources/|.*LICENSE"
                  r"|NOTICE\.md$|deploy/issues/test_tests\.py$|PLAN\.md$|CLAUDE\.md$|deploy/present\.py$|deploy/test_present\.py$|client/lib/"
                  r"|research/orb/renderer/src/mapviewer/)")
# a date of a change ("2026-12-09"), a plan or review id, a private issue number
REFUSED = [
    (re.compile(r"\b20(2[4-9])-(0\d|1[0-2])-[0-3]\d\b"), "a date"),
    (re.compile(r"\bPLAN\b(?!\s*[=(\[.])"), "a plan reference"),
    (re.compile(r"\bVNEXT\b|\bvNext\b|RL-PLAN"), "a plan reference"),
    (re.compile(r"\bsecurity (round|review) [A-Z]?\d"), "a review label"),
    (re.compile(r"(?<![\w&/])\(?#\d{2,4}\b(?![0-9a-fA-F])"), "an issue number"),
]
# what a line may say beside a date or a number: a source it cites, an upstream tracker, a data or version field
CITES = re.compile(r"fetched|\bread\b|captur|archived|as of|wiki|update of|Jagex|news post|upstream|\bGL #|gitlab"
                   r"|VERSION|version|Copyright|\(c\)|author|CC BY|RFI|github\.com/|seed|snapshot|\.json\b|\.jsonl\b|log line|20\d\d-\d\d-\d\dT",
                   re.I)


def comment_of(path: str, line: str) -> str | None:
    """The comment part of a code line, or None when it has none."""
    s = line.lstrip()
    if s.startswith(("*", "/*", "///", "//")):
        return s
    if path.endswith((".py", ".sh", ".yml", ".yaml", ".toml", ".conf")) or Path(path).name == "justfile":
        m = re.search(r"(^|\s)#(?![0-9a-fA-F]{6}\b)", line)
        return line[m.end():] if m else None
    if path.endswith(".sql"):
        return line.split("--", 1)[1] if "--" in line else None
    m = re.search(r"\s//\s", line)
    return line[m.start():] if m else None


def texts(path: str, root: Path = ROOT):
    """(line number, its prose, the whole line) for what a file says in prose."""
    p = root / path
    try:
        lines = p.read_text(encoding="utf-8").split("\n")
    except (UnicodeDecodeError, FileNotFoundError, IsADirectoryError):
        return
    if path == "wiki/progress.jsonl":
        for n, line in enumerate(lines, 1):
            if line.strip():
                note = str(json.loads(line).get("note", ""))
                yield n, note, note
    elif path.endswith(".md"):
        for n, line in enumerate(lines, 1):
            yield n, line, line
    elif p.suffix in CODE or p.name == "justfile":
        for n, line in enumerate(lines, 1):
            yield n, comment_of(path, line) or "", line


def names(root: Path = ROOT) -> list[tuple[re.Pattern, bool]]:
    """The names to refuse, each with whether it is read in prose only (a line `prose <pattern>`) or in whole lines."""
    f = root / ".present-names"
    if not f.exists():
        return []
    out = []
    for l in f.read_text().splitlines():
        l = l.strip()
        if l and not l.startswith("#"):
            prose = l.startswith("prose ")
            out.append((re.compile(l[6:] if prose else l), prose))
    return out


def check(paths: list[str], root: Path = ROOT) -> list[str]:
    who = names(root)
    out = []
    for path in paths:
        if SKIP.match(path):
            continue
        for n, text, line in texts(path, root):
            for rx, what in REFUSED:
                if rx.search(text) and not CITES.search(line):
                    out.append(f"{path}:{n}: {what}: {text.strip()[:140]}")
                    break
            else:
                for rx, prose in who:
                    if rx.search(text if prose else line) and not CITES.search(line):
                        out.append(f"{path}:{n}: a person's name: {line.strip()[:140]}")
                        break
    return out


def main() -> int:
    paths = subprocess.run(["git", "ls-files"], cwd=ROOT, capture_output=True, text=True, check=True).stdout.split()
    bad = check(paths)
    for line in bad:
        print(line)
    if bad:
        print(f"present: {len(bad)} lines say when, who or which plan item; say what is true now (CLAUDE.md, git keeps"
              " the history)")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
