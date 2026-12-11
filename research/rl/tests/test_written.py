import numpy as np

from rs_rl.written import Written


def _bot(tmp_path, name, body):
    f = tmp_path / f"{name}.py"
    f.write_text(body)
    return Written(f, heads=3)


def test_a_written_bot_answers_each_row_and_a_failing_one_plays_no_ops(tmp_path):
    rows = [{"self": [0.5, 1.0]}, {"self": [0.2, 0.0]}]
    masks = [{"attack": [1, 1]}, {"attack": [1, 1]}]
    # Given a bot that attacks when its first observation is over a third, one that raises, one too slow
    good = _bot(tmp_path, "good", "def act(obs, mask):\n    return [1 if obs['self'][0] > 0.33 else 0, 0, 0]\n")
    bad = _bot(tmp_path, "bad", "def act(obs, mask):\n    raise RuntimeError('nope')\n")
    slow = _bot(tmp_path, "slow", "import time\ndef act(obs, mask):\n    time.sleep(2)\n    return [1, 1, 1]\n")
    try:
        # Then the good one answers row by row, the others play every head's no-op and count a failure
        assert good.act(rows, masks).tolist() == [[1, 0, 0], [0, 0, 0]]
        assert bad.act(rows, masks).tolist() == [[0, 0, 0], [0, 0, 0]] and bad.failures == 1
        assert np.all(slow.act(rows, masks) == 0) and slow.failures == 1
        # And a bot whose child was killed for being late starts again and keeps answering
        assert good.act(rows[:1], masks[:1]).tolist() == [[1, 0, 0]]
    finally:
        for b in (good, bad, slow):
            b.close()


def test_a_written_bot_may_answer_by_head_name(tmp_path):
    # Given a bot that names the one head it plays, whatever order the heads come in
    bot = _bot(tmp_path, "named", "def act(obs, mask):\n    return {'spec': 1}\n")
    try:
        # Then its answer lands on that head and the heads it left out play nothing
        assert bot.act([{"self": [1.0]}], [{"attack": [1, 1], "spec": [1, 1], "gear": [1, 0]}]).tolist() == [[0, 1, 0]]
    finally:
        bot.close()


def test_a_bot_written_for_fewer_heads_plays_nothing_on_the_new_ones(tmp_path):
    # Given a bot that answers two heads as a list, on a space that has grown to three
    bot = _bot(tmp_path, "old", "def act(obs, mask):\n    return [1, 1]\n")
    try:
        assert bot.act([{"self": [1.0]}], [{"attack": [1, 1], "spec": [1, 1], "item1": [1, 1]}]).tolist() == [[1, 1, 0]]
    finally:
        bot.close()
