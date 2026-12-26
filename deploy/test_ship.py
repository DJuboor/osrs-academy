"""deploy/ship/ship.sh: what others merged on GitHub is refused before any of it reaches this checkout."""
import base64
import os
import shutil
import subprocess
import zipfile
from pathlib import Path

import pytest

SHIP = Path(__file__).with_name("ship") / "ship.sh"


def git(cwd, *args, who="owner@x"):
    env = {**os.environ, **{f"GIT_{r}_{k}": who for r in ("AUTHOR", "COMMITTER") for k in ("NAME", "EMAIL")}}
    return subprocess.run(["git", *args], cwd=cwd, env=env, check=True, capture_output=True, text=True).stdout.strip()


def test_anothers_merge_is_refused_before_it_is_pulled_or_run(tmp_path):
    # Given a shipped main, and a deploy script another maintainer merged on GitHub since
    origin, here, theirs, stubs = (tmp_path / n for n in ("origin.git", "here", "theirs", "stubs"))
    git(tmp_path, "init", "-q", "--bare", "-b", "main", str(origin))
    git(tmp_path, "clone", "-q", str(origin), str(here))
    git(here, "checkout", "-q", "-B", "main")
    git(here, "config", "user.email", "owner@x")
    (here / "deploy/ship").mkdir(parents=True)
    for f in ("ship.sh", "parity-paths.sh"):
        shutil.copy(SHIP.with_name(f), here / "deploy/ship" / f)
    git(here, "add", "."), git(here, "commit", "-q", "-m", "shipped"), git(here, "push", "-q", "origin", "main")
    shipped = git(here, "rev-parse", "main")
    (tmp_path / "ships.jsonl").write_text(f'{{"sha": "{shipped}"}}\n')
    git(tmp_path, "clone", "-q", str(origin), str(theirs))
    (theirs / "deploy/publish.sh").write_text(f"#!/bin/sh\ntouch {tmp_path}/ran\n")
    (theirs / "deploy/publish.sh").chmod(0o755)
    git(theirs, "add", "."), git(theirs, "commit", "-q", "-m", "a new publish", who="other@x"), git(theirs, "push", "-q", "origin", "main")
    stubs.mkdir()  # deploy/config.py's answers: this machine, one players' world, the rl image behind
    (stubs / "uv").write_text(f"""#!/bin/sh
case "$*" in *"get host") echo local ;; *"get data_dir") echo {tmp_path} ;; *"get player_worlds") echo normal ;; *stale*) echo moved ;; esac
""")
    (stubs / "uv").chmod(0o755)
    env = {**os.environ, "PATH": f"{stubs}:{os.environ['PATH']}", "RA_CONFIG": str(tmp_path / "config.yaml")}
    env.pop("SHA", None)
    ship = lambda *a: subprocess.run(["bash", "deploy/ship/ship.sh", "a line", *a], cwd=here, env=env, capture_output=True, text=True)
    # When it ships, then the commit is named and nothing of it is here
    got = ship()
    assert got.returncode == 1 and "other@x" in got.stdout and "--force" in got.stdout, got.stdout + got.stderr
    assert git(here, "rev-parse", "main") == shipped and not (tmp_path / "ran").exists()
    # And with BEHIND=1 main goes on without it
    env["BEHIND"] = "1"
    got = ship()
    assert "goes with the next ship" in got.stdout and git(here, "rev-parse", "main") == shipped and not (tmp_path / "ran").exists(), got.stdout + got.stderr
    del env["BEHIND"]
    # And with --force, after it is read, main takes it and its script runs
    ship("--force")
    assert git(here, "rev-parse", "main") != shipped and (tmp_path / "ran").exists()


