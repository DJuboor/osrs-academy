#!/usr/bin/env bash
# Put a world's state back from one of backup.sh's archives: `restore.sh <world> <archive.tar.gz> [--db]`, on the
# machine the world runs on. The world's server must be stopped (`docker compose -p academy-<world> stop server` in
# its directory); a running world is refused, since it would write its own state over the restored one at its next save.
# What the archive holds replaces what the world has: players, eco, botdata, serverstore and playerstats are replaced
# whole; academy and logs/live are laid over what is there (the build's own files in data/academy stay). What was there
# before is kept beside the data as <world>/data.before-restore-<stamp>/, so a wrong restore can be undone.
# The accounts database (the archive's db.sql) is loaded only with --db, into the world's running db container: it
# replaces every account's password and rights with the archive's. Without --db the script says how.
# From S3 (backup.sh's ACADEMY_BACKUP_S3): `restore.sh <world> --list` lists the world's archives on this disk and in the
# bucket, newest last; an archive named as s3://... is fetched first (to a temporary directory, removed afterwards) with
# the AWS CLI and the machine's own credentials. The bucket is ACADEMY_BACKUP_S3, else the backup_s3 of <ACADEMY_REMOTE>/monitor.json.
# deploy/README.md has the steps in order. Environment as backup.sh: ACADEMY_REMOTE, ACADEMY_PROJECT,
# ACADEMY_SERVER_CONTAINER, ACADEMY_DB_CONTAINER, ACADEMY_SECRETS.
set -euo pipefail
umask 077   # an archive holds every save and the accounts' password hashes
PATH=$PATH:/usr/local/bin:/snap/bin   # the AWS CLI's
usage="usage: restore.sh <world> <archive.tar.gz | s3://bucket/prefix/tier/world/archive.tar.gz> [--db]; restore.sh <world> --list"
world=${1:?$usage}
archive=${2:?$usage}
root=${ACADEMY_REMOTE:-$HOME/osrs-academy}
project=${ACADEMY_PROJECT:-academy-$world}
server=${ACADEMY_SERVER_CONTAINER:-$project-server-1}
dbc=${ACADEMY_DB_CONTAINER:-$project-db-1}
data=$root/$world/data
if [ "$archive" = --list ]; then
  ls -1tr "$root/backups/$world"/*.tar.gz 2>/dev/null || echo "restore: no archive of $world on this disk"
  s3=${ACADEMY_BACKUP_S3:-$(sed -n 's/.*"backup_s3": *"\([^"]*\)".*/\1/p' "$root/monitor.json" 2>/dev/null)}
  [ -n "$s3" ] || { echo "restore: no bucket (ACADEMY_BACKUP_S3, or config.yaml's backup_s3 and just up)"; exit 0; }
  for tier in monthly weekly daily; do   # date, time, bytes, then the name to give this script
    aws s3 ls "${s3%/}/$tier/$world/" | awk -v p="${s3%/}/$tier/$world/" '$4 != "" {printf "%s %s %6.0f MB  %s%s\n", $1, $2, $3 / 1e6, p, $4}'
  done
  exit 0
fi
tmp=$(mktemp -d); work=$tmp/x; mkdir "$work"
trap 'rm -rf "$tmp"' EXIT
if [[ $archive == s3://* ]]; then
  mkdir "$tmp/fetched"
  # an EC2 host's own role may list the backups but not read them (deploy/aws/aws-setup.sh)
  aws s3 cp --only-show-errors "$archive" "$tmp/fetched/" || { echo "restore: could not fetch $archive (an EC2 host's role may not read the backups: fetch it with the operator's credentials, deploy/README.md Restore steps)" >&2; exit 1; }
  archive=$tmp/fetched/$(basename "$archive")
  echo "fetched $(basename "$archive") $(du -h "$archive" | cut -f1)"
fi
[ -f "$archive" ] || { echo "restore: no archive $archive" >&2; exit 1; }
[ -d "$data" ] || { echo "restore: no world at $root/$world (deploy it first, then stop its server)" >&2; exit 1; }
if [ "$(docker inspect -f '{{.State.Running}}' "$server" 2>/dev/null)" = true ]; then
  echo "restore: $server is running; stop it first: docker stop $server" >&2; exit 1
fi
tar -C "$work" -xzf "$archive"
[ -d "$work/academy" ] || [ ! -d "$work/lab" ] || mv "$work/lab" "$work/academy"   # an archive from before the rename holds data/lab
before=$root/$world/data.before-restore-$(date +%Y-%m-%d-%H%M%S)
for d in players eco botdata serverstore playerstats; do
  [ -d "$work/$d" ] || continue
  if [ -d "$data/$d" ]; then mkdir -p "$before"; mv "$data/$d" "$before/$d"; fi
  cp -a "$work/$d" "$data/$d"
  echo "restored $d"
done
# the files the build ships in data/academy (its build.txt, presets, chat filter: this script's own tree's) stay the build's,
# as `up` leaves them; the archive's older copies of them would run until the next up (a restore once said the archive's build)
ours=$(cd "$(dirname "$0")/../.." && pwd)/server/data/academy
[ ! -d "$ours" ] || (cd "$ours" && find . -type f | sed 's#^\.##') > "$tmp/ours"
for d in academy logs/live; do
  [ -d "$work/$d" ] || continue
  if [ -d "$data/$d" ]; then mkdir -p "$before/$(dirname "$d")"; cp -a "$data/$d" "$before/$d"; fi
  mkdir -p "$data/$d"
  if [ "$d" = academy ] && [ -s "$tmp/ours" ]; then rsync -a --exclude-from="$tmp/ours" "$work/$d/" "$data/$d/"
  else cp -a "$work/$d/." "$data/$d/"; fi
  echo "restored $d (laid over what was there$([ "$d" != academy ] || [ ! -s "$tmp/ours" ] || echo ", the build's own files kept"))"
done
if [ -f "$work/logs/playerlogs.db" ]; then
  if [ -f "$data/logs/playerlogs.db" ]; then mkdir -p "$before/logs"; mv "$data/logs/playerlogs.db" "$before/logs/"; fi
  mkdir -p "$data/logs"; cp -a "$work/logs/playerlogs.db" "$data/logs/"
  echo "restored logs/playerlogs.db"
fi
[ ! -d "$before" ] || echo "what was there before is in $before"
if [ -f "$work/db.sql" ]; then
  if [ "${3:-}" = --db ]; then
    # the dump is --all-databases: its `mysql` schema is the database server's own (its users and their passwords, as the
    # machine that made it had them), so it is left out: loaded, it locked this machine's secrets.env out of its database
    # at the next restart and dropped the worlds' user, `game`
    awk '/^-- Current Database: /{skip = ($0 == "-- Current Database: `mysql`")} !skip' "$work/db.sql" \
      | MYSQL_PWD="$(grep '^DB_PASSWORD=' "${ACADEMY_SECRETS:-$root/secrets.env}" | cut -d= -f2-)" docker exec -i -e MYSQL_PWD "$dbc" mariadb -uroot
    echo "restored the accounts database into $dbc"
  else
    echo "the accounts database was not touched; to load the archive's: rerun with --db (the db container $dbc must be running)"
  fi
fi
echo "start the world again: docker start $server"
