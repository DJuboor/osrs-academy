#!/usr/bin/env bash
# One Maven command on this checkout's server in a JDK 11 container, for a machine that has no such JDK (config.yaml's
# host: local): usage local-mvn.sh <mvn arguments...>, run in server/ with the checkout at /app. -Xmx6g because Kotlin
# compiles inside Maven's JVM (deploy/docker/Dockerfile). The container runs as root: what it wrote under server/ is handed
# back to this user, or the checkout could not be removed or rebuilt.
set -euo pipefail
cd "$(dirname "$0")/../.."
exec docker run --rm -e OWNER="$(id -u):$(id -g)" -e MAVEN_OPTS=-Xmx6g -v "$PWD":/app -v academy-test-m2:/root/.m2 -w /app/server \
  maven:3-openjdk-11-slim sh -c 'unset MAVEN_CONFIG; mvn -q -B "$@"; s=$?; find /app/server -user 0 -exec chown "$OWNER" {} +; exit $s' mvn "$@"
