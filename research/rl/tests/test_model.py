import json
import threading
from http.server import BaseHTTPRequestHandler, HTTPServer

from rs_rl.model import Model, brief

CONTRACT = {"observation": [{"name": "self", "shape": [2], "doc": "hitpoints, prayer"}],
            "actions": {"heads": [{"name": "attack", "n": 2}, {"name": "eat", "n": 4}], "doc": "attack 1: attack. eat 1: food."}}


def _endpoint(answers):
    """A local chat endpoint that gives [answers] in turn and keeps what it was asked."""
    asked = []

    class H(BaseHTTPRequestHandler):
        def do_POST(self):
            asked.append(json.loads(self.rfile.read(int(self.headers["Content-Length"]))))
            body = json.dumps({"choices": [{"message": {"content": answers[min(len(asked), len(answers)) - 1]}}]}).encode()
            self.send_response(200); self.send_header("Content-Length", str(len(body))); self.end_headers()
            self.wfile.write(body)

        def log_message(self, *a):
            pass

    srv = HTTPServer(("127.0.0.1", 0), H)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv, asked


def test_a_model_is_asked_each_tick_and_a_masked_or_unreadable_answer_plays_nothing(tmp_path):
    # Given an endpoint that answers a legal action, then a masked option, then no JSON at all
    srv, asked = _endpoint(['{"attack": 1, "eat": 1}', 'Sure: {"attack": 1, "eat": 2}', "I attack"])
    spec = tmp_path / "q.json"
    spec.write_text(json.dumps({"url": f"http://127.0.0.1:{srv.server_port}/v1", "model": "q", "at_once": 1}))
    m = Model(spec, CONTRACT)
    row, mask = {"self": [0.5, 1.0]}, {"attack": [1, 1], "eat": [1, 1, 0, 0]}
    try:
        # When it plays three ticks
        got = [m.act([row], [mask]).tolist() for _ in range(3)]
    finally:
        srv.shutdown()
    # Then the legal answer is played, the masked head falls to nothing, and the unreadable tick is all nothing
    assert got == [[[1, 1]], [[1, 0]], [[0, 0]]] and m.failures == 1
    # And it was told the contract once as the system message, the tick as the user's, never how to fight
    assert asked[0]["messages"][0]["content"] == brief(CONTRACT) and json.loads(asked[0]["messages"][1]["content"]) == {"obs": row, "mask": mask}


def test_the_brief_names_each_observation_number_by_index():
    from rs_rl.env import for_task, load_contract
    from rs_rl.model import brief
    c = for_task(load_contract(), "duel_tribrid")
    # Then every entry names as many columns as it has numbers, and the brief lists them by index
    assert all(len(e["columns"]) == e["shape"][0] for e in c["observation"])
    assert "18 food, 19 combo_food" in brief(c)


def test_under_a_clock_an_answer_lands_late_by_its_tokens_and_a_plan_plays_out(tmp_path, monkeypatch):
    # Given a model on a clock of 30 tokens a tick and one tick of overhead, allowed plans of two actions
    spec = tmp_path / "q.json"
    spec.write_text(json.dumps({"url": "http://nowhere/v1", "model": "q", "at_once": 1, "tokens_per_tick": 30, "overhead_ticks": 1, "plan": 2}))
    m = Model(spec, CONTRACT)
    # whose first answer costs 60 tokens (lands 3 ticks late) and is a plan: attack, then eat; its later ones cost 30 and attack
    answers = iter([('[{"attack": 1}, {"eat": 1}, {"eat": 3}]', 60)] + [('{"attack": 1}', 30)] * 9)
    monkeypatch.setattr(m, "asked", lambda text: next(answers))
    mask = {"attack": [1, 1], "eat": [1, 1, 0, 0]}
    def tick(t, eat=1):
        return m.act([{"self": [0.5, 1.0], "events": [0, 0, t / 100]}], [mask | {"eat": [1, eat, 0, 0]}], [4]).tolist()[0]
    # When the fight runs seven ticks, the food masked on the tick the plan would eat
    got = [tick(t, eat=0 if t == 4 else 1) for t in range(7)]
    # Then nothing is played until the answer lands on tick 3, its two actions play in turn (the third is over the
    # plan's length, the masked eat falls to nothing), and the next answer, asked on tick 3, lands two ticks later
    assert got == [[0, 0], [0, 0], [0, 0], [1, 0], [0, 0], [1, 0], [0, 0]]
    # And a new fight on the row (its clock back near zero) starts from nothing
    assert tick(0) == [0, 0] and "The game does not wait" in m.brief and "up to 2" in m.brief


def test_a_thinker_cut_off_mid_thought_is_asked_for_its_answer_from_what_it_has(tmp_path, monkeypatch):
    # Given a thinking model with 500 tokens to think in, whose reasoning runs out the allowance with no answer
    spec = tmp_path / "q.json"
    spec.write_text(json.dumps({"url": "http://nowhere/v1", "model": "q", "thinking": True, "max_tokens": 500}))
    m = Model(spec, CONTRACT)
    calls = []
    def post(text, thinking, max_tokens):
        calls.append((thinking, max_tokens, text))
        return ("", "low on hitpoints, food is open", 500) if thinking else ('{"eat": 1}', "", 12)
    monkeypatch.setattr(m, "post", post)
    # When it is asked a tick
    reply, n = m.asked("the tick")
    # Then it is asked again with thinking off and its reasoning, and the tokens of both count
    assert (reply, n) == ('{"eat": 1}', 512) and [c[0] for c in calls] == [True, False]
    assert "low on hitpoints, food is open" in calls[1][2] and calls[1][2].startswith("the tick")


def test_the_brief_tells_the_task_and_what_each_gear_set_is():
    from rs_rl.env import for_task, load_contract
    text = brief(for_task(load_contract(), "duel_tribrid"))
    assert "gear 3: Dragon dagger" in text and "5: Saradomin brew" in text and "the game waits for your answer" in text


def test_the_brief_of_the_macro_space_names_its_heads_their_dependencies_and_each_builds_sets():
    from rs_rl.env import for_task, load_contract
    # Given the generalist's task in the macro space
    text = brief(for_task(load_contract(), "duel_macro_mixed"))
    # Then the answer and the heads are the macro ones, by name, with the dependencies between them
    assert '"attack": 0, "melee": 0, "mage": 0' in text and "farcast (0 to 6)" in text
    assert "melee is 0 unless attack is 3, and then not 0" in text and "farcast is 0 unless move is 3" in text
    # And the kit names each build's set for each attack (the pure has no magic set) and that a timeout loses for both
    assert "PURE: attack 1 (magic) wears: none (closed)" in text and "melee 5: Dragon dagger" in text and "loss for both" in text
