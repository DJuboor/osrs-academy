"""deploy/stack.sh's builds: run for real from a made-up checkout, with `ssh`, `rsync`, `git` and `uv` stood in for, so
every command a host would be given is in a log."""

import concurrent.futures
import json
import os
import subprocess
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
SHA = "abc1234"
REGISTRY = "123456789012.dkr.ecr.us-east-1.amazonaws.com"
SSH = """#!/bin/sh
# `ssh <host> <command>`: the command is noted. A host has this commit's build once $STUB/built lists it (a build lists
# it), the registry an image once $STUB/registry does (a push lists it), and a host a published image $STUB/images does.
while [ "$1" = -o ]; do shift 2; done   # ssh's options (stack.sh's connect retries)
echo "$1: $2" >> "$STUB/ssh.log"
case "$2" in
  *config-hash*) [ -f "$STUB/proxy" ] ;;   # the TLS proxy runs with the settings it would be made with (STUB/proxy)
  *"caddy reload"*|*"caddy validate"*) [ ! -f "$STUB/refused" ] ;;   # its new Caddyfile is taken, unless STUB/refused
  *"ss -Htn"*) cat "$STUB/players" 2>/dev/null || echo 0 ;;   # the browser connections open through it
  "test -f "*/.built) grep -qx "$1" "$STUB/built" ;;
  "test -s "*/standby.id) test -f "$STUB/standby" ;;   # a standby was made (STUB/standby)
  "test -s "*) exit 1 ;;   # no file of rl-runs is there yet
  "grep -qsx "*) grep -qx "$1" "$STUB/tree" ;;   # a host has this commit's tree once $STUB/tree lists it (its build.txt lists it)
  "echo "*/build.txt) echo "$1" >> "$STUB/tree" ;;
  *"{{.Config.Image}}"*) cat "$STUB/running" 2>/dev/null ;;   # the image a world's server runs and the sum of its last start
  "cat "*/standby.id*) cat "$STUB/standby" 2>/dev/null ;;
  *MemAvailable*) cat "$STUB/avail" 2>/dev/null || echo 65536 ;;   # MiB available on the host
  "docker port "*) test -f "$STUB/wire" ;;   # the net container publishes the browser client's port (STUB/wire)
  "echo yes"*) if [ -f "$STUB/lost" ]; then rm "$STUB/lost"; exit 255; fi   # the connection was lost at the last ask
    echo yes; case "$2" in *"{{.State.Running}}"*) [ ! -f "$STUB/dead" ] && echo true || echo false ;; esac ;;
  *"{{.State.Running}}"*academy-express-server-1*) [ ! -f "$STUB/dead" ] && echo true || echo false ;;   # the running server is gone (STUB/dead)
  *"{{.State.Running}}"*) echo true ;;
  "cat ~/rs/services."*) f=${2#*/services.}; cat "$STUB/services.${f%% *}" 2>/dev/null ;;   # what the services last went up from, as the last run noted it
  "echo "*" > "*/services.*) set -- $2; echo "$2" > "$STUB/${4##*/}" ;;
  "rm -f "*/services.envsum) rm -f "$STUB/services.envsum" ;;
  "docker ps --format '{{.Names}}'") cat "$STUB/names" 2>/dev/null ;;   # the containers that run
  "cat "*/relay" "*) cat "$STUB/relay" 2>/dev/null || true ;;   # the world's relay, and a handover under way
  "cat "*/moving" "*) cat "$STUB/moving" 2>/dev/null || true ;;
  *PASSAGE_PORT*) case "$2" in *server-1*) echo 17001 ;; *) echo 17002 ;; esac ;;
  *academy.held) [ ! -f "$STUB/unheld" ] ;;
  "curl "*handover*) ;;
  "curl "*) sed -n 1p "$STUB/update"; ! sed -n 1p "$STUB/update" | grep -q LOST || touch "$STUB/lost"; [ "$(wc -l < "$STUB/update")" -lt 2 ] || sed -i.was 1d "$STUB/update" ;;   # GET /api/update: a line an ask, the last one from then on
  "date +%s") echo 1000 ;;
  *login-rsa.pem*) cat "$STUB/modulus" 2>/dev/null || true ;;   # the host's login key, once a test gives it one
  *"&& touch .built") echo "$1" >> "$STUB/built" ;;
  "docker pull "*) set -- $2; grep -qx "$4" "$STUB/registry" ;;
  "docker image inspect -f"*) echo sha256:0123456789abcdef ;;
  "docker image inspect "*) set -- $2; grep -qx "$4" "$STUB/images" ;;
  *"docker push "*) echo "$2" | sed -n 's/.*docker push -q \\([^ ]*\\).*/\\1/p' >> "$STUB/registry" ;;
  "uname -m"*) case "$1" in box2) echo aarch64 1000 1000 ;; *) echo x86_64 1000 1000 ;; esac ;;
  *"config --format json") echo '{"services": {}}' ;;
  *"cat > "*) cat > /dev/null ;;   # what is piped to it is read to its end, or the writer ends on a closed pipe
  "cat "*/worlds.json*) [ -f "$STUB/slow" ] && sleep 0.3; cat "$STUB/worlds.json" 2>/dev/null ;;   # the worlds the staff portal added there
esac
"""
STUBS = {
    "ssh": SSH,
    "rsync": '#!/bin/sh\necho "$@" >> "$STUB/rsync.log"\n',
    # a clean tree at this commit; `git diff --name-only` names $STUB/diff's paths
    "git": f'#!/bin/sh\ncase "$1" in rev-parse) echo {SHA} ;; diff) [ "$2" != --name-only ] || cat "$STUB/diff" 2>/dev/null ;; esac\n',
    "uv": '#!/bin/sh\nshift 3\nexec "$PYTHON" "$@"\n',  # `uv run -q --script deploy/config.py ...`
}


