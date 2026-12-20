#!/usr/bin/env bash
# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
# `just bench <model>[@effort] [task...]`: a model's Bench sessions (Harbor, on config.yaml's host), every task by default
# and each in its own containers at once, then those tasks refitted on the board (web/league.json; the other tasks' rows
# stay as they stand). Each model session has a practice service of its own beside it (academy serve, rs_rl.benchpractice: the
# hidden panel and the board's RL checkpoints on the public seeds, in a container with no network, reached by a Unix
# socket mounted into the session alone; at most PRACTICE_SLOTS runs at once over every session), and the job keeps the
# fingerprint of what its session saw (fingerprint.json: a session on an older one is shown stale). `oracle`
# and `nop` are Harbor's agents (the baseline handed in; nothing handed in); any other model runs in the agent
# models.json maps it to (rs_rl.benchmodels: its lab's own coding-agent CLI with the lab's key, OpenAI's Codex on a
# ChatGPT sign-in, CODEX_AUTH_JSON_B64, before its API key; Google's Antigravity on a Google AI sign-in,
# AGY_OAUTH_TOKEN_B64; else OpenRouter's through one neutral agent, pinned to the model's providers; BENCH_AGENT
# names another Harbor agent), its session given only the variables of <data_dir>/league/agent.env on the host that
# its route names. Before any session starts, its route's sign-ins and keys are checked there and not expired, and a
# pinned provider still serves the model (benchmodels preflight). A route's sessions run at most its `concurrency` at
# once over every `just bench` on the host (BENCH_CONCURRENCY overrides it; 0 for no limit): a subscription's sessions
# share one plan's rate limits, and throttled sessions are excluded.
# A model row also defaults to at most PRACTICE_SLOTS simultaneous starts. `just bench check [task]` is the dry run: one session of each agent on the map with an invalid key
# (a sign-in file with no login), reporting where each stopped (it should be the model's auth), and nop and oracle; it
# spends nothing and leaves the board alone. `just bench rounds <model> <model> [task]` is two models' sessions in rounds
# (rs_rl.series): their bots meet, each next session starts from its own /app and the games' logs; the board is left
# alone, the series lands in <data_dir>/league/rounds. Beside a series both of whose sides were sessions, <live>, two more
# show what its moving rival did: with `frozen:<live>` for a model the other side goes on from its own first round there and
# meets that side's first bot each round; with `kept:<live>` it meets each bot that side had up to then, the round's seeds
# shared among them. `just bench score <series>` says whether a series' bots got better (rs_rl.seriesscore): it plays them
# against each other and against the teams in <data_dir>/league/rounds-field/<task>, a folder a team, which no session's
# container is given. `just bench board [task...]` runs no session: it plays the bots already handed
# in again and refits those tasks, a session on an older task counting where accepted.json names its fingerprint. The host keeps the season's private seeds
# (<data_dir>/league/seeds-<the Bench's version, 0.3>/<task>.json) and the offline lookup and wiki (<data_dir>/league/snapshot); the jobs land in
# <data_dir>/league/jobs (the dry run's in jobs-check). TRY=1 runs a model's sessions to try the tasks' text out: they land in
# jobs-try, which no board reads, and the board is left alone.
set -euo pipefail
cd "$(dirname "$0")"
tasks=$(for t in */task.toml; do dirname "$t"; done | tr '\n' ' ')
if [ $# -eq 0 ]; then
  echo "usage: just bench <model>[@effort] [task...]   a model's Bench sessions, then the board (web/league.json)"
  echo "       just bench quick                         local contracts, baselines, kits and markets without a host"
  echo "       just bench oracle                        the self-check: the baseline handed in, rated about 1000"
  echo "       just bench board [task...]               no session: the bots already handed in played again, the tasks refitted"
  echo "       just bench rounds <model> <model> [task] two models' sessions, round after round: their bots meet, each gets the"
  echo "                                                games' logs and its own /app back (castle-wars, ROUNDS=5; GAMES=<budget> caps the"
  echo "                                                games a session simulates; SERIES=<name> goes on with one that stopped)"
  echo "                                                frozen:<series> or kept:<series> for one model: that series' first bot of"
  echo "                                                that side each round, or every bot it had so far"
  echo "       just bench score <series> [task]         a series' bots against each other and a fixed field (SEEDS=24 a pair);"
  echo "                                                again plays only what is missing"
  echo "       just bench pilot <model> <size> <games> <repeat>  one session of Clan Wars at <size> a side that may simulate"
  echo "                                                <games> games, then its grade (<data_dir>/league/pilot); again to go on with it"
  echo "                                                TOLD=search tells it to let a program search, TOLD=tuner hands it one;"
  echo "                                                MOST=48 grades on that many of the seeds"
  echo "       just bench check [task]                  the dry run: each agent on the map with an invalid key (jad by default)"
  echo "models (league/bench/models.json, or openrouter/<lab>/<model>): $(python3 -c "import json; print(' '.join(json.load(open('models.json'))['models']))")"
  echo "tasks: $tasks"
  exit 2
fi
model=$1; shift
want=${*:-$tasks}
[ "$model" != check ] || want=${1:-jad}
pair=
if [ "$model" = rounds ]; then
  [ $# -ge 2 ] || { echo "just bench rounds <model> <model> [task]"; exit 2; }
  pair="$1 $2" want=${3:-castle-wars}
elif [ "$model" = score ]; then
  [ $# -ge 1 ] || { echo "just bench score <series> [task]"; exit 2; }
  pair=$1 want=${2:-castle-wars}
elif [ "$model" = pilot ]; then
  [ $# = 4 ] || { echo "just bench pilot <model> <size of a side: 1 5 10 20> <games> <repeat>"; exit 2; }
  want=clan-wars pair=
fi
for t in $want; do [ -f "$t/task.toml" ] || { echo "just bench: no task $t ($tasks)"; exit 2; }; done
root=$(git rev-parse --show-toplevel)
host=${ACADEMY_HOST:?} R=${ACADEMY_REMOTE:?} name=$(basename "$root")
[ "$host" != local ] || { echo "just bench: config.yaml's host is local (the Bench runs Harbor on an ssh host with Docker)"; exit 2; }
cell="$want $pair"
[ "$model" != pilot ] || cell="$2 $1 $3 $4"  # size, model, games, repeat
# a pilot's sessions start beside each other: the tree the host has of this very commit is left alone
at=$(git -C "$root" rev-parse --short HEAD)
[ "$model" != pilot ] || [ -z "$(git -C "$root" status --porcelain -- research/rl server/src/test/kernel-golden)" ] || { echo "just bench pilot: commit first, its sessions are one commit's"; exit 2; }
[ "$model" = pilot ] && [ "$(ssh "$host" "cat $R/compile/$name/rl/COMMIT 2>/dev/null")" = "$at" ] || (cd "$root" && just research rl push)
ssh -o ServerAliveInterval=20 "$host" TRY="${TRY:-}" ROUNDS="${ROUNDS:-5}" GAMES="${GAMES:-}" SERIES="${SERIES:-}" SEEDS="${SEEDS:-$([ "$model" = score ] && echo 24 || echo 64)}" TOLD="${TOLD:-}" MOST="${MOST:-0}" BENCH_CONCURRENCY="${BENCH_CONCURRENCY:-}" PRACTICE_SLOTS="${PRACTICE_SLOTS:-4}" bash -s -- "$R" "$name" "$model" "${BENCH_AGENT:--}" $cell <<'EOF'
set -euo pipefail
R=$1 name=$2 row=$3 override=$4; shift 4
R=${R/#\~/$HOME}
L=$R/league B=league/bench
export PATH=$HOME/.local/bin:$PATH
cd "$R/compile/$name/rl"
S=$L/seeds-$(sed -n 's/^version = "\([0-9]*\.[0-9]*\).*/\1/p' $B/pyproject.toml)  # a version's private seeds are its own
export PYTHONPATH=$PWD  # Harbor imports the Bench's own agents by path (rs_rl.benchcodex:CodexOAuth)
case $row in
  pilot|rounds|score) ;;
  *) python3 -m rs_rl.benchcheck --bench "$B" --seeds "$S" "$@" ;;
esac
bench=academy-league:bench practice=academy-league:practice
[ "$row" != pilot ] || { v=$(cut -c1-12 COMMIT); bench=academy-league:pilot-$v practice=academy-league:pilot-practice-$v; }  # a pilot's sessions are one commit's
[ "$row" != score ] || bench=academy-league:score practice=academy-league:score-practice  # the sessions' images are left alone
[ "$row" != pilot ] || { exec 9> "/tmp/pilot-images-$v"; flock 9; }  # one of them builds its images
if [ "$row" != pilot ] || ! docker image inspect "$practice" >/dev/null 2>&1; then
  docker build -q -f $B/Dockerfile -t "$bench" . >/dev/null
  cp $B/Dockerfile.practice.dockerignore /tmp/practice-$$.dockerignore && sed "s|^FROM academy-league:bench|FROM $bench|" $B/Dockerfile.practice > /tmp/practice-$$
  docker build -q -f /tmp/practice-$$ -t "$practice" . >/dev/null; rm -f /tmp/practice-$$ /tmp/practice-$$.dockerignore
fi
[ "$row" != pilot ] || flock -u 9
[ -d "$L/snapshot" ] || { echo "no $L/snapshot: python -m rs_rl.knowledge snapshot (a world's knowledge.json and the wiki's wiki.db)"; exit 1; }
knowledge() {  # the offline knowledge into a task's environment
  mkdir -p "$B/$1/environment/snapshot"
  cp "$L/snapshot/knowledge.json" "$L/snapshot/wiki.db" "$B/$1/environment/snapshot/"
}
prep() {  # a task's private seeds and the offline knowledge into its folders
  local t=$1
  [ -f "$S/$t.json" ] || { echo "no $S/$t.json: academy seeds $t --out it (its sha256 goes in $B/$t/tests/seeds.sha256)"; exit 1; }
  [ "$(sha256sum < "$S/$t.json" | cut -d' ' -f1)" = "$(cat "$B/$t/tests/seeds.sha256")" ] || { echo "$t: the host's seeds are not the published ones"; exit 1; }
  mkdir -p "$B/$t/tests/private"
  cp "$S/$t.json" "$B/$t/tests/private/seeds.json"
  knowledge "$t"
  find "$B/$t" -type f -not -path "*/__pycache__/*" -exec touch {} +  # Docker skips a context file of the same size and second as the last build's
}
P=$L/practice slots=${PRACTICE_SLOTS:-4}
[[ "$slots" =~ ^[1-9][0-9]*$ ]] || { echo "expected a positive PRACTICE_SLOTS"; exit 2; }
practice_up() {  # a session's practice service: the container practice-<job>, its socket in $P/<job>; prints harbor's --mounts
  local t=$1 job=$2 from=${3:-$PWD/$B/$1} refs=${4:-$PWD/$B/reference.json}  # [its own task folder and references]
  mkdir -p "$P/$job" "$P/slots" "$P/cache"
  docker run -d --init --name "practice-$job" --network none --cpus 4 --memory 8g \
    -v "$P/$job:/run/practice" -v "$from/tests/panel:/root/panel:ro" -v "$from/environment/practice:/root/practice:ro" \
    -v "$refs:/root/reference.json:ro" -v "$PWD/$B/rosters.json:/root/rosters.json:ro" -v "$R/rl-runs:/root/runs:ro" -v "$P/slots:/root/slots" -v "$P/cache:/root/cache" \
    "$practice" academy serve "$t" --socket /run/practice/practice.sock --panel /root/panel --practice /root/practice \
    --slots /root/slots --slot-count "$slots" --cache /root/cache --reference /root/reference.json --runs /root/runs >/dev/null
  # the panel's own games are played before the session's clock starts (once a task: the cache keeps them)
  until [[ "$(docker logs "practice-$job" 2>&1)" == *"serving on"* ]]; do
    [ -n "$(docker ps -q -f "name=^practice-$job$")" ] || { echo "no practice service:" >&2; docker logs "practice-$job" >&2; return 1; }
    sleep 2
  done
  printf '[{"type": "bind", "source": "%s", "target": "/run/practice", "read_only": true}]' "$P/$job"
}
practice_down() {  # its log beside the job (where the job is), then the container and the socket's folder
  local job=$1 jobs=$2
  [ ! -d "$jobs/$job" ] || docker logs "practice-$job" > "$jobs/$job/practice.log" 2>&1 || true
  docker rm -f "practice-$job" >/dev/null 2>&1 || true
  rm -rf "${P:?}/$job"
}
envs=$(mktemp -d "$L/.env-XXXXXX")  # each session's own variables, gone when this run ends
trap 'rm -rf "$envs"' EXIT
stamp=$(date +%Y%m%d-%H%M%S) pids=()
if [ "$row" = check ]; then
  # the dry run: each agent's session on one task with an invalid key (no verifier, a tenth of the agent's time), then
  # nop and oracle as they run for real; where each stopped is read off its job
  t=$1 J=$L/jobs-check
  prep "$t"
  mkdir -p "$J"
  while read -r agent model vars; do
    tag=${agent//[^A-Za-z0-9._-]/_}
    for v in $vars; do
      case $v in
        CLAUDE_FORCE_OAUTH) echo "$v=1" ;;
        CODEX_AUTH_JSON_B64) echo "$v=$(printf '{}' | base64)" ;;  # a sign-in file with no login in it
        AGY_OAUTH_TOKEN_B64) echo "$v=$(printf '{"token": {"refresh_token": "invalid-bench-dry-run"}}' | base64 -w0)" ;;
        *) echo "$v=invalid-bench-dry-run" ;;
      esac
    done > "$envs/$tag"
    job=check-$tag-$stamp
    (mounts=$(practice_up "$t" "$job") || { practice_down "$job" "$J"; exit 1; }
     harbor run -p "$B/$t" -a "$agent" -m "$model" --env-file "$envs/$tag" -o "$J" --job-name "$job" -y -q --mounts "$mounts" \
       --disable-verification --agent-timeout-multiplier 0.1 || true
     practice_down "$job" "$J") > "$J/.$job.log" 2>&1 &
    pids+=($!)
  done < <(python3 -m rs_rl.benchmodels routes --bench $B)
  for agent in nop oracle; do
    job=check-$agent-$stamp
    (mounts=$(practice_up "$t" "$job") || { practice_down "$job" "$J"; exit 1; }
     harbor run -p "$B/$t" -a "$agent" -o "$J" --job-name "$job" -y -q --mounts "$mounts" || true
     practice_down "$job" "$J") > "$J/.$job.log" 2>&1 &
    pids+=($!)
  done
  for p in "${pids[@]}"; do wait "$p" || true; done
  python3 -m rs_rl.benchmodels checked "$J"/check-*-"$stamp"
  exit 0
