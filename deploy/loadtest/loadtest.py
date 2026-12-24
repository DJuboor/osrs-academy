#!/usr/bin/env python3
"""A load test of the worlds with real game connections (deploy/README.md, Load test). Standard library only, so this
one file runs wherever it is copied:

  accounts  on the worlds' host: load accounts made past the tutorial through the agent layer and stood in the towns
  game      from a machine outside: N of them logged in over the game port as the client does (handshake, the RSA
            login block, the scene packet), each then pinging once a second, walking every few seconds, a tenth chatting
  mcp       a player's own AI for M more: signed in as an MCP client signs in, then observe and an action every 2-5 s
            (a walk, a trip, a click on what is near, a wait for an event, the bank, a line of chat); --source gives
            each AI an address of its own (fw.sh up), as a crowd of players' AIs comes from many
  watch     on the worlds' host: every 10 s each world's tick, people and heap, each container's CPU and memory, the
            host's load, memory and bytes out; says FAIL when a stage must stop

LOAD_PASSWORD (the load accounts' one password), OPERATOR_TOKEN and SIGNUP_TOKEN come from the environment, never a flag.
The build has packet opcode encryption off on both sides (the client's GlobalConfig.USE_ISAAC, the server's ISAACCipher
returns 0), so opcodes go as they are."""

from __future__ import annotations

import argparse
import asyncio
import base64
import collections
import functools
import hashlib
import ipaddress
import json
import os
import random
import re
import resource
import secrets
import struct
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from http.client import HTTPConnection, HTTPResponse
from pathlib import Path

# ---- the client's packets (the client's LoginManager, ClientProt; the server's Login.kt, Decoders530.kt) ----

EXPONENT = 65537
ANSWERS = {3: "InvalidCredentials", 5: "AlreadyOnline", 6: "Updated", 7: "FullWorld", 8: "LoginServerOffline", 9: "LoginLimitExceeded",
           10: "BadSessionID", 15: "TooManyIncorrectLogins"}  # core.auth.AuthResponse's ordinals; 2 is in
RETRY = {5, 8, "connect", "closed"}  # still logging out of the last stage; the login check's queue was full; refused or cut
PING = bytes([93])
# public chat lines, packed with the cache's Huffman table (the server's StringUtils.decryptPlayerChat reads them back)
CHAT = [(5, "0db8c700"), (24, "06dff96ceb8c66d631c17bceba0e"), (17, "12c1d599d3d0645a5ae0"), (4, "10c8cc"), (13, "0d331463e197148c40"), (11, "0c3dfcdac46c4880"), (3, "8e44")]


def name37(name: str) -> int:
    """A name as 530 sends it: base 37 (the server's StringUtils.stringToLong)."""
    n = 0
    for c in name.lower()[:12]:
        n = n * 37 + (ord(c) - 96 if "a" <= c <= "z" else ord(c) - 21 if "0" <= c <= "9" else 0)
    while n and n % 37 == 0:
        n //= 37
    return n


