#!/usr/bin/env bash
# Called with the parity lock held: parity-jar.sh <tree> <cache> <source key>. The server's jar, by the Dockerfile's own
# `build` stage, so Docker compiles a commit's sources once for this check and for the images its ship runs, whichever is
# first. Cache only the executable jar. Every run still gets its own data, cache, configuration, worlds and comparison results.
set -euo pipefail
tree=$1 cache=$2 key=$3
mkdir -p "$cache"
cd "$cache"
if [ -s server.jar ] && [ "$(cat inputs 2>/dev/null || true)" = "$key" ] && sha256sum -c --status checksum; then
  echo "parity: reusing verified server jar ($key)"
  exit 0
fi
echo "parity: building server jar ($key)"
docker build -q -f "$tree/deploy/docker/Dockerfile" --target build -t academy-parity-build "$tree" > built 2> build.log || { tail -30 build.log; exit 1; }
box=$(docker create "$(cat built)")
trap 'docker rm "$box" >/dev/null' EXIT
docker cp -q "$box:/app/server/builddir/server.jar" server.jar.tmp
test -s server.jar.tmp
# Invalidate the old key first so an interrupted replacement cannot match it.
: > inputs
mv server.jar.tmp server.jar
sha256sum server.jar > checksum
echo "$key" > inputs
echo "parity: server built in ${SECONDS}s"
