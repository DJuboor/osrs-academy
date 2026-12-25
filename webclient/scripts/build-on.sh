#!/usr/bin/env bash
# build.sh FULL of this commit in a container on another machine: build-on.sh <ssh name>. The commit's files go in and
# target/site comes back over the one connection, and nothing stays there but the image and Maven's downloads.
set -euo pipefail
cd "$(dirname "$0")/.."
there() { ssh -o ConnectTimeout=20 -o ServerAliveInterval=15 "$1" "$2"; }
modulus=$(uv run -q --script ../deploy/config.py get login_modulus) # the public half of the worlds' login key
there "$1" "docker build -q -t academy-webclient-build - >/dev/null" <<'D'
FROM maven:3-eclipse-temurin-21
RUN apt-get update -qq && apt-get install -y -qq python3 unzip fontconfig libfreetype6 && rm -rf /var/lib/apt/lists/*
D
new=target/site.new
rm -rf "$new" && mkdir -p "$new" target/site
git -C .. archive HEAD client webclient | there "$1" "docker run --rm -i --cpus 8 --memory 12g -v academy-webclient-m2:/root/.m2 \
  -e ACADEMY_JAVA_HOME=/opt/java/openjdk -e NO_CACHE=1 -e ACADEMY_BUILD=$(git rev-parse --short HEAD) -e ACADEMY_LOGIN_MODULUS='$modulus' \
  academy-webclient-build bash -c 'set -e; mkdir /w; cd /w; tar x; webclient/scripts/build.sh FULL >&2; tar c -C webclient/target/site .'" | tar x -C "$new"
[ -s "$new/client.wasm" ] && [ -s "$new/files.pack" ]
rm -f target/site/build.txt && cp -R "$new/." target/site/ && rm -rf "$new"
python3 tools/cachepack.py ../server/data/cache target/site
