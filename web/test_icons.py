"""The game's icons enlarged for Discord's posts (icons.py, /icon/)."""
import struct
import zlib

import icons


def png(w: int, h: int) -> bytes:
    raw = b"".join(b"\x00" + bytes([255, 0, 0, 255]) * w for _ in range(h))
    chunk = lambda k, d: struct.pack(">I", len(d)) + k + d + struct.pack(">I", zlib.crc32(k + d))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


def test_a_sprite_is_served_square_and_four_times_as_large_by_name_or_number(tmp_path):
    # Given the Attack icon's sprite, 3 by 2 pixels
    (tmp_path / "ui").mkdir()
    (tmp_path / "ui" / "197.png").write_bytes(png(3, 2))
    # When it is asked for by its skill's name, then it is a 12 by 12 picture; a name with no sprite is none
    out = icons.icon(tmp_path, "/icon/attack.png")
    assert struct.unpack(">II", out[16:24]) == (12, 12)
    assert icons.icon(tmp_path, "/icon/nosuchname.png") is None and icons.icon(tmp_path, "/icon/item/4151.png") is None
