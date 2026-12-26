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
r=${R#\~/}
server/tools/cache/build.sh || exit 2   # the game cache goes with server/ (research/rl/pool.sh's worlds read it), built when stale
ssh $S "mkdir -p $R/compile/$name/server" || exit 2
rsync -a --delete --exclude /target --exclude /tools/cache/target --exclude /tools/cache/base \
  --exclude /tools/cache/osrs --exclude /tools/cache/osrs.zip --exclude /tools/cache/models --exclude 'data/cache.build' --exclude 'data/players' \
  --exclude 'data/logs' --exclude 'data/academy/quest-helper/drafts' --filter 'P data/academy/quest-helper/' server/ $S:$r/compile/$name/server/ || exit 2
rsync -a deploy/ship/remote-compile.sh $S:$r/compile/$name/compile.sh || exit 2
# the copy is no git checkout: it carries its commit as the build (/health's build: an RL run's manifest records its worlds')
ssh $S "echo '$(git rev-parse --short HEAD)$([ -z "$(git status --porcelain -- server)" ] || echo '-dirty')' > $R/compile/$name/server/data/academy/build.txt" || exit 2
ssh $S "bash $R/compile/$name/compile.sh $R $name"