@pytest.fixture
def stack(tmp_path):
    """`stack(config, *args, built=(), registry=(), images=(), ok=True)` runs stack.sh with that config.yaml and returns
    what each host was told to do: {host: [commands]}, the rsync destinations under "rsync", and its output under "out"."""
    tree, stub = tmp_path / "tree", tmp_path / "stub"
    (tree / "deploy").mkdir(parents=True)
    (tree / "deploy/stack.sh").write_text((ROOT / "deploy/stack.sh").read_text())
    (tree / "deploy/config.py").symlink_to(ROOT / "deploy/config.py")
    (tree / "deploy/host").mkdir()
    (tree / "deploy/host/hostagent.py").symlink_to(ROOT / "deploy/host/hostagent.py")
    (tree / "server/tools/cache").mkdir(parents=True)
    stub.mkdir(exist_ok=True)
    for path, text in [(tree / "server/tools/cache/build.sh", "#!/bin/sh\n"), *((stub / n, t) for n, t in STUBS.items())]:
        path.write_text(text)
        path.chmod(0o755)

    def run(config: str, *args: str, built: tuple = (), registry: tuple = (), images: tuple = (), ok: bool = True) -> dict:
        (tmp_path / "config.yaml").write_text(config)
        (stub / "built").write_text("".join(f"{h}\n" for h in built))
        (stub / "registry").write_text("".join(f"{r}\n" for r in registry))
        (stub / "images").write_text("".join(f"{i}\n" for i in images))
        (stub / "tree").write_text("")
        env = {**os.environ, "PATH": f"{stub}:{os.environ['PATH']}", "STUB": str(stub), "PYTHON": sys.executable,
               "RA_CONFIG": str(tmp_path / "config.yaml")}
        r = subprocess.run(["bash", str(tree / "deploy/stack.sh"), *args], env=env, capture_output=True, text=True, stdin=subprocess.DEVNULL)
        assert (r.returncode == 0) == ok, r.stdout + r.stderr
        rsynced = stub / "rsync.log"
        told: dict = {"rsync": [l.split()[-1] for l in (rsynced.read_text() if rsynced.exists() else "").splitlines()], "out": r.stdout}
        for line in (stub / "ssh.log").read_text().splitlines():
            if ": " in line and " " not in line.split(": ")[0]:
                told.setdefault(line.split(": ")[0], []).append(line.split(": ", 1)[1])
        return told

    return run


HOME = "host: box\ndata_dir: ~/rs\nworlds:\n  express: {id: 6}\n"
PUBLIC = HOME + f"registry: {REGISTRY}\nbuild_host: builder\n"
BUILD = (f"set -o pipefail; cd ~/rs/builds/{SHA} && f=deploy/docker/Dockerfile; [ ! -f $f.legacy ] || f=$f.legacy; docker build -f $f --target server "
         f"--build-arg UID=$(id -u) --build-arg GID=$(id -g) -t academy:{SHA} . >build.log 2>&1 && touch .built")
WIKI_ARGS = "--build-arg AGENT_URL=http://127.0.0.1:7796 --build-arg DOWNLOADS_URL=http://127.0.0.1:7796/api/client/download/"
COMPOSE = f"cd ~/rs/builds/{SHA} && docker compose -p academy-services -f deploy/docker/services.yml --project-directory . --env-file .env.services"


def test_without_a_registry_a_host_builds_its_own_images_as_before(stack):
    # Given a config that names no registry, and a host without this commit's build
    told = stack(HOME, "up", "all")
    # Then the tree goes to the host and the server image and every service's are built there
    assert told["rsync"] == [f"box:rs/builds/{SHA}/server/data/cache/"] and set(told) == {"rsync", "box", "out"}
    assert BUILD in told["box"]
    assert [c for c in told["box"] if " build -q " in c] == [f"{COMPOSE} build -q {WIKI_ARGS} wiki >/dev/null"] + [f"{COMPOSE} build -q {s} >/dev/null" for s in ("viewer", "web")]
    assert f"{COMPOSE} up -d --remove-orphans >/dev/null" in told["box"]
    assert not any(w in c for c in told["box"] for w in ("docker pull", "docker login", "docker push", "aws ecr"))


def test_without_a_registry_a_server_without_ai_play_builds_its_wiki_without_it(stack):
    # Given a config with AI play off and no registry
    told = stack(HOME + "defaults: {ai_play: false}\n", "up", "all")
    # Then the host's own wiki build carries AI_PLAY=0, as a build host's would (its AI play pages left out)
    assert [c for c in told["box"] if " build -q " in c and " wiki " in c] == [f"{COMPOSE} build -q {WIKI_ARGS} --build-arg AI_PLAY=0 wiki >/dev/null"]


def test_with_a_registry_the_build_host_builds_and_pushes_and_the_host_only_pulls(stack):
    # Given a registry that lacks this commit's images, and no build of it anywhere
    told = stack(PUBLIC, "up", "all")
    # Then both machines get the tree; the build host builds each image, the wiki with this config's addresses, and pushes it
    assert told["rsync"] == [f"box:rs/builds/{SHA}/server/data/cache/", f"builder:rs/builds/{SHA}/server/data/cache/"]
    bh, box = " | ".join(told["builder"]), " | ".join(told["box"])
    wiki = next(c.split("docker push -q ")[1].split()[0] for c in told["builder"] if "docker push" in c and "academy-wiki" in c)
    assert BUILD in told["builder"] and f"docker tag academy:{SHA} {REGISTRY}/academy:{SHA}" in bh
    assert f"--target wiki --build-arg AGENT_URL=http://127.0.0.1:7796 --build-arg DOWNLOADS_URL=http://127.0.0.1:7796/api/client/download/ -t {wiki} ." in bh
    assert f"--target viewer --build-arg BUILD={SHA} -t {REGISTRY}/academy-viewer:{SHA} ." in bh  # the commit as an argument, not a file
    assert f"--target web  -t {REGISTRY}/academy-web:{SHA} ." in bh
    assert bh.count("docker push -q ") == 4 and "ECR_" in bh and "docker login --username AWS --password-stdin " + REGISTRY in bh
    # and the host builds nothing: each image is pulled and given the name the compose files run
    assert "docker build" not in box and " build -q " not in box and "docker push" not in box
    for ref, name in ((f"{REGISTRY}/academy:{SHA}", f"academy:{SHA}"), (wiki, "academy-wiki"), (f"{REGISTRY}/academy-viewer:{SHA}", "academy-viewer"),
                      (f"{REGISTRY}/academy-web:{SHA}", "academy-web")):
        assert f"docker pull -q {ref} >/dev/null" in told["box"] and f"docker tag {ref} {name} && docker rmi {ref} >/dev/null" in told["box"]
    assert f"touch ~/rs/builds/{SHA}/.built" in told["box"] and f"{COMPOSE} up -d --remove-orphans >/dev/null" in told["box"]


