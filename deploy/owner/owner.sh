#!/usr/bin/env bash
# The worlds' owners (config.yaml `owners`: the client's owner panel, the website's staff portal /admin): `owner.sh <command>`.
#   ask                 (`just setup`) the first owner's account name and password, asked once on a terminal, else taken
#                       from OWNER_NAME and OWNER_PASSWORD; kept in the host's secrets.env until the worlds are up. An empty
#                       name (or none and no terminal) skips it
#   pending             (`just up`, at its end) the owner `ask` kept, made as `add` makes one; nothing when there is none
#   add <name>          the account made on the worlds (its password asked, or OWNER_PASSWORD), the name put in config.yaml's
#                       owners, and every world and service restarted so they read it
#   rename <old> <new>  a character's new name on every world of the config (logged out everywhere; platform.accounts.Rename)
# An owner's account is made before its name is listed: a listed name is never registered (platform.live.WorldPreset).
# Each runs on the worlds' machine and asks each world at 127.0.0.1:<7790+id> (a public host's agent layers answer only
# there). The password never enters the tree, a log or a command line: it reaches owner_add.py on its stdin.
set -uo pipefail
cd "$(dirname "$0")/../.."
cfg() { uv run -q --script deploy/config.py "$@"; }
cmd=${1:-}
usage='usage: just owner add <name>             an owner'"'"'s account, made on the worlds and listed in config.yaml (just owner add alice)
       just owner rename <old> "<new>"    a character'"'"'s new name on every world (just owner rename alice "Alice B")'
case "$cmd" in
  ask|pending) ;;
  add|rename) [ -n "${2:-}" ] && { [ "$cmd" = add ] || [ -n "${3:-}" ]; } || { echo "$usage"; exit 2; }
    [ -n "${RA_CONFIG:-}" ] || [ -f config.yaml ] || { echo "no config.yaml in this checkout: just setup makes one (from a worktree: just dev owner ...)"; exit 1; } ;;
  "") echo "$usage"; exit 2 ;;
  *) echo "owner: no command '$cmd'$(python3 deploy/near.py "$cmd" add rename)"; echo "$usage"; exit 2 ;;
