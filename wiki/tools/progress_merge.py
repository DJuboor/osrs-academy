"""Git merge driver for wiki/progress.jsonl: merges the board row by row by id.

Union merging kept both versions of a row two branches had edited, so merges brought back stale duplicates. Here a row
edited on one side takes that edit, a row added on either side stays once, and a row both sides changed differently
is left between conflict markers. `just setup` copies it into the repository's git directory and registers that copy,
never this file: a merge runs only the copy made at setup, not a version the merge itself brings in.
"""

import json
import sys


def rows(path: str) -> dict[str, str]:
    out = {}
    with open(path) as f:
        for line in f:
            line = line.rstrip("\n")
            if line.strip():
                out[json.loads(line)["id"]] = line
    return out


def merge(base: dict[str, str], ours: dict[str, str], theirs: dict[str, str]) -> tuple[list[str], list[str]]:
    lines, clashes = [], []
    for i in list(ours) + [i for i in theirs if i not in ours]:
        b, o, t = base.get(i), ours.get(i), theirs.get(i)
        if o == t or t == b:
            v = o
        elif o == b:
            v = t
        else:
            clashes.append(i)
            v = f"<<<<<<< ours\n{o or ''}\n=======\n{t or ''}\n>>>>>>> theirs"
        if v is not None:
            lines.append(v)
    return lines, clashes


def main(base: str, ours: str, theirs: str) -> int:
    lines, clashes = merge(rows(base), rows(ours), rows(theirs))
    with open(ours, "w") as f:
        f.write("".join(line + "\n" for line in lines))
    for i in clashes:
        print(f"progress.jsonl: both sides changed {i}", file=sys.stderr)
    return 1 if clashes else 0


if __name__ == "__main__":
    sys.exit(main(*sys.argv[1:4]))
