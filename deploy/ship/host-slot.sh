#!/usr/bin/env bash
# On the worlds' host: run a command once one of the host's test slots is free and enough memory is available.
# usage: host-slot.sh <slots> <free GiB> <lock dir> -- <command...>
# Every checkout's tests (host-test.sh, and so the gate) go through here: at most <slots> Maven runs at once on the
# host, and none starts while MemAvailable is under <free GiB>. On a unified-memory host the GPU's memory is this RAM, and runs that piled up
# beside the training jobs starved the whole machine (ssh and the worlds stopped answering).
set -uo pipefail
slots=$1; free=$2; dir=$3; shift 3; [ "${1:-}" = -- ] && shift
mkdir -p "$dir"
waited=0
while :; do
  for i in $(seq 1 "$slots"); do
    exec 9>"$dir/slot-$i"
    if flock -n 9; then
      while [ "$(awk '/MemAvailable/ {print int($2 / 1048576)}' /proc/meminfo)" -lt "$free" ]; do
        [ $((waited % 60)) -eq 0 ] && echo "host-slot: slot $i held, waiting for ${free} GiB available"
        sleep 10; waited=$((waited + 10))
      done
      [ "$waited" -eq 0 ] || echo "host-slot: slot $i taken after $waited s, running"
      "$@"; exit $?
    fi
    exec 9>&-
  done
  [ $((waited % 60)) -eq 0 ] && echo "host-slot: all $slots test slots busy, waiting"
  sleep 10; waited=$((waited + 10))
done
