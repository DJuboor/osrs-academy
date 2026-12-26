"""The game's interface sprites (/sprite/ui/<id>.png, or <id>_<n>.png of a sprite with several frames), made from the cache
the live map reads (its index 8) when first asked for, as the client reads them (rt4 SpriteLoader): the frame placed on its
sprite's whole canvas, a frame with an alpha channel drawn with it. The last KEEP are kept in memory. The standard library
only, as the website's image has no picture library.
"""

from __future__ import annotations

import bz2
import re
import struct
import zlib
from functools import lru_cache

INDEX = 8
KEEP = 1024
NAME = re.compile(r"(\d{1,5})(?:_(\d{1,3}))?\.png")


def png(w: int, h: int, rows: list[bytes]) -> bytes:
    """An 8-bit RGBA PNG of [rows], each w pixels."""
    chunk = lambda kind, data: struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"".join(b"\0" + row for row in rows), 9)) + chunk(b"IEND", b""))


def unpack(container: bytes) -> bytes:
    """What a container of the cache holds: plain, or packed with bzip2 (its header left off) or gzip."""
    kind, size = container[0], int.from_bytes(container[1:5], "big")
    if kind == 0:
        return container[5:5 + size]
    body = container[9:9 + size]
    return bz2.decompress(b"BZh1" + body) if kind == 1 else zlib.decompress(body, 31)


def draw(data: bytes, frame: int | None) -> bytes | None:
    """A frame of a sprite as a PNG; None where it has no such frame. Only a sprite of one frame is named without its number."""
    u16 = lambda at: data[at] << 8 | data[at + 1]
    frames = u16(len(data) - 2)
    if frame is None and frames != 1 or frame is not None and not (frames > 1 and frame < frames):
        return None
    frame = frame or 0
    # at the end: the canvas, the palette's size, then each frame's place on the canvas and size; the palette before them
    at = len(data) - 7 - frames * 8
    width, height, colours = u16(at), u16(at + 2), data[at + 4]
    if not width or not height:
        return None
    place = lambda n: [u16(at + 5 + 2 * (k * frames + n)) for k in range(4)]
    black = b"\0\0\0\xff"
    # colour 0 is clear; the client's own marks for black (0 and 1) are black
    palette = [bytes(4)] + [data[p:p + 3] + b"\xff" if data[p:p + 3] != b"\0\0\1" else black for p in range(at - colours * 3, at, 3)]
    palette += [black] * (256 - len(palette))
    p = 0
    for n in range(frame):
        _, _, w, h = place(n)
        p += 1 + w * h * (2 if data[p] & 2 else 1)
    x, y, w, h = place(frame)
    flags, pixels, alpha = data[p], data[p + 1:p + 1 + w * h], data[p + 1 + w * h:p + 1 + 2 * w * h] if data[p] & 2 else None
    if flags & 1:  # written column by column
        pixels, alpha = (b and b"".join(b[r::h] for r in range(h)) for b in (pixels, alpha))
    rows = [bytes(4 * width)] * height
    for r in range(max(0, -y), min(h, height - y)):
        row = bytearray(b"".join([palette[c] for c in pixels[r * w:r * w + w]]))
        if alpha:
            row[3::4] = alpha[r * w:r * w + w]
        rows[y + r] = (bytes(4 * x) + row)[:4 * width].ljust(4 * width, b"\0")
    return png(width, height, rows)


@lru_cache(maxsize=KEEP)
def sprite(archives, name: str) -> bytes | None:
    """The sprite /sprite/ui/[name] is, from serve.Archives; None where the cache has none by that name."""
    m = NAME.fullmatch(name)
    container = archives.read(INDEX, int(m[1])) if archives and m else b""
    return draw(unpack(container), int(m[2]) if m[2] else None) if container else None
