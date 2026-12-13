#!/usr/bin/env bash
# The Bench's fights play alike in the kernel and on the engine at this checkout's commit (research/rl/tests/test_bench_parity.py):
# the commit's server, research/rl and deploy/config.py on the dev config's host (<data_dir>/scratch/parity-check), from
# git as a ship's build is (deploy/stack.sh tree_here: the host's copy of the repository fetches origin, this checkout pushes
# it what origin lacks) with the game cache copied over the host's last build's; the kernel and the server jar built there; a
# real-time world from that jar (the research preset at 100 ms a tick, not lean, as the dev world plays; its agent port on the
# host's loopback only); each task's baseline on 2 seeds there and in the kernel, every task at once with players of its own;
# then the world taken down. Uncommitted changes are not checked. Exits 1 when a task's scores differ, 2 when the check could
# not run. Run from the checkout root, sandbox off: `just research rl parity [task...]` (default every task); `just ship`
# runs it when the commits it ships touch the kernel, the RL platform or the grader. About 15 minutes: the builds, then the
# slowest task's two seeds at 100 ms a tick (Zuk's, up to 4,000 ticks each), the tasks side by side.
set -uo pipefail
[ -d server/src ] && [ -d research/rl/kernel ] || { echo "parity: run from the checkout root"; exit 2; }
dev=$(uv run -q --script deploy/config.py which dev) || exit 2   # the home host's config: a public ship's run checks there too
cfg() { RA_CONFIG=$dev uv run -q --script deploy/config.py "$@"; }
S=$(cfg get host) R=$(cfg get data_dir)
[ -n "$S" ] && [ "$S" != local ] || { echo "parity: the dev config's host is local (the check runs on an ssh host: host: <ssh name>)"; exit 2; }
cfg test-host-check "$S" || exit 2   # never on a machine of players' worlds
tasks=${*:-zuk jad zilyana graardor corp kalphite-king rise-of-the-six}
d=$R/scratch/parity-check r=${R#\~/}/scratch/parity-check repo=$R/repo.git
full=$(git rev-parse HEAD) url=$(git remote get-url origin 2>/dev/null | sed -E 's#^git@([^:]+):#https://\1/#; s#^ssh://git@([^/]+)/#https://\1/#')
[ -z "$(git status --porcelain --untracked-files=no -- server research/rl deploy)" ] || echo "parity: uncommitted changes are not checked: $(git rev-parse --short HEAD) is"
echo "parity: $(git rev-parse --short HEAD) on $S: $tasks"
server/tools/cache/build.sh >/dev/null || exit 2   # the world reads the built cache
ssh "$S" "[ -d $repo ] || git init -q --bare $repo; [ -z '$url' ] || git -C $repo fetch -q '$url' '+refs/heads/*:refs/heads/*'; git -C $repo cat-file -e $full^{commit} 2>/dev/null" \
  || git push -q "$S:${repo#\~/}" "$full:refs/builds/$(git rev-parse --short HEAD)" || { echo "parity: could not put the commit on $S"; exit 2; }
# the tree afresh (the kernel's build kept beside it), its cache first the host's last build's so only what changed crosses
ssh "$S" "set -o pipefail; mkdir -p $d/kernel-target; rm -rf $d/tree; mkdir -p $d/tree/server/data; p=\$(ls -td $R/builds/*/ 2>/dev/null | head -1); \
  [ -z \"\$p\" ] || [ ! -d \"\$p/server/data/cache\" ] || cp -a \"\$p/server/data/cache\" $d/tree/server/data/; \
  git -C $repo archive $full -- server research/rl deploy/config.py ':(exclude)server/tools/cache/base' | tar -x -C $d/tree && ln -sfn $d/kernel-target $d/tree/research/rl/kernel/target" \
  || { echo "parity: no tree of the commit on $S"; exit 2; }
rsync -a --delete server/data/cache/ "$S:$r/tree/server/data/cache/" || exit 2
ssh "$S" "D=$d TASKS='$tasks' bash -s" <<'EOF'
set -uo pipefail
exec 9>"$D/lock"; flock -n 9 || { echo "parity: another check runs on this host"; exit 2; }
id=148 port=7938 W=$D/world name=rlparity
down() { docker rm -f $name >/dev/null 2>&1 || true; }
trap down EXIT
(cd "$D/tree/research/rl/kernel" && nice "${CARGO:-$HOME/.cargo/bin/cargo}" build --release -q) || { echo "parity: the kernel did not build"; exit 2; }
docker run --rm -v "$D/tree/server":/app/server -v academy-compile-m2:/root/.m2 -w /app/server maven:3-openjdk-11-slim \
  sh -c "unset MAVEN_CONFIG; mvn -q -B -DskipTests package >/tmp/out 2>&1 || { tail -30 /tmp/out; exit 1; }; chown -R $(id -u):$(id -g) target" \
  || { echo "parity: the server did not build"; exit 2; }
# the world: a fresh copy of the tree's data each run, accounts off, the RL pool's database
down; docker run --rm -v "$D":/d alpine rm -rf /d/world
mkdir -p "$W/server/data/players" "$W/server/data/eco" "$W/server/data/logs" "$W/cfg"
cp "$D/tree/server/target/server-1.0.0-jar-with-dependencies.jar" "$W/server.jar"
cp -a "$D/tree/server/worldprops" "$W/server/"
rsync -a --exclude cache --exclude players --exclude eco --exclude logs --exclude playerstats --exclude serverstore "$D/tree/server/data/" "$W/server/data/"
printf "address: 127.0.0.1\nworlds:\n  dev: {id: $id, name: $name, activity: Parity, preset: research, lean: false, use_auth: false, persist_accounts: false, noauth_default_admin: false, lockstep: false, fixtures: true, open: true, database_address: rlpool-db}\n" > "$W/cfg/config.yaml"
mkdir -p "$W/cfg/deploy"; cp "$D/tree/deploy/config.py" "$W/cfg/deploy/"; ln -sfn "$D/tree/server" "$W/cfg/server"   # config.py reads its tree's
python3 "$W/cfg/deploy/config.py" conf dev --db-password rlpool > "$W/server/worldprops/default.conf" || { echo "parity: no world config"; exit 2; }
docker run -d --name $name --network rlpool -p 127.0.0.1:$port:$port --cpu-shares 512 -e TICK_MS=100 -e AGENT_HTTP_PORT=$port -e WIKI_URL= -e ACADEMY_WATCHDOG_S=0 \
  -e JAVA_TOOL_OPTIONS="-Xmx3g -Xms256m -Djava.awt.headless=true -XX:+ExitOnOutOfMemoryError" \
  -v "$W/server":/w/server -v "$D/tree/server/data/cache":/w/server/data/cache:ro -v "$W/server.jar":/w/server.jar:ro -w /w/server \
  maven:3-openjdk-11-slim java -Dnashorn.args=--no-deprecation-warning -jar /w/server.jar >/dev/null || { echo "parity: the world did not start"; exit 2; }
up=false; for _ in $(seq 150); do curl -sf -m 2 http://127.0.0.1:$port/health >/dev/null 2>&1 && { up=true; break; }; sleep 2; done
$up || { docker logs --tail 30 $name; echo "parity: the world did not come up"; exit 2; }
# every task at once, its own pytest: the environment synced once first (two syncs at once break each other's libraries)
docker run --rm --network host --cpu-shares 128 -v rlpool-uv:/root/.cache/uv -v "$D/tree/research/rl":/rl -v "$D/kernel-target":/rl/kernel/target -w /rl -e PYTHONPATH=/rl \
  -e RS_BENCH_WORLD=http://127.0.0.1:$port -e RS_BENCH_SEEDS=2 -e TASKS="$TASKS" rlpool-train sh -c '
  uv sync -q || exit 2
  for t in $TASKS; do uv run --no-sync -q pytest -q -p no:cacheprovider "tests/test_bench_parity.py::test_a_baseline_scores_alike_in_the_kernel_and_on_the_engine[$t]" > /tmp/$t.log 2>&1 & done
  wait; bad=0
  for t in $TASKS; do if grep -q " passed" /tmp/$t.log && ! grep -q -e failed -e error /tmp/$t.log; then echo "parity: $t alike"; else bad=1; echo "parity: $t DIFFERS"; grep -E "^E |AssertionError|Error" /tmp/$t.log | head -5; fi; done
  exit $bad'
EOF