fi
agent_of() {  # how Harbor runs a board row's agent: run, and its variables in $envs/$2
  local row=$1 to agent model lab env args
  case $row in
  oracle|nop|bots:*) run=(-a "${row/bots:*/oracle}") ;;  # bots:<folder>: the oracle hands in the folder's round-<n>/ (a dry run of the rounds)
  board) ;;
  *) to=$(python3 -m rs_rl.benchmodels route "$row" --bench $B --env-file "$L/agent.env" $([ "$override" = - ] || echo "--agent $override")) || exit 2
     eval "$to"  # agent, model, lab, env, args and cap
     python3 -m rs_rl.benchmodels preflight "$row" --bench $B --env-file "$L/agent.env" $([ "$override" = - ] || echo "--agent $override") || exit 2
     cap=${BENCH_CONCURRENCY:-$cap} route_slots=$L/slots/${agent//[^A-Za-z0-9._-]/_}
     python3 -m rs_rl.benchmodels env "${env[@]}" --env-file "$L/agent.env" > "$envs/$2"
     run=(-a "$agent" -m "$model" "${args[@]}" --env-file "$envs/$2")
     echo "$row: $agent on $model${lab:+ ($lab)}, given ${env[*]:-no variables}" ;;
  esac
}
if [ "$row" = pilot ]; then
  # one session of Clan Wars at a size of a side with a budget of simulated games (rs_rl.pilot), then its grade against the
  # fixed field on the pilot's private seeds; each step that is done is kept, so the same command goes on with a cell
  size=$1 row=$2 games=$3 repeat=$4 t=clan-wars-$1
  W=$L/pilot/$t-$games here=$L/pilot/$t-$games/${row//[^A-Za-z0-9._-]/_}${TOLD:+-$TOLD}-$(cut -c1-9 COMMIT)-$repeat job=pilot-$t-$games-$stamp-$$
  field=$L/pilot/field private=$L/pilot/seeds/$t.json rc=0
  [ -n "$(ls "$field"/*.py 2>/dev/null)" ] && [ -f "$field/reference.json" ] || { echo "$field: the field's bots beside the task's own, and reference.json, its checkpoints"; exit 1; }
  mkdir -p "$here" "$L/pilot/seeds" && chmod 700 "$L/pilot"
  printf '{"model": "%s", "size": %s, "games_told": %s, "repeat": %s, "told": "%s", "commit": "%s"}\n' "$row" "$size" "$games" "$repeat" "$TOLD" "$(cat COMMIT 2>/dev/null)" > "$here/cell.json"
  if [ ! -s "$private" ]; then  # drawn once, whoever is first
    docker run --rm --network none "$bench" sh -c 'academy seeds "$0" --n 256 --out /tmp/s && cat /tmp/s' "$t" > "$private.$$"
    ln "$private.$$" "$private" 2>/dev/null || true; rm -f "$private.$$"
  fi
  if [ ! -f "$here/done" ]; then
    rm -rf "$here/task" "$here/job" "$here/bots" "$here/cpu.jsonl" "$here/meter.jsonl" "$here/grade" "$here/record.json"
    docker run --rm --network none -v "$PWD/$B/clan-wars:/from:ro" -v "$field:/field:ro" -v "$here:/cell" "$practice" sh -c \
      'python -m rs_rl.pilot task --from /from --size "$0" --games "$1" --field /field --reference /field/reference.json --out /cell/task --image "$2" --told "$4"; rc=$?; chown -R "$3" /cell/task; exit $rc' \
      "$size" "$games" "$bench" "$(id -u):$(id -g)" "$TOLD" || exit 1
    mkdir -p "$here/task/environment/snapshot" && cp "$L/snapshot/knowledge.json" "$L/snapshot/wiki.db" "$here/task/environment/snapshot/"
    if [[ $row == bots:* ]]; then cp "${row#bots:}"/* "$here/task/solution/"; fi
    agent_of "$row" session
    mounts=$(practice_up "$t" "$job" "$here/task" "$field/reference.json") || { practice_down "$job" "$here"; exit 1; }
    python3 -m rs_rl.pilot watch --mount "$P/$job" --out "$here" & watcher=$!
    harbor run -p "$here/task" "${run[@]}" -o "$here" --job-name job -y -q --mounts "$mounts" --disable-verification > "$here/harbor.log" 2>&1 || rc=$?
    docker logs "practice-$job" > "$here/practice.log" 2>&1 || true
    practice_down "$job" "$here"
    kill "$watcher" 2>/dev/null || true
    python3 -m rs_rl.series taken --job "$here/job" --side "$here" --bot || { echo "$here: no session (harbor $rc); the same command runs it again"; exit 1; }
    rm -rf "$here/task/environment/snapshot"
    touch "$here/done"
  fi
  if [ ! -f "$here/grade/grade.json" ]; then
    mkdir -p "$here/grade"
    docker run --rm --network none --cpus 4 --memory 8g -v "$here:/cell" -v "$here/task/tests/panel:/root/panel:ro" -v "$private:/root/seeds.json:ro" -v "$field/reference.json:/root/reference.json:ro" -v "$R/rl-runs:/root/runs:ro" \
      "$practice" sh -c 'python -m rs_rl.pilot grade --bot /cell/bot.py --panel /root/panel --seeds /root/seeds.json --out /cell/grade --reference /root/reference.json --runs /root/runs --most "$1"; rc=$?; chown -R "$0" /cell/grade; exit $rc' "$(id -u):$(id -g)" "$MOST" > "$here/grade.log" 2>&1 \
      || { tail -3 "$here/grade.log"; exit 1; }
  fi
  python3 -m rs_rl.pilot record --dir "$here"
  exit 0
fi
if [ "$row" = score ]; then
  t=$1 W=$L/rounds/$2 field=$L/rounds-field/$1
  [ -d "$W/round-1" ] || { echo "no series $W"; exit 1; }
  [ -n "$(ls "$field"/*/bot.py 2>/dev/null)" ] || { echo "no teams in $field (<team>/bot.py)"; exit 1; }
  chmod 700 "$L/rounds-field"
  [ -s "$L/rounds-field/seed" ] || python3 -c 'import secrets; print(secrets.randbelow(2**31))' > "$L/rounds-field/seed"  # every series is scored on one draw
  docker run --rm --network none --cpu-shares 128 --memory 24g -v "$W:/root/series" -v "$field:/root/field:ro" -v "$PWD/$B/$t/environment:/root/examples:ro" "$practice" sh -c \
    'python -m rs_rl.seriesscore "$0" --dir /root/series --field /root/field --examples /root/examples --seeds "$1" --seed "$2"; rc=$?; chown -R "$3" "/root/series/score-$1"; exit $rc' \
    "$t" "$SEEDS" "$(cat "$L/rounds-field/seed")" "$(id -u):$(id -g)"
  echo "$W/score-$SEEDS: score.json, score.txt and each pair's games"
  exit 0
