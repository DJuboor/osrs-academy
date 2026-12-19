"""A Bench session to read (rs_rl.benchtrace): its transcript short, the bot's code never in it, no secret either."""
import json

from rs_rl.benchtrace import stops_of, with_stops, census, one_line, scrubbed, spans, transcript

YARDSTICK = ('rated 813 (780-850) on 128 public seeds, the baseline at 1000; measured 21% completed (the baseline 59% completed)\n'
             '{\n "rating": 812.7,\n "against_baseline": {"won": 29}\n}\n\n[stdout]\nrated 813 ...')
BOT = "class Bot:\n    def step(self, view):\n        return {'prayer': 3}  # SECRET_STRATEGY\n"
TOKEN = "sk-ant-oat01-" + "Zq7" * 30


def step(n: int, t: str, message: str = "", calls: tuple = (), outs: tuple = (), why: str = "") -> dict:
    return {"step_id": n, "source": "agent", "timestamp": f"2026-12-15T21:{t}.000Z", "message": message, "reasoning_content": why,
            "tool_calls": [{"tool_call_id": f"c{n}{i}", "function_name": f, "arguments": a} for i, (f, a) in enumerate(calls)],
            "observation": {"results": [{"source_call_id": f"c{n}{i}", "content": o} for i, o in enumerate(outs)]}}


def trajectory() -> dict:
    return {"final_metrics": {"total_cost_usd": 0.3449, "total_steps": 6}, "steps": [
        {"step_id": 1, "source": "user", "timestamp": "2026-12-15T21:00:00.000Z", "message": "Write a bot."},
        step(2, "00:01", "Reading the guide first.", [("Bash", {"command": "academy clock", "description": "Show the clock"})],
             ["29.9 minutes left of the session's 30 (0.1 gone)"], why=f"The key might be {TOKEN}."),
        step(3, "00:30", "", [("Write", {"file_path": "/app/bot.py", "content": BOT}),
                              ("Bash", {"command": f"cat > /app/helper.py <<'EOF'\n{BOT}EOF"}),
                              ("Bash", {"command": f"cd /tmp/h && cat > trace.py <<'EOF'\n{BOT}EOF"}),
                              ("Bash", {"command": f"env | grep KEY; echo ANTHROPIC_API_KEY={TOKEN}"})],
             ["ok", "", "", f"CLAUDE_CODE_OAUTH_TOKEN={TOKEN}\nOPENROUTER_API_KEY=sk-or-v1-abcdef0123456789abcdef"]),
        step(4, "01:00", "", [("Bash", {"command": "timeout 300 academy yardstick /app/bot.py jad"})], [YARDSTICK]),
        step(5, "02:24", f"The bot rates 813 against the baseline.\n```python\n{BOT}```", [("Write", {"path": "/app/bot.py", "file_text": BOT})]),
        step(6, "13:42", "bot.py is in place.\n\nIt rates 813 on the public seeds."),
    ]}


def test_a_session_reads_as_words_calls_measurements_and_the_hand_in_in_time_order():
    # Given a session that reads, writes, measures and hands in
    got = transcript(trajectory())
    rows = got["rows"]
    # Then each row is a moment, seconds from the start, of its kind, calls the agent made without a word between one run
    assert [r["k"] for r in rows] == ["say", "run", "measured", "run", "handin"]
    assert [r["t"] for r in rows] == [1, 1, 144, 144, 822] and len(rows[1]["calls"]) == 6
    # the yardstick's rating, read where the agent first speaks after it, with its words
    assert rows[2]["m"] == [{"rating": 813.0, "said": "measured 21% completed"}] and rows[2]["text"].startswith("The bot rates 813")
    # the hand-in its first paragraph, the rest kept apart; the run's steps, cost and minutes
    assert rows[-1]["text"] == "bot.py is in place." and rows[-1]["more"] == "It rates 813 on the public seeds."
    assert (got["steps"], got["cost_usd"], got["seconds"], got["metric"], got["version"]) == (6, 0.3449, 822, "rating", 2)
    # and a quiet call to the game's own commands keeps its output's last line
    assert rows[1]["calls"][0] == {"n": "Bash", "c": "academy clock", "d": "Show the clock", "o": "29.9 minutes left of the session's 30 (0.1 gone)"}


def test_a_rating_is_read_however_the_session_prints_it():
    # Given a session that puts the yardstick in a script of its own, runs that, then reads a rating it printed no way we know
    ys = "cat > /tmp/ys.sh <<'EOF'\nacademy yardstick $1 jad | python3 -c 'print(j)'\nEOF\nchmod +x /tmp/ys.sh"
    traj = {"steps": [
        step(1, "00:01", "", [("Bash", {"command": ys})], [""]),
        step(2, "00:10", "", [("Bash", {"command": "for b in a b; do /tmp/ys.sh $b.py; done"})], ["a.py 1294 [1249, 1334] win 0.8\nb.py 1169 [1120, 1210] win 0.7"]),
        step(3, "00:40", "a leads; its full schedule next.", [("Bash", {"command": "/tmp/ys.sh a.py --full"})], ["1,253"]),
        step(4, "01:00", "It holds: **1253** (1230–1275), 12 (3-40) kills.", [("Bash", {"command": "seq 5 | head; echo '900 [880, 920]'"})], ["900 [880, 920]"]),
        step(5, "02:00", "Done.")]}
    # Then each is a measurement of its own moment, from the output or else the words on it; a call that measures nothing is none
    assert [(r["t"], [m["rating"] for m in r["m"]]) for r in transcript(traj)["rows"] if r["k"] == "measured"] == [(39, [1294.0, 1169.0]), (59, [1253.0])]


