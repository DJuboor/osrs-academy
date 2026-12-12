"""Alts: scripted accounts a character owns, named `<owner> <role><n>`, each running one library skill or one script
the character wrote. The character's own bot (a script running on itself in the background) is managed the same
way under its own name."""

from __future__ import annotations

import json
import re
import time
from typing import Any

from agent.resident.config import NAME_RE, ROLE_RE, CharacterConfig
from agent.resident.skills_adapter import SkillHandle, Skills, _render
from agent.resident.state import CharacterState
from agent.resident.world import World

RELAUNCH_AFTER_S = 300  # a script that crashed after running this long is started again (a transient failure)
RELAUNCH_MAX = 3  # times an hour
NEAR = 3  # tiles: close enough to trade
ALL = 2_147_483_647
TRADE_TRIES = 3  # trade requests both ways before giving up on the screen
TRADE_WAIT_S = 1.0  # between looks at the screen after a request
SURVEY_WAIT_S = 1.0  # between readings of an idle alt just logged in for one
# the character's own bot is watched so its owner waits on what it does instead of asking (bot_status was called 184-824
# times an agent against 25-170 bot_starts): a look at its XP and pack every BOT_LOOK_S, and a wake when it has gained
# nothing for BOT_STALL_S; bot_start looks for up to FIRST_LOOK_S for a script that dies at once
BOT_LOOK_S = 60
BOT_STALL_S = 300
FIRST_LOOK_S = 5.0
METHOD_MIN_S = 600  # a bot's XP/h is worth sharing once it has run this long
LOG_TAIL = 5
ERROR_LINE = re.compile(r"^\w*(?:Error|Exception)\b.*", re.MULTILINE)


def _worth(note: str) -> int:
    m = re.search(r"worth ([\d,]+) gp", note)
    return int(m.group(1).replace(",", "")) if m else 0


TRAVEL_FAILED = {
    "no_route",
    "blocked",
    "interrupted",
    "in_danger",
}  # travel_to's answers that did not get there


def _travel_result(text: str) -> str | None:
    """travel_to's `result` word, or None for an answer that has none."""
    try:
        data = json.loads(text)
    except ValueError:
        return None
    return data.get("result") if isinstance(data, dict) else None


def reading(obs: dict[str, Any]) -> tuple[int, dict[str, int]]:
    """Total XP and the pack's counts by item: what a bot gains is measured from these."""
    xp = sum(int(s.get("xp") or 0) for s in (obs.get("skills") or {}).values())
    pack: dict[str, int] = {}
    for i in obs.get("inventory") or []:
        n = str(i.get("name") or "")
        if n:
            pack[n] = pack.get(n, 0) + int(i.get("count") or i.get("amount") or 1)
    return xp, pack


def skill_xp(obs: dict[str, Any]) -> dict[str, int]:
    """XP by skill: which skill a bot trains, and how fast, is measured from these."""
    return {k: int(v.get("xp") or 0) for k, v in (obs.get("skills") or {}).items()}


def gained(before: tuple[int, dict[str, int]], after: tuple[int, dict[str, int]]) -> str:
    """ "+1,200 XP, +14 Logs" from two readings; "nothing gained" when neither moved up."""
    parts = [f"+{after[0] - before[0]:,} XP"] if after[0] > before[0] else []
    parts += [f"+{n - before[1].get(k, 0)} {k}" for k, n in after[1].items() if n > before[1].get(k, 0)]
    return ", ".join(parts[:6]) or "nothing gained"


def why_died(note: str) -> str:
    """A run's failure in a line: a traceback's last exception line, else the note's first line."""
    errors = ERROR_LINE.findall(note)
    line = errors[-1] if errors else next((ln for ln in note.splitlines() if ln.strip()), "no reason given")
    return line.removeprefix("error: ").removeprefix("note: ").strip()[:200]


def alt_name(owner: str, role: str, existing: list[str]) -> str:
    """The next free `<owner> <role><n>`; raises ValueError when the convention cannot be met."""
    role = role.strip().lower()
    if not ROLE_RE.match(role):
        raise ValueError(f"role {role!r} must be 1-8 letters")
    n = 1
    while f"{owner} {role}{n}" in existing:
        n += 1
    name = f"{owner} {role}{n}"
    if len(name) > 12 or not NAME_RE.match(name):
        raise ValueError(f"alt name {name!r} does not fit the 12-char a-z0-9-and-space username limit")
    return name