def test_the_services_alone_take_the_tree_and_their_own_images_never_the_servers(stack):
    # Given a registry without this commit's images, and a ship that brings up the services alone (no world moved)
    told = stack(PUBLIC, "up", "services")
    # Then the host and the build host get the tree once each, and only the services' images are built and pulled
    assert told["rsync"] == [f"box:rs/builds/{SHA}/server/data/cache/", f"builder:rs/builds/{SHA}/server/data/cache/"]
    assert not any("--target server" in c or BUILD in c or f"academy:{SHA}" in c for c in told["builder"] + told["box"])
    assert f"docker pull -q {REGISTRY}/academy-web:{SHA} >/dev/null" in told["box"] and f"touch ~/rs/builds/{SHA}/.built" not in told["box"]


def test_a_ship_has_the_wikis_image_built_before_it_touches_a_world(stack, tmp_path):
    # Given a registry without this commit's wiki: its image is built, pushed and pulled, and nothing is started
    told = stack(PUBLIC, "images", "services")
    assert any("--target wiki" in c for c in told["builder"]) and not any(" up -d" in c or "--target server" in c for c in told["builder"] + told["box"])
    # and a host without a registry is asked for nothing: it builds its own as the services go up
    assert not any("docker build" in c for c in stack(HOME, "images", "services").get("box", []))


def test_moved_names_what_a_world_runs_and_why_it_would_restart(stack, tmp_path):
    # Given express running an older build, its start's configuration sum kept or not
    (tmp_path / "stub/running").write_text("academy:old1234 -\n")
    # Then with nothing a world runs from moved, it names that build alone
    assert stack(HOME, "moved", "express")["out"] == "old1234\n"
    # and a moved server path, or another configuration than its start's, is why it restarts
    (tmp_path / "stub/diff").write_text("server/src/main/core/Server.kt\n")
    assert stack(HOME, "moved", "express")["out"] == "old1234 server/src/main/core/Server.kt\n"
    (tmp_path / "stub/diff").unlink()
    (tmp_path / "stub/running").write_text("academy:old1234 0000000000000000\n")
    assert stack(HOME, "moved", "express")["out"] == "old1234 its configuration\n"
    # and a world with no server restarts
    (tmp_path / "stub/running").write_text("- -\n")
    assert stack(HOME, "moved", "express")["out"] == "- no server runs\n"


def test_an_image_the_registry_has_is_pulled_and_the_build_host_is_left_alone(stack):
    # Given a registry that holds this commit's server image (another ship pushed it)
    told = stack(PUBLIC, "build", registry=(f"{REGISTRY}/academy:{SHA}",))
    # Then the host takes the tree and the image, and nothing is asked of the build host
    assert told["rsync"] == [f"box:rs/builds/{SHA}/server/data/cache/"] and "builder" not in told
    assert f"docker tag {REGISTRY}/academy:{SHA} academy:{SHA} && docker rmi {REGISTRY}/academy:{SHA} >/dev/null" in told["box"]
    assert not any("docker build" in c for c in told["box"])


def test_a_build_host_of_another_architecture_builds_for_the_hosts_platform(stack):
    # Given an arm64 build host (box2) for an x86 host, and a registry without this commit's images
    told = stack(HOME + f"registry: {REGISTRY}\nbuild_host: box2\n", "build")
    built = " | ".join(told["box2"])
    # Then it takes only the tree, no build of its own, and builds the server image for linux/amd64 as the host's user
    assert f"box2:rs/builds/{SHA}/server/data/cache/" in told["rsync"] and BUILD not in told["box2"]
    assert (f"docker build --platform linux/amd64 -f $(ls deploy/docker/Dockerfile.legacy 2>/dev/null || echo deploy/docker/Dockerfile) --target server "
            f"--build-arg UID=$(id -u) --build-arg GID=$(id -g) -t {REGISTRY}/academy:{SHA} .") in built
    assert f"docker push -q {REGISTRY}/academy:{SHA}" in built and "docker tag academy:" not in built


def test_rl_true_fetches_the_released_model_and_runs_the_pinned_rl_image(stack):
    # Given a walk-up config with the RL services on, and a host with the pinned rl image
    told = stack(HOME + "rl: true\nimages: {rl: 'academy-rl:r1'}\n", "up", "services", images=("academy-rl:r1",))
    box = " | ".join(told["box"])
    # Then the host fetches the one model's checkpoint from the release, checked against the sum fight.json pins (not the
    # SHA256SUMS on the same host), and writes its manifest; no wall.json is asked of a release
    t = json.loads((ROOT / "research/rl/league/fight.json").read_text())
    run, unit = t["model"].split("/")
    assert f"curl -fsSL -o {run}-{unit}.pt.part https://osrs-academy.org/research/files/models/{run}-{unit}.pt" in box
    assert f"set -e; sum={t['model_sha256']}; " in box
    assert '"union": "released"' in box and not any("wall.json" in c for c in told["box"] if not c.startswith("test -s"))
    # and the rl image is the published one, built nowhere here; a fight server started by hand before is taken out, then
    # the services come up and the image they ran is marked
    assert "--target rl" not in box and "docker tag academy-rl:r1 academy-rl" in box
    assert box.index("docker rm -f rlfight") < box.index(f"{COMPOSE} up -d --remove-orphans")
    assert "echo sha256:0123456789abcdef > ~/rs/services.rl.id" in box


