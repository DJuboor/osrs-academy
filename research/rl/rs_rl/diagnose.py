"""R17's online diagnosis: why a skill is missing, read from the network as it trains (rl/experiments.jsonl r17-prereg).

A skill is a fact the fight shows (own hitpoints low, the opponent frozen), the action it calls for (a head's option)
and a measure of the fighter doing it. Three causes, each with its own remedy:

- cannot see: a linear probe from what the heads read (moe.Heads' summary: both the token and the ego network hand
  their heads one) cannot tell the fact from its absence on held-out rows;
- sees it and does not act: the probe can, but moving the summary along the probe's direction (the fact made
  stronger) does not raise the action's log-probability;
- acts on it badly: both hold and the skill's measure is still short of its bar.

`capture` records the heads' inputs on a forward pass of the policy over a fixed probe set of rows; `probe`, `edit`
and `cause` are the three readings, `diagnose` all of them for every skill, as rs_rl.fast writes them to
<run>/skills.json every --diagnose-every updates. The bars are the pre-registration's.
"""
from __future__ import annotations

import json
import pathlib
from collections.abc import Callable
from contextlib import contextmanager

import torch

PROBE_BAR = 0.75  # held-out balanced accuracy of the probe: the fact is decoded at or above it (chance 0.5)
EDIT_BAR = 0.5  # nats the skill action's log-probability rises under the edit: acted on at or above it
EDIT_SIGMAS = 2.0  # the edit: the summary moved this many standard deviations of its probe projection


@contextmanager
def capture(heads: torch.nn.Module, keep_grad: bool = False):
    """Records the inputs of every call of [heads] (summary, actors, mask) while the block runs; with [keep_grad] as
    they are (an auxiliary loss on the summary trains the trunk through them), else detached."""
    seen: list[tuple[torch.Tensor, ...]] = []
    hook = heads.register_forward_pre_hook(lambda _m, args: seen.append(tuple(a if keep_grad else a.detach() for a in args[:3])))
    try:
        yield seen
    finally:
        hook.remove()


def probe(features: torch.Tensor, fact: torch.Tensor, steps: int = 200, l2: float = 1e-3) -> dict:
    """A logistic probe of [fact] (bool, a row each) from [features], fitted on the even rows and scored on the odd:
    held-out balanced accuracy and the unit direction (in the features' own units) that raises the fact."""
    x, y = features.float(), fact.float()
    mu, sd = x[0::2].mean(0), x[0::2].std(0) + 1e-6
    z = (x - mu) / sd
    w = torch.zeros(x.shape[1], device=x.device, requires_grad=True)
    b = torch.zeros((), device=x.device, requires_grad=True)
    opt = torch.optim.LBFGS([w, b], max_iter=steps, line_search_fn="strong_wolfe")
    pos = y[0::2].mean().clamp(1e-3, 1 - 1e-3)
    weight = torch.where(y[0::2] > 0, 0.5 / pos, 0.5 / (1 - pos))  # balanced: a rare fact counts as much as its absence

    def loss() -> torch.Tensor:
        opt.zero_grad()
        out = torch.nn.functional.binary_cross_entropy_with_logits(z[0::2] @ w + b, y[0::2], weight=weight) + l2 * w.pow(2).sum()
        out.backward()
        return out

    opt.step(loss)
    with torch.no_grad():
        guess, truth = (z[1::2] @ w + b) > 0, y[1::2] > 0
        rates = [guess[truth].float().mean(), (~guess[~truth]).float().mean()]  # each class's recall; an empty one is NaN
        score = float(torch.stack(rates).nanmean())
        direction = w / sd  # back in the summary's units
        direction = direction / direction.norm().clamp_min(1e-9)
    return {"score": round(score, 4), "direction": direction.detach(), "decoded": score >= PROBE_BAR}


def edit(heads: torch.nn.Module, inputs: tuple[torch.Tensor, ...], direction: torch.Tensor, rows: torch.Tensor,
         head: int, option: int, sigmas: float = EDIT_SIGMAS) -> float:
    """The mean rise in log-probability of [head] taking [option] (every other head as drawn) when the summary of the
    [rows] is moved [sigmas] standard deviations of its projection along [direction]: does the fact, made stronger
    where it holds, move the action? Read on the rows where the policy's likeliest choice is not the option (there
    the skill is missing; a row already taking it has little log-probability left to gain), else on them all."""
    summary, actors, mask = inputs
    if not rows.any():
        return float("nan")
    with torch.no_grad():
        best, _, _ = heads(summary[rows], actors[rows], mask[rows], sample=False)
        missing = rows.clone()
        missing[rows] = best[:, head] != option
        if missing.any():
            rows = missing
        s, a, m = summary[rows], actors[rows], mask[rows]
        drawn, _, _ = heads(s, a, m, sample=False)
        acts = drawn.clone()
        acts[:, head] = option
        _, before, _ = heads(s, a, m, acts)
        step = sigmas * (summary @ direction).std().clamp_min(1e-6)
        _, after, _ = heads(s + step * direction, a, m, acts)
    return float((after - before).mean())


def cause(probe_score: float, edit_rise: float, measure: float | None, bar: float, higher_is_better: bool) -> str:
    """The pre-registered reading of one skill."""
    if measure is not None and (measure >= bar if higher_is_better else measure <= bar):
        return "skilled"
    if probe_score < PROBE_BAR:
        return "cannot see"
    if not edit_rise >= EDIT_BAR:  # a NaN (no row where the fact holds) is no evidence of acting
        return "does not act"
    return "acts badly"


def diagnose(heads: torch.nn.Module, forward: Callable[[], None], skills: dict[str, dict]) -> dict[str, dict]:
    """Every skill's reading on one probe set: [forward] runs the policy over it (its heads called once, on all its
    rows); each skill gives `fact` (a bool a row), `head` and `option` (its action), and its training measure as
    `measure`, `bar` and `higher` (whether more is better; None while unmeasured)."""
    with capture(heads) as seen:
        forward()
    inputs = seen[0]
    out = {}
    for name, sk in skills.items():
        with torch.enable_grad():  # the probe's fit, whatever the caller's grad mode
            p = probe(inputs[0], sk["fact"])
        rise = edit(heads, inputs, p["direction"], sk["fact"].bool(), sk["head"], sk["option"])
        out[name] = {"probe": p["score"], "edit": None if rise != rise else round(rise, 4), "measure": sk.get("measure"),
                     "cause": cause(p["score"], rise, sk.get("measure"), sk["bar"], sk.get("higher", True)),
                     "rows": int(sk["fact"].sum())}
    return out


def record(run: pathlib.Path, update: int, samples: int, readings: dict[str, dict]) -> None:
    """Appends one reading to <run>/skills.json ({"rows": [{update, samples, skills}]}), the Arena's skill measures."""
    f = run / "skills.json"
    doc = json.loads(f.read_text()) if f.exists() else {"rows": []}
    doc["rows"].append({"update": update, "samples": samples, "skills": readings})
    f.write_text(json.dumps(doc, indent=1))
