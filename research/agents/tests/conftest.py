"""The settings the repo ships without (agent.cfg.REQUIRED), given test values where the environment sets none."""

import os
import tempfile

os.environ.setdefault("OSRS_PLAYER_PASSWORD", "test-password")
os.environ.setdefault("OSRS_LLM_URL", "http://localhost:1/v1")
os.environ.setdefault("OSRS_LLM_MODEL", "test-model")
# a player's own files (sign-in, skills, runs) go to a folder of the run's, never the home folder's
os.environ.setdefault("OSRS_AGENT_HOME", tempfile.mkdtemp(prefix="osrs-agent-home-"))
