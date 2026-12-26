#!/usr/bin/env bash
# Put main live on the public host: `just ship "<what shipped>" [--client-required] [--force]`; `just ship --dev` puts
# this tree's commit on the dev worlds only; `just ship --help` prints this and the plan, and ships nothing.
#   the config: RA_CONFIG, else config.aws.yaml (the public host's), else config.yaml; --dev: RA_CONFIG, else config.yaml.
#     Both git-ignored: this tree's, else the main checkout's (config.py which).
#   a public ship builds main's commit in its own tree, .worktrees/aws (made the first time), so a dirty checkout or
#     another config's client/target never goes into it: the build boots on the dev world first and its log is read
#     (bootcheck.sh), then the players' worlds and the services run the same build. A config of dev worlds only (the home
#     one) has no public ship: --dev.
# Merge before shipping; the gate (`just test`) should be green. Pushes main when the repository has a remote.
# Before any world restarts, the Bench's fights are checked alike in the kernel and on the engine (deploy/ship/parity.sh)
#   when the commits shipped touch research/rl/kernel, server/src/main/platform/rl or the grader (rs_rl confirm, grade).
# A ship does only what the commits since what runs need: a world restarts only when what it runs moved since its build
#   (deploy/stack.sh moved: the server, its data and cache, the deploy files of its image and host, its configuration),
#   the dev world first and its boot read; the client is built, notarized, released and placed only when client/ or the
#   game cache (server/tools/cache) moved since the last shipped client; the services rebuild only what moved (stack.sh up services). WORLDS=1 restarts every
#   world and CLIENT=1 ships the client all the same; PARITY=0 skips the kernel and engine check. BEHIND=1 ships a main that
#   lacks what was merged on GitHub meanwhile, so a tested batch never waits for it: the next ship has both and pushes both.
# A research image (rl, agents) whose folder moved since deploy/published.json's pin is published from main first and
#   its pin committed (config.py stale; deploy/publish.sh), so the services never run an older fight.json or model.
# --prepare: what a ship of main makes from the commit alone, made ahead and touching no world: the server's and the
#   services' images, the signed and notarized client, the browser client and the Bench's check, side by side. `just ship` finds each by what it
#   was made from and checks it; what is missing, half made or of other content it makes itself, as without a preparation. Nothing is
#   released, placed, pushed to main or posted. One ship or preparation at a time (the lock in the repository's .git).
# --client-required: the worlds refuse the clients shipped before this one at login (platform.live.ClientJar); a
# refused client fetches this one, starts it and logs back in by itself (the client's AcademyUpdate). --force: ship even with commits since the last ship that this checkout's git
# identity neither wrote nor committed.
# A world with a relay (<world>/relay on its host) has no countdown and no restart: its players go to the next server as
#   they play (stack.sh handover). One whose move fails stays on its old server with everyone on it, and the ship ends
#   there, saying so. --relay: a world that restarts in this ship and has none is fitted with one (stack.sh relay), after
#   the countdown, in place of its standby's go: the last restart it needs (WORLDS=1 for a world that did not move).
# NOTES="<a line a bullet>": what players will notice, posted to Discord's #updates once all of it is live, under the
#   ship's version (deploy/host/discord.py: headline, sections, picture; NOTES_PING=1 tells the Update pings role). The ship summary is the default.
set -euo pipefail
cd "$(dirname "$0")/../.."
line=""; required=false; force=false; dev=false; help=false; relay=false; prepare=false
usage='usage: just ship "<what changed>" [--client-required] [--force] [--relay]   main on the public host
       just ship --prepare                                     what the next ship of main needs, made ahead
       just ship --dev [--relay]                               this tree'"'"'s commit on the dev world only
       just ship --help                                        the plan, nothing shipped'
[ $# -gt 0 ] || { echo "$usage"; exit 2; }   # bare: never a ship
for a in "$@"; do case "$a" in
  --client-required) required=true ;; --force) force=true ;; --dev) dev=true ;; --relay) relay=true ;; --prepare) prepare=true ;; -h|--help) help=true ;;
  -*) echo "ship: unknown flag $a$(python3 deploy/near.py "$a" --dev --client-required --force --relay --prepare --help)"; echo "$usage"; exit 2 ;;
  *) [ -z "$line" ] || { echo "ship: one line, quoted: what shipped"; exit 2; }; line=$a ;;
esac; done
cfg() { uv run -q --script deploy/config.py "$@"; }
if [ -z "${RA_CONFIG:-}" ]; then
  if [ "$dev" = true ]; then RA_CONFIG=$(cfg which dev) || exit 1
  else RA_CONFIG=$(cfg which public 2>/dev/null || cfg which dev) || exit 1; fi
fi
RA_CONFIG=$(cd "$(dirname "$RA_CONFIG")" && pwd)/$(basename "$RA_CONFIG"); export RA_CONFIG
host=$(cfg get host); data=$(cfg get data_dir)
devs=$(cfg get dev_worlds); players=$(cfg get player_worlds)
if [ "$dev" = true ]; then ref=HEAD tree=$PWD
else ref=main tree=$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")/.worktrees/aws; fi
# one at a time: ships and preparations share the public tree and its client/target; one that waited takes main as it is then
if [ "$dev$help" = falsefalse ] && [ -z "${SHIP_LOCKED:-}" ]; then
  lock=$(git rev-parse --path-format=absolute --git-common-dir)/ship.lock; export SHIP_LOCKED=1
  # (flock -o: a shared ssh connection that outlives the ship must not keep the lock)
  if [ -x /usr/bin/lockf ]; then try="/usr/bin/lockf -s -k -t 0" hold="/usr/bin/lockf -k"; else try="flock -n" hold="flock -o"; fi
  $try "$lock" true || echo "ship: another ship or preparation is under way: waiting for it"
  exec $hold "$lock" "$PWD/deploy/ship/ship.sh" "$@"