@pytest.fixture
def ship(tmp_path):
    """`ship(relayed=..., fails=..., args=...)` runs a public ship of a dev world and three players' worlds from its own tree,
    with deploy/stack.sh stood in for: (its exit code, its output, stack.sh's and curl's calls in order)."""
    here = tmp_path / "here"
    here.mkdir()
    git(here, "init", "-q", "-b", "main")
    git(here, "config", "user.email", "owner@x")
    (here / "deploy/ship").mkdir(parents=True)
    (here / "deploy/issues").mkdir()
    for f in ("ship.sh", "parity-paths.sh"):
        shutil.copy(SHIP.with_name(f), here / "deploy/ship" / f)
    log = f'echo "$(basename $0) $*" >> {tmp_path}/calls'
    # stack.sh: every world runs an older build; one named in <tmp>/fails does not hand over, and there is no room for the first
    # standby of the one in <tmp>/full
    for name, text in (("deploy/stack.sh", f'case "$1" in moved) echo "old1234 server/x"; exit ;; status) exit ;; esac\n{log}\nif [ "$1 $2" = "standby $(cat {tmp_path}/full 2>/dev/null)" ]; then rm {tmp_path}/full; exit 3; fi\n[ "$1" != handover ] || ! grep -qw "$2" {tmp_path}/fails'),
                       ("deploy/ship/bootcheck.sh", log), ("deploy/worktrees.sh", ":")):
        (here / name).write_text(f"#!/bin/bash\n{text}\n")
        (here / name).chmod(0o755)
    git(here, "add", "."), git(here, "commit", "-q", "-m", "shipped")
    sha = git(here, "rev-parse", "--short", "main")
    git(here, "worktree", "add", "-q", "--detach", ".worktrees/aws", sha)
    (tmp_path / "ships.jsonl").write_text(f'{{"sha": "{sha}", "client": "{sha}"}}\n')
    stubs = tmp_path / "stubs"
    stubs.mkdir()
    (stubs / "uv").write_text(f"""#!/bin/sh
case "$*" in *"get host"|*" host "*) echo local ;; *"get data_dir") echo {tmp_path} ;; *"get dev_worlds") echo dev ;;
  *"get player_worlds") echo express quest normal ;; *"get worlds") echo dev express quest normal ;; *" env "*) for w; do :; done; echo AGENT_PORT=$w ;; esac
""")
    # a world's port is its name here; it says how many people it has as <tmp>/people does ("express 7"), and any other request is a countdown
    (stubs / "curl").write_text(f"""#!/bin/sh
cat > /dev/null
for url; do :; done
case "$url" in */api/worlds) w=${{url#*localhost:}}; echo "{{\\"people\\": $(sed -n "s/^${{w%%/*}} //p" {tmp_path}/people)}}"; exit ;; esac
echo countdown >> {tmp_path}/calls
echo '{{}}'
""")
    (tmp_path / "people").touch()
    for f in stubs.iterdir():
        f.chmod(0o755)

    def run(relayed=(), fails=(), args=(), sha=sha, PARITY="0"):
        for w in relayed:
            (tmp_path / w).mkdir(exist_ok=True)
            (tmp_path / w / "relay").write_text("academy-relay:old\n")
        (tmp_path / "fails").write_text(" ".join(fails))
        env = {**os.environ, "PATH": f"{stubs}:{os.environ['PATH']}", "RA_CONFIG": str(tmp_path / "config.yaml"), "SHA": sha, "PARITY": PARITY, "TMPDIR": str(tmp_path)}
        r = subprocess.run(["bash", "deploy/ship/ship.sh", "a line", *args], cwd=here / ".worktrees/aws", env=env, capture_output=True, text=True, stdin=subprocess.DEVNULL)
        calls = tmp_path / "calls"
        return r.returncode, r.stdout + r.stderr, calls.read_text().splitlines() if calls.exists() else []

    return run


ALL = ("dev", "express", "quest", "normal")


def test_worlds_with_a_relay_are_handed_over_and_never_counted_down_or_restarted(ship):
    code, out, calls = ship(relayed=ALL)
    # Then the dev world first, its boot read, then every world by its standby and the handover
    assert code == 0, out
    assert calls[:3] == ["stack.sh standby dev", "stack.sh handover dev", "bootcheck.sh dev"]
    assert all(calls.index(f"stack.sh standby {w}") < calls.index(f"stack.sh handover {w}") for w in ALL)
    assert not any(c == "countdown" or c.split()[1] in ("go", "up", "relay") and c.split()[-1] in ALL for c in calls)
    assert "express quest normal: the players go to the next server" in out and "update timer" not in out