def test_rl_true_without_a_registry_or_the_pinned_image_builds_it_from_this_tree(stack):
    # Given the RL services on, no registry, and a host without the pinned commit's rl image (a clone of the public
    # repository: its pins name commits it never had; a host's older academy-rl is not taken instead)
    told = stack(HOME + "rl: true\n", "up", "services", images=("academy-rl",))
    box = " | ".join(told["box"])
    # Then this tree's research/rl goes to the host and is built there under its content's tag, and runs as academy-rl
    tag = f"academy-rl:tree-{SHA[:12]}"
    assert "box:rs/research-build/rl/" in told["rsync"] and f"docker build -q -f $f -t {tag} . >/dev/null" in box
    assert f"docker tag {tag} academy-rl" in box and f"{COMPOSE} up -d --remove-orphans >/dev/null" in told["box"]


def test_with_a_registry_a_research_image_it_lacks_stops_and_says_how_to_publish_it(stack):
    # Given the RL services on and a registry without the pinned rl image
    told = stack(PUBLIC + "rl: true\n", "up", "services", registry=(f"{REGISTRY}/academy:{SHA}",), ok=False)
    # Then nothing is built on the host or started, and the way to publish it is named
    assert "just research publish rl" in told["out"] and not any(" up -d " in c or "--target rl" in c for c in told["box"])


def test_a_pinned_research_image_is_pulled_from_the_registry_by_its_commit(stack):
    # Given a registry that holds the rl image of the commit the deploy pins (its tags are immutable: never :latest)
    ref = f"{REGISTRY}/academy-rl:r1"
    told = stack(PUBLIC + f"rl: true\nimages: {{rl: '{ref}'}}\n", "up", "services", registry=(f"{REGISTRY}/academy:{SHA}", ref))
    # Then the host pulls that tag and runs it under the name the compose files use
    assert f"docker pull -q {ref} >/dev/null 2>&1" in told["box"] and f"docker tag {ref} academy-rl" in told["box"]
    assert not any(":latest" in c for h in ("box", "builder") for c in told.get(h, []))


def test_a_world_reaches_its_database_as_its_own_user_made_before_the_server_starts(stack, tmp_path):
    # Given a world of the express world's account group, built on the host already
    (tmp_path / "stub/rsync.log").touch()   # nothing is copied to a host that has the build
    told = stack(HOME + "  clone: {id: 9, group: express, preset: express}\n", "up", "clone", built=("box",))
    box = " | ".join(told["box"])
    # Then the host makes the worlds' user in the group's database (the home's) after this world's database is up and
    # before its server starts, with the password of the host's secrets
    db = box.index("docker compose -p academy-clone up -d db")
    user = box.index(f"bash ~/rs/builds/{SHA}/deploy/host/db-user.sh academy-express-db-1 ~/rs/secrets.env")
    assert db < user < box.index("docker compose -p academy-clone up -d --remove-orphans")
    assert "grep '^DB_APP_PASSWORD=' ~/rs/secrets.env" in box


def test_the_worlds_database_user_may_touch_rows_and_tables_of_global_only(tmp_path):
    # Given a host's secrets and a database container that notes what it is told
    (tmp_path / "secrets.env").write_text("DB_PASSWORD=rootpw\nDB_APP_PASSWORD=0123456789abcdef0123\n")
    (tmp_path / "docker").write_text('#!/bin/sh\necho "$@" > "$STUB/argv"; cat > "$STUB/sql"\n')
    (tmp_path / "docker").chmod(0o755)
    env = {**os.environ, "PATH": f"{tmp_path}:{os.environ['PATH']}", "STUB": str(tmp_path)}
    r = subprocess.run(["bash", str(ROOT / "deploy/host/db-user.sh"), "academy-express-db-1", str(tmp_path / "secrets.env")],
                       env=env, capture_output=True, text=True)
    assert r.returncode == 0, r.stdout + r.stderr
    # Then the user `game` gets the app password and only row and table rights on `global`: no DROP, no GRANT, no other schema
    sql = (tmp_path / "sql").read_text()
    assert "CREATE USER IF NOT EXISTS 'game'@'%' IDENTIFIED BY '0123456789abcdef0123'" in sql
    assert [l for l in sql.splitlines() if l.startswith("GRANT")] == ["GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER ON `global`.* TO 'game'@'%';"]
    # and the password goes in on stdin, never on a command line
    assert "0123456789abcdef0123" not in (tmp_path / "argv").read_text() and "rootpw" not in sql


def test_every_base_image_is_pinned_by_digest() -> None:
    """A tag names whatever its publisher pushed last; a digest names what was checked: the
    server half's and the research half's Dockerfiles, what they copy from, and the services' outside images."""
    import re
    files = [ROOT / "deploy/docker/Dockerfile", *sorted((ROOT / "research").glob("*/Dockerfile"))]
    copied = [m for f in files for m in re.findall(r"^COPY --from=(\S+)", f.read_text(), re.M) if "/" in m or ":" in m]
    # an image of the services with a registry or a tag is someone else's; academy-* and rlpool-train are built here
    outside = [m for m in re.findall(r"^\s*image:\s*(\S+)", (ROOT / "deploy/docker/services.yml").read_text(), re.M) if "/" in m or ":" in m]
    assert outside and [i for i in copied + outside if "@sha256:" not in i] == []
    for f in files:
        assert_from_pinned(f.read_text())


def assert_from_pinned(text: str) -> None:
    # a FROM naming an ARG is its default: a stage of the file, or a published image the deploy passes
    for arg, default in (line.split()[1].split("=", 1) for line in text.splitlines() if line.startswith("ARG ") and "=" in line):
        text = text.replace("${" + arg + "}", default)
    lines = [[w for w in line.split() if not w.startswith("--platform=")] for line in text.splitlines() if line.startswith("FROM ")]
    stages = {words[-1] for words in lines if "AS" in words}
    floating = [words[1] for words in lines if words[1] not in stages | {"scratch"} and "@sha256:" not in words[1]]
    assert lines and not floating, floating


