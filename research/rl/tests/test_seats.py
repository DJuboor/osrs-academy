"""The seat server: one call a checkpoint a batch, each seat's click on its way, a refused space, a real net's answer,
the wall's tiers by kit."""

import json
import pathlib
import struct

import numpy as np
import pytest
from rs_rl.env import Layout, for_task, load_contract
from rs_rl.seats import TASK, Policy, Seats, wall


def contract() -> dict:
    return for_task(load_contract(), TASK)


def body(c: dict, meta: list[dict], seed: int = 0) -> bytes:
    """A world's batch as Env.packAll writes it: count, JSON, float rows, int8 mask rows (every option open)."""
    lay = Layout(c)
    rng = np.random.default_rng(seed)
    head = json.dumps(meta).encode()
    floats = rng.random((len(meta), lay.floats), np.float32).astype("<f4").tobytes()
    masks = np.ones((len(meta), sum(k for _, _, k in lay.masks)), np.int8).tobytes()
    return struct.pack("<II", len(meta), len(head)) + head + floats + masks


class Fake:
    """A policy that answers its key's number on every head and records what it was asked."""

    def __init__(self, v: int):
        self.v, self.calls, self.path = v, [], f"fake-{v}"

    def __call__(self, obs, mask, react):
        n = len(next(iter(obs.values())))
        self.calls.append((n, [list(q) for q in react.queue], react.d.tolist()))
        return np.full((n, len(mask)), self.v)


def test_rows_go_through_their_checkpoint_once_a_batch_and_an_unknown_key_answers_null():
    # Given two checkpoints and a batch of five rows: three novice, one elite, one a key nobody loaded
    c = contract()
    novice, elite = Fake(1), Fake(0)
    seats = Seats({"novice": novice, "elite": elite}, c)
    meta = [{"seat": 1, "policy": "novice"}, {"seat": 2, "policy": "elite"}, {"seat": 3, "policy": "novice"},
            {"seat": 4, "policy": "adept"}, {"seat": 5, "policy": "novice"}]
    # When it is answered
    acts = seats.step(*seats.unpack(body(c, meta)))
    # Then each checkpoint ran once on its own rows, every head answered, and the unknown key's row is null
    assert [n for n, _, _ in novice.calls] == [3] and [n for n, _, _ in elite.calls] == [1]
    heads = len(c["actions"]["heads"])
    assert acts[0] == [1] * heads and acts[1] == [0] * heads and acts[3] is None
    assert seats.status()["rows"] == 5 and seats.status()["batches"] == 1


def test_a_seats_last_choice_is_on_its_way_at_the_next_step_and_a_new_fight_clears_it():
    c = contract()
    pol = Fake(1)
    seats = Seats({"elite": pol}, c)
    # Given a seat's first step: nothing on its way, the delay one tick
    seats.step(*seats.unpack(body(c, [{"seat": 7, "policy": "elite", "new": True}])))
    assert pol.calls[0][1] == [[]] and pol.calls[0][2] == [1]
    # When it steps again, its last choice is on its way
    seats.step(*seats.unpack(body(c, [{"seat": 7, "policy": "elite"}])))
    assert len(pol.calls[1][1][0]) == 1 and list(pol.calls[1][1][0][0]) == [1] * len(c["actions"]["heads"])
    # And a new fight starts with nothing on its way
    seats.step(*seats.unpack(body(c, [{"seat": 7, "policy": "elite", "new": True}])))
    assert pol.calls[2][1] == [[]]


def test_two_worlds_seat_of_one_id_keep_their_own_queues_and_episodes(tmp_path):
    from rs_rl.livelog import LiveLog
    c = contract()
    pol = Fake(1)
    seats = Seats({"elite": pol}, c, LiveLog(tmp_path, 1 << 30))
    # Given seat 1 of world 6 a step into its logged fight
    seats.step(*seats.unpack(body(c, [{"seat": 1, "world": 6, "policy": "elite", "new": True, "log": True, "game": "duel"}])))
    # When world 7's seat 1 starts a fight beside it
    seats.step(*seats.unpack(body(c, [{"seat": 1, "world": 6, "policy": "elite", "log": True},
                                      {"seat": 1, "world": 7, "policy": "elite", "new": True, "log": True, "game": "duel"}])))
    # Then world 6's seat still has its last choice on its way and world 7's starts with none
    assert [len(q) for q in pol.calls[1][1]] == [1, 0]
    # And each world's end writes its own seat's episode
    seats.end({"seat": 1, "world": 7, "won": False})
    seats.end({"seat": 1, "world": 6, "won": True})
    seats.writer.shutdown(wait=True)
    steps = sorted((json.loads(str(np.load(f)["meta"]))["world"], json.loads(str(np.load(f)["meta"]))["steps"]) for f in tmp_path.glob("duel/*/*.npz"))
    assert steps == [(6, 2), (7, 1)]


