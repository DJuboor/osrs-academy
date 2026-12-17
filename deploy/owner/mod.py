"""Moderation from the shell, run on a world's host (`just mod ...`): the operator token from the host's secrets, then one
POST to the world's /api/moderation (server platform.live.Moderation). Stdlib only: the host's python3.

usage: just mod <action> ...   (MOD_WORLD=<world>: another world than config.yaml's first)
  just mod mute|ban|ipban <name> <time> [reason]   time: 30m, 12h, 7d, perm   just mod ban bad_guy 7d "luring"
  just mod unmute|unban|kick|unipban <name> [reason]
  just mod rights <name> player|moderator|administrator                       just mod rights helper moderator
  just mod role <name> player|moderator|administrator|owner   (owner: the staff portal's)
  just mod twofactor <name> [reason]   turns an account's two-factor off (a lost device)
  just mod twofactor_staff [on|off]    whether staff must have two-factor on (off at first); alone, says how it stands
  just mod alts <name> | log [name] | reports | staff

On the host: mod.py <secrets.env> <world url> <action> ...; `mod.py --check <action> ...` only checks the call.
"""

import difflib
import json
import sys
import urllib.error
import urllib.request
from pathlib import Path

RIGHTS = {"player": 0, "moderator": 1, "administrator": 2, "0": 0, "1": 1, "2": 2}
ROLES = ("player", "moderator", "administrator", "owner")
TIMED = ("mute", "ban", "ipban")
ACTIONS = (*TIMED, "unmute", "unban", "kick", "unipban", "rights", "role", "twofactor", "twofactor_staff", "alts", "log", "reports", "staff")
USAGE = __doc__.split("\n\n")[1]


def body(args: list) -> dict:
    """The request for `just mod <args>`; SystemExit with the usage for anything else."""
    usage = SystemExit(USAGE)
    if not args:
        raise usage
    action, rest = args[0], args[1:]
    if action not in ACTIONS:
        near = difflib.get_close_matches(action, ACTIONS, 1, 0.5)
        raise SystemExit(f"mod: no action {action!r}{f' (did you mean {near[0]}?)' if near else ''}\n\n{USAGE}")
    if action in ("staff", "reports"):
        return {"action": action}
    if action == "log":
        return {"action": action, "target": rest[0] if rest else ""}
    if action == "twofactor_staff":
        if rest and rest[0] not in ("on", "off"):
            raise usage
        return {"action": action, "target": rest[0] if rest else "", "reason": " ".join(rest[1:])}
    if not rest:
        raise usage
    if action == "rights":
        if len(rest) != 2 or rest[1] not in RIGHTS:
            raise usage
        return {"action": action, "target": rest[0], "rights": RIGHTS[rest[1]]}
    if action == "role":
        if len(rest) != 2 or rest[1] not in ROLES:
            raise usage
        return {"action": action, "target": rest[0], "role": rest[1]}
    if action in TIMED:
        if len(rest) < 2:
            raise usage
        return {"action": action, "target": rest[0], "duration": rest[1], "reason": " ".join(rest[2:])}
    return {"action": action, "target": rest[0], "reason": " ".join(rest[1:])}


def show(answer: dict) -> str:
    if "error" in answer:
        return f"refused: {answer['error']}"
    if "message" in answer:
        return answer["message"]
    if "log" in answer:
        return "\n".join(f"{e['at']} w{e['world']} {e['actor']}: {e['action']} {e['target']} {e['reason']}".rstrip() for e in answer["log"]) or "nothing logged"
    if "reports" in answer:
        return "\n\n".join(f"{r['time']} {r['reporter']} reported {r['target']}: {r['rule']}" + "".join(f"\n    {line}" for line in r.get("chat", []))
                           for r in answer["reports"]) or "no reports"
    return json.dumps(answer, indent=2)


def main() -> int:
    if sys.argv[1:2] == ["--check"]:  # the call checked here, before any host is asked (the justfile's `mod`)
        body(sys.argv[2:])
        return 0
    secrets, url, args = Path(sys.argv[1]).expanduser(), sys.argv[2], sys.argv[3:]
    request = body(args)
    token = next((line.split("=", 1)[1].strip() for line in secrets.read_text().splitlines() if line.startswith("OPERATOR_TOKEN=")), "")
    req = urllib.request.Request(url, json.dumps(request).encode(), {"Content-Type": "application/json", "X-Academy-Token": token})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            answer = json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        answer = json.loads(e.read().decode() or "{}") or {"error": f"HTTP {e.code}"}
    except urllib.error.URLError as e:
        print(f"{url}: not running ({e.reason})")
        return 1
    print(show(answer))
    return 1 if "error" in answer else 0


if __name__ == "__main__":
    sys.exit(main())