def test_the_web_image_holds_every_sprite_folder_its_pages_ask_for() -> None:
    """The site asked for /sprite/item/ while its image copied sprites/ui alone: every item icon was a 404."""
    import re
    asked = {m for f in (ROOT / "web").glob("[sp]*/*.*") for m in re.findall(r"/sprite/([a-z]+)/", f.read_text(errors="ignore"))}
    web = (ROOT / "deploy/docker/Dockerfile").read_text().split(" AS web\n", 1)[1].split("\nFROM ", 1)[0]
    copied = set(re.findall(r"^COPY server/data/academy/sprites/([a-z]+) /sprites/", web, re.M))
    assert asked >= {"ui", "item"} and asked <= copied, asked - copied


def test_no_secret_a_tree_can_hold_reaches_the_images_build_context() -> None:
    """The build context is a build's whole tree, which holds .env.services (every secret of the host) and can hold a
    local run's tokens and login key under server/: the build stage copies server/ whole."""
    import re
    patterns = [l.strip().lstrip("/") for l in (ROOT / "deploy/docker/Dockerfile.dockerignore").read_text().splitlines()
                if l.strip() and not l.startswith("#")]
    # Docker's matching: ** any folders, * and ? within one; a folder's pattern takes all under it
    rx = [re.compile(re.escape(p).replace(r"\*\*/", "(.*/)?").replace(r"\*\*", ".*").replace(r"\*", "[^/]*").replace(r"\?", "[^/]") + "(/.*)?")
          for p in patterns]
    ignored = lambda path: any(r.fullmatch(path) for r in rx)
    for secret in (".env.services", "services.env", ".env.secrets", "config.yaml", "config.aws.yaml", "residents.yaml",
                   "server/data/academy/operator.token", "server/data/academy/research.token", "server/data/academy/update.token", "server/data/academy/login-rsa.pem"):
        assert ignored(secret), secret
    for needed in ("server/pom.xml", "server/src/main/core/Server.kt", "wiki/pages/Bank.wikitext", "web/serve.py",
                   "server/data/academy/presets.json", "server/data/configs/item_configs.json"):
        assert not ignored(needed), needed


def test_the_services_secrets_file_is_made_private_as_it_is_written(stack):
    # When the services start
    told = stack(HOME, "up", "services")
    # Then .env.services (services.env and the host's secrets.env) is written under umask 077, never opened to others first
    (write,) = [c for c in told["box"] if "> .env.services" in c]
    assert "umask 077" in write.split("> .env.services")[0] and "chmod" not in write


def test_the_rl_services_hold_the_research_token_never_the_operators(stack, tmp_path):
    # When a world comes up
    (tmp_path / "stub/rsync.log").touch()
    box = " | ".join(stack(HOME, "up", "express", built=("box",))["box"])
    # Then the host's secrets have a research token, and the world gets it beside its operator token, kept out of the sync
    assert "OPERATOR_TOKEN RESEARCH_TOKEN" in box and "--exclude academy/research.token" in box
    assert "grep '^RESEARCH_TOKEN=' ~/rs/secrets.env | cut -d= -f2- > ~/rs/express/data/academy/research.token" in box
    # And the fight server and the wall mount that one at /tmp/token, the operator token nowhere
    import yaml
    s = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())
    for name in ("rlfight", "rlarena"):
        assert [x["source"] for x in s["services"][name]["secrets"]] == ["research_token"], name
    assert s["secrets"] == {"research_token": {"environment": "RESEARCH_TOKEN"}}


def test_the_worlds_the_portal_added_on_the_host_are_copied_beside_the_config_and_shipped(stack, tmp_path):
    # Given the host's worlds.json with an added world, and one stopped
    (tmp_path / "stub/worlds.json").write_text(json.dumps({"express10": {"id": 10, "role": "express", "preset": "classic"},
                                                           "normal11": {"id": 11, "role": "normal", "stopped": True}}))
    told = stack(HOME, "up", "all", built=("box",))
    # Then the copy is beside the config, and the ship brings the running one up on this build and leaves the stopped one
    assert json.loads((tmp_path / "config.worlds.json").read_text())["express10"]["id"] == 10
    assert "up: express10 on academy:" + SHA in told["out"] and "normal11" not in told["out"]


def test_worlds_restarted_at_once_each_copy_the_added_worlds_without_tripping_on_the_others(stack, tmp_path):
    # Given a ship restarting three worlds in parallel, each copying the host's worlds.json while the others do
    (tmp_path / "stub/worlds.json").write_text(json.dumps({"express10": {"id": 10, "role": "express"}}))
    (tmp_path / "stub/slow").touch()
    with concurrent.futures.ThreadPoolExecutor(3) as pool:
        runs = [pool.submit(stack, HOME, "up", w, built=("box",)) for w in ("express", "express", "express")]
        # Then every one of them goes on to bring its world up
        assert all("up: express on academy:" + SHA in r.result()["out"] for r in runs)
    assert json.loads((tmp_path / "config.worlds.json").read_text())["express10"]["id"] == 10


def test_the_services_bring_the_host_agent_up_and_the_website_its_socket(stack):
    told = stack(HOME, "up", "services")
    box = " | ".join(told["box"])
    # Then the host has the agent's token, its config as JSON, the agent and its unit, restarted when either moved
    assert "OSRS_PLAYER_PASSWORD HOSTAGENT_TOKEN; do" in box
    assert "cat > ~/rs/config.json" in told["box"] and "cat > ~/rs/hostagent.py.new" in told["box"]
    assert "python3 hostagent.py.new unit ~/rs > $u.new" in box and "systemctl --user restart academy-hostagent" in box
    assert "mkdir -p ~/rs/web/client ~/rs/web/play ~/rs/web/status ~/rs/web/site ~/rs/hostagent" in box
    # And only the website has the socket's folder, by the host user's group
    import yaml
    svc = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())["services"]
    assert svc["web"]["group_add"] == ["${HOST_GID:-65534}"] and "${DATA_DIR}/hostagent:/hostagent" in svc["web"]["volumes"]
    assert svc["web"]["environment"]["HOSTAGENT_TOKEN"] == "${HOSTAGENT_TOKEN:-}"
    assert [n for n, v in svc.items() if "hostagent" in json.dumps(v)] == ["web"]


