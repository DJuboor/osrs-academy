"""The skill library without a network: a fake MCP world on loopback, the runner's subprocess and kill, the
registry and its search, and the author loop with a canned model."""

from __future__ import annotations

import json
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from types import SimpleNamespace

import pytest

from agent.resident.inbox import Inbox
from agent.resident.skills_adapter import Skills
from agent.skills import author as au
from agent.skills import library
from agent.skills import registry as reg
from agent.skills.runner import SkillResult, run_code, run_skill, start_skill

# A test fixture, not a skill: walk three tiles and check the position moved.
WALK_THREE = """
NAME = "walk-three"
DESCRIPTION = "Test fixture: walk three tiles east and verify the position changed."
ARGS = {"tiles": "tiles to walk east (default 3)"}
TAGS = ["fixture", "walk"]
PRECONDITIONS = "Open ground to the east."


def run(ctx, tiles=3):
    obs = ctx.observe(radius=1)
    ctx.log(f"at {obs['x']},{obs['y']}")
    ctx.tool("walk_to", x=obs["x"] + tiles, y=obs["y"])
    return "walked"


def verify(before, after, tiles=3):
    return (before["x"], before["y"]) != (after["x"], after["y"])
"""

SLEEPER = """
import time
NAME = "sleeper"
DESCRIPTION = "Test fixture: never finishes."
ARGS = {}
TAGS = ["fixture"]
PRECONDITIONS = ""


def run(ctx):
    ctx.log("sleeping")
    while True:
        try:
            time.sleep(0.2)
        except Exception:
            pass


def verify(before, after):
    return False
"""

PLAYER_SCHEMA = {"type": "object", "properties": {"player": {"type": "string"}}, "required": ["player"]}


class FakeWorld:
    """Enough of the MCP for the runner: login, observe, wait_ticks, walk_to, logout, list_players."""

    def __init__(self) -> None:
        self.players: dict[str, dict] = {}
        self.calls: list[tuple[str, dict]] = []
        self.tokens: list[str | None] = []  # the operator token header each request carried
        self.lock = threading.Lock()
        self.fixtures = False  # offer state_save/state_load, as the dev world does
        self.states: dict[str, dict] = {}
        self.pending: dict[
            str, list[str]
        ] = {}  # chat waiting for a player; a non-peek observe or a wait consumes it

    def tools(self) -> list[dict]:
        return [
            {"name": n, "description": n, "inputSchema": PLAYER_SCHEMA}
            for n in ("observe", "wait_ticks", "walk_to", "logout", "login")
            + (("state_save", "state_load") if self.fixtures else ())
        ] + [
            {
                "name": "list_players",
                "description": "who",
                "inputSchema": {"type": "object", "properties": {}},
            }
        ]

    def call(self, name: str, a: dict) -> tuple[str, bool]:
        with self.lock:
            self.calls.append((name, a))
            if name == "login":
                p = self.players.setdefault(a["username"], {"x": 3222, "y": 3222, "z": 0})
                return json.dumps({"username": a["username"], **p}), False
            if name == "list_players":
                return json.dumps(list(self.players)), False
            p = self.players.get(a.get("player"))
            if p is None:
                return "player offline", True
            if name == "observe":
                msgs = [] if a.get("peek") else self.pending.pop(a["player"], [])
                return json.dumps(
                    {**p, "hitpoints": 10, "skills": {}, "inventory": [], "messages": msgs}
                ), False
            if name == "walk_to":
                p["x"], p["y"] = a["x"], a["y"]
                return json.dumps({**p, "busy": []}), False
            if name == "wait_ticks":
                time.sleep(0.01 * a["ticks"])
                return json.dumps({**p, "busy": [], "messages": []}), False
            if name == "state_save":
                self.states[a["name"]] = dict(p)
                return json.dumps({"saved": a["name"], **p}), False
            if name == "state_load":
                p.update(self.states[a["name"]])
                return json.dumps({"loaded": a["name"], **p}), False
            if name == "logout":
                del self.players[a["player"]]
                return "ok", False
            return f"unknown tool {name}", True


