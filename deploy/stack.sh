#!/usr/bin/env bash
# The worlds and services of config.yaml on its host (local, or an ssh host): `stack.sh <command> [target]`.
#   up [all|<world>|services]   build this commit if the host lacks it, then start every world and the services, or one
#   build                       this commit's image on the host, nothing started
#   images services             the wiki's image, if what it is made from moved: built (a guide the game disagrees with
#                               fails it) and fetched, nothing started: a ship asks for it before it touches a world.
#                               `images services ahead`: each of the services' images that moved, built, pushed and pulled,
#                               and named only when the services go up
#   down <all|<world>|services> stop them (their state stays)
#   standby <world>             a ship's warm standby: this commit's server started beside the running one, which it
#                               replaces at `go`: it does the static part of its boot and holds (platform.live.Standby)
#   go <world>                  once the running server has saved (the update's countdown): it is stopped and the standby
#                               goes on and binds the ports; fails, the standby removed, where `up <world>` is the way
#   relay <world>               fit the world's relay, once: it restarts plainly, behind platform.relay.Relay, which holds its
#                               players' connections from then on (world.relay.yml); again, it takes this commit's relay
#   handover <world>            a world with a relay: its players go from the running server to the standby as they play,
#                               then the old one stops; whatever fails, the old one runs on with everyone on it. Run
#                               again, it goes on with a move that this command was cut off from
#   moved <world>               the commit the world's server runs and, after it, why it would restart for this commit
#                               (a path that moved, its configuration); that commit alone when it runs this one's equal
#   status [silence <check> [hours]|unsilence <check>|test]   what runs, its ports and build, and the host's check (monitor.py)
#   logs <world|wiki|viewer|residents|copilot|model>   follow a log
#   secret <NAME>               print one of the host's secrets (the harness's operator token)
#   login-key                   make the worlds' own login key on the host if it has none (<data_dir>/login-rsa.pem) and
#                               print its public half, which goes into config.yaml as login_modulus
# A world runs this commit's build: the image academy:<sha>, built on the host from <data_dir>/builds/<sha> if missing; with
# config.yaml's `registry` no host builds: `build_host` builds each image once and pushes it, and the hosts pull it.
# Secrets are made once on the host in <data_dir>/secrets.env (0600) and never leave it except as this script reads
# the DB password to render a world's config. A world's state (players, the exchange, stats, logs, the owner's preset)
# stays in <data_dir>/<world>/ across builds. A world whose config names its own host (config.py host <world>) is built,
# started, watched and backed up there, with that host's own secrets.env; the services stay on config's host.
set -euo pipefail
cd "$(dirname "$0")/.."
cfg() { uv run -q --script deploy/config.py "$@"; }
cmd=${1:?up, build, down, status or logs}; target=${2:-all}
host=$(cfg get host); data=$(cfg get data_dir)
# on, put and sync act on $host: `at <host> <command...>` runs one of them, or a function using them, on another host
at() { local host=$1; shift; "$@"; }
# one ssh connection a host, shared by the command's many calls: a world's restart makes about twenty, and each new
# connection's handshake is half a second more of its players' wait
mux="-o ControlMaster=auto -o ControlPath=$HOME/.ssh/cm-academy-%C -o ControlPersist=60"
on() { if [ "$host" = local ]; then bash -c "$1"; else ssh $mux -o ConnectTimeout=15 -o ConnectionAttempts=6 "$host" "$1"; fi; }  # a command on the host: a dropped connect is retried (a timeout after the update timer left Express on its old build)
put() { if [ "$host" = local ]; then cat > "${1/#\~/$HOME}"; else ssh $mux "$host" "cat > $1"; fi; }  # stdin to a file there
sync() { local dst=${@: -1}; if [ "$host" = local ]; then rsync "${@:1:$#-1}" "${dst/#\~/$HOME}"; else rsync "${@:1:$#-1}" "$host:${dst#\~/}"; fi; }  # last arg: a path on the host
# a name the command does not know: `unknown <what was asked> <the usage> <the names it knows...>`, the nearest of them said
unknown() { local asked=$1 usage=$2; shift 2; echo "$cmd: no '$asked' here$(python3 deploy/near.py "$asked" "$@")"; echo "$usage"; exit 2; }
# the worlds the staff portal's Capacity page added on the host (<data_dir>/worlds.json, deploy/host/hostagent.py), copied
# beside the config, where config.py merges them: every command here, and the recipes after it, see them
wf=$(cfg worlds-file)
# (a ship restarts several worlds at once, each its own copy: a shared .part file was moved away under the others)
part=$(mktemp "$wf.XXXXXX")
if on "cat $data/worlds.json 2>/dev/null || true" > "$part" < /dev/null; then mv "$part" "$wf"; else rm -f "$part"; fi
worlds=$(cfg get worlds)

case "$cmd" in
  down) [[ " all services $worlds " == *" $target "* ]] || unknown "$target" "usage: just down all|services|<world>   (worlds: $worlds)" all services $worlds
        for w in $worlds services; do [ "$target" = all ] || [ "$target" = "$w" ] || continue
          if [ "$w" = services ]; then on "cd $data 2>/dev/null && ls -d builds/*/ >/dev/null 2>&1 && docker compose -p academy-services down" || true
          else at "$(cfg host "$w")" on "[ ! -d $data/$w ] || (cd $data/$w && COMPOSE_FILE=world.yml docker compose -p academy-$w down \$([ ! -s relay ] || echo --remove-orphans) && rm -f moving)"; fi; done; exit 0 ;;
  # the containers, then the host's check as a table (deploy/host/monitor.py, this tree's, run there; it changes nothing).
  # `status silence <check> [hours]` and `status unsilence <check>` keep a check's alerts quiet (24 hours unless said);
  # `status test` sends a test message through the alert channels the host was last given (just up)
  status) case "$target" in all|test|silence|unsilence) ;; *) unknown "$target" "usage: just status [test | silence <check> [hours] | unsilence <check>]" test silence unsilence ;; esac
          hs=$(cfg get hosts); for h in $hs; do [ "$hs" = "$h" ] || echo "== $h"
          case "$target" in
            test) at "$h" on "python3 - $data/monitor.json test" < deploy/host/monitor.py ;;
            silence|unsilence) at "$h" on "MONITOR_CONFIG=$(cfg monitor "$h" --table | base64 | tr -d '\n') python3 - - $target $(printf '%q ' "${@:3}")" < deploy/host/monitor.py ;;
            *) at "$h" on "docker ps --format '{{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}' | grep -E '^academy-' || echo 'nothing runs'" < /dev/null
               at "$h" on "MONITOR_CONFIG=$(cfg monitor "$h" --table | base64 | tr -d '\n') python3 - - table" < deploy/host/monitor.py ;;
          esac; done; exit 0 ;;
  logs) case "$target" in all) target=$(echo $worlds | cut -d' ' -f1) ;; esac
        services=$(awk '/^services:/{s=1;next} /^[a-z]/{s=0} s && /^  [a-z0-9]+:/{sub(":.*","");print $1}' deploy/docker/services.yml | tr '\n' ' ')
        [[ " $worlds $services " == *" $target "* ]] || unknown "$target" "usage: just logs <world>|<service>   (worlds: $worlds; services: $services)" $worlds $services
        if [[ " $worlds " == *" $target "* ]]; then at "$(cfg host "$target")" on "docker logs -f --tail 100 academy-$target-server-1"
        else on "docker logs -f --tail 100 academy-services-$target-1"; fi; exit 0 ;;
  secret) on "grep '^$target=' $data/secrets.env | cut -d= -f2-"; exit 0 ;;
  # The key a login's password is encrypted to (platform.accounts.LoginKey): 1024 bits, the size 530's login block has
  # room for. Made once on config's host and copied to any other machine that runs worlds, so a client hops between
  # them on one key; its private half never leaves the hosts.
  login-key) on "umask 077; mkdir -p $data; [ -s $data/login-rsa.pem ] || openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:1024 -out $data/login-rsa.pem 2>/dev/null"
    for h in $(cfg get hosts); do [ "$h" = "$host" ] || at "$h" on "test -s $data/login-rsa.pem" || on "cat $data/login-rsa.pem" | at "$h" on "umask 077; mkdir -p $data; cat > $data/login-rsa.pem"; done
    echo "login_modulus: \"$(on "openssl rsa -in $data/login-rsa.pem -noout -modulus" | cut -d= -f2)\"   # into config.yaml, then: just ship \"...\" (a client ship: older clients are told to restart)"
    exit 0 ;;
  images) [ "$target" = services ] || unknown "$target" "usage: stack.sh images services" services ;;
  up|build) [[ " all services $worlds " == *" $target "* ]] || unknown "$target" "usage: just up [all|services|<world>]   (worlds of config.yaml: $worlds)" all services $worlds ;;
  standby|go|relay|handover|moved) [[ " $worlds " == *" $target "* ]] || unknown "$target" "usage: stack.sh $cmd <world>   (worlds of config.yaml: $worlds)" $worlds ;;
  *) echo "stack.sh: no command '$cmd' (up, build, images, standby, go, relay, handover, moved, down, status, logs, secret, login-key)"; exit 1 ;;
