"""deploy/client_files.py: the client's files as a ship lays them out for the TLS proxy, and the proxy's route to them;
webclient/scripts/place.sh: the browser client's."""

import hashlib
import importlib.util
import json
import os
import re
import shutil
import subprocess
import zipfile
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]


def module(name: str):
    spec = importlib.util.spec_from_file_location(name, ROOT / f"deploy/{name}.py")
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


client_files, config = module("client_files"), module("config")


def jar(path: Path, build: str = "abc1234", stamp: str = "1796000000") -> Path:
    with zipfile.ZipFile(path, "w") as z:
        z.writestr("academy-build.txt", build + "\n")
        z.writestr("academy-stamp.txt", stamp + "\n")
    return path


def test_a_ship_lays_out_the_build_and_the_version_a_world_would_give(tmp_path):
    # Given a built jar, the ship's two signatures of it and the friends' zips
    j = jar(tmp_path / "client-1.0.0.jar")
    (tmp_path / "client.jar.sig").write_text("c2ln\n")
    (tmp_path / "client.jar.stamp.sig").write_text("c3RhbXA=")
    zips = [tmp_path / "osrs-academy-windows-x64.zip", tmp_path / "osrs-academy-mac.zip"]
    for z in zips:
        z.write_bytes(z.name.encode())
    # When they are laid out
    out = tmp_path / "out"
    v = client_files.place(j, tmp_path / "client.jar.sig", tmp_path / "client.jar.stamp.sig", "bank tabs", out, zips)
    # Then the build's folder holds the jar and the zips, and version.json says of the jar what a world's answer does
    assert sorted(p.relative_to(out).as_posix() for p in out.rglob("*") if p.is_file()) == [
        "abc1234/client.jar", "abc1234/osrs-academy-mac.zip", "abc1234/osrs-academy-windows-x64.zip", "version.json"]
    assert (out / "abc1234/client.jar").read_bytes() == j.read_bytes()
    assert v == json.loads((out / "version.json").read_text()) == {
        "build": "abc1234", "sha256": hashlib.sha256(j.read_bytes()).hexdigest(), "size": j.stat().st_size, "stamp": 1796000000,
        "sig": "c2ln", "stamp_sig": "c3RhbXA=", "note": "bank tabs"}
    # and the proxy's route names every file placed (what else could lie there it refuses: deploy/test_config.py)
    served = re.compile(config.FILES)
    assert all(served.search("/client/" + p.relative_to(out).as_posix()) for p in out.rglob("*") if p.is_file())


def test_a_build_the_proxy_would_not_name_is_refused(tmp_path):
    j = jar(tmp_path / "client.jar", build="../x")
    (tmp_path / "s").write_text("c2ln")
    with pytest.raises(SystemExit):
        client_files.place(j, tmp_path / "s", tmp_path / "s", "line", tmp_path / "out", [])
    assert not (tmp_path / "out").exists()


def test_every_file_a_browser_page_names_stays_on_the_host(tmp_path):
    # Given a host that is this machine, and the tools place.sh asks (the settings, the build) answering for it
    web, bin_, play = tmp_path / "tree/webclient", tmp_path / "bin", tmp_path / "data/web/play"
    shutil.copytree(ROOT / "webclient/scripts", web / "scripts")
    shutil.copytree(ROOT / "webclient/page", web / "page")
    bin_.mkdir()
    (bin_ / "git").write_text("#!/bin/sh\necho $BUILD\n")
    (bin_ / "uv").write_text(f"""#!/bin/sh
case "$*" in *"get login_modulus") echo 7 ;; *"get brand") echo Academy ;; *"get host") echo local ;; *"get data_dir") echo {tmp_path}/data ;;
*"get web_play") echo True ;; *"get domain") echo example.org ;; *web-client) echo '{{}}' ;; esac
""")
    for f in bin_.iterdir():
        f.chmod(0o755)

    def placed(build: str, *pieces: str) -> None:
        site = web / "target/site"
        shutil.rmtree(site, ignore_errors=True)
        (site / "cache").mkdir(parents=True)
        for f in ("client.wasm", "client.wasm-runtime.js", "files.pack"):
            (site / f).write_text(f)
        for piece in pieces:
            (site / "cache" / piece).write_text(piece)
        (site / "cache.json").write_text(json.dumps(pieces))
        (site / "build.txt").write_text(f"{build} 7\n")
        subprocess.run([web / "scripts/place.sh"], check=True, env={**os.environ, "PATH": f"{bin_}:{os.environ['PATH']}", "BUILD": build})

    # When builds are placed one after another, each with its own index and a last piece they share
    for n, build in enumerate(("1aaaaaa", "2bbbbbb", "3cccccc", "4dddddd")):
        placed(build, f"{n:020x}.idx", f"{n + 16:020x}.bin", f"{255:020x}.bin")
    # Then the three newest are there with every file they name, and what only the oldest named is gone
    kept = {p.parent.name: json.loads(p.read_text()) for p in play.glob("*/cache.json")}
    assert sorted(kept) == ["2bbbbbb", "3cccccc", "4dddddd"]
    assert sorted(p.name for p in (play / "cache").iterdir()) == sorted({name for names in kept.values() for name in names})
