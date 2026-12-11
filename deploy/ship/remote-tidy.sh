#!/usr/bin/env bash
# on the worlds' host (deploy/worktrees.sh copies it to <root>/compile/tidy.sh): usage tidy.sh <root> <live name ...>.
# Removes the worker worktrees' copies (agent-*) under <root>/compile that no live worktree owns; every other copy is an
# RL tree (`just research rl push`, host-compile.sh) and never this script's to remove (one synced but not yet
# launched is still an RL tree). Kept: the live names,
# a copy holding a file named KEEP, a copy a run waiting in rl-runs/queue.txt names (else a merge's tidy takes a
# tree while its runs wait), and any copy a running container mounts or a process runs from (the live world's
# arena services have run from workers' copies). A copy's files that the main checkout's copy lacks (a worker's
# host-only scratch) are archived to compile/_kept/<name>.tgz before it goes; build output and logs are not.
set -uo pipefail
root=$1; shift; live=" $* "
C=$root/compile; cd "$C" || exit 0; mkdir -p _kept
main=${1:-}
used=" $( (for c in $(docker ps -q); do docker inspect "$c" --format '{{range .Mounts}}{{.Source}} {{end}}'; done; pgrep -af 'compile/') 2>/dev/null \
  | grep -o 'compile/[A-Za-z0-9_.-]*' | sed 's#compile/##' | sort -u | tr '\n' ' ') $(grep -v '^#' "$root/rl-runs/queue.txt" 2>/dev/null | awk '{print $2}' | tr '\n' ' ') "
filt() { grep -v -E '/(target|\.venv|__pycache__|\.pytest_cache|node_modules|logs|players|cache|playerstats|serverstore|eco|\.git)/' \
  | grep -v -E '\.(class|pyc|log|jar)$|/COMMIT$|/build\.txt$|/compile\.sh$|/test\.sh$'; }
ref=$(mktemp); own=$(mktemp); only=$(mktemp); trap 'rm -f "$ref" "$own" "$only"' EXIT
[ -n "$main" ] && [ -d "$main" ] && (cd "$main" && find . -type f 2>/dev/null | filt | sort) > "$ref"
n=0
for d in */; do d=${d%/}
  case "$d" in agent-*) ;; *) continue ;; esac
  case "$live$used" in *" $d "*) continue ;; esac
  [ -e "$d/KEEP" ] && continue
  (cd "$d" && find . -type f 2>/dev/null | filt | sort) > "$own"
  comm -23 "$own" "$ref" > "$only"
  if [ -s "$only" ]; then tar -C "$d" -czf "_kept/$d.tgz" -T "$only" 2>/dev/null || { echo "host: kept $d (its own files would not archive)"; continue; }; fi
  docker run --rm -v "$C":/c alpine rm -rf "/c/$d" && n=$((n + 1))   # the builds wrote as root
done
[ "$n" = 0 ] || echo "host: removed $n copies under compile/ (their own files in compile/_kept)"