def test_a_batch_of_another_spaces_widths_is_refused():
    c = contract()
    seats = Seats({}, c)
    good = body(c, [{"seat": 1, "policy": "x"}])
    with pytest.raises(ValueError):
        seats.unpack(good[:-3])
    assert seats.unpack(struct.pack("<II", 0, 2) + b"[]") == ([], {}, {}, None)


def test_a_macro_checkpoint_answers_legal_acts_on_its_masks(tmp_path):
    torch = pytest.importorskip("torch")
    from rs_rl.duel import build, layout
    c = contract()
    lay = layout(c) | {"reaction": 3}
    net = build("macro", lay, 1)
    path = tmp_path / "u00001.pt"
    torch.save({"actor": net.actor.state_dict(), "layout": lay, "history": 1, "arch": "macro", "width": 128}, path)
    seats = Seats({"elite": Policy(path, c, "cpu")}, c)
    # Given a batch whose masks leave only option 0 of every head but the attack's option 3 (melee) and the melee set
    raw = bytearray(body(c, [{"seat": 1, "policy": "elite"}, {"seat": 2, "policy": "elite"}]))
    lay_ = Layout(c)
    width = sum(k for _, _, k in lay_.masks)
    m = np.zeros((2, width), np.int8)
    at = 0
    for name, _, k in lay_.masks:
        m[:, at + {"attack": 3, "melee": 1}.get(name, 0)] = 1
        at += k
    raw[len(raw) - 2 * width:] = m.tobytes()
    acts = seats.step(*seats.unpack(bytes(raw)))
    # Then both rows attack in melee with the set and choose nothing else
    names = [h["name"] for h in c["actions"]["heads"]]
    for a in acts:
        assert a[names.index("attack")] == 3 and a[names.index("melee")] == 1
        assert all(v == 0 for h, v in zip(names, a) if h not in ("attack", "melee"))


def test_the_walls_tiers_are_keyed_by_kit_and_an_empty_tier_takes_the_nearest_under_it(monkeypatch, tmp_path):
    from rs_rl import arena
    # Given a wall whose pure stretch stands nobody at Expert and whose main stretch stands only a Champion
    f = {n: tmp_path / f"{n}.pt" for n in ("a", "b", "d", "m")}
    stands = {"pure": [f["a"], f["b"], None, f["d"]], "main": [None, None, None, f["m"]]}
    monkeypatch.setattr(arena, "wall_tiers", lambda args: stands if args.gallery == 4 else {})
    # When the seat server reads it from the wall's own arguments
    keys = wall("--run-dir /run --task duel_macro_mixed --ladder-url http://w:1 --gallery 4 --gallery-kits pure,main --tiers")
    # Then each kit's tier is a key, pure's Expert played by its Adept and main's lower tiers by its Champion
    assert keys == {"pure:novice": f["a"], "pure:adept": f["b"], "pure:expert": f["b"], "pure:champion": f["d"],
                    "main:novice": f["m"], "main:adept": f["m"], "main:expert": f["m"], "main:champion": f["m"]}


def test_two_keys_on_one_checkpoint_are_one_call():
    c = contract()
    pol = Fake(1)
    seats = Seats({"main:champion": pol, "nh:champion": pol}, c)
    seats.step(*seats.unpack(body(c, [{"seat": 1, "policy": "main:champion"}, {"seat": 2, "policy": "nh:champion"}])))
    assert [n for n, _, _ in pol.calls] == [2]