def login_block(name: str, password: str, server_key: bytes, modulus: int, build: str = "", seeds: tuple[int, int] = (0, 0)) -> bytes:
    """The login packet: opcode 16, its length, revision 530, the client's display, 29 cache checksums (unread), and the
    RSA block (10, four seeds of which the last two are the handshake's server key, the name, the password, the client's
    build, "" for not mobile, ""), encrypted to the world's login key."""
    plain = bytes([10]) + struct.pack(">II", *seeds) + server_key + struct.pack(">Q", name37(name)) + password.encode() + b"\0" + build.encode() + b"\0\0\0"
    c = pow(int.from_bytes(plain, "big"), EXPONENT, modulus)
    block = c.to_bytes(c.bit_length() // 8 + 1, "big")  # as Java's BigInteger.toByteArray: a sign bit ahead
    body = struct.pack(">IBBBBHHB", 530, 0, 1, 1, 1, 765, 503, 0) + bytes(24) + b"\0" + bytes(10) + bytes(4 * 29) + bytes([len(block)]) + block
    return bytes([16]) + struct.pack(">H", len(body)) + body


def walk_packet(x: int, y: int) -> bytes:
    """A click on the ground (215): not running, then the tile; the server finds its own path there."""
    return bytes([215, 5, 128, x >> 8, x & 255, y >> 8, (y + 128) & 255])


def click_packet(rnd: random.Random) -> bytes:
    """The mouse click the client reports with it (75): two bytes of timing, four of where."""
    return bytes([75]) + rnd.randbytes(6)


def chat_packet(i: int) -> bytes:
    """Public chat (237): no colour, no effect, the line's length, its packed text."""
    n, packed = CHAT[i % len(CHAT)]
    body = bytes([0, 0, n]) + bytes.fromhex(packed)
    return bytes([237, len(body)]) + body


def start_tile(scene: bytes) -> tuple[int, int]:
    """Where the player stands, from the login's scene packet (the server's UpdateSceneGraph)."""
    a = lambda b: b[0] << 8 | (b[1] - 128 & 255)  # noqa: E731
    return (int.from_bytes(scene[-6:-4], "big") - 6) * 8 + a(scene[0:2]), (a(scene[-4:-2]) - 6) * 8 + a(scene[-2:])


def pct(xs: list[float], q: float) -> int | None:
    xs = sorted(xs)
    return round(1000 * xs[min(len(xs) - 1, int(q * len(xs)))]) if xs else None


# ---- game: the connections ----

class Frames:
    """A browser's side of a WebSocket (RFC 6455), written to as a StreamWriter: each write a binary frame."""

    def __init__(self, w: asyncio.StreamWriter):
        self.w = w

    def write(self, data: bytes, kind: int = 2) -> None:
        n, mask = len(data), secrets.token_bytes(4)
        head = bytes([0x80 | kind]) + (bytes([0x80 | n]) if n < 126 else bytes([0xFE]) + struct.pack(">H", n))
        self.w.write(head + mask + bytes(b ^ mask[i & 3] for i, b in enumerate(data)))

    def close(self) -> None:
        self.w.close()


async def unframe(raw: asyncio.StreamReader, w: Frames, r: asyncio.StreamReader) -> None:
    """The bytes of the world's frames, into [r]."""
    try:
        while True:
            kind, n = await raw.readexactly(2)
            if n > 125:
                n = int.from_bytes(await raw.readexactly(2 if n == 126 else 8), "big")
            data = await raw.readexactly(n)
            if kind & 15 == 8:
                break
            if kind & 15 == 9:
                w.write(data, 10)
            elif kind & 15 < 3:
                r.feed_data(data)
    except (OSError, asyncio.IncompleteReadError):
        pass
    r.feed_eof()


async def connect(t: Target, i: int, keep: set = set()) -> tuple:
    """Connection [i]'s two streams. Over a WebSocket each is of an address of its own (RFC 2544's 198.18.0.0/15), which a
    world believes from its trusted proxies, so on the worlds' host alone."""
    raw, w = await asyncio.open_connection(t.host, t.port)
    if not t.ws:
        return raw, w
    w.write(f"GET /wire HTTP/1.1\r\nHost: {t.host}:{t.port}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\n"
            f"Sec-WebSocket-Key: {base64.b64encode(secrets.token_bytes(16)).decode()}\r\nX-Forwarded-For: 198.18.{i >> 8 & 255}.{i & 255}\r\n\r\n".encode())
    if b" 101 " not in (await raw.readuntil(b"\r\n\r\n")).split(b"\r\n")[0]:
        raise OSError("no WebSocket here")
    r, framed = asyncio.StreamReader(), Frames(w)
    task = asyncio.create_task(unframe(raw, framed, r))
    keep.add(task)
    task.add_done_callback(keep.discard)
    return r, framed


class Target:
    def __init__(self, spec: str, prefix: str):
        host, port, first, count = spec.rsplit(":", 3)
        self.ws = host.startswith("ws:")  # the browser client's listener
        self.host, self.port = host.removeprefix("ws:"), int(port)
        self.names = [f"{prefix}{i:04d}" for i in range(int(first), int(first) + int(count))]
        self.up = self.dropped = self.retries = self.rx = self.tx = self.probe_failed = 0
        self.failed: collections.Counter = collections.Counter()
        self.walk: list[float] = []     # a walk sent to the next thing the server says
        self.gap: list[float] = []      # one tick's packets to the next tick's: the tick as this side sees it
        self.connect: list[float] = []  # the probe's TCP connect: the network alone
        self.hello: list[float] = []    # the probe's handshake answer: the network and the world's network threads, no tick


async def login(r: asyncio.StreamReader, w: asyncio.StreamWriter, name: str, a: argparse.Namespace) -> tuple[int, int] | int | str:
    """The tile the player came in on, or the world's answer when it refused."""
    try:
        w.write(bytes([14, name37(name) >> 16 & 31]))
        hello = await asyncio.wait_for(r.readexactly(9), 30)  # 0, then the server key
        w.write(login_block(name, a.password, hello[1:], a.modulus, a.build, (random.getrandbits(26), random.getrandbits(26))))
        answer = (await asyncio.wait_for(r.readexactly(1), 90))[0]
        if answer != 2:
            return answer
        head = await asyncio.wait_for(r.readexactly(14), 30)  # the world's 11 bytes, then the scene packet's opcode and length
        return start_tile(await asyncio.wait_for(r.readexactly(int.from_bytes(head[12:14], "big")), 30))
    except asyncio.TimeoutError:
        return "timeout"
    except (asyncio.IncompleteReadError, OSError):
        return "closed"


async def session(t: Target, name: str, a: argparse.Namespace, rnd: random.Random) -> None:
    w = None
    try:
        for attempt in range(a.retries + 1):
            try:
                r, w = await asyncio.wait_for(connect(t, int(name[-4:])), 20)
                home = await login(r, w, name, a)
            except (OSError, asyncio.TimeoutError, asyncio.IncompleteReadError):
                home = "connect"
            if isinstance(home, tuple):
                break
            if w:
                w.close()
            if home not in RETRY or attempt == a.retries:
                t.failed[ANSWERS.get(home, str(home))] += 1
                return
            t.retries += 1
            await asyncio.sleep(5)
        t.up += 1
        state = {"walked": 0.0}
        talk = asyncio.create_task(writes(t, w, home, a, rnd, state))
        try:
            burst = last = 0.0
            while data := await r.read(65536):
                now = time.monotonic()
                t.rx += len(data)
                if now - last > 0.1:  # quiet for a tenth of a second: a new tick's packets
                    if burst:
                        t.gap.append(now - burst)
                    if state["walked"]:
                        t.walk.append(now - state["walked"])
                        state["walked"] = 0.0
                    burst = now
                last = now
            t.dropped += 1  # the world closed it
        except OSError:
            t.dropped += 1
        finally:
            t.up -= 1
            talk.cancel()
    finally:
        if w:
            w.close()


async def writes(t: Target, w: asyncio.StreamWriter, home: tuple[int, int], a: argparse.Namespace, rnd: random.Random, state: dict) -> None:
    """One packet a second, as the client: a walk every few seconds, a chat line every 30-60 s for those who talk, else
    the ping it sends after a second of silence."""
    now = time.monotonic()
    walk_at = now + rnd.uniform(0, a.walk_max)
    chat_at = now + rnd.uniform(30, 60) if rnd.random() < a.chat else float("inf")
    data = bytes([20, 0, 0, 0, 0, 110])  # the scene is loading, the scene is built
    while True:
        w.write(data)
        t.tx += len(data)
        await asyncio.sleep(1)
        now = time.monotonic()
        if now >= walk_at:
            data = click_packet(rnd) + walk_packet(home[0] + rnd.randint(-a.radius, a.radius), home[1] + rnd.randint(-a.radius, a.radius))
            state["walked"] = state["walked"] or now
            walk_at = now + rnd.uniform(a.walk_min, a.walk_max)
        elif now >= chat_at:
            data = chat_packet(rnd.randrange(len(CHAT)))
            chat_at = now + rnd.uniform(30, 60)
        else:
            data = PING


async def probe(t: Target) -> None:
    """Every 5 s, one more connection: the time to connect, then the time to the handshake's answer."""
    while True:
        try:
            t0 = time.monotonic()
            r, w = await asyncio.wait_for(connect(t, 65535), 10)
            t1 = time.monotonic()
            w.write(bytes([14, 0]))
            await asyncio.wait_for(r.readexactly(9), 10)
            t.connect.append(t1 - t0)
            t.hello.append(time.monotonic() - t1)
            w.close()
        except (OSError, asyncio.TimeoutError, asyncio.IncompleteReadError):
            t.probe_failed += 1
        await asyncio.sleep(5)


def game_row(t: Target, seconds: float, was: dict, at: dict) -> dict:
    """One target's numbers over the last [seconds]: [was] holds the byte counts then, [at] how far each list was read."""
    part = {k: getattr(t, k)[at.get(k, 0):] for k in ("walk", "gap", "connect", "hello")}
    at.update({k: len(getattr(t, k)) for k in part})
    n = max(t.up, 1)
    row = {"port": t.port, "up": t.up, "want": len(t.names), "failed": dict(t.failed), "dropped": t.dropped, "retries": t.retries,
           "rx_bps": round((t.rx - was.get("rx", 0)) / seconds / n), "tx_bps": round((t.tx - was.get("tx", 0)) / seconds / n),
           "walk_ms": [pct(part["walk"], q) for q in (0.5, 0.95, 1)], "tick_ms": [pct(part["gap"], q) for q in (0.5, 0.95, 1)],
           "connect_ms": pct(part["connect"], 0.5), "hello_ms": [pct(part["hello"], q) for q in (0.5, 1)], "probe_failed": t.probe_failed}
    was.update(rx=t.rx, tx=t.tx)
    return row


async def game(a: argparse.Namespace) -> None:
    soft, hard = resource.getrlimit(resource.RLIMIT_NOFILE)
    resource.setrlimit(resource.RLIMIT_NOFILE, (hard if hard != resource.RLIM_INFINITY else 65536, hard))
    a.password, a.modulus = os.environ["LOAD_PASSWORD"], int(a.modulus, 16)
    targets = [Target(s, a.prefix) for s in a.target]
    rnd = random.Random(a.seed)
    out = open(a.out, "a") if a.out else None
    sessions: list[asyncio.Task] = []
    probes = [asyncio.create_task(probe(t)) for t in targets]

    async def ramp(t: Target) -> None:
        for name in t.names:
            sessions.append(asyncio.create_task(session(t, name, a, random.Random(rnd.random()))))
            await asyncio.sleep(1 / a.rate)
        while t.up + sum(t.failed.values()) + t.dropped < len(t.names):  # every login answered
            await asyncio.sleep(1)

    ramps = asyncio.gather(*(ramp(t) for t in targets))
    was = [dict() for _ in targets]
    at = [dict() for _ in targets]
    start = last = time.monotonic()
    held = None  # when the ramp ended
    late = 0.0   # this loop's worst lateness: the generator itself falling behind would read as the world's lag
    while held is None or time.monotonic() - held < a.hold:
        for _ in range(a.every * 10):
            tick = time.monotonic()
            await asyncio.sleep(0.1)
            late = max(late, time.monotonic() - tick - 0.1)
        now = time.monotonic()
        if held is None and ramps.done():
            held = now
            for t, w0, a0 in zip(targets, was, at):  # the summary is of the hold alone
                t.hold = (dict(rx=t.rx, tx=t.tx), {k: len(getattr(t, k)) for k in ("walk", "gap", "connect", "hello")}, now)
        for t, w0, a0 in zip(targets, was, at):
            row = {"t": round(now - start), "phase": "ramp" if held is None else "hold", **game_row(t, now - last, w0, a0), "loop_late_ms": round(late * 1000)}
            print(json.dumps(row), flush=True)
            if out:
                out.write(json.dumps(row) + "\n")
                out.flush()
        last, late = now, 0.0
    now = time.monotonic()
    for t in targets:
        w0, a0, since = t.hold
        print(json.dumps({"summary": True, "seconds": round(now - since), **game_row(t, now - since, w0, a0)}), flush=True)
    for task in sessions + probes:
        task.cancel()  # closes each connection: the world logs the player out, as for a client that left
    await asyncio.gather(*sessions, *probes, return_exceptions=True)


# ---- the agent layer's HTTP (accounts, mcp, watch) ----

def http(url: str, body: dict | None = None, headers: dict | None = None, timeout: float = 150,
         opener: urllib.request.OpenerDirector | None = None) -> tuple[int, dict]:
    req = urllib.request.Request(url, None if body is None else json.dumps(body).encode(), {"Content-Type": "application/json", **(headers or {})})
    try:
        with (opener.open if opener else urllib.request.urlopen)(req, timeout=timeout) as r:
            return r.status, json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read() or b"{}")
        except ValueError:
            return e.code, {}


