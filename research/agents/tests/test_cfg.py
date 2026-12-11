from pathlib import Path

import pytest

from agent import cfg


def test_env_substitution_defaults_and_types(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    # Given a config with a default and an override from the environment
    path = tmp_path / "c.yaml"
    path.write_text(
        "llm:\n  model: ${T_MODEL:-qwen}\n  thinking: ${T_THINK:-false}\n  steps: ${T_STEPS:-7}\n"
    )
    monkeypatch.setenv("T_MODEL", "other")
    cfg.load.cache_clear()
    # Then env wins, defaults apply, and booleans/ints come back typed
    assert cfg.cfg_get("llm", "model", path=path) == "other"
    assert cfg.cfg_get("llm", "thinking", path=path) is False
    assert cfg.cfg_get("llm", "steps", path=path) == 7
    assert cfg.cfg_get("llm", "missing", default=None, path=path) is None
    with pytest.raises(KeyError):
        cfg.cfg_get("llm", "missing", path=path)


def test_a_value_the_repo_ships_without_stops_with_the_variable_to_set(tmp_path: Path):
    # Given a config whose model endpoint and account password come only from the environment, and none is set
    path = tmp_path / "c.yaml"
    path.write_text(
        "llm:\n  base_url: ${T_UNSET_URL:-}\n  model: m\nepisode:\n  player_password: ${T_UNSET_PW:-}\n"
    )
    cfg.load.cache_clear()
    # Then reading either stops with the variable that sets it, and a set value reads as before
    with pytest.raises(SystemExit, match="OSRS_LLM_URL"):
        cfg.cfg_get("llm", "base_url", path=path)
    with pytest.raises(SystemExit, match="OSRS_PLAYER_PASSWORD"):
        cfg.cfg_get("episode", "player_password", path=path)
    assert cfg.cfg_get("llm", "model", path=path) == "m"


def test_a_worlds_address_is_the_configured_host_and_its_own_port(monkeypatch: pytest.MonkeyPatch):
    from agent.resident import config

    # Given a host for the worlds, and one world with an address of its own
    values = {"host": "192.0.2.7", "urls": {"express": "http://server:7796/mcp", "dev": None}}
    monkeypatch.setattr(config, "cfg_get", lambda section, key, default=None: values[key])
    # Then that world is at its own address and the other at its port on the host
    assert config.world_url("dev") == "http://192.0.2.7:7797/mcp"
    assert config.world_url("express") == "http://server:7796/mcp"


def test_a_daemon_without_a_model_says_so_once_and_waits(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch, capsys: pytest.CaptureFixture[str]
):
    # Given a config with no model endpoint, and a wait that returns so the test can go on
    path = tmp_path / "c.yaml"
    path.write_text("llm:\n  base_url: ${T_UNSET_URL:-}\n  model: ${T_UNSET_MODEL:-}\n")
    monkeypatch.setenv("OSRS_AGENT_CONFIG", str(path))
    waited = []
    monkeypatch.setattr(cfg.threading.Event, "wait", lambda self: waited.append(True))
    cfg.load.cache_clear()
    # When a daemon checks at its start
    cfg.idle_without_model()
    # Then it has said what to set and is waiting, not exiting
    assert "no model configured: idle. Set OSRS_LLM_URL" in capsys.readouterr().out
    assert waited == [True]
    # And with a model it goes straight on
    path.write_text("llm:\n  base_url: http://m/v1\n  model: m\n")
    cfg.load.cache_clear()
    cfg.idle_without_model()
    assert waited == [True]
    cfg.load.cache_clear()


def test_requests_to_the_model_wait_for_one_of_the_configured_slots(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
):
    import threading

    # Given one slot, held
    monkeypatch.setattr(cfg.tempfile, "tempdir", str(tmp_path))
    monkeypatch.setattr(cfg, "cfg_get", lambda section, key, default=None: 1)
    got = threading.Event()

    def second() -> None:
        with cfg.llm_slot():
            got.set()

    with cfg.llm_slot():
        # When a second request comes
        thread = threading.Thread(target=second)
        thread.start()
        # Then it waits while the first holds the slot
        assert not got.wait(0.5)
    # And goes once the slot is free
    assert got.wait(5)
    thread.join()


def test_the_worlds_bots_are_found_in_the_monorepo(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    from agent.skills import seed

    bots = "server/src/main/content/bots"
    monkeypatch.setattr(seed, "cfg_get", lambda section, key, default=None: "")
    # Given the monorepo: this tree is research/agents and the server is two up
    (tmp_path / "mono" / bots).mkdir(parents=True)
    (tmp_path / "mono/research/agents").mkdir(parents=True)
    monkeypatch.chdir(tmp_path / "mono/research/agents")
    assert seed.bots_dir().resolve() == (tmp_path / "mono" / bots).resolve()
    # And a configured directory (OSRS_WORLD_BOTS) wins
    monkeypatch.setattr(seed, "cfg_get", lambda section, key, default=None: "/world-bots")
    assert seed.bots_dir() == Path("/world-bots")


def test_a_character_takes_its_own_password_else_the_shared_one(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
):
    from agent.resident import config

    values = {"player_password": "shared", "passwords": "c:its-own,d:other"}
    monkeypatch.setattr(config, "cfg_get", lambda section, key, default=None: values[key])
    (tmp_path / "character.yaml").write_text("name: a\nworld: dev\nowners: [${T_UNSET_OWNERS:-}]\n")
    (tmp_path / "b.yaml").write_text("name: b\nworld: dev\npassword: own\n")
    a = config.load_character(tmp_path / "character.yaml")
    assert (a.password, a.owners) == ("shared", [])
    assert config.load_character(tmp_path / "b.yaml").password == "own"
    (tmp_path / "c.yaml").write_text("name: c\nworld: dev\n")
    assert config.load_character(tmp_path / "c.yaml").password == "its-own"


def test_the_resident_tools_are_reads_and_talk_and_every_one_is_a_world_tool():
    # The resident's own list adds reads and talk on top of the player tools; nothing in it acts in the world, and
    # every name is one the world's allowlist knows.
    from agent.cfg import cfg_get

    actions = {
        "walk_to",
        "travel_to",
        "interact",
        "inventory_option",
        "use_item",
        "player_option",
        "cast_spell",
    }
    actions |= {
        "bank_deposit",
        "bank_withdraw",
        "shop_buy",
        "shop_sell",
        "press_button",
        "ge_offer",
        "ge_collect",
    }
    tools = set(cfg_get("resident", "tools"))
    assert not tools & actions
    assert tools <= set(cfg_get("mcp", "tools"))


def test_requests_waiting_for_a_slot_are_served_in_the_order_they_came(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
):
    import threading
    import time

    # Given one slot, held, and three requests that arrive one after another while it is
    monkeypatch.setattr(cfg.tempfile, "tempdir", str(tmp_path))
    monkeypatch.setattr(cfg, "cfg_get", lambda section, key, default=None: 1)
    served: list[int] = []

    def request(n: int) -> None:
        with cfg.llm_slot():
            served.append(n)
            time.sleep(0.25)  # long enough that the others' polls would overtake a queue without order

    with cfg.llm_slot():
        threads = [threading.Thread(target=request, args=(n,)) for n in range(3)]
        for t in threads:
            t.start()
            time.sleep(0.07)
        time.sleep(0.22)
    for t in threads:
        t.join(10)
    # Then each gets the slot in its turn
    assert served == [0, 1, 2]


def test_a_dead_waiters_ticket_does_not_hold_up_the_queue(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    # Given a ticket left at the head of the queue by a process that is gone (nobody holds its lock)
    monkeypatch.setattr(cfg.tempfile, "tempdir", str(tmp_path))
    monkeypatch.setattr(cfg, "cfg_get", lambda section, key, default=None: 1)
    queue = tmp_path / "osrs-llm-slots" / "queue"
    queue.mkdir(parents=True)
    (queue / "00000000000000000001-1-1").write_text("")
    # When a request comes, then it is served and the stale ticket is gone
    with cfg.llm_slot():
        pass
    assert list(queue.iterdir()) == []


def test_the_agents_are_offered_solve_puzzle_which_observe_and_quest_helper_point_to():
    # Given the repo's config, as an episode reads it
    cfg.load.cache_clear()
    tools = cfg.load(Path(__file__).resolve().parent.parent / "config.yaml")["mcp"]["tools"]
    # Then the tool that plays a puzzle the server knows the answer to (Monkey Madness's sliding panel) is among them
    assert "solve_puzzle" in tools
