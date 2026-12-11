#!/usr/bin/env bash
# Free disk on the machine the worlds are built and run on: `prune.sh [--yes] [keep]`, run there.
# It removes the builds under ~/osrs-academy/builds beyond the newest <keep> (default 10) and every image academy:<sha> without
# a kept build, never a build a world runs (the current-<world> links); dangling images; and Docker's
# build cache older than a week (it reached 84 GB). Without --yes it only prints what it would remove.
# `just prune` runs it on the worlds' host from a checkout.
# From the environment: ACADEMY_REMOTE (the worlds' directory; default ~/osrs-academy).
set -euo pipefail
go=0; keep=10
for a in "$@"; do case $a in --yes) go=1 ;; *[!0-9]*|'') echo "usage: prune.sh [--yes] [keep]" >&2; exit 2 ;; *) keep=$a ;; esac; done
root=${ACADEMY_REMOTE:-$HOME/osrs-academy}
# a real run leaves when it ended and how (deploy/host/monitor.py: no good run in 26 hours is told)
[ $go = 0 ] || trap 'printf "at=%s\nexit=%s\n" "$(date +%s)" "$?" > "$root/prune.status"' EXIT
run() { if [ $go = 1 ]; then echo "+ $*"; "$@"; else echo "would run: $*"; fi; }

# the builds a world runs: what each current-<world> link points at
used=$( { for l in "$root"/current-*; do [ -e "$l" ] && basename "$(readlink "$l")"; done;  } | sort -u )
n=0
for b in $(ls -1t "$root/builds" 2>/dev/null); do
  n=$((n + 1))
  [ $n -gt "$keep" ] || continue
  if grep -qx "$b" <<<"$used"; then echo "keeping build $b: a world runs it"; continue; fi
  # a build an older, root-run image wrote into has files this user cannot remove: those go through a container
  if [ $go = 1 ]; then echo "+ rm -rf $root/builds/$b"; rm -rf "$root/builds/$b" 2>/dev/null || docker run --rm -v "$root/builds":/b maven:3-openjdk-11-slim rm -rf "/b/$b"
  else run rm -rf "$root/builds/$b"; fi
done
# an image academy:<sha> whose build is gone (or is about to go) and that no world runs; one in use by a container stays
for tag in $(docker images academy --format '{{.Tag}}' 2>/dev/null); do
  n=$(ls -1t "$root/builds" 2>/dev/null | grep -nx "$tag" | cut -d: -f1 || true)
  if [ -n "$n" ] && [ "$n" -le "$keep" ]; then continue; fi
  grep -qx "$tag" <<<"$used" || run docker rmi "academy:$tag" || true
done
run docker image prune -f
run docker builder prune -f --filter until=168h
[ $go = 1 ] || echo "nothing was removed; run again with --yes to remove the above"
