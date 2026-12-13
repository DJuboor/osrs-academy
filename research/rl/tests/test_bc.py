"""Behaviour cloning of a panel bot into the one model: its rows recorded as the Bench's player sees them, a checkpoint fitted to them."""
import shutil

import numpy as np
import pytest

from rs_rl.kernel import CRATE

torch = pytest.importorskip("torch")
built = (CRATE / "target" / "release").exists() or shutil.which("cargo") is not None
kernel = pytest.mark.skipif(not built, reason="rl/kernel is not built and cargo is not on the path")


def one_model(path):
    """A small one-model checkpoint at [path] (rs_rl.mix's union, random weights), as the mix saves one."""
    from rs_rl import unified
    from rs_rl.entity import Entity
    from rs_rl.env import load_contract
    from rs_rl.mix import UNION
    e = Entity(unified.spaces(load_contract(), unified.DUEL_TASK, unified.BOSS_TASK, *UNION))
    net = unified.build(dict(widths=e.widths, priv=e.priv, d=32, layers=1, hidden=32, experts=4))
    torch.save({"net": net.state_dict(), "config": net.config, "arch": "entity", "union": list(UNION)}, path)
    return e


def test_a_clone_fits_its_rows_and_leaves_out_a_row_its_masks_close(tmp_path):
    from rs_rl import bc, unified
    from tests.test_entity import obs_of
    # Given a small combat network and Castle Wars rows of another net's actions within their masks, and one
    # row whose action is closed
    e = one_model(tmp_path / "start.pt")
    net = unified.load_net(tmp_path / "start.pt", ent=e)
    src = next(s for s in e.sources.values() if s.kind == "pvp_xcastle")
    n = 256
    obs = obs_of(src.space, n, np.random.default_rng(0))
    x = unified.to_flat(src.tokens(obs, None)).astype(np.float16)
    m = src.masks({k["name"]: np.ones((n, *k["shape"]), np.int8) for k in src.space["masks"]}, obs).astype(bool)
    one_model(tmp_path / "other.pt")  # another net's most likely draws: actions within the masks the start does not favour
    u = unified.load_net(tmp_path / "other.pt", ent=e).act(torch.from_numpy(x.astype(np.float32)), torch.from_numpy(m), sample=False)[0].numpy().astype(np.int16)
    m[0, u[0, 0]] = False  # the first row's attack option closed
    rows = {"x": x, "mask": m, "u": u}
    # When it is fitted for a few epochs
    ck, nll = bc.fit(str(tmp_path / "start.pt"), [rows], epochs=4, lr=3e-3, batch=64)
    # Then the closed row is left out, its likelihood rises epoch on epoch and the clone loads as a checkpoint does
    assert ck["bc"]["rows"] == n - 1 and nll[-1] < nll[0]
    torch.save(ck, tmp_path / "clone.pt")
    back = unified.load_net(tmp_path / "clone.pt", ent=e)
    lp = back.evaluate(torch.from_numpy(x[1:].astype(np.float32)), torch.from_numpy(m[1:]), torch.from_numpy(u[1:].astype(np.int64)))[0]
    lp0 = net.evaluate(torch.from_numpy(x[1:].astype(np.float32)), torch.from_numpy(m[1:]), torch.from_numpy(u[1:].astype(np.int64)))[0]
    assert lp.mean() > lp0.mean()


def test_only_a_hand_written_panel_bot_records(tmp_path):
    from rs_rl import bc
    one_model(tmp_path / "start.pt")
    # Given a name that is not one of the task's hand-written panel bots: When it records: Then it is refused
    with pytest.raises(ValueError, match="not a hand-written panel bot"):
        bc.record(str(tmp_path / "start.pt"), "castle-wars", bot="claude-opus-5-5@max")


@kernel
def test_the_baseline_records_its_rows_as_the_benchs_player_sees_them(tmp_path):
    from rs_rl import bc
    one_model(tmp_path / "start.pt")
    # Given the Fist of Guthix baseline: When it records every 50th tick of its games
    got = bc.record(str(tmp_path / "start.pt"), "fist-of-guthix", every=50)
    # Then each kept row is the net's input, its mask and a union action, the action within its mask on most rows
    assert len(got["x"]) == len(got["mask"]) == len(got["u"]) > 0
    from rs_rl.entity import SIZES
    at = np.cumsum([0] + SIZES)[:-1]
    within = np.all(np.take_along_axis(got["mask"], at[None, :] + got["u"].astype(np.int64), 1), 1)
    assert within.mean() > 0.9
