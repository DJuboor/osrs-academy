import json

import numpy as np

from rs_rl.env import Layout, for_task, load_contract
from rs_rl.handover import best, checkpoint, unpack_rows, verdict


def test_a_timeout_is_a_loss_for_the_macro_side_and_a_double_death_neither():
    # Given 50 wins, 40 losses and 8 timeouts of 100 fights, and 2 double deaths
    r = verdict(["a"] * 50 + ["b"] * 40 + ["both"] * 8 + [None] * 2)
    # Then it wins more than it loses (50 > 48), its share's interval around a half
    assert (r["wins"], r["losses"], r["timeouts"], r["double_deaths"], r["wins_more"]) == (50, 40, 8, 2, True)
    assert r["ci95"][0] < 0.5 < r["ci95"][1]
    # And two more timeouts in place of wins make it lose more than it wins
    assert not verdict(["a"] * 48 + ["b"] * 40 + ["both"] * 10 + [None] * 2)["wins_more"]


def test_each_side_is_its_runs_best_by_its_own_ladder_the_macro_side_by_its_kit(tmp_path):
    # Given a macro run whose best pure is u300 though u400 is its best overall, and a league whose best checkpoint is a rival's
    macro, league = tmp_path / "m", tmp_path / "l"
    macro.mkdir(); league.mkdir()
    (macro / "ladder.json").write_text(json.dumps({"entrants": [
        {"name": "baseline", "elo": 1000, "games": 500}, {"name": "u400", "elo": 1400, "games": 90, "kits": {"pure": {"elo": 1100, "games": 20}}},
        {"name": "u300", "elo": 1300, "games": 90, "kits": {"pure": {"elo": 1250, "games": 20}}}]}))
    (league / "ladder.json").write_text(json.dumps({"entrants": [
        {"name": "w:pk", "elo": 1600, "games": 90}, {"name": "u800", "elo": 1200, "games": 90}, {"name": "v5/u1200", "elo": 1300, "games": 40}]}))
    (tmp_path / "v5" / "checkpoints").mkdir(parents=True)
    (tmp_path / "v5" / "checkpoints" / "u01200.pt").touch()
    # Then each side is that best, never the baseline or a written bot, and a rival's is found by its prefix
    assert best(macro, "pure") == "u300" and best(league) == "v5/u1200"
    assert checkpoint(league, "v5/u1200", [f"{tmp_path / 'v5'}:v5"]).name == "u01200.pt"


def test_each_pair_plays_its_share_of_the_fights_and_starts_over_together(tmp_path):
    import torch
    from rs_rl.duel import build, layout
    from rs_rl.handover import handover
    # Given a macro checkpoint trained under reaction delays and a click-space pure, and a world where every fight lasts three steps, the macro side
    # winning in pair 0 and losing in pair 1
    c = load_contract()
    for name, task, arch in (("m.pt", "duel_macro_mixed", "macro"), ("c.pt", "duel_pure", "mlp")):
        lay = layout(for_task(c, task)) | ({"reaction": 3} if arch == "macro" else {})  # the generalist reads its pending clicks
        torch.save({"actor": build(arch, lay, 1).actor.state_dict(), "layout": lay, "history": 1, "arch": arch, "task": task}, tmp_path / name)
    lays = {t: Layout(for_task(c, t)) for t in ("duel_macro_mixed", "duel_pure")}

    class World:
        def __init__(self):
            self.tasks, self.sent, self.age = [], [], [0, 0]

        def call(self, name, **kw):
            if name != "env_reset":
                return {}
            self.tasks = kw["tasks"]
            return {"agents": [{"obs": {n: np.zeros(s).tolist() for n, s, _ in lays[t].obs}, "mask": {n: np.ones(s, int).tolist() for n, s, _ in lays[t].masks},
                                "info": {"build": {"build": kw["kit"]}} if t == "duel_macro_mixed" else {}} for t in self.tasks]}

        def step(self, players, acts, ticks):
            self.sent.append(acts)
            meta = []
            for p in range(2):
                self.age[p] = 0 if acts[2 * p] is None else self.age[p] + 1
                end = self.age[p] == 3
                for i in (2 * p, 2 * p + 1):
                    macro_won = (self.tasks[i] == "duel_macro_mixed") == (p == 0)
                    meta.append({"terminated": end, "truncated": False, "info": {"success": end and macro_won, "died": end and not macro_won}})
            js = json.dumps(meta).encode()
            rows = [lays[t] for t in self.tasks]
            return (4).to_bytes(4, "little") + len(js).to_bytes(4, "little") + js + b"".join(np.zeros(lay.floats, "<f4").tobytes() for lay in rows) + \
                b"".join(np.ones(sum(k for _, _, k in lay.masks), np.int8).tobytes() for lay in rows)
    w = World()
    # When five fights are asked for, two at a time
    results = handover(w, tmp_path / "m.pt", tmp_path / "c.pt", "pure", 5, 2, 1, 7)
    # Then the seats alternate, pair 0 plays three and pair 1 two, each pair's sides restart together after each fight
    assert w.tasks == ["duel_macro_mixed", "duel_pure", "duel_pure", "duel_macro_mixed"]
    assert sorted(results, key=str) == ["a", "a", "a", "b", "b"]
    assert all((a[0] is None) == (a[1] is None) and (a[2] is None) == (a[3] is None) for a in w.sent)
    assert [a[0] is None for a in w.sent[:5]] == [False, False, False, True, False]


def test_a_cross_space_reply_unpacks_each_row_in_its_own_spaces_width():
    # Given a batched reply of a duel-space row then a macro-space row, each as wide as its own space
    c = load_contract()
    lays = [Layout(for_task(c, "duel_pure")), Layout(for_task(c, "duel_macro_mixed"))]
    assert lays[0].floats != lays[1].floats
    meta = json.dumps([{"tick": 1}, {"tick": 2}]).encode()
    nm = [sum(k for _, _, k in lay.masks) for lay in lays]
    body = (2).to_bytes(4, "little") + len(meta).to_bytes(4, "little") + meta + np.full(lays[0].floats, 1, "<f4").tobytes() + \
        np.full(lays[1].floats, 2, "<f4").tobytes() + np.full(nm[0], 3, np.int8).tobytes() + np.full(nm[1], 4, np.int8).tobytes()
    # When it is unpacked
    rs, obs, masks = unpack_rows(body, lays)
    # Then each row has its own space's entries and masks, with its own values
    assert [r["tick"] for r in rs] == [1, 2]
    assert set(obs[0]) == {n for n, _, _ in lays[0].obs} and set(obs[1]) == {n for n, _, _ in lays[1].obs}
    assert all((v == 1).all() for v in obs[0].values()) and all((v == 2).all() for v in obs[1].values())
    assert all((v == 3).all() for v in masks[0].values()) and all((v == 4).all() for v in masks[1].values())