fi
if [ "$row" = rounds ]; then
  # two models' sessions in rounds (rs_rl.series): each from its own /app and the games' logs, then their bots meet
  t=$1 one=$2 two=$3
  series=${SERIES:-$t-${one//[^A-Za-z0-9._-]/_}--${two//[^A-Za-z0-9._-]/_}-$stamp}
  W=$L/rounds/$series
  mkdir -p "$W" && chmod 700 "$W"  # a bot plays as nobody: it reads neither side's folder
  knowledge "$t"
  live= kept=0
  for x in "$one" "$two"; do case $x in frozen:*|kept:*) live=$L/rounds/${x#*:}; [[ $x == frozen:* ]] || kept=1 ;; esac; done
  [ -z "$live" ] || [ -f "$live/round-1/measure.json" ] || { echo "no first round in $live"; exit 1; }
  [ -z "$live" ] || [ -d "$W/round-1" ] || cp -a "$live/round-1" "$W/round-1"  # both go on from that series' first round
  echo "the series is $W (SERIES=$series goes on with it)"
  side() {  # one session of round $1 for side $2, the model $3
    local r=$1 s=$2 row=$3 here=$W/round-$1/$2 job=rounds-$stamp-$1-$2 back=() logs=() k mounts rc=0
    [ ! -d "$here/app" ] || return 0  # played before the series stopped
    rm -rf "$here" && mkdir -p "$here"
    if [[ $row == frozen:* || $row == kept:* ]]; then  # no session: the bot this side had in that series
      k=$r; [[ $row == kept:* ]] || k=1
      cp -a "$live/round-$k/$s/app" "$here/app"
      return
    fi
    for ((k = 1; k < r; k++)); do logs+=("$W/round-$k/logs/$s"); done
    [ "$r" = 1 ] || back=(--app "$W/round-$((r - 1))/$s/app" --logs "${logs[@]}")
    python3 -m rs_rl.series task --from "$B/$t" --out "$here/task" --round "$r" --rounds "$ROUNDS" "${back[@]}" $([ $kept = 0 ] || echo --kept) ${GAMES:+--games "$GAMES"} || return 1
    if [[ $row == bots:* ]]; then cp "${row#bots:}/round-$r/"* "$here/task/solution/"; fi
    agent_of "$row" "$s" || return 1
    mounts=$(practice_up "$t" "$job") || { practice_down "$job" "$here"; return 1; }
    harbor run -p "$here/task" "${run[@]}" -o "$here" --job-name job -y -q --mounts "$mounts" --disable-verification || rc=$?
    docker logs "practice-$job" > "$here/practice.log" 2>&1 || true
    practice_down "$job" "$here"
    python3 -m rs_rl.series taken --job "$here/job" --side "$here" || { echo "round $r, side $s ($row): no session (harbor $rc)"; return 1; }
    rm -rf "$here/task/environment/snapshot" "$here/task/environment/app"
  }
  for ((r = 1; r <= ROUNDS; r++)); do
    H=$W/round-$r
    if [ ! -f "$H/measure.json" ]; then
      mkdir -p "$H"
      side "$r" a "$one" > "$H/a.out" 2>&1 & first=$!
      side "$r" b "$two" > "$H/b.out" 2>&1 & second=$!
      ok=1
      wait $first || { ok=; tail -3 "$H/a.out"; }
      wait $second || { ok=; tail -3 "$H/b.out"; }
      [ -n "$ok" ] || { echo "stopped in round $r: SERIES=$series goes on from here"; exit 1; }
      : > "$H/meet.out"
      for ((k = $((kept ? 1 : r)); k <= r; k++)); do  # the round's two bots last; before them, where they are kept, the rival's older ones
        x=$r y=$r to=round-$r
        [ "$k" = "$r" ] || to=round-$r/rival-$k
        case $one in kept:*) x=$k me=b ;; *) y=$k me=a ;; esac
        docker run --rm --network none --cpu-shares 128 --cpus "${MEET_CPUS:-8}" --memory 16g -v "$W:/series" academy-league:practice sh -c \
          'python -m rs_rl.series meet "$0" --a "/series/round-$1/a/app" --b "/series/round-$2/b/app" --names "$3" "$4" --round "$5" --out "/series/$6" --seeds "$7" --seed "$8"; rc=$?; chown -R "$9" "/series/round-$5"; exit $rc' \
          "$t" "$x" "$y" "$one" "$two" "$r" "$to" "$((kept ? (SEEDS + r - 1) / r : SEEDS))" "$(python3 -c 'import secrets; print(secrets.randbelow(2**31))')" "$(id -u):$(id -g)" >> "$H/meet.out" 2>&1 \
          || { tail -5 "$H/meet.out"; echo "the meeting of round $r failed: SERIES=$series goes on from here"; exit 1; }
        [ "$k" = "$r" ] || { mkdir -p "$H/logs/$me"; rm -rf "$H/logs/$me/rival-of-round-$k"; cp -r "$W/$to/logs/$me" "$H/logs/$me/rival-of-round-$k"; }
      done
    fi
    python3 -m rs_rl.series measure --dir "$W" --round "$r"
  done
  exit 0
