# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's neutral agent for OpenRouter's models: Harbor's `opencode` agent kept at work for the whole session
(rs_rl.benchkeep: `opencode run --continue` when it stops with time left). Harbor imports it by path (`harbor run -a
rs_rl.benchopencode:OpenCodeKeep`, research/rl on PYTHONPATH); it imports Harbor, so nothing else in rs_rl imports it.
A model's provider pin and reasoning effort reach it as Harbor's `opencode_config` (rs_rl.benchmodels);
`--ak run_timeout_sec=N` ends its runs N seconds into the session.
"""
from __future__ import annotations

from pydantic import Field

from harbor.agents.installed.opencode import OpenCode, OpenCodeOptions

from .benchkeep import KeepWorking


class OpenCodeKeepOptions(OpenCodeOptions):
    run_timeout_sec: int | None = Field(default=None, description="End OpenCode's runs this many seconds into the session.")


class OpenCodeKeep(KeepWorking, OpenCode):
    options_model = OpenCodeKeepOptions
    options: OpenCodeKeepOptions
    keep_agent = "opencode"

    @property
    def keep_log(self) -> str:
        return (self.environment_logs_dir / self._OUTPUT_FILENAME).as_posix()
