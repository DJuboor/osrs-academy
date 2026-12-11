"""Make a world owner's account, run on the worlds' host (`just owner add <name>`): the password on stdin, the token from
the host's secrets, then each url given (one world per account group) logs the name in, which creates the account, and
out again. A name already in config.yaml's owners is refused by the worlds (no one registers an owner's name), so the
account is made first and the name listed after. Stdlib only: the host's python3."""

import json
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path


def call(url: str, token: str, name: str, args: dict, key: str = "") -> dict:
    body = json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": name, "arguments": args}})
    headers = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream", "X-Academy-Token": token}
    if key:
        headers["X-Academy-Agent-Key"] = key
    with urllib.request.urlopen(urllib.request.Request(url, body.encode(), headers), timeout=60) as r:
        text = r.read().decode()
    msg = json.loads(text[text.index("{"):]) if not text.startswith("{") else json.loads(text)
    if "error" in msg:
        raise RuntimeError(msg["error"].get("message", str(msg["error"])))
    res = msg["result"]
    out = "\n".join(c.get("text", "") for c in res.get("content", []))
    if res.get("isError"):
        raise RuntimeError(out)
    return json.loads(out) if out.startswith("{") else {"text": out}


def main() -> int:
    args = sys.argv[1:]
    wait = 0.0  # --wait <seconds>: a world not answering yet (just started) is asked again until then
    if args[:1] == ["--wait"]:
        wait, args = float(args[1]), args[2:]
    secrets, name, urls = Path(args[0]).expanduser(), args[1], args[2:]
    password = sys.stdin.readline().rstrip("\n")
    token = next((line.split("=", 1)[1].strip() for line in secrets.read_text().splitlines() if line.startswith("OPERATOR_TOKEN=")), "")
    failed = 0
    deadline = time.monotonic() + wait
    for url in urls:
        while True:
            try:
                status = call(url, token, "login", {"username": name, "password": password})
                call(url, token, "logout", {"player": name}, status.get("key", ""))
                print(f"{url}: {name} made")
            except (urllib.error.URLError, ConnectionError, TimeoutError) as e:
                if isinstance(e, urllib.error.HTTPError) and e.code < 500:
                    failed += 1
                    print(f"{url}: {e}")
                elif time.monotonic() < deadline:
                    time.sleep(5)
                    continue
                else:
                    failed += 1
                    print(f"{url}: not running ({getattr(e, 'reason', e)}): run this again once it is")
            except (RuntimeError, OSError, ValueError) as e:
                failed += 1
                print(f"{url}: {e}")
            break
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
