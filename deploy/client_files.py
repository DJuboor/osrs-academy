#!/usr/bin/env python3
"""The client's files as the TLS proxy serves them from disk (deploy/config.py caddyfile: https://<domain>/client/), laid
out by a ship beside the copies it places in each world's data (deploy/ship/ship.sh):

    python3 deploy/client_files.py <client.jar> <its .sig> <its .stamp.sig> <the ship's line> <out> [<zip> ...]

writes <out>/<build>/client.jar with the zips under their own names, and <out>/version.json: what a world's
/api/client/version says of that jar (platform.live.ClientJar: build, sha256, size, stamp, the two signatures, the
ship's line as its note). A client with update_url checks it exactly as it checks a world's answer (the client's
AcademyUpdate), so the files' host is trusted with nothing: the signatures are the ship's, read from the files it made, and
nothing here signs. Prints the build.
"""

from __future__ import annotations

import hashlib
import json
import re
import shutil
import sys
import zipfile
from pathlib import Path


def version(jar: Path, sig: str, stamp_sig: str, note: str) -> dict:
    """What version.json says of [jar]: ClientJar.version's keys with the ship's signatures and its line."""
    with zipfile.ZipFile(jar) as z:
        build, stamp = (z.read(n).decode().strip() if n in z.namelist() else "" for n in ("academy-build.txt", "academy-stamp.txt"))
    return {"build": build, "sha256": hashlib.sha256(jar.read_bytes()).hexdigest(), "size": jar.stat().st_size,
            "stamp": int(stamp) if stamp.isdigit() else None, "sig": sig, "stamp_sig": stamp_sig, "note": note}


def place(jar: Path, sig: Path, stamp_sig: Path, note: str, out: Path, zips: list[Path]) -> dict:
    """Lays [out] out and returns the version written; a build the proxy's route would not name is refused."""
    v = version(jar, sig.read_text().strip(), stamp_sig.read_text().strip(), note)
    if not re.fullmatch(r"[0-9a-z-]+", v["build"]):
        raise SystemExit(f"client_files: {jar} names no build the proxy serves (academy-build.txt: {v['build']!r})")
    build = out / v["build"]
    build.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(jar, build / "client.jar")
    for z in zips:
        shutil.copyfile(z, build / z.name)
    (out / "version.json").write_text(json.dumps(v))
    return v


if __name__ == "__main__":
    if len(sys.argv) < 6:
        raise SystemExit(__doc__)
    jar, sig, stamp_sig, note, out = sys.argv[1:6]
    print(place(Path(jar), Path(sig), Path(stamp_sig), note, Path(out), [Path(z) for z in sys.argv[6:]])["build"])
