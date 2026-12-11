"""Quest-guide verification: can an agent finish each quest from quest_helper and the wiki alone?

For every quest with a guide, a fresh dev account is set up by the world's `setup` fixture from what quest_helper says
the quest needs: every skill at 99, the required and recommended items in the bank, coins, combat gear and food, the
prerequisite quests done, standing at the guide's first step. The episode's goal is to complete the quest, with
quest_helper as its plan; success is read from the game. Each run is one JSON line in runs/questcheck/<batch>.jsonl:
completed, ticks, tool calls, deaths, model decisions, and on failure the quest_helper step it stalled on, its last
thoughts and tool results. `python -m agent.questcheck [--quests a,b] [--runs 1] [--parallel 5] [--minutes 40]`
"""

from __future__ import annotations

import argparse
import json
import logging
import os
import re
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Any

import httpx

from agent.cfg import cfg_get
from agent.main import fresh_name
from agent.mcp import McpClient, world_settings
from agent.resident.config import world_url

# each quest's reference route: the model-free harness's game ticks for it from the same staged start (A4)
REFERENCES: dict[str, dict[str, Any]] = json.loads((Path(__file__).with_name("references.json")).read_text())[
    "quests"
]
log = logging.getLogger("questcheck")
# worlds with the setup fixture: the bench, and world 8 where new content is tried before prod
WORLDS = {w: world_url(w) for w in ("dev", "beta")}
WORLD = "dev"
THINKING = bool(cfg_get("llm", "thinking"))  # --thinking / --no-thinking: the thinking-on A/B's arms (A3)
OLD_NAMES = {
    "dev": ("scratch", "rs09dev"),
    "beta": ("next", "rs09next"),
}  # the worlds' earlier names, which older runs/ tags carry
WORLD_URL = WORLDS[WORLD]
WIKI_URL = str(cfg_get("worlds", "wiki_url")).rstrip("/")
# 2009's free-to-play quests, run first because most players and guides start there
FREE = {
    "Black Knights' Fortress", "Cook's Assistant", "Demon Slayer", "Doric's Quest", "Dragon Slayer",
    "Ernest the Chicken", "Goblin Diplomacy", "Imp Catcher", "The Knight's Sword", "Pirate's Treasure",
    "Prince Ali Rescue", "The Restless Ghost", "Romeo & Juliet", "Rune Mysteries", "Sheep Shearer",
    "Shield of Arrav", "Vampire Slayer", "Witch's Potion",
}  # fmt: skip
# what the wiki session reported blocked by engine bugs, less what build 38f46b0a6 fixed (Grand Tree,
# Fremennik Trials, and Death Plateau and Recruitment Drive with the input tool): run last and expected to fail
BLOCKED = {"Black Knights' Fortress"}  # the grill room has no way in yet (rs-world-2e)
# state a prerequisite leaves that "done" alone does not: Heroes' Quest's steps follow the Shield of Arrav gang, and the
# Black Arm route is the one verified first (the Phoenix back door does not reach Grip's room yet)
SETUP_ATTRIBUTES = {"Heroes' Quest": {"/save:black-arm-gang": True}}
# a prerequisite outside the quest list, as the varps that say it is done (harness/staging.py's): Enter the Abyss is a
# miniquest, the Zamorak mage's varp; named as a quest, setup refused it and Devious Minds' runs began without it
PREREQUISITE_VARPS = {"Enter the Abyss": {"492": 4}}
TUTORIAL_SKIP_S = 8  # the tutorial skip finishing undid setups made right after a first login (Observatory)
# Tirannwn stays closed (Regicide and Underground Pass are not implemented); the dev-tick timers
# (Ikov's lever, the Lost Tribe trapdoor, Witch's House mouse) wait longer since the presets' wait_scale (356c3fd7e)
BLOCKED |= {"Roving Elves"}
GEAR = [
    "Rune full helm",
    "Rune platebody",
    "Rune platelegs",
    "Rune kiteshield",
    "Rune scimitar",
    "Amulet of power",
]
GOAL = (
    "Complete the quest {quest}. Its current QUEST STEP is shown after every action: do that step, then the next one."
    " You have every skill at 99, coins, gear and food; what the quest needs is with you or in your bank. Do not call"
    " finish until the quest is complete: when something seems impossible, read the step again and try another way."
)