esac
data=$(cfg get data_dir); worlds=$(cfg get worlds); wh=$(cfg host "${worlds%% *}")
on() { if [ "$wh" = local ]; then bash -c "$1"; else ssh "$wh" "$1"; fi; }
key() { echo "$1" | tr 'A-Z ' 'a-z_'; }   # an account's name as the worlds key it
listed() { case ",$(key "$(cfg get owners)")," in *",$(key "$1"),"*) return 0 ;; esac; return 1; }
for w in $worlds; do [ "$(cfg host "$w")" = "$wh" ] || { echo "owner: $w runs on $(cfg host "$w"), not $wh: one machine's config at a time (RA_CONFIG)"; exit 1; }; done
url() { echo "http://127.0.0.1:$(cfg env "$1" | sed -n 's/^AGENT_PORT=//p')"; }   # a world from its own machine
script() {   # one of deploy/owner/'s scripts, where it runs
  if [ "$wh" = local ]; then echo "deploy/owner/$1"; else rsync -a "deploy/owner/$1" "$wh:${data#\~/}/$1" && echo "$data/$1"; fi
}
# the name's rules and the password's, as the game's create window has them (core.net.registry.AccountRegister)
check() {
  [[ "$(key "$1")" =~ ^[a-z0-9_]{1,12}$ ]] || { echo "owner: a name is 1 to 12 letters, digits, spaces or underscores"; return 1; }
  [[ ${#2} -ge 5 && ${#2} -le 50 && "$2" =~ ^[!-~]([\ -~]*[!-~])?$ ]] || { echo "owner: a password is 5 to 50 characters, no spaces at its ends"; return 1; }
  [ "$(echo "$2" | tr 'A-Z' 'a-z' | tr -d '_ ')" != "$(key "$1" | tr -d '_')" ] || { echo "owner: the password may not be the name"; return 1; }
}
password() {   # OWNER_PASSWORD, else asked twice on the terminal
  local a b
  if [ -n "${OWNER_PASSWORD:-}" ]; then pw=$OWNER_PASSWORD; return 0; fi
  [ -t 0 ] || { echo "owner: no terminal to ask $1's password on: OWNER_PASSWORD"; return 1; }
  read -rsp "$1's password: " a; echo; read -rsp "again: " b; echo
  [ "$a" = "$b" ] || { echo "owner: the two passwords differ"; return 1; }
  pw=$a
}
# make <name> <the password's source on the worlds' machine>: the account on each account group's home world, waiting for
# the worlds to answer (`cat`: this script's stdin, which ssh carries); then the name into owners and the stack
# restarted, so every world starts with it as an owner
make() {
  local name=$1 src=$2 urls f
  urls=$(for w in $worlds; do cfg home "$w" < /dev/null; done | sort -u | while read -r h; do echo "$(url "$h" < /dev/null)/mcp"; done)
  f=$(script owner_add.py < /dev/null) || exit 1
  on "$src | python3 $f --wait 900 $data/secrets.env '$(key "$name")' $(echo $urls)" || return 1
  cfg owner-add "$(key "$name")" < /dev/null || return 1
  echo "owner: $(key "$name") is in config.yaml's owners; the worlds and services restart to read it"
  deploy/stack.sh up all < /dev/null
}

case "$cmd" in
  ask)
    [ -z "$(cfg get owners)" ] || exit 0
    on "grep -q '^OWNER_PENDING=' $data/secrets.env 2>/dev/null" && exit 0   # asked already, made at the next just up
    name=${OWNER_NAME-}
    if [ -z "${OWNER_NAME+x}" ] && [ -t 0 ]; then
      read -rp "The worlds' owner (the in-game owner panel, the website's /admin): an account name, empty for none yet: " name
    fi
    [ -n "$name" ] || { echo "owner: none yet; just owner add <name> makes one whenever you like"; exit 0; }
    password "$name" && check "$name" "$pw" || exit 1
    on "umask 077; mkdir -p $data; f=$data/secrets.env; touch \$f; grep -v '^OWNER_PENDING' \$f > \$f.new; mv \$f.new \$f"
    printf 'OWNER_PENDING=%s\nOWNER_PENDING_PASSWORD=%s\n' "$(key "$name")" "$pw" | on "umask 077; cat >> $data/secrets.env"
    echo "owner: $(key "$name")'s account is made once the worlds are up (just up), then it is the worlds' owner" ;;
  pending)
    name=$(on "grep '^OWNER_PENDING=' $data/secrets.env 2>/dev/null | cut -d= -f2-" || true)
    [ -n "$name" ] || exit 0
    drop() { on "f=$data/secrets.env; grep -v '^OWNER_PENDING' \$f > \$f.new; chmod 600 \$f.new; mv \$f.new \$f"; }
    if listed "$name"; then drop; exit 0; fi
    echo "owner: making $name's account once the worlds answer (a first start takes a few minutes)"
    if make "$name" "grep '^OWNER_PENDING_PASSWORD=' $data/secrets.env | cut -d= -f2-"; then drop
    else drop; echo "owner: $name was not made (above); just owner add $name tries again"; exit 1; fi ;;
  add)
    name=$2
    listed "$name" && { echo "owner: $name is already an owner"; exit 0; }
    password "$name" && check "$name" "$pw" || exit 1
    printf '%s\n' "$pw" | make "$name" cat ;;   # to the worlds' machine on stdin, never on a command line
  rename)
    f=$(script owner_rename.py) || exit 1
    on "python3 $f $data/secrets.env $(printf '%q %q' "$2" "$3") $(for w in $worlds; do url "$w"; done | tr '\n' ' ')" || exit 1
    case ",$(key "$(cfg get owners)")," in *",$(key "$2"),"*) echo "owner: $2 is in owners: put $(key "$3") there in config.yaml and run just up" ;; esac ;;
esac