fi
# the commit, fixed at the start: the dev world, the players' worlds and the services run the image the dev world booted
export SHA=${SHA:-$(git rev-parse --short "$ref")}   # the outer run's, in the public tree
# one ssh connection a host, shared by the ship's calls (as deploy/stack.sh's)
mux="-o ControlMaster=auto -o ControlPath=$HOME/.ssh/cm-academy-%C -o ControlPersist=60"
on_at() { if [ "$1" = local ]; then bash -c "$2"; else ssh $mux -o ConnectTimeout=15 -o ConnectionAttempts=6 "$1" "$2"; fi; }   # a command on a host
on() { on_at "$host" "$1"; }   # on config's host: the services' and the deploy history's
# every commit from the last ship to [ref] is this checkout's identity's (author and committer), so a commit someone else
# pushed or merged (a maintainer's, a leaked app key) never reaches this machine's deploy scripts, the worlds or the
# players' clients unread: all of it runs
authors() {
  local prev me others
  prev=$(on "tail -n 1 $data/ships.jsonl 2>/dev/null || true" < /dev/null) || { echo "ship: $host's deploy history cannot be read: nothing shipped"; exit 1; }
  prev=$(printf '%s' "$prev" | python3 -c 'import json, sys; print(json.loads(sys.stdin.read() or "{}").get("sha", ""))' || true)
  if [ -z "$prev" ] || ! git cat-file -e "$prev^{commit}" 2>/dev/null; then echo "ship: the last ship's commit (${prev:-none}) is not here: authors not checked"; return 0; fi
  me=$(git config user.email)
  others=$(git log --format='%h %ae %ce %s' "$prev..$1" | awk -v me="$me" '$2 != me || $3 != me')
  [ -n "$others" ] || return 0
  echo "ship: commits since the last ship ($prev) not written and committed by $me:"; echo "$others"
  if [ "$force" = true ]; then echo "ship: --force: shipping them"; else echo "ship: read them (git diff $prev..$1), then ship with --force"; exit 1; fi
}
# what this ship does, from what runs: the deploy history's last line (its commit, the client the worlds serve) and the
# build each world runs (stack.sh moved, the worlds asked at once). Sets last, lastclient, why_client (empty: the client
# stays), go_devs and go_players (the worlds that restart), moved (why), still and since (the worlds that stay, on what)
decide() {
  local shipped w m d
  shipped=$(on "tail -n 1 $data/ships.jsonl 2>/dev/null" < /dev/null || true)
  field() { printf '%s' "$shipped" | python3 -c 'import json, sys; print(json.loads(sys.stdin.read() or "{}").get(sys.argv[1], ""))' "$1" 2>/dev/null || true; }
  last=$(field sha); lastclient=$(field client)
  if [ -n "${CLIENT:-}" ]; then why_client="asked for (CLIENT=1)"
  elif [ -z "$lastclient" ] || ! git cat-file -e "$lastclient^{commit}" 2>/dev/null; then why_client="no shipped client here (${lastclient:-none})"
  else why_client=$(git diff --name-only "$lastclient" "$SHA" -- client server/tools/cache | sed -n 1p || true); fi
  cache_moved=$(git diff --name-only "$lastclient" "$SHA" -- server/tools/cache 2>/dev/null | sed -n 1p || true)
  d=$(mktemp -d)
  for w in $devs $players; do deploy/stack.sh moved "$w" > "$d/$w" & done; wait
  go_devs="" go_players="" moved="" still="" since="" whys=""
  for w in $devs $players; do
    m=$(cat "$d/$w"); [ -n "$m" ] || m="- it did not answer"
    why=${m#* }; [ "$why" != "$m" ] || why=""
    [ -z "${WORLDS:-}" ] || why="asked for (WORLDS=1)"
    if [ -z "$why" ]; then still="$still $w"; [[ " $since " == *" $m "* ]] || since="$since $m"
    else moved="$moved${moved:+; }$w: $why"; [[ "$whys" == *"|$why|"* ]] || whys="$whys|$why|"
      if [[ " $devs " == *" $w "* ]]; then go_devs="$go_devs $w"; else go_players="$go_players $w"; fi; fi
  done
  [[ "$whys" == *"||"* ]] || [ -z "$whys" ] || moved=${whys//|/}   # one reason for every world: said once
  rm -rf "$d"; go_devs=${go_devs# } go_players=${go_players# } still=${still# } since=${since# }
  find_relays $go_devs $go_players
}
# the worlds of <world...> with a relay (deploy/stack.sh relay), into relays; with --relay the others, to be fitted, into fits
relays=" " fits=" "
find_relays() {
  local w r
  for w in "$@"; do
    # a host that does not say is no world without a relay: that one would be counted down and restarted
    r=$(on_at "$(cfg host "$w")" "cat $data/$w/relay 2>/dev/null || true" < /dev/null) || { echo "ship: $w's host does not say whether it has a relay: nothing shipped"; exit 1; }
    if [ -n "$r" ]; then relays="$relays$w "
    elif [ "$relay" = true ]; then fits="$fits$w "; fi
  done
}
plan() {
  local w plain="" moves=""
  for w in ${go_players:-}; do if [[ "$relays" == *" $w "* ]]; then moves="$moves $w"; else plain="$plain $w"; fi; done
  plain=${plain# }
  if [ "$dev" = true ]; then echo "ship --dev: $SHA (this tree's HEAD) on $devs, nothing else; config $RA_CONFIG, host $host"
  elif [ -z "$players" ]; then echo "ship: $RA_CONFIG has dev worlds only: just ship --dev"
  else echo "ship: main $SHA, built in $tree, with config $RA_CONFIG (host $host)"
    if [ -n "$go_devs$go_players" ]; then
      if [ -z "$plain" ] && [ -n "$moves" ]; then echo "  worlds: boots ${go_devs:-no dev world} first; moved: $moved"
      else echo "  worlds: boots ${go_devs:-no dev world} first, then restarts ${plain:-no other world} onto standbys started beside them (players get a 2:00 update timer, held up to 5:00 for the boss fights, floors and rounds under way); moved: $moved"; fi
      [ -z "$moves" ] || echo "  worlds:$moves: the players go to the next server as they play, no countdown and no restart; one whose move fails stays as it is and ends the ship"
      [ "$fits" = " " ] || echo "  relay: fitted to$fits as they restart, plainly and for the last time"
      registry=$(cfg get registry); [ -z "$registry" ] || echo "  images built on $(cfg get build_host) for $host and pulled from $registry"; fi
    if [ -z "$still" ]; then :; elif [ -n "$go_devs$go_players" ]; then echo "  worlds: $still unchanged since $since, not restarted"
    else echo "  worlds: unchanged since $since, not restarted"; fi
    if [ -n "$why_client" ]; then echo "  client: built from $SHA (moved: $why_client), signed, notarized, released and placed for the worlds$([ "$required" = true ] && echo ', older clients refused at login')"
    else echo "  client: unchanged since $lastclient, not rebuilt; the worlds keep serving it$([ "$required" = true ] && echo ', the clients shipped before it refused at login')"; fi
    for n in rl agents; do why=$(cfg stale "$n" main); [ -z "$why" ] || echo "  images: $n published from main first and its pin committed ($why)"; done
    echo "  services: those whose images moved rebuilt and restarted (stack.sh up services says which); pushes main"; fi
}
if [ "$help" = true ]; then sed -n '2,32p' "$0" | sed 's/^# \{0,1\}//'; echo; [ "$dev" = true ] || [ -z "$players" ] || decide; plan; exit 0; fi
# a world onto this build: `standby <world>` starts its next server beside it (deploy/stack.sh standby: the static part of a
# boot, held), one world after another so each sees the memory the last took; `restart <world> [wait command...]`, once the
# wait has run (the update's countdown: the world saved), sets the standby going in the old server's place (stack.sh go),
# so its players wait for the live part of a boot only. With no standby (no memory for a second server, a world from before
# the net container) or one that fails, a plain restart as before
standbys=" "
standby() {
  [[ "$fits" != *" $1 "* ]] || return 0   # its relay's fitting is a plain restart
  if deploy/stack.sh standby "$1"; then standbys="$standbys$1 "
  elif [[ "$relays" != *" $1 "* ]]; then echo "$1 restarts plainly"; fi
}
# a world with a relay onto this build: its players to its standby (deploy/stack.sh handover); false when it stays on its old one
handover() {
  if [[ "$standbys" == *" $1 "* ]] && STANDBY_WAIT=600 deploy/stack.sh handover "$1"; then return 0; fi
  echo "ship: $1 is NOT on $SHA: its server was not touched, or runs on with its players (above)"; return 1
}
# A world whose players count down waits at most 30 s more for its standby to hold (a plain restart takes about that); one
# with nobody counting down (a dev world, a world of bots and AIs) runs on until its standby holds, however long that is
counting=""
restart() {
  local w=$1 wait=600; shift
  [[ "$relays" != *" $w "* ]] || { handover "$w"; return; }
  "$@"
  [[ "$fits" != *" $w "* ]] || { deploy/stack.sh relay "$w"; return; }
  [[ " $counting " != *" $w:"* ]] || wait=30
  if [[ "$standbys" == *" $w "* ]] && STANDBY_WAIT=$wait deploy/stack.sh go "$w"; then return 0; fi
  deploy/stack.sh up "$w"
}
if [ "$dev" = true ]; then
  [ -n "$devs" ] || { echo "ship --dev: $RA_CONFIG names no dev world (fixtures on, as dev)"; exit 1; }
  find_relays $devs
  plan
  # nobody waits on a dev world's countdown: its standby is waited for as long as its boot takes
  for w in $devs; do standby "$w"; restart "$w"; deploy/ship/bootcheck.sh "$w"; done
  echo "shipped $SHA to $devs${line:+: $line}"; exit 0
fi
[ -n "$line" ] || [ "$prepare" = true ] || { echo "ship: one line: what shipped (just ship \"...\"; --help)"; exit 2; }
[ -n "$players" ] || { echo "ship: $RA_CONFIG has dev worlds only: just ship --dev"; exit 1; }
# the public ship runs from its own tree at main's commit: this script re-run there
if [ "$(pwd -P)" != "$(cd "$tree" 2>/dev/null && pwd -P)" ]; then
  # what was merged on GitHub (a maintainer's merge) first: main fast-forwarded to origin's, once its authors are checked:
  # the scripts run from here on are its own
  if [ "$prepare" = false ] && git remote get-url origin >/dev/null 2>&1 && git fetch -q origin main && ! git merge-base --is-ancestor origin/main main; then
    if [ "${BEHIND:-}" = 1 ]; then
      echo "ship: BEHIND=1: main as it is; GitHub's main ($(git rev-parse --short origin/main)) goes with the next ship, which pushes both"
    else
      authors origin/main
      if git merge-base --is-ancestor main origin/main && [ "$(git symbolic-ref -q --short HEAD)" = main ] && [ -z "$(git status --porcelain --untracked-files=no)" ]; then
        git merge -q --ff-only origin/main && echo "ship: main fast-forwarded to GitHub's ($(git rev-parse --short main))"
      else echo "ship: GitHub's main has commits this main lacks: merge origin/main into main here first (BEHIND=1 ships main without them)"; exit 1; fi
    fi
  fi
  authors main
  # a research image behind main's folder is published from main and pinned first: the ship then runs main with that pin
  for n in rl agents; do
    why=$(cfg stale "$n" main); [ -n "$why" ] || continue
    [ "$prepare" = false ] || { echo "ship: the $n image is behind main ($why): the ship pins it in a commit of its own, so nothing made now would be its: just research publish $n and commit deploy/published.json first"; exit 1; }
    [ "$(git rev-parse HEAD)" = "$(git rev-parse main)" ] || { echo "ship: the $n image is behind main ($why): ship from main's checkout, which publishes it"; exit 1; }
    echo "ship: the $n image is behind main ($why): publishing it"
    deploy/publish.sh "$n"
    git commit -q -m "Pin the $n image" -- deploy/published.json
  done
  SHA=$(git rev-parse --short main)
  [ -d "$tree" ] || git worktree add -q --detach "$tree" "$SHA"
  [ -z "$(git -C "$tree" status --porcelain --untracked-files=no)" ] || { echo "ship: $tree has uncommitted changes: commit or drop them there"; exit 1; }
  git -C "$tree" checkout -q --detach "$SHA"
  exec "$tree/deploy/ship/ship.sh" "$@"
fi
decide; plan
cfg login-key-check || { echo "ship: set login_modulus (the worlds' login key) before shipping clients for a public host"; exit 1; }
# the key the client jar is signed with (friends' clients stage only a jar it signed: the client's AcademyUpdate); checked
# before anything restarts, when the client ships
if [ -n "$why_client" ]; then
  signkey=$(cfg get client_signing_key); signkey="${signkey/#\~/$HOME}"
  [ -f "$signkey" ] || { echo "ship: no client signing key at $signkey: just client signing-key (deploy/README.md, Players' client)"; exit 1; }
fi
. deploy/ship/parity-paths.sh
# this commit's client jar in client/target, built unless the one there is it
jar=client/target/client-1.0.0.jar
make_jar() {
  # with a Developer ID named (mac_sign_id) the jar's Mac libraries are signed in the build, which Apple's notary asks of the
  # Mac app; a jar built without them is built again
  sid=$(cfg get mac_sign_id)
  natives_signed() {
    local d r; d=$(mktemp -d)
    unzip -qo "$jar" natives/macosx-universal/libjogl_desktop.dylib -d "$d" 2>/dev/null \
      && codesign -dv "$d/natives/macosx-universal/libjogl_desktop.dylib" 2>&1 | grep 'TeamIdentifier=[A-Z0-9]' >/dev/null; r=$?   # (read to its end: grep -q ends codesign with a broken pipe, and a signed jar was built and notarized again)
    rm -rf "$d"; return $r
  }
  built=$(unzip -p "$jar" academy-build.txt 2>/dev/null | tr -d '[:space:]' || true)
  if [ -z "$built" ] || [[ $built == *-dirty ]] || ! git diff --quiet "$built" HEAD -- client server/tools/cache 2>/dev/null \
    || ! unzip -p "$jar" academy-stamp.txt >/dev/null 2>&1 || { [ -n "$sid" ] && ! natives_signed; }; then
    MAC_SIGN_ID="$sid" just client build >/dev/null
  fi
}
# client/target/friends/made: what the zips there were made from (their configuration), then the sums of the jar and each
# zip. friends-zips empties the folder first, so zips half made or not notarized have none
zips_key() { { cfg friends; cfg get brand; cfg get brand_file; cfg get client_icon; echo "$sid"; git rev-parse HEAD:client; } | shasum | cut -c1-40; }
zips_ready() {
  local m=client/target/friends/made
  [ -s $m ] && [ "$(sed -n 1p $m)" = "$(zips_key)" ] && [ "$(grep -c '\.zip$' $m)" = "$(ls client/target/friends/*.zip | wc -l | tr -d ' ')" ] \
    && sed 1d $m | shasum -a 256 -c --status -
}
make_zips() {
  # the friends' zips around that same jar (client/justfile friends-zips; the JREs cached in client/target/jre), beside it
  # on each world for GET /api/client/download/windows and /mac, each with its sha256 (<zip>.sha256) the download page shows;
  # a failed zip never stops the ship
  # the Mac app signed and notarized by Apple where config names the Developer ID (mac_sign_id), so it opens with no
  # Gatekeeper warning; where that fails (Apple slow or refusing), the zips are made unsigned and the ship goes on
  # those a preparation made and signed for this same jar and configuration are taken as they are, each file's sum checked
  if zips_ready; then echo "the players' zips as prepared, the Mac app signed and notarized"
  elif [ -n "$sid" ] && MAC_SIGN_ID="$sid" just client friends-zips >/dev/null; then
    { zips_key; shasum -a 256 "$jar" client/target/friends/*.zip; } > client/target/friends/made.new && mv client/target/friends/made.new client/target/friends/made
    echo "the Mac app signed and notarized"
  else
    [ -z "$sid" ] || echo "the Mac app was NOT notarized: its zip is unsigned this ship"
    just client friends-zips >/dev/null || echo "the friends' zips were not made: just client friends-bundle"
  fi
}
authors "$SHA"
if [ "$prepare" = true ]; then
  parts="" bad="" logs=${TMPDIR:-/tmp}
  part() { local n=$1; shift; ( "$@" ) > "$logs/prepare-$n-$SHA.log" 2>&1 & parts="$parts $n:$!"; echo "ship: preparing $n ($logs/prepare-$n-$SHA.log)"; }
  images() { [ -z "$go_devs$go_players" ] || deploy/stack.sh build; deploy/stack.sh images services ahead; }
  clients() {   # (ifs, so that a failed build ends it)
    if [ -n "$why_client" ]; then make_jar; make_zips; [ -z "$sid" ] || zips_ready; fi
    if [ -n "$(cfg get web_play)" ]; then webclient/scripts/place.sh --local target/ahead; fi
  }
  server/tools/cache/build.sh   # every part reads it
  [ "${PARITY:-}" = 0 ] || [ -z "$last" ] || [ -z "$(parity_moved "$last" "$SHA")" ] || part parity deploy/ship/parity.sh --remembered
  part images images
  part clients clients
  for p in $parts; do if wait "${p#*:}"; then echo "ship: ${p%%:*} ready"; else bad="$bad ${p%%:*}"; tail -n 5 "$logs/prepare-${p%%:*}-$SHA.log"; fi; done
  [ -z "$bad" ] || { echo "ship: NOT ready:$bad (above); the ship makes or checks that itself"; exit 1; }
  echo "ship: $SHA is prepared; no world was touched"; exit 0
fi
# the Bench's fights alike in the kernel and on the engine (deploy/ship/parity.sh), before anything
# restarts, when the commits shipped touch either side or the grader (all of them when the last ship's is not here)
if [ "${PARITY:-}" = 0 ]; then echo "ship: PARITY=0: the kernel and engine check is skipped"
elif [ -z "$last" ] || ! git cat-file -e "$last^{commit}" 2>/dev/null || [ -n "$(parity_moved "$last" "$SHA")" ]; then
  deploy/ship/parity.sh --remembered || { echo "ship: the Bench's fights differ in the kernel and on the engine (deploy/ship/parity.sh): fix them first"; exit 1; }
fi
for w in $go_devs; do standby "$w"; restart "$w"; deploy/ship/bootcheck.sh "$w"; done
# the client friends' clients update to (GET /api/client/ on each world: platform.live.ClientJar): this commit's client jar,
# built unless the one in client/target already has this commit's client, in every world's data/academy/client/; and this
# ship's line in the deploy history (<data_dir>/ships.jsonl, copied beside each world's jar: What's new, the client's Updates list, --client-required),
# naming the client the worlds serve: this one, or the last shipped one when client/ did not move.
# Before the players' worlds restart, so they come back serving them; after them where the game cache moved too: a client that
# plays on through a move between servers has the old cache until it is replaced by one that starts on the new server.
client=$lastclient released=""
s=$data/client-ship   # each host's copy of the client's files, which its worlds and the proxy take theirs from
if [ -n "$why_client" ]; then
  make_jar
  client=$(unzip -p "$jar" academy-build.txt | tr -d '[:space:]')
  # signed, by the key whose public half the jar carries (else the clients it reaches could not take the next one): config's
  # client_update_key where it names one (academy-update-key-config.txt), else the committed academy-update-key.txt
  trusted=$(unzip -p "$jar" academy-update-key-config.txt 2>/dev/null | tr -d '[:space:]' || true)
  [ -n "$trusted" ] || trusted=$(unzip -p "$jar" academy-update-key.txt | tr -d '[:space:]')
  [ "$(openssl pkey -in "$signkey" -pubout -outform DER | openssl base64 -A)" = "$trusted" ] \
    || { echo "ship: the jar's update key is not $signkey's public half (client_update_key, else academy-update-key.txt)"; exit 1; }
  # client.jar.sig over the jar alone, for the clients before build stamps; client.jar.stamp.sig over "<stamp>:<sha256>",
  # the build's commit time with the jar's hash, which a client takes only when the stamp is newer than its own (AcademyUpdate.newer)
  sig=client/target/client.jar.sig stampsig=client/target/client.jar.stamp.sig
  openssl dgst -sha256 -sign "$signkey" "$jar" | openssl base64 -A > "$sig"
  printf '%s:%s' "$(unzip -p "$jar" academy-stamp.txt | tr -d '[:space:]')" "$(shasum -a 256 "$jar" | cut -d' ' -f1)" \
    | openssl dgst -sha256 -sign "$signkey" | openssl base64 -A > "$stampsig"
  make_zips
  zips=$(ls client/target/friends/*.zip 2>/dev/null || true)
  for z in $zips; do shasum -a 256 "$z" | cut -d' ' -f1 > "$z.sha256"; done
  # the build's files as the TLS proxy serves them (deploy/config.py caddyfile: https://<domain>/client/version.json and
  # /client/<build>/; laid out by client_files.py), and as the public repository's release client-<build> (config.py
  # releases_repo), which the website's downloads point at
  out=client/target/static
  rm -rf "$out"
  python3 deploy/client_files.py "$jar" "$sig" "$stampsig" "$line" "$out" $zips >/dev/null
  # a build's release takes this ship's files (a Mac app signed since, a jar re-signed), so it matches what the proxy serves;
  # a failed one never stops the ship: the proxy's copies are still served
  repo=$(cfg get releases_repo)
  if [ -n "$repo" ]; then
    if gh release view "client-$client" --repo "$repo" >/dev/null 2>&1; then
      if gh release upload "client-$client" "$out/$client"/* "$out/version.json" --repo "$repo" --clobber >/dev/null; then
        released=1; echo "release client-$client on $repo has this ship's files"
      else echo "the release client-$client on $repo kept its files: this ship's were NOT uploaded"; fi
    elif gh release create "client-$client" "$out/$client"/* "$out/version.json" --repo "$repo" \
        --title "Client $client" --notes "$line" --latest >/dev/null; then released=1; echo "release client-$client made on $repo"
    else echo "the release client-$client was NOT made on $repo: the website's downloads for this build will not resolve"; fi
  fi
  # each host takes the jar and the zips from that release itself, checked against their sha256 here, so they leave this
  # machine once; a file it cannot fetch (no release, GitHub down) is sent from here. The signatures and sums are sent.
  stage() {   # <host>
    local h=$1 f n url="https://github.com/$repo/releases/download/client-$client"
    on_at "$h" "rm -rf $s && mkdir -p $s"
    for f in "$sig" "$stampsig" $(ls client/target/friends/*.zip.sha256 2>/dev/null); do on_at "$h" "cat > $s/$(basename "$f")" < "$f"; done
    for f in "$out/$client"/*; do n=$(basename "$f")
      if [ -n "$released" ] && [ "$h" != local ] && on_at "$h" "cd $s && curl -fsSL --retry 2 -o $n.part $url/$n \
          && echo '$(shasum -a 256 "$f" | cut -d' ' -f1)  $n.part' | sha256sum -c --quiet - && mv $n.part $n" >/dev/null 2>&1; then continue; fi
      if [ "$h" = local ]; then cp "$f" "${s/#\~/$HOME}/$n"; else rsync -a "$f" "$h:${s#\~/}/$n"; fi
    done
  }
  hs=$( { for w in $(cfg get worlds); do cfg host "$w"; done; [ -z "$(cfg get domain)" ] || echo "$host"; } | sort -u)
  for h in $hs; do stage "$h"; done
fi
# a ship's version is its tag, v<n>, one past the last; the same commit shipped again keeps its own
lasttag=$(git tag --list 'v[0-9]*' --sort=-v:refname --no-contains "$SHA" | head -1)
version=$(git tag --list 'v[0-9]*' --points-at "$SHA" | head -1); version=${version:-v$((${lasttag#v} + 1))}
place_clients() {
LINE="$line" CLIENT="$client" REQUIRED="$required" VERSION="$version" NOTES="${NOTES:-}" python3 -c 'import datetime, json, os; print(json.dumps({"time": datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds"),
  "sha": os.environ["SHA"], "line": os.environ["LINE"], "client": os.environ["CLIENT"], "required": os.environ["REQUIRED"] == "true",
  "version": os.environ["VERSION"].lstrip("v"), "notes": os.environ["NOTES"].splitlines()}))' | on "cat >> $data/ships.jsonl"
for w in $(cfg get worlds); do
  wh=$(cfg host "$w") d=$data/$w/data/academy/client   # the world's own host (config.py host)
  on_at "$wh" "mkdir -p $d"
  [ -z "$why_client" ] || on_at "$wh" "cp $s/client.jar $d/client.jar.new && mv -f $d/client.jar.new $d/client.jar \
    && cp $s/client.jar.sig $s/client.jar.stamp.sig $d/ && { ! ls $s/*.zip >/dev/null 2>&1 || cp $s/*.zip $s/*.zip.sha256 $d/; }"
  if [ "$wh" = "$host" ]; then on "cp $data/ships.jsonl $d/ships.jsonl"
  else on "cat $data/ships.jsonl" | on_at "$wh" "cat > $d/ships.jsonl"; fi
done
if [ -n "$why_client" ]; then
  echo "client $client placed for the worlds' /api/client/$([ -n "$zips" ] && echo ' with the zips for friends')$([ "$required" = true ] && echo ', required: older clients are refused at login')"
  # and the same files where a `domain`'s TLS proxy serves them from its own disk, so a ship's updates (the clients'
  # update_url) and the website's downloads are sent by neither a world's JVM nor the website. The build's files first,
  # then the version that names them; of the builds there the three newest stay. Never stops the ship: without them a
  # client asks its world
  if [ -n "$(cfg get domain)" ]; then
    if on "t=$data/web/client; mkdir -p \$t/$client && cp $s/client.jar \$t/$client/ && { ! ls $s/*.zip >/dev/null 2>&1 || cp $s/*.zip \$t/$client/; }" \
        && on "cat > $data/web/client/version.json.new && mv -f $data/web/client/version.json.new $data/web/client/version.json" < "$out/version.json" \
        && on "cd $data/web/client && touch $client && ls -1dt */ | tail -n +4 | xargs rm -rf"; then echo "and for the proxy's /client/"
    else echo "the client's files were NOT placed for the proxy ($host:$data/web/client): clients update from their world"; fi
  fi
fi
# the browser client at play.<domain> (config.yaml's web.play), placed before the worlds restart as the desktop's jar is: a page
# someone plays in takes its new build as their world comes back (webclient/page/page.js academyAnew); it never stops the ship
[ -z "$(cfg get web_play)" ] || webclient/scripts/place.sh || echo "the browser client was NOT placed: just webclient place"
}
[ -n "$cache_moved" ] || place_clients
# the players' worlds that moved restart (plan said which stay)
beta_pid=""
# the wiki's image first: a guide that names what the game does not have fails its build, and a ship that stops there has touched no world
deploy/stack.sh images services || { echo "ship: the wiki's image does not build (above): no world was touched"; exit 1; }
if [ -n "$go_players" ]; then
# the host's monitor keeps quiet while the worlds restart (an hour at most), and speaks again when the ship ends, done or
# not: each restart flipped world.*, up.*, tick.* and load to ALERT and back, two emails a ship
QUIET="world. up. tick. load"
for c in $QUIET; do deploy/stack.sh status silence "$c" 1 >/dev/null 2>&1 || true; done
trap 'for c in $QUIET; do deploy/stack.sh status unsilence "$c" >/dev/null 2>&1 || true; done' EXIT
# real players on every restarting players' world get the engine's update timer and this ship's line at the same moment
# (platform.live.Update: "Update in 2:00: <line>", everyone saved at zero; else a world restarts
# with no warning); with none online (bots, residents and the arena's fighters don't count) its countdown is 0 and the
# world restarts at once, as does a world that does not answer
# (its token in data/lab: a world still on a build from before the rename, before it restarts on this one)
body=$(LINE="$line" python3 -c 'import json, os; print(json.dumps({"seconds": 120, "message": os.environ["LINE"]}))')
update() {   # <world> [curl args]: the world's /api/update, with its token
  local w=$1 port; shift; port=$(cfg env $w | sed -n 's/^AGENT_PORT=//p')
  on_at "$(cfg host $w)" "curl -s -m 10 $* -H \"X-Update-Token: \$(cat $data/$w/data/academy/update.token 2>/dev/null || cat $data/$w/data/lab/update.token 2>/dev/null)\" http://localhost:$port/api/update"
}
# the world with the fewest people first (a world that does not say counts as none): a player who can't go yet holds their own
# world's move, and with room for one second server at a time every world after it
people() {   # <world>
  on_at "$(cfg host "$1")" "curl -s -m 5 http://localhost:$(cfg env "$1" | sed -n 's/^AGENT_PORT=//p')/api/worlds" | python3 -c 'import json, sys; print(int(json.load(sys.stdin)["people"]))' 2>/dev/null || echo 0
}
go_players=$(for w in $go_players; do echo "$(people "$w") $w"; done | sort -s -n -k1,1 | cut -d' ' -f2 | paste -sd' ' -)
# each world's standby first, while its players play on: its static boot is done by the countdown's zero
for w in $go_players; do standby "$w"; done
counting=""; started=$SECONDS
for w in $go_players; do
  [[ "$relays" != *" $w "* ]] || continue   # nobody there waits on anything
  n=$(printf '%s' "$body" | update $w -X POST --data-binary @- | python3 -c 'import json, sys; print(int(json.load(sys.stdin).get("countdown", 0)))' 2>/dev/null || echo 0)
  if [ "$n" -gt 0 ]; then echo "$w: real players online; the update timer runs ${n}s"; counting="$counting $w:$n"; fi
done
# a countdown is held while real players finish the boss fights, dungeon floors and minigame rounds they are in, up to
# five minutes in all (platform.live.Update), so a counting world is asked every second until it has saved everyone and
# stopped, or stops answering; a world on a build without that answer gets its countdown and ten seconds, as before
saved() {   # <world>: back once the world has saved everyone and stopped (at once for a world with no countdown)
  local w=$1 n=0 c s said=""
  for c in $counting; do [ "${c%%:*}" != "$w" ] || n=${c#*:}; done
  [ "$n" -gt 0 ] || return 0
  while [ $((SECONDS - started)) -lt 360 ]; do
    s=$(update $w | python3 -c 'import json, sys; d = json.load(sys.stdin); print("saved" if d.get("saved") else d["remaining"] if "remaining" in d else "old")' 2>/dev/null || echo gone)
    case $s in
      saved) return 0 ;;
      gone) [ $((SECONDS - started)) -lt "$n" ] || return 0 ;;   # a dropped connection before its zero is asked again
      old) [ $((SECONDS - started)) -lt $((n + 10)) ] || return 0 ;;
      *) [ "$s" -le $((n - (SECONDS - started) + 5)) ] || [ -n "$said" ] || { said=1; echo "$w: the update waits for players inside a boss fight, floor or round (${s}s left)"; } ;;
    esac
    sleep 1
  done
}
# every players' world restarts on the build the dev world booted as soon as it has saved and stopped, never waiting out
# another world's countdown held for a boss fight: the first here, its boot then read; the others (among them the
# `beta` world, whose tests are pushed to it at the end: it holds no GitHub key, deploy/issues/tests.py push)
# in the background, waited on at the end, so no world's players wait out another's boot
primary=${go_players%% *} moving="" failed="" later=""
for w in ${go_players#"$primary"}; do
  # no room for its next server beside the others': it moves after them, when their old servers have given theirs back
  if [[ "$relays" == *" $w "* && "$standbys" != *" $w "* ]]; then later="$later $w"; echo "$w's players go to its next server once the other worlds' have"; continue; fi
  ( trap '' HUP; restart "$w" saved "$w" ) > "${TMPDIR:-/tmp}/ship-$w-$SHA.log" 2>&1 &
  [ "$w" != beta ] || beta_pid=$!
  if [[ "$relays" == *" $w "* ]]; then moving="$moving $w:$!"; echo "$w's players go to its next server on $SHA, in the background (${TMPDIR:-/tmp}/ship-$w-$SHA.log)"; continue; fi
  echo "$w restarts on $SHA once it has stopped, in the background (${TMPDIR:-/tmp}/ship-$w-$SHA.log)"
done
if [[ "$relays" == *" $primary "* ]]; then handover "$primary" || failed=" $primary"
else restart "$primary" saved "$primary"; fi
[ -n "$failed" ] || deploy/ship/bootcheck.sh "$primary"
# a world whose players did not move is on its old server: the ship ends here, and the next one takes it up again
for w in $moving; do wait "${w#*:}" || { failed="$failed ${w%%:*}"; tail -n 3 "${TMPDIR:-/tmp}/ship-${w%%:*}-$SHA.log"; }; done
for w in $later; do standby "$w"; handover "$w" || failed="$failed $w"; done
[ -z "$failed" ] || { echo "ship: NOT on $SHA:$failed. Their old servers run on with everyone on them; the services, the push and the notes wait for the next ship"; exit 1; }
fi
[ -z "$cache_moved" ] || place_clients
# a GPU host's seat and fight servers (services.yml seats, fight) run research/rl from the host's copy of this checkout:
# bring it to this commit first, or they start on the copy's older code (a seat server crash-looped on an
# rs_rl.seats without --game). rl_image's run the published image and need no copy.
[ "$host" = local ] || ! cfg services-env | grep -qE '^COMPOSE_PROFILES=(.*,)?(seats|fight)(,|$)' || just research rl push >/dev/null
deploy/stack.sh up services
if git remote get-url origin >/dev/null 2>&1; then
  before=$(git rev-parse -q --verify refs/remotes/origin/main || true)
  unpushed=""
  git push -q origin "$SHA:refs/heads/main" && echo "pushed main" || unpushed=" (NOT PUSHED: origin refused main, its reason is above; the worlds run it all the same)"
  # the push closed each issue a commit names with "fixes #n": a report or a Check among them comes back as `verify`, for Beta
  if [ -n "$before" ]; then python3 deploy/issues/tests.py shipped "$before" "$SHA" || echo "the shipped fixes were not relabelled: python3 deploy/issues/tests.py shipped $before $SHA"; fi
else echo "no remote: nothing pushed"; fi
git tag "$version" "$SHA" 2>/dev/null || true
changes=""
if [ -z "${unpushed-none}" ] && git push -q origin "$version"; then changes="https://github.com/$(git remote get-url origin | sed -E 's#^.*github.com[:/]##; s#\.git$##')/compare/${lasttag:-$version}...$version"; fi
if [[ " $players " == *" beta "* ]]; then
  # Beta answers /health before its tests endpoint does (a restarted Beta waited for first): the push is tried for up to
  # two minutes, not once
  pushed=""
  if [ -z "$beta_pid" ] || wait "$beta_pid"; then for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do python3 deploy/issues/tests.py push "$SHA" 2>/dev/null && { pushed=1; break; }; sleep 10; done; fi
  [ -n "$pushed" ] || echo "Beta's tests were not pushed: python3 deploy/issues/tests.py push $SHA"
fi
# merged workers' worktrees, branches and host copies go with the ship (76 once piled up)
deploy/worktrees.sh || true
echo "shipped $version, $SHA: $line${unpushed:-}"
# the players' notes, posted by the host (the bot's token is there only); a failure never fails the ship
printf '%s\n' "${NOTES:-$line}" | on "ACADEMY_REMOTE=$data timeout 120 python3 $data/builds/$SHA/deploy/host/discord.py update --version ${version#v}${changes:+ --changes $changes}${NOTES_PING:+ --ping}" \
  || echo "the notes were NOT posted to Discord" >&2
