#!/usr/bin/env bash
# The browser client for a public host (config.yaml's web.play): built from this commit unless the host has it,
# and laid out as the TLS proxy serves it at play.<domain> (deploy/config.py caddyfile): the page and its config.json, and the
# build's own files under its name, each with a compressed copy. place.sh [--local OUT]: into the folder OUT instead.
set -euo pipefail
cd "$(dirname "$0")/.."
cfg() { uv run -q --script ../deploy/config.py "$@"; }
out=target/play; [ "${1:-}" != --local ] || out=$2
build=$(git log -1 --format=%h -- . ../client ../server/tools/cache)
made="$build $(cfg get login_modulus)" # a page with another host's login key signs nobody in
if [ "$(cat target/site/build.txt 2>/dev/null)" != "$made" ]; then
  on=$(cfg get build_host) # the machine that builds the images builds this too; here when it can't
  { [ -n "$on" ] && [ "$on" != local ] && scripts/build-on.sh "$on"; } || scripts/build.sh FULL
  echo "$made" > target/site/build.txt
fi
rm -rf "$out" && mkdir -p "$out/$build"
for f in client.wasm client.wasm-runtime.js files.pack cache.json; do cp "target/site/$f" "$out/$build/"; done
cp page/*.js "$out/$build/"
uv run -q --no-project --with brotli==1.1.0 python - "$out/$build" <<'P'
import brotli, gzip, pathlib, sys
for f in list(pathlib.Path(sys.argv[1]).iterdir()):
    d = f.read_bytes()
    f.with_name(f.name + ".br").write_bytes(brotli.compress(d, quality=11, lgwin=24))
    f.with_name(f.name + ".gz").write_bytes(gzip.compress(d, 9))
P
cp -R target/site/cache "$out/cache"   # the game's cache, its pieces named by what is in them: shared by the builds
name=$(cfg get brand | sed -e 's/&/\&amp;/g' -e 's/</\&lt;/g' -e 's/[\\&|]/\\&/g') # the server's own, in the page's title
sed -e "s:src=\":src=\"$build/:" -e "s|<title>.*</title>|<title>$name</title>|" page/index.html > "$out/index.html"
cfg web-client > "$out/config.json"
[ "${1:-}" != --local ] || exit 0
[ -n "$(cfg get web_play)" ] || { echo "the browser client is off here: config.yaml's web.play, on a host with a domain"; exit 1; }
host=$(cfg get host) data=$(cfg get data_dir)
# the build's files first, then the page that names them; of the builds there the three newest stay
if [ "$host" = local ]; then to="${data/#\~/$HOME}/web/play"; on() { bash -c "$1"; }; mkdir -p "$to"
else to="$host:${data#\~/}/web/play"; on() { ssh "$host" "$1"; }; on "mkdir -p $data/web/play"; fi
rsync -a --ignore-existing "$out/cache" "$to/"
rsync -a "$out/$build" "$to/"
rsync -a "$out/config.json" "$out/index.html" "$to/"
on "cd $data/web/play && touch $build && ls -1dt */ | grep -v '^cache/' | tail -n +4 | xargs rm -rf; cd cache && ls | grep -v -F -f <(grep -ohE '[0-9a-f]+[.](idx|bin)' ../*/cache.json) | xargs rm -f"
# a page short of a file still plays, slowly: it asks the game's own connection for everything, so that is a failure here
on "cd $data/web/play/cache && grep -ohE '[0-9a-f]+[.](idx|bin)' ../$build/cache.json | xargs ls >/dev/null"
echo "the browser client $build is at https://play.$(cfg get domain)/"
