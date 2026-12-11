#!/usr/bin/env bash
# Run a command in one of this machine's gate slots (GATE_SLOTS, default 2), shared by every worktree and session: a dozen
# gates at once swapped the machine to a load of 120 and made each one many times slower, so they queue instead.
# The slot is a lock (lockf, or flock on Linux) held by this process, so a crashed or killed gate frees it at once.
set -u
n=${GATE_SLOTS:-2}
dir="$HOME/.cache/rs-world-gates"
mkdir -p "$dir"
waited=0
while :; do
  for i in $(seq 1 "$n"); do
    if command -v lockf >/dev/null; then lockf -s -t 0 "$dir/slot$i" "$@"; else flock -n -E 75 "$dir/slot$i" "$@"; fi   # macOS; Linux
    rc=$?
    [ "$rc" -ne 75 ] && exit "$rc" # 75: the slot is taken (lockf's EX_TEMPFAIL, flock's -E)
  done
  [ "$waited" -eq 0 ] && echo "gate: all $n slots busy (other worktrees' gates); waiting for one" >&2
  waited=$((waited + 10))
  sleep 10
done
