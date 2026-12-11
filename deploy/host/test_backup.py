"""deploy/host/backup.sh and restore.sh with S3: run for real on a made-up world, with `docker` and `aws` stood in for."""

import os
import re
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
DOCKER = """#!/bin/sh
# `docker exec ... mariadb-dump`: a dump; `docker exec -i ... mariadb`: stdin kept; `docker inspect`: no such container
case "$*" in
  *mariadb-dump*) [ -z "$CUT_DUMP" ] || { echo "CREATE TABLE members"; exit 0; }
    printf -- '-- Current Database: `global`\\nCREATE TABLE members (name text);\\n-- Current Database: `mysql`\\nINSERT INTO global_priv VALUES (1);\\n'
    printf -- '-- Current Database: `global`\\nCREATE VIEW v;\\n-- Dump completed on 2026-12-07  4:30:02\\n' ;;
  *"mariadb -uroot"*) cat > "$STUB/loaded.sql" ;;
  *) exit 1 ;;
esac
"""
AWS = """#!/bin/sh
# `aws s3 cp [flags] <from> <to>`, `aws s3 ls <prefix>/` and `aws s3api put-object --bucket --key --body [--if-none-match *]`
# (refused where the key is there), s3://bucket/ being the directory $STUB/bucket/
echo "$*" >> "$STUB/aws.log"
[ -z "$AWS_DOWN" ] || { echo "upload failed: Unable to locate credentials" >&2; exit 1; }
path() { case $1 in s3://*) echo "$STUB/${1#s3://}" ;; *) echo "$1" ;; esac; }
for a in "$@"; do from=$to; to=$a; done
case "$2" in
  put-object) while [ $# -gt 0 ]; do case $1 in --bucket) b=$2 ;; --key) k=$2 ;; --body) f=$2 ;; --if-none-match) new=1 ;; esac; shift; done
      [ -z "$new" ] || [ ! -e "$STUB/$b/$k" ] || { echo "An error occurred (PreconditionFailed)" >&2; exit 254; }
      mkdir -p "$(dirname "$STUB/$b/$k")" && cp "$f" "$STUB/$b/$k" ;;
  cp) case $to in */) to=$to$(basename "$from") ;; esac
      mkdir -p "$(dirname "$(path "$to")")" && cp "$(path "$from")" "$(path "$to")" ;;
  ls) for f in "$(path "$to")"*; do [ -f "$f" ] && echo "2026-12-07 04:30:05 $(wc -c < "$f") $(basename "$f")"; done; true ;;
esac
"""


@pytest.fixture
def host(tmp_path):
    """A worlds' directory with one world, `express`, and stand-ins for docker and aws first on the PATH."""
    stub = tmp_path / "stub"
    stub.mkdir()
    for name, text in (("docker", DOCKER), ("aws", AWS)):
        (stub / name).write_text(text)
        (stub / name).chmod(0o755)
    players = tmp_path / "rs/express/data/players"
    players.mkdir(parents=True)
    (players / "zander.json").write_text('{"name": "zander"}')
    (tmp_path / "rs/secrets.env").write_text("DB_PASSWORD=x\n")
    env = {**os.environ, "PATH": f"{stub}:{os.environ['PATH']}", "STUB": str(stub), "ACADEMY_REMOTE": str(tmp_path / "rs"),
           "ACADEMY_BACKUP_S3": "s3://bucket/backups"}
    run = lambda script, *args, **more: subprocess.run(["bash", str(ROOT / "deploy/host" / script), *args], env={**env, **more}, capture_output=True, text=True)
    return tmp_path / "rs", stub, run


def status(rs: Path) -> dict:
    return dict(l.split("=", 1) for l in (rs / "backups/express/status").read_text().splitlines())