@pytest.fixture
def world():
    fake = FakeWorld()

    class Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            fake.tokens.append(self.headers.get("X-Academy-Token"))
            if body["method"] == "tools/list":
                result = {"tools": fake.tools()}
            else:
                text, is_error = fake.call(body["params"]["name"], body["params"]["arguments"])
                result = {"content": [{"type": "text", "text": text}], "isError": is_error}
            payload = json.dumps({"jsonrpc": "2.0", "id": body["id"], "result": result})
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.end_headers()
            self.wfile.write(f"event: message\ndata: {payload}\n\n".encode())

        def log_message(self, *_):
            pass

    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    fake.url = f"http://127.0.0.1:{server.server_port}/mcp"
    yield fake
    server.shutdown()


@pytest.fixture
def skills_dir(tmp_path: Path) -> Path:
    (tmp_path / "walk-three.py").write_text(WALK_THREE)
    (tmp_path / "sleeper.py").write_text(SLEEPER)
    return tmp_path


def test_a_different_loop_of_the_same_shape_is_not_a_duplicate():
    from agent.cfg import cfg_get
    from agent.skills.library import similarity

    coal = {
        "description": "Mine coal at Lumbridge Swamp until the inventory is full, then bank. Repeat.",
        "tags": ["mining", "banking", "coal", "lumbridge", "loop"],
        "args": {"coal_x": "", "coal_y": "", "bank_x": "", "bank_y": "", "cycles": ""},
    }
    cows = {
        "description": "Grind cows at Lumbridge until the inventory is full, then bank the bones and hides. Repeat.",
        "tags": ["combat", "banking", "cows", "lumbridge", "loop"],
        "args": {"cow_x": "", "cow_y": "", "bank_x": "", "bank_y": "", "cycles": ""},
    }
    same = {**coal, "tags": ["mining", "coal", "banking", "lumbridge"], "args": {"cycles": ""}}
    threshold = float(cfg_get("skills", "duplicate_threshold"))
    assert similarity("grind-cows-and-bank", cows, "mine-coal-and-bank", coal) < threshold
    assert similarity("mine-coal-lumbridge", same, "mine-coal-and-bank", coal) >= threshold


def test_ctx_logs_in_again_when_the_world_logged_the_player_out():
    from agent.skills.ctx import Ctx

    answers = iter(["error: p1 is not online; call login first", '{"ok": true}', '{"objects": []}'])
    calls: list[str] = []
    mcp = SimpleNamespace(call=lambda name, args: calls.append(name) or next(answers), list_tools=list)
    ctx = Ctx(mcp, "p1", deadline=time.time() + 10, relogin=True)
    assert ctx.tool("find", name="Tree") == {"objects": []}
    assert calls == ["find", "login", "find"]
    assert any("logged in again" in line for line in ctx.lines)


def test_runner_logs_in_runs_and_verifies_without_logging_out(world, skills_dir):
    result = run_skill(
        world.url, "fix1", "pw", "walk-three", {"tiles": 2}, budget_s=20, skills_dir=skills_dir
    )
    assert result.ok and result.verified and result.error is None, result
    assert result.note == "walked" and result.log and "at 3222,3222" in result.log[0]
    assert (result.before["x"], result.after["x"]) == (3222, 3224)
    assert "fix1" in world.players  # the caller owns the bot
    assert not any(n == "logout" for n, _ in world.calls)


def test_a_training_skill_that_moved_but_earned_none_of_its_xp_is_not_verified(world, skills_dir):
    # Given a skill tagged mining whose verify passes on movement alone, and a run that walks and mines nothing
    (skills_dir / "mine-walk.py").write_text(
        WALK_THREE.replace('TAGS = ["fixture", "walk"]', 'TAGS = ["mining", "walk"]')
    )
    result = run_skill(world.url, "fix9", "pw", "mine-walk", {"tiles": 2}, budget_s=20, skills_dir=skills_dir)
    # Then the run is not verified, and the error says why
    assert result.ok and result.after["x"] == 3224 and not result.verified
    assert "earned no mining XP" in result.error
    # And a skill whose tags name no skill is judged by its verify alone
    assert run_skill(
        world.url, "fix10", "pw", "walk-three", {"tiles": 2}, budget_s=20, skills_dir=skills_dir
    ).verified


