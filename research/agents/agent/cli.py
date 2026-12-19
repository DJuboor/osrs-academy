"""osrs-agent: AIs play your osrs-academy characters, with whatever model you have.

  osrs-agent "<goal>" --as <character>       start an agent on that character (made when new); --new-alt: on a new one
      --agent <name>                         which of your agents plays it (default: one named after the character)
      --loop code                            the coding style: it writes a skill, runs it, verifies it, iterates
      --world express|normal|quest|beta|<url>   (default express)
      --model <OpenAI-compatible url>|claude    (default: found: a local server, ANTHROPIC_API_KEY, OPENAI_API_KEY,
                                                 the claude CLI)
  osrs-agent                                 your agents and what each plays, on every machine; and your co-pilot
  osrs-agent crew [crew.yaml]                start your crew: each agent with its persona and its characters
  osrs-agent watch <character> [...]         a game-client window watching each, and their stream here
  osrs-agent say <character> "<message>"     tell it something, as its player (wherever it runs)
  osrs-agent stop|pause|resume <character>   stop, pause or resume it (wherever it runs); `stop` alone: this machine's
  osrs-agent copilot [stop]                  this machine serves your /copilot requests in the game with its model
  osrs-agent login [--world W] [--account A] sign this machine in only

This machine signs in once (the device flow: approve it in the game client's Co-pilot tab, Connect, or on the page it
prints). Each agent plays with a token of its own, only its own characters: those it made and those you hand it (the
AI Spectator's board: Hand over). The world is the hub: any of your machines lists, watches, tells and stops any agent.
Everything of yours (the sign-in, the crew, characters' notes, skills, runs) is under ~/.config/osrs-academy/agents
(OSRS_AGENT_HOME).
"""

from __future__ import annotations

import argparse
import difflib
import json
import logging
import os
import platform
import re
import shlex
import shutil
import signal
import subprocess
import sys
import tempfile
import threading
import time
from pathlib import Path
from typing import Any

import httpx
import yaml

from agent import auth, drivers, supervisor
from agent import mcp as mcp_module
from agent.hub import Beat, Hub
from agent.mcp import PLAYER_TOKEN_ENV, PLAYER_WORLD_ENV, McpClient, McpError

PUBLIC = "https://play.osrs-academy.org/mcp"  # one endpoint plays every world of the group (name@world)
WORLDS = ("express", "normal", "quest", "beta")
COMMANDS = ("watch", "say", "stop", "pause", "resume", "crew", "login", "copilot", "help")
HIDDEN = ("run", "serve-copilot")
DEFAULT_PERSONA = (
    "A player's own AI, playing their character for them: steady, helpful, says what it is doing."
)
HERE = Path(__file__).resolve().parent
# what ships with the package (inside it in a wheel, beside it in a clone): the agents' settings, the examples
CONFIGS = (HERE.parent / "config.yaml", HERE / "config.yaml")
EXAMPLES = next(
    (d for d in (HERE.parent / "examples", HERE / "examples") if d.is_dir()), HERE.parent / "examples"
)
CMD = os.environ.get(
    "OSRS_AGENT_CMD", "osrs-agent"
)  # how the person typed it (`just agent` sets "just agent")
STATES = {"acting": "running", "waiting": "waiting", "controlled": "paused", "offline": "stopped"}
BEAT: Beat | None = None  # a run's beat: what it says goes to the world's stream too


def copilot_cmd() -> str:
    return "just copilot" if CMD.startswith("just") else f"{CMD} copilot"


def say(line: str) -> None:
    print(line, flush=True)
    if BEAT is not None:
        BEAT.add(line)


def _brief(value: Any, limit: int = 110) -> str:
    text = value if isinstance(value, str) else json.dumps(value)
    text = " ".join((text or "").split())
    return text if len(text) <= limit else text[: limit - 3] + "..."


def world_url(world: str) -> tuple[str, str | None]:
    """(MCP url, world key) for --world: a named world of the public group, or a URL of a world of your own."""
    if world in WORLDS:
        return PUBLIC, world
    if world.startswith(("http://", "https://")):
        return (world if world.rstrip("/").endswith("/mcp") else world.rstrip("/") + "/mcp"), None
    raise SystemExit(f"--world: one of {', '.join(WORLDS)} or a URL, not {world!r}")


def world_info(url: str) -> dict[str, Any]:
    """The world's public settings (its id and tick), asked without a credential."""
    body = {
        "jsonrpc": "2.0",
        "id": 1,
        "method": "tools/call",
        "params": {"name": "world_info", "arguments": {}},
    }
    try:
        r = httpx.post(url, json=body, headers={"Accept": "application/json, text/event-stream"}, timeout=20)
        return json.loads(r.json()["result"]["content"][0]["text"])
    except (httpx.HTTPError, ValueError, KeyError, IndexError):
        return {}


def account_of(mcp: McpClient) -> str:
    """The token's account, as the world's MCP greeting names it."""
    hello = mcp._rpc("initialize", {"protocolVersion": "2025-06-18", "capabilities": {}})
    found = re.search(r"the account ([^:]+):", hello.get("instructions", ""))
    return found[1].strip() if found else ""


def world_key(url: str, key: str | None, mcp: McpClient) -> str:
    """A world of your own: its key from its characters' world list, else its id."""
    if key:
        return key
    worlds = mcp.call_json("characters", {}).get("worlds") or []
    return worlds[0] if len(worlds) == 1 else str(world_info(url).get("world_id", ""))