def test_a_nights_archive_is_uploaded_encrypted_and_comes_back_from_the_bucket(host):
    rs, stub, run = host
    # When the backup runs with a bucket named
    r = run("backup.sh", "express")
    # Then the archive is in the bucket's daily tier, sent with SSE, the log names it with its size, and the status says so
    assert r.returncode == 0, r.stderr
    (name,) = [p.name for p in (stub / "bucket/backups/daily/express").iterdir()]
    assert f"backup: uploaded s3://bucket/backups/daily/express/{name} " in r.stdout
    # put only if new (the host's role may write over nothing), with the checksum the bucket's Object Lock asks for, under
    # a name no other run has (to the second)
    log = (stub / "aws.log").read_text()
    assert f"s3api put-object --bucket bucket --key backups/daily/express/{name} " in log
    assert "--server-side-encryption AES256 --if-none-match * --checksum-algorithm SHA256" in log
    assert re.fullmatch(r"express-\d{4}-\d\d-\d\d-\d{6}\.tar\.gz", name)
    s = status(rs)
    assert s["ok"] == "1" and s["s3"] == "uploaded" and s["archive"] == name and int(s["bytes"]) > 0
    # When the save is lost and the archive is listed and restored from the bucket, accounts too
    (rs / "express/data/players/zander.json").write_text("{}")
    listed = run("restore.sh", "express", "--list").stdout
    assert f"s3://bucket/backups/daily/express/{name}" in listed and str(rs / "backups/express" / name) in listed
    r = run("restore.sh", "express", f"s3://bucket/backups/daily/express/{name}", "--db")
    # Then the save and the accounts database are the archive's, and what was there is kept beside
    assert r.returncode == 0, r.stderr
    assert (rs / "express/data/players/zander.json").read_text() == '{"name": "zander"}'
    assert "Dump completed" in (stub / "loaded.sql").read_text() and "fetched " + name in r.stdout
    # but not the database server's own users (the `mysql` schema), which are the machine's that made the archive
    loaded = (stub / "loaded.sql").read_text()
    assert "CREATE TABLE members" in loaded and "CREATE VIEW v" in loaded and "global_priv" not in loaded
    assert [p for p in (rs / "express").glob("data.before-restore-*/players/zander.json") if p.read_text() == "{}"]


def test_a_restore_keeps_the_builds_own_files_in_academy_and_brings_back_the_worlds(host):
    rs, stub, run = host
    # Given a night's archive of a world whose academy holds the build's presets and the owner's own preset
    academy = rs / "express/data/academy"
    academy.mkdir()
    (academy / "presets.json").write_text("old build")
    (academy / "world-preset.json").write_text("the owner's")
    assert run("backup.sh", "express").returncode == 0
    (name,) = [p.name for p in (rs / "backups/express").glob("*.tar.gz")]
    # When a newer build has shipped its presets, the owner's preset is lost, and the archive is restored
    (academy / "presets.json").write_text("new build")
    (academy / "world-preset.json").unlink()
    r = run("restore.sh", "express", str(rs / "backups/express" / name))
    # Then the build's file stays the build's and the world's own comes back
    assert r.returncode == 0, r.stderr
    assert (academy / "presets.json").read_text() == "new build" and (academy / "world-preset.json").read_text() == "the owner's"


def test_an_archive_from_before_the_rename_restores_its_lab_folder_as_academy(host):
    rs, stub, run = host
    # Given an archive made before the rename, when the world's own files were in data/lab
    old = rs / "old"
    (old / "lab").mkdir(parents=True)
    (old / "lab/world-preset.json").write_text("the owner's")
    subprocess.run(["tar", "-C", str(old), "-czf", str(rs / "old.tar.gz"), "lab"], check=True)
    # When it is restored, Then the world's own files are back in data/academy
    r = run("restore.sh", "express", str(rs / "old.tar.gz"))
    assert r.returncode == 0, r.stderr
    assert (rs / "express/data/academy/world-preset.json").read_text() == "the owner's"


def test_a_failed_upload_or_a_cut_dump_fails_the_run_and_says_why(host):
    rs, stub, run = host
    # When the bucket cannot be reached: the archive is still made, the run fails, the status names the upload
    r = run("backup.sh", "express", AWS_DOWN="1")
    s = status(rs)
    assert r.returncode == 1 and s["ok"] == "0" and s["s3"] == "failed" and "could not upload the archive to s3://bucket/backups/daily/express/" in s["note"]
    assert (rs / "backups/express" / s["archive"]).is_file()
    # When the dump ends without mariadb-dump's last line
    r = run("backup.sh", "express", CUT_DUMP="1")
    assert r.returncode == 1 and "is not whole" in status(rs)["note"]
