"""The tool surface the model sees: the allowlisted MCP tools as OpenAI function schemas, plus `finish`."""

from __future__ import annotations

from typing import Any

from agent.mcp import McpTool

FINISH = "finish"

FINISH_TOOL: dict[str, Any] = {
    "type": "function",
    "function": {
        "name": FINISH,
        "description": "Stop the episode: the goal is reached, or it cannot be reached. Say which and why.",
        "parameters": {
            "type": "object",
            "properties": {
                "reached": {"type": "boolean"},
                "summary": {
                    "type": "string",
                    "description": "What was done and what state the player is in.",
                },
            },
            "required": ["reached", "summary"],
        },
    },
}


def _without_player(schema: dict[str, Any]) -> dict[str, Any]:
    """The harness fills `player` and the client its login `key`; the model never chooses whom it plays."""
    properties = {k: v for k, v in schema.get("properties", {}).items() if k not in ("player", "key")}
    required = [k for k in schema.get("required", []) if k != "player"]
    return {"type": "object", "properties": properties, "required": required}


def openai_tools(tools: list[McpTool], allow: list[str]) -> list[dict[str, Any]]:
    """Allowlisted MCP tools in OpenAI tool format, in the allowlist's order."""
    by_name = {t.name: t for t in tools}
    out = []
    for name in allow:
        tool = by_name.get(name)
        if tool is None:
            continue
        out.append(
            {
                "type": "function",
                "function": {
                    "name": tool.name,
                    "description": tool.description,
                    "parameters": _without_player(tool.input_schema),
                },
            }
        )
    return out


def stack(item: dict[str, Any]) -> int:
    """An item stack's size: LostCity's layer says `amount`, 2009scape's `count`; a missing size is one item."""
    for key in ("amount", "count"):
        if item.get(key) is not None:
            return int(item[key])
    return 1


def normalize(value: Any) -> Any:
    """Give a world's answer both worlds' names, in place: every item stack gets `amount` and `count`, an open
    dialogue is also under `dialogue`, a ranked `find` is also grouped by kind, so skills and checks written against either layer read the same."""
    if isinstance(value, dict):
        if "open" in value and "dialogue" not in value:
            value["dialogue"] = value["open"]
        if isinstance(value.get("nearest"), list) and not any(
            k in value for k in ("objects", "npcs", "items")
        ):
            # 2009scape's find ranks every kind in one list; LostCity's grouped them by kind
            for kind in ("object", "npc", "item"):
                value[f"{kind}s"] = [
                    h for h in value["nearest"] if isinstance(h, dict) and h.get("type") == kind
                ]
        if "name" in value and ("count" in value or "amount" in value):
            value.setdefault("amount", value.get("count"))
            value.setdefault("count", value.get("amount"))
        for v in value.values():
            normalize(v)
    elif isinstance(value, list):
        for v in value:
            normalize(v)
    return value


COPILOT_TOOLS = ["copilot_wait", "copilot_status", "copilot_finish"]
# session tools the harness owns: never offered to a model, never callable from a skill
HARNESS = {"login", "logout", "world_info", "copilot_requests", "copilot_attach", *COPILOT_TOOLS}


def episode_allow(allow: list[str], copilot: bool) -> list[str]:
    """The tools an episode offers the model: never login/logout (the harness owns the session), and the co-pilot
    tools only in a co-pilot session. Every schema is sent on every call, so a tool that cannot apply is pure cost."""
    keep = [t for t in allow if t not in HARNESS]
    return keep + (COPILOT_TOOLS if copilot else [])


def takes_player(tools: list[McpTool], name: str) -> bool:
    tool = next((t for t in tools if t.name == name), None)
    return bool(tool and "player" in tool.input_schema.get("properties", {}))


def truncate(text: str, max_chars: int) -> str:
    if len(text) <= max_chars:
        return text
    return text[:max_chars] + f"\n...[truncated {len(text) - max_chars} chars; ask with a smaller radius]"