def agent_name(raw: str) -> str:
    """An agent's name as the world keeps it: lower case, a space as a dash."""
    return raw.strip().lower().replace(" ", "-")


def choose_character(
    mcp: McpClient, key: str, account: str, agent: str, want: str | None, new_alt: bool
) -> str:
    """The character agent [agent] plays on world [key] (its token lists only its own): --as (made when new, then its), a
    new alt, or its first there (a new alt when it has none)."""
    chars = mcp.call_json("characters", {}).get("characters") or []
    here = [c["name"].replace("_", " ") for c in chars if c.get("world") == key]
    if want:
        name = want.split("@")[0].strip().lower()
        if name in here:
            return name
        return make(mcp, key, name, agent)
    if here and not new_alt:
        return here[0]
    stem = (account or "alt")[:9].strip()
    for n in range(1, 100):
        name = f"{stem} {n}"
        if name in here:
            continue
        made = mcp.call("create_character", {"world": key, "name": name})
        if not made.startswith("error:"):
            return name
        if "taken" not in made and "already" not in made:
            raise SystemExit(f"could not make a new character: {made[7:].strip()}")
    raise SystemExit("could not find a free name for a new character")


def make(mcp: McpClient, key: str, name: str, agent: str) -> str:
    """[name]@[key] made by [agent] (its own from now on); the player's own is handed over first, in the game."""
    made = mcp.call("create_character", {"world": key, "name": name})
    if not made.startswith("error:"):
        return name
    why = made[7:].strip()
    if "already" in why or "taken" in why:
        raise SystemExit(
            f"{name}@{key} is not agent {agent}'s: if it is yours, hand it over first (in the game: the AI Spectator's"
            f" board, Hand over; or /agents give {name.replace(' ', '_')}@{key} {agent})"
        )
    raise SystemExit(f"could not make {name}: {why}")


def agent_dir(character: str) -> Path:
    """name@world's own folder: its notes, goal tree and status (the resident's), its log, its inbox."""
    return auth.home() / "characters" / character


def manager(world: str, sign_in: bool = True) -> tuple[str, str | None, Hub]:
    """(url, world key, hub) for --world, with this machine's sign-in (made now when [sign_in])."""
    url, key = world_url(world)
    return url, key, Hub(url, auth.token_for(url, sign_in=sign_in))


def renewer(url: str, agent: str) -> Any:
    """A refused agent token's renewal: a new one, minted with this machine's sign-in."""
    return lambda: Hub(url, auth.token_for(url, sign_in=False)).agent_token(agent)


# -- starting one (the supervisor runs it) ----------------------------------------------------------------------
def start(args: argparse.Namespace) -> str:
    """Resolve the world, the model, the agent and its character here (so mistakes show at once), then hand the run
    to the supervisor with the run's own agent token; returns name@world."""
    driver = drivers.detect(args.model)
    if driver is None:
        raise SystemExit(drivers.NONE_FOUND)
    url, key, hub = manager(args.world)
    # the agent: named, else after its character (--as), else "alts" for a new alt, else "main"
    agent = agent_name(
        args.agent or (args.as_.split("@")[0] if args.as_ else "alts" if args.new_alt else "main")
    )
    running = {
        a["name"].split("@")[0].replace(" ", "_")
        for a in (supervisor.request({"cmd": "list"}) or {"agents": []})["agents"]
        if a["state"] == "running"
    }
    if args.as_ and args.as_.split("@")[0].strip().lower().replace(" ", "_") in running:
        raise SystemExit(f"{args.as_} already has an agent on this machine: `{CMD} stop {args.as_}` first")
    token = hub.agent_token(agent)  # one a run: an agent holds three at once, a fourth ends its oldest
    mcp = McpClient(url, 180, token=token)
    key = world_key(url, key, mcp)
    name = choose_character(mcp, key, account_of(mcp), agent, args.as_, args.new_alt)
    alts_of(args.alts, name)  # a name or role that cannot make alts shows here, not in the background
    character = f"{name}@{key}"
    argv = [sys.executable, "-m", "agent.cli", "run", args.goal, "--world", args.world, "--as", name]
    argv += ["--agent", agent, "--loop", args.loop]
    argv += ["--model", "claude" if driver.kind == "claude" else driver.url]
    if args.compact is not None:
        argv += ["--compact" if args.compact else "--no-compact"]
    for flag in ("persona", "traits", "alts"):
        if getattr(args, flag):
            argv += [f"--{flag}", getattr(args, flag)]
    if args.steps:
        argv += ["--steps", str(args.steps)]
    # the run plays with this token, its own (an agent holds three at once: one a run)
    env = {k: v for k, v in os.environ.items() if k not in (PLAYER_TOKEN_ENV, PLAYER_WORLD_ENV)}
    env[PLAYER_TOKEN_ENV] = token
    env.update({"OSRS_LLM_MODEL": driver.model} if driver.model else {})
    (agent_dir(character) / "inbox.jsonl").unlink(
        missing_ok=True
    )  # what was said to an earlier run is not for this one
    reply = supervisor.request(
        {
            "cmd": "start",
            "name": character,
            "argv": argv,
            "env": env,
            "log": str(agent_dir(character) / "agent.log"),
        },
        start=True,
    )
    if reply and reply.get("error"):
        raise SystemExit(reply["error"])
    say(f"{character}: started as agent {agent} ({driver.describe()}, {args.loop} loop)")
    arg = shlex.quote(name)
    say(f"  {CMD} watch {arg}    follow it;  {CMD} stop {arg}    stop it")
    return character