PLAYED = "host: box\ndata_dir: ~/rs\ndomain: example.org\nlogin_modulus: '1234567'\naddress: play.example.org\nviewer: {bind: 127.0.0.1}\nweb: {play: true}\nworlds:\n  express: {id: 6}\n  normal: {id: 5}\n"
PROXY_UP = f"{COMPOSE} up -d --no-deps tls >/dev/null"


def test_the_services_go_up_without_ending_a_browser_players_connection(stack, tmp_path):
    # Given the proxy that every browser player's connection goes through, running with the settings it would be made with
    (tmp_path / "stub").mkdir(exist_ok=True)
    (tmp_path / "stub/proxy").touch()
    told = stack(PLAYED, "up", "services")
    box = " | ".join(told["box"])
    # Then its sites go to a folder no build changes, by a reload when they differ, and the proxy is neither made anew nor restarted
    assert "cat > ~/rs/proxy/Caddyfile.new" in told["box"] and "caddy reload --config /etc/caddy/Caddyfile.new" in box
    assert "docker restart" not in box and PROXY_UP not in box
    # and the rest go up without it
    assert f"{COMPOSE} up -d --remove-orphans $({COMPOSE.split(' && ')[1]} config --services | grep -vx tls) >/dev/null" in told["box"]
    assert any(c.startswith("echo ") and "services.envsum" in c for c in told["box"])
    # and nothing it is made from is a path of the build's
    import yaml
    tls = yaml.safe_load((ROOT / "deploy/docker/services.yml").read_text())["services"]["tls"]
    assert "${DATA_DIR}/proxy:/etc/caddy:ro" in tls["volumes"] and not [v for v in tls["volumes"] if v.startswith(".")]


def test_a_caddyfile_the_proxy_refuses_fails_the_deploy(stack, tmp_path):
    (tmp_path / "stub").mkdir(exist_ok=True)
    (tmp_path / "stub/proxy").touch()
    (tmp_path / "stub/refused").touch()
    told = stack(PLAYED, "up", "services", ok=False)
    assert "refused its new Caddyfile and runs on with the one it had" in told["out"]
    assert not any("> ~/rs/services.envsum" in c for c in told["box"])


@pytest.mark.parametrize("players", ["0", "2", ""])
def test_a_proxy_that_must_be_made_anew_waits_until_nobody_plays_in_a_browser(stack, tmp_path, players):
    # Given a proxy that runs with other settings, and so many browser connections open ("": the host does not say)
    (tmp_path / "stub").mkdir(exist_ok=True)
    (tmp_path / "stub/players").write_text(players)
    told = stack(PLAYED, "up", "services")
    # Then it is made anew only when there is none; otherwise it runs on, and the next `up services` comes to it again
    assert any("dport = :53600 or dport = :53599" in c for c in told["box"])
    assert (PROXY_UP in " | ".join(told["box"])) == (players == "0") == any("> ~/rs/services.envsum" in c for c in told["box"])
    assert ("runs on as it was" in told["out"]) == (players != "0")


def test_a_proxy_left_running_is_made_anew_by_the_next_up_services_though_nothing_else_moved(stack, tmp_path):
    # Given services that went up whole, and a second time with nothing moved
    stub = tmp_path / "stub"
    stub.mkdir(exist_ok=True)
    (stub / "proxy").touch()
    stack(PLAYED, "up", "services")
    names = subprocess.run([sys.executable, str(ROOT / "deploy/config.py"), "services-containers"], capture_output=True, text=True, check=True,
                           env={**os.environ, "RA_CONFIG": str(tmp_path / "config.yaml")}).stdout
    (stub / "names").write_text(names)
    assert "services as they are" in stack(PLAYED, "up", "services")["out"]
    # When the proxy's settings alone change while somebody plays in a browser
    (stub / "proxy").unlink()
    (stub / "diff").write_text("deploy/docker/services.yml\n")
    (stub / "players").write_text("2")
    told = stack(PLAYED, "up", "services")
    assert "runs on as it was" in told["out"] and PROXY_UP not in " | ".join(told["box"])
    # Then the next one, with nobody there and nothing else moved, makes it anew, and the one after has nothing to do
    (stub / "diff").write_text("")
    (stub / "players").write_text("0")
    assert PROXY_UP in " | ".join(stack(PLAYED, "up", "services")["box"])
    assert "services as they are" in stack(PLAYED, "up", "services")["out"]


def test_the_discord_feeds_cron_line_is_for_a_host_with_the_bots_token_and_a_site(stack, tmp_path):
    line = lambda told: [c for c in told["box"] if "| crontab -" in c and "health.sh express" in c][-1]
    assert "feed collect" not in line(stack(HOME, "up", "express"))
    (tmp_path / "stub/modulus").write_text("1234567")
    assert "[ ! -f ~/rs/discord.env ] || echo '3-59/5 * * * * ACADEMY_REMOTE=~/rs python3 ~/rs/current-express/deploy/host/discord.py --site https://x.org feed collect" \
        in line(stack(HOME + "domain: x.org\nlogin_modulus: \"1234567\"\n", "up", "express"))