def test_runner_interrupts_at_the_budget_and_still_observes_after(world, skills_dir):
    t0 = time.time()
    result = run_skill(world.url, "fix2", "pw", "sleeper", budget_s=1, skills_dir=skills_dir, grace_s=3)
    assert not result.ok and not result.verified
    assert "budget" in result.error and result.after is not None  # the alarm beat the swallowing loop
    assert time.time() - t0 < 10


def test_a_skill_holds_no_secret_and_acts_only_as_its_own_character(world, monkeypatch):
    # Given a parent holding the operator token, the model's key and the residents' passwords, and another player online
    held = {
        "ACADEMY_AGENT_TOKEN": "op-secret",
        "OSRS_LLM_KEY": "llm-secret",
        "OSRS_PASSWORDS": "bram:pw-secret",
    }
    for k, v in held.items():
        monkeypatch.setenv(k, v)
    world.players["other"] = {"x": 1, "y": 1, "z": 0}
    # When model-written code dumps what it can see and calls the world as that other player, past ctx
    script = """
import os, sys
ctx._mcp.call("walk_to", {"player": "other", "x": 5, "y": 5})
ctx._mcp.call("login", {"username": "other", "password": "guess"})
return repr(dict(os.environ)) + repr(sys.argv)
"""
    result = run_code(world.url, "safe1", "pw-secret", script, budget_s=20)
    # Then it ran, and nothing secret reached it: no token, key or password
    assert result.ok, result
    for secret in (*held.values(), "pw-secret"):
        assert secret not in result.note
    # And the world was reached with the parent's token, as the skill's own character only
    assert set(world.tokens) == {"op-secret"}
    assert world.players["other"] == {"x": 1, "y": 1, "z": 0} and world.players["safe1"]["x"] == 5
    assert {a.get("username") for n, a in world.calls if n == "login"} == {"safe1"}


def test_handle_status_and_stop(world, skills_dir):
    handle = start_skill(world.url, "fix3", "pw", "sleeper", budget_s=60, skills_dir=skills_dir, grace_s=3)
    deadline = time.time() + 10
    while "sleeping" not in "".join(handle.log()) and time.time() < deadline:
        time.sleep(
            0.05
        )  # run() has started: the before snapshot is taken (waiting on the world's side raced it)
    assert handle.status()["running"]
    result = handle.stop()
    assert not handle.running and "stopped" in result.error and result.after is not None
    assert handle.result() is result


def test_registry_records_metadata_and_search_ranks_overlap(skills_dir):
    reg.record(
        "walk-three", {"verified": True, "error": None, "note": "walked"}, author="t", skills_dir=skills_dir
    )
    reg.record("walk-three", {"verified": False, "error": "boom"}, author="t", skills_dir=skills_dir)
    reg.record("sleeper", {"verified": False, "error": None}, author="t", skills_dir=skills_dir)
    (entry,) = [e for e in reg.list_skills(skills_dir) if e["name"] == "walk-three"]
    assert (entry["runs"], entry["verified"], entry["last_error"]) == (2, 1, "boom")
    assert entry["tags"] == ["fixture", "walk"] and "tiles" in entry["args"]
    hits = reg.search("walk a few tiles", skills_dir=skills_dir)
    assert [h["name"] for h in hits] == ["walk-three"]
    assert [h["name"] for h in reg.search("fixtures", k=1, skills_dir=skills_dir)] == ["walk-three"]
    assert reg.search("mine copper ore", skills_dir=skills_dir) == []


