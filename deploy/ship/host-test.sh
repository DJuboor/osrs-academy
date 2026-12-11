#!/usr/bin/env bash
# Run chosen test classes of this checkout's server on the worlds' host instead of the laptop: run from the checkout root,
# sandbox off. usage: host-test.sh 'FooTest,BarTest'  (surefire -Dtest syntax; '!X' excludes)
# Prints each failing test with its message and the totals; exits with Maven's status. At most four checkouts' runs at once on the test host (host-slot.sh).
# Everything lives under one remote root, ACADEMY_REMOTE (default ~/osrs-academy): this checkout's copy is
# <root>/compile/<checkout name>/ laid out as the repo (server/, deploy/, wiki/pages), so the tests' relative
# paths hold. The game cache is this checkout's own, built here first when stale (server/tools/cache/build.sh) and copied
# with server/. QuestHelperTest's drafts are left on the worlds' host (the
# run writes them as another user). This checkout's own remote-test.sh runs, copied beside its server/.
set -uo pipefail
# one run at a time per checkout: runs share one build directory on the worlds' host, and two at once pass tests they should fail
if [ -z "${HOST_LOCKED:-}" ]; then lock="/tmp/host-build-$(basename "$PWD").lock"
  if [ -x /usr/bin/lockf ]; then HOST_LOCKED=1 exec /usr/bin/lockf -k "$lock" "$0" "$@"; else HOST_LOCKED=1 exec flock "$lock" "$0" "$@"; fi   # macOS; Linux
fi
[ -d server/src ] || { echo "run from the checkout root"; exit 2; }
[ $# -ge 1 ] || { echo "usage: host-test.sh '<TestClass,...>'"; exit 2; }
name=$(basename "$PWD")
S=$(uv run -q --script deploy/config.py get test_host)  # config.yaml: where the tests run (test_host, else the worlds' host)
R=$(uv run -q --script deploy/config.py get data_dir)   # config.yaml: the directory there
cs=$(uv run -q --script deploy/config.py get test_cpuset)  # config.yaml: the cores the tests may use there (the worlds' own kept free)
[ -n "$S" ] && [ "$S" != local ] || { echo "the server tests run on config.yaml's test_host or host (<ssh name>); or just test with host: local runs them in a local container"; exit 2; }
uv run -q --script deploy/config.py test-host-check "$S" || exit 2   # never on a machine of players' worlds
r=${R#\~/}                    # rsync's remote paths: relative to the home directory
D=$R/compile/$name; d=$r/compile/$name
server/tools/cache/build.sh || exit 2
ssh $S "mkdir -p $D/server $D/wiki" || exit 2
# CLEAN=1: drop the last run's build output and logs (root-owned, so through a container)
[ "${CLEAN:-0}" = 1 ] && ssh $S "docker run --rm -v $D/server:/s maven:3-openjdk-11-slim rm -rf /s/target /s/data/logs"
# server/ with its game cache and the cache tool's sources (a few tests read tools/cache/src/Edits.kt)
rsync -a --delete --exclude /target --exclude /tools/cache/target --exclude /tools/cache/base \
  --exclude /tools/cache/osrs --exclude /tools/cache/models --exclude 'data/cache.build' --exclude 'data/players' \
  --exclude 'data/logs' --exclude 'data/academy/quest-helper/drafts' --filter 'P data/academy/quest-helper/' server/ $S:$d/server/ || exit 2
# HealthTest runs deploy/host/health.sh's check
rsync -a --delete --exclude ship --exclude stack deploy/ $S:$d/deploy/ || exit 2
# QuestHelperTest reads the shipped guides (../wiki/pages/*/Quick guide.wikitext)
rsync -a --delete wiki/pages $S:$d/wiki/ || exit 2
rsync -a deploy/ship/remote-test.sh $S:$d/test.sh || exit 2
rsync -a deploy/ship/host-slot.sh $S:$d/host-slot.sh || exit 2
# the copy is no git checkout: it carries its commit as the build (/health's build: an RL run's manifest records its worlds')
ssh $S "echo '$(git rev-parse --short HEAD)$([ -z "$(git status --porcelain -- server)" ] || echo '-dirty')' > $D/server/data/academy/build.txt" || exit 2
# at most four checkouts' runs at once on the host (the test host's 20 cores; remote-test.sh's four slots), each started only
# with 24 GiB available: one run grows to about 16 GiB (host-slot.sh)
ssh $S "bash $D/host-slot.sh ${HOST_SLOTS:-4} ${HOST_FREE_GB:-24} $R/compile/.slots -- env MVN_ARGS='${MVN_ARGS:-}' TEST_CPUSET='$cs' bash $D/test.sh $R $name '$1'"
