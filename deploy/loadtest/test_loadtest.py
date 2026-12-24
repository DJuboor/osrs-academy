"""deploy/loadtest/loadtest.py: the packets it sends are the client's. The same bytes are decoded by the server's own decoders
in LoginTests.aLoadGeneratorsLoginDecodes and QuickChatTest.the_load_generators_walk_and_chat_decode."""

import asyncio
import importlib.util
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("loadtest", ROOT / "deploy/loadtest/loadtest.py")
loadtest = importlib.util.module_from_spec(spec)
spec.loader.exec_module(loadtest)

# 2009scape's published login key, which a world without its own (the tests') opens a block with
STOCK = 96982303379631821170939875058071478695026608406924780574168393250855797534862289546229721580153879336741968220328805101128831071152160922518190059946555203865621183480223212969502122536662721687753974815205744569357388338433981424032996046420057284324856368815997832596174397728134370577184183004453899764051
LOGIN = (
    "100125000002120001010102fd01f7" + "00" * 152
    + "804aa8a090ea0bc3ff014523fce8009e2e505b5bd1d9b555289e2be7125a09fd8de265048d241c195de564abbc25810015d9fbb6c1f6d8984819b24b3b11ea73"
    "1a3ceed9f94eccb4cb073276f873182df2ae74ddc5ee180cfc3a533abeddd0a5276804265296618dce3408a918e7c997a26ae0aa43bcf0e526b0a7e0582e956cb5"
)


def test_the_login_block_is_the_one_the_servers_test_decodes():
    # Given the handshake's server key and the client's two seeds
    block = loadtest.login_block("load0001", "abcde12345", bytes.fromhex("0102030405060708"), STOCK, "806254492", (11, 22))
    # Then it is byte for byte what LoginTests holds, and its length field counts what follows it
    assert block.hex() == LOGIN
    assert struct.unpack(">H", block[1:3])[0] == len(block) - 3


def test_a_name_is_packed_as_the_server_unpacks_it():
    assert loadtest.name37("a") == 1
    assert loadtest.name37("Load0001") == loadtest.name37("load0001") == ((((((12 * 37 + 15) * 37 + 1) * 37 + 4) * 37 + 27) * 37 + 27) * 37 + 27) * 37 + 28


def test_walk_and_chat_are_the_bytes_the_servers_test_decodes():
    assert loadtest.walk_packet(3222, 3218).hex() == "d705800c960c12"
    assert loadtest.chat_packet(0).hex() == "ed070000050db8c700"


def test_the_scene_packet_gives_the_tile_the_player_stands_on():
    # Given the login's scene packet as the server's UpdateSceneGraph writes it for (3165, 3487, 0), four regions' keys in it
    x, y = 3165, 3487
    a = lambda v: bytes([v >> 8 & 255, v + 128 & 255])  # noqa: E731
    scene = a(x - ((x >> 3) - 6) * 8) + bytes(64) + bytes([128]) + struct.pack(">H", x >> 3) + a(y >> 3) + a(y - ((y >> 3) - 6) * 8)
    assert loadtest.start_tile(scene) == (x, y)


def test_towns_are_shared_out_by_their_weights():
    spots = [loadtest.town(i) for i in range(20)]
    assert spots.count((3165, 3487)) == 5 and len(set(spots)) == len(loadtest.TOWNS)


def test_each_ai_calls_from_its_own_address_counted_from_the_first():
    # Given fw.sh's block from 198.18.0.1, Then AI first+i takes the i-th address, across the byte's edge; none given: the machine's own
    assert [loadtest.source("198.18.0.1", i) for i in (0, 1, 254, 399)] == ["198.18.0.1", "198.18.0.2", "198.18.0.255", "198.18.1.144"]
    assert loadtest.source(None, 3) is None


def test_a_browsers_frames_carry_the_bytes_and_the_worlds_come_back_whole():
    # Given a browser's side of a WebSocket, When it writes a short packet and a long one
    sent = bytearray()
    w = loadtest.Frames(type("W", (), {"write": lambda _, data: sent.extend(data)})())
    for data in (b"\x5d", bytes(300)):
        sent.clear()
        w.write(data)
        # Then each is one masked binary frame of those bytes
        at = 2 if len(data) < 126 else 4
        assert sent[0] == 0x82 and sent[1] & 0x80
        assert bytes(b ^ sent[at + (i & 3)] for i, b in enumerate(sent[at + 4:])) == data

    async def back() -> bytes:
        raw, r = asyncio.StreamReader(), asyncio.StreamReader()
        raw.feed_data(b"\x82\x03abc" + b"\x82\x7e\x01\x2c" + bytes(300) + b"\x88\x00")
        await loadtest.unframe(raw, w, r)
        return await r.read()

    # And the world's frames, short and long, come out as one stream until its close
    assert asyncio.run(back()) == b"abc" + bytes(300)