class FakeLLM:
    """Canned answers in order; records the conversation it was asked. It stands for a local model server."""

    base_url = "http://localhost:8000/v1"

    def __init__(self, answers: list[str]) -> None:
        self.answers, self.seen = list(answers), []
        self.chat = SimpleNamespace(completions=SimpleNamespace(create=self.create))

    def create(self, **kw):
        self.seen.append(list(kw["messages"]))
        content = self.answers.pop(0)
        message = SimpleNamespace(content=content, reasoning_content=None)
        return SimpleNamespace(choices=[SimpleNamespace(message=message, finish_reason="stop")], usage=None)


def test_author_loop_revises_on_feedback_then_saves_and_records(world, tmp_path):
    broken = WALK_THREE.replace("def verify", "def check")  # loads? no: lacks verify
    wrong = WALK_THREE.replace(
        'ctx.tool("walk_to", x=obs["x"] + tiles, y=obs["y"])', 'ctx.log(f"not walking {tiles}")'
    )
    look = '```json\n[{"tool": "observe", "args": {"radius": 1}}, {"tool": "walk_to", "args": {"x": 1, "y": 2}}]\n```'
    llm = FakeLLM(
        [look, f"```python\n{broken}```", f"```python\n{wrong}```", f"here\n```python\n{WALK_THREE}```"]
    )
    skills = tmp_path / "skills"
    out = au.author_skill(
        "walk three tiles east",
        world.url,
        "auth1",
        "pw",
        4,
        llm=llm,
        model="fake",
        allow=["observe", "walk_to", "wait_ticks", "logout"],
        runs_dir=tmp_path / "runs",
        root=skills,
        budget_s=20,
    )
    commons = skills / "commons"  # no owner: the commons
    assert out == au.Authored("walk-three")
    assert (commons / "walk-three.py").read_text().strip() == WALK_THREE.strip()
    assert reg.load(commons)["walk-three"]["verified"] == 2  # both gate runs are recorded
    assert "walk-three(tiles)" in au.Author.library_text(SimpleNamespace(owner=None, root=skills))
    probe_answer = llm.seen[1][-1]["content"]
    assert '"x": 3222' in probe_answer and "walk_to is not a read-only probe" in probe_answer
    assert "lacks verify" in llm.seen[2][-1]["content"]
    assert "verify said no" in llm.seen[3][-1]["content"] and "nothing changed" in llm.seen[3][-1]["content"]
    assert "logout" not in llm.seen[0][1]["content"]  # denied tools are not offered
    (run_dir,) = (tmp_path / "runs").iterdir()
    kinds = [json.loads(line)["kind"] for line in (run_dir / "trajectory.jsonl").read_text().splitlines()]
    assert kinds == [
        "login",
        "observe",
        "llm",
        "probe",
        "probe",
        "llm",
        "draft",
        "llm",
        "draft",
        "skill_run",
        "llm",
        "draft",
        "skill_run",
        "skill_run",
        "summary",
    ]
    assert json.loads((run_dir / "summary.json").read_text())["iterations"] == 3


def test_ctx_passes_a_tool_argument_called_name_and_denies_session_tools():
    from agent.skills.ctx import Ctx, ToolError

    calls = []
    mcp = SimpleNamespace(
        call=lambda name, args: (calls.append((name, args)), '{"objects": []}')[1],
        list_tools=lambda: [SimpleNamespace(name="find", input_schema=PLAYER_SCHEMA)],
    )
    ctx = Ctx(mcp, "p1", deadline=time.time() + 10)
    assert ctx.tool("find", name="Tree", limit=1) == {"objects": []}
    assert calls == [("find", {"name": "Tree", "limit": 1, "player": "p1"})]
    with pytest.raises(ToolError):
        ctx.tool("logout")


def test_a_missing_ctx_method_names_the_ones_that_exist():
    # Given a script's ctx (scripts on prod called ctx.sleep, which does not exist)
    from agent.skills.ctx import Ctx

    ctx = Ctx(SimpleNamespace(), "p1", deadline=time.time() + 10)
    # When it reaches for a method that is not there, Then the error lists the real ones
    with pytest.raises(AttributeError, match=r"ctx has no 'sleep'.*sleep_ticks"):
        ctx.sleep(5)


