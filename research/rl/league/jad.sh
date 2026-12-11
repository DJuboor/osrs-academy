#!/usr/bin/env bash
# The Jad league's eval set (rl/league/jad.json, rs_rl.league): CKPT plays pvm_survival's TASK (jad: TzTok-Jad alone at
# wave 63 in the 2009 ranged kit) one episode a row, each action landing DELAY ticks after its observation, AGENTS rows from each seed of SEEDS, on rlw<FIRST> started here on JAR.
# Each seed's episodes, with their seed, go to rl-runs/<OUT>/fights.jsonl (an earlier file there is kept beside it, dated).
# On the worlds' host, from its compile tree. CKPT, OUT, FIRST, JAR, TASK, SEEDS, AGENTS, DELAY.
set -euo pipefail
root=${ACADEMY_REMOTE:-$HOME/osrs-academy}
first=${FIRST:?}; out=${OUT:?}; dir=$root/rl-runs/$out; f=$dir/fights.jsonl
mkdir -p $dir; [ ! -s $f ] || mv $f $f.$(date +%Y%m%d%H%M%S)
(cd rl && python3 -m rs_rl.board eval jad $dir)  # eval.json: the jar, task and seeds this score was made with
JAR=$root/${JAR:?} FROM=$first bash rl/pool.sh up $first lockstep 600 3g | tail -1
for s in ${SEEDS:?}; do
  run=$out-s$s
  TRAINER=caves bash rl/pool.sh train $run --urls http://rlw$first:$((7890 + first)) --agents ${AGENTS:?} --player league --seed $s \
    --task ${TASK:?} --delay ${DELAY:-0} --eval "league=${CKPT:?}" --threads 1 >/dev/null
  until [ "$(docker inspect -f '{{.State.Running}}' rltrain-$run)" != true ]; do sleep 10; done
  code=$(docker inspect -f '{{.State.ExitCode}}' rltrain-$run); docker rm rltrain-$run >/dev/null
  [ $code = 0 ] || { tail -5 $root/rl-runs/$run/train.log; exit 1; }
  python3 -c "import json,sys
for l in open(sys.argv[1]): print(json.dumps(json.loads(l) | {'seed': int(sys.argv[2])}))" $root/rl-runs/$run/fights.jsonl $s >> $f
  mkdir -p $dir/cells && mv $root/rl-runs/$run $dir/cells/s$s.$(date +%Y%m%d%H%M%S)
done
echo "$out: $(wc -l < $f) episodes"
