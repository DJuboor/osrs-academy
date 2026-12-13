#!/usr/bin/env bash
# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
# `just bench <model>[@effort] [task...]`: a model's Bench sessions (Harbor, on config.yaml's host), every task by default
# and each in its own containers at once, then those tasks refitted on the board (web/league.json; the other tasks' rows
# stay as they stand). Before a task's session its baseline and practice opponents play its public seeds (academy
# record: the numbers `academy yardstick` sets a bot beside, the baseline's code staying out of the session), and the job
# keeps the fingerprint of what its session saw (fingerprint.json: a session on an older one is shown stale). `oracle`
# and `nop` are Harbor's agents (the baseline handed in; nothing handed in); any other model is a claude-code session
# (BENCH_AGENT names another Harbor agent), its keys from <data_dir>/league/agent.env on the host. The host keeps the
# season's private seeds (<data_dir>/league/seeds/<task>.json) and the offline lookup and wiki
# (<data_dir>/league/snapshot); the jobs land in <data_dir>/league/jobs.
set -euo pipefail
cd "$(dirname "$0")"
tasks=$(for t in */task.toml; do dirname "$t"; done | tr '\n' ' ')
if [ $# -eq 0 ]; then
  echo "usage: just bench <model>[@effort] [task...]   a model's Bench sessions, then the board (web/league.json)"
  echo "       just bench oracle                        the self-check: the baseline handed in, rated about 1000"
  echo "tasks: $tasks"
  exit 2
fi
model=$1; shift
want=${*:-$tasks}
for t in $want; do [ -f "$t/task.toml" ] || { echo "just bench: no task $t ($tasks)"; exit 2; }; done
root=$(git rev-parse --show-toplevel)
host=${ACADEMY_HOST:?} R=${ACADEMY_REMOTE:?} name=$(basename "$root")
[ "$host" != local ] || { echo "just bench: config.yaml's host is local (the Bench runs Harbor on an ssh host with Docker)"; exit 2; }
(cd "$root" && just research rl push)
ssh "$host" bash -s -- "$R" "$name" "$model" "${BENCH_AGENT:-claude-code}" $want <<'EOF'
set -euo pipefail
R=$1 name=$2 model=$3 agent=$4; shift 4
R=${R/#\~/$HOME}
L=$R/league
export PATH=$HOME/.local/bin:$PATH
cd "$R/compile/$name/rl"
docker build -q -f league/bench/Dockerfile -t academy-league:bench . >/dev/null
[ -d "$L/snapshot" ] || { echo "no $L/snapshot: python -m rs_rl.knowledge snapshot (a world's knowledge.json and the wiki's wiki.db)"; exit 1; }
case $model in
  oracle|nop) run=(-a "$model") row=$model ;;
  *@*) run=(-a "$agent" -m "${model%@*}" --effort "${model#*@}") row=$model ;;
  *) run=(-a "$agent" -m "$model") row=$model ;;
esac
[ ! -f "$L/agent.env" ] || run+=(--env-file "$L/agent.env")
stamp=$(date +%Y%m%d-%H%M%S) pids=()
for t in "$@"; do
  [ -f "$L/seeds/$t.json" ] || { echo "no $L/seeds/$t.json: academy seeds $t --out it (its sha256 goes in league/bench/$t/tests/seeds.sha256)"; exit 1; }
  [ "$(sha256sum < "$L/seeds/$t.json" | cut -d' ' -f1)" = "$(cat "league/bench/$t/tests/seeds.sha256")" ] || { echo "$t: the host's seeds are not the published ones"; exit 1; }
  mkdir -p "league/bench/$t/tests/private" "league/bench/$t/environment/snapshot"
  cp "$L/seeds/$t.json" "league/bench/$t/tests/private/seeds.json"
  cp "$L/snapshot/knowledge.json" "$L/snapshot/wiki.db" "league/bench/$t/environment/snapshot/"
  find "league/bench/$t" -type f -not -path "*/__pycache__/*" -exec touch {} +  # Docker skips a context file of the same size and second as the last build's
  # the yardstick's numbers, and the fingerprint of what the session sees (beside the job: the board ranks on it)
  (job="${row//[^A-Za-z0-9._-]/_}-$t-$stamp"
   fp=$(docker run --rm --network none --user "$(id -u):$(id -g)" -v "$PWD:/rl" academy-league:bench sh -c \
     'academy record "$0" --bench /rl/league/bench >&2 && academy fingerprint "$0" --bench /rl/league/bench' "$t")
   rc=0; harbor run -p "league/bench/$t" "${run[@]}" -o "$L/jobs" --job-name "$job" -y -q || rc=$?
   [ ! -d "$L/jobs/$job" ] || printf '{"task": "%s", "fingerprint": "%s"}\n' "$t" "$fp" > "$L/jobs/$job/fingerprint.json"
   exit $rc) > "$L/jobs/.$t-$stamp.log" 2>&1 &
  pids+=($!)
done
failed=0
for p in "${pids[@]}"; do wait "$p" || failed=1; done
for t in "$@"; do echo "$t: $(cat "$L"/jobs/*-"$t-$stamp"/*/verifier/reward.json 2>/dev/null || echo "no reward (see $L/jobs/.$t-$stamp.log)")"; done
mkdir -p "$L/seeds"
# the board in the trainers' image, on the GPU: reference.json's checkpoints (rl-runs, read-only at /runs) play there
(cd kernel && nice cargo build --release --quiet)
docker run --rm -v "$PWD:/rl" -v rlpool-uv:/root/.cache/uv -w /rl rlpool-train uv sync -q
docker run --rm --network none --gpus all --cpu-shares 128 --memory 32g -v "$PWD:/rl" -v rlpool-uv:/root/.cache/uv -w /rl \
  -v "$L/jobs:/jobs:ro" -v "$L/seeds:/seeds:ro" -v "$L:/out" -v "$R/rl-runs:/runs:ro" rlpool-train uv run -q --no-sync \
  python -m rs_rl.academy board --jobs /jobs --tasks league/bench --seeds /seeds --reference league/bench/reference.json --out /out/board.json --only "$@"
exit $failed
EOF
scp -q "$host:${R#\~/}/league/board.json" "$root/web/league.json"
echo "web/league.json: the board ($(python3 -c "import json,sys; d=json.load(open(sys.argv[1])); print(len(d['rows']), 'rows,', ', '.join(d['tasks']))" "$root/web/league.json"))"
