#!/usr/bin/env bash
# on the worlds' host (host-compile.sh copies it to <root>/compile/<name>/compile.sh): usage compile.sh <root> <name>.
# Compiles <root>/compile/<name>/server in a Maven container, at most six at once.
root=$1; cd "$root/compile/$2" || exit 2
while :; do
  for i in 1 2 3 4 5 6; do
    flock -n -E 75 "$root/compile/.slot$i" docker run --rm -v "$PWD/server":/app/server -v academy-compile-m2:/root/.m2 -w /app/server maven:3-openjdk-11-slim \
      sh -c 'unset MAVEN_CONFIG; mvn -q -B -DskipTests test-compile > /tmp/out 2>&1; rc=$?; grep -E "^\[ERROR\] /|^e: " /tmp/out | sort -u | head -80; grep -E "BUILD|FAIL" /tmp/out | head -3; chown -R '"$(id -u):$(id -g)"' target 2>/dev/null; exit $rc'
    rc=$?; [ $rc -ne 75 ] && exit $rc
  done
  sleep 8
done
