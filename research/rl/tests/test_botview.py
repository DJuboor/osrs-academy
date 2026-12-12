"""The bot view: one schema for the kernel's rows and the live ladder_step's JSON (its golden file: env_seat's first
view, which ladder_step answers, written by the server's DuelSeatTest), and a starter bot that plays on both."""
import json
import pathlib
import shutil

import numpy as np
import pytest

from rs_rl.botview import Schema, load_bot, play_ladder
from rs_rl.kernel import CRATE

HERE = pathlib.Path(__file__).resolve().parent
GOLDEN = HERE.parent / "kernel" / "tests" / "golden" / "ladder_step.json"
STARTER = HERE.parent / "league" / "bench" / "duel-kits" / "environment" / "starter.py"
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")
golden = pytest.mark.skipif(not GOLDEN.exists(), reason="no ladder_step.json in this copy")


def flat(schema: Schema, obs: dict, mask: dict) -> tuple[np.ndarray, np.ndarray]:
    """A ladder_step answer as a kernel row: the entries side by side in the contract's order, then the masks."""
    row = np.concatenate([np.asarray(obs[n], np.float32) for n, _, _ in schema.entries] + [np.zeros(36, np.float32)])
    return row, np.concatenate([np.asarray(mask[h], np.int8) for h, _ in schema.heads])


@golden
def test_ladder_step_answers_the_contracts_entries_and_heads():
    # Given the live ladder_step's answer
    got = json.loads(GOLDEN.read_text())
    schema = Schema("duel-kits")
    # Then its entries and heads are the schema's, each as wide
    assert {n: len(v) for n, v in got["obs"].items()} == {n: w for n, _, w in schema.entries}
    assert {h: len(v) for h, v in got["mask"].items()} == dict(schema.heads)


@golden
def test_a_view_from_json_is_the_view_from_a_row():
    # Given ladder_step's answer and the same state as a kernel row
    got = json.loads(GOLDEN.read_text())
    schema = Schema("duel-kits")
    a = schema.view(got["obs"], got["mask"], tick=3)
    b = schema.view_of_row(*flat(schema, got["obs"], got["mask"]), tick=3)
    # Then a bot reads the same view from both, and the starter answers the same action
    assert json.dumps(a.to_dict()) == json.dumps(b.to_dict())
    bot = load_bot(STARTER)
    assert schema.encode(bot().step(a)).tolist() == schema.encode(bot().step(b)).tolist()


@kernel
def test_the_starter_plays_a_kernel_duel():
    from rs_rl.grade import DUEL_ARGS
    from rs_rl.kernel import KernelDuelEnv
    # Given a kernel duel in the Ladder's kit and options
    schema = Schema("duel-kits")
    env = KernelDuelEnv(2, "duel_macro_mixed", reset_args=dict(DUEL_ARGS))
    env.kits = ["pure", "pure"]
    env.reset(seed=3)
    bots = [load_bot(STARTER)() for _ in range(2)]
    start = env.rows[:, 0].copy()  # view.self.hitpoints
    # When the starter plays both sides
    for t in range(200):
        acts = np.stack([schema.encode(b.step(schema.view_of_row(env.rows[i], env.masks[i], t))) for i, b in enumerate(bots)])
        env.tick(acts)
        if env.term.any() or env.trunc.any():
            break
    hurt = (env.rows[:, 0] < start).any()
    env.close()
    # Then the rows are as wide as the schema says, and its attacks landed
    assert env.rows.shape[1] >= schema.width
    assert hurt


def test_play_ladder_steps_until_the_fight_ends():
    # Given a world whose ladder_step waits once, then answers three steps of a fight
    schema = Schema("duel-kits")
    obs = {n: [0.0] * w for n, _, w in schema.entries}
    mask = {h: [1] * n for h, n in schema.heads}
    answers = iter([{"waiting": "the duel's countdown"}, {"obs": obs, "mask": mask}, {"obs": obs, "mask": mask},
                    {"obs": obs, "mask": mask, "terminated": True, "info": {"success": True}}])
    sent = []

    class World:
        def call(self, name, **args):
            sent.append(args.get("act"))
            return next(answers)
    # When the starter plays it
    info = play_ladder(load_bot(STARTER)(), World(), "me")
    # Then it sent one action a step, an integer a head, and returned the last info
    assert sent[:2] == [None, None] and all(len(a) == len(schema.heads) for a in sent[2:])
    assert info == {"success": True}


def test_an_action_out_of_range_is_refused():
    schema = Schema("duel-kits")
    with pytest.raises(ValueError):
        schema.encode({"prayer": 9})
    with pytest.raises(ValueError):
        schema.encode({"no_such_head": 1})