def test_a_standby_starts_beside_the_running_server_and_stops_nothing(stack, tmp_path):
    # Given a world built on the host with memory for a second server
    (tmp_path / "stub/rsync.log").touch()
    (tmp_path / "stub/standby").write_text("c2\n")
    told = stack(HOME, "standby", "express", built=("box",))
    box = " | ".join(told["box"])
    # Then this build's server is made beside the running one, held (STANDBY=1), low on CPU and logging GC to /tmp, and
    # the running server is neither stopped, restarted nor recreated
    assert "STANDBY=1 GC_LOG=/tmp/gc.log CPU_SHARES=128" in box and "up -d --no-deps --no-recreate --scale server=2 server" in box
    assert not any(w in box for w in ("docker stop", "restart server", "--remove-orphans", "docker run --rm"))
    # And the game cache the running world's players have is kept before this build's takes its place
    assert 0 < box.index("cp -al ~/rs/express/data/cache") < box.index("rsync -a --exclude players")
    # And with too little memory for its heap and 1 GiB (express's 6g), there is no standby: the ship restarts it plainly
    (tmp_path / "stub/avail").write_text("6000\n")
    (tmp_path / "stub/ssh.log").unlink()
    told = stack(HOME, "standby", "express", built=("box",), ok=False)
    assert "--scale server=2" not in " | ".join(told["box"]) and "up express" in told["out"]


def test_a_world_the_browser_client_first_plays_restarts_plainly_once_for_its_port(stack, tmp_path):
    # Given a public host with web.play on, and a world whose net container is from before it
    (tmp_path / "stub/rsync.log").touch()
    (tmp_path / "stub/standby").write_text("c2\n")
    (tmp_path / "stub/modulus").write_text("1234567")
    play = HOME + 'domain: x.org\nlogin_modulus: "1234567"\nweb: {play: true}\n'
    # Then no standby takes the old container over, which would leave the page without a world
    told = stack(play, "standby", "express", built=("box",), ok=False)
    assert "--scale server=2" not in " | ".join(told["box"]) and "up express" in told["out"]
    # And its up stops the server, saving its players, before the net container it lives in is made anew
    (tmp_path / "stub/ssh.log").unlink()
    box = " | ".join(stack(play, "up", "express", built=("box",))["box"])
    assert box.index("docker port academy-express-net-1 53600/tcp") < box.rindex("docker stop -t 90 academy-express-server-1") < box.index("up -d --remove-orphans")
    # When the port is there, Then the next ship has its standby as ever
    (tmp_path / "stub/wire").touch()
    (tmp_path / "stub/ssh.log").unlink()
    assert "--scale server=2" in " | ".join(stack(play, "standby", "express", built=("box",))["box"])


def test_go_stops_the_saved_server_and_sets_the_standby_going_in_its_place(stack, tmp_path):
    # Given a world with a standby that holds
    (tmp_path / "stub/standby").write_text("c2\n")
    told = stack(HOME, "go", "express", built=("box",))
    box = " | ".join(told["box"])
    # Then the running server stops (saving whoever is left) before the standby takes its name and its go
    stop, rename, go = (box.index(c) for c in ("docker stop -t 90 academy-express-server-1", "docker rename c2 academy-express-server-1",
                                                "docker exec c2 touch /tmp/academy.go"))
    assert stop < rename < go and "docker update --cpu-shares 8192 c2" in box


def test_a_relay_is_fitted_once_after_the_old_server_has_saved_and_kept_after(stack, tmp_path):
    # Given a world without a relay, whose server holds the ports itself
    (tmp_path / "stub/rsync.log").touch()
    box = " | ".join(stack(HOME, "relay", "express", built=("box",))["box"])
    # Then the relay's image has a name no prune takes, written down for every start after this one
    assert f"docker tag academy:{SHA} academy-relay:{SHA} && echo academy-relay:{SHA} > ~/rs/express/relay" in box
    # And it was started once beside the running world first: one that does not start never costs the world its server
    assert box.index("academy-express-relay-try") < box.index("docker tag") < box.index("docker stop -t 90 academy-express-server-1")
    # And with that name there, a start from any build runs that same relay, the old server stopped before it takes the ports
    (tmp_path / "stub/relay").write_text("academy-relay:old1234\n")
    (tmp_path / "stub/ssh.log").unlink()
    box = " | ".join(stack(HOME, "up", "express", built=("box",))["box"])
    assert "world.relay.yml RELAY_IMAGE=academy-relay:old1234" in box and "docker tag" not in box
    assert box.index("--filter name=^academy-express-relay-1") < box.index("up -d --remove-orphans")
    # and the standby takes players at the passage port the running server does not have
    (tmp_path / "stub/standby").write_text("c2\n")
    (tmp_path / "stub/ssh.log").unlink()
    box = " | ".join(stack(HOME, "standby", "express", built=("box",))["box"])
    assert "PASSAGE_PORT=17002" in box and "--no-deps --no-recreate --scale server=2 server" in box


def handover(stack, tmp_path, *update: str, ok: bool = False, **env: str) -> dict:
    """`stack.sh handover express` with a standby that holds and the server's answers to GET /api/update, in turn."""
    for name, text in (("standby", "c2\n"), ("relay", "academy-relay:old1234\n"), ("update", "".join(f"{u}\n" for u in update))):
        (tmp_path / "stub" / name).write_text(text)
    os.environ.update({"HANDOVER_ANSWER": "0", "STANDBY_WAIT": "0", **env})
    try:
        return stack(HOME, "handover", "express", built=("box",), ok=ok)
    finally:
        for k in ("HANDOVER_ANSWER", "STANDBY_WAIT", *env):
            os.environ.pop(k)


READY, MOVING, DONE = '{"handover": null}', '{"handover": "moving", "left": 3}', '{"handover": "done", "left": 0}'


def test_a_handover_stops_the_old_server_only_once_everyone_has_moved(stack, tmp_path):
    told = handover(stack, tmp_path, READY, MOVING, MOVING, DONE, ok=True)
    box = " | ".join(told["box"])
    # Then the held standby is named to the running server, neither coming back by itself meanwhile, and the old one stops at "done"
    held, call, stop, rename = (box.index(c) for c in ("test -f /tmp/academy.held", "-X POST", "docker stop -t 90 academy-express-server-1",
                                                       "docker rename c2 academy-express-server-1"))
    assert held < box.index("docker update --restart no academy-express-server-1") < call < stop < rename
    assert "/api/update/handover?to=17002'" in box and "3 still to go" in told["out"]
    # and the new one, made as a standby, does not hold again when Docker restarts it
    assert rename < box.index("docker exec c2 touch /tmp/academy.go") < box.index("docker update --restart unless-stopped c2")