esac
# (the Capacity page starts, stops and removes the worlds it added with world.yml alone: deploy/host/hostagent.py)
[ "$cmd" != relay ] || ! grep -qs "\"$target\"" "$wf" || { echo "relay: $target is one the staff portal added: it has no relay"; exit 1; }
sha=${SHA:-$(git rev-parse --short HEAD)}

# What a world runs from: the server (not its tests or the viewer's tool) with its data and cache, and the deploy files its
# image, its compose project and its host's cron lines are made from; and its configuration as a start renders it (its
# config file and environment, the wiki's address), whose sum each start leaves in
# <world>/world.sum. A world started before the sum was kept has none: its configuration is taken as unchanged.
world_paths=(server ':!server/src/test' ':!server/tools/viewer' deploy/docker ':!deploy/docker/services.yml' deploy/host)
world_sum() { { cfg conf "$1"; cfg env "$1"; cfg get wiki_url; } | shasum | cut -c1-16; }
moved_world() {
  local w=$1 host img s r f
  host=$(cfg host "$w")
  read -r img s <<<"$(on "echo \"\$(docker inspect -f '{{.Config.Image}}' academy-$w-server-1 2>/dev/null || echo -) \$(cat $data/$w/world.sum 2>/dev/null || echo -)\"" < /dev/null || true)"
  r=${img#academy:}
  if [ -z "$r" ] || [ "$r" = - ]; then echo "- no server runs"
  elif ! git cat-file -e "$r^{commit}" 2>/dev/null; then echo "$r its build is not a commit here"
  elif f=$(git diff --name-only "$r" "$sha" -- "${world_paths[@]}" | sed -n 1p) && [ -n "$f" ]; then echo "$r $f"
  elif [ -n "$s" ] && [ "$s" != - ] && [ "$s" != "$(world_sum "$w")" ]; then echo "$r its configuration"
  else echo "$r"; fi
}
[ "$cmd" != moved ] || { moved_world "$target"; exit 0; }

# a clone made in the home directory has data_dir's default name: the builds would be copied into the tree they come from
[ "$host" != local ] || [ "$(cd "${data/#\~/$HOME}" 2>/dev/null && pwd -P)" != "$(pwd -P)" ] || { echo "up: data_dir ($data) is this checkout: name another directory in config.yaml (data_dir: ~/rs-data)"; exit 1; }
git diff --quiet HEAD -- server deploy wiki web ||{ echo "up: commit first (a build is named by its commit)"; exit 1; }
# worlds other machines reach have the host's own login key, never 2009scape's published one (the world refuses that too)
[[ "$cmd" != up && "$cmd" != relay ]] || cfg login-key-check || exit 1
b=$data/builds/$sha

# this commit's tree on one host, under builds/<sha>: what its images are built from, and what a world's data and the
# services' compose files are taken from; of research/ only the released models' list, which the website's image carries.
# Its files are the commit's alone, from git: the host keeps a bare copy of the repository (<data_dir>/repo.git) that
# fetches origin over its own link, and this checkout pushes it only what origin lacks (a dev ship's unpushed branch,
# under refs/builds/), so a ship's tree crosses the network from here only as its new objects. The game cache is no
# commit's (built from its base, server/tools/cache, which stays here) and goes as before: built here, copied over the host's last one.
tree_here() {
  server/tools/cache/build.sh   # the game cache goes with the tree: built here from its base when this tree's is stale
  local repo=$data/repo.git full url
  full=$(git rev-parse "$sha^{commit}")
  url=$(git remote get-url origin 2>/dev/null | sed -E 's#^git@([^:]+):#https://\1/#; s#^ssh://git@([^/]+)/#https://\1/#')
  on "[ -d $repo ] || git init -q --bare $repo; [ -z '$url' ] || git -C $repo fetch -q '$url' '+refs/heads/*:refs/heads/*' || echo 'up: $host could not fetch $url'"
  if ! on "git -C $repo cat-file -e $full^{commit} 2>/dev/null"; then
    if [ "$host" = local ]; then git push -q "${repo/#\~/$HOME}" "$full:refs/builds/$sha"
    else GIT_SSH_COMMAND="ssh $mux" git push -q "$host:${repo#\~/}" "$full:refs/builds/$sha"; fi || { echo "up: could not push $sha to $host"; exit 1; }
  fi
  # a new commit's tree: the commit's files (no working notes: .gitattributes' export-ignore), the cache first copied from
  # the host's latest build so only what changed in it crosses the network
  on "set -o pipefail; [ -e $b/server/data/academy/build.txt ] || { rm -rf $b; mkdir -p $b/server/data; p=\$(ls -td $data/builds/*/ 2>/dev/null | grep -v '/$sha/\$' | head -1); \
      [ -z \"\$p\" ] || [ ! -d \"\$p/server/data/cache\" ] || cp -a \"\$p/server/data/cache\" $b/server/data/; \
      git -C $repo archive $full -- . ':(exclude)client' ':(exclude)docs' ':(exclude)research' ':(exclude)server/src/test/kernel-golden' \
        ':(exclude)server/tools/cache' | tar -x -C $b && git -C $repo archive $full -- research/rl/league/releases.json research/rl/league/bench/models.json client/sprites | tar -x -C $b; }" || { echo "up: no tree of $sha on $host"; exit 1; }
  sync -a --delete server/data/cache/ "$b/server/data/cache/"
  on "echo $sha > $b/server/data/academy/build.txt"   # world_info's build: the commit the image was made from
}
# whether the host has this commit's tree whole (tree_here writes the build's commit last)
tree_there() { on "grep -qsx $sha $b/server/data/academy/build.txt"; }
# that tree and its server image, built there for that host's own architecture
make_here() {
  echo "up: building academy:$sha on $host (the first build compiles the whole server; its log there: $b/build.log)"
  tree_here
  # a host without BuildKit (Ubuntu's docker.io lacks the docker-buildx package) builds with the legacy
  # builder from the Dockerfile without its cache mounts: correct, but every build fetches Maven's repository again
  on "docker buildx version >/dev/null 2>&1 || { echo 'up: no docker buildx on $host: the legacy builder, without build caches (apt install docker-buildx)'; \
      sed -E 's/--mount=type=cache,target=[^ ]+ //; s/--platform=\\\$BUILDPLATFORM //' $b/deploy/docker/Dockerfile > $b/deploy/docker/Dockerfile.legacy; }"
  on "set -o pipefail; cd $b && f=deploy/docker/Dockerfile; [ ! -f \$f.legacy ] || f=\$f.legacy; docker build -f \$f --target server --build-arg UID=\$(id -u) --build-arg GID=\$(id -g) -t academy:$sha . >build.log 2>&1 && touch .built" \
    || { on "grep -E 'ERROR|error:' $b/build.log | head -20"; echo "up: the build failed (the whole log: $b/build.log on $host)"; exit 1; }
}

# config.yaml's registry (Amazon ECR): a host builds nothing. The build host (build_host) makes each of a commit's images
# once, from the commit's tree under its own builds/<sha> (after a home ship of that commit the tree and the server image
# are there already), and pushes it; a host pulls it and gives it the name it would have built it under, so the compose
# files, the .built mark and prune.sh know of no registry (the registry's own name for the image is dropped again on
# both machines). Each signs in for twelve hours with the ECR_AWS_ACCESS_KEY_ID and ECR_AWS_SECRET_ACCESS_KEY of its
# secrets.env (the build host's key, which may only push) or, having none, the machine's own AWS credentials (an EC2
# host's role, which may only pull): deploy/aws/aws-setup.sh --registry makes both.
registry=$(cfg get registry); bhost=$(cfg get build_host)
pulls() { [ -n "$registry" ] && [ "$host" != "$bhost" ]; }   # this host takes its images from the registry
signin="export PATH=\$PATH:/snap/bin; k() { grep \"^ECR_\$1=\" $data/secrets.env 2>/dev/null | cut -d= -f2-; }; \
  AWS_ACCESS_KEY_ID=\$(k AWS_ACCESS_KEY_ID) AWS_SECRET_ACCESS_KEY=\$(k AWS_SECRET_ACCESS_KEY) aws ecr get-login-password --region $(echo "$registry" | cut -d. -f4) \
  | docker login --username AWS --password-stdin $registry >/dev/null 2>&1"
# published <rl|agents>: the research half's image at the commit deploy/published.json pins (config.py published) on
# $host as academy-<name>: the host's own build of it, else pulled from the registry; false, saying why, when neither
published() {
  local ref; ref=$(cfg published "$1")
  [ -n "$ref" ] || { echo "up: no academy-$1 is pinned in deploy/published.json (just research publish $1)" >&2; return 1; }
  if on "docker image inspect $ref >/dev/null 2>&1" || { [ -n "$registry" ] && on "$signin" && on "docker pull -q $ref >/dev/null 2>&1"; }; then
    on "docker tag $ref academy-$1"; return 0
  fi
  # no registry and not the pinned commit's (a clone of the public repository, whose pins name commits it never had):
  # this tree's research/<name>, built on $host once for each content it has
  if [ -z "$registry" ]; then research_here "$1"; return; fi
  echo "up: $host has no $ref and cannot pull it (just research publish $1)" >&2; return 1
}
research_here() {
  # the tag: the folder's tree hash at a fixed length (--short grows with the repository, which named one content twice)
  local name=$1 tag; tag=academy-$name:tree-$(git rev-parse "HEAD:research/$name" | cut -c1-12)
  if ! on "docker image inspect $tag >/dev/null 2>&1"; then
    [ -z "$(git status --porcelain -- "research/$name")" ] || { echo "up: research/$name has uncommitted changes: commit them first" >&2; return 1; }
    echo "up: no registry and not deploy/published.json's academy-$name on $host: building $tag from this tree's research/$name"
    on "mkdir -p $data/research-build/$name"
    sync -a --delete --exclude .venv --exclude __pycache__ --exclude /kernel/target --exclude /models --exclude /runs "research/$name/" "$data/research-build/$name/"
    # a host without BuildKit builds without the Dockerfile's cache mounts (as deploy/publish.sh does)
    on "set -o pipefail; cd $data/research-build/$name && if docker buildx version >/dev/null 2>&1; then f=Dockerfile; else f=-; fi; \
        sed -E 's/--mount=type=cache,target=[^ ]+ //' Dockerfile | docker build -q -f \$f -t $tag . >/dev/null" \
      || { echo "up: building $tag on $host failed" >&2; return 1; }
  fi
  on "docker tag $tag academy-$name"
}
# the image id academy-<name> has on $host, or nothing
image_id() { on "docker image inspect -f '{{.Id}}' academy-$1 2>/dev/null" || true; }
# fetch <the Dockerfile's target> <name>: this commit's image of it on $host, under the name it runs by; with an empty
# name under the registry's alone, for a later fetch
fetch() {
  local target=$1 name=$2 ref make
  ref=$(cfg image "$target" "$sha")
  on "$signin" || { echo "up: $host cannot sign in to $registry (deploy/aws/aws-setup.sh --registry: its role, or the key in its secrets.env)"; exit 1; }
  if ! on "docker pull -q $ref >/dev/null 2>&1"; then
    echo "up: $ref is not in the registry: $bhost builds and pushes it"
    # the image is the host user's (the Dockerfile's UID and GID) and the host's architecture's: a build host of another
    # (an arm64 one for an x86 public host) builds it for the host's platform, its compile stages natively (the
    # Dockerfile's $BUILDPLATFORM) and the image's own under QEMU, and needs only the tree; one of the same tags its own
    # server image; any other image needs only the tree
    local mine theirs plat=""
    mine=$(on 'uname -m; id -u; id -g' | tr '\n' ' '); theirs=$(at "$bhost" on 'uname -m; id -u; id -g' | tr '\n' ' ')
    [ "${mine#* }" = "${theirs#* }" ] || { echo "up: $bhost cannot build for $host: another user id"; exit 1; }
    [ "${mine%% *}" = "${theirs%% *}" ] || plat=linux/$(echo "${mine%% *}" | sed 's/x86_64/amd64/; s/aarch64/arm64/')
    if [ "$target" = server ] && [ -z "$plat" ]; then at "$bhost" on "test -f $b/.built" || at "$bhost" make_here
    else at "$bhost" on "test -f $b/.built" || at "$bhost" tree_there || at "$bhost" tree_here; fi
    local args=""; case "$target" in server) args='--build-arg UID=$(id -u) --build-arg GID=$(id -g)' ;; wiki) args=$(cfg wiki-args) ;; viewer) args="--build-arg BUILD=$sha" ;; esac
    if [ "$target" = server ] && [ -z "$plat" ]; then make="docker tag academy:$sha $ref"
    else make="docker build ${plat:+--platform $plat }-f \$(ls deploy/docker/Dockerfile.legacy 2>/dev/null || echo deploy/docker/Dockerfile) --target $target $args -t $ref . >build-$target.log 2>&1"; fi
    at "$bhost" on "cd $b && $make" \
      || { at "$bhost" on "grep -E 'ERROR|error:' $b/build-$target.log | head -20"; echo "up: the build failed (the whole log: $b/build-$target.log on $bhost)"; exit 1; }
    at "$bhost" on "$signin && docker push -q $ref >/dev/null && docker rmi $ref >/dev/null" \
      || { echo "up: $bhost could not push $ref (deploy/aws/aws-setup.sh --registry puts its key in its secrets.env)"; exit 1; }
    on "docker pull -q $ref >/dev/null"
  fi
  [ -n "$name" ] || return 0
  on "docker tag $ref $name && docker rmi $ref >/dev/null"
}

