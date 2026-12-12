#!/usr/bin/env bash
# Nightly backup of a world's state on the worlds' host, as one dated archive under ~/osrs-academy/backups/<world>; the last 14 are
# kept, and none older than 14 days (the privacy page's promise). In it: the player saves, the economy (Grand Exchange), the bot data, the daily and weekly counters
# (serverstore), playerstats, data/academy (the world's preset, co-pilot goals and time, quest-helper drafts,
# fixture states, reports; not the generated knowledge.json and sprites, which every build brings), the small logs
# that are records (data/logs/live: milestones, hiscores snapshots, the agents' names; data/logs/playerlogs.db) and a
# dump of the world's database. Not in it: the chat log, the cache and configs (the build's), Docker's logs, and the
# residents' own state (research/agents' runs/ and characters/). deploy/README.md has the list and the restore steps;
# deploy/host/restore.sh puts an archive back.
# A SQLite database is copied with sqlite3's online backup, so a copy taken while the world writes is whole; without
# sqlite3 on the host it is copied as a file, with a warning.
# Installed by stack.sh as a cron line (04:30 every day); run by hand with: ~/osrs-academy/current-express/deploy/host/backup.sh express
# From the environment, for a world not laid out as stack.sh lays it out: ACADEMY_REMOTE (the worlds' directory),
# ACADEMY_PROJECT (its compose project; default academy-<world>), ACADEMY_DB_CONTAINER (default <project>-db-1) and
# ACADEMY_SECRETS (default <ACADEMY_REMOTE>/secrets.env, its DB_PASSWORD). ACADEMY_BACKUP_COPY_TO, when set, is an rsync destination
# (another disk or machine) each archive is also copied to: without it the backups share a disk with the world.
# ACADEMY_BACKUP_S3 (config.yaml's backup_s3: s3://<bucket>/<prefix>), when set, is where each archive is also uploaded with
# the AWS CLI and whatever credentials the machine has (on EC2 the instance's role: no key on disk), encrypted at rest
# (SSE-S3): <prefix>/daily/<world>/ every night, nothing kept longer: the bucket's lifecycle (deploy/aws/aws-setup.sh) ends
# each archive and its old versions within 14 days. The upload is put-if-new (If-None-Match: *, which the host's role
# requires there, so a broken-into host cannot write over an archive) in one request: an archive up to 5 GB. The log says what was uploaded and its size.
# Every run leaves <backups>/<world>/status (at, ok, archive, bytes, s3, note), which deploy/host/monitor.py reads: a run that
# failed, a dump that is missing or cut short, or an upload or copy that failed is an alert, as is no run in 26 hours.
set -euo pipefail
umask 077   # an archive holds every save and the accounts' password hashes: the host's owner's only
world=${1:-express}
root=${ACADEMY_REMOTE:-$HOME/osrs-academy}
stamp=$(date +%Y-%m-%d-%H%M%S)   # a new name every run: the bucket takes no upload over an archive it has
dest=$root/backups/$world
data=$root/$world/data
mkdir -p "$dest"; chmod 700 "$dest"
work=$(mktemp -d)
name=$world-$stamp.tar.gz; s3state=none; note=""
finish() {  # however the run ends
  local rc=$?
  rm -rf "$work"
  [ $rc = 0 ] || [ -n "$note" ] || note="the run stopped early (exit $rc)"
  printf 'at=%s\nok=%s\narchive=%s\nbytes=%s\ns3=%s\nnote=%s\n' "$(date +%s)" "$([ $rc = 0 ] && echo 1 || echo 0)" "$name" \
    "$([ ! -f "$dest/$name" ] || wc -c < "$dest/$name" | tr -d ' ')" "$s3state" "$note" > "$dest/status"
}
trap finish EXIT
warn() { echo "backup: WARNING: $1" >&2; note="${note:+$note; }$1"; failed=1; }
for d in players eco botdata serverstore playerstats academy logs/live; do
  [ -d "$data/$d" ] || continue
  mkdir -p "$work/$d"
  # databases are copied below; a save's temp file is a write in progress
  # and never the host's secrets: the tokens and the login key are placed again by every up (stack.sh)
  rsync -a --exclude '*.db' --exclude '*.db-*' --exclude '*.json.tmp' --exclude '/knowledge.json' --exclude '/sprites' --exclude 'fights-*' \
    --exclude '/operator.token' --exclude '/research.token' --exclude '/update.token' --exclude '/signup.token' --exclude '/login-rsa.pem' "$data/$d/" "$work/$d/"
done
for db in "$data"/eco/*.db "$data"/logs/playerlogs.db; do
  [ -f "$db" ] || continue
  to=$work/${db#"$data"/}
  mkdir -p "$(dirname "$to")"
  if ! { command -v sqlite3 >/dev/null && sqlite3 -readonly "$db" ".backup '$to'"; }; then
    echo "backup: WARNING: no sqlite3 online backup of $db (sqlite3 missing or failed); copied as a file, which may be torn if the world wrote meanwhile" >&2
    cp -a "$db" "$to"
  fi
done
# a world whose database cannot be dumped still gets its files archived; the run then ends as failed
failed=0
# the password goes in the environment, not on a command line every user of the host can list
if ! MYSQL_PWD="$(grep '^DB_PASSWORD=' "${ACADEMY_SECRETS:-$root/secrets.env}" | cut -d= -f2-)" docker exec -e MYSQL_PWD "${ACADEMY_DB_CONTAINER:-${ACADEMY_PROJECT:-academy-$world}-db-1}" mariadb-dump -uroot --all-databases --single-transaction > "$work/db.sql"; then
  warn "the accounts database of $world was not dumped; this archive has no db.sql"
  rm -f "$work/db.sql"
elif ! tail -c 200 "$work/db.sql" | grep -q 'Dump completed'; then   # mariadb-dump's last line: without it the dump was cut short
  warn "the accounts database dump of $world is not whole (no 'Dump completed' at its end)"
fi
tar -C "$work" -czf "$dest/$name" .
if [ -f "$work/db.sql" ] && ! tar -tzf "$dest/$name" ./db.sql >/dev/null 2>&1; then warn "the archive does not list its db.sql"; fi
ls -1t "$dest"/*.tar.gz | tail -n +15 | xargs -r rm -f
find "$dest" -maxdepth 1 -name '*.tar.gz' -mtime +13 -delete   # and none past 14 days, however many runs there were
size=$(du -h "$dest/$name" | cut -f1)
echo "$dest/$name $size"
if [ -n "${ACADEMY_BACKUP_COPY_TO:-}" ]; then
  rsync -a "$dest/$name" "$ACADEMY_BACKUP_COPY_TO/" || warn "could not copy the archive to $ACADEMY_BACKUP_COPY_TO"
fi
if [ -n "${ACADEMY_BACKUP_S3:-}" ]; then
  PATH=$PATH:/usr/local/bin:/snap/bin   # cron's PATH has neither
  s3state=uploaded
  to=${ACADEMY_BACKUP_S3%/}/daily/$world/$name; key=${to#s3://}
  # a checksum, which the bucket's Object Lock asks of every upload
  if aws s3api put-object --bucket "${key%%/*}" --key "${key#*/}" --body "$dest/$name" --server-side-encryption AES256 \
      --if-none-match '*' --checksum-algorithm SHA256 >/dev/null; then echo "backup: uploaded $to $size"
  else s3state=failed; warn "could not upload the archive to $to"; fi
fi
exit $failed
