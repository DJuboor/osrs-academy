"""The language turn trained on trip outcomes (R8): the LM arm's own head answers the planner's
turn (rs_rl.moe_eval.PLAN: which boss, whether to bank after), and GRPO (group-relative policy optimisation, no critic)
moves it toward the plans whose trips killed more.

Since 11-27 the turn is about an account (`--accounts`): its levels, gear, supplies, familiar and which bosses are open
to it, so the best choice differs from prompt to prompt. `--draw N` writes N accounts drawn over those factors; an eval's
boss trips for each account against every boss (`python -m rs_rl.moe_eval boss --accounts`) are the outcomes. A step
draws one training account and a set of open bosses, samples a group of answers, and pays each the kills of a real trip
that account fought against the boss it names (the fighting policy's own outcome, not a table of guesses); a locked
boss, one with no trips, or an answer that does not parse scores -1. The advantage is the reward less the group's mean,
over its spread; the loss is minus the advantage times the answer's mean token log probability (the prompt's tokens
carry no gradient).

Scored before and after on held-out accounts (`--held`) and the training ones, each with fixed draws of open bosses:
how often the plan names the oracle's boss (the open boss whose trips killed most for that account), the regret (the
oracle's kills a trip less the chosen boss's), and the chosen boss's kills, beside choosing at random among the open
bosses and the best fixed boss (the training accounts' best on average, where open).

Run on the host with the llm group, under the memory cap: uv run python -m rs_rl.plan_rl --checkpoint <lm u*.pt>
--trips <fights.jsonl> --entrant moe-4-u150 --accounts accounts.json --out <dir>
"""
from __future__ import annotations

import argparse
import json
import logging
import pathlib
import random
import re
import time

import numpy as np
import torch

from .env import load_contract
from .moe_eval import BOSS_NAMES, PLAN
from .unified import BOSS_TASK, load_net

log = logging.getLogger("rs_rl.plan_rl")

FACTORS = {"melee": (99, 85, 70), "ranged": (99, 85, 70), "defence": (99, 80, 65), "prayer": (99, 70, 45),
           "gear": ("kit", "rune"), "supplies": (1.0, 0.6, 0.3), "familiar": ("yak", "unicorn", "none")}
GEAR = {"kit": "each kit's own armour as listed", "rune": "each kit's weapons, but a mid-level account's armour: rune full helm, platebody, "
        "platelegs and boots for melee (no Verac's set), coif and black d'hide for ranged, amulet of power, obsidian cape (cape of legends for "
        "ranged), black d'hide vambraces, no ring"}
FAMILIAR = {"yak": "a pack yak carrying spare food and potions", "unicorn": "a unicorn stallion whose Healing Aura heals 15%", "none": "none"}


def draw(n: int, seed: int) -> list[dict]:
    """n accounts drawn uniformly over FACTORS, each with env_reset's `account` and familiar."""
    rng = random.Random(seed)
    out = []
    for i in range(n):
        f = {k: rng.choice(v) for k, v in FACTORS.items()}
        out.append({"id": f"a{i:02d}", **f, "account": {
            "stats": {"Attack": f["melee"], "Strength": f["melee"], "Defence": f["defence"], "Ranged": f["ranged"], "Prayer": f["prayer"]},
            "gear": f["gear"], "supplies": f["supplies"]}})
    return out


def describe(acc: dict, open_: list[str]) -> str:
    return (f"Your account: Attack and Strength {acc['melee']}, Defence {acc['defence']}, Ranged {acc['ranged']}, Prayer {acc['prayer']} "
            f"(Piety needs 70 Prayer and 70 Defence, Eagle Eye 44), Hitpoints 99, Summoning 99. Gear: {GEAR[acc['gear']]}. Supplies: "
            f"{round(acc['supplies'] * 100)}% of each kit's food and potions. Familiar: {FAMILIAR[acc['familiar']]}. Open to you: "
            f"{', '.join(open_)}; the other bosses are locked.")


def prompt(acc: dict | None = None, open_: list[str] | None = None) -> str:
    """The planner's turn as moe_eval.plan asks it, with an account and its open bosses when given."""
    task = next(t for t in load_contract()["tasks"] if t["name"] == BOSS_TASK)
    open_ = sorted(open_ or BOSS_NAMES)
    kit = "The kits: " + task.get("kit", "") + (" " + describe(acc, open_) if acc else "")
    return PLAN.format(bosses="; ".join(f"{k}: {v}" for k, v in BOSS_NAMES.items()), kit=kit, names=open_)


def trips(path: pathlib.Path, entrant: str) -> dict[str | None, dict[str, list[float]]]:
    """Kills of each recorded trip by account (None: no account) and boss, for one entrant of an eval's fights.jsonl
    (an account's trips are entered as <entrant>@<account>)."""
    out: dict[str | None, dict[str, list[float]]] = {}
    for line in path.read_text().splitlines():
        r = json.loads(line)
        if r.get("entrant", "").split("@")[0] == entrant and r.get("trip"):
            out.setdefault(r.get("account"), {}).setdefault(r["boss"], []).append(float(r.get("kills", 0)))
    return out


