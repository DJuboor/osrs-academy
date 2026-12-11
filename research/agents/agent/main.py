"""osagent: run one episode. `osagent --goal woodcutting-10 --player agent1`."""

from __future__ import annotations

import argparse
import logging
import random
import time
from pathlib import Path

from openai import OpenAI

from agent import goals
from agent.cfg import cfg_get
from agent.episode import Budget, Episode
from agent.mcp import McpClient

log = logging.getLogger("osagent")


def fresh_name(prefix: str = "a") -> str:
    """A new account name per episode (12 chars max): prefix + seconds since 2026 in base 36 + 2 random chars,
    so episodes started in the same second (a bake-off) get different accounts."""
    seconds = int(time.time()) - 1_767_225_600
    digits = "0123456789abcdefghijklmnopqrstuvwxyz"
    out = ""
    while seconds:
        seconds, r = divmod(seconds, 36)
        out = digits[r] + out
    return (prefix + out + "".join(random.choices(digits, k=2)))[:12]


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--goal", help=", ".join(sorted(goals.GOALS)))
    parser.add_argument("--player", help="account to play; default: a fresh account per episode")
    parser.add_argument("--model", default=cfg_get("llm", "model"))
    parser.add_argument(
        "--thinking", action=argparse.BooleanOptionalAction, default=cfg_get("llm", "thinking")
    )
    parser.add_argument("--max-steps", type=int, default=cfg_get("episode", "max_steps"))
    parser.add_argument("--max-seconds", type=float, default=cfg_get("episode", "max_seconds"))
    parser.add_argument("--tag", default="", help="suffix for the run directory")
    parser.add_argument(
        "--copilot", help="co-pilot session id: attach to the owner's live player instead of logging in"
    )
    parser.add_argument("--arm", default="", help="bench arm label, recorded in the summary")
    parser.add_argument("--goal-text", help="free-text goal (used by the co-pilot dispatcher)")
    parser.add_argument("--quest", help="a quest whose current quest_helper step is shown every turn")
    args = parser.parse_args()
    if not args.goal and not args.goal_text:
        parser.error("give --goal (one of the goals above) or --goal-text")

    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    goal = goals.copilot(args.goal_text) if args.goal_text else goals.get(args.goal)
    player = args.player or fresh_name()
    world = str(cfg_get("mcp", "world", "") or "")
    world_tag = f"-{world}" if world else ""
    run_dir = (
        Path(cfg_get("episode", "runs_dir"))
        / f"{time.strftime('%Y%m%d-%H%M%S')}-{goal.name}-{player}{world_tag}{args.tag}"
    )
    log.info(
        "goal=%s player=%s model=%s thinking=%s run=%s", goal.name, player, args.model, args.thinking, run_dir
    )

    episode = Episode(
        mcp=McpClient(cfg_get("mcp", "url"), cfg_get("mcp", "timeout_s")),
        llm=OpenAI(
            base_url=cfg_get("llm", "base_url"),
            api_key=cfg_get("llm", "api_key"),
            timeout=cfg_get("llm", "timeout_s"),
        ),
        model=args.model,
        thinking=bool(args.thinking),
        goal=goal,
        player=player,
        password=cfg_get("episode", "player_password"),
        allow=[
            t
            for t in cfg_get("mcp", "tools")
            if t not in str(cfg_get("episode", "tools_drop", "")).split(",")
        ],
        budget=Budget(args.max_steps, args.max_seconds),
        owner=str(cfg_get("episode", "owner", "") or ""),
        copilot_id=args.copilot,
        quest=args.quest,
        arm=args.arm,
        result_max_chars=cfg_get("mcp", "result_max_chars"),
        context_max_chars=cfg_get("llm", "context_max_chars"),
        max_tokens=cfg_get("llm", "max_tokens_thinking") if args.thinking else cfg_get("llm", "max_tokens"),
        temperature=cfg_get("llm", "temperature"),
        run_dir=run_dir,
    )
    summary = episode.run()
    log.info(
        "outcome=%s success=%s score=%s steps=%s elapsed=%ss tokens=%s",
        summary["outcome"],
        summary["success"],
        summary["score"],
        summary["steps"],
        summary["elapsed_s"],
        summary["usage"],
    )


if __name__ == "__main__":
    main()