# the build on one host: this commit's tree there and its server image, built there or, with a registry, pulled; and that
# host's secrets, made once. `build_here tree`: the tree alone, all the services need (their compose files and configs)
build_here() {
  if [ "${1:-}" = tree ]; then on "test -f $b/.built" || tree_there || tree_here
  elif ! on "test -f $b/.built"; then
    if pulls; then echo "up: academy:$sha on $host from $registry"; tree_here; fetch server "academy:$sha"; on "touch $b/.built"
    else make_here; fi
  fi
  on "umask 077; mkdir -p $data; f=$data/secrets.env; touch \$f; for k in DB_PASSWORD DB_APP_PASSWORD OPERATOR_TOKEN RESEARCH_TOKEN UPDATE_TOKEN SIGNUP_TOKEN OSRS_PLAYER_PASSWORD HOSTAGENT_TOKEN; do \
    grep -q \"^\$k=\" \$f || echo \"\$k=\$(openssl rand -hex 24)\" >> \$f; done"
}
secret() { on "grep '^$1=' $data/secrets.env | cut -d= -f2-"; }
shost=$host   # config's host, the services': up_world's own `host` is its world's

# MiB of a heap size as the JVM takes it (5g, 512m)
mib() { awk -v h="$1" 'BEGIN { n = h + 0; u = tolower(substr(h, length(h))); print (u == "g" ? n * 1024 : u == "m" ? n : u == "k" ? int(n / 1024) : int(n / 1048576)) }'; }
# a world's server containers, on its host: the one that runs (academy-<world>-server-1) and a standby beside it
servers() { echo "docker ps -aq --no-trunc --filter label=com.docker.compose.project=academy-$1 --filter label=com.docker.compose.service=server"; }
# compose names a container it makes by its number, which a standby's go (renamed) leaves at 2 and up: the world's server is
# given back the name everything reads (logs, health, backup, monitor, the status)
named() { echo "for c in \$($(servers "$1")); do [ \"\$(docker inspect -f '{{.Name}}' \$c)\" = /academy-$1-server-1 ] || docker rename \$c academy-$1-server-1; done"; }

# whether a world's net container has the ports config gives it: one from before the browser client (WEB_PLAY) lacks its own
wired() { local ws; ws=$(cfg env "$1" | sed -n 's/^WS_PORT=//p'); ! cfg env "$1" | grep -q '^WEB_PLAY=' || on "docker port academy-$1-net-1 $ws/tcp >/dev/null 2>&1"; }

# the loopback port a server container takes players' states at (world.relay.yml)
passage() { on "docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' $1 2>/dev/null | sed -n 's/^PASSAGE_PORT=//p'"; }

