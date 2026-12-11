from agent.mcp import McpTool
from agent.tools import episode_allow, openai_tools, takes_player, truncate

TOOLS = [
    McpTool(
        "observe",
        "look",
        {
            "type": "object",
            "properties": {"player": {"type": "string"}, "radius": {"type": "integer"}},
            "required": ["player"],
        },
    ),
    McpTool(
        "spawn_npc",
        "cheat",
        {"type": "object", "properties": {"id": {"type": "integer"}}, "required": ["id"]},
    ),
    McpTool("list_players", "who", {"type": "object", "properties": {}}),
]


def test_allowlist_order_and_player_removed():
    # Given the server's tools and an allowlist that skips the editor tool
    schemas = openai_tools(TOOLS, ["list_players", "observe"])
    # When converted for the model
    names = [s["function"]["name"] for s in schemas]
    # Then only allowed tools appear, in allowlist order, and `player` is not a model parameter
    assert names == ["list_players", "observe"]
    observe = schemas[1]["function"]["parameters"]
    assert "player" not in observe["properties"] and observe["required"] == []


def test_takes_player_and_truncate():
    assert takes_player(TOOLS, "observe") and not takes_player(TOOLS, "list_players")
    assert truncate("abc", 10) == "abc"
    assert truncate("x" * 20, 10).startswith("x" * 10 + "\n...[truncated 10 chars")


def test_episode_tools_offer_the_copilot_tools_only_in_a_copilot_session():
    allow = ["observe", "login", "logout", "copilot_wait"]
    # A plain episode: the harness owns login and logout, and there is no co-pilot session
    assert episode_allow(allow, copilot=False) == ["observe"]
    # A co-pilot session: its tools are offered whether or not the allowlist names them
    assert episode_allow(allow, copilot=True) == [
        "observe",
        "copilot_wait",
        "copilot_status",
        "copilot_finish",
    ]


def test_stack_and_normalize_read_both_worlds():
    """Given LostCity's `amount` and 2009scape's `count` shapes, a stack's size reads the same and a normalized
    observation carries both names, with the open dialogue also under `dialogue`."""
    from agent.tools import normalize, stack

    assert stack({"name": "Coins", "amount": 25}) == 25
    assert stack({"name": "Coins", "count": 25}) == 25
    assert stack({"name": "Bronze axe"}) == 1
    obs = normalize({"inventory": [{"name": "Coins", "count": 25}], "open": {"chatbox": 191}})
    assert obs["inventory"][0]["amount"] == 25 and obs["dialogue"] == {"chatbox": 191}
    found = normalize({"nearest": [{"name": "Tree", "type": "object"}, {"name": "Rat", "type": "npc"}]})
    assert [h["name"] for h in found["objects"]] == ["Tree"] and [h["name"] for h in found["npcs"]] == ["Rat"]


def test_the_model_is_never_offered_player_or_key():
    tool = McpTool(
        "bank",
        "",
        {
            "type": "object",
            "properties": {
                "player": {"type": "string"},
                "key": {"type": "string"},
                "item": {"type": "string"},
            },
            "required": ["player", "item"],
        },
    )
    params = openai_tools([tool], ["bank"])[0]["function"]["parameters"]
    assert list(params["properties"]) == ["item"] and params["required"] == ["item"]
