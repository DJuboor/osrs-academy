#!/usr/bin/env bash
# Compile this checkout's server (main + tests) on the worlds' host instead of the laptop: run from the checkout root, sandbox off.
# Prints Maven's errors (nothing when clean) and exits with Maven's status. Six run at once on the worlds' host; the rest wait.
# The copy is <ACADEMY_REMOTE>/compile/<checkout name>/server (default root ~/osrs-academy), the one host-test.sh uses.
set -uo pipefail
# one run at a time per checkout: runs share one build directory on the worlds' host, and two at once pass tests they should fail
if [ -z "${HOST_LOCKED:-}" ]; then lock="/tmp/host-build-$(basename "$PWD").lock"
  if [ -x /usr/bin/lockf ]; then HOST_LOCKED=1 exec /usr/bin/lockf -k "$lock" "$0" "$@"; else HOST_LOCKED=1 exec flock "$lock" "$0" "$@"; fi   # macOS; Linux
fi
[ -d server/src ] || { echo "run from the checkout root"; exit 2; }
name=$(basename "$PWD")
S=$(uv run -q --script deploy/config.py get host)     # config.yaml: the worlds' host, which also compiles and tests
R=$(uv run -q --script deploy/config.py get data_dir)   # config.yaml: the directory there
[ -n "$S" ] && [ "$S" != local ] || { echo "the server tests run on config.yaml's host (host: <ssh name>); or just test with host: local runs them in a local container"; exit 2; }
uv run -q --script deploy/config.py test-host-check "$S" || exit 2   # never on a machine of players' worlds (the dev config's host only)
deploy/ship/host-copy.sh "$S" "$R" || exit 2
ssh $S "bash $R/compile/$name/deploy/ship/remote-compile.sh $R $name"
