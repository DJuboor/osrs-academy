#!/usr/bin/env bash
# on the test host, for host-test.sh: usage remote-test.sh <root> <name> <tests>. Runs test
# classes of <root>/compile/<name>/server in a Maven container, its game cache (server/data/cache) read-only, at most
# four at once. The container sees the checkout's layout under /app (server, deploy, wiki, web). Kotlin leaves a test as compiled when
# only a server class it calls changed its signature: such a test fails to link, so the tests are compiled whole and its class runs again.
root=$1; cd "$root/compile/$2" || exit 2
cache=$PWD/server/data/cache
wiki=""; [ -d wiki ] && wiki="-v $PWD/wiki:/app/wiki:ro" # QuestHelperTest reads the shipped guides
[ -d web ] && wiki="$wiki -v $PWD/web:/app/web:ro" # PlayerMcpTest reads the bot API docs' examples
[ -d "$cache" ] || { echo "no cache at $cache: host-test.sh builds and copies it"; exit 2; }
while :; do
  for i in 1 2 3 4; do
    flock -n -E 75 "$root/compile/.tslot$i" docker run --rm ${TEST_CPUSET:+--cpuset-cpus "$TEST_CPUSET"} -e TESTS="$3" -e MVN_ARGS="${MVN_ARGS:-}" -v "$PWD/server":/app/server -v "$PWD/deploy":/app/deploy:ro $wiki -v "$PWD/client":/app/client:ro -v "$cache":/app/server/data/cache:ro -v academy-compile-m2:/root/.m2 -w /app/server maven:3-openjdk-11-slim \
      sh -c 'unset MAVEN_CONFIG; touch /tmp/start; mvn -q -B test $MVN_ARGS -Dtest="$TESTS" -Dsurefire.failIfNoSpecifiedTests=false > /tmp/out 2>&1; rc=$?; reports() { find target/surefire-reports -name "TEST-*.xml" -newer /tmp/start -exec grep -lE "$1" {} + 2>/dev/null; }; old=$(reports "type=.java.lang.(NoSuchMethodError|NoSuchFieldError|AbstractMethodError|IncompatibleClassChangeError)" | sed "s/.*TEST-//;s/.xml$//"); if [ -n "$old" ]; then echo "compiled against older server classes, compiled again: "$old; short=$(echo "$old" | sed "s/.*[.]//" | paste -sd"|" -); red=$(reports "<(failure|error)[ >]" | grep -cvE "[.-]($short).xml$"); mvn -q -B kotlin:test-compile@test-compile surefire:test $MVN_ARGS -Dkotlin.compiler.incremental=false -Dtest="$(echo "$old" | paste -sd, -)" -Dsurefire.failIfNoSpecifiedTests=false > /tmp/again 2>&1; rc=$?; [ "$red" = 0 ] || rc=1; grep -avE "($short)|^.ERROR. Tests run: [^-]*$" /tmp/out > /tmp/kept; cat /tmp/kept /tmp/again > /tmp/out; fi; grep -aE "^\[ERROR\] /|^e: " /tmp/out | sort -u | head -40; grep -aE "^\[ERROR\] +[A-Za-z0-9_]+Tests?\.|Tests run:.*Fail" /tmp/out | sort -u | tail -400; chown -R '"$(id -u):$(id -g)"' target 2>/dev/null; n=$(find target/surefire-reports -name "TEST-*.xml" -newer /tmp/start 2>/dev/null | wc -l); t=$(find target/surefire-reports -name "TEST-*.xml" -newer /tmp/start 2>/dev/null | xargs cat 2>/dev/null | grep -o "<testsuite [^>]*tests=.[0-9]*" | grep -o "tests=.[0-9]*" | grep -o "[0-9]*" | awk "{s+=\$1} END {print s+0}"); echo "ran $t tests in $n classes"; [ "$n" -gt 0 ] || { echo "no test class ran: check the selection"; grep -a -m8 -E "ERROR|BUILD|Exception" /tmp/out; exit 3; }; exit $rc'
    rc=$?; [ $rc -ne 75 ] && exit $rc
  done
  sleep 8
done
