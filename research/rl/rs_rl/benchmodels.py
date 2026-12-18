# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's models (league/bench/models.json): how `just bench <model>` reaches a model, and each model's lab.

A lab with its own coding-agent CLI on Harbor (OpenAI's Codex, Google's Antigravity and Gemini CLI, xAI's Grok Build,
Moonshot's Kimi Code, Anthropic's Claude Code) is reached through it with the lab's own sign-in or key (OpenAI's Codex
on a ChatGPT sign-in before its API key: rs_rl.benchcodex; Google's Antigravity on a Google AI sign-in before the Gemini
CLI's key: rs_rl.benchagy); every other model, a model the lab's API does not serve, or a lab whose key agent.env lacks,
through OpenRouter's OpenAI-compatible API in one neutral agent (rs_rl.benchopencode), pinned to the providers its
`provider` names with no fallback and its effort its reasoning effort. A session's environment holds only the
agent.env variables its route names; a row of a set runs only through the agent its set names. Before a model's
sessions start, `preflight` checks that each of its route's sign-ins and keys is there and not expired, and that a
pinned provider still serves the model. Standard library only: bench.sh runs it with the host's python3.

    python3 -m rs_rl.benchmodels route <model>[@effort] --bench B --env-file agent.env [--agent A]
    python3 -m rs_rl.benchmodels preflight <model>[@effort] --bench B --env-file agent.env [--offline]
    python3 -m rs_rl.benchmodels env NAME... --env-file agent.env       those variables of agent.env, as an env file
    python3 -m rs_rl.benchmodels routes --bench B                       one session of each agent: the dry run's
    python3 -m rs_rl.benchmodels checked JOB...                         where each dry-run session stopped
"""
from __future__ import annotations

import argparse
import base64
import binascii
import datetime
import json
import pathlib
import re
import shlex
import sys
import urllib.request

EFFORT = {"opencode": "variant"}  # an agent whose effort is an agent option of another name than Harbor's --effort
CODEX_STALE = datetime.timedelta(days=7)  # Codex refreshes a login at about 8 days: one this old is refused
CLAUDE_LEFT = datetime.timedelta(minutes=45)  # a Claude sign-in with an expiry must outlast a session by this much
ENDPOINTS = "https://openrouter.ai/api/v1/models/{}/endpoints"  # a model's providers on OpenRouter: public, no key
# what a model's API says to a key it does not accept, in the agents' logs
AUTH = re.compile(r"\b401\b|unauthori[sz]ed|authenticat|invalid[ _-]?(api[ _-]?)?key|incorrect api key|api key not valid|"
                  r"invalid[ _-](x-)?api[ _-]key|permission[ _]denied|invalid[ _]bearer|invalid[ _]token|no auth credentials", re.I)


def load(bench: pathlib.Path) -> dict:
    """The Bench's models.json beside its tasks."""
    return json.loads((bench / "models.json").read_text())


def lab_of(model: str, doc: dict) -> str | None:
    """[model]'s lab's name ("OpenAI"), None for a model not on the map."""
    entry = doc["models"].get(model.split("/")[-1])
    return doc["labs"][entry["lab"]]["name"] if entry else None


def names_in(env_text: str) -> set[str]:
    """The variables an env file sets to something (never their values)."""
    out = set()
    for line in env_text.splitlines():
        key, eq, value = line.strip().removeprefix("export ").partition("=")
        if eq and key and not key.startswith("#") and value.strip().strip("'\""):
            out.add(key.strip())
    return out


def ways(lab: dict) -> list[dict]:
    """A lab's own agent routes in order of preference: its `routes`, else the lab itself when it names an agent."""
    return lab.get("routes") or ([lab] if "agent" in lab else [])


def opencode_config(or_id: str, entry: dict | None, effort: str) -> dict | None:
    """Harbor's opencode_config for OpenRouter's model [or_id]: the providers [entry] pins it to (no fallback) and its
    reasoning [effort], in the model's options, as OpenCode passes them to OpenRouter; None with neither."""
    options = ({"provider": entry["provider"]} if (entry or {}).get("provider") else {}) | ({"reasoning": {"effort": effort}} if effort else {})
    return {"provider": {"openrouter": {"models": {or_id: {"options": options}}}}} if options else None


def effort_of(kwargs: dict) -> str:
    """The reasoning effort a session ran at, from its Harbor agent kwargs: Harbor's --effort, OpenCode's variant, or
    the effort opencode_config gave the model."""
    if kwargs.get("reasoning_effort") or kwargs.get("variant"):
        return kwargs.get("reasoning_effort") or kwargs.get("variant")
    models = ((kwargs.get("opencode_config") or {}).get("provider") or {}).get("openrouter", {}).get("models", {})
    return next((m.get("options", {}).get("reasoning", {}).get("effort", "") for m in models.values()), "") or ""


