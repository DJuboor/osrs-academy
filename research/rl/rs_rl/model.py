"""A live model at the controls: a duel policy that asks a language model for every tick's action, playing in the
arena beside the checkpoints, the baseline and the written bots.

A model entrant is one file, `<run>/models/<name>.json`, naming an OpenAI-compatible endpoint:
`{"url": "http://model:8000/v1", "model": "...", "key": "none", "games": 40, "at_once": 4, "thinking": false}`
(`games`: the rated fights it plays, `at_once`: its fights and its requests at a time, both kept small because every
tick of every one of its fights is a request). It plays as `m:<name>` on the run's ladder, on the checkpoints' scale.

The model is told what the author of a written bot is told (agents/agent/pkbot.py): the task, its kit and the
contract's observation and actions, never how to fight. Each tick it gets one row's observation and masks and answers
one option a head by name. A head it leaves out, answers wrongly or with a masked option plays that head's nothing
(0), and a request that fails plays nothing that tick.

The clock (after a review of the options). The ladder's world
is lockstep, so by default the fight waits for the answer: the model deliberating with the clock stopped. With
`"tokens_per_tick": N` the game does not wait: an answer takes effect `overhead_ticks` plus one tick for every N
tokens the model wrote (its reasoning included) after the tick it was asked on, and it is asked again at that moment,
so it is always thinking and its answers are always that stale. Until an answer lands nothing new is played for it,
as for a player who has not clicked: the attack under way goes on, prayers and gear stay. With `"plan": K` an answer
may be a list of up to K actions, played one a tick from when it lands until the next answer replaces what is left.
Time is counted in tokens, not seconds, so a result does not depend on the machine or on who else uses its GPU (the
Real-Time Reasoning Gym's clock, Wen et al., ICLR 2026); this host measured about 30 tokens a 0.6 s tick and one
tick of overhead for qwen3.6-35b beside the residents.
"""
from __future__ import annotations

import json
import logging
import math
import pathlib
import re
import urllib.request
from concurrent.futures import ThreadPoolExecutor

import numpy as np

log = logging.getLogger("rs_rl.model")

TASK = """You fight a 1v1 PvP duel in RuneScape 2009 (build 530) against another fighter (the task says each side's kit).
You win only by killing the opponent; a fight that runs out its tick budget is a loss for both. {clock} Answer with one
JSON object and nothing else, one integer a head:
{{{answer}}}
The heads: {heads}.
Option 0 of every head is "do nothing"; an option whose mask is 0 cannot be taken this tick.

The task: {task}
Your kit: {kit}

The observation:
{observation}

The actions:
{actions}"""


def columns(entry: dict) -> str:
    """An observation entry's numbers by index and name, where the contract names them (a run-on doc alone was
    miscounted: the first written bots read food from the gear one-hot)."""
    names = entry.get("columns") or []
    return "\n  By index: " + ", ".join(f"{i} {n}" for i, n in enumerate(names)) if names else ""


STOPPED = "Each message is one game tick: your observation and the options open to you; the game waits for your answer."
CLOCKED = ("The game does not wait for you. Each message is your observation at one game tick; your answer takes effect "
           "{overhead} ticks later plus one tick for every {rate:g} tokens you write, reasoning included, and you are asked "
           "again at that moment. Until then nothing new is played for you (an attack under way goes on; prayers and gear "
           "stay as they are).")
PLANS = (" You may instead answer a JSON list of up to {plan} such objects: they are played one a tick from when your "
         "answer takes effect, until your next answer replaces what is left.")


def heads(contract: dict) -> str:
    """Each action head by name with its options, and (the macro space's) which heads are read only after another's choice."""
    out = ", ".join(f"{h['name']} (0 to {h['n'] - 1})" for h in contract["actions"]["heads"])
    deps = []
    for head, opts in (contract["actions"].get("dependencies") or {}).items():
        on = [tuple(p) for p in opts.get("1", {}).get("require_all", [])]
        deps += [f"{head} is 0 unless {o} is {k}, and then not 0" for o, k in on]
    return out + ("; " + "; ".join(deps) if deps else "")


