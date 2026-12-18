"""The game's own icons, large enough for a Discord embed (/icon/...).

The site already serves every exported sprite as it is in the game (/sprite/item/<id>.png, 32 pixels; /sprite/ui/<id>.png,
25 to 36). A Discord embed shows a picture that small as a speck. Here the same sprites are served enlarged, each pixel
a square block (no smoothing), on a square clear canvas:

    /icon/<name>.png       a skill or a side-tab icon by name (NAMES below): /icon/attack.png, /icon/stats.png
    /icon/item/<id>.png    an item by its id, as its inventory picture
    /icon/ui/<id>.png      any other interface sprite by its number

Nothing is stored: a picture is made when first asked for and kept in memory (the last KEEP of them); browsers and
Discord keep it a day. A name or number that has no sprite answers 404. Only the standard library (the website's image
has no picture library): the sprites are 8-bit RGBA PNGs, and anything else is passed on as it is.

Used by the Discord game feed's posts (deploy/host/gamefeed.py).
"""

from __future__ import annotations

import re
import struct
import zlib
from collections import OrderedDict
from pathlib import Path

SCALE = 4  # 32 -> 128 pixels: Discord shows a thumbnail at 80 and a picture this size stays sharp
KEEP = 512
# the Skills tab's icons (sprites/ui, as the site's hiscores use them) and the side tabs' own
SKILLS = {"attack": 197, "strength": 198, "defence": 199, "ranged": 200, "prayer": 201, "magic": 202, "hitpoints": 203,
          "agility": 204, "herblore": 205, "thieving": 206, "crafting": 207, "fletching": 208, "mining": 209, "smithing": 210,
          "fishing": 211, "cooking": 212, "firemaking": 213, "woodcutting": 214, "runecraft": 215, "slayer": 216,
          "farming": 217, "hunter": 220, "construction": 221, "summoning": 222, "dungeoneering": 3028}
TABS = {"combat": 168, "stats": 898, "quest": 899, "inventory": 900, "equipment": 901, "prayers": 902, "spellbook": 903,
        "friends": 904, "ignore": 905, "logout": 906, "settings": 907, "emotes": 908, "music": 909}
NAMES = {**SKILLS, **TABS, "overall": 898, "quests": 899}
PATH = re.compile(r"/icon/(?:(item|ui)/(\d{1,6})|([a-z]{3,20}))\.png")
_made: OrderedDict[str, bytes] = OrderedDict()


def source(sprites: Path, path: str) -> Path | None:
    """The sprite file a /icon/ path names, or None."""
    m = PATH.fullmatch(path)
    if not m:
        return None
    if m.group(3):
        return sprites / "ui" / f"{NAMES[m.group(3)]}.png" if m.group(3) in NAMES else None
    return sprites / m.group(1) / f"{int(m.group(2))}.png"


def _chunk(kind: bytes, data: bytes) -> bytes:
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


def enlarge(png: bytes, scale: int = SCALE) -> bytes:
    """An 8-bit RGBA PNG with each pixel a scale x scale block, centred on a square clear canvas; anything else as it came."""
    if png[:8] != b"\x89PNG\r\n\x1a\n" or png[12:16] != b"IHDR":
        return png
    w, h, depth, colour, _, _, interlace = struct.unpack(">IIBBBBB", png[16:29])
    if (depth, colour, interlace) != (8, 6, 0) or not 0 < w <= 256 or not 0 < h <= 256:
        return png
    data, at = b"", 8
    while at + 8 <= len(png):
        n, kind = struct.unpack(">I4s", png[at:at + 8])
        if kind == b"IDAT":
            data += png[at + 8:at + 8 + n]
        at += 12 + n
    raw, line, rows, prev = zlib.decompress(data), w * 4, [], bytearray(w * 4)
    for y in range(h):
        f, row = raw[y * (line + 1)], bytearray(raw[y * (line + 1) + 1:(y + 1) * (line + 1)])
        for i in range(line):
            a = row[i - 4] if i >= 4 else 0
            b = prev[i]
            c = prev[i - 4] if i >= 4 else 0
            if f == 1:
                row[i] = (row[i] + a) & 255
            elif f == 2:
                row[i] = (row[i] + b) & 255
            elif f == 3:
                row[i] = (row[i] + (a + b) // 2) & 255
            elif f == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                row[i] = (row[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append(row)
        prev = row
    side = max(w, h) * scale
    left, top = (side - w * scale) // 2, (side - h * scale) // 2
    clear = b"\x00" + bytes(side * 4)
    out = [clear] * top
    for row in rows:
        wide = b"".join(bytes(row[x * 4:x * 4 + 4]) * scale for x in range(w))
        out += [b"\x00" + bytes(left * 4) + wide + bytes((side - left - w * scale) * 4)] * scale
    out += [clear] * (side - top - h * scale)
    return (b"\x89PNG\r\n\x1a\n" + _chunk(b"IHDR", struct.pack(">IIBBBBB", side, side, 8, 6, 0, 0, 0))
            + _chunk(b"IDAT", zlib.compress(b"".join(out), 9)) + _chunk(b"IEND", b""))


def icon(sprites: Path, path: str) -> bytes | None:
    """The enlarged picture for a /icon/ path, or None when there is no such sprite."""
    if path in _made:
        _made.move_to_end(path)
        return _made[path]
    f = source(sprites, path)
    try:
        png = enlarge(f.read_bytes()) if f else None
    except (OSError, ValueError, zlib.error, struct.error, IndexError):
        return None
    if png:
        _made[path] = png
        while len(_made) > KEEP:
            _made.popitem(last=False)
    return png


def answer(handler, path: str) -> bool:
    """Answers a /icon/ request on [handler] (serve.py's); False when the path is not one."""
    if not path.startswith("/icon/"):
        return False
    png = icon(handler.sprites, path)
    if png is None:
        handler.page("missing", 404)
    else:
        handler.send(200, png, "image/png", {"Cache-Control": "max-age=86400"})
    return True