def route(model: str, have: set[str], doc: dict, agent: str | None = None) -> dict:
    """How a session of [model] ("<id>[@effort]") runs, given the variables agent.env sets ([have]): its Harbor agent,
    the model id that agent takes, its extra Harbor flags, the agent.env names its session gets and how many of its
    sessions run at once (cap, 0 for no limit). Its lab's first own agent (ways) whose key is set, when the lab serves
    the model; else OpenRouter's (the model's `openrouter` id, or an id given as openrouter/<lab>/<model>) when
    OPENROUTER_API_KEY is set, with its provider pin and effort (opencode_config). A row a set names runs only through
    the set's agent for it. [agent] (BENCH_AGENT) overrides the agent: the model id as given, and the names of the
    routes that agent serves (every name agent.env sets for one it serves none of). Raises ValueError naming what is
    missing."""
    name, _, effort = model.partition("@")
    bare = name.split("/")[-1]
    entry = doc["models"].get(bare)
    router = doc["openrouter"]
    routes = []
    if entry and not name.startswith(router["prefix"]):
        lab = doc["labs"][entry["lab"]]
        if entry.get("via") != "openrouter":
            routes += [w | {"model": lab["prefix"] + bare, "args": list(w.get("args", []))} for w in ways(lab)]
    or_id = name.removeprefix(router["prefix"]) if name.startswith(router["prefix"]) else (entry or {}).get("openrouter")
    if or_id:
        routes.append(router | {"model": router["prefix"] + or_id, "args": list(router.get("args", [])), "or_id": or_id})
    if agent:
        served = [r for r in [*(w for lab in doc["labs"].values() for w in ways(lab)), router] if r["agent"] == agent]
        env = list(dict.fromkeys(n for r in served for n in r["env"])) if served else sorted(have)
        chosen = {"agent": agent, "model": name, "env": env, "args": []}
    else:
        if not routes:
            raise ValueError(f"{name} is not on the map (league/bench/models.json): add it there, or name it openrouter/<lab>/<model>")
        chosen = next((r for r in routes if r["env"][0] in have), None)
        if chosen is None:
            raise ValueError(f"{name}: agent.env sets none of {', '.join(r['env'][0] for r in routes)}")
        pinned = next((s[model] for s in doc.get("sets", {}).values() if model in s), None)
        if pinned and chosen["agent"] != pinned:
            want = next((r for r in routes if r["agent"] == pinned), None)
            raise ValueError(f"{model} runs through {pinned} (its set), which needs {want['env'][0] if want else 'a route models.json lacks'}: "
                             f"agent.env would send it through {chosen['agent']}")
    args = list(chosen["args"]) + [x for h in chosen.get("hosts", []) for x in ("--allow-agent-host", h)]
    out = {"agent": chosen["agent"], "model": chosen["model"], "env": [n for n in chosen["env"] if n in have], "args": args,
           "lab": lab_of(name, doc) or "", "cap": chosen.get("concurrency", 0), "plan": chosen.get("plan", "")}
    if chosen.get("or_id") and not agent:
        if config := opencode_config(chosen["or_id"], entry, effort):
            out["args"] += ["--ak", "opencode_config=" + json.dumps(config, separators=(",", ":"))]
    elif effort:
        out["args"] += ["--ak", f"{EFFORT[out['agent']]}={effort}"] if out["agent"] in EFFORT else ["--effort", effort]
    return out


def routes(doc: dict) -> list[dict]:
    """One session of each agent on the map, every variable its route names set: each of a lab's agents on its first
    model, and OpenRouter's on the first model of a lab without one (the dry run's sessions)."""
    labs, router = doc["labs"], doc["openrouter"]
    out: dict[str, dict] = {}
    for bare, entry in doc["models"].items():
        lab = labs[entry["lab"]]
        if ways(lab) and entry.get("via") != "openrouter":
            for w in ways(lab):
                out.setdefault(w["agent"], route(bare, set(w["env"]), doc))
        elif not ways(lab):
            out.setdefault(router["agent"], route(bare, set(router["env"]), doc))
    return list(out.values())


def picked(env_text: str, names: list[str]) -> str:
    """The lines of an env file that set [names]."""
    return "".join(f"{line}\n" for line in env_text.splitlines() if line.strip().removeprefix("export ").partition("=")[0].strip() in names)


def values_in(env_text: str) -> dict[str, str]:
    """An env file's variables and their values (quotes off)."""
    out = {}
    for line in env_text.splitlines():
        key, eq, value = line.strip().removeprefix("export ").partition("=")
        if eq and key and not key.startswith("#"):
            out[key.strip()] = value.strip().strip("'\"")
    return out


