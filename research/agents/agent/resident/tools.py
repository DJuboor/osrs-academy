"""The daemon's own tools, as OpenAI function schemas. `sleep` and `goal_done` end a turn and are handled by the loop."""

from __future__ import annotations

from typing import Any

from agent.planner.tool import DESCRIPTION as PLAN_DESCRIPTION

SLEEP = "sleep"
GOAL_DONE = "goal_done"
RUN_CODE = "run_code"


def _tool(name: str, description: str, properties: dict[str, Any], required: list[str]) -> dict[str, Any]:
    return {
        "type": "function",
        "function": {
            "name": name,
            "description": description,
            "parameters": {"type": "object", "properties": properties, "required": required},
        },
    }


def _s(description: str) -> dict[str, str]:
    return {"type": "string", "description": description}


DAEMON_TOOLS: list[dict[str, Any]] = [
    _tool(
        "remember",
        "Add to your notes what you learned: what works, where, how, what turned out wrong. One fact per line; your stats,"
        " position and inventory are refused, since every turn shows them. To correct a line, name it in `replaces`.",
        {
            "text": _s("the lesson, in a line or two"),
            "section": _s(
                '"works" (default) or "corrected" (a belief that turned out wrong, and what is true)'
            ),
            "replaces": _s("optional: words from an old line that is stale or wrong; that line is removed"),
        },
        ["text"],
    ),
    _tool(
        "journal",
        "Append one line to your journal (what you did, learned or decided).",
        {"line": _s("")},
        ["line"],
    ),
    _tool("board_read", "Read the residents' shared board.", {}, []),
    _tool(
        "board_write",
        "Write (or clear with empty text) one entry of the shared board under a key, e.g. 'tim: offering' or 'needs'.",
        {"key": _s("short key"), "text": _s("the entry; empty clears it")},
        ["key", "text"],
    ),
    _tool(
        "skills_search",
        "Search the skill library (reusable verified routines). Empty query lists everything.",
        {"query": _s("what the routine should do")},
        ["query"],
    ),
    _tool(
        "skill_run",
        "Run a library skill on yourself as your bot: it runs in the background, you keep your turns and are woken"
        " when it ends (bot_status shows its log, bot_stop ends it).",
        {
            "name": _s("skill name from skills_search"),
            "args": {"type": "object", "description": "the skill's arguments", "additionalProperties": True},
            "budget_s": {"type": "integer", "description": "time budget in seconds (default 600)"},
        },
        ["name"],
    ),
    _tool(
        "skill_author",
        "Have a reusable skill written and verified for a general routine (e.g. 'mine the given ore until the "
        "inventory is full, then bank it'), or an existing one improved from its failure (improve). Takes minutes. "
        "It is kept only if it is parameterized, verifies twice from two start states and duplicates no kept skill; "
        "otherwise the answer says which rule failed.",
        {
            "goal": _s("the routine the skill must perform, its arguments, and how to tell it worked"),
            "improve": _s(
                "optional: the name of a library skill to revise (one that failed) instead of a new one"
            ),
            "from_bot": {
                "type": "boolean",
                "description": "optional: start from your current bot's script (a loop that ran well is worth keeping"
                " as a skill, with arguments for what varies)",
            },
        },
        ["goal"],
    ),
    _tool(
        "alt_start",
        "Start an alt: a scripted account you own, named '<you> <role><n>', running one library skill with args, or"
        " a script you write (the body of def run(ctx), as run_code) for as long as its budget allows.",
        {
            "role": _s("one word, letters only, e.g. miner, fisher"),
            "skill": _s("skill name from skills_search (or give script)"),
            "args": {"type": "object", "description": "the skill's arguments", "additionalProperties": True},
            "script": _s(
                "instead of a skill: Python, the body of def run(ctx), looping until ctx.time_left() is low"
            ),
        },
        ["role"],
    ),
    _tool(
        "bot_start",
        "Run a script on YOURSELF in the background (the body of def run(ctx), as run_code; loop until"
        " ctx.time_left() is low). You keep your turns: chat, events and the bot ending wake you; your own action"
        " tools are refused while it runs. Calling bot_start again replaces the running bot with the new script.",
        {
            "script": _s("Python, the body of def run(ctx)"),
            "budget_s": {
                "type": "integer",
                "description": "time budget in seconds (default: the alt budget)",
            },
        },
        ["script"],
    ),
    _tool(
        "bot_status",
        "Your bot and your alts: what each runs, for how long, and its latest log lines.",
        {},
        [],
    ),
    _tool("bot_stop", "Stop your bot; you act yourself again.", {}, []),
    _tool(
        "alt_status", "Status of every alt you own: what it runs, for how long, and its latest note.", {}, []
    ),
    _tool(
        "alt_stop",
        "Stop an alt and log it out.",
        {"name": _s("the alt's full name, e.g. 'tim miner1'")},
        ["name"],
    ),
    _tool(
        "pm",
        "Send a private message to a player (your owner, another resident). Under 80 characters.",
        {"to": _s("player name"), "text": _s("the message")},
        ["to", "text"],
    ),
    _tool(
        "plan_goal", PLAN_DESCRIPTION, {"goal": _s("e.g. 'Dragon Slayer; Mining 40; 5 Iron bar'")}, ["goal"]
    ),
    _tool(
        "gear",
        "Your equipment slot by slot, as the wiki's equipment tables and the GE show it: what you wear, what you own"
        " (backpack, bank) that you can wear now and that beats it, and what the GE sells that you can wear and afford,"
        " each with a score for your combat style and its price. Read it before a fight, after a death, after a level.",
        {"style": _s("optional: melee, ranged or magic (default: your weapon's style)")},
        [],
    ),
    _tool(
        "equip",
        "Wear or wield several items in one call (each with its own Wear or Wield option). from_bank first takes the"
        " ones you do not carry out of your bank (a booth or banker within 3 tiles).",
        {
            "items": {"type": "array", "items": {"type": "string"}, "description": "item names"},
            "from_bank": {"type": "boolean", "description": "take missing items from the bank first"},
        },
        ["items"],
    ),
    _tool(
        "loot",
        "Pick up what lies on the ground around you: the coins and every stack worth min_value gp or more, nearest"
        " first, each with its own Take. A kill's drop stays on the ground where it died until someone takes it.",
        {
            "radius": {"type": "integer", "description": "tiles around you, default 8"},
            "min_value": {
                "type": "integer",
                "description": "least guide value of a stack to take, default 1000",
            },
        },
        [],
    ),
    _tool(
        "alt_give",
        "An alt of yours brings you items: its script stops, it takes what it lacks from its own bank, walks to where"
        " you stand and hands them over in a trade, then goes back to its script. Wait where you are; it takes a few"
        " minutes on a long walk. How your alts' work (ores, logs, food, coins) reaches you.",
        {
            "alt": _s("the alt's name or role, e.g. 'tim miner1' or 'miner'"),
            "items": {
                "type": "array",
                "items": {
                    "type": "object",
                    "properties": {"item": {"type": "string"}, "amount": {"type": "string"}},
                },
                "description": "[{item, amount}], amount a number or all",
            },
        },
        ["alt", "items"],
    ),
    _tool(
        "fight",
        "Hand a boss fight to a trained combat policy (it plays General Graardor, Commander Zilyana, Kree'arra,"
        " K'ril Tsutsaroth and the Kalphite Queen): it controls you at the tick, kill after kill on what you carry"
        " (it eats sharks and karambwans and drinks the combat, prayer, brew, restore and antipoison potions), until"
        " you die or its time runs out, then you get control back with the result (kills, damage dealt and taken,"
        " ticks) and the supplies it used. You plan the gear, inventory and banking; it walks you into the boss's"
        " chamber from wherever you stand and starts on arrival (no wait inside). Pick up the drops after.",
        {
            "target": _s("the boss to fight, as the game names it"),
            "policy": _s("optional: the policy to use (default the world's PvM policy)"),
        },
        ["target"],
    ),
    _tool(
        GOAL_DONE,
        "Your current goal is reached, or impossible (then say why in impossible_because). Not for progress reports:"
        " note progress with journal and keep working. A goal with a check closes only when the game agrees. Ends the"
        " turn; the next step of your goal tree follows.",
        {
            "summary": _s("what happened, in one or two lines"),
            "reached": {"type": "boolean"},
            "impossible_because": _s("when not reached: what makes the goal impossible"),
        },
        ["summary", "reached"],
    ),
    _tool(
        "goal_tree",
        "Your whole goal tree: objectives, steps, statuses, checks and what the game says now.",
        {},
        [],
    ),
    _tool(
        "goal_add",
        "Add to your goal tree: an objective (no parent; worked after the open ones) or a step under an open node.",
        {
            "text": _s("the objective or step, with a visible end"),
            "parent": _s("optional: a node id from goal_tree"),
        },
        ["text"],
    ),
    _tool(
        SLEEP,
        "Nothing more to do right now: end the turn and wait this many seconds. You are woken early by events "
        "(chat, PMs, idle, damage, level-ups).",
        {"seconds": {"type": "integer", "description": "1 to 1800"}},
        ["seconds"],
    ),
]


def run_code_tool(tools: str) -> dict[str, Any]:
    """run_code, with the tools ctx.tool can call listed in its description (they differ per world)."""
    return _tool(
        RUN_CODE,
        "Run a throwaway Python script as yourself for one-off work (go somewhere, buy one thing, talk to someone); "
        "nothing is saved to the library. The script is the body of `def run(ctx):` and runs out of process with a "
        "time budget. ctx.tool(name, **args) calls a game tool as you and returns its parsed answer (a refusal "
        "raises ToolError with the game's message); ctx.skill(name, **args) runs a library skill; "
        "ctx.observe(radius=10); ctx.sleep_ticks(n); ctx.log(line); ctx.time_left(). `return` a short note. "
        'Example: hit = ctx.tool("find", name="Range")["objects"][0]; ctx.tool("travel_to", x=hit["x"], '
        'y=hit["y"]); return "at the range". Returns the note (or the error), the log tail and what changed '
        f"(position, xp, inventory, hitpoints). Tools for ctx.tool (* = required): {tools}",
        {
            "script": _s("the body of run(ctx): plain Python, standard library only"),
            "budget_s": {"type": "integer", "description": "time budget in seconds (default 120)"},
        },
        ["script"],
    )