def tool(url: str, name: str, args: dict, headers: dict, opener: urllib.request.OpenerDirector | None = None) -> tuple[bool, dict | str]:
    """An MCP tool call: (ok, its answer: the tool's JSON, or the refusal's text)."""
    status, d = http(url, {"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": name, "arguments": args}}, headers, opener=opener)
    if status != 200 or "result" not in d:
        return False, f"http {status} {d.get('error', '')}"
    text = d["result"]["content"][0]["text"]
    try:
        return not d["result"].get("isError"), json.loads(text)
    except ValueError:
        return not d["result"].get("isError"), text


class _From(urllib.request.HTTPHandler):
    """Connections made from [source], one of this machine's addresses (fw.sh up): a world counts its limits by the caller's address."""

    def __init__(self, source: str):
        super().__init__()
        self.source = source

    def http_open(self, req: urllib.request.Request) -> HTTPResponse:
        return self.do_open(functools.partial(HTTPConnection, source_address=(self.source, 0)), req)


def source(first: str | None, i: int) -> str | None:
    """The i-th address from [first] (the AIs' own, fw.sh up), or None: the machine's own."""
    return str(ipaddress.ip_address(first) + i) if first else None


def opener(src: str | None, *more: urllib.request.BaseHandler) -> urllib.request.OpenerDirector:
    return urllib.request.build_opener(*more, *([_From(src)] if src else []))


