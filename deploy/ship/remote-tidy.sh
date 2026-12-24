#!/usr/bin/env bash
# on the worlds' host (deploy/worktrees.sh copies it to <root>/compile/tidy.sh): usage tidy.sh <root> <live name ...>.
# Removes the copies under <root>/compile of the worktrees just removed (GONE, their names) and the harness's workers'
# (agent-*) that no live worktree owns, and an RL run's launch tree (one holding a file named KEEP) once its run is
# over and KEEP is a day old; every other copy is an RL tree (`just research rl push`, host-compile.sh) and
# never this script's to remove (one synced but not yet launched is still an RL tree). Kept: the live names,
# a copy a run waiting in rl-runs/queue.txt names (else a merge's tidy takes a
# tree while its runs wait), and any copy a running container mounts or a process runs from (the live world's
# arena services have run from workers' copies). A copy's files that the main checkout's copy lacks (a worker's
# host-only scratch) are archived to compile/_kept/<name>.tgz before it goes, and a launch tree's source whole;
# build output and logs are not.
set -uo pipefail
root=$1; shift; live=" $* "
C=$root/compile; cd "$C" || exit 0; mkdir -p _kept
main=${1:-}
used=" $( (for c in $(docker ps -q); do docker inspect "$c" --format '{{range .Mounts}}{{.Source}} {{end}}'; done; pgrep -af 'compile/') 2>/dev/null \
  | grep -o 'compile/[A-Za-z0-9_.-]*' | sed 's#compile/##' | sort -u | tr '\n' ' ') $(grep -v '^#' "$root/rl-runs/queue.txt" 2>/dev/null | awk '{print $2}' | tr '\n' ' ') "
filt() { grep -v -E '/(target|\.venv|__pycache__|\.pytest_cache|node_modules|logs|players|cache|playerstats|serverstore|eco|\.git)/' \
  | grep -v -E '\.(class|pyc|log|jar)$|/COMMIT$|/build\.txt$|/compile\.sh$|/test\.sh$'; }
ref=$(mktemp) && own=$(mktemp) && only=$(mktemp) || exit 1   # no list of its own files (a full disk): nothing goes
trap 'rm -f "$ref" "$own" "$only"' EXIT
[ -n "$main" ] && [ -d "$main" ] && (cd "$main" && find . -type f 2>/dev/null | filt | sort) > "$ref"
n=0
for d in */; do d=${d%/}
  if [ -e "$d/KEEP" ]; then [ -n "$(find "$d/KEEP" -mmin +1440)" ] || continue
  else case "$d" in agent-*) ;; *) case " ${GONE:-} " in *" $d "*) ;; *) continue ;; esac ;; esac; fi
  case "$live$used" in *" $d "*) continue ;; esac
  (cd "$d" && find . -type f 2>/dev/null | filt | sort) > "$own"
  if [ -e "$d/KEEP" ]; then (cat "$own"; cd "$d" && find . -path '*/rl/COMMIT') > "$only"; else comm -23 "$own" "$ref" > "$only"; fi
  if [ -s "$only" ]; then tar -C "$d" -czf "_kept/$d.tgz" -T "$only" 2>/dev/null || { echo "host: kept $d (its own files would not archive)"; continue; }; fi
  docker run --rm -v "$C":/c alpine rm -rf "/c/$d" && n=$((n + 1))   # the builds wrote as root
done
[ "$n" = 0 ] || echo "host: removed $n copies under compile/ (their own files in compile/_kept)"
# a test client's folder whose container is gone (`tc down` takes both; a worker that ends without it leaves the folder)
# and that nothing has touched for a day: 131 once
T=$root/testclients; n=0
for d in "$T"/*/; do [ -d "$d" ] || continue; b=$(basename "$d")
  docker ps -a --format '{{.Names}}' | grep -qx "rs-testclient-$b" && continue
  [ -n "$(find "$d" -maxdepth 0 -mmin -1440)" ] && continue
  docker run --rm -v "$T":/t alpine rm -rf "/t/$b" && n=$((n + 1))   # the container wrote as root
done
[ "$n" = 0 ] || echo "host: removed $n test client folders without a container"
