#!/usr/bin/env bash
# Free disk on the machine the worlds are built and run on: `prune.sh [--yes] [keep]`, run there.
# It removes the builds under ~/osrs-academy/builds beyond the newest <keep> (default 10) and every image academy:<sha> without
# a kept build, all but the newest <keep> of each image pulled by its digest, never a build a world runs (the current-<world> links); dangling images; and Docker's
# build cache older than a week and past 80 GB (a busy week makes 290). Without --yes it only prints what it would remove.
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
# the images a registry gave by their digest (<registry>/academy-rl@sha256:..., pinned in published.json), which have no tag
# and no prune takes: each name's newest <keep> stay, and docker itself refuses one a container has
for repo in $(docker images --format '{{.Repository}}' 2>/dev/null | grep -E '/academy(-[a-z]+)?$' | sort -u); do
  for d in $(docker images "$repo" --digests --format '{{.Digest}}' | grep '^sha256:' | awk '!s[$0]++' | tail -n +$((keep + 1))); do
    run docker rmi "$repo@$d" || true
  done
done
run docker image prune -f
run docker builder prune -f --filter until=168h
run docker builder prune -f --max-used-space 80gb
[ $go = 1 ] || echo "nothing was removed; run again with --yes to remove the above"