class _Stay(urllib.request.HTTPRedirectHandler):
    """The sign-in's last answer is a redirect to the client: read, not followed."""

    def redirect_request(self, *args, **kwargs) -> None:  # noqa: ANN002, ANN003
        return None


def sign_in(base: str, client: str, name: str, password: str, src: str | None = None) -> tuple[int, dict]:
    """An MCP client's sign-in as the person's browser makes it (the server's platform/accounts/OAuth.kt): /authorize's
    page, the name and password, Allow, then the code and its PKCE verifier at /token for the tokens."""
    verifier = secrets.token_urlsafe(48)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    back = "http://127.0.0.1:1/callback"
    browser = opener(src, _Stay)

    def ask(path: str, fields: dict | None = None) -> tuple[int, dict, str]:
        data = None if fields is None else urllib.parse.urlencode(fields).encode()
        try:
            with browser.open(urllib.request.Request(base + path, data), timeout=150) as r:
                return r.status, dict(r.headers), r.read().decode()
        except urllib.error.HTTPError as e:
            return e.code, dict(e.headers), e.read().decode()

    status, _, page = ask("/authorize?" + urllib.parse.urlencode({"response_type": "code", "client_id": client, "redirect_uri": back, "state": "load",
                                                                 "code_challenge": challenge, "code_challenge_method": "S256"}))
    request = re.search(r'name="request" value="([^"]+)"', page)
    if not request:
        return status, {"error": "no sign-in page"}
    status, _, _ = ask("/authorize", {"request": request.group(1), "action": "signin", "username": name, "password": password})
    if status != 200:
        return status, {"error": "sign-in refused"}
    _, headers, _ = ask("/authorize", {"request": request.group(1), "action": "allow"})
    code = urllib.parse.parse_qs(urllib.parse.urlsplit(headers.get("Location", "")).query).get("code", [""])[0]
    status, _, text = ask("/token", {"grant_type": "authorization_code", "code": code, "client_id": client, "redirect_uri": back, "code_verifier": verifier})
    try:
        return status, json.loads(text)
    except ValueError:
        return status, {"error": text[:80]}


