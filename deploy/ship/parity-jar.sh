#!/usr/bin/env bash
# Called with the parity lock held. Cache only the executable jar. Every run
# still gets its own data, cache, configuration, worlds and comparison results.
set -euo pipefail
server=$1 cache=$2 source_key=$3
image=maven:3-openjdk-11-slim
if ! id=$(docker image inspect --format '{{.Id}}' "$image" 2>/dev/null); then
  docker pull "$image"
  id=$(docker image inspect --format '{{.Id}}' "$image")
fi
key="$source_key $id"
mkdir -p "$cache"
cd "$cache"
if [ -s server.jar ] && [ "$(cat inputs 2>/dev/null || true)" = "$key" ] && sha256sum -c --status checksum; then
  echo "parity: reusing verified server jar ($source_key)"
  exit 0
fi
echo "parity: building server jar ($source_key)"
docker run --rm -v "$server":/app/server -v academy-compile-m2:/root/.m2 -w /app/server "$id" \
  sh -c 'unset MAVEN_CONFIG; mvn -q -B -Dmaven.test.skip=true package >/tmp/out 2>&1 || { tail -30 /tmp/out; exit 1; }'
cp "$server/target/server-1.0.0-jar-with-dependencies.jar" server.jar.tmp
test -s server.jar.tmp
# Invalidate the old key first so an interrupted replacement cannot match it.
: > inputs
mv server.jar.tmp server.jar
sha256sum server.jar > checksum
echo "$key" > inputs
echo "parity: server built in ${SECONDS}s"