@pytest.mark.parametrize("moved", ("server/tools/cache/seq.dat", "client/a.java"))
def test_a_client_for_a_changed_game_cache_is_placed_once_every_player_is_on_the_new_server(ship, tmp_path, moved):
    # Given a cache, or a client, that differs from the last shipped client's, and this commit's client built and signed for
    tree, key = tmp_path / "here/.worktrees/aws", tmp_path / "key.pem"
    for name, text in ((moved, "new"), ("deploy/client_files.py", "import sys, os\nos.makedirs(sys.argv[5])\nopen(sys.argv[5] + '/version.json', 'w')"),
                       ("webclient/scripts/place.sh", f"#!/bin/sh\necho placed >> {tmp_path}/calls")):
        (tree / name).parent.mkdir(parents=True, exist_ok=True)
        (tree / name).write_text(text)
    (tree / "webclient/scripts/place.sh").chmod(0o755)
    git(tree, "add", "."), git(tree, "commit", "-q", "-m", "moved")
    sha = git(tree, "rev-parse", "--short", "HEAD")
    subprocess.run(["openssl", "genpkey", "-algorithm", "RSA", "-out", key], check=True, capture_output=True)
    public = subprocess.run(["openssl", "pkey", "-in", key, "-pubout", "-outform", "DER"], check=True, capture_output=True).stdout
    (tree / "client/target").mkdir(parents=True)
    with zipfile.ZipFile(tree / "client/target/client-1.0.0.jar", "w") as z:
        for n, t in (("build", sha), ("stamp", "1"), ("update-key", base64.b64encode(public).decode())):
            z.writestr(f"academy-{n}.txt", t)
    for n, t in (("cp", ""), ("mv", ""), ("just", ""), ("uv", (tmp_path / "stubs/uv").read_text().split("\n", 1)[1].replace('case "$*" in', f'case "$*" in *client_signing_key) echo {key} ;; *web_play) echo true ;;'))):
        (tmp_path / "stubs" / n).write_text(f"#!/bin/sh\n{t}\n")
        (tmp_path / "stubs" / n).chmod(0o755)
    code, out, calls = ship(relayed=ALL, sha=sha)
    assert code == 0, out
    # Then the client is built and signed for either, and put where players' clients look for it after the moves, or before
    placed = calls.index("placed")
    moves = [calls.index(f"stack.sh handover {w}") for w in ("express", "quest", "normal")]
    assert placed > max(moves) if "cache" in moved else placed < min(moves), calls


def test_a_world_that_does_not_hand_over_stays_as_it_is_and_ends_the_ship(ship):
    # Given a players' world in the background whose handover fails
    code, out, calls = ship(relayed=ALL, fails=("quest",))
    # Then the others have moved, it is never restarted, and nothing after the worlds is done
    assert code == 1 and "NOT on" in out and "quest. Their old servers run on" in out
    assert "stack.sh handover normal" in calls and "stack.sh up services" not in calls and not {"stack.sh up quest", "stack.sh go quest", "countdown"} & set(calls)


def test_the_world_with_the_fewest_people_moves_first(ship, tmp_path):
    # Given seven people on express, two on the quest world, and a normal world that does not say
    (tmp_path / "people").write_text("express 7\nquest 2\n")
    code, out, calls = ship(relayed=ALL)
    # Then whoever holds the fullest world's move holds no other world's
    assert code == 0, out
    assert [c.split()[-1] for c in calls if c.startswith("stack.sh standby ")] == ["dev", "normal", "quest", "express"]


def test_a_world_with_no_room_beside_the_others_moves_after_them(ship, tmp_path):
    # Given a host whose memory does not take the third world's next server while the others' two run
    (tmp_path / "full").write_text("quest")
    code, out, calls = ship(relayed=ALL)
    # Then it is tried again once they have moved, and the ship goes on to its end
    assert code == 0, out
    again = [i for i, c in enumerate(calls) if c == "stack.sh standby quest"][1]
    assert max(calls.index("stack.sh handover express"), calls.index("stack.sh handover normal")) < again < calls.index("stack.sh handover quest") < calls.index("stack.sh up services")