# -- running one (in the supervisor's child process) ------------------------------------------------------------
class Progress:
    """What a running agent says of itself: <dir>/agent.json, and its beat (the world's list), its XP an hour from the
    game's own numbers."""

    def __init__(self, folder: Path, **fields: Any) -> None:
        self.path = folder / "agent.json"
        self.data: dict[str, Any] = {**fields, "started": time.time(), "decisions": 0, "pid": os.getpid()}
        self.write()

    def xph(self) -> int:
        hours = (self.data.get("t", 0) - self.data["started"]) / 3600
        return (
            int((self.data.get("xp", 0) - self.data.get("xp0", 0)) / hours)
            if "xp0" in self.data and hours > 0.01
            else 0
        )

    def write(self, **fields: Any) -> None:
        self.data.update(fields, t=time.time())
        self.path.write_text(json.dumps(self.data))
        if BEAT is not None:
            state = self.data.get(
                "state", "running"
            )  # only the run's end (Beat.end) says stopped: the world then forgets it
            BEAT.body.update(state="stopping" if state == "stopped" else state, xph=self.xph())

    def observed(self, obs: dict[str, Any]) -> None:
        skills = obs.get("skills") or {}
        if skills:
            xp = sum(int(s.get("xp") or 0) for s in skills.values())
            self.data.setdefault("xp0", xp)
            self.write(xp=xp)


def inbox_lines(folder: Path, seen: int) -> tuple[list[str], int]:
    """What its player said since line `seen` (the beat writes it here)."""
    path = folder / "inbox.jsonl"
    lines = path.read_text().splitlines() if path.is_file() else []
    return [json.loads(ln)["text"] for ln in lines[seen:]], len(lines)


def to_inbox(folder: Path, text: str) -> None:
    with (folder / "inbox.jsonl").open("a") as f:
        f.write(json.dumps({"t": time.time(), "text": text}) + "\n")


def run(args: argparse.Namespace) -> None:
    global BEAT
    url, key = world_url(args.world)
    token = os.environ.get(PLAYER_TOKEN_ENV) or Hub(url, auth.token_for(url, sign_in=False)).agent_token(
        args.agent
    )
    mcp = McpClient(url, 180, token=token)
    mcp_module.RENEW = renewer(url, args.agent)  # a refused token is replaced, not fatal

    def renew() -> None:
        mcp.token = os.environ[PLAYER_TOKEN_ENV] = mcp_module.RENEW()

    key = world_key(url, key, mcp)
    mcp.world = os.environ[PLAYER_WORLD_ENV] = key
    os.environ[PLAYER_TOKEN_ENV] = token
    driver = drivers.detect(args.model)
    if driver is None:
        raise SystemExit(drivers.NONE_FOUND)
    account = account_of(mcp)
    name = args.as_
    mcp.me = os.environ[mcp_module.PLAYER_CHARACTER_ENV] = (
        name  # every call without a character is this run's own
    )
    folder = agent_dir(f"{name}@{key}")
    folder.mkdir(parents=True, exist_ok=True)
    BEAT = Beat(
        auth.origin(url),
        lambda: mcp.token or token,
        {
            "character": f"{name}@{key}",
            "goal": args.goal,
            "model": driver.model or "Claude Code",
            "state": "starting",
        },
        on_stop=lambda: os.kill(os.getpid(), signal.SIGTERM),  # its player stopped it, from wherever
        on_message=lambda text: to_inbox(folder, text),
        renew=renew,
    )
    BEAT.start()
    progress = Progress(folder, goal=args.goal, model=driver.describe(), loop=args.loop, state="starting")
    say(f"{name}@{key}: {args.goal!r}; agent {args.agent}; model {driver.describe()}; {args.loop} loop")
    try:
        if driver.kind == "claude" and args.loop == "think":
            play_claude(args, url, f"{name}@{key}", mcp.token or token, progress)
        elif args.loop == "code":
            progress.write(state="running")
            play_code(args, url, key, name, driver)
        else:
            play_think(args, url, key, name, account, driver, folder, progress)
    finally:
        progress.write(state="stopped")
        BEAT.end()