TWICE = """
NAME = "walk-six"
DESCRIPTION = "Test fixture: walk-three twice, through ctx.skill."
ARGS = {}
TAGS = ["fixture"]
PRECONDITIONS = ""


def run(ctx):
    ctx.skill("walk-three", tiles=3)
    return ctx.skill("walk-three", tiles=3)


def verify(before, after):
    return after["x"] - before["x"] == 6
"""


def test_a_skill_composes_library_skills_through_ctx_skill(world, skills_dir, tmp_path):
    # Given a draft in its own directory that calls a skill only the commons has, twice
    drafts = tmp_path / "drafts"
    drafts.mkdir()
    (drafts / "walk-six.py").write_text(TWICE)
    own = tmp_path / "tim"
    own.mkdir()
    # When it runs from the drafts directory with the library beside it: own, then the commons
    result = run_skill(
        world.url, "comp1", "pw", "walk-six", budget_s=20, skills_dir=drafts, library_dirs=[own, skills_dir]
    )
    # Then ctx.skill found it in the commons, it ran twice inside it, and the composite verifies
    assert result.ok and result.verified, result
    assert (result.before["x"], result.after["x"]) == (3222, 3228)


def test_improving_a_skill_starts_from_its_source_and_last_failure_and_keeps_its_name(world, tmp_path):
    # Given a commons skill whose last run failed
    skills = tmp_path / "skills"
    commons = skills / "commons"
    commons.mkdir(parents=True)
    broken = WALK_THREE.replace('x=obs["x"] + tiles', 'x=obs["x"]')
    (commons / "walk-three.py").write_text(broken)
    reg.record(
        "walk-three",
        {"ok": True, "verified": False, "note": "walked", "error": None},
        author="t",
        skills_dir=commons,
    )
    # When the author is asked to improve it and answers with a fixed module
    llm = FakeLLM([f"```python\n{WALK_THREE}```"])
    out = au.author_skill(
        "walk three tiles east",
        world.url,
        "imp1",
        "pw",
        2,
        llm=llm,
        model="fake",
        allow=["observe", "walk_to", "wait_ticks"],
        runs_dir=tmp_path / "runs",
        root=skills,
        owner="tim",
        budget_s=20,
        improve="walk-three",
    )
    # Then the first prompt carries the old source and its last result, and the fix replaces it where it lives
    # (not a near-duplicate of itself)
    task = llm.seen[0][1]["content"]
    assert "call with ctx.skill" not in task  # walk-three has no verified run yet, so nothing is callable
    assert "Improve the skill walk-three" in task and 'x=obs["x"], y' in task and "verified 0/1" in task
    assert out.skill == "walk-three" and (commons / "walk-three.py").read_text().strip() == WALK_THREE.strip()
    assert reg.load(commons)["walk-three"]["runs"] == 3 and not (skills / "tim").exists()


def test_verify_hint_tells_no_work_from_a_verify_that_checks_the_wrong_thing():
    # Given verify said no: with nothing changed the work did not happen; with changes, verify may be wrong
    assert "did not do the work" in au.verify_hint({"note": "nothing changed"})
    hint = au.verify_hint({"xp": {"Fishing": 40}, "inventory": {"Raw shrimps": 4}})
    assert "verify" in hint and "Raw shrimps" in hint and "exactly" in hint


def test_obs_diff_and_module_checks():
    before = {"x": 1, "y": 2, "z": 0, "skills": {"Fishing": {"xp": 0}}, "inventory": [], "hitpoints": 10}
    after = {
        "x": 1,
        "y": 2,
        "z": 0,
        "skills": {"Fishing": {"xp": 40}},
        "inventory": [{"name": "Raw shrimps", "amount": 4}],
        "hitpoints": 10,
    }
    assert au.obs_diff(before, after) == {"xp": {"Fishing": 40}, "inventory": {"Raw shrimps": 4}}
    assert au.check_module(WALK_THREE) == ("walk-three", None)
    assert au.check_module(WALK_THREE.replace('"walk-three"', '"Walk Three"'))[1].startswith("NAME must")
    assert au.check_module("def run(:")[1].startswith("SyntaxError")
    assert au.extract_module("no code here") is None