def _items(rows: list[Any]) -> list[dict[str, Any]]:
    out = []
    for r in rows or []:
        name = r.get("item") if isinstance(r, dict) else str(r)
        if name:
            out.append(
                {
                    "item": name,
                    "count": int((r.get("need") or r.get("count") or 1) if isinstance(r, dict) else 1),
                }
            )
    return out


def prerequisites(helper: dict[str, Any]) -> list[str]:
    return [
        q if isinstance(q, str) else str(q.get("quest") or q.get("name"))
        for q in helper.get("requirements", {}).get("quests") or []
    ]


def prerequisite_chain(helper: dict[str, Any], helper_of: Any) -> dict[str, int]:
    """Every quest the guide's prerequisites need in turn, each at its completion stage: Regicide's door refused a
    run whose setup completed Underground Pass but not the quest Underground Pass itself needs."""
    done: dict[str, int] = {}
    todo = prerequisites(helper)
    while todo:
        pre = todo.pop()
        if pre in done:
            continue
        try:
            h = helper_of(pre)
        except Exception:  # noqa: BLE001 - a prerequisite the helper does not know is set to the usual completion stage
            done[pre] = 100
            continue
        done[pre] = int(h.get("completeAt") or 100)
        todo += prerequisites(h)
    return done


def quest_points_needed(helper: dict[str, Any]) -> int:
    """quest_helper's quest-point requirement: {"need": 43, "have": 0, "ok": false}, or a bare number."""
    qp = (helper.get("requirements") or {}).get("questPoints") or 0
    return int(qp.get("need") or 0) if isinstance(qp, dict) else int(qp)


def guide_quest_points(helper: dict[str, Any]) -> int:
    """Quest points from the wiki's guide JSON, until quest_helper passes requirements.questPoints through."""
    slug = str(helper.get("slug") or "").split("/")[-1]
    try:
        guide = httpx.get(f"{WIKI_URL}/api/guide/{slug}", timeout=10).json()
        return int((guide.get("requirements") or {}).get("questPoints") or 0)
    except (httpx.HTTPError, ValueError, AttributeError):
        return 0


NO_ITEM = re.compile(r'no item named "([^"]+)"')
NO_QUEST = re.compile(r"error: (.+?) isn't implemented in this world")


def apply_setup(mcp: Any, player: str, args: dict[str, Any]) -> tuple[str, list[str]]:
    """setup, leaving out any item the world does not know by that name: one misnamed item in a guide aborted the
    whole setup (no stats, items or prerequisites) for seven runs. Returns the result and the names dropped."""
    dropped: list[str] = []
    for _ in range(10):
        result = str(mcp.call("setup", {"player": player, **args}))
        if result.startswith(
            "error: no inventory room"
        ):  # wearing the gear goes through the inventory: carry less
            # (every carried item is banked too; Rag and Bone Man's setup failed on this three times)
            carried = [i for i in args.get("inventory", []) if i["item"] not in ("Coins", "Lobster")]
            if not carried:
                return result, dropped
            dropped.append(f"carried {carried[-1]['item']}")
            args["inventory"] = [i for i in args["inventory"] if i is not carried[-1]]
            continue
        quest = NO_QUEST.search(result) if result.startswith("error") else None
        if quest:  # a prerequisite this world has not implemented (Recipe for Disaster's Biohazard)
            dropped.append(quest[1])
            args["quests"] = {q: v for q, v in args.get("quests", {}).items() if q != quest[1]}
            continue
        bad = NO_ITEM.search(result) if result.startswith("error") else None
        if not bad:
            return result, dropped
        dropped.append(bad[1])
        for key in ("bank", "inventory", "equipment"):
            args[key] = [i for i in args.get(key, []) if i.get("item") != bad[1]]
    return result, dropped