# where load accounts stand, a tile and its share, by what a 2009-2013 world's people do there: `towns` the
# Grand Exchange and Varrock busiest, as a world's people are; `skilling` the trees, rocks, fishing spots and courses
# spread over the map; `hubs` the Grand Exchange and the banks; `bossing` the TzHaar city, God Wars' and the lairs' ways
# in (a boss room is an instance: its people stand here, nearer each other than in their rooms); `minigames` the lobbies
PLACES = {
    "towns": [((3165, 3487), 5), ((3212, 3428), 3), ((3222, 3218), 3), ((2965, 3380), 2), ((3093, 3244), 2), ((3093, 3494), 1),
              ((3293, 3180), 1), ((2662, 3305), 1), ((2725, 3485), 1), ((2809, 3436), 1)],
    "skilling": [((3087, 3235), 2), ((3228, 3148), 1), ((3286, 3365), 2), ((3180, 3370), 1), ((2837, 3433), 2), ((2727, 3499), 2),
                 ((2600, 3410), 2), ((3104, 3433), 1), ((3300, 3300), 1), ((3087, 3480), 1), ((2605, 3093), 1), ((2977, 3240), 1),
                 ((2925, 3176), 1), ((2474, 3437), 2), ((2552, 3557), 1), ((3480, 3490), 1), ((3302, 3488), 1), ((2330, 3690), 1),
                 ((2899, 3544), 1), ((2895, 3445), 1), ((3109, 3162), 1), ((2660, 3660), 1), ((2810, 3191), 1), ((2611, 3393), 1)],
    "hubs": [((3165, 3487), 6), ((3185, 3436), 2), ((3253, 3420), 1), ((3013, 3356), 1), ((3094, 3492), 2), ((2725, 3491), 1),
             ((2809, 3440), 1), ((3093, 3244), 1), ((3270, 3167), 1), ((3222, 3218), 1)],
    "bossing": [((2445, 5160), 3), ((2917, 3745), 3), ((3228, 3106), 1), ((3206, 3681), 1), ((2527, 3740), 1), ((2989, 3378), 1),
                ((3565, 3289), 2), ((3428, 3535), 1), ((2884, 3397), 1), ((2744, 3152), 1), ((2796, 3615), 1), ((2509, 3634), 1),
                ((3263, 3920), 1), ((2296, 5141), 1)],
    "minigames": [((3383, 3268), 4), ((2442, 3090), 3), ((2655, 2660), 2), ((1890, 3170), 2), ((2535, 3570), 1), ((1700, 5600), 1)],
}
TOWNS = PLACES["towns"]


def town(i: int, places: str = "towns") -> tuple[int, int]:
    spread = [t for t, share in PLACES[places] for _ in range(share)]
    return spread[i % len(spread)]


