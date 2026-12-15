"""osrs-agent: worlds, the character an agent plays, the crew, the supervisor, the hub's list, the bare screen."""

from __future__ import annotations

import json
import sys
import time

import pytest
import yaml

from agent import cli, supervisor


def test_a_world_is_a_name_of_the_public_group_or_a_url_of_your_own():
    assert cli.world_url("express") == (cli.PUBLIC, "express")
    assert cli.world_url("http://192.168.1.20:7797") == ("http://192.168.1.20:7797/mcp", None)
    with pytest.raises(SystemExit):
        cli.world_url("dev")


class Fleet:
    """The player MCP's account tools, as an agent's token sees them: its own characters only."""

    def __init__(self, chars, refuse=""):
        self.chars, self.made, self.refuse = chars, [], refuse

    def call_json(self, name, args):
        return {"characters": self.chars, "worlds": ["express", "normal"]}

    def call(self, name, args):
        self.made.append(args)
        if self.refuse:
            return f"error: {self.refuse}"
        return json.dumps({"character": f"{args['name']}@{args['world']}"})


def test_an_agent_plays_its_own_character_or_makes_one():
    # Given an agent that has wren on express
    fleet = Fleet([{"name": "wren", "world": "express"}])
    # Then it plays it, by default and by name, and makes a new one asked for (its own from then on)
    assert cli.choose_character(fleet, "express", "zed", "wren", None, False) == "wren"
    assert cli.choose_character(fleet, "express", "zed", "wren", "Wren@express", False) == "wren"
    assert cli.choose_character(fleet, "express", "zed", "wren", None, True) == "zed 1"
    assert cli.choose_character(fleet, "normal", "zed", "wren", "flint", False) == "flint"
    assert fleet.made == [{"world": "express", "name": "zed 1"}, {"world": "normal", "name": "flint"}]
    # and the player's own is not made again: it is handed over in the game first
    with pytest.raises(SystemExit, match="Hand over"):
        cli.choose_character(
            Fleet([], refuse="you have zed@express already"), "express", "zed", "woody", "zed", False
        )


def test_the_crew_is_agents_with_their_characters():
    roster = yaml.safe_load((cli.EXAMPLES / "crew.example.yaml").read_text())
    runs = [cli.parser().parse_args(argv) for argv in cli.crew_members(roster)]
    assert [(r.agent, r.as_, r.new_alt, r.model) for r in runs] == [
        ("wren", "wren", False, None),
        ("wren", None, True, None),
        ("flint", "flint", False, None),
        ("pip", "pip", False, "claude"),
    ]
    assert runs[1].persona.startswith("A cheerful woodcutter") and json.loads(runs[0].traits)["risk_appetite"]
    assert [r.compact for r in runs] == [None] * 4  # unset: off
    # a roster, an agent or a character may set the compact prompt; the nearest one holds
    roster["compact"] = True
    roster["agents"][0]["characters"][0]["compact"] = False
    runs = [cli.parser().parse_args(argv) for argv in cli.crew_members(roster)]
    assert [r.compact for r in runs] == [False, True, True, True]
    # an older roster's members are an agent each
    old = cli.crew_members({"members": [{"character": "Rook", "goal": "fish"}]})
    assert cli.parser().parse_args(old[0]).agent == "rook"


def test_crew_alts_hold_nearest_wins_and_reach_the_character_with_their_roles():
    from agent.resident.config import CharacterConfig
    from agent.resident.prompt import alts_block

    roster = yaml.safe_load((cli.EXAMPLES / "crew.example.yaml").read_text())
    roster["alts"] = {"max": 1, "roles": ["fetch"]}
    roster["agents"][1]["alts"] = {"max": 2, "roles": ["fetch", "make"], "budget_s": 900}
    roster["agents"][0]["characters"][0]["alts"] = {}  # a character may turn them off
    runs = [cli.parser().parse_args(argv) for argv in cli.crew_members(roster)]
    got = [cli.alts_of(r.alts, r.as_ or "zed") if r.alts else None for r in runs]
    assert [g and g["max_alts"] for g in got] == [None, 1, 2, 1]
    assert got[2] == {"max_alts": 2, "alt_roles": ["fetch", "make"], "alt_budget_s": 900}
    # each role reaches the prompt as the work it does for the owner's goal
    flint = CharacterConfig(name="flint", password="", world="dev", persona="", standing_goals="", **got[2])
    block = alts_block(flint)
    assert "up to 2 running at once" in block
    assert "fetch: gathers a resource your goal needs and banks it" in block
    pip = CharacterConfig(name="pip", password="", world="dev", persona="", standing_goals="")
    assert alts_block(pip) == "- Alts: you have none.\n"
    # '<owner> <role><n>' must fit 12 characters: a long owner or role stops the start
    with pytest.raises(SystemExit, match="at most 5"):
        cli.alts_of('{"max": 1}', "bramble")
    with pytest.raises(SystemExit, match="role 'gather'"):
        cli.alts_of('{"max": 1, "roles": ["gather"]}', "flint")  # 'flint gather1' is 13


