"""The skill library: Python modules the model writes, run out of process against a world's MCP, judged by
`verify(before, after)` over two observations, and recorded in `skills/registry.json`."""

import os
from pathlib import Path

from agent.auth import home

# OSRS_SKILLS_DIR points a run at another library (the stack's volume; the bench gives every seed its own, so arms
# control what it holds); else the player's own, beside their sign-in (~/.config/osrs-academy/agents/skills)
SKILLS_DIR = Path(os.environ.get("OSRS_SKILLS_DIR") or home() / "skills")
API_DOC = Path(__file__).resolve().parent / "api.md"