def choice(text: str) -> str | None:
    """The boss an answer names, or None when it does not parse or names none of them."""
    got = re.search(r"\{.*\}", text, re.S)
    try:
        boss = json.loads(got[0]).get("boss") if got else None
    except (json.JSONDecodeError, AttributeError):
        return None
    return boss if isinstance(boss, str) and boss in BOSS_NAMES else None


def reward(text: str, kills: dict[str, list[float]], rng: np.random.Generator, open_: list[str] | None = None) -> float:
    boss = choice(text)
    if boss is None or not kills.get(boss) or (open_ is not None and boss not in open_):
        return -1.0
    return float(rng.choice(kills[boss]))


def score(picks: list[str | None], kills: dict[str, list[float]], open_: list[str], fixed: list[str]) -> dict:
    """One prompt's picks against the oracle (the open boss whose trips killed most; any boss tied with it matches, as
    on an account no boss gives a kill): match, regret and kills a trip, beside random among the open bosses and the
    best fixed boss ([fixed]: bosses best first). A locked or unparsed pick counts as no kills and full regret."""
    mean = {b: float(np.mean(kills[b])) for b in open_ if kills.get(b)}
    top = max(mean.values())
    got = [mean.get(p, 0.0) for p in picks]
    return {"match": float(np.mean([p in mean and mean[p] == top for p in picks])), "kills": float(np.mean(got)), "regret": top - float(np.mean(got)),
            "oracle": top, "random": float(np.mean(list(mean.values()))), "fixed": mean[next(b for b in fixed if b in mean)],
            "valid": float(np.mean([p in mean for p in picks]))}


def opens(rng: random.Random) -> list[str]:
    """A draw of the bosses open to an account: two to all five."""
    return sorted(rng.sample(sorted(BOSS_NAMES), rng.randint(2, len(BOSS_NAMES))))


class Planner:
    """The LM arm's language path: samples answers to a prompt, and their mean token log probabilities."""

    def __init__(self, checkpoint: str, args: argparse.Namespace):
        self.net = load_net(checkpoint, "cuda")
        self.lm, self.tok, self.args = self.net.trunk.lm, self.net.trunk.tok, args
        self.pad = self.tok.pad_token_id if self.tok.pad_token_id is not None else self.tok.eos_token_id

    def sample(self, text: str, k: int) -> tuple[torch.Tensor, int, list[str]]:
        chat = self.tok.apply_chat_template([{"role": "user", "content": text}], tokenize=False, add_generation_prompt=True, enable_thinking=False)
        ids = self.tok(chat, return_tensors="pt").to("cuda")["input_ids"]
        self.lm.eval()
        with torch.no_grad():  # a few answers at a time: a long prompt's cache times the group is the memory
            parts = [self.lm.generate(ids, do_sample=True, temperature=self.args.temperature, max_new_tokens=self.args.max_new_tokens,
                                      num_return_sequences=min(self.args.chunk, k - j), use_cache=True, pad_token_id=self.pad)
                     for j in range(0, k, self.args.chunk)]
        width = max(p.shape[1] for p in parts)
        gen = torch.cat([torch.nn.functional.pad(p, (0, width - p.shape[1]), value=self.pad) for p in parts])
        torch.cuda.empty_cache()
        n = ids.shape[1]
        return gen, n, [self.tok.decode(g[n:], skip_special_tokens=True) for g in gen]


def evaluate(pl: Planner, accounts: list[dict], table: dict, fixed: list[str], k: int, seed: int) -> dict:
    """Mean of score() over each account with four fixed draws of open bosses, k sampled answers each."""
    rng, rows = random.Random(seed), []
    for acc in accounts:
        for _ in range(4):
            open_ = opens(rng)
            _, _, answers = pl.sample(prompt(acc, open_), k)
            rows.append(score([choice(a) for a in answers], table[acc["id"]], open_, fixed))
    return {key: round(float(np.mean([r[key] for r in rows])), 3) for key in rows[0]} | {"prompts": len(rows)}