class AltManager:
    def __init__(self, cfg: CharacterConfig, state: CharacterState, world: World, skills: Skills) -> None:
        self.cfg, self.state, self.world, self.skills = cfg, state, world, skills
        self.handles: dict[str, SkillHandle] = {}
        self.ended: list[
            str
        ] = []  # names whose run ended since the last poll: the loop wakes the model on them
        self.alts: dict[str, Any] = state.alts()
        self.ledger: Any = None  # the resident's BotLedger, set after construction: alt script runs feed it
        self.value_of: Any = lambda _id: (
            0
        )  # an item id's guide price, set by the resident: what a delivery is worth
        self.delivered: list[tuple[float, int]] = []  # (when, guide value) of each alt_give that went through
        self.watch: dict[str, Any] | None = None  # the character's own bot: its first and latest readings
        self.lost_at_start = [n for n, a in self.alts.items() if a.get("status") in ("running", "lost")]
        for alt in self.alts.values():
            if alt.get("status") == "running":
                alt["status"] = "lost"  # a previous daemon session was running it; its handle is gone
        state.save_alts(self.alts)

    @property
    def bot_running(self) -> bool:
        """A script is running on the character itself: its own clicks would fight it."""
        return self.cfg.name in self.handles and self.alts.get(self.cfg.name, {}).get("status") == "running"

    def start(self, role: str, skill: str, args: dict[str, Any], script: str | None = None) -> str:
        if not self.cfg.max_alts:
            return "error: this character's config allows no alts"
        role = role.strip().lower()
        if role in self.alts and role != self.cfg.name:  # an alt's full name stands for its role
            role = str(self.alts[role].get("role") or role)
        role = role.rstrip("0123456789").strip()  # "pker1" means the role pker
        if self.cfg.alt_roles and role not in self.cfg.alt_roles:
            mine = ", ".join(n for n in self.alts if n != self.cfg.name) or "none yet"
            return (
                f"error: role must be one of {self.cfg.alt_roles}: the word without a number (your alts: {mine};"
                " to restart one, give its role, or its full name)"
            )
        if not skill and not script:
            return "error: give a library skill (with args) or a script for the alt to run"
        role = role.strip().lower()
        accounts = {n: a for n, a in self.alts.items() if n != self.cfg.name}
        running = [n for n, a in accounts.items() if a.get("status") == "running"]
        if len(running) >= self.cfg.max_alts:
            return f"error: already running {len(running)} alts (max {self.cfg.max_alts}); stop one first"
        # an alt account is reused, never minted again: idle alts of the role first, a new name only while the
        # character has fewer accounts than its cap, else any idle alt (thorn once minted 14 accounts in 30 min)
        idle = [n for n, a in accounts.items() if a.get("status") != "running"]
        name = next((n for n in idle if accounts[n].get("role") == role), None)
        if name is None and len(accounts) < self.cfg.max_alts:
            try:
                name = alt_name(self.cfg.name, role, list(self.alts))
            except ValueError as e:
                return f"error: {e}"
        if name is None:
            name = idle[0] if idle else None
        if name is None:
            return f"error: all {self.cfg.max_alts} alt accounts are running; stop one first"
        login = self.world.login_alt(name, self.cfg.password, owner=self.cfg.name)
        if login.startswith("error:"):
            return f"error: could not log {name!r} in: {login}"
        try:
            self._launch(name, role, skill, args, script)
        except Exception as e:  # noqa: BLE001 - the library's failure is reported to the model, not raised
            self.world.logout_player(name)
            return f"error: could not start {skill or 'the script'!r} on {name}: {e}"
        what = f"{skill} {args}" if skill else "your script"
        return f"ok: {name} logged in and running {what} for up to {self.cfg.alt_budget_s} s"

    def start_bot_skill(self, skill: str, args: dict[str, Any], budget_s: int | None = None) -> str:
        """A library skill runs on the character itself as its bot (background, woken when it ends) instead of
        blocking the character for the whole budget (flint once sat 30 minutes inside one skill_run)."""
        if self.bot_running:
            self.stop(self.cfg.name)
        try:
            self._launch(self.cfg.name, "bot", skill, args, None, budget_s or 600)
        except Exception as e:  # noqa: BLE001
            return f"error: could not start skill {skill!r}: {e}"
        return self.first_look(budget_s or 600, f"{skill} {args}")

    def pause_bot(self) -> bool:
        handle = self.handles.get(self.cfg.name) if self.bot_running else None
        if handle is None or not hasattr(handle, "pause"):
            return False
        handle.pause()
        return True

    def resume_bot(self) -> None:
        handle = self.handles.get(self.cfg.name)
        if handle is not None and hasattr(handle, "resume"):
            handle.resume()

    def start_bot(self, script: str, budget_s: int | None = None) -> str:
        """Run a script on the character itself in the background: the model keeps its turns (events, chat, the
        bot ending) and may not click over it; starting again replaces the running bot (the hot reload)."""
        if not script.strip():
            return "error: give the script to run"
        if self.bot_running:
            self.stop(self.cfg.name)
        try:
            self._launch(self.cfg.name, "bot", "", {}, script, budget_s or self.cfg.alt_budget_s)
        except Exception as e:  # noqa: BLE001
            return f"error: could not start the bot: {e}"
        return self.first_look(budget_s or self.cfg.alt_budget_s)

    def first_look(self, budget_s: int, what: str = "") -> str:
        """bot_start's answer: the bot's first seconds (a script that dies at once says why here, not a turn later),
        its verdict and log tail, and that the owner is woken when it changes."""
        me = self.cfg.name
        handle, deadline = self.handles.get(me), time.time() + FIRST_LOOK_S
        while handle is not None and time.time() < deadline:
            status = handle.status()
            if not status.get("running") or status.get("log_tail"):
                break
            time.sleep(0.25)
        self.refresh()
        if me in self.ended:  # said here: not woken for it again
            self.ended.remove(me)
            return (
                f"error: {what or 'your bot'} {self.verdict(me)}{self.tail(me)}. Fix it and start it again."
            )
        running = f"{what} is running on you as your bot" if what else "your bot is running"
        return (
            f"ok: {running} for up to {budget_s} s: {self.verdict(me)}{self.tail(me)}. You are woken when it"
            f" changes (it dies, ends, or gains nothing for {BOT_STALL_S // 60} min): sleep until then or do other"
            " work; asking bot_status meanwhile shows the same. bot_stop ends it; bot_start again replaces it. Acting"
            " yourself pauses it for the action (loot is better written into the script)."
        )

    def look(self) -> dict[str, Any] | None:
        """The character's reading now (a peek: its messages stay for its turn), or None when the world did not say."""
        try:
            obs = self.world.observe(radius=0, peek=True)
        except Exception:  # noqa: BLE001 - a look is best effort: the bot is judged at the next one
            return None
        return obs if isinstance(obs, dict) and obs.get("skills") is not None else None

    def watch_bot(self, now: float | None = None) -> str | None:
        """Every BOT_LOOK_S while the bot runs: what it has gained, and a wake line once when nothing has moved for
        BOT_STALL_S (it goes quiet again until something moves)."""
        w, now = self.watch, now or time.time()
        if not self.bot_running or w is None or now - w["looked"] < BOT_LOOK_S:
            return None
        obs = self.look()
        w["looked"] = now
        if obs is None:
            return None
        read = reading(obs)
        if read != w["last"]:
            w.update(last=read, moved=now, stalled=False, xp=skill_xp(obs))
            return None
        if w["stalled"] or now - w["moved"] < BOT_STALL_S:
            return None
        w["stalled"] = True
        self.state.journal("alt", alt=self.cfg.name, action="stalled", minutes=int((now - w["moved"]) // 60))
        return f"your bot {self.verdict(self.cfg.name, now)}{self.tail(self.cfg.name)}"

    def bot_rate(self, now: float | None = None) -> tuple[str, int] | None:
        """The own running bot's best skill and its XP/h since it started, from what the looks read; None before
        METHOD_MIN_S of running or while it has gained nothing."""
        w, now = self.watch, now or time.time()
        if not self.bot_running or w is None or now - w["t0"] < METHOD_MIN_S:
            return None
        gains = {k: n - w["xp0"].get(k, 0) for k, n in w["xp"].items()}
        skill = max(gains, key=lambda k: gains[k], default="")
        if not skill or gains[skill] <= 0:
            return None
        return skill, round(gains[skill] * 3600 / (now - w["t0"]))

    def verdict(self, name: str, now: float | None = None) -> str:
        """One line: running (for how long, what it gained) / stalled N min / died: why / ended: its note."""
        a, now = self.alts.get(name) or {}, now or time.time()
        w = self.watch if name == self.cfg.name else None
        gain = f": {gained(w['first'], w['last'])}" if w else ""
        if a.get("status") == "running":
            if w and w["stalled"]:
                return f"stalled {int((now - w['moved']) // 60)} min: nothing gained since"
            return f"running {int((now - a.get('started', now)) // 60)} min{gain}"
        if a.get("status") == "failed":
            return f"died: {why_died(str(a.get('note') or ''))}"
        if a.get("status") == "done":
            return f"ended: {why_died(str(a.get('note') or ''))}{gain}"
        return str(a.get("status") or "not started")

    def tail(self, name: str) -> str:
        log = (self.alts.get(name) or {}).get("log") or []
        return "; log: " + " | ".join(str(ln)[:160] for ln in log[-LOG_TAIL:]) if log else "; log: (empty)"

    def status_key(self) -> str:
        """What bot_status says that matters, without the clock: unchanged means nothing happened."""
        rows = []
        for name, a in sorted(self.alts.items()):
            w = self.watch if name == self.cfg.name and a.get("status") == "running" else None
            rows.append([name, a.get("status"), a.get("log"), w and w["last"], w and w["stalled"]])
        return json.dumps(rows, sort_keys=True, default=str)

    def resume_lost(self) -> tuple[list[str], list[str]]:
        """After a daemon restart, relaunch what was running (the scripts are kept): the same script on the same
        alt, the same bot on the character. Returns (resumed, not resumed): a failed login or launch is left
        stopped with the reason in its note, for the model to decide."""
        resumed, failed = [], []
        for name in list(self.lost_at_start):
            a = self.alts.get(name)
            if not a or a.get("status") != "lost":
                continue
            script, skill, args = a.get("script") or None, a.get("skill") or "", a.get("args") or {}
            if skill == "script":
                skill = ""
            try:
                if name != self.cfg.name:
                    login = self.world.login_alt(name, self.cfg.password, owner=self.cfg.name)
                    if login.startswith("error:"):
                        raise RuntimeError(login)
                self._launch(name, str(a.get("role") or "bot"), skill, args, script)
                resumed.append(name)
            except Exception as e:  # noqa: BLE001 - reported, not raised: the model decides what to do with it
                if name != self.cfg.name:
                    self.world.logout_player(name)
                a["status"], a["note"] = "stopped", f"not resumed after the restart: {e}"
                failed.append(name)
        self.state.save_alts(self.alts)
        if resumed:
            self.state.journal("alt", alt=",".join(resumed), action="resumed")
        return resumed, failed

    def _launch(
        self,
        name: str,
        role: str,
        skill: str,
        args: dict[str, Any],
        script: str | None,
        budget_s: int | None = None,
    ) -> None:
        budget = budget_s or self.cfg.alt_budget_s
        if script:
            handle = self.skills.start_code(name, self.cfg.password, script, budget)
        else:
            handle = self.skills.start(name, self.cfg.password, skill, args, budget)
        self.handles[name] = handle
        if name == self.cfg.name:
            obs = self.look()
            first = reading(obs) if obs else (0, {})
            now = time.time()
            xp = skill_xp(obs) if obs else {}
            self.watch = {
                "first": first,
                "last": first,
                "moved": now,
                "looked": now,
                "stalled": False,
                "t0": now,
                "xp0": xp,
                "xp": xp,
            }
        self.alts[name] = {
            "role": role,
            "skill": skill or "script",
            "args": args,
            "script": (script or "")[:4000],
            "started": time.time(),
            "status": "running",
            "note": "",
        }
        self.state.save_alts(self.alts)
        self.state.journal("alt", alt=name, action="start", skill=skill or "script", args=args)

    def refresh(self) -> None:
        for name, handle in list(self.handles.items()):
            alt = self.alts[name]
            try:
                status = handle.status()
            except Exception as e:  # noqa: BLE001 - a handle that cannot say is treated as finished
                status = {"running": False, "error": str(e)}
            if status.get("running"):
                alt["note"] = _render(status)[:200]
                alt["log"] = list(status.get("log_tail") or [])[-LOG_TAIL:]
                continue
            try:
                result = handle.result()
            except Exception as e:  # noqa: BLE001
                result = f"error: {e}"
            alt["log"] = list(getattr(result, "log", None) or alt.get("log") or [])[-LOG_TAIL:]
            if name == self.cfg.name and self.watch and (obs := self.look()):
                self.watch["last"] = reading(obs)
            self.tally(name, result)
            alt["status"] = "done" if getattr(result, "ok", False) else "failed"
            alt["note"] = _render(result)[:800]
            alt["ended"] = time.time()
            del self.handles[name]
            if self.relaunch(name, alt):
                continue
            if name != self.cfg.name:  # the runner leaves its player logged in; an idle alt leaves the world
                self.world.logout_player(name)
            self.state.journal("alt", alt=name, action="ended", status=alt["status"], note=alt["note"][:200])
            self.ended.append(name)
        self.state.save_alts(self.alts)

    def relaunch(self, name: str, alt: dict[str, Any]) -> bool:
        """An alt's script that crashed after running a while starts again from the top, at most RELAUNCH_MAX times an
        hour: one ToolError (a bank not yet in reach, a passing cutscene) ended 28 of bram's 29 alt runs, and an alt
        that stops makes nothing until its owner's next turn."""
        crashed = alt["status"] == "failed" and "Traceback" in alt["note"]
        recent = [t for t in alt.get("relaunched", []) if time.time() - t < 3600]
        if name == self.cfg.name or not crashed or time.time() - alt["started"] < RELAUNCH_AFTER_S:
            return False
        if len(recent) >= RELAUNCH_MAX:
            return False
        skill = alt.get("skill") or ""
        try:
            self._launch(
                name,
                str(alt.get("role") or ""),
                "" if skill == "script" else skill,
                alt.get("args") or {},
                alt.get("script") or None,
            )
        except Exception:  # noqa: BLE001 - not relaunched: it stays failed for the model to see
            self.alts[name] = alt
            return False
        self.alts[name]["relaunched"] = recent + [time.time()]
        self.alts[name]["note"] = "relaunched after a crash: " + alt["note"][-300:]
        self.state.journal("alt", alt=name, action="relaunched")
        return True

    def resolve(self, name: str) -> str | None:
        """An alt's full name, or its role ("supply" for "bram supply1")."""
        n = name.strip().lower()
        if n in self.alts and n != self.cfg.name:
            return n
        role = n.rstrip("0123456789")
        return next((a for a, v in self.alts.items() if a != self.cfg.name and v.get("role") == role), None)

    def give(self, name: str, items: list[dict[str, Any]], owner_at: dict[str, Any]) -> str:
        """An alt brings items to its owner and hands them over in a trade: its running script stops, it reads what it
        holds (the bank tool reads its bank from anywhere), takes what it lacks from its bank at the nearest one (as
        banknotes), travels to where the owner stands, both open the trade screen, the alt offers, both accept twice,
        and the script it was running starts again. The owner waits where it is. An item it does not hold is named
        with what it does hold (rook asked his miners for "Coal ore", the game's "Coal", six times)."""
        alt_name_ = self.resolve(name)
        if alt_name_ is None:
            mine = ", ".join(n for n in self.alts if n != self.cfg.name) or "none"
            return f"error: no alt named {name!r}; yours: {mine}"
        wanted = [
            (str(i.get("item") or "").strip(), str(i.get("amount") or 1).strip().lower())
            for i in items
            if isinstance(i, dict) and str(i.get("item") or "").strip()
        ]
        if not wanted or any(a != "all" and not a.isdigit() for _, a in wanted):
            return "error: items: [{item, amount}], amount a number or all"
        was = dict(self.alts[alt_name_])
        handle = self.handles.pop(alt_name_, None)
        if handle is not None:
            handle.stop()
        else:
            login = self.world.login_alt(alt_name_, self.cfg.password, owner=self.cfg.name)
            if login.startswith("error:"):
                return f"error: could not log {alt_name_} in: {login}"
        mcp = self.world.mcp

        def alt(tool: str, **a: Any) -> str:
            return mcp.call(tool, {**a, "player": alt_name_})

        try:
            held = self._held(alt)
            plan, missing = self._plan(wanted, held)
            if not plan:
                note = f"error: {alt_name_} holds none of {', '.join(missing)}; it holds {self._list(held)}"
            else:
                offers = [(item, offer) for item, offer, _ in plan]
                note = (
                    self._fetch(alt, [(item, take) for item, _, take in plan if take])
                    or self._walk(alt, owner_at)
                    or self._packed(alt, offers)
                    or self._trade(alt, alt_name_, offers)
                )
                if missing and note.startswith("ok"):
                    note += f" (it holds no {', '.join(missing)})"
            self._note_holdings(alt_name_, self._holdings(alt))
        finally:
            if was.get("status") == "running":
                skill = was.get("skill") or ""
                self._launch(
                    alt_name_,
                    str(was.get("role") or ""),
                    "" if skill == "script" else skill,
                    was.get("args") or {},
                    was.get("script") or None,
                )
            else:
                self.world.logout_player(alt_name_)
        if note.startswith("ok"):
            self.delivered.append((time.time(), _worth(note)))
        self.state.save_alts(self.alts)
        self.state.journal("alt", alt=alt_name_, action="give", items=wanted, result=note[:200])
        return note

    @staticmethod
    def _held(alt: Any) -> dict[str, tuple[str, int, int]]:
        """What the alt holds: lower-case name -> (the game's name, carried, banked). The bank tool reads both from
        anywhere (and opens the bank when a booth is near)."""
        try:
            view = json.loads(alt("bank"))
        except ValueError:
            view = {}
        out: dict[str, tuple[str, int, int]] = {}
        for where, rows in ((1, view.get("inventory") or []), (2, view.get("items") or [])):
            for i in rows:
                n, c = str(i.get("name") or ""), int(i.get("count") or i.get("amount") or 0)
                if not n or c <= 0:
                    continue
                name, carried, banked = out.get(n.lower(), (n, 0, 0))
                out[n.lower()] = (name, carried + c * (where == 1), banked + c * (where == 2))
        return out

    def _packed(self, alt: Any, offers: list[tuple[str, str]]) -> str:
        """Before the trade: each item is in the alt's pack, or an error saying which is not and where it is (ten
        offers of coins failed "no Coins in your inventory" with the coins still in the alt's bank)."""
        held = self._held(alt)
        gone = [item for item, _ in offers if held.get(item.lower(), ("", 0, 0))[1] == 0]
        if not gone:
            return ""
        where = "; ".join(f"{i}: {held.get(i.lower(), ('', 0, 0))[2]:,} in its bank" for i in gone)
        return f"error: your alt's pack has no {', '.join(gone)} at the trade ({where}); nothing was traded"

    @staticmethod
    def _plan(
        wanted: list[tuple[str, str]], held: dict[str, tuple[str, int, int]]
    ) -> tuple[list[tuple[str, str, int]], list[str]]:
        """Each wanted item as (the game's name, the amount offered, how many come out of the bank), and the items the
        alt holds none of. A name matches the alt's item case-blind, else the one item whose name it contains or is
        contained in ("Coal ore" -> Coal); an amount is what the alt has of it at most."""
        plan, missing = [], []
        for item, amount in wanted:
            key = item.lower()
            if key not in held:
                near = [k for k in held if k in key or key in k]
                key = near[0] if len(near) == 1 else ""
            if not key:
                missing.append(item)
                continue
            name, carried, banked = held[key]
            if amount == "all":
                plan.append((name, "all", banked))
            else:
                n = min(int(amount), carried + banked)
                plan.append((name, str(n), max(0, n - carried)))
        return plan, missing

    @staticmethod
    def _list(held: dict[str, tuple[str, int, int]], n: int = 12) -> str:
        rows = sorted(held.values(), key=lambda h: -(h[1] + h[2]))
        return ", ".join(f"{name} x{c + b}" for name, c, b in rows[:n]) or "nothing"

    def _holdings(self, alt: Any) -> dict[str, Any] | None:
        """What the alt holds that its owner could use: coins, and its items' guide value (the bank's rows carry ids;
        the pack's come from a peek), the most valuable first; None when the world did not answer (an error line is not
        an empty bank: thorn's alts read 0 that way while their banks held 0.8-1m)."""
        try:
            bank = json.loads(alt("bank")).get("items") or []
            pack = json.loads(alt("observe", radius=0, peek=True)).get("inventory") or []
        except ValueError:
            return None
        rows: dict[str, list[int]] = {}
        for i in list(bank) + list(pack):
            n, c = str(i.get("name") or ""), int(i.get("count") or i.get("amount") or 0)
            if n and c > 0 and not i.get("placeholder"):
                r = rows.setdefault(n, [0, 0])
                r[0] += c
                r[1] += c * (1 if n == "Coins" else self.value_of(int(i.get("id") or 0)))
        top = sorted(rows.items(), key=lambda kv: -kv[1][1])
        return {
            "coins": rows.get("Coins", [0])[0],
            "value": sum(v for _, (_, v) in top),
            "items": [[n, c, v] for n, (c, v) in top[:6] if v > 0],
        }

    def _note_holdings(self, name: str, h: dict[str, Any] | None) -> None:
        """A reading kept with its time; an unreadable one leaves the last as it was."""
        if h is not None:
            self.alts[name]["holdings"] = h | {"t": time.time()}

    def survey(self, stale_s: float = 6 * 3600) -> None:
        """Each alt account's holdings, for the account review: a running alt's read now, an idle one's when its last
        reading is older than stale_s (logged in for the reading and out after)."""
        for name, a in list(self.alts.items()):
            if name == self.cfg.name or a.get("role") == "bot":
                continue
            running = a.get("status") == "running"
            if not running and time.time() - (a.get("holdings") or {}).get("t", 0) < stale_s:
                continue
            if not running and self.world.login_alt(name, self.cfg.password, owner=self.cfg.name).startswith(
                "error:"
            ):
                continue
            try:
                read = lambda tool, n=name, **kw: self.world.mcp.call(tool, {**kw, "player": n})
                h = self._holdings(read)
                for _ in range(
                    2 if h is None and not running else 0
                ):  # a login lands a few ticks after it is asked
                    time.sleep(SURVEY_WAIT_S)
                    h = self._holdings(read)
                self._note_holdings(name, h)
            except Exception as e:  # noqa: BLE001 - a reading is best effort: the review goes on without it
                self.state.journal("alt", alt=name, action="survey_failed", error=str(e)[:200])
            finally:
                if not running:
                    self.world.logout_player(name)
        self.state.save_alts(self.alts)

    def delivered_since(self, t: float) -> int:
        return sum(v for at, v in self.delivered if at >= t)

    def _fetch(self, alt: Any, take: list[tuple[str, int | str]]) -> str:
        """What comes out of the alt's bank, at the nearest bank the alt can reach: an error line, or "" when done."""
        if not take:
            return ""
        try:
            places = json.loads(alt("places", kind="bank", limit=3)).get("bank") or []
        except ValueError:
            places = []
        if not places:
            return "error: your alt found no bank to take the items from"
        r = ""
        # the nearest bank may have no way to it: the next one is tried, and nothing is withdrawn until a trip got there
        # (a trip's no_route went on to "no bank booth within 3 tiles")
        for spot in places:
            for _ in range(4):  # one call walks at most about 150 seconds: a long trip takes a few
                r = alt("travel_to", x=spot["x"], y=spot["y"], z=spot.get("z") or 0, budgetTicks=2000)
                if r.startswith("error") or _travel_result(r) != "in_progress":
                    break
            if r.startswith("error") or _travel_result(r) in TRAVEL_FAILED | {"in_progress"}:
                continue
            for item, n in take:
                # coins have no banknote: a noted withdrawal of them is asked for plain
                noted = item.lower() != "coins"
                r = alt("bank_withdraw", item=item, amount=ALL if n == "all" else int(n), noted=noted)
                if r.startswith("error") and "within 3 tiles" in r:
                    break  # not at a bank after all: the next nearest
                if r.startswith("error"):
                    return f"error: your alt could not take {item} from its bank: {r[:200]}"
            else:
                return ""
        return f"error: your alt could not reach a bank: {r[:200]}"

    @staticmethod
    def _walk(alt: Any, owner_at: dict[str, Any]) -> str:
        """The alt travels to the owner's tile until it stands within NEAR tiles of it."""
        x, y, z = owner_at.get("x"), owner_at.get("y"), owner_at.get("z") or 0
        if x is None:
            return "error: where you stand is not known"
        r = ""
        for _ in range(4):
            r = alt("travel_to", x=x, y=y, z=z, budgetTicks=2000)
            try:
                o = json.loads(alt("observe", radius=1))
            except ValueError:
                o = {}
            if (
                o.get("x") is not None
                and max(abs(o["x"] - x), abs(o["y"] - y)) <= NEAR
                and (o.get("z") or 0) == z
            ):
                return ""
        return f"error: your alt could not reach you: {r[:200]}"

    def _trade(self, alt: Any, name: str, wanted: list[tuple[str, str]]) -> str:
        """Both sides open the trade screen, the alt offers, both accept the offer and then the confirm screen."""
        mcp, me = self.world.mcp, self.cfg.name

        def own(tool: str, **a: Any) -> str:
            return mcp.call(tool, {**a, "player": me})

        # the request takes a few ticks to land and a walk to the other side: ask again until the screen opens (the
        # first try failed in 4 of 8 bench deliveries and on live, "the trade screen did not open")
        screen = ""
        for _ in range(TRADE_TRIES):
            alt("player_option", target=me, option="Trade with")
            own("player_option", target=name, option="Trade with")
            for _ in range(3):
                screen = own("trade")
                if '"open":true' in screen.replace(" ", ""):
                    break
                time.sleep(TRADE_WAIT_S)
            else:
                continue
            break
        else:
            return f"error: the trade screen did not open: {screen[:200]}"
        for item, amount in wanted:
            r = alt("trade", action="offer", item=item, amount=amount)
            if r.startswith("error"):
                own("trade", action="decline")
                return f"error: your alt could not offer {item}: {r[:200]}"
        try:
            offer = json.loads(own("trade")).get("theirOffer") or []
        except ValueError:
            offer = []
        for _ in range(2):  # the offer screen, then the confirm screen
            alt("trade", action="accept")
            own("trade", action="accept")
        got = (
            ", ".join(f"{i.get('name')} x{i.get('count') or i.get('amount') or 1}" for i in offer)
            or "nothing"
        )
        worth = sum(self.value_of(int(i.get("id") or 0)) * int(i.get("count") or 1) for i in offer)
        return f"ok: {name} gave you {got}, worth {worth:,} gp"

    def poll(self) -> str | None:
        """For the wait loop: a line naming the runs that ended since the last poll, or None."""
        self.refresh()
        stalled = self.watch_bot()
        if not self.ended:
            return stalled
        ended, self.ended = self.ended, []
        lines = [
            f"your bot {self.verdict(n)}{self.tail(n)}"
            if n == self.cfg.name
            else f"{n} {self.alts[n]['status']}: {self.alts[n].get('note', '')[:200]}"
            for n in ended
        ]
        return "; ".join(lines + ([stalled] if stalled else []))

    def status(self) -> str:
        self.refresh()
        if not self.alts:
            return "no alts yet"
        lines = []
        for name, a in self.alts.items():
            age = int((time.time() - a["started"]) // 60)
            who = "your bot" if name == self.cfg.name else name
            if a.get("skill") == "script":
                first = next((ln.strip() for ln in (a.get("script") or "").splitlines() if ln.strip()), "")
                what = f"script ({first[:60]})"
            else:
                what = f"{a['skill']} {a.get('args', {})}"
            if name == self.cfg.name:
                lines.append(f"- {who}: {self.verdict(name)}, {what}{self.tail(name)}")
                continue
            lines.append(
                f"- {who}: {a['status']}, {what}, {age} min; {a.get('note', '')}{self.glimpse(name, a)}"
            )
        return "\n".join(lines)

    def glimpse(self, name: str, a: dict[str, Any]) -> str:
        """Where a running alt is and what it carries, from a peek observe: a supervisor that cannot see its workers
        relaunches them blind (thorn: "the alts have been running for 6 minutes with no log output... I can't
        observe them", 19 launches in an hour)."""
        if a.get("status") != "running" or name == self.cfg.name:
            return ""
        try:
            o = self.world.mcp.call_json("observe", {"player": name, "radius": 1, "peek": True})
        except Exception:  # noqa: BLE001 - a glimpse is best effort
            return ""
        if not isinstance(o, dict):
            return ""
        inv = o.get("inventory") or []
        busy = ", ".join(str(b) for b in (o.get("busy") or [])) or "idle"
        return f" | now at ({o.get('x')},{o.get('y')}) {o.get('place') or ''}, hp {o.get('hitpoints')}, {len(inv)} items, {busy}"

    def tally(self, name: str, result: Any) -> None:
        """An alt's script run that ended counts toward proving the script (the character's own bot is measured by
        the resident from its observations instead)."""
        alt = self.alts.get(name) or {}
        if (
            self.ledger is None
            or name == self.cfg.name
            or alt.get("skill") != "script"
            or not alt.get("script")
        ):
            return
        before, after = getattr(result, "before", None), getattr(result, "after", None)
        if not before or not after:
            return
        xp = lambda o: sum(int(v.get("xp") or 0) for v in (o.get("skills") or {}).values())
        self.ledger.record_run(
            alt["script"], float(getattr(result, "elapsed_s", 0) or 0), xp(after) - xp(before)
        )

    def stop(self, name: str) -> str:
        if name not in self.alts:
            return f"error: no alt named {name!r}"
        handle = self.handles.pop(name, None)
        if handle is not None:
            try:
                self.tally(name, handle.stop())
            except Exception as e:  # noqa: BLE001
                self.alts[name]["note"] = f"stop failed: {e}"
        if name != self.cfg.name:  # the character's own bot stops; the character stays logged in
            self.world.logout_player(name)
        self.alts[name]["status"] = "stopped"
        self.alts[name]["note"] = ""  # what it said while running is no longer true
        self.alts[name]["ended"] = time.time()
        self.state.save_alts(self.alts)
        self.state.journal("alt", alt=name, action="stop")
        return f"ok: {name} stopped and logged out"

    def stop_all(self) -> None:
        """The daemon is stopping (a deploy, a restart): running bots and alts are stopped but marked `lost`, so
        the next session relaunches them with their saved scripts; `stopped` is for what the model stopped."""
        for name, a in list(self.alts.items()):
            if a.get("status") == "running":
                self.stop(name)
                a["status"], a["note"] = "lost", "the daemon stopped; relaunched at the next start"
        self.state.save_alts(self.alts)
