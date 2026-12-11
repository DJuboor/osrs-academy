#!/usr/bin/env bash
# The PvM league's eval set (rl/league/pvm.json, rs_rl.league): CKPT plays boss_seat_hour (an hour from a bank start, the
# seat's character, no familiar; a boss_seat checkpoint carried into the hour's columns at 0) at attack speed SPEED, each
# action landing DELAY ticks after its observation (1: a real-time seat's, Env.paced), AGENTS
# hours a cell from SEED, at each boss of BOSSES for each account of ACCOUNTS (owner: rl/league/accounts/owner.json,
# the owner's afkcopy kit, or owner-<boss>.json at each boss of KITS, where the boss wants another kit from that bank: its magic
# shortbow at Kree'arra, its anti-dragon shield at KBD; aNN: that account of rl/league/accounts/drawn-27.json), on rlw<FIRST> started here on JAR holding every boss's area (a
# boss_seat_hour reset wants a copy of each of its bosses' rooms an agent: AGENTS x the areas stays under the ~850 copies a
# world lays out, so 64 at ten bosses). Each cell's hours, with their account, go to rl-runs/<OUT>/fights.jsonl (an
# earlier file there is kept beside it, dated).
# On the worlds' host, from its compile tree. CKPT, OUT, FIRST, JAR, SEED, AGENTS, BOSSES, ACCOUNTS, KITS, SPEED, DELAY.
set -euo pipefail
root=${ACADEMY_REMOTE:-$HOME/osrs-academy}
first=${FIRST:?}; out=${OUT:?}; dir=$root/rl-runs/$out; f=$dir/fights.jsonl
declare -A area=([graardor]=gwd-bandos [zilyana]=gwd-saradomin [kreearra]=gwd-armadyl [kril]=gwd-zamorak [kq]=kq-lair [dks]=dk-lair
  [mole]=mole-lair [chaos]=chaos-elemental [kbd]=kbd-lair [corp]=corp-lair)
mkdir -p $dir; [ ! -s $f ] || mv $f $f.$(date +%Y%m%d%H%M%S)
(cd rl && python3 -m rs_rl.board eval pvm $dir)  # eval.json: the jar, seed, bosses and accounts this score was made with
areas=$(for b in ${BOSSES//,/ }; do echo -n "${area[$b]:?no area for $b}, "; done)
JAR=$root/${JAR:?} PLAY_AREA="[${areas%, }]" FROM=$first bash rl/pool.sh up $first lockstep 600 4g | tail -1
for b in ${BOSSES//,/ }; do
  for a in ${ACCOUNTS:?}; do
    if [ $a = owner ]; then
      acct=/rl/league/accounts/owner.json; [[ ,${KITS:?}, != *,$b,* ]] || acct=/rl/league/accounts/owner-$b.json
    else
      python3 -c "import json,sys; print(json.dumps(next(x['account'] for x in json.load(open(sys.argv[1])) if x['id'] == sys.argv[2])))" \
        rl/league/accounts/drawn-27.json $a > $dir/$a.json
      acct=/runs/$out/$a.json
    fi
    run=$out-$a-$b
    TRAINER=boss bash rl/pool.sh train $run --urls http://rlw$first:$((7890 + first)) --agents ${AGENTS:?} --player league --seed ${SEED:?} \
      --task boss_seat_hour --trip --eval "league=${CKPT:?}" --familiar none --account @$acct --attack-speed ${SPEED:?} --delay ${DELAY:-0} --bosses $b --threads 1 >/dev/null
    until [ "$(docker inspect -f '{{.State.Running}}' rltrain-$run)" != true ]; do sleep 10; done
    code=$(docker inspect -f '{{.State.ExitCode}}' rltrain-$run); docker rm rltrain-$run >/dev/null
    [ $code = 0 ] || { tail -5 $root/rl-runs/$run/train.log; exit 1; }
    python3 -c "import json,sys
for l in open(sys.argv[1]): print(json.dumps(json.loads(l) | {'account': sys.argv[2]}))" $root/rl-runs/$run/fights.jsonl $a >> $f
    mkdir -p $dir/cells && mv $root/rl-runs/$run $dir/cells/$a-$b.$(date +%Y%m%d%H%M%S)
  done
done
echo "$out: $(wc -l < $f) hours"