def test_a_logged_seats_fight_is_written_whole_at_its_end_and_an_unlogged_one_never(tmp_path):
    from rs_rl.livelog import LiveLog
    c = contract()
    seats = Seats({"main:champion": Fake(1)}, c, LiveLog(tmp_path, 1 << 30))
    first = {"seat": 4, "policy": "main:champion", "new": True, "log": True, "game": "duel", "opp": "scripted", "gear": {"sets": [[4151]]}}
    # Given a logged seat's three steps beside a seat its world does not log
    seats.step(*seats.unpack(body(c, [first, {"seat": 5, "policy": "main:champion", "new": True}])))
    for _ in range(2):
        seats.step(*seats.unpack(body(c, [{"seat": 4, "policy": "main:champion", "log": True, "did": "policy"}, {"seat": 5, "policy": "main:champion"}])))
    # When its world says the fight is over
    seats.end({"seat": 4, "won": True})
    seats.writer.shutdown(wait=True)
    # Then one episode holds its three steps (the observation and privileged block flat), its acts, the fates and the first
    # row's meta with the outcome and the checkpoint; the other seat left nothing
    files = list(tmp_path.glob("duel/*/*.npz"))
    assert len(files) == 1
    with np.load(files[0]) as z:
        meta = json.loads(str(z["meta"]))
        assert z["x"].shape == (3, Layout(c).floats) and z["act"].tolist() == [[1] * len(c["actions"]["heads"])] * 3
        assert z["did"].tolist() == ["", "policy", "policy"]
    assert meta["outcome"] == {"won": True} and meta["opp"] == "scripted" and meta["gear"] == {"sets": [[4151]]}
    assert meta["checkpoint"] == "fake-1" and meta["steps"] == 3


def test_a_batch_over_two_spaces_answers_each_row_by_its_spaces_policy_in_order():
    from rs_rl.seats import Router, Still, game_contract
    duel, sc = contract(), game_contract(load_contract(), "stealingcreation")
    wall, game = Fake(1), Fake(2)
    router = Router({"duel_macro": Seats({"main:novice": wall}, duel), "stealingcreation": Seats({"stealingcreation": game}, sc),
                     "castlewars": Seats({"castlewars": Still()}, game_contract(load_contract(), "castlewars"))})
    # Given a world's batch whose rows interleave a duel seat, two Stealing Creation seats and a Castle Wars seat, each
    # row its own space's width
    rows = [(duel, {"seat": 1, "policy": "main:novice"}), (sc, {"seat": 2, "policy": "stealingcreation", "space": "stealingcreation"}),
            (game_contract(load_contract(), "castlewars"), {"seat": 3, "policy": "castlewars", "space": "castlewars"}),
            (sc, {"seat": 4, "policy": "stealingcreation", "space": "stealingcreation"})]
    head = json.dumps([m for _, m in rows]).encode()
    raw = struct.pack("<II", len(rows), len(head)) + head
    raw += b"".join(np.random.default_rng(0).random(Layout(c).floats, np.float32).astype("<f4").tobytes() for c, _ in rows)
    raw += b"".join(np.ones(sum(k for _, _, k in Layout(c).masks), np.int8).tobytes() for c, _ in rows)
    # When it is answered
    acts = router.act(raw)
    # Then each space's policy ran once on its own rows, and every act is its space's, in the batch's order (the place
    # empty answering nothing on every head)
    assert [n for n, _, _ in wall.calls] == [1] and [n for n, _, _ in game.calls] == [2]
    assert acts[0] == [1] * len(duel["actions"]["heads"]) and acts[1] == acts[3] == [2] * len(sc["actions"]["heads"])
    assert acts[2] == [0] * len(game_contract(load_contract(), "castlewars")["actions"]["heads"])
    # and a row of a space nobody serves refuses the batch
    bad = json.dumps([{"seat": 5, "space": "fog"}]).encode()
    with pytest.raises(ValueError):
        router.act(struct.pack("<II", 1, len(bad)) + bad)


def test_a_game_served_with_no_checkpoint_answers_its_rows_null_and_the_batch_goes_on():
    from rs_rl.seats import Router, game_contract, game_seats
    full, duel, wall = load_contract(), contract(), Fake(1)
    # Given a server started with each live game's --game <space>=model while fight.json holds no model and none of
    # them has a specialist of its own
    games = ("fog", "castlewars", "pit", "bounty", "wild")
    router = Router({"duel_macro": Seats({"main:novice": wall}, duel)} | {g: game_seats(full, g, None, "cpu") for g in games})
    # When a world's batch holds a duel seat and a person's seat in each game
    rows = [(duel, {"seat": 1, "policy": "main:novice"})] + [(game_contract(full, g), {"seat": 2 + i, "policy": g, "space": g}) for i, g in enumerate(games)]
    head = json.dumps([m for _, m in rows]).encode()
    raw = struct.pack("<II", len(rows), len(head)) + head
    raw += b"".join(np.zeros(Layout(c).floats, "<f4").tobytes() for c, _ in rows)
    raw += b"".join(np.ones(sum(k for _, _, k in Layout(c).masks), np.int8).tobytes() for c, _ in rows)
    # Then the duel's row is played and each game's row, read by its own space's widths, is answered null
    assert router.act(raw) == [[1] * len(duel["actions"]["heads"])] + [None] * len(games)


