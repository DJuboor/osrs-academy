#!/usr/bin/env bash
# The load generator's own addresses, one for each client, and the firewall's way in for them: a world counts every
# per-address limit (deploy/README.md, Load test) by the caller's address, so a crowd from one address meets them all.
# Linux, as root (sudo). The block is RFC 2544's benchmarking range, never routed on the internet.
#   fw.sh up [count] [first]      on the generator: count addresses from first (400, 198.18.0.1) on a dummy interface
#   fw.sh down                    on the generator: the interface and its addresses gone
#   fw.sh route <generator> [count] [first]   on the worlds' host, when the generator is another machine on its LAN:
#                                 the answers to the block go back by it
#   fw.sh unroute [count] [first] on the worlds' host: that route gone
#   fw.sh open [count] [first]    on the worlds' host: the block passes its firewall (DOCKER-USER, host-setup.sh) ahead of
#                                 the per-address connection limit; the world's own limits still apply
#   fw.sh close [count] [first]   on the worlds' host: that rule gone
# loadtest.py mcp --source <first> gives AI first+i the address first+i.
set -euo pipefail
cmd=${1:-}; shift || true
case "$cmd" in up|down|route|unroute|open|close) ;; *) sed -n '2,13p' "$0"; exit 1 ;; esac
[ "$(id -u)" = 0 ] || { echo "fw.sh: run as root (sudo)"; exit 1; }
IF=loadsrc

ip2n() { local IFS=.; set -- $1; echo $(( ($1 << 24) + ($2 << 16) + ($3 << 8) + $4 )); }
n2ip() { echo "$(( $1 >> 24 & 255 )).$(( $1 >> 16 & 255 )).$(( $1 >> 8 & 255 )).$(( $1 & 255 ))"; }
# the smallest CIDR block holding count addresses from first
block() {
  local count=$1 first; first=$(ip2n "$2")
  local last=$(( first + count - 1 )) bits=32
  while [ $(( first >> (32 - bits) )) -ne $(( last >> (32 - bits) )) ]; do bits=$(( bits - 1 )); done
  echo "$(n2ip $(( first >> (32 - bits) << (32 - bits) )))/$bits"
}

case "$cmd" in
  up)
    count=${1:-400}; first=${2:-198.18.0.1}; f=$(ip2n "$first")
    ip link show $IF >/dev/null 2>&1 || ip link add $IF type dummy
    ip link set $IF up
    for ((i = 0; i < count; i++)); do echo "addr replace $(n2ip $(( f + i )))/32 dev $IF"; done | ip -batch -
    echo "fw.sh: $count addresses on $IF, $first to $(n2ip $(( f + count - 1 ))) ($(block "$count" "$first"))" ;;
  down)
    ip link del $IF 2>/dev/null || true
    echo "fw.sh: $IF gone" ;;
  route)
    gen=${1:?name the generator by its address}; b=$(block "${2:-400}" "${3:-198.18.0.1}")
    ip route replace "$b" via "$gen"
    echo "fw.sh: $b via $gen" ;;
  unroute)
    b=$(block "${1:-400}" "${2:-198.18.0.1}")
    ip route del "$b" 2>/dev/null || true
    echo "fw.sh: no route for $b" ;;
  open)
    b=$(block "${1:-400}" "${2:-198.18.0.1}")
    iptables -C DOCKER-USER -s "$b" -j RETURN 2>/dev/null || iptables -I DOCKER-USER 1 -s "$b" -j RETURN
    echo "fw.sh: $b passes DOCKER-USER (until fw.sh close, or the next ufw reload)" ;;
  close)
    b=$(block "${1:-400}" "${2:-198.18.0.1}")
    while iptables -D DOCKER-USER -s "$b" -j RETURN 2>/dev/null; do :; done
    echo "fw.sh: $b closed" ;;
esac
