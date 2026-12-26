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
    if lock_free "$donor" ssh $S "test -d $R/compile/$donor/server/target/kotlin-ic && docker run --rm -v $R/compile:/c maven:3-openjdk-11-slim sh -c 'rm -rf /c/$name/server && cp -a /c/$donor/server /c/$name/server && rm -rf /c/$name/server/data/logs /c/$name/server/data/players /c/$name/server/target/surefire-reports'"; then
      echo "host-test: warm start from $donor's build"; break
    fi
  done
fi
# server/ with its game cache and the cache tool's sources (a few tests read tools/cache/src/Edits.kt)
rsync -az --delete --exclude /target --exclude /src --exclude /tools/cache/target --exclude /tools/cache/base \
  --exclude /tools/cache/osrs --exclude /tools/cache/osrs.zip --exclude /tools/cache/models --exclude 'data/cache.build' --exclude 'data/players' \
  --exclude 'data/logs' --exclude 'data/academy/quest-helper/drafts' --filter 'P data/academy/quest-helper/' server/ $S:$d/server/ || exit 2
# the sources by content, not by time: an unchanged file keeps the time it was built at and a changed one takes now, so
# Maven compiles exactly what changed (no touching files before a rerun). A Java file or test resource gone takes its
# built copy with it first (Kotlin's incremental build drops its own), so no class of a deleted file is loaded.
gone=$(rsync -rlpD -c --delete --dry-run --itemize-changes server/src/ $S:$d/server/src/ | sed -n 's/^\*deleting  *//p' | grep -E '\.java$|^test/resources/.*[^/]$')
[ -z "$gone" ] || printf '%s\n' "$gone" | ssh $S "cd $D/server && while IFS= read -r f; do
  case \"\$f\" in
    test/resources/*) rm -f \"target/test-classes/\${f#test/resources/}\" ;;
    *) out=target/classes; case \"\$f\" in test/*) out=target/test-classes ;; esac
       pkg=\$(sed -n 's/^package \([A-Za-z0-9_.]*\).*/\1/p' \"src/\$f\" | head -1 | tr . /); n=\$(basename \"\$f\" .java)
       rm -f \"\$out/\$pkg/\$n.class\" \"\$out/\$pkg/\$n\"\\\$*.class ;;
  esac
done" || exit 2
rsync -rlpDz -c --delete server/src/ $S:$d/server/src/ || exit 2
# HealthTest runs deploy/host/health.sh's check
rsync -a --delete --exclude ship --exclude stack deploy/ $S:$d/deploy/ || exit 2
# QuestHelperTest reads the shipped guides (../wiki/pages/*/Quick guide.wikitext)
# MakeXVarpsTest checks IDs across both Java and Kotlin. Mirror just the client sources.
ssh $S "mkdir -p $d/client/src/main/java" || exit 2
rsync -a --delete client/src/main/java/ $S:$d/client/src/main/java/ || exit 2
rsync -a --delete wiki/pages $S:$d/wiki/ || exit 2
# PlayerMcpTest checks the bot API docs' example calls
rsync -a --relative web/api-examples.json $S:$d/ || exit 2
rsync -a deploy/ship/remote-test.sh $S:$d/test.sh || exit 2
rsync -a deploy/ship/host-slot.sh $S:$d/host-slot.sh || exit 2
# the copy is no git checkout: it carries its commit as the build (/health's build: an RL run's manifest records its worlds')
ssh $S "echo '$(git rev-parse --short HEAD)$([ -z "$(git status --porcelain -- server)" ] || echo '-dirty')' > $D/server/data/academy/build.txt" || exit 2
# at most four checkouts' runs at once on the host (the test host's 20 cores; remote-test.sh's four slots), each started only
# with 24 GiB available: one run grows to about 16 GiB (host-slot.sh)
ssh -o ServerAliveInterval=20 $S "bash $D/host-slot.sh ${HOST_SLOTS:-4} ${HOST_FREE_GB:-24} $R/compile/.slots -- env MVN_ARGS='${MVN_ARGS:-}' TEST_CPUSET='$cs' bash $D/test.sh $R $name '$1'"