# up_world <world> [standby|relay]: the world's folder from this build, its database, then its server; with standby, the
# server's standby beside the running one instead, which go_world sets going; nothing the running one has is stopped;
# with relay, its relay fitted (or taken from this build) on the way: <world>/relay names the image the relay runs
up_world() {
  local w=$1 mode=${2:-} d=$data/$1 home envs host run relay moving
  host=$(cfg host "$w")   # every on, put and sync below acts on the world's own host
  moving=$(on "cat $d/moving 2>/dev/null || true")
  [ -z "$moving" ] || { echo "$cmd: $w's players are on their way to its next server: stack.sh handover $w finishes that first"; exit 1; }
  on "mkdir -p $d/config $d/data/players $d/data/eco $d/data/logs $d/data/academy $d/db"
  # the server runs as this user (deploy/docker/Dockerfile): files an older, root-run image wrote are handed back once, with
  # that server stopped (it would write more) and by a throwaway root container, since the user cannot chown them
  # (a name of its own: prune.sh takes the server's images, never a relay's)
  # tried first, beside the running world with its own config: a relay that does not start would leave the world down
  [ "$mode" != relay ] || on "[ ! -f $d/config/default.conf ] || { t=academy-$w-relay-try; docker rm -f \$t >/dev/null 2>&1; \
    docker run -d --name \$t --network none -e JAVA_TOOL_OPTIONS=-Xmx512m -v $d/config:/app/server/worldprops:ro academy:$sha java -cp builddir/server.jar platform.relay.Relay 17000 >/dev/null; \
    ok=1; for i in \$(seq 1 30); do docker exec \$t bash -c 'exec 3<>/dev/tcp/127.0.0.1/17000' 2>/dev/null && { ok=0; break; }; sleep 1; done; \
    [ \$ok = 0 ] || docker logs --tail 5 \$t; docker rm -f \$t >/dev/null; exit \$ok; }" || { echo "relay: $w's relay does not start; the world is not touched"; exit 1; }
  [ "$mode" != relay ] || on "docker tag academy:$sha academy-relay:$sha && echo academy-relay:$sha > $d/relay"
  relay=$(on "cat $d/relay 2>/dev/null || true")
  if [ "$mode" = standby ]; then
    # (a save landing meanwhile: its .tmp is gone when find looks at it, which reads as another user's)
    on "[ -z \"\$(find $d/data $d/config -not -uid \$(id -u) -exec test -e {} \\; -print -quit)\" ]" || { echo "standby: $w has files of another user to hand back, which stops its server: up $w"; exit 3; }
    # the ports are the net container's (world.yml), where the standby takes them over: a world from before it restarts plainly
    on "[ \"\$(docker inspect -f '{{.State.Running}}' academy-$w-net-1 2>/dev/null)\" = true ] && [ \"\$(docker inspect -f '{{.State.Running}}' academy-$w-server-1 2>/dev/null)\" = true ]" \
      || { echo "standby: $w has no running server in a net container: up $w"; exit 3; }
    wired "$w" || { echo "standby: $w's net container lacks the browser client's port: up $w"; exit 3; }
    [ -z "$relay" ] || on "[ \"\$(docker inspect -f '{{.State.Running}}' academy-$w-relay-1 2>/dev/null)\" = true ]" || { echo "standby: $w's relay does not run"; exit 3; }
    # two servers' memory at once: this world's heap (its -Xmx) and 1 GiB available, after the heaps of the standbys
    # already starting on the host (any server not named *-server-1)
    local heap need avail x; heap=$(cfg env "$w" | sed -n 's/^HEAP=//p'); need=$(mib "$heap")
    for x in $(on "for c in \$(docker ps --format '{{.Names}}' --filter label=com.docker.compose.service=server | grep -v -- '-server-1\$'); do \
        docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' \$c | sed -n 's/^JAVA_TOOL_OPTIONS=.*-Xmx\([0-9]*[gGmMkK]\).*/\1/p'; done"); do need=$((need + $(mib "$x"))); done
    avail=$(on "awk '/MemAvailable/ {print int(\$2 / 1024)}' /proc/meminfo")
    [ "${avail:-0}" -ge $((need + 1024)) ] \
      || { echo "standby: $host has $avail MiB available, not the $need MiB of heaps and 1 GiB a second $w server takes: up $w"; exit 3; }
  else
    on "[ -z \"\$(find $d/data $d/config -not -uid \$(id -u) -exec test -e {} \\; -print -quit)\" ] || { docker stop academy-$w-server-1 >/dev/null 2>&1; \
      docker run --rm -v $d/data:/d -v $d/config:/c --user 0 --entrypoint chown academy:$sha -R \$(id -u):\$(id -g) /d /c; }"
  fi
  # the game cache the world has had, kept where this build's differs, the three newest: a player's client that goes on from one
  # server to the next still has its index (core.cache.OlderCaches). Links: the copy below puts new files in the old ones' place
  on "k=$d/data/caches; [ ! -d $d/data/cache ] || diff -rq $d/data/cache $b/server/data/cache >/dev/null 2>&1 || { mkdir -p \$k && rm -rf \$k/new && cp -al $d/data/cache \$k/new \
    && mv \$k/new \$k/\$(date +%s) && ls -1 \$k | grep -x '[0-9]*' | sort -rn | tail -n +4 | sed \"s|^|\$k/|\" | xargs -r rm -rf; }"
  # the build's data, keeping the world's own state
  on "rsync -a --exclude players --exclude eco --exclude playerstats --exclude serverstore --exclude logs --exclude planner \
    --exclude academy/world-preset.json --exclude configs/account_limit_exceptions.conf --exclude academy/update.token --exclude academy/operator.token --exclude academy/research.token --exclude academy/signup.token --exclude academy/login-rsa.pem $b/server/data/ $d/data/"
  on "umask 077; grep '^OPERATOR_TOKEN=' $data/secrets.env | cut -d= -f2- > $d/data/academy/operator.token; \
    grep '^RESEARCH_TOKEN=' $data/secrets.env | cut -d= -f2- > $d/data/academy/research.token; \
    grep '^UPDATE_TOKEN=' $data/secrets.env | cut -d= -f2- > $d/data/academy/update.token"
  # the website's signup token (platform.live.Signup) is the services' host's, where the website runs and reads it: a
  # world on another machine gets that one, not its own host's
  at "$shost" on "umask 077; f=$data/secrets.env; touch \$f; grep -q '^SIGNUP_TOKEN=' \$f || echo \"SIGNUP_TOKEN=\$(openssl rand -hex 24)\" >> \$f"
  at "$shost" secret SIGNUP_TOKEN | on "umask 077; cat > $d/data/academy/signup.token"
  # the worlds' own login key, where the host has one (stack.sh login-key): the clients' builds carry its public half
  # (config.yaml's login_modulus), so a host whose key is not that one would refuse every login
  local have; have=$(on "[ ! -s $data/login-rsa.pem ] || openssl rsa -in $data/login-rsa.pem -noout -modulus | cut -d= -f2")
  [ "$(echo "$have" | tr a-f A-F)" = "$(cfg get login_modulus | tr a-f A-F)" ] \
    || { echo "up: config.yaml's login_modulus is not $host's login key (deploy/stack.sh login-key prints it)"; exit 1; }
  on "umask 077; [ ! -s $data/login-rsa.pem ] || cp $data/login-rsa.pem $d/data/academy/login-rsa.pem"
  # the agents' wiki tool reads the knowledge store at data/wiki/knowledge.json (platform.agent.Knowledge); it went to
  # data/academy/, so every resident's wiki call failed with "no knowledge store"
  on "[ ! -f $b/wiki/knowledge/out/knowledge.json ] || { mkdir -p $d/data/wiki && cp $b/wiki/knowledge/out/knowledge.json $d/data/wiki/knowledge.json; }"
  on "umask 077; touch $d/config/default.conf; chmod 600 $d/config/default.conf"   # it carries the database's password
  # the server reaches its group's database as the worlds' own user (deploy/host/db-user.sh), never as root
  cfg conf "$w" --db-user game --db-password "$(secret DB_APP_PASSWORD)" | put "$d/config/default.conf"
  on "cp $b/deploy/docker/world.yml $b/deploy/docker/world.group.yml $b/deploy/docker/world.subnet.yml $b/deploy/docker/world.web.yml $b/deploy/docker/world.relay.yml $b/deploy/docker/global.sql $d/ && ln -sfn builds/$sha $data/current-$w"
  envs="$(cfg env "$w" | tr '\n' ' ') IMAGE=academy:$sha WIKI_URL=$(cfg get wiki_url) COMPOSE_FILE=world.yml"
  home=$(cfg home "$w"); [ "$home" = "$w" ] || envs="$envs:world.group.yml"
  if [[ $'\n'$(cfg env "$w") == *$'\n'WORLD_SUBNET=* ]]; then envs="$envs:world.subnet.yml"; fi   # its network on its config's subnet
  if [[ $'\n'$(cfg env "$w") == *$'\n'WEB_PLAY=* ]]; then envs="$envs:world.web.yml"; fi   # the browser client's listener
  if [ -n "$relay" ]; then envs="$envs:world.relay.yml RELAY_IMAGE=$relay"
    # the standby's passage port is the one the running server does not have
    [ "$mode" != standby ] || [ "$(passage "academy-$w-server-1")" != 17001 ] || envs="$envs PASSAGE_PORT=17002"; fi
  echo "up: $w on academy:$sha"
  # rl-runs is the world's read-only; the wall run's match requests and stops its own writable mounts (world.yml), made
  # here as this user before Docker would make them as root
  run=$(cfg env "$w" | sed -n 's/^WALL_RUN=//p')
  on "mkdir -p $data/rl-runs/$run/matches/queue $data/rl-runs/$run/matches/stop"
  # the database first, and the worlds' user made (or its password set) in the group's one, before the server starts on it
  on "cd $d && env $envs DB_PASSWORD=\$(grep '^DB_PASSWORD=' $data/secrets.env | cut -d= -f2-) docker compose -p academy-$w up -d db >/dev/null"
  on "bash $b/deploy/host/db-user.sh academy-$home-db-1 $data/secrets.env"
  # a standby left by a ship that fell back goes first: the world's server is academy-<world>-server-1 only
  on "for c in \$($(servers "$w")); do [ \"\$(docker inspect -f '{{.Name}}' \$c)\" = /academy-$w-server-1 ] || docker rm -f \$c >/dev/null; done"
  if [ "$mode" = standby ]; then
    # beside the running server, from this build, with STANDBY=1: its GC log in /tmp and a low CPU share until its go
    on "cd $d && was=\$($(servers "$w")); env $envs STANDBY=1 GC_LOG=/tmp/gc.log CPU_SHARES=128 DB_PASSWORD=\$(grep '^DB_PASSWORD=' $data/secrets.env | cut -d= -f2-) \
      docker compose -p academy-$w up -d --no-deps --no-recreate --scale server=2 server >/dev/null && for c in \$($(servers "$w")); do [ \"\$c\" = \"\$was\" ] || echo \$c > $d/standby.id; done"
    on "test -s $d/standby.id" || { echo "standby: no standby container for $w"; exit 3; }
    on "echo $(world_sum "$w") > $d/world.sum.next"   # the world's at its go
    echo "standby: $w's next server on academy:$sha holds before the live state, beside the running one (stack.sh go $w)"
  else
  # the ports and networks are the net container's (world.yml): a server from before it, which holds them itself, is
  # stopped (its players saved) and removed first, or the net container could not take them
  on "[ -n \"\$(docker ps -aq --filter name=^academy-$w-net-1\$)\" ] || [ -z \"\$(docker ps -aq --filter name=^academy-$w-server-1\$)\" ] \
    || { docker stop -t 90 academy-$w-server-1 >/dev/null && docker rm academy-$w-server-1 >/dev/null; }"
  # and one in a net container the up makes anew for a port, which would take the network from under its saves
  wired "$w" || on "[ -z \"\$(docker ps -aq --filter name=^academy-$w-server-1\$)\" ] || { docker stop -t 90 academy-$w-server-1 >/dev/null && docker rm academy-$w-server-1 >/dev/null; }"
  # and one from before the world's relay, which holds the ports the relay takes
  [ -z "$relay" ] || on "[ -n \"\$(docker ps -aq --filter name=^academy-$w-relay-1\$)\" ] || [ -z \"\$(docker ps -aq --filter name=^academy-$w-server-1\$)\" ] \
    || { docker stop -t 90 academy-$w-server-1 >/dev/null && docker rm academy-$w-server-1 >/dev/null; }"
  # a server the up made anew (a new build) is starting already, and a restart would begin its boot twice; one it left
  # as it was restarts onto the data just copied
  on "cd $d && was=\$($(servers "$w")); env $envs DB_PASSWORD=\$(grep '^DB_PASSWORD=' $data/secrets.env | cut -d= -f2-) docker compose -p academy-$w up -d --remove-orphans >/dev/null \
    && { [ \"\$($(servers "$w"))\" != \"\$was\" ] || docker compose -p academy-$w restart server >/dev/null; } && $(named "$w")"
  on "echo $(world_sum "$w") > $d/world.sum"
  fi
  # the RL services (services.yml) on this world's network, where its Group Finder and bots reach them by name
  on "for s in rlfight rlseats rlarena ladderbots; do docker network connect academy-${w}_default \$s >/dev/null 2>&1 || true; done"
  # a host that runs the worlds for good (another machine, or this one with config.yaml's host_cron): the nightly backup and
  # the five-minute health check
  if [ "$host" != local ] || [ -n "$(cfg get host_cron)" ]; then
    copy=$(cfg get backup_copy_to)   # config.yaml's backup_copy_to: each archive also copied off the host
    # and the nightly prune, one line a host: every ship leaves a build, its image and build cache
    s3=$(cfg get backup_s3)          # config.yaml's backup_s3: and uploaded to the bucket (the machine's own AWS credentials)
    rs3=$(cfg get reports_s3)        # config.yaml's reports_s3: the bug reports moved there every five minutes
    # the host's check, one line a host (deploy/host/monitor.py: what it looks at and where its alerts go is monitor.json,
    # the host user's only: it may hold a webhook's address)
    on "umask 077; touch $data/monitor.json; chmod 600 $data/monitor.json"
    cfg monitor "$host" | put "$data/monitor.json"
    site=$(cfg get domain)           # the website the Discord feed reads (deploy/host/discord.py), on the host that has the bot's discord.env
    # the world's game feed to Discord (config.yaml ops.game_feed, the world's game_feed; deploy/host/gamefeed.py)
    feed=""; case " $(cfg get game_feed_worlds) " in *" $w "*) feed=1;; esac; ch=$(cfg get game_feed_channel)
    on "( crontab -l 2>/dev/null | grep -v 'backup.sh $w' | grep -v 'health.sh $w' | grep -v 'bugs.py runner $w' | grep -v 'reports.sh $w' | grep -v '/prune.sh --yes' | grep -v '/monitor.py ' | grep -v '/discord.py ' | grep -v 'gamefeed.py run --world $w '; \
      ${feed:+echo '* * * * * flock -n $data/gamefeed-$w.lock python3 $data/current-$w/deploy/host/gamefeed.py run --world $w --data $data${site:+ --site https://$site}${ch:+ --channel $ch} >> $data/gamefeed.log 2>&1';} \
      ${rs3:+echo '*/5 * * * * ACADEMY_REMOTE=$data ACADEMY_REPORTS_S3=$rs3 $data/current-$w/deploy/host/reports.sh $w >> $data/reports.log 2>&1';} \
      echo '$(cfg get backup_cron) * * * ACADEMY_REMOTE=$data${copy:+ ACADEMY_BACKUP_COPY_TO=$copy}${s3:+ ACADEMY_BACKUP_S3=$s3} $data/current-$w/deploy/host/backup.sh $w >> $data/backup.log 2>&1'; \
      echo '*/5 * * * * ACADEMY_REMOTE=$data $data/current-$w/deploy/host/health.sh $w'; \
      echo '0 5 * * * ACADEMY_REMOTE=$data bash $data/current-$w/deploy/host/prune.sh --yes >> $data/prune.log 2>&1'; \
      echo '2-59/5 * * * * python3 $data/current-$w/deploy/host/monitor.py $data/monitor.json >> $data/monitor.log 2>&1'; \
      ${site:+[ ! -f $data/discord.env ] || echo '3-59/5 * * * * ACADEMY_REMOTE=$data${rs3:+ ACADEMY_REPORTS_S3=$rs3} python3 $data/current-$w/deploy/host/discord.py --site https://$site feed collect >> $data/discord.log 2>&1';} ) | crontab -"
  fi
  # the repro runner runs on the developer's machine (`just bugs promote` replays a report, `just tests push` tries new
  # Checks' setups), never on a host with a GitHub login, so an old cron line for it goes
  local sh; sh=$(cfg host dev 2>/dev/null || echo local)
  [ "$sh" = local ] || at "$sh" on "crontab -l 2>/dev/null | grep -v 'bugs.py runner ' | crontab -"
}