def play_think(
    args: argparse.Namespace,
    url: str,
    key: str,
    name: str,
    account: str,
    driver: drivers.Driver,
    folder: Path,
    progress: Progress,
) -> None:
    """The residents' thinking loop (agent/resident), driven by the detected model; a line a decision."""
    from agent.cfg import cfg_get
    from agent.resident.__main__ import build_resident
    from agent.resident.config import CharacterConfig
    from agent.resident.loop import Resident

    cfg = CharacterConfig(
        name=name,
        password="",
        world=key,
        url=url,
        tick=(world_info(url).get("tick_ms") or 600) / 1000,
        persona=args.persona or DEFAULT_PERSONA,
        traits=json.loads(args.traits) if args.traits else {},
        standing_goals=f"- {args.goal}",
        objectives=[{"text": args.goal}],
        owners=[account] if account else [],  # the player's own chat and `osrs-agent say` are instructions
        thinking=driver.local,  # a local reasoning model's switch; hosted APIs decide for themselves
        # one fresh prompt a call instead of the rolling conversation: half the tokens, but measured it gained no XP in
        # an hour where the conversation's runs gained 69k-379k, so it is asked for, not the default
        compact=bool(args.compact),
        llm_url=driver.url,
        llm_model=driver.model,
        max_tokens=4000 if driver.local else 2000,
        idle_wait_s=20,
        dir=folder,
        **alts_of(args.alts, name),
    )
    llm = drivers.client(driver, cfg_get("llm", "timeout_s", 300))
    resident = build_resident(cfg, auth.home() / "runs", auth.home() / "board.json", llm=llm)
    seen = 0  # start() cleared what was said to an earlier run

    def record(kind: str, **data: Any) -> None:
        Resident.record(resident, kind, **data)
        if kind == "observe":
            progress.observed(data.get("obs") or {})
        elif kind == "llm":
            n = progress.data["decisions"] + 1
            calls = data.get("tool_calls") or []
            what = "; ".join(f"{c['name']} {_brief(c['arguments'])}" for c in calls)
            say(f"{n:>4}  {what or _brief(data.get('content'))}")
            progress.write(decisions=n)
            if args.steps and n >= args.steps:
                resident.stop.set()

    def set_status(state: str, **extra: Any) -> None:
        Resident.set_status(resident, state, **extra)
        progress.write(state=STATES.get(state, state))
        goal, plan = resident.plan_view()
        # the AI Spectator's goal: the goal and its next steps, in the run's one line
        if BEAT is not None and goal:
            BEAT.body["goal"] = (goal + (" | Plan: " + "; ".join(plan) if plan else ""))[:240]

    def poll() -> str | None:
        nonlocal seen
        if (
            BEAT is not None and BEAT.paused.is_set()
        ):  # its player paused it: no decisions until they resume it
            progress.write(state="paused")
            BEAT.wait_while_paused(resident.stop)
            progress.write(state="running")
        lines, seen = inbox_lines(folder, seen)
        if lines:  # as the player's own PM: the resident takes it as an instruction
            resident.inbox.add_messages([f"PM from {account}: {text}" for text in lines])
            return "your player wrote: " + " | ".join(lines)
        return Resident.poll(resident)

    resident.record, resident.set_status, resident.poll = record, set_status, poll  # type: ignore[method-assign]
    signal.signal(signal.SIGTERM, lambda *_: resident.stop.set())
    signal.signal(signal.SIGINT, lambda *_: resident.stop.set())
    resident.run()
    say(f"stopped after {progress.data['decisions']} decisions; trajectory: {resident.run_dir}")


def play_code(args: argparse.Namespace, url: str, key: str, name: str, driver: drivers.Driver) -> None:
    """The coding loop: the skill author writes a skill, the runner runs it, the save gate verifies it twice."""
    from agent.cfg import cfg_get
    from agent.skills.author import author_skill

    llm = drivers.client(driver) if driver.kind == "openai" else ClaudeText()
    logging.getLogger("agent.skills.author").setLevel(logging.INFO)  # a line an iteration
    done = author_skill(
        args.goal,
        url,
        name,
        "",
        max_iterations=args.steps or 4,
        llm=llm,
        model=driver.model or "claude",
        allow=cfg_get("mcp", "tools"),
        runs_dir=auth.home() / "runs",
        world_tag=f"-{key}",
        owner=name,  # the character's own library: the shared one is research data (local models only)
    )
    if done.skill:
        say(f"saved skill {done.skill} (verified twice) in {auth.home() / 'skills' / name}")
    else:
        say(f"no skill kept: the last draft failed '{done.failed}': {done.reason}")


class ClaudeText:
    """The skill author's model as the Claude Code CLI: a chat completion answered by `claude -p`, no tools."""

    base_url = "claude-cli"

    def __init__(self) -> None:
        self.chat = self.completions = self

    def create(self, *, messages: list[dict[str, Any]], **_: Any) -> Any:
        system = "\n\n".join(m["content"] for m in messages if m["role"] == "system")
        talk = "\n\n".join(f"[{m['role']}]\n{m['content']}" for m in messages if m["role"] != "system")
        out = subprocess.run(
            ["claude", "-p", "--output-format", "json", "--tools", "", "--strict-mcp-config"]
            + ["--no-session-persistence", "--system-prompt", system],
            input=talk + "\n\nAnswer the last [user] message.",
            capture_output=True,
            text=True,
            check=True,
        )
        answer = json.loads(out.stdout)
        message = type("Message", (), {"content": answer.get("result", ""), "tool_calls": None})()
        choice = type("Choice", (), {"message": message, "finish_reason": "stop"})()
        return type("Completion", (), {"choices": [choice], "usage": None})()


def claude_stream(prompt: str, url: str, token: str, progress: Progress | None, steps: int = 0) -> None:
    """Claude Code plays through the world's MCP itself with [token]; a line a tool call. Its player's pause stops the
    process (SIGSTOP) until they resume it."""
    config = {
        "mcpServers": {"osrs": {"type": "http", "url": url, "headers": {"Authorization": f"Bearer {token}"}}}
    }
    with tempfile.NamedTemporaryFile("w", suffix=".json", dir=auth.home(), delete=False) as f:
        os.chmod(f.name, 0o600)
        json.dump(config, f)
    cmd = ["claude", "-p", prompt, "--output-format", "stream-json", "--verbose", "--tools", ""]
    cmd += [
        "--mcp-config",
        f.name,
        "--strict-mcp-config",
        "--allowedTools",
        "mcp__osrs",
        "--no-session-persistence",
    ]
    if steps:
        cmd += ["--max-turns", str(steps)]
    if progress:
        progress.write(state="running")
    try:
        with subprocess.Popen(cmd, stdout=subprocess.PIPE, text=True) as proc:
            signal.signal(signal.SIGTERM, lambda *_: proc.terminate())
            if BEAT is not None:
                threading.Thread(target=hold_while_paused, args=(proc,), daemon=True).start()
            for line in proc.stdout or []:
                try:
                    event = json.loads(line)
                except ValueError:
                    continue
                if event.get("type") == "assistant":
                    for part in event["message"].get("content") or []:
                        if part.get("type") == "tool_use":
                            n = (progress.data["decisions"] + 1) if progress else 0
                            if progress:
                                progress.write(decisions=n)
                            say(
                                f"{n:>4}  {part['name'].removeprefix('mcp__osrs__')} {_brief(part.get('input'))}"
                            )
                        elif part.get("type") == "text" and part.get("text", "").strip():
                            say(f"      {_brief(part['text'])}")
                elif event.get("type") == "result":
                    cost = event.get("total_cost_usd")
                    say(f"done: {event.get('subtype')}" + (f", ${cost:.2f}" if cost else ""))
    finally:
        Path(f.name).unlink(missing_ok=True)


