"""Rename a character on every world given, run on the worlds' host (`just owner rename <old> <new>`): the operator token
from the host's secrets, then POST /api/owner/rename (server platform.accounts.Rename) to each url. Every world checks
first (logged out everywhere, the new name free and valid, the old one held by some world); only when all agree does
each rename, copying what it changes first and saying where. Stdlib only: the host's python3."""

import json
import sys
import urllib.error
import urllib.request
from pathlib import Path


def post(url: str, token: str, body: dict) -> dict:
    """One call to a world's rename route: its answer, an error answer included."""
    req = urllib.request.Request(f"{url}/api/owner/rename", json.dumps(body).encode(),
                                 {"Content-Type": "application/json", "X-Academy-Token": token})
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            return json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        return json.loads(e.read().decode() or "{}") or {"error": f"HTTP {e.code}"}
    except urllib.error.URLError as e:
        return {"error": f"not running ({e.reason}): every world must be up for a rename"}


def main() -> int:
    secrets, old, new, urls = Path(sys.argv[1]).expanduser(), sys.argv[2], sys.argv[3], sys.argv[4:]
    token = next((line.split("=", 1)[1].strip() for line in secrets.read_text().splitlines() if line.startswith("OPERATOR_TOKEN=")), "")
    checks = {url: post(url, token, {"old": old, "new": new, "check": True}) for url in urls}
    refused = {url: a["error"] for url, a in checks.items() if "error" in a}
    for url, why in refused.items():
        print(f"{url}: refused: {why}")
    if not refused and not any(a.get("account") or a.get("save") for a in checks.values()):
        refused["*"] = f"no world has {old}"
        print(f"refused: no world has {old}")
    if refused:
        return 1
    failed = 0
    for url in urls:
        a = post(url, token, {"old": old, "new": new})
        if "error" in a:
            failed += 1
            print(f"{url}: FAILED: {a['error']}")
            continue
        print(f"{url} (world {a['world']}): backup {a['backup']}")
        for line in a["carried"]:
            print(f"    {line}")
            failed += "FAILED" in line
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
