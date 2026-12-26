#!/usr/bin/env bash
# Run chosen test classes of this checkout's server on the worlds' host instead of the laptop: run from the checkout root,
# sandbox off. usage: host-test.sh 'FooTest,BarTest'  (surefire -Dtest syntax; '!X' excludes)
# Prints each failing test with its message and the totals; exits with Maven's status. At most four checkouts' runs at once on the test host (host-slot.sh).
# Everything lives under one remote root, ACADEMY_REMOTE (default ~/osrs-academy): this checkout's copy is
# <root>/compile/<checkout name>/, laid out as the repo (host-copy.sh), and its own remote-test.sh runs there.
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
D=$R/compile/$name
# CLEAN=1: drop the last run's build output and logs (root-owned, so through a container)
[ "${CLEAN:-0}" = 1 ] && ssh $S "docker run --rm -v $D/server:/s maven:3-openjdk-11-slim rm -rf /s/target /s/data/logs"
# A checkout's first run here starts from a warm checkout's copy (the idle one nearest to it), its
# build and its sources' times kept, so only what this checkout changes compiles, not the whole server. A copy whose own
# run is going (its lock held on this machine) is passed over; with none idle the build starts cold.
lock_free() { if [ -x /usr/bin/lockf ]; then /usr/bin/lockf -k -t 0 "/tmp/host-build-$1.lock" "${@:2}"; else flock -n "/tmp/host-build-$1.lock" "${@:2}"; fi; }
if [ "${CLEAN:-0}" != 1 ] && ! ssh $S "test -d $D/server/target/classes"; then
  # each copy's name and commit; the one whose sources differ least from these first
  donors=$(ssh $S "cd $R/compile && for d in */server/target/kotlin-ic; do n=\${d%%/*}; [ ! -d \$d ] || echo \$n \$(cat \$n/server/data/academy/build.txt); done" \
    | while read -r n c; do git cat-file -e "${c%-dirty}^{commit}" 2>/dev/null && echo "$(git diff --name-only "${c%-dirty}" -- server/src | wc -l) $n"; done | sort -n | awk '{print $2}')
  for donor in $donors; do
    [ "$donor" = "$name" ] && continue
    if lock_free "$donor" ssh $S "test -d $R/compile/$donor/server/target/kotlin-ic && mkdir -p $R/compile/$name && docker run --rm -v $R/compile:/c maven:3-openjdk-11-slim sh -c 'rm -rf /c/$name/server && cp -a /c/$donor/server /c/$name/server && rm -rf /c/$name/server/data/logs /c/$name/server/data/players /c/$name/server/target/surefire-reports'"; then
      echo "host-test: warm start from $donor's build"; break
    fi
  done
fi
deploy/ship/host-copy.sh "$S" "$R" || exit 2
# at most four checkouts' runs at once on the host (the test host's 20 cores; remote-test.sh's four slots), each started only
# with 24 GiB available: one run grows to about 16 GiB (host-slot.sh)
ssh -o ServerAliveInterval=20 $S "bash $D/deploy/ship/host-slot.sh ${HOST_SLOTS:-4} ${HOST_FREE_GB:-24} $R/compile/.slots -- env MVN_ARGS='${MVN_ARGS:-}' TEST_CPUSET='$cs' bash $D/deploy/ship/remote-test.sh $R $name '$1'"
