"""R17's online diagnosis: the probe, the edit and the cause they give, on heads whose use of the fact is known."""
import json

import pytest

torch = pytest.importorskip("torch")

from rs_rl.diagnose import cause, diagnose, edit, probe, record  # noqa: E402


class ToyHeads(torch.nn.Module):
    """moe.Heads' interface, two heads of two options: head 0's option 1 has logit `use` x (summary[:, 0] - 2), head 1 is flat."""

    def __init__(self, use: float):
        super().__init__()
        self.use = use

    def forward(self, summary, actors, mask, actions=None, sample=True):
        logits = torch.stack([torch.zeros(len(summary)), self.use * (summary[:, 0] - 2)], -1)
        lp = torch.stack([logits.log_softmax(-1), torch.full((len(summary), 2), -0.6931)], 1)  # (rows, head, option)
        acts = lp.argmax(-1) if actions is None else actions
        logp = lp.gather(-1, acts[..., None]).squeeze(-1).sum(-1)
        return acts, logp, -(lp.exp() * lp).sum(-1)


def rows(n=2000, seed=0):
    g = torch.Generator().manual_seed(seed)
    summary = torch.randn(n, 8, generator=g)
    return summary, torch.zeros(n, 3, 4), torch.ones(n, 4), summary[:, 0] > 0.5


def test_a_fact_in_the_summary_is_decoded_and_noise_is_not():
    summary, _, _, fact = rows()
    assert probe(summary, fact)["decoded"]
    noise = torch.rand(len(summary), generator=torch.Generator().manual_seed(1)) > 0.7
    assert probe(summary, noise)["score"] < 0.6


def test_the_edit_moves_an_action_that_uses_the_fact_and_not_one_that_ignores_it():
    summary, actors, mask, fact = rows()
    direction = probe(summary, fact)["direction"]
    used = edit(ToyHeads(1.0), (summary, actors, mask), direction, fact, head=0, option=1)
    ignored = edit(ToyHeads(0.0), (summary, actors, mask), direction, fact, head=0, option=1)
    assert used > 0.5 and abs(ignored) < 1e-4


def test_each_reading_names_its_cause():
    assert cause(0.6, 2.0, 0.3, 0.1, higher_is_better=False) == "cannot see"
    assert cause(0.9, 0.1, 0.3, 0.1, higher_is_better=False) == "does not act"
    assert cause(0.9, float("nan"), None, 0.1, higher_is_better=False) == "does not act"  # no row to edit: no evidence
    assert cause(0.9, 2.0, 0.3, 0.1, higher_is_better=False) == "acts badly"
    assert cause(0.5, 0.0, 0.05, 0.1, higher_is_better=False) == "skilled"


def test_a_diagnosis_reads_the_heads_inputs_off_a_forward_pass_and_is_recorded(tmp_path):
    summary, actors, mask, fact = rows()
    heads = ToyHeads(0.0)  # sees the fact (it is in the summary) and never acts on it
    readings = diagnose(heads, lambda: heads(summary, actors, mask),
                        {"low_eat": {"fact": fact, "head": 0, "option": 1, "measure": 0.4, "bar": 0.1, "higher": False}})
    assert readings["low_eat"]["cause"] == "does not act" and readings["low_eat"]["probe"] >= 0.75
    record(tmp_path, 5, 1000, readings)
    record(tmp_path, 10, 2000, readings)
    doc = json.loads((tmp_path / "skills.json").read_text())
    assert [r["update"] for r in doc["rows"]] == [5, 10] and doc["rows"][0]["skills"]["low_eat"]["rows"] == int(fact.sum())


def test_the_networks_own_heads_are_diagnosed_as_they_are():
    from rs_rl.entity import ACTORS, NAMES, SIZES
    from rs_rl.moe import Heads

    # Given the union heads both networks hand their summary to, untrained
    torch.manual_seed(0)
    heads = Heads(16)
    summary = torch.randn(512, 16)
    actors, mask = torch.randn(512, ACTORS, 16), torch.ones(512, sum(SIZES))
    skills = {"low_eat": {"fact": summary[:, 0] > 0, "head": NAMES.index("food"), "option": 1, "bar": 0.1, "higher": False}}
    # Then the reading runs on them and names a cause (the fact is in the summary: it is decoded)
    out = diagnose(heads, lambda: heads(summary, actors, mask), skills)["low_eat"]
    assert out["probe"] >= 0.75 and out["cause"] in ("does not act", "acts badly") and out["edit"] is not None