def test_a_dev_world_that_does_not_hand_over_ends_the_ship_before_any_players_world(ship):
    code, _, calls = ship(relayed=ALL, fails=("dev",))
    assert code == 1 and calls == ["stack.sh standby dev", "stack.sh handover dev"]


def test_worlds_without_a_relay_ship_as_before_and_get_one_only_when_asked(ship, tmp_path):
    code, out, calls = ship()
    assert code == 0 and "restarts express quest normal onto standbys" in out, out
    assert calls.count("countdown") == 3 and all(f"stack.sh go {w}" in calls for w in ALL) and not any("relay" in c or "handover" in c for c in calls)
    # When it is asked for, Then each is counted down as ever and fitted in place of its go
    (tmp_path / "calls").unlink()
    code, out, calls = ship(args=("--relay",))
    assert code == 0 and calls.count("countdown") == 3 and all(f"stack.sh relay {w}" in calls and f"stack.sh go {w}" not in calls for w in ALL), out


def test_a_dev_ship_touches_the_dev_world_alone(ship):
    code, out, calls = ship(args=("--dev", "--relay"))
    assert code == 0 and calls == ["stack.sh relay dev", "bootcheck.sh dev"], out
    code, out, calls = ship(relayed=("dev",), args=("--dev",))
    assert code == 0 and calls[2:] == ["stack.sh standby dev", "stack.sh handover dev", "bootcheck.sh dev"], out


RL, BENCH = "server/src/main/platform/rl", "research/rl/league/bench"


@pytest.mark.parametrize("path,checked", [(f"{RL}/Seats.kt", False), (f"{RL}/README.md", False), (f"{RL}/Team.kt", True), (f"{RL}/Newcomer.kt", True),
                                          (f"{BENCH}/accepted.json", False), (f"{BENCH}/zuk/tests/panel/baseline.py", True), (f"{BENCH}/zuk/environment/practice/seeds.json", True)])
def test_only_what_a_bench_fight_reads_starts_the_parity_check(ship, tmp_path, path, checked):
    # Given a commit since the last ship that changes one file of the RL platform or the Bench
    here = tmp_path / "here"
    (here / path).parent.mkdir(parents=True)
    (here / path).write_text("changed\n")
    (here / "deploy/ship/parity.sh").write_text(f"#!/bin/sh\necho parity $* >> {tmp_path}/calls\n")
    (here / "deploy/ship/parity.sh").chmod(0o755)
    git(here, "add", "."), git(here, "commit", "-q", "-m", "a change")
    sha = git(here, "rev-parse", "--short", "main")
    git(here / ".worktrees/aws", "checkout", "-q", "--detach", sha)
    # When it ships, then the check runs before a world is touched, or not at all
    code, out, calls = ship(relayed=ALL, sha=sha, PARITY="")
    assert code == 0, out
    assert ("parity --remembered" in calls) == checked and (not checked or calls[0] == "parity --remembered")