def accounts(a: argparse.Namespace) -> None:
    """Each account: made by its first login through the agent layer (as the residents' and the harness's are: past
    the tutorial, in Lumbridge; --signup makes it by the website's route first), logged out, and its save's location
    set to a town. `setup` would place it, but fixtures are refused on the Express world's account group."""
    password, operator = os.environ["LOAD_PASSWORD"], {"X-Academy-Token": os.environ["OPERATOR_TOKEN"]}
    failed: list[str] = []
    todo = collections.deque(range(a.first, a.first + a.count))
    setups = json.loads(a.setup) if a.setup else []
    setups = setups if isinstance(setups, list) else [setups]

    def fixture(i: int) -> dict:
        return setups[i % len(setups)]

    def one(i: int) -> str | None:
        name = f"{a.prefix}{i:04d}"
        save = Path(a.saves).expanduser() / f"{name}.json"
        if save.exists() and not a.again:
            return None
        if a.signup:
            status, d = http(a.home + "/api/signup", {"name": name, "password": password, "address": f"loadtest-{i // 5}"}, {"X-Signup-Token": os.environ["SIGNUP_TOKEN"]})
            if status not in (201, 409):
                return f"{name}: signup {status} {d}"
        ok, r = tool(a.agent + "/mcp", "login", {"username": name, "password": password}, operator)
        if not ok:
            return f"{name}: login {r}"
        if a.setup:  # the dev world's fixtures (a Fight Cave of its own, a kit by the cows; account i takes the i-th of a list): it stands where it logs out
            ok, why = tool(a.agent + "/mcp", "setup", {"player": name, "key": r["key"], **fixture(i)}, operator)
            if not ok:
                return f"{name}: setup {why}"
        tool(a.agent + "/mcp", "logout", {"player": name, "key": r["key"]}, operator)
        if a.setup:
            return None
        for _ in range(60):  # the world writes the save as the player leaves
            time.sleep(0.5)
            if save.exists() and time.time() - save.stat().st_mtime > 1:
                break
        else:
            return f"{name}: no save at {save}"
        d = json.loads(save.read_text())
        x, y = town(i, a.places)
        d["core_data"]["location"] = f"{x + i % 5 - 2},{y + i // 5 % 5 - 2},0"
        save.write_text(json.dumps(d))
        return None

    def lane() -> None:
        while todo:
            try:
                i = todo.popleft()
            except IndexError:
                return
            try:
                why = one(i)
            except Exception as e:  # one account's failure is reported, the rest go on  # noqa: BLE001
                why = f"{a.prefix}{i:04d}: {e!r}"
            if why:
                failed.append(why)

    lanes = [threading.Thread(target=lane) for _ in range(a.lanes)]
    for t in lanes:
        t.start()
    for t in lanes:
        t.join()
    print(json.dumps({"accounts": a.count, "failed": len(failed), "why": failed[:10]}))
    sys.exit(1 if failed else 0)


# ---- mcp: players' own AIs ----

def mcp(a: argparse.Namespace) -> None:
    password, base = os.environ["LOAD_PASSWORD"], a.url.removesuffix("/mcp")
    calls: list[tuple[float, str, float, str]] = []  # when, tool, seconds, "" or what went wrong
    lock, stop = threading.Lock(), threading.Event()
    # one client for the run, as an AI app registers itself once
    client = http(base + "/register", {"client_name": "loadtest", "redirect_uris": ["http://127.0.0.1:1/callback"]})[1].get("client_id", "")

    def timed(name: str, args: dict, headers: dict, via: urllib.request.OpenerDirector) -> tuple[bool, dict | str]:
        t0 = time.monotonic()
        try:
            ok, r = tool(a.url, name, args, headers, via)
        except Exception as e:  # a timeout or a cut connection is a failed call  # noqa: BLE001
            ok, r = False, repr(e)
        with lock:
            calls.append((t0, name, time.monotonic() - t0, "" if ok else str(r)[:80]))
        return ok, r

    def ai(i: int) -> None:
        name, rnd, src = f"{a.prefix}{i:04d}", random.Random(i), source(a.source, i - a.first)
        via = opener(src)
        time.sleep(rnd.uniform(0, a.count / a.rate))
        status, d = sign_in(base, client, name, password, src)
        if status != 200 or "access_token" not in d:
            with lock:
                calls.append((time.monotonic(), "token", 0, f"http {status} {d.get('error', '')}"))
            return
        me = {"Authorization": "Bearer " + d["access_token"]}

        def login() -> None:
            """As /mcp's instructions tell an AI: a login refused (busy, still logging out) is tried again a few seconds on;
            each try is a call of its own in the counts. Untried, one refusal left the character out for the whole run."""
            while not stop.is_set() and not timed("login", {}, me, via)[0]:
                stop.wait(rnd.uniform(2, 5))

        try:
            login()
            while a.fight and not stop.is_set():  # the fight handed off, asked again while the world says busy
                ok, r = timed("fight", {"target": a.fight.split(",")[i % len(a.fight.split(","))]}, me, via)
                if ok or "busy" not in str(r):
                    break
                stop.wait(30)
            while not stop.is_set():
                ok, seen = timed("observe", {}, me, via)
                if not ok and "not in the world" in str(seen):  # logged out (idle, the world's restart): in again
                    login()
                    continue
                stop.wait(a.pace or rnd.uniform(2, 5))
                if a.fight:  # its AI watches the fight: observe is its every call
                    continue
                got = seen if ok and isinstance(seen, dict) else {}
                pos = got if "x" in got else got.get("status") or {}
                around = got.get("nearby") or {}
                near = [(t["name"], o) for t in (around.get("npcs") or []) + (around.get("objects") or [])
                        for o in (t.get("options") or [])[:1] if t.get("name") and o not in ("Attack", "Examine")]
                roll = rnd.random()
                if roll < 0.35 and "x" in pos:
                    timed("walk_to", {"x": pos["x"] + rnd.randint(-6, 6), "y": pos["y"] + rnd.randint(-6, 6)}, me, via)
                elif roll < 0.5:  # a trip to another town: walked over many ticks, its wait parked
                    x, y = town(rnd.randrange(1000))
                    timed("travel_to", {"x": x + rnd.randint(-2, 2), "y": y + rnd.randint(-2, 2)}, me, via)
                elif roll < 0.7 and near:
                    target, option = rnd.choice(near)
                    timed("interact", {"target": target, "option": option, "maxTicks": 30}, me, via)
                elif roll < 0.9:
                    timed("wait_event", {"kinds": ["chat", "idle", "under_attack", "dialogue"], "maxTicks": 30}, me, via)
                elif roll < 0.95:
                    timed("bank", {}, me, via)
                else:
                    timed("chat", {"text": "hello from my AI"}, me, via)
                stop.wait(a.pace)
        finally:
            tool(a.url, "logout", {}, me, via)
            via.open(base + "/revoke", urllib.parse.urlencode({"token": d["refresh_token"], "client_id": client}).encode(), timeout=30).close()

    def report(since: float, seconds: float, label: dict) -> None:
        with lock:
            part = [c for c in calls if c[0] >= since]
        bad = collections.Counter(c[3] for c in part if c[3])
        by = {n: [c[2] for c in part if c[1] == n and not c[3]] for n in sorted({c[1] for c in part})}
        print(json.dumps({**label, "calls_per_s": round(len(part) / seconds, 1), "errors": sum(bad.values()), "error_rate": round(sum(bad.values()) / max(len(part), 1), 3),
                          "why": dict(bad.most_common(4)), "ms": {n: [len(v), pct(v, 0.5), pct(v, 0.95), pct(v, 0.99)] for n, v in by.items() if v}}), flush=True)

    threads = [threading.Thread(target=ai, args=(i,)) for i in range(a.first, a.first + a.count)]
    start = time.monotonic()
    for t in threads:
        t.start()
    while time.monotonic() - start < a.hold:
        time.sleep(a.every)
        report(time.monotonic() - a.every, a.every, {"t": round(time.monotonic() - start), "ais": a.count})
    hold = start + a.count / a.rate + 10  # the summary leaves the logins out
    report(hold, time.monotonic() - hold, {"summary": True, "ais": a.count})
    stop.set()
    for t in threads:
        t.join()