def hold_while_paused(proc: subprocess.Popen) -> None:
    """While its player has it paused, the Claude Code process is stopped."""
    while proc.poll() is None and BEAT is not None:
        if BEAT.paused.is_set():
            proc.send_signal(signal.SIGSTOP)
            BEAT.wait_while_paused()
            proc.send_signal(signal.SIGCONT)
        time.sleep(1)


def play_claude(args: argparse.Namespace, url: str, character: str, token: str, progress: Progress) -> None:
    """The claude driver: Claude Code plays through this world's MCP itself; a line a tool call."""
    prompt = (
        f'Play my RuneScape character {character} (pass character: "{character}" to every tool; call login first).'
        f" Goal: {args.goal}. Keep playing toward it, step by step, and say what you are doing as you go."
    )
    if args.persona:
        prompt += f" Your character: {args.persona}"
    claude_stream(prompt, url, token, progress, args.steps)


# -- the hub: the account's agents wherever they run -----------------------------------------------------------
def hubs() -> list[tuple[str, Hub]]:
    """A hub for each world this machine is signed in to (no sign-in is made here)."""
    out = []
    for url in auth.TokenStore()._all():
        try:
            out.append((url, Hub(url, auth.token_for(url, sign_in=False))))
        except SystemExit:
            continue
    return out


def usage(signed: str | None = None) -> str:
    """The screen bare `osrs-agent` shows when nothing runs: what you can do, and how this machine signs in."""
    can = [
        (f'{CMD} "chop willows at Draynor" --as wren', "start an agent on a character (made when new)"),
        (f"{CMD} crew", "start your crew (crew.yaml: agents and their characters)"),
        (f"{CMD} watch wren", "a game-client window on it, and its stream here"),
        (copilot_cmd(), "this machine is your co-pilot in the game, with its model"),
        (f"{CMD} help", "everything else (say, stop, pause, --model, --world)"),
    ]
    width = max(len(c) for c, _ in can) + 3
    lines = ["Your AIs play your osrs-academy characters. Nothing is running yet. You can:"]
    lines += [f"  {c:<{width}}{what}" for c, what in can]
    lines.append(
        signed
        or "Sign-in: the first start signs this machine in (approve it in the game: Co-pilot tab, Connect), or"
        f" `{CMD} login`."
    )
    return "\n".join(lines)


def listing() -> None:
    """Every agent of the account and what it plays, on every machine (the world's list), and its co-pilots; this
    machine's own runs that have not reached the world yet too."""
    local = {
        a["name"]: a
        for a in (supervisor.request({"cmd": "list"}) or {"agents": []})["agents"]
        if a["state"] == "running"
    }
    worlds = hubs()
    if not worlds:
        say(usage())
        return
    rows, copilots, who = [], [], ""
    for _, hub in worlds:
        try:
            got = hub.listing()
        except (httpx.HTTPError, SystemExit) as e:
            say(f"{hub.base}: not answering ({e})")
            continue
        who = f"Signed in as {got.get('account')} (this machine: {got.get('machine')})."
        rows += got.get("runs") or []
        copilots += got.get("copilot") or []
    listed = {
        r["character"].replace(" ", "_") for r in rows
    }  # the world keys a name with underscores for its spaces
    for name in local:
        if name.replace(" ", "_") not in listed and not name.startswith("copilot@"):
            rows.append(
                {
                    "character": name,
                    "agent": "",
                    "machine": "this machine",
                    "state": "starting",
                    "xph": 0,
                    "model": "",
                    "goal": "",
                }
            )
    if not rows and not copilots:
        say(usage(who + f" Nothing running: start one, or `{copilot_cmd()}`."))
        return
    if rows:
        say(f"{'agent':<12} {'character':<20} {'machine':<12} {'state':<9} {'XP/h':>8}  {'model':<28} goal")
        for r in sorted(rows, key=lambda r: (r.get("agent") or "", r["character"])):
            rate = f"{r['xph']:,}" if r.get("xph") else "-"
            say(
                f"{r.get('agent') or '':<12} {r['character']:<20} {r.get('machine') or '':<12} {r['state']:<9} {rate:>8}"
                f"  {_brief(r.get('model') or '', 28):<28} {r.get('goal') or ''}"
            )
    for c in copilots:
        say(f"co-pilot: on ({_brief(c.get('model') or 'its model', 40)} on {c['machine']}; {c['state']})")
    if not copilots:
        say(f"co-pilot: off (`{copilot_cmd()}` serves your /copilot requests from this machine)")


