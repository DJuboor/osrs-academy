#!/usr/bin/env bash
# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
# `just bench <model>[@effort] [task...]`: a model's Bench sessions (Harbor, on config.yaml's host), every task by default
# and each in its own containers at once, then those tasks refitted on the board (web/league.json; the other tasks' rows
# stay as they stand). Each session has a practice service of its own beside it (academy serve, rs_rl.benchpractice: the
# hidden panel and the board's RL checkpoints on the public seeds, in a container with no network, reached by a Unix
# socket mounted into the session alone; at most PRACTICE_SLOTS runs at once over every session), and the job keeps the
# fingerprint of what its session saw (fingerprint.json: a session on an older one is shown stale). `oracle`
# and `nop` are Harbor's agents (the baseline handed in; nothing handed in); any other model runs in the agent
# models.json maps it to (rs_rl.benchmodels: its lab's own coding-agent CLI with the lab's key, OpenAI's Codex on a
# ChatGPT sign-in, CODEX_AUTH_JSON_B64, before its API key; else OpenRouter's through one neutral agent; BENCH_AGENT
# names another Harbor agent), its session given only the variables of <data_dir>/league/agent.env on the host that
# its route names. `just bench check [task]` is the dry run: one session of each agent on the map with an invalid key
# (a sign-in file with no login), reporting where each stopped (it should be the model's auth), and nop and oracle; it
# spends nothing and leaves the board alone. `just bench board [task...]` runs no session: it plays the bots already handed
# in again and refits those tasks, a session on an older task counting where accepted.json names its fingerprint. The host keeps the season's private seeds
# (<data_dir>/league/seeds-<the Bench's version, 0.3>/<task>.json) and the offline lookup and wiki (<data_dir>/league/snapshot); the jobs land in
# <data_dir>/league/jobs (the dry run's in jobs-check).
set -euo pipefail
cd "$(dirname "$0")"
tasks=$(for t in */task.toml; do dirname "$t"; done | tr '\n' ' ')
if [ $# -eq 0 ]; then
  echo "usage: just bench <model>[@effort] [task...]   a model's Bench sessions, then the board (web/league.json)"
  echo "       just bench oracle                        the self-check: the baseline handed in, rated about 1000"
  echo "       just bench board [task...]               no session: the bots already handed in played again, the tasks refitted"
  echo "       just bench check [task]                  the dry run: each agent on the map with an invalid key (jad by default)"
  echo "models (league/bench/models.json, or openrouter/<lab>/<model>): $(python3 -c "import json; print(' '.join(json.load(open('models.json'))['models']))")"
  echo "tasks: $tasks"
  exit 2
fi
model=$1; shift
want=${*:-$tasks}
[ "$model" != check ] || want=${1:-jad}
for t in $want; do [ -f "$t/task.toml" ] || { echo "just bench: no task $t ($tasks)"; exit 2; }; done
root=$(git rev-parse --show-toplevel)
host=${ACADEMY_HOST:?} R=${ACADEMY_REMOTE:?} name=$(basename "$root")
[ "$host" != local ] || { echo "just bench: config.yaml's host is local (the Bench runs Harbor on an ssh host with Docker)"; exit 2; }
(cd "$root" && just research rl push)
ssh "$host" bash -s -- "$R" "$name" "$model" "${BENCH_AGENT:--}" $want <<'EOF'
set -euo pipefail
R=$1 name=$2 row=$3 override=$4; shift 4
R=${R/#\~/$HOME}
L=$R/league B=league/bench
S=$L/seeds-$(sed -n 's/^version = "\([0-9]*\.[0-9]*\).*/\1/p' $B/pyproject.toml)  # a version's private seeds are its own
export PATH=$HOME/.local/bin:$PATH
cd "$R/compile/$name/rl"
export PYTHONPATH=$PWD  # Harbor imports the Bench's own agents by path (rs_rl.benchcodex:CodexOAuth)
docker build -q -f $B/Dockerfile -t academy-league:bench . >/dev/null
docker build -q -f $B/Dockerfile.practice -t academy-league:practice . >/dev/null
[ -d "$L/snapshot" ] || { echo "no $L/snapshot: python -m rs_rl.knowledge snapshot (a world's knowledge.json and the wiki's wiki.db)"; exit 1; }
prep() {  # a task's private seeds and the offline knowledge into its folders
  local t=$1
  [ -f "$S/$t.json" ] || { echo "no $S/$t.json: academy seeds $t --out it (its sha256 goes in $B/$t/tests/seeds.sha256)"; exit 1; }
  [ "$(sha256sum < "$S/$t.json" | cut -d' ' -f1)" = "$(cat "$B/$t/tests/seeds.sha256")" ] || { echo "$t: the host's seeds are not the published ones"; exit 1; }
  mkdir -p "$B/$t/tests/private" "$B/$t/environment/snapshot"
  cp "$S/$t.json" "$B/$t/tests/private/seeds.json"
  cp "$L/snapshot/knowledge.json" "$L/snapshot/wiki.db" "$B/$t/environment/snapshot/"
  find "$B/$t" -type f -not -path "*/__pycache__/*" -exec touch {} +  # Docker skips a context file of the same size and second as the last build's
}
P=$L/practice slots=${PRACTICE_SLOTS:-4}
practice_up() {  # a session's practice service: the container practice-<job>, its socket in $P/<job>; prints harbor's --mounts
  local t=$1 job=$2
  mkdir -p "$P/$job" "$P/slots" "$P/cache"
  docker run -d --init --name "practice-$job" --network none --cpus 4 --memory 8g \
    -v "$P/$job:/run/practice" -v "$PWD/$B/$t/tests/panel:/root/panel:ro" -v "$PWD/$B/$t/environment/practice:/root/practice:ro" \
    -v "$PWD/$B/reference.json:/root/reference.json:ro" -v "$PWD/$B/rosters.json:/root/rosters.json:ro" -v "$R/rl-runs:/root/runs:ro" -v "$P/slots:/root/slots" -v "$P/cache:/root/cache" \
    academy-league:practice academy serve "$t" --socket /run/practice/practice.sock --panel /root/panel --practice /root/practice \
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
case $row in
  oracle|nop) run=(-a "$row") ;;
  board) ;;
  *) to=$(python3 -m rs_rl.benchmodels route "$row" --bench $B --env-file "$L/agent.env" $([ "$override" = - ] || echo "--agent $override")) || exit 2
     eval "$to"  # agent, model, lab, env and args
     python3 -m rs_rl.benchmodels env "${env[@]}" --env-file "$L/agent.env" > "$envs/session"
     run=(-a "$agent" -m "$model" "${args[@]}" --env-file "$envs/session")
     echo "$row: $agent on $model${lab:+ ($lab)}, given ${env[*]:-no variables}" ;;
