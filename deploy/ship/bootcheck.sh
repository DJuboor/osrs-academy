#!/usr/bin/env bash
# Read a world's latest boot from its log on the host: `bootcheck.sh <world>`. Fails when it did not start, when it
# logged more than three content load errors, or when two listeners claimed the same thing.
set -euo pipefail
cd "$(dirname "$0")/../.."
world=${1:?a world of config.yaml}
host=$(uv run -q --script deploy/config.py host "$world")   # the world's own host
on() { if [ "$host" = local ]; then bash -c "$1"; else ssh -o ConnectTimeout=15 -o ConnectionAttempts=6 "$host" "$1"; fi; }
# the log from this container's start (not its last lines, which a busy world fills) to 2000 lines past the boot
on "c=academy-$world-server-1
  since=\$(docker inspect -f '{{.State.StartedAt}}' \$c)
  boot() { docker logs --since \$since \$c 2>&1 | awk '{print} /started in/{s=1} s && ++k > 2000 {exit}'; }
  for i in \$(seq 1 40); do boot | grep -q 'started in' && break; sleep 5; done
  sleep 15
  boot=\$(boot)
  printf '%s' \"\$boot\" | grep -q 'started in' || { echo '$world: did not start'; exit 9; }
  n=\$(printf '%s' \"\$boot\" | grep -c 'Error loading content' || true)
  [ \"\$n\" -le 3 ] || { echo \"$world: \$n content load errors\"; printf '%s' \"\$boot\" | grep 'Error loading content' | cut -c1-200; exit 9; }
  col=\$(printf '%s' \"\$boot\" | grep 'LISTENER COLLISION' || true)
  [ -z \"\$col\" ] || { echo \"$world: listener collisions:\"; echo \"\$col\" | sed 's/.*COLLISION: //' | cut -c1-260; exit 9; }
  echo \"$world: started clean (\$n load errors)\""
