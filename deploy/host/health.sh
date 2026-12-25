#!/usr/bin/env bash
# On the worlds' host, every five minutes from cron (installed by stack.sh): `health.sh <world>`.
# A check fails when the world's /api/world does not answer, when the last completed tick it reports (`tickAt`, epoch
# ms) is older than ACADEMY_HEALTH_MAX_AGE seconds (default 30), or when its tick count (`tick`) is the one the last check
# saw. A world that fails three checks in a row is restarted, and the restart is logged in ~/osrs-academy/health.log.
# A live world sat with a dead tick thread for 27 hours while /api/world, which an HTTP thread
# answers, went on answering: an answer alone says nothing of the game (server/src/main/platform/live/Health.kt).
# From the environment, for a world not laid out as stack.sh lays it out: ACADEMY_REMOTE (the worlds' directory),
# ACADEMY_PROJECT (its compose project; default academy-<world>), ACADEMY_SERVER_CONTAINER (default <project>-server-1) and
# ACADEMY_AGENT_PORT (the port its agent layer answers on from this machine; default the container's AGENT_HTTP_PORT,
# which is the host's port when the two are mapped alike).
set -uo pipefail

# verdict <answer> <now, epoch ms> <oldest tick allowed, s> <the tick the last check saw, or nothing>
# prints "ok", or why the check fails (server/src/test/kotlin/core/live/HealthTest.kt runs it)
verdict() {
  local body=$1 now=$2 max=$3 last=${4:-} tick at
  [ -n "$body" ] || { echo "/api/world silent"; return; }
  tick=$(grep -o '"tick":[0-9]*' <<<"$body" | head -1 | cut -d: -f2)
  at=$(grep -o '"tickAt":[0-9]*' <<<"$body" | head -1 | cut -d: -f2)
  [ -n "$tick" ] && [ -n "$at" ] || { echo "/api/world answers without a tick"; return; }
  [ $(( now - at )) -le $(( max * 1000 )) ] || { echo "last tick $(( (now - at) / 1000 )) s ago"; return; }
  [ "$tick" != "$last" ] || { echo "tick $tick has not advanced since the last check"; return; }
  echo ok
}
[ "${BASH_SOURCE[0]}" = "$0" ] || return 0   # sourced (the test): the function only

world=${1:?a world of config.yaml}
remote=${ACADEMY_REMOTE:-$HOME/osrs-academy}
# its players are on their way to its next server (stack.sh handover, which watches both): a server started or restarted here
# would run beside the one that has them
[ ! -e "$remote/$world/moving" ] || exit 0
server=${ACADEMY_SERVER_CONTAINER:-${ACADEMY_PROJECT:-academy-$world}-server-1}
state=$(docker inspect -f '{{.State.Running}} {{.State.ExitCode}}' "$server" 2>/dev/null)   # "" when not deployed
if [ -n "$state" ] && [ "${state% *}" != true ]; then
  # stopped. A stop on purpose (compose stop or down, a ship) exits 0, 137 or 143; any other code is the JVM failing.
  # Docker's restart policy should bring that back, but it refuses when it counts the container as stopped by hand:
  # Express stayed down after a load test crashed it (exit 1, "hasBeenManuallyStopped")
  code=${state#* }
  case "$code" in 0|137|143) exit 0 ;; esac
  echo "$(date -u +%FT%TZ) $world: the server exited with $code and nothing restarted it; starting it" >> "$remote/health.log"
  docker start "$server" >> "$remote/health.log" 2>&1
  exit 0
fi
[ -n "$state" ] || exit 0
# world.yml sets AGENT_HTTP_PORT in the container
port=${ACADEMY_AGENT_PORT:-$(grep -m1 -o 'AGENT_HTTP_PORT=[0-9]*' <(docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$server" 2>/dev/null) | cut -d= -f2)}
[ -n "$port" ] || exit 0
count="$remote/$world/.health-fails"
seen="$remote/$world/.health-tick"
body=$(curl -s -m 10 "http://127.0.0.1:$port/api/world")
why=$(verdict "$body" "$(( $(date +%s) * 1000 ))" "${ACADEMY_HEALTH_MAX_AGE:-30}" "$(cat "$seen" 2>/dev/null)")
grep -o '"tick":[0-9]*' <<<"$body" | head -1 | cut -d: -f2 > "$seen"
if [ "$why" = ok ]; then rm -f "$count"; exit 0; fi
n=$(( $(cat "$count" 2>/dev/null || echo 0) + 1 )); echo "$n" > "$count"
echo "$(date -u +%FT%TZ) $world: check $n of 3 failed: $why" >> "$remote/health.log"
[ "$n" -ge 3 ] || exit 0
echo "$(date -u +%FT%TZ) $world: $why, for $n checks; restarting the server" >> "$remote/health.log"
docker logs --tail 200 "$server" > "$remote/$world/.health-last.log" 2>&1
docker restart "$server" >> "$remote/health.log" 2>&1   # the container itself: no compose file or directory is needed
rm -f "$count" "$seen"
