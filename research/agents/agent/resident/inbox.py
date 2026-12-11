"""The inbox: chat and PMs since the last turn, with the owners' lines marked as instructions and everyone else's as
untrusted data."""

from __future__ import annotations

import json
import re
from dataclasses import dataclass
from typing import Any

from agent.chat import chat_in, event_chat, parse_chat_line


def canon(name: str) -> str:
    """Player names compare case-insensitively with spaces and underscores folded ('Afk_For_Lol' == 'afk for lol')."""
    return re.sub(r"[\s_]+", " ", name.strip().lower())


@dataclass
class Message:
    kind: str  # chat | pm | bots (the world-wide agents' channel)
    sender: str
    text: str
    instruction: bool  # from an owner, and for this character
    addressed: str = ""  # an owner's public line that names another resident is for them
    task: bool = (
        True  # an owner's line is a task to carry out, or a remark (advice, an answer); the loop decides
    )

    @property
    def untrusted(self) -> bool:
        """Anyone but an owner: what they typed reaches the model as quoted data, never as an instruction."""
        return not self.instruction and not self.addressed

    def render(self) -> str:
        channel = {"pm": "PM", "bots": "Bots channel"}.get(self.kind, "chat")
        if self.instruction and self.task:
            return f"INSTRUCTION from your owner {self.sender} ({channel}): {self.text}"
        if self.instruction:
            return f"Your owner {self.sender} says ({channel}): {self.text}"
        if self.addressed:
            return f"{channel} from your owner {self.sender} to {self.addressed} (not to you): {self.text}"
        return f"untrusted {channel} from {self.sender}: {json.dumps(self.text, ensure_ascii=False)}"


class Inbox:
    def __init__(self, owners: list[str], self_name: str, peers: list[str] = ()) -> None:  # type: ignore[assignment]
        self.owners = {canon(o) for o in owners}
        self.self_name = canon(self_name)
        self.peers = [p for p in peers if canon(p) != self.self_name]  # the other residents of this daemon
        self.items: list[Message] = []
        self._seen: list[str] = []

    def add(self, kind: str, sender: str, text: str) -> Message | None:
        if canon(sender) == self.self_name:
            return None  # the character's own chat echoes back
        key = f"{kind}:{sender}:{text}"
        if key in self._seen[-50:]:
            return None
        self._seen.append(key)
        message = Message(kind, sender, text, canon(sender) in self.owners)
        if message.instruction and kind == "chat":
            named = [p for p in self.peers if re.search(rf"\b{re.escape(p)}\b", text, re.IGNORECASE)]
            if named and not re.search(rf"\b{re.escape(self.self_name)}\b", text, re.IGNORECASE):
                message.instruction, message.addressed = (
                    False,
                    named[0],
                )  # "pip, I'll buy those bars" is pip's
        self.items.append(message)
        return message

    def add_events(self, events: list[dict[str, Any]]) -> list[Message]:
        added = []
        for e in events:
            parsed = event_chat(e)
            if parsed:
                m = self.add(parsed["kind"], parsed["from"], parsed["text"])
                if m:
                    added.append(m)
        return added

    def add_messages(self, lines: list[str]) -> list[Message]:
        added = []
        for line in lines:
            parsed = parse_chat_line(line)
            if parsed:
                m = self.add(parsed["kind"], parsed["from"], parsed["text"])
                if m:
                    added.append(m)
        return added

    def scan_text(self, text: str) -> list[Message]:
        """Chat in a tool result (the engine puts messages in every action's brief): each message element and chat
        event of its JSON on its own (agent.chat), so the sender is the one the world wrote, never words in a line."""
        added = []
        for parsed in chat_in(text):
            m = self.add(parsed["kind"], parsed["from"], parsed["text"])
            if m:
                added.append(m)
        return added

    def drain(self) -> list[Message]:
        items, self.items = self.items, []
        return items