@pytest.fixture
def ahead(ship, tmp_path):
    """The ship's checkout with a client commit since the last ship, its builds stood in for by what each writes; `made()` is what
    was built since the last call."""
    here, tree, key = tmp_path / "here", tmp_path / "here/.worktrees/aws", tmp_path / "key.pem"
    subprocess.run(["openssl", "genpkey", "-algorithm", "RSA", "-out", key], check=True, capture_output=True)
    public = base64.b64encode(subprocess.run(["openssl", "pkey", "-in", key, "-pubout", "-outform", "DER"], check=True, capture_output=True).stdout).decode()
    build = f"""import subprocess, sys, zipfile, os
os.makedirs("client/target", exist_ok=True)
sha = subprocess.check_output(["git", "rev-parse", "--short", "HEAD"], text=True).strip()
with zipfile.ZipFile("client/target/client-1.0.0.jar", "w") as z:
    for n, t in (("build", sha), ("stamp", "1"), ("update-key", "{public}")): z.writestr(f"academy-{{n}}.txt", t)
    z.writestr("natives/macosx-universal/libjogl_desktop.dylib", "signed")
"""
    for name, text in (("client/a.java", "new"), ("make.py", build), ("server/tools/cache/build.sh", "#!/bin/sh\n"), (".gitignore", "target\n"),
                       ("deploy/client_files.py", "import sys, os, zipfile\nd = sys.argv[5] + '/' + zipfile.ZipFile(sys.argv[1]).read('academy-build.txt').decode()\n"
                        "os.makedirs(d)\nopen(d + '/client.jar', 'w')\nopen(sys.argv[5] + '/version.json', 'w')"),
                       ("webclient/scripts/place.sh", f"#!/bin/sh\necho place.sh $* >> {tmp_path}/calls\n")):
        (here / name).parent.mkdir(parents=True, exist_ok=True)
        (here / name).write_text(text)
        (here / name).chmod(0o755)
    git(here, "add", "."), git(here, "commit", "-q", "-m", "a client change")
    uv = (tmp_path / "stubs/uv").read_text().split("\n", 1)[1]
    for n, t in (("uv", uv.replace('case "$*" in', f'case "$*" in *client_signing_key) echo {key} ;; *web_play) echo true ;; *mac_sign_id) echo me ;;')),
                 ("codesign", "echo TeamIdentifier=ABC >&2"), ("just", f"""echo "just $*" >> {tmp_path}/calls
case "$*" in "client build") python3 make.py ;;
  "client friends-zips") rm -rf client/target/friends; mkdir -p client/target/friends; echo mac > client/target/friends/x-mac.zip; [ ! -e {tmp_path}/apple-is-down ] ;; esac""")):
        (tmp_path / "stubs" / n).write_text(f"#!/bin/sh\n{t}\n")
        (tmp_path / "stubs" / n).chmod(0o755)
    git(tree, "checkout", "-q", "--detach", "main")

    def run(*args):
        (tmp_path / "calls").unlink(missing_ok=True)
        return ship(relayed=ALL, args=args, sha=git(here, "rev-parse", "--short", "main"))

    run.tree, run.tmp = tree, tmp_path
    return run


def zips(calls):
    return calls.count("just client friends-zips")


def test_a_preparation_touches_no_world_and_the_ship_takes_what_it_made(ahead):
    code, out, calls = ahead("--prepare")
    assert code == 0 and "no world was touched" in out, out
    assert "stack.sh build" in calls and "stack.sh images services ahead" in calls and zips(calls) == 1
    assert not [c for c in calls if any(w in c for w in ("standby", "handover", "go ", "up ", "countdown"))] and "place.sh --local target/ahead" in calls
    code, out, calls = ahead()
    assert code == 0 and zips(calls) == 0 and "as prepared" in out, out


def test_a_ship_makes_again_what_a_preparation_left_unsigned_or_was_changed_since(ahead):
    # Apple did not sign: the preparation says it is not ready, and leaves nothing a ship would take
    (ahead.tmp / "apple-is-down").touch()
    code, out, _ = ahead("--prepare")
    assert code == 1 and "NOT ready: clients" in out, out
    (ahead.tmp / "apple-is-down").unlink()
    assert ahead("--prepare")[0] == 0
    # a zip that is not the one signed, or a client committed since
    (ahead.tree / "client/target/friends/x-mac.zip").write_text("other")
    code, out, calls = ahead()
    assert code == 0 and zips(calls) == 1, out


def test_a_ship_waits_for_the_one_under_way(ahead):
    lock = ahead.tmp / "here/.git/ship.lock"
    hold = ["/usr/bin/lockf", "-k"] if os.path.exists("/usr/bin/lockf") else ["flock"]
    # it lets go once the ship stands in line behind it (or never does: ten seconds)
    waits = f"n=0; until pgrep -f '{lock} .*shi[p].sh' >/dev/null || [ $((n += 1)) -gt 100 ]; do sleep .1; done"
    other = subprocess.Popen([*hold, str(lock), "sh", "-c", f"echo in; {waits}; echo other-done >> {ahead.tmp}/order"], stdout=subprocess.PIPE)
    other.stdout.readline()
    code, out, calls = ahead("--prepare")
    assert code == 0 and "waiting for it" in out and (ahead.tmp / "order").exists(), out
    other.wait()