# go_world <world>: the standby (up_world <world> standby) set going once the running server has saved and stopped (a
# ship's update countdown): that one stopped and removed, the standby named as the world's server, given its CPU share and
# told to go (platform.live.Standby.GO); back once it has bound the ports. A standby that is not holding within
# STANDBY_WAIT seconds (30: about what a plain restart takes) or that does not start after its go is removed, and the
# command fails: `up <world>` restarts the world as before
go_world() {
  local w=$1 d=$data/$1 host id t0 i
  host=$(cfg host "$w")
  id=$(on "cat $d/standby.id 2>/dev/null; rm -f $d/standby.id")
  [ -n "$id" ] || { echo "go: $w has no standby (stack.sh standby $w)"; exit 1; }
  drop() { on "docker rm -f $id >/dev/null 2>&1"; echo "go: $w's standby $1; removed: up $w"; exit 1; }
  for i in $(seq 1 "${STANDBY_WAIT:-30}"); do
    on "docker exec $id test -f /tmp/academy.held" 2>/dev/null && break
    [ "$(on "docker inspect -f '{{.State.Running}}' $id 2>/dev/null")" = true ] || drop "stopped before it held"
    [ "$i" -lt "${STANDBY_WAIT:-30}" ] || drop "was not holding after ${STANDBY_WAIT:-30} s"
    sleep 1
  done
  t0=$(on "date +%s")
  # the running server, saved already, stops (its shutdown saves whoever is left) and goes; the standby is the world's server
  on "docker stop -t 90 academy-$w-server-1 >/dev/null 2>&1; docker rm -f academy-$w-server-1 >/dev/null 2>&1; docker rename $id academy-$w-server-1 \
    && docker update --cpu-shares 8192 $id >/dev/null && docker exec $id touch /tmp/academy.go" || drop "did not take the world's name"
  echo "go: $w's server stopped and the standby told to go in $(( $(on "date +%s") - t0 )) s"
  # "started in" once its ports are bound (core.Server), after the go's line
  for i in $(seq 1 180); do
    on "docker logs --since $((t0 - 5)) $id 2>&1 | grep -q 'standby: go' && docker logs --since $((t0 - 5)) $id 2>&1 | grep -q ' started in '" && break
    [ "$(on "docker inspect -f '{{.State.Running}}' $id 2>/dev/null")" = true ] && [ "$i" -lt 180 ] || drop "did not start after its go"
    sleep 1
  done
  echo "go: $w runs academy:$sha: $(on "docker logs --since $((t0 - 5)) $id 2>&1 | grep -o ' started in .*' | tail -1")"
  on "mv -f $d/world.sum.next $d/world.sum 2>/dev/null || true"
}

