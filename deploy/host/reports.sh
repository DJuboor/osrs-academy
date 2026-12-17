#!/usr/bin/env bash
# A world's outbox of bug reports and Beta's results (server platform.live.ReportOutbox): each finished <id>.zip in world
# <w>'s data/reports/ (the viewer's: <data_dir>/viewer/data/reports/; the Discord forums': discord/data/reports/, moved by discord.py) is uploaded to $ACADEMY_REPORTS_S3/<w>/<id>.zip
# (config.yaml's reports_s3) and removed here once it is there; one that fails stays for the next run. Credentials: the
# machine's own AWS role (EC2), else secrets.env's REPORTS_AWS_ACCESS_KEY_ID and REPORTS_AWS_SECRET_ACCESS_KEY (a home
# host: the put-only user deploy/aws/aws-setup.sh --reports-host makes). Installed by stack.sh as a cron line (every five
# minutes) when config.yaml names reports_s3; the bucket drops them after 90 days (deploy/aws/aws-setup.sh).
#   ACADEMY_REMOTE=~/osrs-academy ACADEMY_REPORTS_S3=s3://<bucket>/reports deploy/host/reports.sh express
set -uo pipefail
w=$1
root=${ACADEMY_REMOTE:-$HOME/osrs-academy}; root=${root/#\~/$HOME}
dir=$root/$w/data/reports
[ -n "${ACADEMY_REPORTS_S3:-}" ] && [ -d "$dir" ] || exit 0
PATH=$PATH:/usr/local/bin:/snap/bin   # cron's PATH has neither
key() { grep "^REPORTS_AWS_$1=" "$root/secrets.env" 2>/dev/null | cut -d= -f2-; }
if [ -n "$(key ACCESS_KEY_ID)" ]; then
  export AWS_ACCESS_KEY_ID=$(key ACCESS_KEY_ID) AWS_SECRET_ACCESS_KEY=$(key SECRET_ACCESS_KEY) AWS_DEFAULT_REGION=${AWS_DEFAULT_REGION:-us-east-1}
fi
# with a checksum: the bucket's Object Lock (deploy/aws/aws-setup.sh) refuses an upload without one
for f in "$dir"/*.zip; do
  [ -f "$f" ] || continue
  if aws s3 cp --only-show-errors --sse AES256 --checksum-algorithm SHA256 "$f" "${ACADEMY_REPORTS_S3%/}/$w/$(basename "$f")"; then rm -f "$f"
  else echo "reports: could not upload $f" >&2; fi
done