def through_world(word: str, character: str, text: str = "") -> None:
    """say, stop, pause or resume a run through the world, wherever it runs."""
    worlds = hubs()
    if not worlds:
        raise SystemExit(auth.NOT_SIGNED_IN.format(world="a world", cmd=CMD))
    last = ""
    for _, hub in worlds:
        try:
            if word == "say":
                say(f"told {hub.say(character, text)}; it reads it at its next turn")
            else:
                done = hub.command(word, character)
                say(f"{word}: {next(iter(done.values()))}")
            return
        except SystemExit as e:
            last = str(e)
    raise SystemExit(last)


def stop_here() -> None:
    """This machine's agents stop (its co-pilot stays on: `copilot stop` stops that)."""
    running = (supervisor.request({"cmd": "list"}) or {"agents": []})["agents"]
    stopped = []
    for a in running:
        if a["state"] == "running" and not a["name"].startswith("copilot@"):
            stopped += (supervisor.request({"cmd": "stop", "name": a["name"]}) or {"stopped": []})["stopped"]
    say(f"stopping {', '.join(stopped)} (this machine's)" if stopped else "nothing running on this machine")
    say(f"  {CMD} stop <character> stops one wherever it runs")


# -- watching -------------------------------------------------------------------------------------------------
# The game client's watch mode: it starts on one of the account's characters without taking the controls (the saved
# login of that world), mirrors that character's view, and its AI Spectator board hops between your agents; "Take over"
# there hands the controls over. The world does the watching, so an agent on any machine is watched from this one.
CLIENT_WATCH_FLAG = "--watch"
CLIENT_APPS = (Path("/Applications/OSRS Academy.app"), Path.home() / "Applications/OSRS Academy.app")
NO_CLIENT = "no game client found here: download it from the website's Play page (or set OSRS_CLIENT_DIR to its folder)"


def client_dir() -> Path | None:
    """The installed client's folder (its client.jar and config.json): OSRS_CLIENT_DIR, Windows' unzipped folder in its
    usual places, else a clone's built client."""
    given = os.environ.get("OSRS_CLIENT_DIR")
    if given:  # named: that folder only (none there: no client)
        return Path(given) if (Path(given) / "client.jar").is_file() else None
    places = [Path.home() / d / "OSRS Academy" for d in ("", "Downloads", "Desktop", "Documents")]
    built = HERE.parents[2] / "client"  # a clone: client/target/client-*.jar beside client/config.json
    for p in places:
        if (p / "client.jar").is_file():
            return p
    if (built / "config.json").is_file() and sorted((built / "target").glob("client-*.jar")):
        return built
    return None


def launch_client_watch(character: str) -> bool:
    """One game-client window watching name@world; False where no installed client is found."""
    if platform.system() == "Darwin" and not os.environ.get("OSRS_CLIENT_DIR"):
        app = next((a for a in CLIENT_APPS if a.is_dir()), None)
        if app is not None:
            subprocess.Popen(["open", "-n", "-a", str(app), "--args", CLIENT_WATCH_FLAG, character])
            return True
    folder = client_dir()
    if folder is None:
        return False
    jar = (
        folder / "client.jar"
        if (folder / "client.jar").is_file()
        else max((folder / "target").glob("client-*.jar"))
    )
    java = next(
        (str(j) for j in (folder / "runtime/bin/java", folder / "runtime/bin/java.exe") if j.is_file()),
        shutil.which("java") or "java",
    )
    subprocess.Popen(
        [java, "-jar", str(jar), "--config", str(folder / "config.json"), CLIENT_WATCH_FLAG, character],
        cwd=folder,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
        start_new_session=True,
    )
    return True


def watch(characters: list[str], follow_s: float = 0) -> None:
    """A game-client window watching each, and their stream here from the world, as it comes (Ctrl-C stops following)."""
    worlds = hubs()
    if not worlds:
        raise SystemExit(auth.NOT_SIGNED_IN.format(world="a world", cmd=CMD))
    for c in characters:
        if not launch_client_watch(c):
            say(f"{c}: {NO_CLIENT}")
            break
    _, hub = worlds[0]
    say(f"Their stream (Ctrl-C stops following, not the agents; {CMD} stop <character> stops one):")
    since, deadline = 0, time.time() + follow_s if follow_s else float("inf")
    try:
        while time.time() < deadline:
            got, since = hub.lines(characters, since)
            for line in got:
                say(f"[{line['character']}] {line['text']}")
            time.sleep(2)
    except KeyboardInterrupt:
        pass


def alts_of(raw: str | None, name: str) -> dict[str, Any]:
    """The crew's `alts: {max, roles, budget_s}` as the character's alt settings; a name or role that cannot make
    alts ('<owner> <role><n>' within 12 characters) stops the start with what to change."""
    from agent.resident.config import ConfigError, check_alts

    alts = json.loads(raw) if raw else {}
    out = {
        "max_alts": int(alts.get("max", 0)),
        "alt_roles": [str(r).strip().lower() for r in alts.get("roles") or []],
        "alt_budget_s": int(alts.get("budget_s", 3600)),
    }
    try:
        check_alts(name, out["max_alts"], out["alt_roles"])
    except ConfigError as e:
        raise SystemExit(f"{e}: shorten it, or give this character no alts in the crew") from None
    return out