# handover_world <world>: the players of a world with a relay go from its running server to its standby (up_world <world>
# standby) as they play (platform.live.Update): once the standby holds, the running server is told where it is, moves
# everyone, those in the middle of something as they finish it, and says "done"; then it is stopped and the standby is the
# world's server. A standby that does not hold in STANDBY_WAIT seconds, a server that does not answer or that says "failed":
# the standby is removed and the running server goes on with everyone on it, never restarted for the ship.
# <world>/moving is there while players may be on both: nothing else starts, stops or removes a server of the world then
# (up_world, health.sh), neither is brought back by Docker beside the other, and this command run again goes on from there
handover_world() {
  local w=$1 d=$data/$1 host id old port to s left="" said="" ans="" t0 moving both
  host=$(cfg host "$w"); old=academy-$w-server-1
  id=$(on "cat $d/standby.id 2>/dev/null || true")
  [ -n "$id" ] || { echo "handover: $w has no standby (stack.sh standby $w)"; exit 1; }
  port=$(cfg env "$w" | sed -n 's/^AGENT_PORT=//p')
  ask() { on "curl -s -m 10 $2 -H \"X-Update-Token: \$(cat $d/data/academy/update.token)\" 'http://localhost:$port/api/update$1' || true" < /dev/null; }
  # "<handover> <players left>": "old" from a build that knows of no handover, "gone" with no answer
  state() { ask "" "" | python3 -c 'import json, sys
d = json.load(sys.stdin); h = d.get("handover") or "none"
print("old" if "handover" not in d else h if h.startswith("failed") else h + " " + str(d.get("left", "?")))' 2>/dev/null || echo gone; }
  running() { [ "$(on "docker inspect -f '{{.State.Running}}' $1 2>/dev/null || true")" = true ]; }
  keep() {
    on "docker rm -f $id >/dev/null 2>&1; docker update --restart unless-stopped $old >/dev/null 2>&1; docker start $old >/dev/null 2>&1; \
      ln -sfn builds/\$(docker inspect -f '{{.Config.Image}}' $old | cut -d: -f2) $data/current-$w; rm -f $d/standby.id $d/world.sum.next $d/moving" || true
    echo "handover: $w is not updated: $1. Its next server is removed; its server runs on with everyone on it"; exit 1
  }
  # a host that does not answer says nothing of its servers: with players on both, a lost connection must remove neither
  reached() { [ "$(on "echo yes" < /dev/null 2>/dev/null)" = yes ]; }
  reached && moving=$(on "cat $d/moving 2>/dev/null || true") || { echo "handover: $w's host does not answer: nothing touched"; exit 1; }
  if [ -z "$moving" ]; then
    t0=$SECONDS
    until on "docker exec $id test -f /tmp/academy.held" 2>/dev/null; do
      running "$id" || keep "its next server stopped before it held"
      [ $((SECONDS - t0)) -lt "${STANDBY_WAIT:-600}" ] || keep "its next server was not holding after ${STANDBY_WAIT:-600} s"
      sleep 1
    done
    # asked first: a build without the handover would take the call for a countdown's
    case "$(state)" in gone) keep "its server does not answer" ;; old) keep "its server's build has no handover" ;; esac
    to=$(passage "$id")
    [ -n "$to" ] || keep "its next server has no passage port"
    on "echo $sha > $d/moving && docker update --restart no $old >/dev/null && docker update --restart no --cpu-shares 8192 $id >/dev/null" || keep "its servers could not be made ready"
    ans=$(ask "/handover?to=$to" "-X POST")
    # what it answers is what it says from now on: a call whose answer was lost has begun a move all the same
    t0=$SECONDS
    until s=$(state); [[ "$s" == moving* || "$s" == done* || "$s" == failed* ]]; do
      reached || t0=$SECONDS
      [ $((SECONDS - t0)) -lt "${HANDOVER_ANSWER:-15}" ] || keep "its server did not begin the handover (${ans:-no answer})"
      sleep 1
    done
  fi
  t0=$SECONDS; said=$SECONDS
  while :; do
    s=$(state)
    case "$s" in
      done*) break ;;
      failed*) keep "${s#failed: }" ;;
      moving*) [ "${s#moving }" = "$left" ] || [ -n "$left" -a $((SECONDS - said)) -lt 30 ] || { left=${s#moving }; said=$SECONDS; echo "handover: $w: $left still to go"; } ;;
      # the old server is gone, its players with it: the next one is the world's if it went on past its hold, else the old one comes back
      *) both=$(on "echo yes; docker inspect -f '{{.State.Running}}' $old 2>/dev/null || true" < /dev/null 2>/dev/null || true)
         if [[ "$both" == yes* && "$both" != *true ]] && reached; then
           if running "$id" && on "docker logs $id 2>&1 | grep -q ' started in '"; then echo "handover: $w's old server stopped on its way: whoever was still on it logs in again"; break; fi
           keep "its server stopped"
         fi ;;
    esac
    [ $((SECONDS - t0)) -lt "${HANDOVER_WAIT:-3600}" ] || { echo "handover: $w is still moving after ${HANDOVER_WAIT:-3600} s ($s): both servers run on; stack.sh handover $w goes on with it"; exit 1; }
    sleep 1
  done
  # what its log says of the move, which goes with it
  on "docker logs --since $((SECONDS - t0 + 300))s $old 2>&1 | grep -o 'crossing: .*' | grep -v 'waiting for' | tail -20" || true
  # the go is for the container's own restarts: made as a standby (STANDBY=1), it would hold again
  on "docker stop -t 90 $old >/dev/null 2>&1; docker rm -f $old >/dev/null 2>&1; docker rename $id $old && docker exec $id touch /tmp/academy.go \
    && docker update --restart unless-stopped $id >/dev/null || exit 1; mv -f $d/world.sum.next $d/world.sum 2>/dev/null; rm -f $d/standby.id $d/moving" || { echo "handover: $w's next server has everyone, but did not take the world's name"; exit 1; }
  echo "handover: $w runs $(on "docker inspect -f '{{.Config.Image}}' $id"), everyone moved in $((SECONDS - t0)) s"
}