def test_a_sessions_time_goes_to_thinking_writing_and_running():
    # Given the agent's own log: a thought, words and a call, its answer, a thought and the last words
    line = lambda t, kind, *blocks: {"type": kind, "timestamp": f"2026-12-15T21:00:{t:02d}.000Z", "message": {"content": [{"type": b} for b in blocks]}}  # noqa: E731
    got = spans([line(0, "user", "text"), line(10, "assistant", "thinking"), line(12, "assistant", "text"), line(15, "assistant", "tool_use"),
                 line(40, "user", "tool_result"), line(41, "assistant", "thinking"), line(44, "assistant", "text")])
    assert got == [["think", 0, 10], ["write", 10, 15], ["run", 15, 40], ["think", 40, 41], ["write", 41, 44]]


def test_the_hand_in_keeps_a_long_report_whole_up_to_the_cap():
    # Given a final report of 5,000 characters, longer than a step's usual words
    traj = trajectory()
    traj["steps"][-1]["message"] = "bot.py is in place.\n\n" + "x" * 5000
    # Then the fold holds all of it
    assert len(transcript(traj)["rows"][-1]["more"]) == 5000


def test_the_bot_and_what_it_imports_show_only_as_written_published_at_season_end():
    # Given a session that writes the bot, a helper beside it and a harness outside /app, and quotes the bot in its words
    got = transcript(trajectory())
    text = json.dumps(got)
    # Then no line of the bot's code is anywhere in the trace
    assert "SECRET_STRATEGY" not in text and "def step" not in text
    # and each write is its file's name: the bot by version, what it can import marked as published at season end
    lines = [c["c"] for r in got["rows"] if r["k"] == "run" for c in r["calls"]]
    assert lines[1:4] == ["wrote bot.py (v1), published at season end", "wrote helper.py, published at season end", "wrote trace.py"]
    assert lines[-1] == "wrote bot.py (v2), published at season end"
    assert "(code)" in got["rows"][2]["text"]


def test_a_bot_written_in_a_quoted_string_is_left_out():
    # Given a bot put in a file by a shell function's printf, whole and cut off, and a one-liner with no bot in it
    cmd = "cd /app/work; mk() { NAME=$1; printf 'import m\\nclass Bot(m.Bot):\\n    wait = 7\\n' > $NAME.py; }; mk a"
    assert one_line(cmd) == "cd /app/work; mk() { NAME=$1; printf (code) > $NAME.py; }; mk a"
    assert one_line(cmd[:cmd.index("wait")]).endswith("printf (code)")
    assert one_line("python3 -c 'import json; print(json.load(open(1)))'") == "python3 -c 'import json; print(json.load(open(1)))'"


def test_no_token_or_key_reaches_the_trace():
    # Given a session whose reasoning, commands and outputs carry a token and keys
    text = json.dumps(scrubbed(transcript(trajectory())))
    # Then none of them is written
    assert TOKEN not in text and "sk-ant-" not in text and "sk-or-v1" not in text and "Zq7Zq7" not in text
    assert "ANTHROPIC_API_KEY=[redacted]" in text


def test_a_sessions_census_says_when_it_wrote_measured_and_stopped_and_what_failed_most():
    # Given a session that fails one import twice and a command once, between its write, its measurement and its hand-in
    t = trajectory()
    t["steps"][4:4] = [step(7, "05:00", "", [("Bash", {"command": "python -c 'import academy_league'"})] * 2,
                            ["Traceback (most recent call last):\n  File x\nModuleNotFoundError: No module named 'academy_league'"] * 2),
                       step(8, "06:00", "", [("Bash", {"command": "academy nope"})], ["[error] tool reported failure"])]
    t["steps"][-3]["observation"]["results"][0]["extra"] = {"tool_result_is_error": True}
    got = census(t)
    # Then its marks are seconds from the start, the clock's last reading, and its failures, the most repeated first
    assert got["first"] == {"bot": 30, "yardstick": 60, "versus": None, "practice": None} and got["stopped"] == 822 and got["left"] == 29.9
    assert got["failed"] == 3 and got["repeated"] == [("ModuleNotFoundError: No module named 'academy_league'", 2), ("academy nope", 1)]


def test_every_stop_with_time_left_shows_in_the_trace_in_time_order(tmp_path):
    # Given a session sent back to work once and let stop the second time
    (tmp_path / "stops.jsonl").write_text(
        json.dumps({"elapsed_s": 300.4, "fraction": 0.167, "message": "Done.", "sent_back": True, "why": "time left"}) + "\n"
        + json.dumps({"elapsed_s": 1700.0, "fraction": 0.944, "message": "Done again.", "sent_back": False, "why": "under 2 minutes left"}) + "\n")
    stops = stops_of(tmp_path)
    # Then each is a row at its second, between the rows around it
    rows = with_stops([{"t": 100, "k": "say"}, {"t": 300, "k": "run"}, {"t": 900, "k": "say"}], stops)
    assert [(r["t"], r["k"]) for r in rows] == [(100, "say"), (300, "run"), (300, "stop"), (900, "say"), (1700, "stop")]
    assert stops[0] == {"t": 300, "k": "stop", "f": 0.167, "back": True, "why": "time left", "text": "Done."}
    assert stops_of(tmp_path / "none") == []

