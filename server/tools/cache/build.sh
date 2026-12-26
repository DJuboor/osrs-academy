#!/usr/bin/env bash
# Builds server/data/cache: the first commit's cache (base/, never rewritten) with every step of the cache tool applied
# in one run. Skipped when the cache's build.key is this tree's: a hash of the tool's inputs (this folder, tracked or
# not, but its README, and data/configs/xteas.json), so an unchanged tree never rebuilds. usage: server/tools/cache/build.sh [--force]
# A build writes data/cache.build and moves it into place, so a stopped one leaves no half cache. Two builds of one tree
# are byte-identical. The tool also writes data/dungeoneering's id maps. It runs on config.yaml's test host when there is
# one (about a minute, this machine left free), else here with JDK 11: ACADEMY_JAVA_HOME, else the Mac's, else a Maven
# container.
set -euo pipefail
cd "$(dirname "$0")/../../.."
# one build at a time per tree (the gate, host-test.sh and a ship may all ask)
if [ -z "${CACHE_LOCKED:-}" ]; then
  lock="$(git rev-parse --git-dir)/cache-build.lock"
  if command -v lockf >/dev/null; then CACHE_LOCKED=1 exec lockf -k "$lock" "$0" "$@"; fi
  if command -v flock >/dev/null; then CACHE_LOCKED=1 exec flock "$lock" "$0" "$@"; fi
fi
# the id pins (ids/, IdPins in Rs575.kt) are an input the build also writes: the key is taken again after it, so a build that
# pins new ids is not built once more for them
inputs=(server/tools/cache ':!server/tools/cache/README.md' server/data/configs/xteas.json)
inputs_key() { { git ls-files -s -- "${inputs[@]}"
  git ls-files -m -o --exclude-standard -- "${inputs[@]}" | while IFS= read -r f; do
    if [ -f "$f" ]; then echo "$f $(git hash-object -- "$f")"; else echo "$f gone"; fi; done; } | shasum | cut -c1-16; }
key=$(inputs_key)
out=server/data/cache; tmp=server/data/cache.build
if [ "${1:-}" != --force ] && [ "$(cat $out/build.key 2>/dev/null)" = "$key" ]; then echo "cache: up to date ($key)"; exit 0; fi
main="$(git rev-parse --path-format=absolute --git-common-dir)/../$out"
# another checkout's cache, when it was built from the same inputs (and still was once the copy is whole)
while [ "${1:-}" != --force ] && IFS= read -r from; do
  has() { [ "$(cat "$from/$out/build.key" 2>/dev/null)" = "$key" ]; }
  has || continue
  rm -rf $tmp; cp -R "$from/$out" $tmp && has || continue
  rm -rf $out; mv $tmp $out; echo "cache: copied from $(basename "$from")'s ($key)"; exit 0
done < <(git worktree list --porcelain | sed -n 's/^worktree //p')
[ "$(wc -c < server/tools/cache/base/main_file_cache.dat2)" -gt 1000000 ] || { echo "cache: server/tools/cache/base is Git LFS pointers: run git lfs pull"; exit 1; }
# the base never changes: a merge from a branch older than it once wrote that branch's cache edits into it (git took
# base/ for a rename of data/cache)
(cd server/tools/cache/base && shasum -a 256 -c --quiet ../base.sha256) || { echo "cache: server/tools/cache/base is not f7ab9a2d7's: git checkout 0cb1ae0b6 -- server/tools/cache/base"; exit 1; }
echo "cache: building $out from server/tools/cache/base ($key)"
t=$(date +%s)
rm -rf $tmp; cp -R server/tools/cache/base $tmp
jh=${ACADEMY_JAVA_HOME:-/Library/Java/JavaVirtualMachines/openjdk-11.jdk/Contents/Home}
log=$(mktemp)
# the main checkout's config.yaml: a worktree has none, and a public host's config never builds
conf() { RA_CONFIG="$(dirname "$main")/../../config.yaml" uv run -q --script deploy/config.py "$@" 2>/dev/null; }
on_host() {
  local dir; dir="$(conf get data_dir)/compile/$(basename "$PWD")/cache-tool"; dir=${dir#\~/}
  ssh -n "$host" "mkdir -p $dir/server/data $dir/server/tools $dir/deploy/ship" &&
  rsync -a --delete --exclude target server/tools/cache "$host:$dir/server/tools/" &&
  rsync -a --delete server/data/configs server/data/dungeoneering server/data/cache.build "$host:$dir/server/data/" &&
  rsync -a deploy/ship/local-mvn.sh "$host:$dir/deploy/ship/" &&
  ssh -n "$host" "cd $dir && nice deploy/ship/local-mvn.sh -f tools/cache/pom.xml compile exec:java -Dexec.args=/app/server/data/cache.build" &&
  rsync -a --delete "$host:$dir/server/data/cache.build/" $tmp/ &&
  rsync -a "$host:$dir/server/data/dungeoneering/" server/data/dungeoneering/ &&
  rsync -a "$host:$dir/server/tools/cache/ids/" server/tools/cache/ids/
}
# asked six times over, so that one lost answer does not make the build this machine's (minutes of every processor)
answers() { local i; for i in 1 2 3 4 5 6; do ssh -n -o ConnectTimeout=5 "$1" true && return; [ $i = 6 ] || sleep 5; done; return 1; }
host=$(conf get test_host || true)
if [ -z "$host" ] || [ "$host" = local ] || ! conf test-host-check "$host"; then host=; echo "cache: building on this machine (no test host in config.yaml)"
elif ! answers "$host"; then echo "cache: $host does not answer: building on this machine, which takes its processors for some minutes"; host=; fi
if [ -n "$host" ]; then echo "cache: on $host"; on_host
elif [ -d "$jh" ]; then (cd server && JAVA_HOME=$jh nice sh mvnw -q -B -f tools/cache/pom.xml compile exec:java -Dexec.args="$PWD/data/cache.build")
else deploy/ship/local-mvn.sh -f tools/cache/pom.xml compile exec:java -Dexec.args=/app/server/data/cache.build
fi > "$log" 2>&1 || { tail -30 "$log"; echo "cache: the build failed (the whole log: $log)"; exit 1; }
key=$(inputs_key)
echo "$key" > $tmp/build.key
rm -rf $out; mv $tmp $out; rm -f "$log"
echo "cache: built in $(( $(date +%s) - t )) s"
