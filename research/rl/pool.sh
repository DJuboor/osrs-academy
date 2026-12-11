#!/usr/bin/env bash
# A pool of lean worlds on the worlds' host (the worlds' host) for benchmarks: run there, from a compile directory that
# deploy/ship/host-compile.sh filled (<ACADEMY_REMOTE>/compile/<tree>). Every world is its own container on the network rlpool,
# reached at http://rlw<i>:<7790 + id>; one MariaDB serves them all. Nothing here touches the deployed worlds.
#   pool.sh jar <tree>                    package the tree's server jar (Maven in a container) and lay out the template; a
#                                         tree stamped -dirty is refused; the jar is also rl-pool/server-<commit>.jar
#   pool.sh up <n> [lockstep|realtime] [tick_ms] [xmx]   start n worlds (ids 101..), default lockstep, 600, 2g; FROM=k starts k..n only;
#                                         JAR=<file>: jar and up use that jar in place of server.jar (new worlds on a new
#                                         build while the running ones keep theirs: a jar rewritten under a JVM can crash it);
#                                         PLAY_AREA=<name>: worlds that hold only that play area (server/data/academy/play-areas.json;
#                                         duel: a duel pair a copy of the fight zone; server/src/main/platform/rl/README.md)
#   pool.sh down                          stop and remove every pool container, the network and the worlds' directories
#   pool.sh py <args...>                  run `python -m rs_rl.bench <args>` from ./rl in a container on the network
#   pool.sh arena <name> <args...>        run `python -m rs_rl.arena` for run <name> in the background as rlarena-<name>: the
#                                         ladder on a pool world, matches at a world's Duel Arena
#                                         TOKEN=<file> (required, nothing by default): the match world's operator token file,
#                                         mounted read-only (the dev world's for a check; a players' world's only on purpose)
#                                         MODEL_NET=<docker network>: also on the network of a model entrant's endpoint
#   pool.sh train <name> <args...>        run `python -m rs_rl.duel <args>` (torch, CPU) in the background as rltrain-<name>
#                                         (TRAINER=boss: rs_rl.boss, the PvM trainer; SHARES=<n>: its CPU weight, set
#                                         here because `docker update` on a running --gpus container takes its GPU away),
#                                         its output in <root>/rl-runs/<name> (metrics.jsonl, latest.pt, train.log)
#   pool.sh watch [minutes]               one pass over the running trainers: one whose metrics.jsonl has not moved for
#                                         [minutes] (default 10) is asked for its stacks (SIGUSR1, into train.log) and
#                                         started again (its command resumes from latest.pt). Trainers have hung
#                                         when a gate or a ship ran beside them, spinning in
#                                         the weight copy off the GPU.
#   pool.sh watchdog on|off               put that pass in this host's crontab every five minutes, or take it out
set -euo pipefail
root=${ACADEMY_REMOTE:-$HOME/osrs-academy}   # the one remote root (ACADEMY_REMOTE)
R=$root/rl-pool
jar=${JAR:-$R/server.jar}
cmd=${1:?jar|up|down|py|train|arena|watch|watchdog}; shift || true
# The containers share one environment (rl/.venv): it is brought up to date here, once and waited for, and every run
# starts with --no-sync. Two containers syncing it at once rewrote the libraries a running one had mapped (SIGBUS, 135).
sync() {
  docker run --rm -v "$PWD/rl":/rl -v rlpool-uv:/root/.cache/uv -w /rl ghcr.io/astral-sh/uv:python3.12-bookworm-slim \
    uv sync -q --group train
}
# The trainers' image: uv's with the C and C++ compilers torch.compile builds its kernels with (rs_rl.fast --compile);
# built on this host the first time a trainer starts.
image() {
  docker image inspect rlpool-train >/dev/null 2>&1 || printf '%s\n' 'FROM ghcr.io/astral-sh/uv:python3.12-bookworm-slim' \
    'RUN apt-get update -qq && apt-get install -y -qq --no-install-recommends g++ libc6-dev && rm -rf /var/lib/apt/lists/*' | docker build -q -t rlpool-train - >/dev/null
}