def train(args: argparse.Namespace) -> dict:
    out = pathlib.Path(args.out); out.mkdir(parents=True, exist_ok=True)
    if args.mem_cap_gb:
        torch.cuda.set_per_process_memory_fraction(args.mem_cap_gb * 2 ** 30 / torch.cuda.get_device_properties(0).total_memory)
    rng, pick = np.random.default_rng(args.seed), random.Random(args.seed)
    torch.manual_seed(args.seed)
    table = trips(pathlib.Path(args.trips), args.entrant)
    accounts = json.loads(pathlib.Path(args.accounts).read_text()) if args.accounts else [None]
    accounts = [a for a in accounts if a is None or a["id"] in table]
    held, train_ = (accounts[-args.held:], accounts[:-args.held]) if args.accounts else ([], accounts)
    means = {b: np.mean([np.mean(table[a["id"] if a else None][b]) for a in train_ if table[a["id"] if a else None].get(b)]) for b in BOSS_NAMES}
    fixed = sorted((b for b in means if not np.isnan(means[b])), key=lambda b: -means[b])
    log.info("accounts %d (held out %d); bosses by training accounts' kills a trip: %s", len(accounts), len(held), {b: round(float(means[b]), 2) for b in fixed})
    pl = Planner(args.checkpoint, args)
    lm = pl.lm
    lora = [p for n, p in lm.named_parameters() if n.endswith((".a", ".b"))]
    for p in lora:
        p.requires_grad_(True)
    opt = torch.optim.Adam(lora, lr=args.lr)
    report = {}
    if args.accounts:
        report["before"] = {"held": evaluate(pl, held, table, fixed, args.eval_k, 7), "train": evaluate(pl, train_, table, fixed, args.eval_k, 8)}
        log.info("before: %s", json.dumps(report["before"]))
    rows = []
    for step in range(1, args.steps + 1):
        t0 = time.perf_counter()
        acc = pick.choice(train_)
        open_ = opens(pick) if acc else sorted(BOSS_NAMES)
        kills = table[acc["id"] if acc else None]
        gen, n_prompt, answers = pl.sample(prompt(acc, open_), args.group)
        r = np.array([reward(a, kills, rng, open_) for a in answers], np.float32)
        adv = (r - r.mean()) / (r.std() + 1e-6)
        lm.train()
        opt.zero_grad()
        for i in range(len(gen)):  # one answer at a time: the prompt's activations are the memory
            seq = gen[i:i + 1]
            keep = seq[0, n_prompt:] != (pl.tok.pad_token_id if pl.tok.pad_token_id is not None else -1)
            logits = lm(seq).logits[0, n_prompt - 1:-1].float()
            lp = torch.log_softmax(logits, -1).gather(-1, seq[0, n_prompt:, None]).squeeze(-1)
            lp = (lp * keep).sum() / keep.sum().clamp(min=1)
            (-float(adv[i]) * lp / len(gen)).backward()
        torch.nn.utils.clip_grad_norm_(lora, 1.0)
        opt.step()
        picks = [choice(a) for a in answers]
        row = {"step": step, "account": acc["id"] if acc else None, "open": open_, "reward": round(float(r.mean()), 3),
               "valid": round(float(np.mean([p is not None for p in picks])), 3), "picks": {b: picks.count(b) for b in sorted(set(p for p in picks if p))},
               "seconds": round(time.perf_counter() - t0, 1), "example": answers[0][:200]}
        rows.append(row)
        log.info("%s", json.dumps(row))
        with open(out / "plan_rl.jsonl", "a") as f:
            f.write(json.dumps(row) + "\n")
    sd = {k: v for k, v in pl.net.state_dict().items() if not k.startswith("trunk.lm.") or k.endswith((".a", ".b"))}
    torch.save({"net": sd, "config": pl.net.config, "arch": "entity", "plan_rl": vars(args)}, out / "plan.pt")
    if args.accounts:
        report["after"] = {"held": evaluate(pl, held, table, fixed, args.eval_k, 7), "train": evaluate(pl, train_, table, fixed, args.eval_k, 8)}
        log.info("after: %s", json.dumps(report["after"]))
        (out / "eval.json").write_text(json.dumps(report | {"fixed": fixed}, indent=1))
    return report or rows[-1]


def parser() -> argparse.ArgumentParser:
    ap = argparse.ArgumentParser()
    ap.add_argument("--draw", type=int, default=0, help="write this many accounts (FACTORS) to --accounts and stop")
    ap.add_argument("--checkpoint", help="an LM-arm checkpoint (rs_rl.unified --trunk lm)")
    ap.add_argument("--trips", help="an eval's fights.jsonl holding the fighting checkpoint's trips by boss (and account)")
    ap.add_argument("--entrant", help="the fighting checkpoint's name in that file")
    ap.add_argument("--accounts", default=None, help="a JSON list of accounts (--draw); none: the one prompt, every boss open")
    ap.add_argument("--held", type=int, default=6, help="accounts held out of training (the list's last)")
    ap.add_argument("--eval-k", type=int, default=8, help="answers sampled for each eval prompt")
    ap.add_argument("--out", default="out")
    ap.add_argument("--steps", type=int, default=40)
    ap.add_argument("--group", type=int, default=16, help="answers sampled a step")
    ap.add_argument("--chunk", type=int, default=4, help="answers generated at once")
    ap.add_argument("--lr", type=float, default=1e-5)
    ap.add_argument("--temperature", type=float, default=1.0)
    ap.add_argument("--max-new-tokens", type=int, default=80)
    ap.add_argument("--mem-cap-gb", type=float, default=6.0)
    ap.add_argument("--seed", type=int, default=1)
    return ap


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s")
    args = parser().parse_args()
    if args.draw:
        pathlib.Path(args.accounts).write_text(json.dumps(draw(args.draw, args.seed), indent=1))
        return
    train(args)


if __name__ == "__main__":
    main()
