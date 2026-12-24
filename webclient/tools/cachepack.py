"""The game's cache as the browser client fetches it: cachepack.py CACHE_DIR OUT_DIR writes OUT/cache/<name>.idx (the data file's
sectors, then each index file whole: its number, length and bytes, big-endian ints), OUT/cache/<name>.bin (the data file in pieces of
1 MiB) and OUT/cache.json (their names, the .idx first). A name is its content's hash, so a piece no build changed is one the
browser has. The groups are the cache's own, written again archive by archive, each in one run of sectors: what the client
needs to start comes first, the models and the music last."""
import hashlib, json, pathlib, sys

FIRST = [255, 28, 27, 26, 25, 24, 23, 22, 21, 20, 19, 18, 17, 16, 13, 10, 2, 3, 8, 9, 12, 11, 15, 0, 1, 5, 7, 4, 14, 6]
PIECE = 1 << 20


def main(cache: pathlib.Path, out: pathlib.Path) -> None:
    data = (cache / "main_file_cache.dat2").read_bytes()
    index = {int(f.name.rsplit("idx", 1)[1]): f.read_bytes() for f in cache.glob("main_file_cache.idx*")}
    assert set(index) <= set(FIRST), f"an archive this does not order: {set(index) - set(FIRST)}"
    new, written = {}, bytearray(520)  # no group starts at sector 0
    for archive in (a for a in FIRST if a in index):
        old, idx = index[archive], bytearray(len(index[archive]))
        for group in range(len(old) // 6):
            e = old[group * 6:group * 6 + 6]
            length, sector = int.from_bytes(e[:3], "big"), int.from_bytes(e[3:], "big")
            if not length or not sector:
                continue
            head = 10 if group > 0xFFFF else 8
            start, parts = len(written) // 520, -(-length // (520 - head))
            idx[group * 6:group * 6 + 6] = length.to_bytes(3, "big") + start.to_bytes(3, "big")
            for part in range(parts):
                s = bytearray(data[sector * 520:sector * 520 + 520].ljust(520, b"\0"))
                sector = int.from_bytes(s[head - 4:head - 1], "big")
                used = head + min(520 - head, length - part * (520 - head))
                s[used:] = bytes(520 - used)
                s[head - 4:head - 1] = (start + part + 1 if part + 1 < parts else 0).to_bytes(3, "big")
                written += s
        new[archive] = idx
    first = (len(written) // 520).to_bytes(4, "big") + b"".join(a.to_bytes(4, "big") + len(i).to_bytes(4, "big") + i for a, i in new.items())
    (out / "cache").mkdir(parents=True, exist_ok=True)
    names = []
    for ending, b in [(".idx", first)] + [(".bin", bytes(written[at:at + PIECE])) for at in range(0, len(written), PIECE)]:
        names.append(hashlib.sha256(b).hexdigest()[:20] + ending)
        (out / "cache" / names[-1]).write_bytes(b)
    for f in (out / "cache").iterdir():
        if f.name not in names:
            f.unlink()
    (out / "cache.json").write_text(json.dumps(names))
    print(f"cachepack: {len(written) / 1e6:.0f} MB in {len(names) - 1} pieces")


main(pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]))