def brief(contract: dict, tokens_per_tick: float | None = None, overhead_ticks: int = 0, plan: int = 1) -> str:
    """What the model is told once: the task and its kit, the clock, each observation entry and the actions, from the contract."""
    obs = "\n".join(f"- {e['name']} ({e['shape'][0]} numbers): {e.get('doc', '')}" + columns(e) for e in contract["observation"])
    answer = ", ".join(f'"{h["name"]}": 0' for h in contract["actions"]["heads"])
    clock = STOPPED if tokens_per_tick is None else CLOCKED.format(overhead=overhead_ticks, rate=tokens_per_tick)
    task = contract.get("task", {})
    return TASK.format(answer=answer, heads=heads(contract), observation=obs, actions=contract["actions"].get("doc", ""), task=task.get("doc", ""),
                       kit=task.get("kit", ""), clock=clock + (PLANS.format(plan=plan) if plan > 1 else ""))


class Model:
    """One model entrant."""

    def __init__(self, path: pathlib.Path, contract: dict):
        spec = json.loads(path.read_text())
        self.url, self.model, self.key = spec["url"].rstrip("/"), spec["model"], spec.get("key", "none")
        self.games, self.at_once = int(spec.get("games", 40)), int(spec.get("at_once", 4))
        self.thinking, self.timeout = bool(spec.get("thinking", False)), float(spec.get("timeout", 60))
        self.max_tokens = int(spec.get("max_tokens", 4000 if self.thinking else 120))
        self.heads = [(h["name"], h["n"]) for h in contract["actions"]["heads"]]
        # the clock: None stops it (the fight waits); else an answer lands overhead + tokens / tokens_per_tick ticks late
        self.rate = float(spec["tokens_per_tick"]) if spec.get("tokens_per_tick") else None
        self.overhead, self.plan = int(spec.get("overhead_ticks", 0)), max(1, int(spec.get("plan", 1)))
        self.brief = brief(contract, self.rate, self.overhead, self.plan)
        self.pool = ThreadPoolExecutor(self.at_once)
        self.failures = 0  # ticks a request failed or its answer could not be read
        self.error: str | None = None
        self.asks = self.tokens = 0  # what its play cost: requests, and the tokens it wrote (reasoning included)
        self.rows: dict[int, dict] = {}  # under a clock, a row's fight: its tick, when its answer lands, what is queued

    def ask(self, text: str) -> str:
        return self.asked(text)[0]

    def post(self, text: str, thinking: bool, max_tokens: int) -> tuple[str, str, int]:
        """One request: the answer, the reasoning that came with it, and the tokens written for both."""
        body = {"model": self.model, "max_tokens": max_tokens, "temperature": 0,
                "messages": [{"role": "system", "content": self.brief}, {"role": "user", "content": text}],
                "chat_template_kwargs": {"enable_thinking": thinking}}
        req = urllib.request.Request(self.url + "/chat/completions", json.dumps(body).encode(),
                                     {"Content-Type": "application/json", "Authorization": f"Bearer {self.key}"})
        with urllib.request.urlopen(req, timeout=self.timeout) as r:
            got = json.loads(r.read())
        msg = got["choices"][0]["message"]
        return msg.get("content") or "", msg.get("reasoning") or msg.get("reasoning_content") or "", int((got.get("usage") or {}).get("completion_tokens") or 0)

    def asked(self, text: str) -> tuple[str, int]:
        """The model's answer and the tokens it wrote for it (reasoning included). A thinking model whose reasoning
        used its whole allowance (max_tokens) with no answer is asked once more, thinking off, for its answer from the
        reasoning it has: qwen3.6 reasons for about 2,900 tokens over one tick left alone, and with 500, 1,500 or
        2,000 it never answered. (The Real-Time Reasoning Gym's budget forcing.)"""
        reply, reasoning, n = self.post(text, self.thinking, self.max_tokens)
        if self.thinking and not reply.strip() and reasoning:
            reply, _, more = self.post(f"{text}\n\nYour time to think is up. Your reasoning so far:\n{reasoning[-8000:]}\n\nAnswer now.", False, 200)
            n += more
        self.asks += 1; self.tokens += n
        return reply, n

    def valid(self, got: dict, mask: dict) -> list[int]:
        """One option a head from an answer: a head left out, out of range or masked now plays nothing."""
        out = []
        for name, n in self.heads:
            k = got.get(name, 0)
            ok = isinstance(k, int) and 0 <= k < n and (k >= len(mask.get(name, [])) or mask[name][k])
            out.append(k if ok else 0)
        return out

    def think(self, obs: dict, mask: dict) -> tuple[list[dict], int]:
        """Under a clock: the actions an answer carries (up to [plan]) and the tokens it cost; none when it fails."""
        try:
            reply, n = self.asked(json.dumps({"obs": obs, "mask": mask}))
            got = json.loads(re.search(r"\[.*\]|\{.*\}", reply, re.S)[0])
            plans = [g for g in (got if isinstance(got, list) else [got]) if isinstance(g, dict)][:self.plan]
            if not plans:
                raise ValueError("the answer holds no object")
            return plans, n
        except (OSError, ValueError, KeyError, IndexError, TypeError) as e:
            self.failures += 1
            self.error = f"{type(e).__name__}: {e}"[:300]
            if self.failures <= 5 or self.failures % 1000 == 0:
                log.warning("%s: %s", self.model, self.error)
            return [], 0

    def clocked(self, obs: list[dict], mask: list[dict], rows: list[int]) -> np.ndarray:
        """A tick under the clock: an answer that has landed becomes what is played and the model is asked again;
        every row plays the next action of what it has, or nothing."""
        due = []
        for o, r in zip(obs, rows):
            st = self.rows.setdefault(r, {"tick": 0, "ready": 0, "queue": [], "next": [], "at": 2.0})
            if o["events"][-1] < st["at"]:  # the ticks-into-the-fight share fell: a new fight on this row
                st.update(tick=0, ready=0, queue=[], next=[])
            st["at"] = o["events"][-1]
            if st["tick"] >= st["ready"]:
                st["queue"] = st["next"]
                due.append((o, r))
        for (o, r), (plans, n) in zip(due, self.pool.map(lambda x: self.think(x[0], mask[rows.index(x[1])]), due)):
            st = self.rows[r]
            st["next"] = plans
            st["ready"] = st["tick"] + max(1, self.overhead + math.ceil(n / self.rate))
        out = []
        for m, r in zip(mask, rows):
            st = self.rows[r]
            out.append(self.valid(st["queue"].pop(0), m) if st["queue"] else [0] * len(self.heads))
            st["tick"] += 1
        return np.asarray(out, np.int64).reshape(len(obs), len(self.heads))

    def one(self, obs: dict, mask: dict) -> list[int]:
        try:
            reply = self.ask(json.dumps({"obs": obs, "mask": mask}))
            got = json.loads(re.search(r"\{.*\}", reply, re.S)[0])
            if not isinstance(got, dict):
                raise ValueError("the answer is not an object")
        except (OSError, ValueError, KeyError, IndexError, TypeError) as e:  # the endpoint down or late, or no JSON object in its answer
            self.failures += 1
            self.error = f"{type(e).__name__}: {e}"[:300]
            if self.failures <= 5 or self.failures % 1000 == 0:
                log.warning("%s: %s", self.model, self.error)
            return [0] * len(self.heads)
        return self.valid(got, mask)

    def act(self, obs: list[dict], mask: list[dict], rows: list[int] | None = None) -> np.ndarray:
        """Actions for these rows (each row's obs and mask as lists), asked for [at_once] at a time; under a clock
        ([rows] name the fights) a row plays what has landed for it."""
        if self.rate is not None:
            return self.clocked(obs, mask, rows if rows is not None else list(range(len(obs))))
        return np.asarray(list(self.pool.map(self.one, obs, mask)), np.int64).reshape(len(obs), len(self.heads))