case $cmd in
jar)
  tree=${1:?tree}; src=$root/compile/$tree
  # only committed code (R7: a pool jar once reported ff44c218-dirty): host-compile.sh and host-test.sh stamp the copy
  build=$(cat "$src/server/data/academy/build.txt" 2>/dev/null || true)
  [ -n "$build" ] && [ "${build%-dirty}" = "$build" ] || { echo "pool.sh jar: $tree's server is ${build:-unstamped}: commit it and copy it again (host-compile.sh)"; exit 1; }
  # the jar carries its build as academy-build.txt, which a world's /health reports (platform.live.Build), whatever template it runs on
  docker run --rm -v "$src/server":/app/server -v academy-compile-m2:/root/.m2 -w /app/server maven:3-openjdk-11-slim \
    sh -c 'unset MAVEN_CONFIG; mvn -q -B -DskipTests package >/tmp/out 2>&1 || { tail -30 /tmp/out; exit 1; }
      cp data/academy/build.txt /tmp/academy-build.txt && (cd /tmp && jar uf /app/server/target/server-1.0.0-jar-with-dependencies.jar academy-build.txt)
      chown -R '"$(id -u):$(id -g)"' target'
  mkdir -p $R/template/server
  cp "$src/server/target/server-1.0.0-jar-with-dependencies.jar" "$jar"
  cp "$jar" "$R/server-$build.jar"   # named by its commit too, for a launcher's JAR= to pin
  rsync -a --delete --exclude cache --exclude players --exclude eco --exclude logs --exclude playerstats --exclude serverstore "$src/server/data/" $R/template/server/data/
  rsync -a --delete "$src/server/data/cache/" $R/cache/   # the tree's own, built and copied by host-compile.sh
  rsync -a --delete "$src/server/worldprops/" $R/template/server/worldprops/
  rsync -a --delete "$src/deploy/" $R/deploy/
  ln -sfn template/server $R/server   # deploy/config.py reads server/worldprops and server/data/academy/presets.json from its tree
  cp "$src/deploy/docker/global.sql" $R/global.sql
  echo "jar ($build: $jar and $R/server-$build.jar) and template from $tree"
  ;;
up)
  n=${1:?n}; mode=${2:-lockstep}; tick=${3:-600}; xmx=${4:-2g}
  docker network inspect rlpool >/dev/null 2>&1 || docker network create rlpool >/dev/null
  if ! docker inspect rlpool-db >/dev/null 2>&1; then
    docker run -d --name rlpool-db --network rlpool -e MARIADB_ROOT_PASSWORD=rlpool -v $R/global.sql:/docker-entrypoint-initdb.d/global.sql:ro mariadb:11.4-noble >/dev/null
    for _ in $(seq 60); do docker exec rlpool-db healthcheck.sh --connect --innodb_initialized >/dev/null 2>&1 && break; sleep 2; done
  fi
  lock=$([ "$mode" = lockstep ] && echo true || echo false)
  for i in $(seq "${FROM:-1}" "$n"); do  # FROM=k: start only worlds k..n, leaving the ones before running
    id=$((100 + i)); w=$R/w$i
    docker rm -f rlw$i >/dev/null 2>&1 || true   # stopped before its folder goes: a running world writes players back into it
    docker run --rm -v $R:/r alpine rm -rf /r/w$i; mkdir -p $w/server/data   # the worlds write as root
    cp -a $R/template/server/worldprops $w/server/
    rsync -a $R/template/server/data/ $w/server/data/
    mkdir -p $w/server/data/players $w/server/data/eco $w/server/data/logs
    [ -d $R/eco ] && cp -a $R/eco/. $w/server/data/eco/   # a prebuilt exchange database: a fresh one takes 100 s to fill
    # the world's config: the dev world's role with the pool's settings (deploy/config.py, plain python3 + PyYAML)
    mkdir -p $w/cfg/deploy && cp $R/deploy/config.py $w/cfg/deploy/ && ln -sfn $R/template/server $w/cfg/server
    printf 'address: 127.0.0.1\nworlds:\n  dev: {id: %s, name: rlw%s, activity: RL Training, preset: authentic, lean: true, use_auth: false, persist_accounts: false, noauth_default_admin: false, lockstep: %s, fixtures: true, open: true, database_address: rlpool-db%s}\n' \
      $id $i $lock "${PLAY_AREA:+, play_area: $PLAY_AREA}" > $w/cfg/config.yaml
    python3 $w/cfg/deploy/config.py conf dev --db-password rlpool > $w/server/worldprops/default.conf
    docker run -d --name rlw$i --network rlpool -e TICK_MS=$tick -e AGENT_HTTP_PORT=$((7790 + id)) -e WIKI_URL= -e ACADEMY_WATCHDOG_S=0 \
      -e JAVA_TOOL_OPTIONS="-Xmx$xmx -Xms256m -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=25 -Djava.awt.headless=true -XX:+ExitOnOutOfMemoryError" \
      -v $w/server:/w/server -v $R/cache:/w/server/data/cache:ro -v "$jar":/w/server.jar:ro -w /w/server \
      maven:3-openjdk-11-slim java -Dnashorn.args=--no-deprecation-warning -jar /w/server.jar >/dev/null
  done
  start=$(date +%s)
  for i in $(seq "${FROM:-1}" "$n"); do
    id=$((100 + i))
    until docker run --rm --network rlpool curlimages/curl:8.10.1 -sf -m 2 http://rlw$i:$((7790 + id))/health >/dev/null 2>&1; do
      [ "$(docker inspect -f '{{.State.Running}}' rlw$i)" = true ] || { docker logs --tail 20 rlw$i; exit 1; }
      [ $(( $(date +%s) - start )) -lt 600 ] || { echo "rlw$i did not come up"; exit 1; }
      sleep 2
    done
  done
  echo "UP $n $mode worlds in $(( $(date +%s) - start )) s"
  if [ ! -d $R/eco ]; then cp -a $R/w1/server/data/eco $R/eco; fi
  ;;