def codex_login_refused(login: object, now: datetime.datetime | None = None) -> str | None:
    """Why a Codex auth.json may not seed sessions, None where it may: one CODEX_STALE old or more would have Codex
    refresh it in every session at once, each spending the one refresh token."""
    if isinstance(login, dict) and login.get("last_refresh"):
        age = (now or datetime.datetime.now(datetime.UTC)) - datetime.datetime.fromisoformat(login["last_refresh"].replace("Z", "+00:00"))
        if age >= CODEX_STALE:
            return (f"the Codex sign-in is {age.days} days old and its sessions would race to refresh it: "
                    "sign in again and replace it in agent.env")
    return None


def agy_login_refused(login: object) -> str | None:
    """Why agy's login file may not seed sessions, None where it may: it needs its refresh token (agy refreshes the
    access token itself in each session)."""
    if not isinstance(login, dict) or not (login.get("token") or {}).get("refresh_token"):
        return "agy's sign-in holds no token.refresh_token: sign in with `agy` and replace it in agent.env"
    return None


def decoded(b64: str) -> object:
    """A base64 JSON value (a keyring's go-keyring-base64: prefix dropped), None where it is not one."""
    try:
        return json.loads(base64.b64decode(b64.removeprefix("go-keyring-base64:"), validate=True))
    except (binascii.Error, ValueError):
        return None


def login_problems(values: dict[str, str], now: datetime.datetime | None = None) -> list[str]:
    """What is wrong with each sign-in or key among an env file's [values] (never their values): missing, unreadable
    or expired."""
    now = now or datetime.datetime.now(datetime.UTC)
    out = []
    for name, value in values.items():
        if not value:
            out.append(f"{name} is not set in agent.env")
        elif name == "CLAUDE_CODE_OAUTH_TOKEN" and value.startswith("{"):  # a keychain login (JSON) says when it expires
            login = decoded_json(value)
            expires = (login.get("claudeAiOauth") or login).get("expiresAt") if isinstance(login, dict) else None
            if expires and datetime.datetime.fromtimestamp(expires / 1000, datetime.UTC) - now < CLAUDE_LEFT:
                out.append(f"{name} expires within {CLAUDE_LEFT.seconds // 60} minutes: sign in again")
        elif name == "CODEX_AUTH_JSON_B64":
            login = decoded(value)
            if why := ("it is not base64 of a Codex auth.json" if not isinstance(login, dict) else codex_login_refused(login, now)):
                out.append(f"{name}: {why}")
        elif name == "AGY_OAUTH_TOKEN_B64":
            if why := agy_login_refused(decoded(value)):
                out.append(f"{name}: {why}")
    return out


def decoded_json(text: str) -> object:
    """[text] as JSON, None where it is not."""
    try:
        return json.loads(text)
    except ValueError:
        return None


def endpoints(or_id: str) -> list[dict]:
    """OpenRouter's providers of a model (its public endpoints list; no key)."""
    with urllib.request.urlopen(ENDPOINTS.format(or_id), timeout=20) as r:
        return (json.load(r).get("data") or {}).get("endpoints") or []


def pin_problems(or_id: str, entry: dict | None, effort: str, served: list[dict]) -> list[str]:
    """What is wrong with a pinned OpenRouter model given its [served] endpoints: a provider of its pin that no longer
    serves it, or one that takes no reasoning effort when the row sets one."""
    out = []
    for slug in ((entry or {}).get("provider") or {}).get("order", []):
        mine = [e for e in served if (e.get("tag") or "").split("/")[0] == slug]
        if not mine:
            have = sorted({(e.get("tag") or "?").split("/")[0] for e in served})
            out.append(f"{or_id}: OpenRouter lists no {slug} endpoint for it ({len(have)} other providers)")
        elif effort and not any({"reasoning", "reasoning_effort"} & set(e.get("supported_parameters") or []) for e in mine):
            out.append(f"{or_id}: {slug} takes no reasoning effort, so @{effort} would not run as asked")
    return out


def preflight(model: str, env_text: str, doc: dict, agent: str | None = None, online: bool = True) -> list[str]:
    """What stops [model]'s sessions before they start: its route's sign-ins and keys (login_problems) and, online,
    its pinned provider on OpenRouter (pin_problems). Empty when they may start."""
    values = values_in(env_text)
    try:
        r = route(model, {k for k, v in values.items() if v}, doc, agent)
    except ValueError as e:
        return [str(e)]
    out = login_problems({n: values.get(n, "") for n in r["env"][:1]} | {n: values[n] for n in r["env"][1:] if n in values})
    name, _, effort = model.partition("@")
    entry = doc["models"].get(name.split("/")[-1])
    if online and r["agent"] == doc["openrouter"]["agent"] and (entry or {}).get("provider"):
        or_id = r["model"].removeprefix(doc["openrouter"]["prefix"])
        try:
            out += pin_problems(or_id, entry, effort, endpoints(or_id))
        except OSError as e:
            out.append(f"{or_id}: OpenRouter's endpoints list could not be read ({type(e).__name__})")
    return out