fi
agent_of "$row" session || exit 2
# Each verifier has four CPUs. Bound simultaneous starts on a cold host.
if [ "$row" = oracle ]; then
  cap=${BENCH_CONCURRENCY:-4} route_slots=$L/slots/oracle
  [[ "$cap" =~ ^[1-9][0-9]*$ ]] || { echo "expected a positive BENCH_CONCURRENCY"; exit 2; }
elif [ -n "${route_slots:-}" ]; then
  # A single model row should not launch more writers than can test a bot at once.
  [[ "$cap" =~ ^(0|[1-9][0-9]*)$ ]] || { echo "invalid BENCH_CONCURRENCY"; exit 2; }
  if [ -z "${BENCH_CONCURRENCY:-}" ] && { [ "$cap" -eq 0 ] || [ "$cap" -gt "$slots" ]; }; then
    cap=$slots
  fi
fi
J=$L/jobs; [ -z "$TRY" ] || J=$L/jobs-try  # a try's sessions are no board's
mkdir -p "$J"
echo "$row batch $stamp at $(cat COMMIT): $*"
slot() {  # waits for one of the route's $cap slots over every bench on the host: an open fd ($fd) holding its lock
  [ "${cap:-0}" -gt 0 ] || { fd=; return; }
  mkdir -p "$route_slots"
  while :; do
    for i in $(seq 1 "$cap"); do
      exec {fd}>"$route_slots/$i"
      if flock -n "$fd"; then return; fi
      exec {fd}>&-
    done
    sleep 10
  done
}
for t in $([ "$row" = board ] || echo "$@"); do
  prep "$t"
  [ "$row" = board ] || slot  # the session's subshell holds the slot to its end
  # the session's practice service, and the fingerprint of what the session sees (beside the job: the board ranks on it)
  (job="${row//[^A-Za-z0-9._-]/_}-$t-$stamp"
   fp=$(docker run --rm --network none --user "$(id -u):$(id -g)" -v "$PWD:/rl" academy-league:bench academy fingerprint "$t" --bench /rl/league/bench)
   # The oracle only copies solution/bot.py. Keep its normal Harbor verifier
   # and private panel games, skip the separate public practice tournament.
   if [ "$row" != oracle ]; then
     mounts=$(practice_up "$t" "$job") || { practice_down "$job" "$J"; exit 1; }
     run+=(--mounts "$mounts")
   fi
   rc=0; harbor run -p "$B/$t" "${run[@]}" -o "$J" --job-name "$job" -y -q || rc=$?
   if [ "$row" != oracle ]; then practice_down "$job" "$J"; fi
   [ ! -d "$J/$job" ] || printf '{"task": "%s", "fingerprint": "%s"}\n' "$t" "$fp" > "$J/$job/fingerprint.json"
   exit $rc) > "$J/.$t-$stamp.log" 2>&1 &
  pids+=($!)
  [ -z "${fd:-}" ] || exec {fd}>&-