down)
  # -v: the database's volume goes with it (28 of them, 169 MB each, were once left behind)
  docker rm -f -v $(docker ps -aq --filter name='^rlw[0-9]+$') rlpool-db >/dev/null 2>&1 || true
  docker network rm rlpool >/dev/null 2>&1 || true
  docker run --rm -v $R:/r maven:3-openjdk-11-slim sh -c 'rm -rf /r/w*' # the worlds wrote as root
  echo "pool down"
  ;;
py)
  docker run --rm --network rlpool -v "$PWD/rl":/rl -v rlpool-uv:/root/.cache/uv -w /rl ghcr.io/astral-sh/uv:python3.12-bookworm-slim \
    sh -c "uv run -q python -m rs_rl.bench $*"
  ;;
train)
  sync
  image
  name=${1:?name}; shift
  out=$root/rl-runs/$name; mkdir -p "$out"
  docker rm -f rltrain-$name >/dev/null 2>&1 || true
  gpu=""; case " $* " in *" --device cuda"*) gpu="--gpus all";; esac
  # a trainer that exits on a stall (duel.py --stall-exit) or a crash is started again and resumes; a run that fails
  # at once gives up after 50 tries
  docker run -d --name rltrain-$name --restart on-failure:50 $gpu ${SHARES:+--cpu-shares $SHARES} --network rlpool -v "$PWD/rl":/rl -v "$out":/out -v $root/rl-runs:/runs:ro -v rlpool-uv:/root/.cache/uv -w /rl \
    rlpool-train sh -c "uv run -q --no-sync --group train python -m rs_rl.${TRAINER:-duel} --out /out $* >> /out/train.log 2>&1" >/dev/null
  echo "rltrain-$name: $out"
  ;;
watchdog)
  rest=$(crontab -l 2>/dev/null | grep -v 'rl/pool.sh watch' || true)
  if [ "${1:?on|off}" = on ]; then rest="$rest
*/5 * * * * ACADEMY_REMOTE=$root bash $PWD/rl/pool.sh watch >> $root/rl-runs/watch.log 2>&1"; fi
  printf '%s\n' "$rest" | sed '/^$/d' | crontab -
  echo "watchdog $1"
  ;;
watch)
  stale=${1:-10}
  for c in $(docker ps --format '{{.Names}}' --filter name='^rltrain-'); do
    m=$root/rl-runs/${c#rltrain-}/metrics.jsonl
    [ -f "$m" ] || continue
    [ -n "$(find "$m" -mmin +"$stale")" ] || continue
    # only one that has run that long itself: a run just started has an old file and no update yet
    up=$(( $(date +%s) - $(date -d "$(docker inspect -f '{{.State.StartedAt}}' "$c")" +%s) ))
    [ "$up" -gt $(( stale * 60 )) ] || continue
    echo "$(date -u +%FT%TZ) $c: no update for $stale min: stacks to train.log, then restarted"
    # to the trainer itself (the container's first process is the shell that started it, which a signal does not reach)
    docker exec "$c" sh -c 'for p in /proc/[0-9]*; do grep -qa "^/rl/.venv/bin/python" $p/cmdline 2>/dev/null && kill -USR1 ${p#/proc/}; done' >/dev/null 2>&1 || true
    sleep 2
    docker restart "$c" >/dev/null
  done
  ;;
arena)
  sync
  name=${1:?name}; shift
  out=$root/rl-runs/$name; [ -d "$out" ] || { echo "no run $name"; exit 1; }
  [ -f "${TOKEN:-}" ] || { echo "pool.sh arena: TOKEN=<file>, the match world's operator token (no world's is taken by default)"; exit 1; }
  # stopped first (SIGTERM): the old arena logs its champions out of the live world before it goes (rs_rl.arena.leave)
  docker stop -t 60 rlarena-$name >/dev/null 2>&1 || true
  docker rm -f rlarena-$name >/dev/null 2>&1 || true
  docker run -d --name rlarena-$name --network rlpool -v "$PWD/rl":/rl -v "$out":/run -v rlpool-uv:/root/.cache/uv \
    -v $root/rl-runs:/runs:ro -v "$TOKEN":/token:ro -w /rl ghcr.io/astral-sh/uv:python3.12-bookworm-slim \
    sh -c "exec uv run -q --no-sync --group train python -m rs_rl.arena --run-dir /run --run-name $name --token-file /token $* >> /run/arena.log 2>&1" >/dev/null
  # a live model on the ladder (<run>/models) is asked over the network its endpoint is on (the services': MODEL_NET)
  [ -z "${MODEL_NET:-}" ] || docker network connect "$MODEL_NET" rlarena-$name
  echo "rlarena-$name: $out/arena.log"
  ;;
esac
