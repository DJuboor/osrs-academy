"""One resident turn against the real dev world (OSRS_INTEGRATION=1), with a scripted model."""

from __future__ import annotations

import json
import os
from pathlib import Path

import pytest
from test_resident import FakeLLM

from agent.cfg import cfg_get
from agent.mcp import McpClient
from agent.resident.config import WORLD_URLS, load_character
from agent.resident.loop import Resident
from agent.resident.skills_adapter import Skills
from agent.resident.state import Board
from agent.resident.world import World

pytestmark = pytest.mark.skipif(os.environ.get("OSRS_INTEGRATION") != "1", reason="needs the dev world")
ACADEMY = WORLD_URLS["dev"]


def test_one_turn_on_the_academy_world(tmp_path: Path):
    cdir = tmp_path / "rtest"
    cdir.mkdir()
    (cdir / "character.yaml").write_text("name: rtest\nworld: dev\npersona: a test\n")
    script = [
        ("text", "GOAL: say hello\nWHY: test"),
        ("tool", "chat", {"text": "hello from the resident test"}),
        ("tool", "sleep", {"seconds": 1}),
    ]
    llm = FakeLLM(script)
    mcp = McpClient(ACADEMY, 60)
    resident = Resident(
        cfg=load_character(cdir / "character.yaml"),
        world=World(mcp, "rtest", cfg_get("episode", "player_password"), 0.05),
        llm=llm,
        model="fake",
        skills=Skills(ACADEMY, llm=llm, model="fake", allow=["observe"], runs_dir=tmp_path),
        board=Board(tmp_path / "board.json"),
        allow=["observe", "chat", "wait_ticks"],
        run_dir=tmp_path / "run",
    )
    try:
        obs = resident.login()
        assert "skills" in obs and obs["x"]
        resident.messages = [{"role": "system", "content": ""}]
        wake = resident.world.wait(0.5, resident.stop)
        assert wake.online and wake.reason in ("timeout", "chat", "idle")
        wait_s = resident.turn(wake.reason, wake.events)
        assert wait_s == 1
    finally:
        resident.shutdown()
    kinds = [
        json.loads(line)["kind"] for line in (tmp_path / "run" / "trajectory.jsonl").read_text().splitlines()
    ]
    assert (
        kinds[:2] == ["login", "observe"] and "propose" in kinds and "tool" in kinds and kinds[-1] == "logout"
    )
    assert resident.goal and resident.goal["text"] == "say hello"