INVENTORY_SLOTS = 28
FOOD = 8  # lobsters carried
FREE_SLOTS = 6  # left empty for what the quest hands out (Zogre's backpack found a full inventory)


def setup_args(helper: dict[str, Any], skills: list[str], done_stages: dict[str, int]) -> dict[str, Any]:
    """What `setup` gets for this quest's run: maxed, the guide's items banked, prerequisites done, at its first step."""
    req = helper.get("requirements") or {}
    bank = _items(req.get("items")) + _items(req.get("recommended")) + [{"item": "Coins", "count": 5_000_000}]
    inventory = [{"item": "Coins", "count": 200_000}, {"item": "Lobster", "count": FOOD}]
    free = INVENTORY_SLOTS - 1 - FOOD - FREE_SLOTS
    for item in _items(
        req.get("items")
    ):  # carried as a prepared player would (Underground Pass: 33 of 90 minutes
        # went on a bank trip); each one also stays in the bank. Every unit counts as a slot, so stacks are safe
        if item["count"] <= free:
            inventory.append(dict(item))
            free -= item["count"]
    args: dict[str, Any] = {
        "stats": {s: 99 for s in skills},
        "bank": bank,
        "inventory": inventory,
        "equipment": [{"item": g, "count": 1} for g in GEAR],
        "quests": {q: v for q, v in done_stages.items() if q not in PREREQUISITE_VARPS},
    }
    varps = {k: v for q in done_stages if q in PREREQUISITE_VARPS for k, v in PREREQUISITE_VARPS[q].items()}
    if varps:
        args["varps"] = varps
    target = (helper.get("step") or {}).get("target") or {}
    if target.get("x") is not None:
        args.update(x=target["x"], y=target["y"], z=target.get("z", 0))
    return args


def fill_quest_points(
    quest: str, done: dict[str, int], others: list[dict[str, Any]], need: int, points_of: Any
) -> dict[str, int]:
    """Complete other quests (never the one under test) until the quest points reach `need`; points_of(done) asks
    the world what a set of finished quests is worth."""
    done = dict(done)
    for q in others:
        if points_of(done) >= need:
            break
        if q["quest"] != quest and q["quest"] not in done:
            done[q["quest"]] = int(q.get("completeAt") or 100)
    return done


def order(names: list[str], blocked: set[str] = BLOCKED) -> tuple[list[str], list[str]]:
    """Free-to-play first, then members, alphabetical within each; quests blocked by engine bugs apart."""
    runnable = sorted((n for n in names if n not in blocked), key=lambda n: (n not in FREE, n))
    return runnable, sorted(n for n in names if n in blocked)


def digest(run_dir: Path) -> dict[str, Any]:
    """How a run went, from its trajectory: where quest_helper last put it, deaths, calls, last words."""
    path = run_dir / "trajectory.jsonl"
    events = [json.loads(line) for line in path.read_text().splitlines()] if path.exists() else []
    tools = [e for e in events if e.get("kind") == "tool"]
    stalled = None
    for e in tools:
        if e.get("name") == "quest_helper":
            try:
                r = json.loads(e.get("result") or "{}")
            except ValueError:
                continue
            step = r.get("step") or {}
            if step:
                stalled = {
                    "id": step.get("id"),
                    "n": step.get("n"),
                    "of": step.get("of"),
                    "stage": r.get("stage"),
                    "text": step.get("text"),
                }
    deaths = sum("you are dead" in str(e.get("result", "")).lower() for e in tools)
    return {
        "stalled_at": stalled,
        "deaths": deaths,
        "tool_calls": len(tools),
        "decisions": sum(1 for e in events if e.get("kind") == "llm"),
        "seconds": round(events[-1]["t"] - events[0]["t"], 1) if events else 0,
        "last_thoughts": [
            str(e.get("content"))[:200] for e in events if e.get("kind") == "llm" and e.get("content")
        ][-3:],
        "last_results": [
            f"{e.get('name')} {json.dumps(e.get('args') or {})[:120]} -> {str(e.get('result'))[:240]}"
            for e in tools[-5:]
        ],
    }