def checked(job: pathlib.Path) -> tuple[str, str, str]:
    """Where a dry-run job's session stopped: (agent, stage, the line that says so). The stage is `environment` (its
    container never came up), `setup` (the agent never installed or started), `auth` (the model's API refused the
    key: the furthest a session with an invalid key gets), `reward` (nop and oracle: the verifier's reward) or `ran`
    (it ran with no refusal seen)."""
    trials = sorted(job.glob("*/result.json"))
    agent = job.name.removeprefix("check-").rsplit("-", 2)[0]
    if not trials:
        return agent, "environment", "no trial: see the job's log"
    trial = trials[0].parent
    r = json.loads(trials[0].read_text())
    exc = r.get("exception_info") or {}
    said = " ".join(f"{exc.get('exception_type', '')}: {exc.get('exception_message', '')}".split())[:160] if exc else ""
    if r.get("verifier_result"):
        return agent, "reward", json.dumps((r["verifier_result"].get("rewards") or {}).get("reward"))
    if not (r.get("environment_setup") or {}).get("finished_at") or not r.get("agent_setup"):
        return agent, "environment", said
    if not r.get("agent_execution"):
        return agent, "setup", said
    logs = [x for kind in ("*.txt", "*.log", "*.err", "*.jsonl") for x in sorted((trial / "agent").rglob(kind))]
    for log in [*logs, trial / "exception.txt"]:
        if log.is_file():
            hit = next((x for x in log.read_text(errors="replace").splitlines() if AUTH.search(x)), None)
            if hit:
                return agent, "auth", " ".join(hit.split())[:160]
    return agent, "ran", said


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(prog="benchmodels")
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("route", help="a model's route, as shell assignments (agent, model, lab, env, args)")
    s.add_argument("model")
    s.add_argument("--bench", type=pathlib.Path, required=True)
    s.add_argument("--env-file", type=pathlib.Path, required=True)
    s.add_argument("--agent", default=None)
    s = sub.add_parser("preflight", help="what stops a model's sessions before they start (nothing: exit 0)")
    s.add_argument("model")
    s.add_argument("--bench", type=pathlib.Path, required=True)
    s.add_argument("--env-file", type=pathlib.Path, required=True)
    s.add_argument("--agent", default=None)
    s.add_argument("--offline", action="store_true", help="the sign-ins and keys only, not OpenRouter's endpoints")
    s = sub.add_parser("env", help="those variables of an env file, as an env file")
    s.add_argument("names", nargs="*")
    s.add_argument("--env-file", type=pathlib.Path, required=True)
    s = sub.add_parser("routes", help="one session of each agent on the map, a line each: agent, model, env names")
    s.add_argument("--bench", type=pathlib.Path, required=True)
    s = sub.add_parser("checked", help="where each dry-run job's session stopped")
    s.add_argument("jobs", nargs="+", type=pathlib.Path)
    a = p.parse_args(argv)
    if a.cmd == "route":
        text = a.env_file.read_text() if a.env_file.is_file() else ""
        try:
            r = route(a.model, names_in(text), load(a.bench), a.agent)
        except ValueError as e:
            sys.exit(f"just bench: {e}")
        print(f"agent={shlex.quote(r['agent'])} model={shlex.quote(r['model'])} lab={shlex.quote(r['lab'])} "
              f"env=({shlex.join(r['env'])}) args=({shlex.join(r['args'])}) cap={r['cap']}")
    elif a.cmd == "preflight":
        text = a.env_file.read_text() if a.env_file.is_file() else ""
        problems = preflight(a.model, text, load(a.bench), a.agent, not a.offline)
        for x in problems:
            print(f"just bench: {x}", file=sys.stderr)
        sys.exit(1 if problems else 0)
    elif a.cmd == "env":
        sys.stdout.write(picked(a.env_file.read_text() if a.env_file.is_file() else "", a.names))
    elif a.cmd == "routes":
        for r in routes(load(a.bench)):
            print(r["agent"], r["model"], *r["env"])
    else:
        for job in a.jobs:
            print("{:<12} {:<11} {}".format(*checked(job)))


if __name__ == "__main__":
    main()