def test_a_widened_checkpoint_draws_only_among_the_options_it_was_trained_with():
    from rs_rl.entity import NAMES, OPTIONS
    from rs_rl.unified import trained_options
    # Given a checkpoint trained before the errand head's last option and without the make head
    heads = [[h, list(OPTIONS[h])[:-1] if h == "errand" else list(OPTIONS[h])] for h in NAMES if h != "make"]
    known = trained_options({"heads": heads})
    at = dict(zip(NAMES, np.cumsum([0] + [len(OPTIONS[h]) for h in NAMES])))
    # Then every option it had is open, the errand's new one shut, and of the make head only its first (nothing)
    assert known[at["errand"]:at["errand"] + len(OPTIONS["errand"])].tolist() == [1] * (len(OPTIONS["errand"]) - 1) + [0]
    assert known[at["make"]:at["make"] + len(OPTIONS["make"])].tolist() == [1] + [0] * (len(OPTIONS["make"]) - 1)
    assert known[:at["errand"]].all() and trained_options(None) is None


def test_the_one_model_serves_every_duel_key_and_each_game_and_clearing_it_puts_back_the_specialists(tmp_path):
    from rs_rl.seats import DEFAULT, named
    # Given fight.json with the one model set over Stealing Creation's specialist
    live = tmp_path / "fight.json"
    table = {"targets": {"sc": {"name": "Stealing Creation", "policy": "sc-1/u00650"}}}
    live.write_text(json.dumps(table | {"model": "mix-2/u01138"}))
    # Then `model` is its checkpoint for the duels and the game alike, and a file named outright stays itself
    assert named(pathlib.Path("model"), tmp_path, live=live) == tmp_path / "mix-2" / "checkpoints" / "u01138.pt"
    assert named(pathlib.Path("model"), tmp_path, "stealingcreation", live) == tmp_path / "mix-2" / "checkpoints" / "u01138.pt"
    assert named(pathlib.Path("/runs/a/u1.pt"), tmp_path, live=live) == pathlib.Path("/runs/a/u1.pt")
    # And with it cleared, the game's `model` is its specialist and the duels' is none
    live.write_text(json.dumps(table | {"model": ""}))
    assert named(pathlib.Path("model"), tmp_path, "stealingcreation", live) == tmp_path / "sc-1" / "checkpoints" / "u00650.pt"
    assert named(pathlib.Path("model"), tmp_path, live=live) is None
    # When the default key is served, every duel row whose own key nothing serves plays it, in one call
    c = contract()
    model, elite = Fake(3), Fake(0)
    seats = Seats({DEFAULT: model, "main:champion": elite}, c)
    acts = seats.step(*seats.unpack(body(c, [{"seat": 1, "policy": "main:novice"}, {"seat": 2, "policy": "main:champion"},
                                             {"seat": 3, "policy": "pure:adept"}])))
    assert [n for n, _, _ in model.calls] == [2] and acts[0] == acts[2] == [3] * len(c["actions"]["heads"]) and acts[1][0] == 0


class Planted:
    """What a hostile checkpoint holds: unpickling it calls Path.touch on its marker, as it could call anything."""

    def __init__(self, marker: pathlib.Path):
        self.marker = marker

    def __reduce__(self):
        return pathlib.Path.touch, (self.marker,)


def test_a_checkpoint_that_runs_code_when_loaded_is_refused_unrun(tmp_path):
    # Given a checkpoint a release, a world or rl-runs could supply, holding an object that runs code when unpickled
    torch = pytest.importorskip("torch")
    from rs_rl.arena import Entrants
    from rs_rl.unified import load_net
    marker, path = tmp_path / "ran", tmp_path / "run" / "checkpoints" / "u00001.pt"
    path.parent.mkdir(parents=True)
    torch.save({"arch": "entity", "net": {}, "config": Planted(marker)}, path)
    # When the seat server, the combat network's loader and an arena's tier pool load it, Then each refuses it and
    # nothing in it ran
    arena = Entrants.__new__(Entrants)
    arena.nets = {}
    for load in (lambda: Policy(path, contract(), "cpu"), lambda: load_net(path), lambda: arena.load(path)):
        with pytest.raises(Exception, match="(?i)weights_only|unpickl"):
            load()
    assert not marker.exists()