done
failed=0
for p in "${pids[@]}"; do wait "$p" || failed=1; done
if [ "$row" != board ]; then
  receipt="$J/.${row//[^A-Za-z0-9._-]/_}-$stamp.validation"
  python3 -m rs_rl.benchcheck --bench "$B" --jobs "$J" --row "${row//[^A-Za-z0-9._-]/_}" --stamp "$stamp" "$@" 2>&1 | tee "$receipt.log" || failed=1
  printf '%s\n' "$failed" > "$receipt.rc"
fi
[ "$failed" = 0 ] || { echo "incomplete $row batch $stamp: see $J/.*-$stamp.log"; exit 1; }
[ -z "$TRY" ] || exit 0
# the board in the trainers' image, on the GPU: reference.json's checkpoints (rl-runs, read-only at /runs) play there
(cd kernel && nice cargo build --release --quiet)
docker run --rm -v "$PWD:/rl" -v rlpool-uv:/root/.cache/uv -w /rl rlpool-train uv sync -q
docker run --rm --network none --gpus all --cpu-shares 128 --memory 32g -v "$PWD:/rl" -v rlpool-uv:/root/.cache/uv -w /rl \
  -v "$L/jobs:/jobs:ro" -v "$S:/seeds:ro" -v "$L:/out" -v "$R/rl-runs:/runs:ro" rlpool-train uv run -q --no-sync \
  python -m rs_rl.academy board --jobs /jobs --tasks league/bench --seeds /seeds --reference league/bench/reference.json --out /out/board.json --only "$@"
exit $failed
EOF
case $model in check|rounds|pilot|score) exit 0 ;; esac
[ -z "${TRY:-}" ] || exit 0
scp -q "$host:${R#\~/}/league/board.json" "$root/web/league.json"
echo "web/league.json: the board ($(python3 -c "import json,sys; d=json.load(open(sys.argv[1])); print(len(d['rows']), 'rows,', ', '.join(d['tasks']))" "$root/web/league.json"))"