esac
for t in $([ "$row" = board ] || echo "$@"); do
  prep "$t"
  # the session's practice service, and the fingerprint of what the session sees (beside the job: the board ranks on it)
  (job="${row//[^A-Za-z0-9._-]/_}-$t-$stamp"
   fp=$(docker run --rm --network none --user "$(id -u):$(id -g)" -v "$PWD:/rl" academy-league:bench academy fingerprint "$t" --bench /rl/league/bench)
   mounts=$(practice_up "$t" "$job") || { practice_down "$job" "$L/jobs"; exit 1; }
   rc=0; harbor run -p "$B/$t" "${run[@]}" -o "$L/jobs" --job-name "$job" -y -q --mounts "$mounts" || rc=$?
   practice_down "$job" "$L/jobs"
   [ ! -d "$L/jobs/$job" ] || printf '{"task": "%s", "fingerprint": "%s"}\n' "$t" "$fp" > "$L/jobs/$job/fingerprint.json"
   exit $rc) > "$L/jobs/.$t-$stamp.log" 2>&1 &
  pids+=($!)
done
failed=0
for p in "${pids[@]}"; do wait "$p" || failed=1; done
for t in $([ "$row" = board ] || echo "$@"); do echo "$t: $(cat "$L"/jobs/*-"$t-$stamp"/*/verifier/reward.json 2>/dev/null || echo "no reward (see $L/jobs/.$t-$stamp.log)")"; done
# the board in the trainers' image, on the GPU: reference.json's checkpoints (rl-runs, read-only at /runs) play there
(cd kernel && nice cargo build --release --quiet)
docker run --rm -v "$PWD:/rl" -v rlpool-uv:/root/.cache/uv -w /rl rlpool-train uv sync -q
docker run --rm --network none --gpus all --cpu-shares 128 --memory 32g -v "$PWD:/rl" -v rlpool-uv:/root/.cache/uv -w /rl \
  -v "$L/jobs:/jobs:ro" -v "$S:/seeds:ro" -v "$L:/out" -v "$R/rl-runs:/runs:ro" rlpool-train uv run -q --no-sync \
  python -m rs_rl.academy board --jobs /jobs --tasks league/bench --seeds /seeds --reference league/bench/reference.json --out /out/board.json --only "$@"
exit $failed
EOF
[ "$model" != check ] || exit 0
scp -q "$host:${R#\~/}/league/board.json" "$root/web/league.json"
echo "web/league.json: the board ($(python3 -c "import json,sys; d=json.load(open(sys.argv[1])); print(len(d['rows']), 'rows,', ', '.join(d['tasks']))" "$root/web/league.json"))"
