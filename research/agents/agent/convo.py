"""The conversation pieces the episode runner, the resident and the question service share."""

from __future__ import annotations

import json
from typing import Any

ELIDED = "\n...[older result elided; observe again if you need it]"
KEEP_RESULTS = 6  # the newest tool results are never elided


def size(messages: list[dict[str, Any]]) -> int:
    return sum(len(json.dumps(m)) for m in messages)


def elide_old_results(messages: list[dict[str, Any]], total: int, target: int) -> int:
    """Cut old tool results to a 200-character stub, oldest first, until the conversation is at most `target`
    characters or only the newest KEEP_RESULTS remain whole; returns the new total."""
    tool_indexes = [i for i, m in enumerate(messages) if m["role"] == "tool"]
    for i in tool_indexes[:-KEEP_RESULTS]:
        content = messages[i]["content"]
        if content.endswith(ELIDED) or total <= target:
            continue
        kept = content[:200] + ELIDED
        total -= len(content) - len(kept)
        messages[i]["content"] = kept
    return total


def drop_old_turns(messages: list[dict[str, Any]], total: int, target: int, keep_head: int = 2) -> int:
    """When eliding results is not enough, drop whole turns from the oldest (an assistant message with its tool
    results and the notes after it) until under `target`, keeping the first `keep_head` messages and the newest
    turn. Underground Pass crashed at 113 minutes on a 131k-token prompt of assistant turns and quest notes."""
    while total > target:
        start = next((i for i in range(keep_head, len(messages)) if messages[i]["role"] == "assistant"), None)
        if start is None:
            break
        end = next((i for i in range(start + 1, len(messages)) if messages[i]["role"] == "assistant"), None)
        if end is None:  # the newest turn stays
            break
        total -= size(messages[start:end])
        del messages[start:end]
    return total


def assistant_message(message: Any) -> dict[str, Any]:
    """An OpenAI-style reply as a message to send back: its text and its tool calls."""
    out: dict[str, Any] = {"role": "assistant", "content": message.content or ""}
    if message.tool_calls:
        out["tool_calls"] = [
            {
                "id": c.id,
                "type": "function",
                "function": {"name": c.function.name, "arguments": c.function.arguments},
            }
            for c in message.tool_calls
        ]
    return out
