"""The caps on a real sender's mail (mailcaps.py, `mail: {caps: {day, month}}`)."""
import mailcaps


def test_shares_recipients_and_visitors_are_capped_and_staff_keep_the_reserve():
    # Given caps of 12 a day: 4 confirmations, 6 resets, 2 in reserve
    caps = mailcaps.Caps(day=12, month=100)
    # When one visitor has the site mail resets to one Gmail box under three spellings
    sent = [caps.allow("reset", to, "203.0.113.9") for to in ("a.b@gmail.com", "ab+x@gmail.com", "AB@googlemail.com", "ab@gmail.com")]
    # Then the box's third is its last; and the reset share runs out, while staff still mail from the reserve
    assert sent == ["", "", "", "its recipient"]
    assert [caps.allow("reset", f"r{i}@example.org", f"198.51.{i}.1") for i in range(4)] == ["", "", "", "the day's reset share"]
    assert caps.allow("reset", "z@example.org", "", staff=True) == ""


def test_only_a_real_sender_is_capped():
    todo = [{"kind": "confirm", "to": "a@example.org"}] * 5
    assert mailcaps.gate(mailcaps.Caps(day=3, month=10), "log", todo) == todo
    assert len(mailcaps.gate(mailcaps.Caps(day=3, month=10), "smtp", todo)) == 1
