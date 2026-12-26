"""The interface sprites made from the cache (uisprites.py, /sprite/ui/) and the icons enlarged for Discord's posts (icons.py, /icon/)."""
import gzip
import struct

import icons
import uisprites


class Cache:
    """serve.Archives' read, of these sprites."""

    def __init__(self, sprites: dict[int, bytes]):
        self.sprites = sprites

    def read(self, index: int, archive: int) -> bytes:
        return self.sprites.get(archive, b"") if index == 8 else b""


def sprite(canvas: tuple[int, int], colours: list[int], *frames: tuple) -> bytes:
    """A sprite as the cache packs it: each frame its x, y, width, height, flags (1 by columns, 2 with alpha) and bytes."""
    data = b"".join(bytes([flags]) + pixels for *_, flags, pixels in frames) + b"".join(c.to_bytes(3, "big") for c in colours)
    data += struct.pack(">HHB", *canvas, len(colours)) + b"".join(struct.pack(">H", f[k]) for k in range(4) for f in frames) + struct.pack(">H", len(frames))
    packed = gzip.compress(data)
    return b"\2" + struct.pack(">II", len(packed), len(data)) + packed


def test_a_sprite_is_served_square_and_four_times_as_large_by_name_or_number(tmp_path):
    # Given the Attack icon's sprite in the cache, and an item's picture, each 3 by 2 pixels
    (tmp_path / "item").mkdir()
    (tmp_path / "item" / "995.png").write_bytes(uisprites.png(3, 2, [bytes([255, 0, 0, 255]) * 3] * 2))
    cache = Cache({197: sprite((3, 2), [0xFF0000], (0, 0, 3, 2, 0, bytes([1] * 6)))})
    # When each is asked for, by its skill's name or its number, then it is a 12 by 12 picture; a name with no sprite is none
    for path in ("/icon/attack.png", "/icon/ui/197.png", "/icon/item/995.png"):
        out = icons.icon(tmp_path, cache, path)
        assert struct.unpack(">II", out[16:24]) == (12, 12), path
    for path in ("/icon/nosuchname.png", "/icon/item/4151.png", "/icon/ui/198.png"):
        assert icons.icon(tmp_path, cache, path) is None, path


def test_an_interface_sprite_is_drawn_from_the_cache_as_the_client_reads_it():
    # Given a sprite of two frames on a 3 by 2 canvas: one written by columns, one at an offset with an alpha channel
    red, black, half = b"\xff\0\0\xff", b"\0\0\0\xff", b"\xff\0\0\x80"
    two = sprite((3, 2), [0xFF0000, 1], (0, 0, 2, 2, 1, bytes([1, 0, 2, 1])), (2, 1, 1, 1, 2, bytes([1, 0x80])))
    cache = Cache({440: two, 7: sprite((1, 1), [0xFF0000], (0, 0, 1, 1, 0, b"\x01"))})
    clear = bytes(4)
    # Then each frame is its picture on the whole canvas, colour 0 clear and the client's mark for black black
    assert uisprites.sprite(cache, "440_0.png") == uisprites.png(3, 2, [red + black + clear, clear + red + clear])
    assert uisprites.sprite(cache, "440_1.png") == uisprites.png(3, 2, [clear * 3, clear * 2 + half])
    # and a sprite goes by its number alone only when it has one frame
    assert uisprites.sprite(cache, "7.png") == uisprites.png(1, 1, [red])
    for name in ("440.png", "440_2.png", "7_0.png", "8.png", "../7.png", "interfaces.json"):
        assert uisprites.sprite(cache, name) is None, name
    assert uisprites.sprite(None, "7.png") is None