def yardsticks(ref: dict[str, Any] | None, ticks: int) -> dict[str, Any]:
    """The planning eval's measures (A4) for a run of a reference quest, ticks 0 for a run that did not complete: the
    scripted route's game ticks (ref_ticks) and the efficiency, those over this run's; the planner's optimum from the
    same start (optimum_ticks, agent.planner.build) and the gap, this run's ticks over the optimum."""
    if not ref:
        return {}
    out: dict[str, Any] = {"ref_ticks": ref["ticks"]}
    if ref.get("optimum_ticks"):
        out["optimum_ticks"] = ref["optimum_ticks"]
    if ticks:
        out["efficiency"] = round(ref["ticks"] / ticks, 3)
        if ref.get("optimum_ticks"):
            out["gap"] = round(ticks / ref["optimum_ticks"], 3)
    return out


def await_world(mcp: McpClient, seconds: float = 600) -> None:
    """Dev restarts for other sessions' batches; wait until it answers again rather than lose the run."""
    deadline = time.time() + seconds
    while True:
        try:
            mcp.list_tools()
            return
        except Exception:
            if time.time() > deadline:
                raise
            time.sleep(15)


def continue_targets(rows: list[dict[str, Any]], world: str) -> dict[str, dict[str, Any]]:
    """For each quest not yet verified clean, the run on this world that got furthest without finishing: its character
    keeps the stage, bag, position and quest flags, so the next run picks up there instead of starting over.
    Runs whose setup failed are left out."""
    verified = {r["quest"] for r in rows if r.get("completed") and not r.get("from_stage")}
    best: dict[str, dict[str, Any]] = {}
    for r in rows:
        if r.get("completed") or r["quest"] in verified or not r.get("player"):
            continue
        run = str(r.get("run") or "")
        if r.get("setup") != "ok" or not any(f"-{w}-" in run for w in (world, *OLD_NAMES.get(world, ()))):
            continue
        if isinstance(r.get("stage"), int) and r["stage"] >= int(best.get(r["quest"], {}).get("stage") or -1):
            best[r["quest"]] = r
    return best


def resume_stages(rows: list[dict[str, Any]]) -> dict[str, int]:
    """For each quest no clean run has completed, the furthest stage any run reached: where --resume starts it. A
    finish from a resumed start proves the rest of the quest passable, not the whole quest."""
    verified = {r["quest"] for r in rows if r.get("completed") and not r.get("from_stage")}
    stages: dict[str, int] = {}
    for r in rows:
        stage = r.get("stage")
        if r["quest"] not in verified and isinstance(stage, int) and 0 < stage < 100:
            stages[r["quest"]] = max(stage, stages.get(r["quest"], 0))
    return stages


# the model server's --max-num-seqs: more agents only queue, slowing every decision (18 ran at 13 s each)
MAX_AGENTS = cfg_get("llm", "max_concurrency", 8)


def agents_running() -> int:
    """Episodes running on this machine right now, from every quest-check batch."""
    out = subprocess.run(
        ["pgrep", "-f", "agent.main --goal-text"], check=False, capture_output=True, text=True
    ).stdout
    return len(out.split())


def wait_for_slot() -> None:
    """Hold a run until fewer than MAX_AGENTS episodes are running, across all batches."""
    while agents_running() >= MAX_AGENTS:
        time.sleep(30)


def safe_one(
    quest: str, minutes: float, out: Path, from_stage: int | None = None, prior: dict[str, Any] | None = None
) -> dict[str, Any]:
    """One run; whatever goes wrong is that run's failed row, never the end of the pass (a dev restart once took
    down a whole pass after seven quests)."""
    try:
        return one(quest, minutes, out, from_stage, prior)
    except Exception as e:  # noqa: BLE001
        row = {
            "quest": quest,
            "completed": False,
            "state": "error",
            "crash": f"{type(e).__name__}: {e}"[:300],
        }
        with out.open("a") as f:
            f.write(json.dumps(row) + "\n")
        log.warning("%s: run failed: %s", quest, row["crash"])
        return row