def test_the_supervisor_runs_one_agent_a_character_and_stops_them(tmp_path):
    sup = supervisor.Supervisor()
    agent = {
        "argv": [sys.executable, "-c", "import time; time.sleep(30)"],
        "env": {},
        "log": str(tmp_path / "a.log"),
    }
    assert "started" in sup.handle({"cmd": "start", "name": "wren@express", **agent})
    assert "already has an agent" in sup.handle({"cmd": "start", "name": "wren@express", **agent})["error"]
    sup.handle({"cmd": "start", "name": "flint@express", **agent})
    assert sup.handle({"cmd": "stop", "name": "wren"})["stopped"] == ["wren@express"]
    assert sup.handle({"cmd": "stop"})["stopped"] == ["flint@express"]
    deadline = time.time() + 10
    while any(a.alive() for a in sup.agents.values()) and time.time() < deadline:
        time.sleep(0.05)
    assert {a["state"] for a in sup.handle({"cmd": "list"})["agents"]} == {"stopped"}


def test_what_its_player_says_reaches_the_run(tmp_path, monkeypatch):
    monkeypatch.setenv("OSRS_AGENT_HOME", str(tmp_path))
    folder = cli.agent_dir("wren@express")
    folder.mkdir(parents=True)
    cli.to_inbox(folder, "bank the logs first")  # what the run's beat writes
    lines, seen = cli.inbox_lines(folder, 0)
    assert lines == ["bank the logs first"] and cli.inbox_lines(folder, seen) == ([], 1)


class World:
    """The hub's answer: two machines' runs and a co-pilot."""

    base = "https://play.example.org"

    def listing(self):
        return {
            "account": "bramble",
            "machine": "laptop",
            "runs": [
                {
                    "character": "woody@express",
                    "agent": "woody",
                    "machine": "spark",
                    "state": "running",
                    "xph": 30000,
                    "model": "qwen",
                    "goal": "chop willows",
                },
                {
                    "character": "flint@normal",
                    "agent": "flint",
                    "machine": "laptop",
                    "state": "paused",
                    "xph": 0,
                    "model": "claude",
                    "goal": "mine iron",
                },
            ],
            "copilot": [{"machine": "spark", "model": "Qwen3.6", "state": "waiting"}],
        }


def test_the_list_shows_every_machines_agents_and_the_copilot(monkeypatch, capsys):
    monkeypatch.setattr(cli, "hubs", lambda: [("u", World())])
    monkeypatch.setattr(supervisor, "request", lambda msg, start=False: None)
    cli.listing()
    out = capsys.readouterr().out
    assert "woody@express" in out and "spark" in out and "30,000" in out
    assert "flint@normal" in out and "laptop" in out and "paused" in out
    assert "co-pilot: on (Qwen3.6 on spark; waiting)" in out


def test_bare_with_nothing_running_says_what_you_can_do_and_how_to_sign_in(monkeypatch, capsys):
    monkeypatch.setattr(cli, "hubs", list)
    monkeypatch.setattr(supervisor, "request", lambda msg, start=False: None)
    cli.main([])
    out = capsys.readouterr().out
    assert "Nothing is running yet" in out and "--as wren" in out and "copilot" in out and "Connect" in out


def test_an_unknown_command_gets_did_you_mean():
    with pytest.raises(SystemExit, match="Did you mean `osrs-agent watch`"):
        cli.main(["wach"])


class Owned:
    def listing(self):
        return {"agents": [{"name": "wren", "characters": ["wren@express", "zed_1@express"]}]}


def test_starting_the_crew_again_plays_the_alt_it_made_not_a_new_one():
    roster = yaml.safe_load((cli.EXAMPLES / "crew.example.yaml").read_text())
    runs = [
        cli.parser().parse_args(argv) for argv in cli.alts_kept(cli.crew_members(roster), [("u", Owned())])
    ]
    assert [(r.agent, r.as_, r.new_alt) for r in runs[:2]] == [
        ("wren", "wren", False),
        ("wren", "zed 1", False),
    ]
    assert cli.alts_kept(cli.crew_members(roster), []) == cli.crew_members(
        roster
    )  # not signed in yet: as written
