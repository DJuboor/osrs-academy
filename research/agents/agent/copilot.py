"""osagent-copilot: watch the world for `::mcp <task>` requests and run one osagent per request.

Each session becomes its own `osagent --copilot <id>` process (its own run directory and trajectory), attached to the
owner's live player. The dispatcher only polls and spawns; pausing, resuming and stopping are between the owner, the
world and that process. Every 15 s it also asks its model whether it answers and says so on its poll: the world cannot
reach the model itself, and the client's co-pilot tab shows it as online or offline (GET /api/copilot/health).
"""

from __future__ import annotations

import logging
import subprocess
import sys
import time
from collections.abc import Callable
from typing import Any

import httpx

from agent.cfg import cfg_get, idle_without_model
from agent.mcp import McpClient

log = logging.getLogger("osagent-copilot")

MODEL_LOOK_S = 15


def model_answers(base_url: str, api_key: str, get: Callable[..., httpx.Response] = httpx.get) -> bool:
    """Whether the OpenAI-compatible endpoint answers its model list (vLLM's GET /v1/models: cheap, no generation)."""
    try:
        r = get(f"{base_url.rstrip('/')}/models", headers={"Authorization": f"Bearer {api_key}"}, timeout=3)
    except httpx.HTTPError:
        return False
    return r.status_code == 200


def episode_command(s: dict[str, Any]) -> list[str]:
    """The episode process for one session. Each value rides in its option's own argument (--opt=value): the goal is
    the player's own words, and one that starts with "--" must stay a goal, never become an option of the episode."""
    return [
        sys.executable,
        "-m",
        "agent.main",
        f"--copilot={s['id']}",
        f"--player={s['player']}",
        f"--goal-text={s['goal']}",
        f"--max-steps={cfg_get('copilot', 'max_steps', 2000)}",
        f"--max-seconds={cfg_get('copilot', 'max_seconds', 6 * 3600)}",
        "--tag=-copilot",
    ]


def main() -> None:
    idle_without_model()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    logging.getLogger("httpx").setLevel(logging.WARNING)
    mcp = McpClient(cfg_get("mcp", "url"), cfg_get("mcp", "timeout_s"))
    running: dict[str, subprocess.Popen[bytes]] = {}
    failed_at: dict[str, float] = {}
    model_ok, looked = False, 0.0
    log.info("watching %s for co-pilot requests", cfg_get("mcp", "url"))
    while True:
        for sid, proc in list(running.items()):
            if proc.poll() is not None:
                log.info("session %s ended (exit %s)", sid, proc.returncode)
                if proc.returncode:
                    failed_at[sid] = time.time()
                del running[sid]
        if time.time() - looked >= MODEL_LOOK_S:
            model_ok, looked = (
                model_answers(cfg_get("llm", "base_url"), cfg_get("llm", "api_key")),
                time.time(),
            )
        try:
            sessions = mcp.call_json("copilot_requests", {"model": model_ok})
        except Exception as e:  # noqa: BLE001 - the world restarting is not fatal to the dispatcher
            log.warning("world unreachable: %s", e)
            time.sleep(5)
            continue
        for s in sessions:
            if s.get("state") != "requested" or s["id"] in running:
                continue
            if time.time() - failed_at.get(s["id"], 0) < 60:
                continue  # a crashed attach is retried once a minute, not every poll
            cmd = episode_command(s)
            log.info("session %s for %s: %s", s["id"], s["player"], s["goal"])
            running[s["id"]] = subprocess.Popen(cmd)
        time.sleep(2)


if __name__ == "__main__":
    main()
