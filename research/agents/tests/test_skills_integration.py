"""The runner against the dev world: OSRS_INTEGRATION=1 uv run pytest tests/test_skills_integration.py"""

from __future__ import annotations

import os

import pytest

from agent.cfg import cfg_get
from agent.skills.runner import run_skill
from tests.test_skills import WALK_THREE

pytestmark = pytest.mark.integration


@pytest.mark.skipif(
    os.environ.get("OSRS_INTEGRATION") != "1", reason="needs the dev world (OSRS_INTEGRATION=1)"
)
def test_fixture_skill_runs_on_the_dev_world(tmp_path):
    (tmp_path / "walk-three.py").write_text(WALK_THREE)
    result = run_skill(
        cfg_get("mcp", "url"),
        "skillfix1",
        cfg_get("episode", "player_password"),
        "walk-three",
        {},
        budget_s=60,
        skills_dir=tmp_path,
        logout=True,
    )
    assert result.ok and result.verified, result.error
    assert result.before["x"] != result.after["x"]
