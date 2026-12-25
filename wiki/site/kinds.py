"""What kind of page a title is, for the search's order and the line over a 2009 article:

  ours   written for this world (wiki/pages), a 2009 article under this world's part among them
  guide  a quest's quick guide: its quest's page speaks for it in a search
  data   made from this world's data alone, and the guides written for its engine (the 2009scape wiki's)
  2009   the RuneScape Wiki's article as it stood on 1 February 2009
  past   a 2009 article about RuneScape's own history, website and community (its updates, dates, riots, staff, novel and
         past yearly events) and the money pages worked out from 2009's prices: nothing a player here can use
"""

from __future__ import annotations

import re

PAST_TITLE = re.compile(
    r"Update:.*|\d{4}|\d{1,2} (?:January|February|March|April|May|June|July|August|September|October|November|December)"
    r"|\d{4} (?:.* event|April Fools)|April Fools' jokes|.*Money making guide/.*|(?:Trading and merchanting|Economy) guide")
PAST_CATEGORIES = frozenset((
    "dates in runescape", "game updates", "website updates", "behind the scenes updates", "technical updates", "updates",
    "customer support updates", "antique updates", "obsolete updates", "shop updates", "patch notes", "future events",
    "community", "game info", "riots", "people", "moderators", "punishments", "offences", "rules and regulations",
    "postbag from the hedge", "players' gallery", "state of play", "runescape merchandise", "runescape web applet",
    "runescape wiki", "betrayal at falador", "characters in betrayal at falador", "locations in betrayal at falador",
    "events in betrayal at falador", "glitches and errors", "items that do not exist", "creatures that do not exist"))


def categories(wikitext: str) -> set[str]:
    return {re.sub(r"[\s_]+", " ", c).strip().lower() for c in re.findall(r"\[\[\s*category\s*:\s*([^\]|]+)", wikitext, re.I)}


def kind(title: str, wikitext: str, source: dict | None, in_world: bool) -> str:
    """[in_world]: a thing of this world's (an item, a monster, a place's scenery) is on the page, so it is never past."""
    if title.endswith("/Quick guide"):
        return "guide"
    source = source or {}
    if source.get("academy"):
        return "ours"
    if "revid" not in source:
        return "data"
    if not in_world and (PAST_TITLE.fullmatch(title) or categories(wikitext) & PAST_CATEGORIES):
        return "past"
    return "2009"
