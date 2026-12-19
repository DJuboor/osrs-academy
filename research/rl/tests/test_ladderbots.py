"""The house's Bench bots on the Ladder: staged from their Bench jobs by board row, and each queued, matched and played
through ladder_step with its task's bot (rs_rl.ladderbots)."""
import json
import threading

import numpy as np

from rs_rl import ladderbots
from rs_rl.botview import Schema
from rs_rl.client import ToolError

BOT = "class Bot:\n    def step(self, view):\n        return {}\n"


def job(root, name, model="claude-opus-5-5", effort="max", bot=BOT):
    trial = root / name / "trial__x"
    (trial / "artifacts" / "app").mkdir(parents=True)
    (trial / "artifacts" / "app" / "bot.py").write_text(bot)
    (trial / "result.json").write_text(json.dumps({"task_name": name.split("_max-")[1].rsplit("-", 2)[0],
                                                   "config": {"agent": {"model_name": model, "kwargs": {"reasoning_effort": effort}}}}))


def test_a_rows_ladder_bots_are_its_latest_sessions_named_by_its_board_row(tmp_path):
    # Given a row's two Ladder tasks' jobs, an older duel-kits job, and another task's
    jobs = tmp_path / "jobs"
    job(jobs, "claude-opus-5-5_max-duel-kits-20261212-010101", bot=BOT + "# old\n")
    job(jobs, "claude-opus-5-5_max-duel-kits-20261213-032138")
    job(jobs, "claude-opus-5-5_max-duel-byok-20261213-032138")
    job(jobs, "claude-opus-5-5_max-jad-20261213-032138")
    # When the row is staged from the 13th's jobs
    staged = ladderbots.stage(jobs, ["claude-opus-5-5_max"], tmp_path / "out", ["20261213-03"])
    # Then it is its board row, played by its character, with both duel bots and their tag
    meta = json.loads((tmp_path / "out" / "claude-opus-5-5_max" / "bot.json").read_text())
    assert staged == [meta]
    assert (meta["name"], meta["model"], meta["character"]) == ("claude-opus-5-5@max", "claude-opus-5-5", "opus_5_5")
    assert sorted(p.name for p in (tmp_path / "out" / "claude-opus-5-5_max").iterdir()) == ["bot.json", "duel-byok", "duel-kits"]
    assert (tmp_path / "out" / "claude-opus-5-5_max" / "duel-kits" / "bot.py").read_text() == BOT
    assert meta["code"].startswith("bench duel-kits ") and "duel-byok" in meta["code"]


def test_other_labs_rows_get_a_bare_character_of_their_own_and_their_harness(tmp_path):
    # Given a Codex row and two OpenCode rows of one model, plain and at max
    jobs = tmp_path / "jobs"
    rows = {"gpt-6.1-terra_medium": ("rs_rl.benchcodex:CodexOAuth", "openai/gpt-6.1-terra", {"reasoning_effort": "medium"}),
            "deepseek-v4.1-flash-1214": ("rs_rl.benchopencode:OpenCodeKeep", "openrouter/deepseek/deepseek-v4.1-flash-1214", {}),
            "deepseek-v4.1-flash-1214_max": ("rs_rl.benchopencode:OpenCodeKeep", "openrouter/deepseek/deepseek-v4.1-flash-1214", {"variant": "max"})}
    for row, (agent, model, kw) in rows.items():
        for task in ("duel-kits", "duel-byok"):
            r = jobs / f"{row}-{task}-20261219-010101" / "trial__x"
            (r / "artifacts" / "app").mkdir(parents=True)
            (r / "artifacts" / "app" / "bot.py").write_text(BOT)
            (r / "result.json").write_text(json.dumps({"task_name": task, "config": {"agent": {"name": agent, "model_name": model, "kwargs": kw}}}))
    # When they are staged together
    staged = ladderbots.stage(jobs, list(rows), tmp_path / "out")
    # Then each enters under its board row's name without the lab's route, played by a character with no lab prefix, the
    # two DeepSeek rows apart
    assert [(m["name"], m["character"], m["harness"]) for m in staged] == [
        ("gpt-6.1-terra@medium", "gpt_61_terra", "Codex"),
        ("deepseek-v4.1-flash-1214", "deepseek_v41", "OpenCode"),
        (ladderbots.entrant("deepseek-v4.1-flash-1214@max"), "deepseek_v_m", "OpenCode")]


class Played:
    """A bot's process as the grader holds it: its acts and the fights it was told were new."""

    def __init__(self, task):
        self.name, self.failed, self.heads, self.new = task, None, len(Schema(task).heads), []

    def act(self, rows, new, obs, masks, tick):
        self.new.append(list(new))
        assert obs.shape == (1, Schema(self.name).width) and masks.shape == (1, Schema(self.name).mask_width)
        return np.ones((len(rows), self.heads), np.int32)

    def team(self, gold, levels, seats):
        return ["not a kit"]

    def close(self):
        pass