# -- the crew -------------------------------------------------------------------------------------------------
def crew_members(roster: dict[str, Any]) -> list[list[str]]:
    """The roster's characters as `osrs-agent` arguments, one list each: each agent's (its persona for all of them; a
    character marked `new_alt` is made by that agent as it starts). An old roster's `members` are an agent each."""
    agents = list(roster.get("agents") or [])
    agents += [{**m, "name": m["character"], "characters": [m]} for m in roster.get("members") or []]
    out = []
    for a in agents:
        for c in a.get("characters") or []:
            argv = [str(c.get("goal") or a.get("goal") or "play well")]
            argv += ["--new-alt"] if c.get("new_alt") else ["--as", str(c["character"]).strip().lower()]
            argv += ["--agent", agent_name(str(a["name"]))]
            argv += ["--world", str(c.get("world") or a.get("world") or roster.get("world") or "express")]
            argv += ["--loop", str(c.get("loop") or a.get("loop") or "think")]
            model = c.get("model") or a.get("model") or roster.get("model")
            if model:
                argv += ["--model", str(model)]
            compact = c.get("compact", a.get("compact", roster.get("compact")))
            if compact is not None:
                argv += ["--compact" if compact else "--no-compact"]
            alts = c.get("alts", a.get("alts", roster.get("alts")))
            if alts:
                argv += ["--alts", json.dumps(alts)]
            if a.get("persona"):
                argv += ["--persona", " ".join(str(a["persona"]).split())]
            if a.get("traits"):
                argv += ["--traits", json.dumps(a["traits"])]
            out.append(argv)
    return out


def alts_kept(members: list[list[str]], worlds: list[tuple[str, Hub]]) -> list[list[str]]:
    """A roster's `new_alt` plays the alt its agent made on an earlier start (a character of its own the roster does not
    name), so starting the crew again makes none: a new one only when it has none spare."""
    if not worlds:
        return members
    try:
        owned = {
            a["name"]: [c.split("@")[0] for c in a.get("characters") or []]
            for a in worlds[0][1].listing()["agents"]
        }
    except (httpx.HTTPError, SystemExit, KeyError):
        return members
    named = {
        (m[m.index("--agent") + 1], m[m.index("--as") + 1].replace(" ", "_")) for m in members if "--as" in m
    }
    spare = {a: [c for c in cs if (a, c) not in named] for a, cs in owned.items()}
    out = []
    for m in members:
        agent = m[m.index("--agent") + 1]
        if "--new-alt" in m and spare.get(agent):
            i = m.index("--new-alt")
            m = m[:i] + ["--as", spare[agent].pop(0).replace("_", " ")] + m[i + 1 :]
        out.append(m)
    return out


def crew(path: Path | None) -> None:
    path = path or auth.home() / "crew.yaml"
    if not path.is_file():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text((EXAMPLES / "crew.example.yaml").read_text())
        say(
            f"no crew yet: wrote an example to {path}. Edit it (agents, their characters and goals), then run this again."
        )
        return
    members = crew_members(yaml.safe_load(path.read_text()) or {})
    for argv in alts_kept(members, hubs()):
        try:
            start(parser().parse_args(argv))
        except SystemExit as e:
            say(f"{argv[2] if argv[1] == '--as' else 'a new alt'}: {e}")


def seed_skills() -> None:
    """A first library: the sample skills, as the commons every character of yours can run."""
    from agent.skills import SKILLS_DIR

    if not SKILLS_DIR.exists() and (EXAMPLES / "skills").is_dir():
        shutil.copytree(
            EXAMPLES / "skills", SKILLS_DIR / "commons", ignore=shutil.ignore_patterns("ruff.toml")
        )


# -- the co-pilot: this machine answers the account's /copilot requests -------------------------------------------
def copilot(rest: list[str]) -> None:
    a = argparse.ArgumentParser(
        prog=copilot_cmd(), description="Serve your /copilot requests with this machine's model."
    )
    a.add_argument("action", nargs="?", choices=("stop",))
    a.add_argument("--world", default=os.environ.get("OSRS_WORLD", "express"))
    a.add_argument("--model", help="an OpenAI-compatible URL, or claude (default: found)")
    if rest and not rest[0].startswith("-") and rest[0] != "stop":
        hint = " Did you mean `stop`?" if difflib.get_close_matches(rest[0], ["stop"], 1, 0.5) else ""
        raise SystemExit(
            f"{copilot_cmd()}: no command {rest[0]!r}.{hint} `{copilot_cmd()}` starts it; `{copilot_cmd()} stop` stops it."
        )
    ns = a.parse_args(rest)
    name = f"copilot@{ns.world if ns.world in WORLDS else auth.origin(world_url(ns.world)[0])}"
    if ns.action == "stop":
        # this machine's co-pilot, whichever world it serves
        on = [
            a["name"]
            for a in (supervisor.request({"cmd": "list"}) or {"agents": []})["agents"]
            if a["name"].startswith("copilot@") and a["state"] == "running"
        ]
        stopped = []
        for name in on:
            stopped += (supervisor.request({"cmd": "stop", "name": name}) or {"stopped": []})["stopped"]
        say("co-pilot: off" if stopped else "co-pilot: was not on here")
        return
    driver = drivers.detect(ns.model)
    if driver is None:
        raise SystemExit(drivers.NONE_FOUND)
    manager(ns.world)  # signed in here, in the foreground: the co-pilot runs in the background
    argv = [sys.executable, "-m", "agent.cli", "serve-copilot", "--world", ns.world]
    argv += ["--model", "claude" if driver.kind == "claude" else driver.url]
    env = dict(os.environ) | ({"OSRS_LLM_MODEL": driver.model} if driver.model else {})
    reply = supervisor.request(
        {"cmd": "start", "name": name, "argv": argv, "env": env, "log": str(auth.home() / "copilot.log")},
        start=True,
    )
    if reply and reply.get("error"):
        say(f"co-pilot: on already ({driver.describe()}); `{copilot_cmd()} stop` stops it")
        return
    say(f"co-pilot: on ({driver.describe()}). Type /copilot <task> in the game; this machine plays it.")
    say(f"  `{CMD}` lists it; `{copilot_cmd()} stop` stops it; its log: {auth.home() / 'copilot.log'}")