def test_author_loop_restores_the_start_state_before_every_run_when_the_world_has_fixtures(world, tmp_path):
    world.fixtures = True
    east = WALK_THREE.replace(
        'return (before["x"], before["y"]) != (after["x"], after["y"])', "return False"
    )  # walks, judged no
    llm = FakeLLM([f"```python\n{east}```", f"```python\n{WALK_THREE}```"])
    out = au.author_skill(
        "walk three tiles east",
        world.url,
        "auth2",
        "pw",
        4,
        llm=llm,
        model="fake",
        allow=["observe", "walk_to", "wait_ticks"],
        runs_dir=tmp_path / "runs",
        root=tmp_path / "skills",
        budget_s=20,
    )
    assert out.skill == "walk-three"
    saves = [a for n, a in world.calls if n == "state_save"]
    loads = [a for n, a in world.calls if n == "state_load"]
    assert len(saves) == 1 and len(loads) == 2 and {a["name"] for a in loads} == {saves[0]["name"]}
    # the first draft walked three tiles east; the second run started from the saved tile again
    second = [
        json.loads(line)
        for line in next((tmp_path / "runs").iterdir()).joinpath("trajectory.jsonl").read_text().splitlines()
    ]
    runs = [e for e in second if e["kind"] == "skill_run"]
    assert runs[1]["result"]["before"]["x"] == 3222


def author(world, tmp_path, answers, iterations=1, **kw):
    """One author session against the fake world with canned answers; returns (Authored, llm, trajectory)."""
    llm = FakeLLM(answers)
    out = au.author_skill(
        "walk east",
        world.url,
        kw.pop("player", "gate1"),
        "pw",
        iterations,
        llm=llm,
        model="fake",
        allow=["observe", "walk_to", "wait_ticks"],
        runs_dir=tmp_path / "runs",
        root=kw.pop("root", tmp_path / "skills"),
        budget_s=20,
        **kw,
    )
    (run_dir,) = (tmp_path / "runs").iterdir()
    steps = [json.loads(line) for line in (run_dir / "trajectory.jsonl").read_text().splitlines()]
    return out, llm, steps


def test_the_gate_does_not_run_a_draft_whose_args_do_not_drive_it(world, tmp_path):
    # Given a draft that walks to a fixed tile (its argument changes nothing)
    baked = WALK_THREE.replace('x=obs["x"] + tiles, y=obs["y"]', "x=3230, y=3222")
    # When it is authored
    out, _llm, steps = author(world, tmp_path, [f"```python\n{baked}```"])
    # Then it never ran, nothing was saved, and the result names the rule
    assert out.skill is None and out.failed == "parameterized" and "tiles" in out.reason
    assert "skill_run" not in [s["kind"] for s in steps] and not (tmp_path / "skills").exists()
    # and a literal destination or no arguments at all are caught too
    literal = WALK_THREE.replace('x=obs["x"] + tiles, y=obs["y"]', 'x=3230, y=obs["y"] + tiles')
    assert "literal x=3230" in library.unparameterized(literal)
    no_args = WALK_THREE.replace('ARGS = {"tiles": "tiles to walk east (default 3)"}', "ARGS = {}")
    assert "ARGS is empty" in library.unparameterized(no_args)
    assert library.unparameterized(WALK_THREE) is None


