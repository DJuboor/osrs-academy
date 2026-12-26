"""The cache tool's packed pieces (server/tools/cache/pieces.py): what packing keeps, and what a loose file does."""
from pathlib import Path
import shutil
import subprocess
import sys

import pytest

TOOL = Path(__file__).parents[1] / "server/tools/cache/pieces.py"


@pytest.fixture
def cache(tmp_path):
    shutil.copy(TOOL, tmp_path)
    for path in ("rs601/loc/7.dat", "rs601/loc/12.dat", "rs601/frames/3212/0.dat", "osrs/seq9/base.dat"):
        put(tmp_path, path, path)
    put(tmp_path, "rs601/texture/sprites.txt", "a list")
    run(tmp_path, "pack", "rs601/frames")
    return tmp_path


def put(cache, path, text):
    (cache / path).parent.mkdir(parents=True, exist_ok=True)
    (cache / path).write_text(text)


def run(cache, *args):
    return subprocess.run([sys.executable, "-B", "pieces.py", *args], cwd=cache, check=True, capture_output=True, text=True).stdout


def files(cache):
    return {str(p.relative_to(cache)): p.read_bytes() for p in cache.rglob("*") if p.is_file() and p.name != "pieces.py"}


def test_packed_and_unpacked_again_gives_the_same_archives(cache):
    packed = files(cache)
    assert set(packed) == {"osrs.zip", "rs601.zip", "rs601/frames.zip", "rs601/texture/sprites.txt"}
    run(cache, "unpack", "rs601", "osrs")
    assert (cache / "rs601/frames/3212/0.dat").read_text() == "rs601/frames/3212/0.dat"
    run(cache, "pack")
    assert files(cache) == packed


def test_a_loose_piece_wins_and_packs_into_its_own_archive_alone(cache):
    packed = files(cache)
    put(cache, "rs601/loc/7.dat", "changed")
    assert "7  rs601/loc/7.dat  (loose)" in run(cache, "ls", "rs601/loc/7.dat")
    run(cache, "pack")
    after = files(cache)
    assert {p for p in packed if packed[p] != after[p]} == {"rs601.zip"}
    assert b"changed" in after["rs601.zip"]


def test_a_removed_piece_is_in_no_archive(cache):
    run(cache, "remove", "rs601/loc/7.dat")
    assert "rs601/loc/7.dat" not in run(cache, "ls", "rs601")
    assert "rs601/loc/12.dat" in run(cache, "ls", "rs601")