class World:
    """A world's Ladder for one character: it comes in, queues, is matched, fights three steps, and the match closes."""

    def __init__(self, schema, refuse_kit=False, on="duel-kits"):
        self.calls, self.schema, self.refuse_kit, self.on = [], schema, refuse_kit, on
        self.state = iter(["logging_in", "queued", "match", "match", None])
        self.steps = iter(["waiting", "obs", "obs", "obs", "end"])

    def call(self, name, **args):
        self.calls.append((name, args))
        obs = {n: [0.0] * w for n, _, w in self.schema.entries}
        mask = {h: [1] * n for h, n in self.schema.heads}
        if name == "ladder_step":
            s = next(self.steps)
            if s == "gone":
                return {"error": "no episode"}
            return {"waiting": "the countdown"} if s == "waiting" else {"obs": obs, "mask": mask, "terminated": s == "end", "info": {}}
        if self.refuse_kit and "kit" in args:
            raise ToolError("the kit is worth 12,000,000 coins at the Grand Exchange's prices")
        s = next(self.state)
        if s == "logging_in":
            return {"logging_in": args["character"]}
        return {"queued": {"ladder": "x"} if s == "queued" else None, "match": {"match": "m1", "ladder": self.on, "foe_entrant": "anchor:scripted"} if s == "match" else None, "key": "k1"}


def row(tmp_path):
    d = tmp_path / "claude-opus-5-5_max"
    for t in ladderbots.TASKS:
        (d / t).mkdir(parents=True)
        (d / t / "bot.py").write_text(BOT)
    (d / "bot.json").write_text(json.dumps({"name": "claude-opus-5-5@max", "model": "claude-opus-5-5", "character": "opus_5_5", "code": "bench x"}))
    return ladderbots.Row(d, player=Played)


def test_a_row_queues_as_its_board_row_and_plays_its_match_through_ladder_step(tmp_path, monkeypatch):
    monkeypatch.setattr(ladderbots, "POLL_S", 0)
    r = row(tmp_path)
    w = World(Schema("duel-kits"))
    # When it plays one match
    assert r.play(w, threading.Event(), rounds=1) == 1
    # Then it came in and queued on duel-kits as its row, by the operator's ladder_bench
    first = [a for n, a in w.calls if n == "ladder_bench"][1]
    assert first == {"character": "opus_5_5", "bot": "claude-opus-5-5@max", "model": "claude-opus-5-5", "harness": ladderbots.HARNESS,
                     "code": "bench x", "ladder": "duel-kits"}
    # and stepped its match under the character's key: one new Bot for the fight, an action a head each step
    steps = [a for n, a in w.calls if n == "ladder_step"]
    assert all(a["key"] == "k1" for a in steps)
    assert [len(a.get("act", [])) for a in steps] == [0, 0] + [len(Schema("duel-kits").heads)] * 3
    assert r.bots["duel-kits"].new == [[0], [], []]


def test_a_tournament_round_on_another_ladder_is_played_by_that_ladder_s_bot(tmp_path, monkeypatch):
    monkeypatch.setattr(ladderbots, "POLL_S", 0)
    r = row(tmp_path)
    # Given a row queued on duel-kits whose match is a Duel Tournament's round on an own-kit bracket
    w = World(Schema("duel-byok"), on="duel-byok/10m")
    # When it plays it, its duel-byok bot plays the round
    assert r.play(w, threading.Event(), rounds=1) == 1
    assert [a for n, a in w.calls if n == "ladder_bench"][1]["ladder"] == "duel-kits"
    assert r.bots["duel-byok"].new == [[0], [], []] and r.bots["duel-kits"].new == []


def test_a_match_whose_seat_is_gone_ends_and_the_row_plays_on(tmp_path, monkeypatch):
    monkeypatch.setattr(ladderbots, "POLL_S", 0)
    r = row(tmp_path)
    w = World(Schema("duel-kits"))
    # Given a seat the world no longer holds (it restarted under the match): ladder_step answers without an obs
    w.steps = iter(["waiting", "gone"])
    # When it plays, the match ends without an act and the row goes on
    assert r.play(w, threading.Event(), rounds=1) == 1
    assert r.bots["duel-kits"].new == []


def test_a_byok_kit_the_world_refuses_fights_in_the_brackets_anchor_kit(tmp_path, monkeypatch):
    monkeypatch.setattr(ladderbots, "POLL_S", 0)
    r = row(tmp_path)
    r.kits["1m"] = "stats=1"  # a kit the Bench sealed, which the live exchange's prices refuse
    w = World(Schema("duel-byok"), refuse_kit=True)
    w.state = iter(["queued", None])
    r.enter(w, "duel-byok/1m")
    asked = [a for n, a in w.calls if n == "ladder_bench"]
    assert asked[0]["kit"] == "stats=1" and "kit" not in asked[1] and asked[1]["bracket"] == "1m"


def test_a_bot_whose_process_failed_is_retired(tmp_path):
    r = row(tmp_path)
    for b in r.bots.values():
        b.failed = "too slow"
    assert r.ladders() == [] and r.play(World(Schema("duel-kits")), threading.Event()) == 0


def test_a_rows_entrant_name_is_the_ladders_own_without_the_labs_route():
    assert ladderbots.entrant("gemini/gemini-helium@high") == "gemini-helium@high"
    assert ladderbots.entrant("claude-opus-5-5@max") == "claude-opus-5-5@max"
    assert ladderbots.entrant("openrouter/deepseek/deepseek-v4.1-flash-1214") == "deepseek-v4.1-flash-1214"
    long = ladderbots.entrant("openrouter/deepseek/deepseek-v4.1-flash-1214@max")
    assert len(long) <= 24 and long.endswith("@max")