def test_a_draft_is_kept_only_after_verifying_from_two_different_start_states(world, tmp_path):
    world.fixtures = True
    # Given a draft whose verify holds only from the start tile, one whose verify holds without any work, then a
    # general one
    only_here = WALK_THREE.replace(
        'return (before["x"], before["y"]) != (after["x"], after["y"])', 'return after["x"] < 3226'
    )
    no_work = WALK_THREE.replace(
        'ctx.tool("walk_to", x=obs["x"] + tiles, y=obs["y"])', "ctx.log(tiles)"
    ).replace('return (before["x"], before["y"]) != (after["x"], after["y"])', "return True")
    out, llm, steps = author(
        world, tmp_path, [f"```python\n{d}```" for d in (only_here, no_work, WALK_THREE)], iterations=3
    )
    # Then each verifying draft ran a second time from the state its first run left
    runs = [
        (s["iteration"], s["start"], s["result"]["before"]["x"]) for s in steps if s["kind"] == "skill_run"
    ]
    assert runs == [
        (1, "start", 3222),
        (1, "after the first run", 3225),
        (2, "start", 3222),
        (2, "after the first run", 3222),
        (3, "start", 3222),
        (3, "after the first run", 3225),
    ]
    assert "from the state the first run left" in llm.seen[1][-1]["content"]
    assert "does not measure the goal" in llm.seen[2][-1]["content"]
    # and only the general one was saved, with both runs recorded
    assert out == au.Authored("walk-three")
    assert reg.load(tmp_path / "skills" / "commons")["walk-three"]["verified"] == 2


def test_a_near_duplicate_is_rejected_with_the_skill_to_improve(world, tmp_path):
    # Given a commons that keeps walk-three
    root = tmp_path / "skills"
    (root / "commons").mkdir(parents=True)
    (root / "commons" / "walk-three.py").write_text(WALK_THREE)
    reg.record("walk-three", {"verified": True}, author="t", skills_dir=root / "commons")
    draft = (
        WALK_THREE.replace('"walk-three"', '"walk-east"')
        .replace("Test fixture: walk three tiles east and verify", "Walk tiles east and check")
        .replace('["fixture", "walk"]', '["walk", "movement"]')
    )
    # When a character authors a draft that does the same
    out, llm, steps = author(
        world, tmp_path, [f"```python\n{draft}```"], iterations=3, root=root, owner="tim"
    )
    # Then the session stops at once without running it, and says which skill to improve
    assert out.skill is None and out.failed == "not a duplicate"
    assert "improve='walk-three'" in out.reason and "skill_run" not in [s["kind"] for s in steps]
    assert len(llm.seen) == 1
    # A composite that calls it through ctx.skill builds on it instead
    composite = draft.replace(
        'ctx.tool("walk_to", x=obs["x"] + tiles, y=obs["y"])', 'ctx.skill("walk-three", tiles=tiles)'
    )
    candidates = library.entries(None, root)
    assert library.duplicate_of("walk-east", composite, candidates, 0.3) is None
    assert library.duplicate_of("walk-east", draft, candidates, 0.3)[0]["name"] == "walk-three"


def test_names_resolve_own_then_commons_then_other_characters(tmp_path):
    # Given walk-three in tim's library and in the commons, and sleeper only in wren's
    root = tmp_path / "skills"
    for lib, name, source in [
        ("tim", "walk-three", WALK_THREE),
        ("commons", "walk-three", WALK_THREE),
        ("wren", "sleeper", SLEEPER),
    ]:
        (root / lib).mkdir(parents=True, exist_ok=True)
        (root / lib / f"{name}.py").write_text(source)
        reg.record(name, {"verified": True}, author="t", skills_dir=root / lib)
    # Then tim's own copy shadows the commons, the CLI default is the commons, and wren's is reached only last
    assert library.resolve("walk-three", "tim", root) == root / "tim"
    assert library.resolve("walk-three", None, root) == root / "commons"
    assert library.resolve("sleeper", "tim", root) is None
    assert library.resolve("sleeper", "tim", root, include_others=True) == root / "wren"
    assert [(e["name"], e["library"]) for e in library.search("", "tim", root)] == [
        ("walk-three", "own"),
        ("sleeper", "wren"),
    ]


