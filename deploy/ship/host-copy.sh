#!/usr/bin/env bash
# This checkout as it stands, uncommitted and new files too, as <root>/compile/<checkout name>/ on the test host: for
# host-test.sh and host-compile.sh, run from the checkout root. usage: host-copy.sh <host> <root>
# One commit holds it, pushed to the host's repo.git, so only what the host lacks crosses the network (rsync sent the
# names of 25,000 files each time to find a handful); host-tree.sh lays it out there. The game cache is built here first
# when stale and goes only when no copy on the host has this tree's.
set -euo pipefail
S=$1 R=$2 name=$(basename "$PWD"); r=${R#\~/}   # git's and rsync's remote paths: relative to the home directory
server/tools/cache/build.sh
sum=$(cd server/data/cache && find . -name 'main_file_cache.*' | LC_ALL=C sort | xargs shasum | shasum | cut -c1-40)
index=$(mktemp); trap 'rm -f "$index"' EXIT
cp "$(git rev-parse --git-path index)" "$index"
GIT_INDEX_FILE=$index git add -A -- server deploy client/src/main/java wiki/pages web/api-examples.json
tree=$(GIT_INDEX_FILE=$index git write-tree)
commit=$(git rev-parse HEAD); build=$(git rev-parse --short HEAD)
git diff --quiet HEAD "$tree" -- server || build=$build-dirty
[ "$tree" = "$(git rev-parse 'HEAD^{tree}')" ] || commit=$(git commit-tree "$tree" -p HEAD -m "$build")
push() { git push -q "$S:$r/repo.git" "$commit:refs/tests/$commit"; }
if ! push 2>/dev/null; then   # a new host: the public repository comes over its own line first
  url=$(git remote get-url origin | sed -E 's#^git@([^:]+):#https://\1/#; s#^ssh://git@([^/]+)/#https://\1/#')
  ssh "$S" "mkdir -p $R && { [ -d $R/repo.git ] || git init -q --bare $R/repo.git; } && git -C $R/repo.git fetch -q '$url' '+refs/heads/*:refs/heads/*'" || true
  push
fi
ssh "$S" "bash -s -- $R $name $commit $build $sum" < deploy/ship/host-tree.sh || {
  [ $? = 9 ] || exit 2
  rsync -az --delete server/data/cache/ "$S:$r/compile/$name/server/data/cache/"
}
