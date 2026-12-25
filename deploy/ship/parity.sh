#!/usr/bin/env bash
# The Bench's fights play alike in the kernel and on the engine at this checkout's commit (research/rl/tests/test_bench_parity.py):
# the commit's server, research/rl and deploy/config.py on the dev config's host (<data_dir>/scratch/parity-check), from
# git as a ship's build is (deploy/stack.sh tree_here: the host's copy of the repository fetches origin, this checkout pushes
# it what origin lacks) with the game cache copied over the host's last build's; the kernel and the server jar built there;
# lockstep worlds from that jar (the research preset, not lean, as the dev world plays, but at the success dial the kernel
# models: skill_success_multiplier 1 among the world's own keys; their agent ports on the host's loopback only), each
# playing one task at a time: a lockstep world ticks only when its one task steps, so no other task's reset or fight
# touches it (on a shared world a boss task's env_reset puts every general's chamber back, its neighbours' fights too),
# and it runs as fast as the bots answer. Each task's baseline (in a task:familiar case bringing that familiar, in a
# task:bot case against that panel bot) plays its seeds there and in the kernel, and a task its first seed twice on the
# engine, which must play the same (not the whole dungeons, jad and zuk); the tasks dealt among PARITY_WORLDS worlds
# (default 4) side by side, PARITY_SEEDS seeds a task (default 8), a task's verdict printed as it ends; then the worlds go down. Uncommitted changes are not
# checked. Exits 1 when a task's scores differ, 2 when the check could not run. Run from the checkout root, sandbox off:
# `just research rl parity [task...]` (default every task); `just ship` runs it when the commits it ships touch the
# kernel, the RL platform or the grader (parity-paths.sh), with --remembered: a full run's pass (every task, the default
# seeds) is kept by the content it compared (<data_dir>/scratch/parity-check/passes) and is not played again. A difference is never kept.
set -uo pipefail
[ -d server/src ] && [ -d research/rl/kernel ] || { echo "parity: run from the checkout root"; exit 2; }
. deploy/ship/parity-paths.sh
remembered=""; [ "${1:-}" != --remembered ] || { remembered=1; shift; }
pass=""; [ "$#" != 0 ] || [ "${PARITY_SEEDS:-8}" != 8 ] || pass=$(parity_key HEAD)   # what a full run's pass is kept by
# Only an explicit local request may select a reduced world. Shipping never passes this flag.
room=full
if [ "${1:-}" = --room ]; then
  shift
  [ "$#" = 1 ] && [ "$1" = castle-wars ] || { echo "parity: --room takes only castle-wars"; exit 2; }
  room=castle-wars
  echo "parity: isolated Castle Wars practice check, full-world checks remain separate"