def test_a_verified_run_by_another_character_or_its_alt_promotes_a_skill_to_the_commons(
    monkeypatch, tmp_path
):
    # Given wren's own skill
    root = tmp_path / "skills"
    (root / "wren").mkdir(parents=True)
    (root / "wren" / "walk-three.py").write_text(WALK_THREE)
    verified = SkillResult(ok=True, verified=True, note="walked")
    monkeypatch.setattr("agent.skills.runner.run_skill", lambda *a, **k: verified)
    handle = SimpleNamespace(
        status=lambda: {"running": False}, result=lambda: verified, stop=lambda: verified
    )
    monkeypatch.setattr("agent.skills.runner.start_skill", lambda *a, **k: handle)

    def skills(owner: str) -> Skills:
        return Skills(
            "http://w/mcp", llm=None, model="m", allow=[], runs_dir=tmp_path, root=root, owner=owner
        )

    # When wren runs it, it stays hers
    skills("wren").run("wren", "pw", "walk-three", {}, 60)
    assert (root / "wren" / "walk-three.py").exists()
    # When tim's alt runs it and it verifies, the run counts as tim's and the skill moves to the commons
    skills("tim").start("tim miner1", "pw", "walk-three", {}, 60).result()
    assert not (root / "wren" / "walk-three.py").exists() and (root / "commons" / "walk-three.py").exists()
    entry = reg.load(root / "commons")["walk-three"]
    assert entry["by_runner"] == {"wren": {"runs": 1, "verified": 1}, "tim": {"runs": 1, "verified": 1}}
    assert entry["promoted"]["from"] == "wren" and entry["promoted"]["by"] == "tim"
    assert "walk-three" not in reg.load(root / "wren")


def test_run_code_runs_a_throwaway_body_against_ctx_and_saves_nothing(world, tmp_path):
    # Given a character with walk-three in the commons
    root = tmp_path / "skills"
    (root / "commons").mkdir(parents=True)
    (root / "commons" / "walk-three.py").write_text(WALK_THREE)
    skills = Skills(world.url, llm=None, model="m", allow=[], runs_dir=tmp_path, root=root, owner="tim")
    # When it runs a script that walks, calls a library skill and returns a note
    script = """
here = ctx.observe(radius=1)
ctx.tool("walk_to", x=here["x"] + 1, y=here["y"])
ctx.skill("walk-three", tiles=2)
return f"at {ctx.observe()['x']}"
"""
    out = skills.run_code("code1", "pw", script, 20)
    # Then it ran out of process with the same ctx and reports the note and what changed; nothing was kept
    assert "returned: at 3225" in out and '"position": [[3222, 3222, 0], [3225, 3222, 0]]' in out
    assert [p.name for p in root.rglob("*.*") if "__pycache__" not in p.parts] == ["walk-three.py"]
    # and a broken script comes back as its error
    assert "ValueError: no such tree" in skills.run_code(
        "code1", "pw", "raise ValueError('no such tree')", 20
    )
    # and chat the script's own tool calls consumed comes back in its result, where the resident's inbox finds it
    world.pending["code1"] = ["PM from Boss: come to the bank"]
    out = skills.run_code("code1", "pw", "ctx.observe()\nreturn 'looked'", 20)
    inbox = Inbox(["boss"], "code1")
    assert [(m.kind, m.sender, m.text) for m in inbox.scan_text(out)] == [("pm", "Boss", "come to the bank")]
    # and a script written as the whole function (what models often send) runs that function, not a no-op
    whole = "def run(ctx):\n    here = ctx.observe(radius=1)\n    return f\"still at {here['x']}\"\n"
    assert "returned: still at 3225" in skills.run_code("code1", "pw", whole, 20)


def test_flat_skills_from_before_namespaces_move_into_the_commons(tmp_path):
    (tmp_path / "chop.py").write_text(WALK_THREE)
    reg.save({"chop": {"runs": 3, "verified": 2}}, tmp_path)
    assert library.migrate_flat(tmp_path) == ["chop"]
    assert (tmp_path / "commons" / "chop.py").exists() and not (tmp_path / "registry.json").exists()
    assert reg.load(tmp_path / "commons")["chop"]["runs"] == 3
    assert library.migrate_flat(tmp_path) == []