def one(
    quest: str, minutes: float, out: Path, from_stage: int | None = None, prior: dict[str, Any] | None = None
) -> dict[str, Any]:
    wait_for_slot()
    mcp = McpClient(WORLD_URL, cfg_get("mcp", "timeout_s", 180))
    await_world(mcp)
    password = cfg_get("episode", "player_password")
    if prior:  # carry on with the character an earlier run left mid-quest: nothing is set up again
        return run_episode(
            mcp, quest, minutes, out, prior["player"], password, int(prior.get("stage") or 0), prior
        )
    player = fresh_name("q")
    mcp.call("login", {"username": player, "password": password})
    time.sleep(TUTORIAL_SKIP_S)  # a new account is moved to Lumbridge a few seconds after its first login
    skills = list((mcp.call_json("observe", {"player": player, "radius": 0}).get("skills") or {}).keys())
    helper = mcp.call_json("quest_helper", {"player": player, "quest": quest})
    done = prerequisite_chain(helper, lambda q: mcp.call_json("quest_helper", {"player": player, "quest": q}))
    need = quest_points_needed(helper) or guide_quest_points(helper)
    if need:  # Dragon Slayer's Guildmaster talks only to players with 32 quest points
        listing = [q for q in mcp.call_json("quests", {"player": player})["quests"] if q.get("implemented")]
        others = [{"quest": q["quest"], "completeAt": q.get("completeAt") or 100} for q in listing]

        def points_of(d: dict[str, int]) -> int:
            mcp.call("setup", {"player": player, "quests": d})
            return int(mcp.call_json("quests", {"player": player}).get("questPoints") or 0)

        done = fill_quest_points(quest, done, others, need, points_of)
    if from_stage:  # resume: the quest at that stage
        done[quest] = from_stage
    args = setup_args(helper, skills, done)
    if quest in SETUP_ATTRIBUTES:
        args["attributes"] = SETUP_ATTRIBUTES[quest]
    if (
        from_stage
    ):  # the first step's tile means nothing mid-quest, and a step's own target can be an NPC's tile
        # inside a cell (Dragon Slayer's Wormbrain trapped a run in Port Sarim jail): start at home and travel
        for k in ("x", "y", "z"):
            args.pop(k, None)
    setup, dropped = apply_setup(mcp, player, args)
    mcp.call("logout", {"player": player})
    return run_episode(mcp, quest, minutes, out, player, password, from_stage, None, setup, dropped)


def latest_run_dir(runs: Path, player: str, tag: str) -> Path | None:
    """This player's newest run directory for the quest: a continued run shares its character with earlier ones."""
    return max(runs.glob(f"*-{player}-*{tag}"), default=None)