@pytest.mark.parametrize("why, update, stub, called", [
    ("was not holding", [READY], "unheld", False),
    ("does not answer", [""], None, False),
    ("has no handover", ['{"updating": false, "remaining": 0}'], None, False),   # its POST would be a countdown's
    ("did not begin", [READY], None, True),
    ("the store was refused", [READY, MOVING, '{"handover": "failed: the store was refused", "left": 3}'], None, True),
])
def test_a_handover_that_fails_leaves_the_old_server_running(stack, tmp_path, why, update, stub, called):
    if stub:
        (tmp_path / "stub" / stub).touch()
    told = handover(stack, tmp_path, *update)
    box = " | ".join(told["box"])
    # Then the standby goes, the running server is never stopped, and nothing starts a countdown
    assert why in told["out"] and "runs on with everyone on it" in told["out"] and "docker rm -f c2" in box
    assert ("-X POST" in box) == called and not any(w in box for w in ("docker stop", "docker restart", "docker rename", "docker rm -f academy", "academy.go"))


def test_a_handover_cut_off_goes_on_and_nothing_else_starts_a_server_meanwhile(stack, tmp_path):
    # Given players on both servers, and a ship that lost its connection
    (tmp_path / "stub/moving").write_text(f"{SHA}\n")
    # Then neither a start nor another standby touches the world
    for cmd in ("up", "standby"):
        told = stack(HOME, cmd, "express", built=("box",), ok=False)
        assert "stack.sh handover express finishes that first" in told["out"] and not any("docker compose" in c or "docker rm" in c for c in told["box"])
    # nor a wait past its limit, which leaves both servers as they are
    (tmp_path / "stub/ssh.log").unlink()
    told = handover(stack, tmp_path, MOVING, HANDOVER_WAIT="0")
    assert "both servers run on" in told["out"] and not any("docker rm" in c or "docker stop" in c for c in told["box"])
    # and the same command goes on with it, the move not asked for again
    (tmp_path / "stub/ssh.log").unlink()
    box = " | ".join(handover(stack, tmp_path, MOVING, DONE, ok=True)["box"])
    assert "-X POST" not in box and "docker rename c2 academy-express-server-1" in box


def test_a_lost_connection_to_the_host_during_a_handover_removes_no_server(stack, tmp_path):
    # Given players on both servers and a host that does not answer for a moment, twice
    told = handover(stack, tmp_path, READY, MOVING, "LOST", MOVING, "LOST", DONE, ok=True)
    # Then the move goes on and ends as any other
    box = " | ".join(told["box"])
    assert "docker rename c2 academy-express-server-1" in box and "docker rm -f c2" not in box and "docker start" not in box
    # and one that does not answer at the start is left alone
    (tmp_path / "stub/lost").touch()
    (tmp_path / "stub/ssh.log").unlink()
    told = handover(stack, tmp_path, READY)
    assert "nothing touched" in told["out"] and not any("docker rm" in c or "docker update" in c for c in told["box"])


def test_an_old_server_that_dies_on_its_way_leaves_the_world_to_the_next(stack, tmp_path):
    # Given a handover under way whose old server is gone, and a next one that has not gone past its hold
    (tmp_path / "stub/moving").write_text(f"{SHA}\n")
    (tmp_path / "stub/dead").touch()
    ssh = tmp_path / "stub/ssh"
    alive = ssh.read_text()
    ssh.write_text(alive.replace('case "$2" in\n', 'case "$2" in\n  *"grep -q \' started in \'"*) exit 1 ;;\n', 1))
    box = " | ".join(handover(stack, tmp_path, "")["box"])
    # Then the old one is started again, as Docker would have
    assert "docker start academy-express-server-1" in box and "docker rename" not in box
    # When the next one runs, Then it has the players who had moved, and is the world's
    ssh.write_text(alive)
    (tmp_path / "stub/ssh.log").unlink()
    box = " | ".join(handover(stack, tmp_path, "", ok=True)["box"])
    assert "docker start" not in box and "docker rename c2 academy-express-server-1" in box


def test_a_runs_launch_tree_goes_once_its_run_is_over_with_its_source_kept(tmp_path):
    # Given launch trees (KEEP) whose run is over, waits in the queue, or was launched today, and an RL tree never launched
    stub, compiled = tmp_path / "stub", tmp_path / "compile"
    stub.mkdir()
    for tree in ("over", "queued", "fresh", "synced"):
        (compiled / tree / "rl/.venv/lib").mkdir(parents=True)
        for f in ("rl/train.py", "rl/COMMIT", "rl/.venv/lib/torch.py"):
            (compiled / tree / f).write_text(tree)
        if tree != "synced":
            (compiled / tree / "KEEP").write_text("its launcher")
        if tree in ("over", "queued"):
            os.utime(compiled / tree / "KEEP", (0, 0))
    (tmp_path / "rl-runs").mkdir()
    (tmp_path / "rl-runs/queue.txt").write_text("run-1 queued\n")
    (stub / "docker").write_text(f'#!/bin/sh\ncase "$1" in run) for d; do :; done; rm -rf "{compiled}/${{d#/c/}}" ;; esac\n')
    (stub / "docker").chmod(0o755)
    # When a merge's tidy runs
    out = subprocess.run(["bash", ROOT / "deploy/ship/remote-tidy.sh", tmp_path, "main"], capture_output=True, text=True,
                         env={**os.environ, "PATH": f"{stub}:{os.environ['PATH']}"})
    # Then only the finished run's tree is gone, and its source with its commit, not its environment, is in the archive
    assert out.returncode == 0, out.stderr
    assert sorted(p.name for p in compiled.iterdir()) == ["_kept", "fresh", "queued", "synced"]
    kept = subprocess.run(["tar", "-tzf", compiled / "_kept/over.tgz"], capture_output=True, text=True, check=True).stdout.split()
    assert sorted(kept) == ["./KEEP", "./rl/COMMIT", "./rl/train.py"]
