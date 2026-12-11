#!/usr/bin/env bash
# The PvP league's eval set (rl/league/pvp.json, rs_rl.league; rs_rl.pvp's doc): CKPT duels the frozen pool POOL
# (rl-runs/<POOL>/pool.json: its seed, counts, attack speed and reaction) in every build on rlw<FIRST>, started here on
# JAR as a duel play-area world. Each match to rl-runs/<OUT>/fights.jsonl, its Elo to rl-runs/<OUT>/elo.json (an
# earlier file there is kept beside it, dated).
#   FREEZE=1 POOL=pvp-pool/g1 ENTRANTS="name=/runs/<run>/checkpoints/uNNNNN.pt ..." FIRST=14 JAR=... bash rl/league/pvp.sh
# freezes a new generation's pool instead (the baseline and the maxed main are always in; a frozen pool is never
# rewritten). On the worlds' host, from its compile tree. CKPT, OUT, FIRST, JAR, POOL.
set -euo pipefail
root=${ACADEMY_REMOTE:-$HOME/osrs-academy}
first=${FIRST:?}; pool=${POOL:?}
JAR=$root/${JAR:?} PLAY_AREA=duel FROM=$first bash rl/pool.sh up $first lockstep 600 5g | tail -1
url=http://rlw$first:$((7890 + first))
docker run --rm -v "$PWD/rl":/rl -v rlpool-uv:/root/.cache/uv -w /rl ghcr.io/astral-sh/uv:python3.12-bookworm-slim uv sync -q --group train
run() { docker run --rm --network rlpool -v "$PWD/rl":/rl -v rlpool-uv:/root/.cache/uv -v $root/rl-runs:/runs -w /rl \
  ghcr.io/astral-sh/uv:python3.12-bookworm-slim uv run -q --no-sync --group train python -m rs_rl.pvp "$@"; }
if [ "${FREEZE:-0}" = 1 ]; then
  args=(); for e in ${ENTRANTS:?}; do args+=(--entrant "$e"); done
  run freeze --url $url --pool /runs/$pool "${args[@]}"
  exit
fi
out=${OUT:?}; dir=$root/rl-runs/$out; f=$dir/fights.jsonl
mkdir -p $dir; [ ! -s $f ] || mv $f $f.$(date +%Y%m%d%H%M%S)
(cd rl && python3 -m rs_rl.board eval pvp $dir)  # eval.json: the pool, jar and settings this score was made with
run score --url $url --pool /runs/$pool --ckpt ${CKPT:?} --out /runs/$out
echo "$out: $(wc -l < $f) duels; $(python3 -c "import json,sys; e=json.load(open(sys.argv[1])); print('Elo', e['elo'], e['ci'])" $dir/elo.json)"
