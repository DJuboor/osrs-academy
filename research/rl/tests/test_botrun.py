"""A handed-in bot in its own process: it plays, and one that reads the verifier's files, opens a socket, starts a
program or writes outside its folder is stopped and marked, never crashing the grader."""
import numpy as np
import pytest

from rs_rl.botview import Schema
from rs_rl.grade import Sandboxed

FINE = "class Bot:\n    def step(self, view):\n        return {'prayer': 3}\n"
TAMPER = {
    "read": "SECRET = open('/etc/passwd').read()\n",
    "socket": "import socket\nsocket.socket().connect(('127.0.0.1', 9))\n",
    "program": "import os\nos.system('true')\n",
    "write": "open('/tmp/outside-bot-folder', 'w').write('x')\n",
}


def frame(schema: Schema, rows: int = 2) -> tuple:
    return np.zeros((rows, schema.width + 36), np.float32), np.ones((rows, sum(n for _, n in schema.heads)), np.int8)


def test_a_bot_plays_in_its_own_process(tmp_path):
    # Given a bot that keeps Protect from Melee up
    (tmp_path / "bot.py").write_text(FINE)
    schema = Schema("duel-kits")
    p = Sandboxed("bot", tmp_path / "bot.py", "duel-kits", user=None)
    # When it is asked for two fights' actions
    acts = p.act([0, 1], [0, 1], *frame(schema), 0)
    p.close()
    # Then it answers them
    assert not p.failed
    assert acts[:, [h for h, _ in schema.heads].index("prayer")].tolist() == [3, 3]


@pytest.mark.parametrize("kind", sorted(TAMPER))
def test_a_tampering_bot_is_stopped_and_marked(tmp_path, kind):
    # Given a bot that tampers as it loads
    (tmp_path / "bot.py").write_text(TAMPER[kind] + FINE)
    schema = Schema("duel-kits")
    # When the grader starts it and asks for actions
    p = Sandboxed("bot", tmp_path / "bot.py", "duel-kits", user=None)
    acts = p.act([0], [0], *frame(schema, 1), 0)
    p.close()
    # Then it is marked for tampering and its actions are nothing
    assert p.failed.startswith("tamper"), p.failed
    assert not acts.any()
