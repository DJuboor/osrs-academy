"""deploy/owner/mod.py: `just mod <args>` as the request the world's /api/moderation takes."""

import importlib.util
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("mod", ROOT / "deploy/owner/mod.py")
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)


def test_the_arguments_become_the_request() -> None:
    assert mod.body(["ban", "bad_guy", "7d", "luring", "at", "the", "ge"]) == {"action": "ban", "target": "bad_guy", "duration": "7d", "reason": "luring at the ge"}
    assert mod.body(["unmute", "loud"]) == {"action": "unmute", "target": "loud", "reason": ""}
    assert mod.body(["rights", "helper", "moderator"]) == {"action": "rights", "target": "helper", "rights": 1}
    assert mod.body(["role", "boss", "owner"]) == {"action": "role", "target": "boss", "role": "owner"}
    assert mod.body(["twofactor", "boss", "lost", "phone"]) == {"action": "twofactor", "target": "boss", "reason": "lost phone"}
    assert mod.body(["twofactor_staff"]) == {"action": "twofactor_staff", "target": "", "reason": ""}
    assert mod.body(["twofactor_staff", "on"]) == {"action": "twofactor_staff", "target": "on", "reason": ""}
    assert mod.body(["log"]) == {"action": "log", "target": ""}
    assert mod.body(["reports"]) == {"action": "reports"}


@pytest.mark.parametrize("args", [[], ["ban", "bad_guy"], ["rights", "helper", "owner"], ["role", "boss", "king"], ["kick"], ["twofactor_staff", "yes"]])
def test_a_wrong_call_prints_the_usage(args: list) -> None:
    with pytest.raises(SystemExit):
        mod.body(args)
