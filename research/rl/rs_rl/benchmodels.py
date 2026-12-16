# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's models (league/bench/models.json): how `just bench <model>` reaches a model, and each model's lab.

A lab with its own coding-agent CLI on Harbor (OpenAI's Codex, Google's Gemini CLI, xAI's Grok Build, Moonshot's Kimi
Code, Anthropic's Claude Code) is reached through it with the lab's own sign-in or key (OpenAI's Codex on a ChatGPT
sign-in before its API key: rs_rl.benchcodex); every other model, a model the lab's API
does not serve, or a lab whose key agent.env lacks, through OpenRouter's OpenAI-compatible API in one neutral agent.
A session's environment holds only the agent.env variables its route names. Standard library only: bench.sh runs it
with the host's python3.

    python3 -m rs_rl.benchmodels route <model>[@effort] --bench B --env-file agent.env [--agent A]
    python3 -m rs_rl.benchmodels env NAME... --env-file agent.env       those variables of agent.env, as an env file
    python3 -m rs_rl.benchmodels routes --bench B                       one session of each agent: the dry run's
    python3 -m rs_rl.benchmodels checked JOB...                         where each dry-run session stopped
"""
from __future__ import annotations

import argparse
import json
import pathlib
import re
import shlex
import sys

EFFORT = {"opencode": "variant"}  # an agent whose effort is an agent option of another name than Harbor's --effort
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


def route(model: str, have: set[str], doc: dict, agent: str | None = None) -> dict:
    """How a session of [model] ("<id>[@effort]") runs, given the variables agent.env sets ([have]): its Harbor agent,
    the model id that agent takes, its extra Harbor flags and the agent.env names its session gets. Its lab's first own
    agent (ways) whose key is set, when the lab serves the model; else OpenRouter's (the model's `openrouter` id, or an id
    given as openrouter/<lab>/<model>) when OPENROUTER_API_KEY is set. [agent] (BENCH_AGENT) overrides the agent: the
    model id as given, and the names of the routes that agent serves (every name agent.env sets for one it serves
    none of). Raises ValueError naming what is missing."""
    name, _, effort = model.partition("@")
    bare = name.split("/")[-1]
    entry = doc["models"].get(bare)
    router = doc["openrouter"]
    routes = []
    if entry and not name.startswith(router["prefix"]):
        lab = doc["labs"][entry["lab"]]
        if entry.get("via") != "openrouter":
            routes += [{"agent": w["agent"], "model": lab["prefix"] + bare, "env": w["env"], "args": list(w.get("args", []))} for w in ways(lab)]
    or_id = name.removeprefix(router["prefix"]) if name.startswith(router["prefix"]) else (entry or {}).get("openrouter")
    if or_id:
        routes.append({"agent": router["agent"], "model": router["prefix"] + or_id, "env": router["env"], "args": []})
    if agent:
        served = [r for r in [*(w for lab in doc["labs"].values() for w in ways(lab)),
                              {"agent": router["agent"], "env": router["env"]}] if r["agent"] == agent]
        env = list(dict.fromkeys(n for r in served for n in r["env"])) if served else sorted(have)
        chosen = {"agent": agent, "model": name, "env": env, "args": []}
    else:
        if not routes:
            raise ValueError(f"{name} is not on the map (league/bench/models.json): add it there, or name it openrouter/<lab>/<model>")
        chosen = next((r for r in routes if r["env"][0] in have), None)
        if chosen is None:
            raise ValueError(f"{name}: agent.env sets none of {', '.join(r['env'][0] for r in routes)}")
    out = chosen | {"env": [n for n in chosen["env"] if n in have], "lab": lab_of(name, doc) or ""}
    if effort:
        out["args"] = out["args"] + (["--ak", f"{EFFORT[out['agent']]}={effort}"] if out["agent"] in EFFORT else ["--effort", effort])
    return out


def routes(doc: dict) -> list[dict]:
    """One session of each agent on the map, every variable its route names set: each of a lab's agents on its first
    model, and OpenRouter's on the first model of a lab without one (the dry run's sessions)."""
    labs, router = doc["labs"], doc["openrouter"]
    out = {}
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
    for log in [*sorted((trial / "agent").rglob("*.txt")), *sorted((trial / "agent").rglob("*.log")), trial / "exception.txt"]:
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
              f"env=({shlex.join(r['env'])}) args=({shlex.join(r['args'])})")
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