def serve_copilot(args: argparse.Namespace) -> None:
    """The co-pilot's own process: polls the account's characters on every world for a /copilot request, takes each up
    (copilot_wait) and plays it until its session ends, then waits again; beats so `osrs-agent` lists it."""
    from agent.own_copilot import serve

    url, _ = world_url(args.world)
    driver = drivers.detect(args.model)
    if driver is None:
        raise SystemExit(drivers.NONE_FOUND)
    serve(url, auth.token_for(url, sign_in=False), driver, say)


# -- the commands ---------------------------------------------------------------------------------------------
def parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(
        prog=CMD, description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    p.add_argument("goal", help="what to do, in your words")
    p.add_argument("--as", dest="as_", metavar="CHARACTER", help="which character (made when new)")
    p.add_argument("--new-alt", action="store_true", help="play a new character, made by the agent")
    p.add_argument("--agent", help="which of your agents plays it (default: named after the character)")
    p.add_argument("--world", default=os.environ.get("OSRS_WORLD", "express"))
    p.add_argument("--model", help="an OpenAI-compatible URL, or claude (default: found)")
    p.add_argument("--loop", choices=("think", "code"), default="think")
    p.add_argument("--steps", type=int, default=0, help="stop after this many decisions (default: never)")
    p.add_argument(
        "--compact",
        action=argparse.BooleanOptionalAction,
        default=None,
        help="one fresh prompt a decision instead of the whole conversation (default: off)",
    )
    p.add_argument("--persona", help=argparse.SUPPRESS)
    p.add_argument("--traits", help=argparse.SUPPRESS)
    p.add_argument("--alts", help=argparse.SUPPRESS)  # the crew's alts: {max, roles, budget_s}, as JSON
    return p


def unknown(word: str) -> None:
    """A word that is no command: usage, and the command it is near."""
    near = difflib.get_close_matches(word, COMMANDS, n=1, cutoff=0.6)
    hint = f" Did you mean `{CMD} {near[0]}`?" if near else ""
    raise SystemExit(
        f"{CMD}: no command {word!r}.{hint} A goal goes in quotes with its character: "
        f'{CMD} "{word} ..." --as <character>. `{CMD} help` lists everything.'
    )


def main(argv: list[str] | None = None) -> None:
    argv = sys.argv[1:] if argv is None else argv
    logging.basicConfig(level=logging.WARNING, format="%(levelname)s %(name)s: %(message)s")
    for noisy in ("httpx", "httpx2", "httpcore"):
        logging.getLogger(noisy).setLevel(logging.WARNING)
    # the agents' own settings, wherever this runs from (a repository root has a config.yaml of its own)
    os.environ.setdefault("OSRS_AGENT_CONFIG", str(next((c for c in CONFIGS if c.is_file()), CONFIGS[0])))
    cmd, rest = (argv[0], argv[1:]) if argv and argv[0] in COMMANDS + HIDDEN else (None, argv)
    if not argv:
        listing()
    elif cmd == "help" or argv[0] in ("-h", "--help"):
        print(__doc__.replace("osrs-agent", CMD))
    elif cmd == "run":
        a = parser()
        a.add_argument("--run", help=argparse.SUPPRESS)
        run(a.parse_args(rest))
    elif cmd == "serve-copilot":
        a = argparse.ArgumentParser()
        a.add_argument("--world", default="express")
        a.add_argument("--model")
        serve_copilot(a.parse_args(rest))
    elif cmd == "copilot":
        copilot(rest)
    elif cmd == "watch":
        if not rest:
            raise SystemExit(
                f"usage: {CMD} watch <character> [...]   (`{CMD}` lists your agents' characters)"
            )
        watch(rest)
    elif cmd == "say":
        if len(rest) < 2:
            raise SystemExit(f'usage: {CMD} say <character> "<message>"')
        through_world("say", rest[0], " ".join(rest[1:]))
    elif cmd in ("stop", "pause", "resume"):
        if rest:
            through_world(cmd, rest[0])
        elif cmd == "stop":
            stop_here()
        else:
            raise SystemExit(f"usage: {CMD} {cmd} <character>")
    elif cmd == "crew":
        crew(Path(rest[0]) if rest else None)
    elif cmd == "login":
        a = argparse.ArgumentParser(prog=f"{CMD} login")
        a.add_argument("--world", default=os.environ.get("OSRS_WORLD", "express"))
        a.add_argument(
            "--account", help="your account's name; then type the code it prints on the game's Connect page"
        )
        ns = a.parse_args(rest)
        if ns.account:
            os.environ["OSRS_ACCOUNT"] = ns.account
        url, _, hub = manager(ns.world)
        got = hub.listing()
        say(f"signed in: {got.get('account')}, this machine as {got.get('machine')} ({auth.origin(url)})")
    elif len(argv) == 1 and " " not in argv[0] and not argv[0].startswith("-"):
        unknown(argv[0])
    else:
        args = parser().parse_args(rest)
        seed_skills()
        try:
            start(args)
        except McpError as e:
            raise SystemExit(str(e)) from None


if __name__ == "__main__":
    main()
