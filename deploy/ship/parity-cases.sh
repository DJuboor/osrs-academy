#!/bin/sh
# One worker per lockstep world. Claim cases atomically in longest-first order.
# This queue is private to the test container. No verdicts survive the run.
set -eu
queue=$(mktemp -d)
worker() {
  k=$1
  export RS_BENCH_WORLD=http://127.0.0.1:$((7938 + k))
  for t in $TASKS; do
    mkdir "$queue/$t" 2>/dev/null || continue
    log=${PARITY_LOGS:-$queue}/$t.log
    echo "parity: world $k starting $t ($RS_BENCH_SEEDS seeds)"
    set -- "tests/test_bench_parity.py::test_a_baseline_scores_alike_in_the_kernel_and_on_the_engine[$t]"
    if PYTHONUNBUFFERED=1 python -m pytest -q -p no:cacheprovider -s "$@" > "$log" 2>&1 &&
       grep -Eq "^$# passed(, [0-9]+ warnings?)? in " "$log"; then
      printf "parity: %s alike\n%s\n" "$t" "$(grep "^$t: " "$log" | sed "s/^/  /")"
      touch "$queue/$t/pass"
    else
      echo "parity: $t DIFFERS"
      grep "^$t: " "$log" || true
      tail -12 "$log"
    fi
  done
}
pids=""
for k in $(seq 0 $((N - 1))); do worker "$k" & pids="$pids $!"; done
failed=0
for pid in $pids; do wait "$pid" || failed=1; done
# the last lines say which case failed and on what: its differing measures, else its log's own last word
for t in $TASKS; do
  [ -f "$queue/$t/pass" ] && continue
  failed=1 log=${PARITY_LOGS:-$queue}/$t.log
  why=$(sed -n "s/^E  *AssertionError: $t: //p" "$log" 2>/dev/null | tail -n 1)
  if [ -n "$why" ]; then echo "parity: $t DIFFERS: $why"
  else echo "parity: $t did not finish: $(tail -n 1 "$log" 2>/dev/null)"; fi
done
exit "$failed"
