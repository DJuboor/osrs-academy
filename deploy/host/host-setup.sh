#!/usr/bin/env bash
# A fresh Ubuntu machine (22.04 or later) made ready to run the worlds, and its firewall. Run on that machine as root or
# with sudo, once, and again whenever config.yaml's worlds change (it replaces its own rules):
#   ssh <host> 'sudo bash -s -- <game port> [<game port> ...]' < deploy/host/host-setup.sh
#   ssh <host> 'sudo bash -s -- 43599 43600' < deploy/host/host-setup.sh      # worlds 5 and 6: 43594 + id
# It installs Docker (with Compose v2 and buildx), rsync, sqlite3, python3 and cron, lets the ssh user run Docker and keep
# its user units running (linger), and opens only: ssh, 80 and 443 (the TLS proxy, deploy/README.md) and the game ports given. Everything else the
# stack publishes (each world's agent HTTP 7790 + id and browser transport 53594 + id, the wiki 7810, the viewer 7820,
# the seat server 7840) stays reachable from this machine and its containers only.
# Docker publishes a container's ports ahead of ufw's rules, so ufw alone would leave all of those open: the same list is
# held in Docker's own DOCKER-USER chain, kept in /etc/ufw/after.rules so a reboot or `ufw reload` brings it back.
# CONN_PER_IP (40): the most connections one address may hold to the game ports at once (a small flood's limit; the
# host's own DDoS filtering does the rest). SSH_PORT (22). WAN (the default route's interface).
set -euo pipefail
[ "$(id -u)" = 0 ] || { echo "host-setup: run as root (sudo)"; exit 1; }
[ $# -gt 0 ] || { echo "host-setup: name the game ports to open (43594 + world id), e.g. 43599 43600"; exit 1; }
for p in "$@"; do [[ "$p" =~ ^[0-9]+$ ]] && [ "$p" -ge 43594 ] && [ "$p" -le 43849 ] || { echo "host-setup: $p is not a game port (43594 + world id)"; exit 1; }; done
ports=$(IFS=,; echo "$*")
ssh_port=${SSH_PORT:-22}; per_ip=${CONN_PER_IP:-40}
wan=${WAN:-$(ip -o -4 route show to default | awk '{print $5; exit}')}
[ -n "$wan" ] || { echo "host-setup: no default route: name the public interface (WAN=eth0)"; exit 1; }

export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq docker.io docker-compose-v2 docker-buildx rsync sqlite3 python3 cron openssl ufw >/dev/null
user=${SUDO_USER:-}
[ -z "$user" ] || [ "$user" = root ] || usermod -aG docker "$user"   # stack.sh runs docker as the ssh user
[ ! -d /run/systemd/system ] || systemctl enable -q --now docker cron
# the ssh user's systemd user units run without a login: the host agent (deploy/host/hostagent.py), which stack.sh installs
[ ! -d /run/systemd/system ] || [ -z "$user" ] || [ "$user" = root ] || loginctl enable-linger "$user"
# the AWS CLI (backup.sh's uploads to S3, monitor.py's SNS messages): Ubuntu has no package of it; the snap is Amazon's own
command -v aws >/dev/null || [ -x /snap/bin/aws ] || snap install aws-cli --classic >/dev/null 2>&1 \
  || echo "host-setup: no AWS CLI (snap install aws-cli --classic failed): only backup_s3 and alerts.sns_topic need it"

# what reaches a container from outside: answers to what the containers asked, and new connections to the game ports
# (at most CONN_PER_IP an address; a world's container port is its host port, so the rule names it after Docker's
# address translation); the chain line empties DOCKER-USER, so a second run replaces the first one's rules. First, no
# container on Docker's networks reaches the cloud's metadata service (EC2's role: its one hop limit already keeps the
# answer from them; this keeps the asking too). The host itself, and containers on its own network (the TLS proxy, the
# bridge), go out through OUTPUT, not this chain: deploy/README.md, A public host
f=/etc/ufw/after.rules
sed -i -E '/^# BEGIN (runescape|osrs)-academy$/,/^# END (runescape|osrs)-academy$/d' $f   # its old name's block too
cat >> $f <<EOF
# BEGIN osrs-academy
*filter
:DOCKER-USER - [0:0]
-A DOCKER-USER -d 169.254.169.254 -j DROP
-A DOCKER-USER -i $wan -m conntrack --ctstate RELATED,ESTABLISHED -j RETURN
-A DOCKER-USER -i $wan -p tcp -m multiport --dports $ports -m conntrack --ctstate NEW --ctdir ORIGINAL -m connlimit --connlimit-above $per_ip --connlimit-mask 32 -j DROP
-A DOCKER-USER -i $wan -p tcp -m conntrack --ctstate NEW --ctdir ORIGINAL -m multiport --dports $ports -j RETURN
-A DOCKER-USER -i $wan -j DROP
COMMIT
# END osrs-academy
EOF
ufw default deny incoming >/dev/null
ufw default allow outgoing >/dev/null
ufw allow "$ssh_port/tcp" >/dev/null   # not `limit`: a deploy opens many ssh connections in a row (keys only: sshd's PasswordAuthentication no)
ufw allow 443/tcp >/dev/null
ufw allow 80/tcp >/dev/null    # the TLS proxy answers http only to send it to https (and for a certificate's issue)
# a deploy opens many ssh connections at once (a ship restarts three worlds in the background while it brings the services up):
# sshd's default MaxStartups (10:30:100) drops some of them ("Connection reset": a ship's last step failed)
if [ -d /etc/ssh/sshd_config.d ]; then
  echo "MaxStartups 100:30:200" > /etc/ssh/sshd_config.d/60-deploy.conf
  sshd -t && { systemctl reload ssh 2>/dev/null || systemctl reload sshd 2>/dev/null || true; }
fi
ufw --force enable >/dev/null
ufw reload >/dev/null
ufw status
echo "host-setup: $(docker --version); open from outside on $wan: ssh $ssh_port, 80, 443, game ports $ports"