def run_episode(
    mcp: McpClient,
    quest: str,
    minutes: float,
    out: Path,
    player: str,
    password: str,
    from_stage: int | None,
    prior: dict[str, Any] | None,
    setup: str = "ok",
    dropped: list[str] | None = None,
) -> dict[str, Any]:
    """Play the quest on this character and write its row. With `prior`, the run carries on an earlier one: the goal
    says where that one stopped and what it last thought."""
    dropped = dropped or []
    mcp.call("login", {"username": player, "password": password})
    helper = mcp.call_json("quest_helper", {"player": player, "quest": quest})
    mcp.call("logout", {"player": player})
    goal = GOAL.format(quest=quest)
    if prior:
        goal += (
            f" You are carrying on an earlier attempt with this same character, which reached stage {prior.get('stage')}"
            f" and stopped while thinking: {' / '.join(str(t)[:200] for t in (prior.get('last_thoughts') or [])[-3:])}."
            " Look at where you are and what you carry, then follow the shown step."
        )
    tag = f"-quest-{helper.get('slug', quest).split('/')[-1]}"
    t0 = time.time()
    cmd = [sys.executable, "-m", "agent.main", "--goal-text", goal, "--player", player]
    cmd += ["--quest", quest, "--thinking" if THINKING else "--no-thinking"]
    # the time budget is the limit: 500 steps cut a 300-minute Underground Pass run at 108 minutes
    cmd += [
        "--max-seconds",
        str(minutes * 60),
        "--max-steps",
        str(max(500, int(minutes * 10))),
        f"--tag={tag}",
    ]
    # the helper alone, as a new player with RuneLite's quest helper: the wiki's 2009 articles sent runs the wrong way
    # (Fenkenstrain's key "from its collar", Death Plateau's stale amount box)
    env = {**os.environ, "WORLD": WORLD, "OSRS_MCP_URL": WORLD_URL, "OSRS_TOOLS_DROP": "wiki"}
    done_proc = subprocess.run(cmd, env=env, capture_output=True, text=True, check=False)
    run_dir = latest_run_dir(Path(cfg_get("episode", "runs_dir")), player, tag)
    state, stage, unscored = "unknown", None, None
    try:
        await_world(mcp)
        login = mcp.call("login", {"username": player, "password": password})
        if login.startswith(
            "error"
        ):  # the episode's own session may still hold the account: end it and log in again
            mcp.call("logout", {"player": player})
            login = mcp.call("login", {"username": player, "password": password})
        if login.startswith("error"):
            raise RuntimeError(f"login: {login[:200]}")
        after = mcp.call_json("quest_helper", {"player": player, "quest": quest})
        state, stage = after.get("state"), after.get("stage")
        mcp.call("logout", {"player": player})
    except Exception as e:  # noqa: BLE001
        unscored = str(e)[:300]
        log.warning("%s: could not read the quest state: %s", player, e)
    world = world_settings(mcp) or {}
    facts = digest(run_dir) if run_dir else {}
    tick_s = (world.get("tick_ms") or 100) / 1000
    row = {
        "quest": quest,
        "completed": state
        == "done",  # an unscored run (its state unread) counts as not completed, and says why
        "state": state,
        "unscored": unscored,
        "stage": stage,
        "player": player,
        "minutes": round((time.time() - t0) / 60, 1),
        "ticks": round(facts.get("seconds", 0) / tick_s),
        "helper": helper.get("helper") or ("verified" if helper.get("verified") else None),
        "setup": setup[:200] if setup.startswith("error") else "ok",
        "setup_dropped": dropped,
        "exit": done_proc.returncode,
        "crash": done_proc.stderr.strip().splitlines()[-1][:300]
        if done_proc.returncode and done_proc.stderr.strip()
        else None,
        "run": run_dir.name if run_dir else None,
        "build": world.get("build"),
        "from_stage": from_stage,
        "thinking": THINKING,  # the A/B's arm (A3): reasoning on or off for every decision of the run
        "continued_from": prior.get("run") if prior else None,
        "preset": world.get("preset"),
        "dials": world.get("dials"),
        **facts,
    }
    row.update(yardsticks(REFERENCES.get(quest), row["ticks"] if row["completed"] else 0))
    if row["completed"]:  # the details only matter for a run that did not finish
        row.pop("last_thoughts", None)
        row.pop("last_results", None)
    with out.open("a") as f:
        f.write(json.dumps(row) + "\n")
    log.info(
        "%s: %s (%s, stage %s) in %s min",
        quest,
        "DONE" if row["completed"] else "not done",
        state,
        stage,
        row["minutes"],
    )
    return row


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--quests", default="", help="comma-separated names; default every quest with a helper"
    )
    parser.add_argument("--runs", type=int, default=1, help="runs per quest")
    parser.add_argument("--parallel", type=int, default=5)
    parser.add_argument("--minutes", type=float, default=40)
    parser.add_argument("--include-blocked", action="store_true")
    parser.add_argument(
        "--skip-done", action="store_true", help="leave out quests an earlier batch completed"
    )
    parser.add_argument("--pause-residents", action=argparse.BooleanOptionalAction, default=None)
    parser.add_argument("--world", choices=sorted(WORLDS), default="dev")
    parser.add_argument(
        "--resume", action="store_true", help="start each quest at the furthest stage a run reached"
    )
    parser.add_argument(
        "--continue",
        dest="carry_on",
        action="store_true",
        help="carry on with the character of the furthest unfinished run, as it was left (bag, spot, quest state)",
    )
    parser.add_argument(
        "--thinking",
        action=argparse.BooleanOptionalAction,
        default=None,
        help="every run's model reasons first, or not (the A/B: one batch each, the same quests and runs)",
    )
    args = parser.parse_args()
    global WORLD, WORLD_URL, THINKING
    WORLD, WORLD_URL = args.world, WORLDS[args.world]
    if args.thinking is not None:
        THINKING = args.thinking
    if (
        args.pause_residents is None
    ):  # prod residents share the model server with the bench's runs, not world 8's
        args.pause_residents = WORLD == "dev"
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    for noisy in ("httpx", "httpcore"):
        logging.getLogger(noisy).setLevel(logging.WARNING)
    if args.skip_done:  # quests an earlier batch already saw an agent complete
        done_before = set()
        for f in (Path(cfg_get("episode", "runs_dir")) / "questcheck").glob("*.jsonl"):
            done_before |= {
                r["quest"]
                for r in map(json.loads, f.read_text().splitlines())
                if r.get("completed") and not r.get("from_stage")  # only a clean run verifies
            }
    else:
        done_before = set()
    if args.quests:
        names = [q.strip() for q in args.quests.split(",") if q.strip()]
    else:
        mcp = McpClient(WORLD_URL, 60)
        probe = fresh_name("q")
        mcp.call("login", {"username": probe, "password": cfg_get("episode", "player_password")})
        names = [q["quest"] for q in mcp.call_json("quests", {"player": probe})["quests"] if q.get("helper")]
        mcp.call("logout", {"player": probe})
    starts: dict[str, int] = {}
    priors: dict[str, dict[str, Any]] = {}
    if args.carry_on:  # the character an earlier run left mid-quest plays on from there
        history = [
            json.loads(line)
            for f in (Path(cfg_get("episode", "runs_dir")) / "questcheck").glob("*.jsonl")
            for line in f.read_text().splitlines()
        ]
        priors = continue_targets(history, WORLD)
        names = [n for n in names if n in priors]
        starts = {q: int(r.get("stage") or 0) or 1 for q, r in priors.items()}
    if args.resume:  # iterate from where earlier runs stalled; a clean run from the start is what verifies
        history = [
            json.loads(line)
            for f in (Path(cfg_get("episode", "runs_dir")) / "questcheck").glob("*.jsonl")
            for line in f.read_text().splitlines()
        ]
        starts = resume_stages(history)
    runnable, blocked = order([n for n in names if n not in done_before])
    jobs = [q for q in runnable + (blocked if args.include_blocked else []) for _ in range(args.runs)]
    out = Path(cfg_get("episode", "runs_dir")) / "questcheck" / f"{time.strftime('%Y%m%d-%H%M%S')}.jsonl"
    out.parent.mkdir(parents=True, exist_ok=True)
    log.info("%d runs (%d quests, %d blocked set aside) into %s", len(jobs), len(runnable), len(blocked), out)
    from agent.resident.bench import residents

    if args.pause_residents:
        residents("stop")
    try:
        with ThreadPoolExecutor(args.parallel) as pool:
            rows = list(
                pool.map(lambda q: safe_one(q, args.minutes, out, starts.get(q), priors.get(q)), jobs)
            )
    finally:
        if args.pause_residents:
            residents("start")
    done = sorted({r["quest"] for r in rows if r["completed"]})
    print(f"{len(done)} of {len(set(jobs))} quests completed at least once: {', '.join(done)}")
    unscored = [r for r in rows if r.get("unscored")]
    if unscored:  # counted as not completed above, and named: a failure to read is not a result (P2)
        print(
            f"{len(unscored)} runs unscored (state unread), counted as failures: "
            + "; ".join(f"{r['quest']} ({r['unscored'][:80]})" for r in unscored)
        )


if __name__ == "__main__":
    main()