fi
dev=$(uv run -q --script deploy/config.py which dev) || exit 2   # the home host's config: a public ship's run checks there too
cfg() { RA_CONFIG=$dev uv run -q --script deploy/config.py "$@"; }
S=$(cfg get host) R=$(cfg get data_dir)
[ -n "$S" ] && [ "$S" != local ] || { echo "parity: the dev config's host is local (the check runs on an ssh host: host: <ssh name>)"; exit 2; }
cfg test-host-check "$S" || exit 2   # never on a machine of players' worlds
# Start long dungeons and team games first so their last seeds overlap the shorter cases.
tasks=${*:-jad stealing-creation stealing-creation:sparring castle-wars kalphite-king rise-of-the-six corp kalphite-king:bunyip zuk rise-of-the-six:tortoise graardor graardor:yak zilyana graardor:unicorn graardor:tortoise graardor:bunyip clan-wars fight-pit wilderness duel-byok bounty-hunter duel-kits fist-of-guthix}
d=$R/scratch/parity-check r=${R#\~/}/scratch/parity-check repo=$R/repo.git
t=tree-$(git rev-parse --short HEAD)-$$   # each run its own tree: a run waiting for the lock never touches another's
if [ -n "$remembered" ] && [ -n "$pass" ] && was=$(ssh -n "$S" "grep '^$pass ' $d/passes 2>/dev/null | tail -n 1") && [ -n "$was" ]; then
  echo "parity: alike already, the same content at ${was#* }"; exit 0
fi
full=$(git rev-parse HEAD) url=$(git remote get-url origin 2>/dev/null | sed -E 's#^git@([^:]+):#https://\1/#; s#^ssh://git@([^/]+)/#https://\1/#')
[ -z "$(git status --porcelain --untracked-files=no -- server research/rl deploy)" ] || echo "parity: uncommitted changes are not checked: $(git rev-parse --short HEAD) is"
echo "parity: $(git rev-parse --short HEAD) on $S: $tasks"
server/tools/cache/build.sh >/dev/null || exit 2   # the worlds read the built cache
ssh "$S" "[ -d $repo ] || git init -q --bare $repo; [ -z '$url' ] || git -C $repo fetch -q '$url' '+refs/heads/*:refs/heads/*'; git -C $repo cat-file -e $full^{commit} 2>/dev/null" \
  || git push -q "$S:${repo#\~/}" "$full:refs/builds/$(git rev-parse --short HEAD)" || { echo "parity: could not put the commit on $S"; exit 2; }
# the run's tree (the kernel's build kept beside it; trees a day old removed through a container, as root wrote some of them),
# its cache first the host's last build's so only what changed crosses
ssh "$S" "set -o pipefail; mkdir -p $d/kernel-target; docker run --rm -v $d:/d alpine sh -c 'rm -rf /d/tree; find /d -maxdepth 1 -name "tree-*" -mmin +1440 -exec rm -rf {} +' && mkdir -p $d/$t/server/data; p=\$(ls -td $R/builds/*/ 2>/dev/null | head -1); \
  [ -z \"\$p\" ] || [ ! -d \"\$p/server/data/cache\" ] || cp -a \"\$p/server/data/cache\" $d/$t/server/data/; \
  git -C $repo archive $full -- server research/rl deploy/config.py deploy/docker/Dockerfile deploy/ship/parity-jar.sh deploy/ship/parity-cases.sh \
    ':(exclude)server/tools/cache/base' ':(exclude)server/src/test/kernel-golden' | tar -x -C $d/$t && ln -sfn $d/kernel-target $d/$t/research/rl/kernel/target" \
  || { echo "parity: no tree of the commit on $S"; exit 2; }
rsync -a --delete server/data/cache/ "$S:$r/$t/server/data/cache/" || exit 2
# The server's compiled classes, resources, bundled libraries and Maven settings, and the stage that builds them.
key=$(git ls-tree "$full" -- server/src/main server/libs server/pom.xml server/.mvn deploy/docker/Dockerfile deploy/ship/parity-jar.sh | git hash-object --stdin) || exit 2
# This is the last local command. Hand off its exit status directly, even if
# this checkout changes while the remote worlds are playing.
exec ssh -o ServerAliveInterval=20 "$S" "D=$d T=$d/$t KEY=$key PASS='$pass' COMMIT=$(git rev-parse --short HEAD) ROOM=$room TASKS='$tasks' N=${PARITY_WORLDS:-4} SEEDS=${PARITY_SEEDS:-8} bash -s" <<'EOF'
set -uo pipefail
exec 9>"$D/lock"; flock -n 9 || { echo "parity: another check runs on this host: waiting for it"; flock 9; }
[[ "$N" =~ ^[1-9][0-9]*$ && "$SEEDS" =~ ^[1-9][0-9]*$ && "$SEEDS" -ge 2 ]] || { echo "parity needs at least one world and two seeds"; exit 2; }
n=$(echo $TASKS | wc -w); [ "$N" -le "$n" ] || N=$n
down() { for k in $(seq 0 $((N - 1))); do docker rm -f rlparity$k >/dev/null 2>&1 || true; done; }
trap 'down; docker run --rm -v "$D":/d alpine rm -rf "/d/${T##*/}"' EXIT   # the run's tree goes with it
(cd "$T/research/rl/kernel" && nice "${CARGO:-$HOME/.cargo/bin/cargo}" build --release -q) || { echo "parity: the kernel did not build"; exit 2; }
bash "$T/deploy/ship/parity-jar.sh" "$T" "$D/jar" "$KEY" || { echo "parity: the server did not build"; exit 2; }
# the worlds: each a fresh copy of the tree's data, accounts off, the RL pool's database
down; docker run --rm -v "$D":/d alpine sh -c 'rm -rf /d/world*'
profile='lean: false'
if [ "$ROOM" = castle-wars ]; then profile='lean: true, play_area: castle-wars'; fi
for k in $(seq 0 $((N - 1))); do
  id=$((148 + k)) port=$((7938 + k)) W=$D/world$k name=rlparity$k
  mkdir -p "$W/server/data/players" "$W/server/data/eco" "$W/server/data/logs" "$W/cfg"
  cp "$D/jar/server.jar" "$W/server.jar"
  cp -a "$T/server/worldprops" "$W/server/"
  rsync -a --exclude cache --exclude players --exclude eco --exclude logs --exclude playerstats --exclude serverstore "$T/server/data/" "$W/server/data/"
  printf "address: 127.0.0.1\nworlds:\n  dev: {id: $id, name: $name, activity: Parity, preset: research, skill_success_multiplier: 1, $profile, use_auth: false, persist_accounts: false, noauth_default_admin: false, lockstep: true, fixtures: true, open: true, database_address: rlpool-db}\n" > "$W/cfg/config.yaml"
  mkdir -p "$W/cfg/deploy"; cp "$T/deploy/config.py" "$W/cfg/deploy/"; ln -sfn "$T/server" "$W/cfg/server"   # config.py reads its tree's
  python3 "$W/cfg/deploy/config.py" conf dev --db-password rlpool > "$W/server/worldprops/default.conf" || { echo "parity: no world config"; exit 2; }
  docker run -d --name $name --network rlpool -p 127.0.0.1:$port:$port --cpu-shares 512 -e AGENT_HTTP_PORT=$port -e WIKI_URL= -e ACADEMY_WATCHDOG_S=0 \
    -e JAVA_TOOL_OPTIONS="-Xmx3g -Xms256m -Djava.awt.headless=true -XX:+ExitOnOutOfMemoryError" \
    -v "$W/server":/w/server -v "$T/server/data/cache":/w/server/data/cache:ro -v "$W/server.jar":/w/server.jar:ro -w /w/server \
    maven:3-openjdk-11-slim java -Dnashorn.args=--no-deprecation-warning -jar /w/server.jar >/dev/null || { echo "parity: world $k did not start"; exit 2; }
done
for k in $(seq 0 $((N - 1))); do
  up=false; for _ in $(seq 150); do curl -sf -m 2 http://127.0.0.1:$((7938 + k))/health >/dev/null 2>&1 && { up=true; break; }; sleep 2; done
  $up || { docker logs --tail 30 rlparity$k; echo "parity: world $k did not come up"; exit 2; }
done
# Keep each case's output on the host even if the SSH connection drops.
# The run directory is new and never used as input to another check.
logs=$(mktemp -d "$D/results-${T##*/}-XXXXXX") || exit 2
echo "parity: case logs on host in $logs"
# the tasks dealt to the worlds in turn, each world's one after another, each its own pytest; the environment synced
# once first (two syncs at once break each other's libraries) into a volume of its own, so the tree gets no root's files
docker run --rm --network host --cpu-shares 128 -v rlpool-uv:/root/.cache/uv -v rlparity-venv:/venv -e UV_PROJECT_ENVIRONMENT=/venv \
  -e PYTHONDONTWRITEBYTECODE=1 -v "$T/research/rl":/rl -v "$D/kernel-target":/rl/kernel/target -w /rl -e PYTHONPATH=/rl \
  -v "$logs":/results -e PARITY_LOGS=/results -v "$T/deploy/ship/parity-cases.sh":/cases.sh:ro -e TASKS="$TASKS" -e N=$N -e RS_BENCH_SEEDS=$SEEDS rlpool-train sh -c '
  uv sync -q --frozen || exit 2
  PATH=/venv/bin:$PATH exec sh /cases.sh'
rc=$?
[ "$rc" != 0 ] || [ -z "$PASS" ] || echo "$PASS $COMMIT, $(date -u +%FT%TZ)" >> "$D/passes"
exit "$rc"
EOF
