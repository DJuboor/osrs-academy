#!/usr/bin/env bash
# On the test host, sent over ssh by host-copy.sh: makes <root>/compile/<name> the tree of a commit that the checkout has
# pushed to <root>/repo.git, laid out as the repo, so the tests' relative paths hold.
# usage: host-tree.sh <root> <name> <commit> <build> <sum of the game cache>
# A file already as the commit has it keeps the time it was built at and a changed one takes now, so Maven compiles
# exactly what changed. A Java file or test resource gone takes its built copy with it (Kotlin's incremental build drops
# its own), so no class of a deleted file is loaded. Exits 9 when no copy here has that game cache.
set -euo pipefail
root=$1 name=$2 commit=$3 build=$4 sum=$5
mkdir -p "$root/compile/$name/server/data/academy"; cd "$root/compile/$name"
export GIT_DIR=$root/repo.git GIT_WORK_TREE=$PWD GIT_INDEX_FILE=$PWD/.index
rm -f .index
# what the tests read: the server, deploy/host/health.sh (HealthTest), the client's sources (MakeXVarpsTest), the wiki's
# guides (QuestHelperTest) and the bot API docs' example calls (PlayerMcpTest)
git ls-tree -rz "$commit" -- server deploy client/src/main/java wiki/pages web/api-examples.json \
  | grep -zvP '\tserver/tools/cache/(base|models)/' | git update-index -z --index-info
git update-index -q --refresh > /dev/null || true
# what the commit has not, but the build's output, the game cache and what the tests write
keep=(/server/target /server/tools/cache/target '/server/data/cache*' /server/data/players /server/data/logs /server/data/academy/quest-helper /server/data/academy/build.txt)
git ls-files -oz "${keep[@]/#/--exclude=}" -- server deploy client/src/main/java wiki/pages web | while IFS= read -rd '' f; do
  case "$f" in
    server/src/test/resources/*) rm -f "server/target/test-classes/${f#server/src/test/resources/}" ;;
    server/src/*.java)
      out=server/target/classes; case "$f" in server/src/test/*) out=server/target/test-classes ;; esac
      pkg=$(sed -n 's/^package \([A-Za-z0-9_.]*\).*/\1/p' "$f" | head -1 | tr . /); n=$(basename "$f" .java)
      rm -f "$out/$pkg/$n.class" "$out/$pkg/$n\$"*.class ;;
  esac
  rm -f "$f"
done
git diff-files -z --name-only | git checkout-index -fz --stdin
echo "$build" > server/data/academy/build.txt   # /health's build: an RL run's manifest records its worlds'
git for-each-ref --sort=-creatordate --format='%(refname)' refs/tests | tail -n +40 | while read -r ref; do git update-ref -d "$ref"; done
# the game cache, no commit's: this copy's own, or another's with the same contents. A copy's is summed once; the sum lies
# in its folder, so the next sync takes it away
cache=server/data/cache; mark=$cache/contents.sum
[ ! -d $cache ] || [ -f $mark ] || (cd $cache && find . -name 'main_file_cache.*' | LC_ALL=C sort | xargs sha1sum | sha1sum | cut -c1-40) > $mark
for from in . ../*; do
  [ "$(cat "$from/$mark" 2>/dev/null)" = "$sum" ] || continue
  [ "$from" = . ] || { rm -rf $cache.new; cp -a "$from/$cache" $cache.new; rm -rf $cache; mv $cache.new $cache; }
  exit 0
done
exit 9