# the academy-rl image's checkpoints (config.py rl-files) into <data_dir>/rl-runs, each one this host lacks fetched from rl_runs_from:
# a release's URL (the default, the released model: models/<run>-<update>.pt checked against its SHA256SUMS, a manifest
# saying it is the one model, no wall.json) or <ssh host>:<its rl-runs> (the RL host's), a file at a time through here
rl_runs() {
  local f from src dir name
  from=$(cfg get rl_runs_from); src=${from%%:*}; dir=${from#*:}
  for f in $(cfg rl-files); do
    on "test -s $data/rl-runs/$f" && continue
    case "$from" in
      https://*) case "$f" in
          */manifest.json) on "mkdir -p \$(dirname $data/rl-runs/$f) && echo '{\"union\": \"released\", \"from\": \"$from\"}' > $data/rl-runs/$f" ;;
          # checked against the sum fight.json pins (config.py rl-sha256), else the release's SHA256SUMS beside it
          */checkpoints/*.pt) name=$(echo "$f" | sed -E 's#^([^/]+)/checkpoints/([^/]+)\.pt$#\1-\2#'); pin=$(cfg rl-sha256 "$f"); echo "up: rl-runs/$f from $from/models/$name.pt"
            on "set -e; sum=$pin; mkdir -p \$(dirname $data/rl-runs/$f); cd \$(dirname $data/rl-runs/$f); curl -fsSL -o $name.pt.part $from/models/$name.pt
                [ -n \"\$sum\" ] || sum=\$(curl -fsSL $from/SHA256SUMS | awk '\$2 ~ /models\\/$name.pt\$/ {print \$1}'); [ \"\$(sha256sum $name.pt.part | cut -c1-64)\" = \"\$sum\" ] \
                || { rm -f $name.pt.part; echo 'up: $name.pt does not match its sha256 (the sum fight.json pins, else the release SHA256SUMS)'; exit 1; }; mv $name.pt.part \$(basename $f)" ;;
        esac ;;   # a release hands no stretch of the wall to another run: no wall.json
      ?*:*) echo "up: rl-runs/$f from $from"
        at "$src" on "cat $dir/$f" | on "mkdir -p \$(dirname $data/rl-runs/$f) && cat > $data/rl-runs/$f.part && mv $data/rl-runs/$f.part $data/rl-runs/$f" ;;
      *) echo "up: $host has no rl-runs/$f and config.yaml's rl_runs_from ($from) is neither https:// nor <ssh host>:<dir>"; exit 1 ;;
    esac
  done
  # the wall's (rl_wall) matches folder, which its arena writes as the image's user (nobody) and the world's page queues into
  local run; run=$(cfg services-env | sed -n 's/^WALL_RUN=//p')
  [ -z "$run" ] || on "mkdir -p $data/rl-runs/$run/matches/queue $data/rl-runs/$run/matches/stop && find $data/rl-runs/$run/matches -user \$(id -u) -exec chmod a+rwX {} +"   # the RL containers write their match files as root: leave those be
}

# The host agent (deploy/host/hostagent.py): the staff portal's Capacity page, a systemd user unit that answers the website
# on <data_dir>/hostagent/hostagent.sock, beside the config as JSON (config.json, the host user's only), which its
# config.py reads. Restarted when it or its unit changed or it is not running; without a user systemd there is none
hostagent() {
  on "umask 077; touch $data/config.json"
  cfg json | put "$data/config.json"
  put "$data/hostagent.py.new" < deploy/host/hostagent.py
  on "cd $data && u=\$HOME/.config/systemd/user/academy-hostagent.service && mkdir -p \$(dirname \$u) && python3 hostagent.py.new unit $data > \$u.new \
    && if cmp -s hostagent.py.new hostagent.py && cmp -s \$u.new \$u && systemctl --user is-active -q academy-hostagent; then rm -f hostagent.py.new \$u.new; \
    else mv hostagent.py.new hostagent.py && mv \$u.new \$u && systemctl --user daemon-reload && systemctl --user enable -q academy-hostagent \
      && systemctl --user restart academy-hostagent; fi" \
    || echo "up: no host agent on $host (it needs a systemd user manager): the portal's Capacity page is closed there"
  on "[ \"\$(loginctl show-user \$(id -un) -p Linger --value 2>/dev/null)\" = yes ]" \
    || echo "up: $host stops user units at logout, the host agent with them: sudo loginctl enable-linger <its user> there (host-setup.sh does)"
}

wiki_from="wiki deploy/docker/services.yml deploy/docker/Dockerfile server/data/academy/presets.json server/data/academy/sprites/item server/data/configs server/tools/cache"   # what its image is made from
web_from="web research/rl/league/releases.json research/rl/league/bench/models.json server/data/academy/sprites server/data/academy/fonts server/tools/cache"
viewer_from="server/tools/viewer server/tools/cache server/data/configs/item_configs.json deploy/docker/services.yml"
camera_from="deploy/camera.py client/sprites deploy/docker/Dockerfile"
# image_moved <web|viewer|camera>: the first file its image is made from that moved since it was last built (services.<name>.sha);
# "first" where that is not known or it does not run
image_moved() {
  local from=$1_from last; last=$(on "cat $data/services.$1.sha 2>/dev/null" || true)
  if [ -n "$last" ] && git cat-file -e "$last^{commit}" 2>/dev/null && on "docker ps --format '{{.Names}}' | grep -qx academy-services-$1-1"; then
    git diff --name-only "$last" "$sha" -- ${!from} | sed -n 1p || true
  else echo first; fi
}
camera_on() { cfg services-env | grep -q '^DISCORD_PLAYER_'; }   # the Discord player's camera
up_images() {   # [ahead]
  local last s; last=$(on "cat $data/services.sha 2>/dev/null" || true)
  [ -z "$(cfg get dev)" ] && pulls || return 0   # a dev config runs no wiki, and a host without a registry builds its own as it goes up
  if [ -n "${WIKI:-}" ] || [ -z "$last" ] || ! git cat-file -e "$last^{commit}" 2>/dev/null || [ -n "$(git diff --name-only "$last" "$sha" -- $wiki_from | sed -n 1p)" ]; then
    fetch wiki "$([ -n "${1:-}" ] || echo academy-wiki)"
  fi
  [ -n "${1:-}" ] || return 0
  for s in viewer web $(! camera_on || echo camera); do [ -z "$(image_moved $s)" ] || fetch $s ""; done
}
# up_proxy <the services' compose command>: the TLS proxy, through which every browser player's connection goes, so it is
# left running: a changed Caddyfile is taken in by a reload, which ends no connection (config.py play_routes), and one it
# refuses changes nothing and fails here. Its image or its settings in services.yml changed: it is made anew, which cuts
# every browser off, so only while none plays; false when it was left for the next `up services` (PROXY=1: made anew anyway)
up_proxy() {
  local dc=$1 t=academy-services-tls-1 p=$data/proxy w ports="" n
  { on "mkdir -p $p" && cfg caddyfile | put "$p/Caddyfile.new"; } || exit 1
  if on "cd $b && [ \"\$(docker inspect -f '{{.State.Running}} {{index .Config.Labels \"com.docker.compose.config-hash\"}}' $t 2>/dev/null)\" = \"true \$($dc config --hash tls | cut -d' ' -f2)\" ]"; then
    on "cd $p && if cmp -s Caddyfile.new Caddyfile; then rm Caddyfile.new; else docker exec $t caddy reload --config /etc/caddy/Caddyfile.new --adapter caddyfile >reload.log 2>&1 && mv Caddyfile.new Caddyfile; fi" \
      || { on "tail -n 1 $p/reload.log" || true; echo "up: the TLS proxy refused its new Caddyfile and runs on with the one it had"; exit 1; }
    return 0
  fi
  for w in $worlds; do ports="$ports$(cfg env "$w" | sed -n 's/^WS_PORT=/ or dport = :/p')"; done
  n=$(on "docker inspect $t >/dev/null 2>&1 || { echo 0; exit 0; }; s=\$(ss -Htn state established '( ${ports# or } )') && { echo \"\$s\" | grep -c . || true; }") || n=""
  if [ "$n" != 0 ] && [ -z "${PROXY:-}" ]; then
    echo "up: the TLS proxy runs on as it was, its sites too: made anew it would cut off whoever plays in a browser (connections open: ${n:-not known}). The next 'stack.sh up services' tries again; PROXY=1 does it now"
    return 1
  fi
  on "cd $b && $dc run --rm --no-deps -T tls caddy validate --config /etc/caddy/Caddyfile.new --adapter caddyfile >$p/reload.log 2>&1" < /dev/null \
    || { on "tail -n 1 $p/reload.log" || true; echo "up: the TLS proxy would not start with its new Caddyfile: it is left as it was"; exit 1; }
  on "mv $p/Caddyfile.new $p/Caddyfile && cd $b && $dc up -d --no-deps tls >/dev/null" || exit 1
}
up_services() {
  if [ -n "$(cfg get host_agent)" ]; then hostagent
  else on "systemctl --user disable --now academy-hostagent >/dev/null 2>&1 || true"; fi   # host_agent: false: none (its unit stopped if one was put in)
  # An image is rebuilt only when something it is made from moved since the services last went up. The wiki's: its own
  # files, the presets and sprites it copies, and the server's data tables and cache (drops, shops, spawns, items: most
  # of its knowledge store). A change to the server's code alone does not rebuild it: the store is dumped from a
  # running server, so code can move it, but most code changes do not, the dump is not repeatable (roaming spawns and
  # random quest details differ every run, so no sum of it tells), and the rebuild is 20 to 30 minutes, most of it the
  # wiki's own database (no rebuild it does not need). The ship says when
  # code moved and the wiki stayed; WIKI=1 rebuilds it anyway. The viewer's: its tool (server/tools/viewer, the sets with
  # it), the cache and the item table it exports from. The website's (web/): its pages and server, the sprites and fonts it
  # copies, and the cache its live map and interface sprites are read from; seconds to build. The research half's images are built nowhere here: rl_image's (academy-rl, the
  # seat, fight and wall servers) and the residents' (academy-agents) are pulled as published (deploy/publish.sh), and
  # their services restart when the image they run by changed.
  local envsum last lasta lastr lastenv wiki=first agents="" viewer="" web="" camera="" rl="" code="" conf="" s id
  envsum=$({ cfg services-env; cfg wiki-worlds; cfg web-config; cfg caddyfile; cfg get host_agent; cfg get viewer_unprivileged; } | shasum | cut -c1-16)
  web=$(image_moved web); viewer=$(image_moved viewer)
  ! camera_on || camera=$(image_moved camera)
  # each image's own mark: the commit it was last built from, or for a published one the image id it last ran
  last=$(on "cat $data/services.sha 2>/dev/null" || true); lastenv=$(on "cat $data/services.envsum 2>/dev/null" || true)
  if [ -n "$(cfg rl-files)" ]; then   # rl_image's servers, or the fight server of a host whose worlds have RL members
    published rl || { echo "up: the RL servers need academy-rl on $host: just research publish rl"; exit 1; }
    id=$(image_id rl); lastr=$(on "cat $data/services.rl.id 2>/dev/null" || true)
    [ "$id" = "$lastr" ] || rl="academy-rl ${id:7:12}"
    rl_runs   # the checkpoints those servers load, wherever this host lacks one
  fi
  if cfg services-env | grep -qE '^COMPOSE_PROFILES=.*(residents|copilot|discord-player)'; then
    published agents || { echo "up: the residents, the co-pilot and the Discord player need academy-agents on $host: just research publish agents"; exit 1; }
    id=$(image_id agents); lasta=$(on "cat $data/services.agents.id 2>/dev/null" || true)
    [ "$id" = "$lasta" ] || agents="academy-agents ${id:7:12}"
  fi
  # a change to the services' configuration (a profile turned on, a world's address) restarts them and builds nothing
  [ "$envsum" = "$lastenv" ] || conf="the configuration"
  # a service its profiles run that is not running (stopped, or removed as an orphan by a compose run of another
  # profile set, as a hand-started fight server once removed the seat server): the services go up again
  local gone; gone=$(comm -23 <(cfg services-containers | sort) <(on "docker ps --format '{{.Names}}'" < /dev/null | sort) | tr '\n' ' ')
  [ -z "${gone// }" ] || conf="${conf:+$conf, }${gone% } not running"
  # a dev config (config.py dev) runs no wiki, website or viewer: nothing of theirs is built
  local dev; dev=$(cfg get dev)
  [ -z "$dev" ] || { wiki=""; viewer=""; web=""; }
  if [ -n "$last" ] && git cat-file -e "$last^{commit}" 2>/dev/null \
     && { [ -n "$dev" ] || on "docker ps --format '{{.Names}}' | grep -qx academy-services-wiki-1"; }; then
    [ -n "$dev" ] || wiki=$(git diff --name-only "$last" "$sha" -- $wiki_from | sed -n 1p || true)
    [ -z "${WIKI:-}" ] || [ -n "$dev" ] || wiki="asked for (WIKI=1)"
    code=$(git diff --name-only "$last" "$sha" -- server/src/main | grep -vE '^server/src/main/platform/(rl|live)/' | sed -n 1p || true)
    [ -n "$wiki" ] || [ -z "$code" ] || [ -n "$dev" ] || echo "up: the wiki stays as built from $last: only the server's code moved since (WIKI=1 deploy/stack.sh up services rebuilds its knowledge store)"
    if [ -z "$wiki" ] && [ -z "$agents" ] && [ -z "$viewer" ] && [ -z "$web" ] && [ -z "$camera" ] && [ -z "$rl" ] && [ -z "$conf" ]; then echo "up: services as they are (nothing they are made from changed)"; return; fi
  fi
  echo "up: services on academy:$sha (moved:${wiki:+ the wiki ($wiki)}${agents:+ the agents ($agents)}${viewer:+ the viewer ($viewer)}${web:+ the website ($web)}${camera:+ the camera ($camera)}${rl:+ the RL servers ($rl)}${conf:+ $conf})"
  if cfg services-env | grep -q '^COMPOSE_PROFILES=.*residents'; then uv run -q --script deploy/residents.py sync; fi
  { cfg services-env; echo "DATA_DIR=$data"; echo "HOST_GID=$(on 'id -g' < /dev/null)"; echo "HOST_UID=$(on 'id -u' < /dev/null)"; echo "RL_TREE=$(basename "$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")")"; } | put "$b/services.env"
  cfg wiki-worlds | put "$b/wiki-worlds.json"
  cfg web-config | put "$b/web-config.json"
  # the folder the proxy serves the client's files from (a ship places them: deploy/client_files.py), the monitor's status file's, the site's own files' (web.site_dir's default) and the host agent's socket's, made here as the
  # ssh user's: Docker would make a missing one root's, and no ship could write to it
  on "mkdir -p $data/web/client $data/web/play $data/web/status $data/web/site $data/hostagent 2>/dev/null || true"
  # the Discord player's own folder, its user's alone, for the same reason
  if cfg services-env | grep -q '^DISCORD_PLAYER_'; then on "mkdir -p -m 700 $data/discordplayer"; fi
  local dc="docker compose -p academy-services -f deploy/docker/services.yml --project-directory . --env-file .env.services"
  # host_agent: false: the website has no host agent's socket, group or token; viewer_unprivileged: the viewer as the host user
  [ -n "$(cfg get host_agent)" ] || dc="$dc -f deploy/docker/services.no-hostagent.yml"
  [ -z "$(cfg get viewer_unprivileged)" ] || dc="$dc -f deploy/docker/services.viewer.yml"
  on "cd $b && (umask 077; rm -f .env.services; cat services.env $data/secrets.env > .env.services)"
  # each image that moved: built here, or with a registry pulled under the same name
  # the wiki's built with this config's build arguments here too (its links' addresses, and a server without AI play's pages), as a build host's (image)
  for s in wiki viewer web camera; do [ -z "${!s}" ] || { if pulls; then fetch $s academy-$s; else on "cd $b && $dc build -q $([ $s != wiki ] || echo "$(cfg wiki-args) ")$s >/dev/null"; fi; }; done
  # a fight server started by hand before it was a service (research/rl's launch/fight.sh on the RL host) holds the name rlfight: it goes
  on "[ -n \"\$(docker inspect -f '{{index .Config.Labels \"com.docker.compose.project\"}}' rlfight 2>/dev/null)\" ] || docker rm -f rlfight >/dev/null 2>&1 || true"
  local but_proxy=""; [ -z "$(cfg get domain)" ] || but_proxy=" \$($dc config --services | grep -vx tls)"   # the proxy has its own way up (up_proxy)
  on "cd $b && $dc up -d --remove-orphans$but_proxy >/dev/null"  # no --build: only an image that is missing is built here (a published one changed: recreated)
  # the wiki and the website ask the worlds on this host by container name (config.py inside_url): on each one's network
  for w in $(cfg services-worlds); do for s in wiki web camera; do
    on "docker network connect academy-${w}_default academy-services-$s-1 2>/dev/null || true"   # already joined, or no such world yet
  done; for s in rlseats rlfight rlarena ladderbots discorddoor; do   # and rl_image's seat and fight servers, which the worlds ask by name (config.py), and the wall, the Bench bots and the Discord player's door, which ask their world
    on "docker network connect academy-${w}_default $s 2>/dev/null || true"
  done; done
  local proxy=1; [ -z "$(cfg get domain)" ] || up_proxy "$dc" || proxy=""
  # services_env_copy: false: the secrets' copy goes once the services run, this build's and any an earlier build left
  [ -n "$(cfg get services_env_copy)" ] || on "rm -f $data/builds/*/.env.services"
  # an image not rebuilt keeps its mark, so what moved since is still seen next time
  [ -z "$wiki" ] || on "echo $sha > $data/services.sha"
  [ -z "$agents" ] || on "echo $(image_id agents) > $data/services.agents.id"
  [ -z "$viewer" ] || on "echo $sha > $data/services.viewer.sha"
  [ -z "$web" ] || on "echo $sha > $data/services.web.sha"
  [ -z "$camera" ] || on "echo $sha > $data/services.camera.sha"
  [ -z "$rl" ] || on "echo $(image_id rl) > $data/services.rl.id"
  # a proxy left as it was: no sum, so the next `up services` comes this way again (services.yml, which may be all that moved, is not in it)
  if [ -n "$proxy" ]; then on "echo $envsum > $data/services.envsum"; else on "rm -f $data/services.envsum"; fi
}