# ---- watch: the host ----

KEEP = ("tick", "tickMs", "tickMeanMs", "tickWorstMs", "tickLagTicks", "people", "players", "bots", "gameTasks", "gameTaskMs", "gameQueue",
        "gameQueueOldestMs", "heapUsedMb", "heapAfterGcMb", "plannerQueue", "planP95Ms", "fightsLive", "rlSeats")


def sh(cmd: str) -> str:
    return subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=30).stdout


def watch(a: argparse.Namespace) -> None:
    """A row every 10 s. FAIL: a world's server restarted, memory available under 2 GB, or a world's tick mean over its
    tick's length for a minute."""
    worlds = dict(w.split(":") for w in a.worlds.split(","))  # name:agent port
    out = open(a.out, "a") if a.out else None
    started: dict[str, str] = {}
    over: collections.Counter = collections.Counter()
    last: dict = {}
    while True:
        t0 = time.time()
        mem = {k: int(v.split()[0]) // 1024 for k, v in (line.split(":") for line in open("/proc/meminfo")) if k in ("MemAvailable", "MemFree")}
        net = next((line.split() for line in open("/proc/net/dev") if line.strip().startswith(a.iface + ":")), None)
        row: dict = {"t": round(t0), "load1": float(open("/proc/loadavg").read().split()[0]), "mem_avail_mb": mem["MemAvailable"],
                     "net_rx": int(net[1]) if net else 0, "net_tx": int(net[9]) if net else 0, "net_tx_packets": int(net[10]) if net else 0, "worlds": {}, "containers": {}, "fail": []}
        for line in sh("docker stats --no-stream --format '{{.Name}} {{.CPUPerc}} {{.MemUsage}}'").splitlines():
            name, cpu, used = line.split()[:3]
            row["containers"][name] = [float(cpu.rstrip("%")), used]
        for line in sh("docker inspect -f '{{.Name}} {{.State.StartedAt}} {{.State.Pid}}' $(docker ps -q --filter name=server)").splitlines():
            name, at, pid = line.split()
            try:  # the server's threads (its java is the container's first process)
                row["containers"].setdefault(name.lstrip("/"), []).append(int(next(x.split()[1] for x in open(f"/proc/{pid}/status") if x.startswith("Threads:"))))
            except (OSError, StopIteration):
                pass
            if started.setdefault(name, at) != at:
                started[name] = at
                row["fail"].append(f"{name} restarted")
        for name, port in worlds.items():
            try:
                d = http(f"http://127.0.0.1:{port}/api/world", timeout=5)[1]
                w = {k: d.get(k) for k in KEEP}
                with urllib.request.urlopen(f"http://127.0.0.1:{port}/metrics", timeout=5) as r:
                    text = r.read().decode()
                    w["phases"] = {p: float(v) for p, v in re.findall(r'phase="(\w+)"\} ([\d.]+)', text)}
                    w["parts"] = {p: float(v) for p, v in re.findall(r'part="(\w+)"\} ([\d.]+)', text)}  # the tick's named parts
                    w["tickCpuMs"] = float((re.findall(r'rs_world_tick_cpu_mean_ms\{[^}]*\} ([\d.]+)', text) or [0])[0])
                was = last.get(name)
                if was and w["tick"] and w["tick"] > was["tick"]:
                    w["agent_ms_per_tick"] = round((w["gameTaskMs"] - was["gameTaskMs"]) / (w["tick"] - was["tick"]), 2)
                over[name] = over[name] + 1 if (w["tickMeanMs"] or 0) > (w["tickMs"] or 600) else 0
                if over[name] * a.every >= 60:
                    row["fail"].append(f"{name} tick mean {w['tickMeanMs']} ms over its {w['tickMs']} ms for a minute")
                last[name] = w
            except Exception as e:  # a world that does not answer is a row that says so  # noqa: BLE001
                w = {"error": repr(e)[:80]}
            row["worlds"][name] = w
        if row["mem_avail_mb"] < 2048:
            row["fail"].append(f"memory available {row['mem_avail_mb']} MB")
        if out:
            out.write(json.dumps(row) + "\n")
            out.flush()
        ticks = " ".join(f"{n}:{w.get('people')}p {w.get('tickMeanMs')}/{w.get('tickWorstMs')}ms heap{w.get('heapUsedMb')}" for n, w in row["worlds"].items())
        print(f"{time.strftime('%H:%M:%S')} load {row['load1']} avail {row['mem_avail_mb']}MB {ticks}" + "".join(f" FAIL: {f}" for f in row["fail"]), flush=True)
        time.sleep(max(0.0, a.every - (time.time() - t0)))


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    g = sub.add_parser("game")
    g.add_argument("--target", action="append", required=True, help="host:port:first:count, e.g. play.example.org:43600:1:500 (accounts load0001-load0500), or ws:host:port:first:count for the browser client's listener; may repeat")
    g.add_argument("--modulus", required=True, help="the world's login key: config.yaml's login_modulus")
    g.add_argument("--build", default="", help="the client build the world expects: /api/client/version's build")
    g.add_argument("--prefix", default="load")
    g.add_argument("--hold", type=float, default=300, help="seconds held once every login is answered")
    g.add_argument("--rate", type=float, default=4, help="logins a second for each target (a world checks two at a time)")
    g.add_argument("--retries", type=int, default=3)
    g.add_argument("--walk-min", type=float, default=3)
    g.add_argument("--walk-max", type=float, default=8)
    g.add_argument("--radius", type=int, default=8, help="walks go to a tile this near where the account came in")
    g.add_argument("--chat", type=float, default=0.1, help="the share that also says a line every 30-60 s")
    g.add_argument("--every", type=int, default=10)
    g.add_argument("--seed", type=int, default=1)
    g.add_argument("--out")
    c = sub.add_parser("accounts")
    c.add_argument("--agent", required=True, help="the world's agent layer, e.g. http://127.0.0.1:7796")
    c.add_argument("--saves", required=True, help="that world's data/players")
    c.add_argument("--home", help="with --signup: the account home's agent layer")
    c.add_argument("--signup", action="store_true")
    c.add_argument("--again", action="store_true", help="also accounts that have a save here already")
    c.add_argument("--prefix", default="load")
    c.add_argument("--first", type=int, default=1)
    c.add_argument("--count", type=int, required=True)
    c.add_argument("--lanes", type=int, default=6)
    c.add_argument("--places", default="towns", choices=sorted(PLACES), help="where they stand (PLACES)")
    c.add_argument("--setup", help="the dev world only: a setup fixture's JSON, or a list of them taken in turn, applied before the logout, in place of --places")
    m = sub.add_parser("mcp")
    m.add_argument("--url", required=True, help="the world's /mcp")
    m.add_argument("--prefix", default="loadai")
    m.add_argument("--first", type=int, default=1)
    m.add_argument("--count", type=int, required=True)
    m.add_argument("--hold", type=float, default=300)
    m.add_argument("--rate", type=float, default=2, help="AIs logging in a second")
    m.add_argument("--every", type=int, default=10)
    m.add_argument("--pace", type=float, default=0, help="seconds between an AI's calls (0: 2-5 s at random); 1 is a full fleet's: five characters on a token's five a second")
    m.add_argument("--fight", help="hand this fight off first (fight's target, e.g. 'Fight Cave'), then observe it")
    m.add_argument("--source", help="the first of the AIs' own addresses (fw.sh up): AI first+i calls from this address + i")
    w = sub.add_parser("watch")
    w.add_argument("--worlds", required=True, help="name:agent port, e.g. express:7796,normal:7795")
    w.add_argument("--iface", default="eth0", help="the public interface, for bytes out")
    w.add_argument("--every", type=int, default=10)
    w.add_argument("--out")
    a = p.parse_args()
    if a.cmd == "game":
        asyncio.run(game(a))
    else:
        {"accounts": accounts, "mcp": mcp, "watch": watch}[a.cmd](a)


if __name__ == "__main__":
    main()