# the hosts this target runs on: every one for all and build, config's for the services, a world's own for one world
case "$cmd/$target" in build/*|*/all) hosts=$(cfg get hosts) ;; */services) hosts=$host ;; *) hosts=$(cfg host "$target") ;; esac
[ "$cmd" != go ] || { go_world "$target"; exit 0; }
[ "$cmd" != handover ] || { handover_world "$target"; exit 0; }
[ "$cmd" != images ] || { up_images "${3:-}"; exit 0; }
for h in $hosts; do if [ "$cmd/$target" = up/services ]; then at "$h" build_here tree; else at "$h" build_here; fi; done
[ "$cmd" = build ] && { echo "built academy:$sha on $hosts"; exit 0; }
case "$target" in
  all) for w in $worlds; do up_world "$w"; done; up_services ;;
  services) up_services ;;
  *) if [ "$cmd" = standby ] || [ "$cmd" = relay ]; then up_world "$target" "$cmd"; else up_world "$target"; fi ;;
esac
# each host's crontab without the backup, health, reports and repro-runner lines of worlds that are gone (the line's script went
# with its build, or the world has no server container): a retired world's backup line failed every night unread
cron_clean='while IFS= read -r l; do
  if [[ $l =~ ([^ ]+/deploy/([a-z]+/)?(backup\.sh|health\.sh|reports\.sh|bugs\.py))(\ runner)?\ ([A-Za-z0-9_-]+) ]]; then
    s=${BASH_REMATCH[1]/#\~/$HOME}; [ -f "$s" ] && docker inspect "academy-${BASH_REMATCH[5]}-server-1" >/dev/null 2>&1 || { echo "cron: dropped $l" >&2; continue; }
  fi; printf "%s\n" "$l"; done'
for h in $hosts; do [ "$h" = local ] || printf '%s' "$cron_clean" | at "$h" on 'f=$(mktemp); t=$(mktemp); cat > $f; crontab -l 2>/dev/null | bash $f > $t && crontab $t; rm -f $f $t'; done
