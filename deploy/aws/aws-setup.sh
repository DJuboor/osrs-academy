#!/usr/bin/env bash
# Once, from a machine with the AWS CLI and administrator credentials (AWS_PROFILE, or the environment's keys): what a
# worlds' host on EC2 needs for its backups off the machine and for the alarms it cannot raise about itself.
#   deploy/aws/aws-setup.sh --instance i-0123456789abcdef0 --bucket <a new bucket's name> [--email <who is told>] \
#     [--prefix backups] [--region us-east-1] [--name rs-academy] [--probe play.example.org:43600] [--registry <build host>]
#     [--budget-usd 300] [--egress-gb-hour 20] [--operator <the IAM user or role ARN that may assume <name>-operator>]
#     [--reports-host <a home host's ssh name>] [--mail <the site's domain> --mail-host <the website's host's ssh name>]
# Run again after a change: every step looks first and makes only what is missing; the bucket's settings, the role's
# policy and the alarms are written over. It makes, all named <name>-...:
#   - the bucket: private (public access blocked, the owner's objects only, TLS only), versioned, encrypted at rest
#     (SSE-S3), with S3 Object Lock (governance mode): every version is kept 13 days from its upload whatever anyone but
#     an administrator does (an existing bucket gets the lock at its next run here, and keeps it: S3 cannot turn it off),
#     and with this lifecycle, so that no backup outlives 14 days (the privacy page's promise):
#       <prefix>/daily/    every night's archives (deploy/host/backup.sh)   expire after 12 days
#       <prefix>/weekly/, <prefix>/monthly/   the old tiers            expire after 1 day (nothing writes them)
#     an archive's old version (expired) goes 1 day later, once its 13 days' lock is over, and S3 removes what has
#     expired within about a day: 14 days at most; an upload left half-made is dropped after 7; and under reports/ the players'
#     bug reports of a public host (deploy/host/reports.sh: config.yaml's reports_s3), kept 90 days
#   - an SNS topic, <name>-alerts, with the email subscribed (the address confirms it from the message AWS sends);
#     without --email the topic has nobody on it yet: run again with one. Its policy is AWS's default plus AWS Budgets'
#     right to publish to it
#   - a role and instance profile, <name>-host, attached to the instance, which may only: put objects under <prefix>/
#     (backup.sh) and reports/ (reports.sh), get them under reports/ (`just bugs pull|promote`, run there), list those
#     prefixes, publish to the topic (deploy/host/monitor.py's alerts) and pull the images of the registry below. No delete
#     and no overwrite: a broken-into host cannot remove a backup or write over one (a put under <prefix>/ must carry
#     If-None-Match: *, S3's put-only-if-new; backup.sh's names are new every run), and the lock keeps each 13 days; no get of a
#     backup: the bucket's history of every save and password hash is not the host's to read (a restore from the bucket
#     is fetched with the operator's credentials, deploy/README.md); no push: it cannot change an image
#   - the instance's metadata service: IMDSv2 only, its answers one network hop away, so the host's own AWS CLI has the
#     role and the containers (a hop further, on Docker's bridge) do not
#   - an AWS Budget, <name>-monthly, of --budget-usd a month (default 300) for the whole account, told to the topic at
#     50, 80 and 100% of what was spent, and an alarm <name>-egress on the instance's data out above --egress-gb-hour
#     GB in an hour (default 20; a busy day's busiest hour was 1.35): the bill's runaway cases
#   - two alarms on the region's SES reputation, <name>-ses-bounces (over 5% bounced) and <name>-ses-complaints (over
#     0.1%), well under the rates at which AWS pauses the account's sending and with it password recovery
#   - with --operator <ARN>: a role <name>-operator that ARN may assume with MFA only, for the everyday AWS work from a
#     laptop (deploy/aws/aws-operator-policy.json: look at the instance, start and stop it, read its alarms, metrics and the
#     budget, fetch a backup), so the laptop's own credentials need not be an administrator's
#   - with --reports-host <a home host's ssh name>: a user, <name>-reports-put, that may only put objects under reports/
#     of the bucket (its worlds' bug reports, deploy/host/reports.sh: no world files them on GitHub), its
#     key made once and written straight into that host's <data_dir>/secrets.env (REPORTS_AWS_ACCESS_KEY_ID,
#     REPORTS_AWS_SECRET_ACCESS_KEY; the directory is ACADEMY_REMOTE, else ~/osrs-academy): never shown, never here
#   - with --mail <domain> --mail-host <ssh name>: the website's mail through Amazon SES: the domain's identity (DKIM, and
#     mail.<domain> as its MAIL FROM), a user, <name>-ses-send, that may only send as that domain, and its SMTP
#     credentials (its key turned into SES's SMTP password) written straight into that host's <data_dir>/secrets.env
#     (MAIL_USER, MAIL_PASSWORD): never shown, never here. It prints the DNS records the domain needs and whether the
#     account is still in SES's sandbox (there SES mails only addresses verified in it, until AWS grants production access)
#   - two CloudWatch alarms on the instance's own free metrics, told to the topic: <name>-status-check (either status
#     check failing for two minutes, or no data: the machine is stopped or gone) and <name>-system-recover (the host under
#     the instance failed: EC2 moves it to healthy hardware, same address and disk)
#   - with --probe <name>:<port>: a Route 53 health check that opens that port (a world's game port) from outside every 30
#     seconds, and an alarm on it: the one check that sees what players see (us-east-1 only: Route 53's metrics live there)
#   - with --registry <the build host's ssh name>: the images' registry (config.yaml's registry and build_host: the build
#     host builds a commit's images once and pushes them, the instance pulls them and builds nothing; deploy/stack.sh).
#     Seven private ECR repositories, academy, academy-wiki, academy-viewer, academy-web and the research half's academy-rl, academy-agents and academy-orb, each keeping its last 10 images
#     (each scanned on push, ECR's basic scan of their OS packages: free), and a user, <name>-ecr-push, that may
#     only push to those seven. Its access key is made once and written straight into the build host's
#     <data_dir>/secrets.env (ECR_AWS_ACCESS_KEY_ID, ECR_AWS_SECRET_ACCESS_KEY; the directory is ACADEMY_REMOTE, else
#     ~/osrs-academy): never shown, never on this machine's disk
#   - the account's own record and watch: a CloudTrail trail, <name>-trail, of every region's management events with log
#     file validation (a changed or removed log shows in `aws cloudtrail validate-logs`) into a bucket of its own,
#     <name>-trail-<account> (private, TLS only, encrypted, kept 365 days; the host's role has no right to it), and Amazon
#     GuardDuty in the region, its findings of severity 7 and up (high) told to the topic
# It prints the lines for config.yaml at the end. The host uses its role: the build host's is the only key made.
set -euo pipefail
prefix=backups; region=us-east-1; name=rs-academy; instance=""; bucket=""; email=""; probe=""; bhost=""; budget=300; egress=20; operator=""; rhost=""; mail=""; mhost=""
while [ $# -gt 0 ]; do
  case $1 in
    --instance) instance=$2 ;; --bucket) bucket=$2 ;; --email) email=$2 ;; --prefix) prefix=${2%/} ;; --region) region=$2 ;;
    --name) name=$2 ;; --probe) probe=$2 ;; --registry) bhost=$2 ;;
    --budget-usd) budget=$2 ;; --egress-gb-hour) egress=$2 ;; --operator) operator=$2 ;; --reports-host) rhost=$2 ;;
    --mail) mail=$2 ;; --mail-host) mhost=$2 ;;
    *) sed -n '2,7p' "$0"; exit 2 ;;
  esac
  shift 2
done
[ -n "$instance" ] && [ -n "$bucket" ] || { sed -n '2,7p' "$0"; exit 2; }
[ -z "$mail" ] || [ -n "$mhost" ] || { echo "aws-setup: --mail needs --mail-host, the host whose website sends the mail"; exit 2; }
export AWS_DEFAULT_REGION=$region AWS_PAGER=""
account=$(aws sts get-caller-identity --query Account --output text)
echo "aws-setup: account $account, region $region, instance $instance"
aws ec2 describe-instances --instance-ids "$instance" --query 'Reservations[0].Instances[0].InstanceId' --output text >/dev/null

# the bucket
if ! aws s3api head-bucket --bucket "$bucket" >/dev/null 2>&1; then
  if [ "$region" = us-east-1 ]; then aws s3api create-bucket --bucket "$bucket" --object-lock-enabled-for-bucket >/dev/null
  else aws s3api create-bucket --bucket "$bucket" --object-lock-enabled-for-bucket --create-bucket-configuration "LocationConstraint=$region" >/dev/null; fi
  echo "aws-setup: made the bucket $bucket"
fi
aws s3api put-public-access-block --bucket "$bucket" \
  --public-access-block-configuration BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
aws s3api put-bucket-ownership-controls --bucket "$bucket" --ownership-controls 'Rules=[{ObjectOwnership=BucketOwnerEnforced}]'
aws s3api put-bucket-versioning --bucket "$bucket" --versioning-configuration Status=Enabled
# every new version locked 13 days (governance: only an administrator's s3:BypassGovernanceRetention removes one sooner),
# so the 12 days' archive and its day as an old version end together, inside the 14 days. On a bucket made before this
# it turns the lock on (versioning is on above), for good: S3 has no way back
aws s3api put-object-lock-configuration --bucket "$bucket" \
  --object-lock-configuration '{"ObjectLockEnabled":"Enabled","Rule":{"DefaultRetention":{"Mode":"GOVERNANCE","Days":13}}}'
aws s3api put-bucket-encryption --bucket "$bucket" \
  --server-side-encryption-configuration '{"Rules":[{"ApplyServerSideEncryptionByDefault":{"SSEAlgorithm":"AES256"}}]}'
aws s3api put-bucket-policy --bucket "$bucket" --policy "{\"Version\":\"2012-10-17\",\"Statement\":[{\"Sid\":\"TlsOnly\",\"Effect\":\"Deny\",
  \"Principal\":\"*\",\"Action\":\"s3:*\",\"Resource\":[\"arn:aws:s3:::$bucket\",\"arn:aws:s3:::$bucket/*\"],
  \"Condition\":{\"Bool\":{\"aws:SecureTransport\":\"false\"}}}]}"
aws s3api put-bucket-lifecycle-configuration --bucket "$bucket" --lifecycle-configuration "{\"Rules\":[
  {\"ID\":\"daily\",\"Status\":\"Enabled\",\"Filter\":{\"Prefix\":\"$prefix/daily/\"},\"Expiration\":{\"Days\":12}},
  {\"ID\":\"weekly\",\"Status\":\"Enabled\",\"Filter\":{\"Prefix\":\"$prefix/weekly/\"},\"Expiration\":{\"Days\":1}},
  {\"ID\":\"reports\",\"Status\":\"Enabled\",\"Filter\":{\"Prefix\":\"reports/\"},\"Expiration\":{\"Days\":90}},
  {\"ID\":\"monthly\",\"Status\":\"Enabled\",\"Filter\":{\"Prefix\":\"$prefix/monthly/\"},\"Expiration\":{\"Days\":1}},
  {\"ID\":\"old-versions\",\"Status\":\"Enabled\",\"Filter\":{},\"NoncurrentVersionExpiration\":{\"NoncurrentDays\":1},
   \"Expiration\":{\"ExpiredObjectDeleteMarker\":true},\"AbortIncompleteMultipartUpload\":{\"DaysAfterInitiation\":7}}]}"
echo "aws-setup: the bucket $bucket is private, versioned, locked 13 days, encrypted, with its lifecycle under $prefix/ and reports/"

# the topic and who is told
topic=$(aws sns create-topic --name "$name-alerts" --query TopicArn --output text)
if [ -z "$email" ]; then echo "aws-setup: no --email: nobody is told by $topic yet"
elif ! aws sns list-subscriptions-by-topic --topic-arn "$topic" --query 'Subscriptions[].Endpoint' --output text | tr '\t' '\n' | grep -qxF "$email"; then
  aws sns subscribe --topic-arn "$topic" --protocol email --notification-endpoint "$email" >/dev/null
  echo "aws-setup: $email is subscribed to $topic once the message AWS sends there is confirmed"
fi
# AWS's default topic policy (the account's own principals), and AWS Budgets' alerts for this account
aws sns set-topic-attributes --topic-arn "$topic" --attribute-name Policy --attribute-value "{\"Version\":\"2008-10-17\",\"Statement\":[
  {\"Sid\":\"__default_statement_ID\",\"Effect\":\"Allow\",\"Principal\":{\"AWS\":\"*\"},\"Action\":[\"SNS:GetTopicAttributes\",\"SNS:SetTopicAttributes\",
   \"SNS:AddPermission\",\"SNS:RemovePermission\",\"SNS:DeleteTopic\",\"SNS:Subscribe\",\"SNS:ListSubscriptionsByTopic\",\"SNS:Publish\"],
   \"Resource\":\"$topic\",\"Condition\":{\"StringEquals\":{\"AWS:SourceOwner\":\"$account\"}}},
  {\"Sid\":\"Budgets\",\"Effect\":\"Allow\",\"Principal\":{\"Service\":\"budgets.amazonaws.com\"},\"Action\":\"SNS:Publish\",\"Resource\":\"$topic\",
   \"Condition\":{\"StringEquals\":{\"aws:SourceAccount\":\"$account\"}}},
  {\"Sid\":\"GuardDuty\",\"Effect\":\"Allow\",\"Principal\":{\"Service\":\"events.amazonaws.com\"},\"Action\":\"SNS:Publish\",\"Resource\":\"$topic\",
   \"Condition\":{\"ArnEquals\":{\"aws:SourceArn\":\"arn:aws:events:$region:$account:rule/$name-guardduty\"}}}]}"

# the host's role: the backups' prefix, the topic and the images' repositories to pull from, nothing else
repos="academy academy-wiki academy-viewer academy-web academy-rl academy-agents academy-orb"   # deploy/config.py IMAGES and PUBLISHED
arns=$(for r in $repos; do printf '"arn:aws:ecr:%s:%s:repository/%s",' "$region" "$account" "$r"; done); arns="[${arns%,}]"
if ! aws iam get-role --role-name "$name-host" >/dev/null 2>&1; then
  aws iam create-role --role-name "$name-host" --description "The worlds' host: its backups' prefix and its alerts' topic" \
    --assume-role-policy-document '{"Version":"2012-10-17","Statement":[{"Effect":"Allow","Principal":{"Service":"ec2.amazonaws.com"},"Action":"sts:AssumeRole"}]}' >/dev/null
fi
aws iam put-role-policy --role-name "$name-host" --policy-name backups-and-alerts --policy-document "{\"Version\":\"2012-10-17\",\"Statement\":[
  {\"Effect\":\"Allow\",\"Action\":\"s3:PutObject\",\"Resource\":\"arn:aws:s3:::$bucket/$prefix/*\",\"Condition\":{\"Null\":{\"s3:if-none-match\":\"false\"}}},
  {\"Effect\":\"Allow\",\"Action\":\"s3:PutObject\",\"Resource\":\"arn:aws:s3:::$bucket/reports/*\"},
  {\"Effect\":\"Allow\",\"Action\":\"s3:GetObject\",\"Resource\":\"arn:aws:s3:::$bucket/reports/*\"},
  {\"Effect\":\"Allow\",\"Action\":\"s3:ListBucket\",\"Resource\":\"arn:aws:s3:::$bucket\",\"Condition\":{\"StringLike\":{\"s3:prefix\":[\"$prefix/*\",\"reports/*\",\"reports/\"]}}},
  {\"Effect\":\"Allow\",\"Action\":\"sns:Publish\",\"Resource\":\"$topic\"},
  {\"Effect\":\"Allow\",\"Action\":\"ecr:GetAuthorizationToken\",\"Resource\":\"*\"},
  {\"Effect\":\"Allow\",\"Action\":[\"ecr:BatchGetImage\",\"ecr:GetDownloadUrlForLayer\",\"ecr:BatchCheckLayerAvailability\"],\"Resource\":$arns}]}"
if ! aws iam get-instance-profile --instance-profile-name "$name-host" >/dev/null 2>&1; then
  aws iam create-instance-profile --instance-profile-name "$name-host" >/dev/null
  aws iam add-role-to-instance-profile --instance-profile-name "$name-host" --role-name "$name-host"
fi
has=$(aws ec2 describe-iam-instance-profile-associations --filters "Name=instance-id,Values=$instance" "Name=state,Values=associating,associated" \
  --query 'IamInstanceProfileAssociations[0].IamInstanceProfile.Arn' --output text)
case $has in
  */"$name-host") ;;
  None|"") n=0   # a profile just made takes a few seconds to be known to EC2
    until aws ec2 associate-iam-instance-profile --instance-id "$instance" --iam-instance-profile "Name=$name-host" >/dev/null 2>&1; do
      n=$((n + 1)); [ $n -lt 12 ] || { echo "aws-setup: could not attach the profile $name-host to $instance"; exit 1; }; sleep 5
    done ;;
  *) echo "aws-setup: $instance already has another profile ($has): give its role the policy backups-and-alerts of $name-host, or detach it and run again"; exit 1 ;;
esac
echo "aws-setup: $instance has the role $name-host"
# its metadata service: tokens only (IMDSv2), and one hop, so a container (one hop further) cannot reach the role
aws ec2 modify-instance-metadata-options --instance-id "$instance" --http-tokens required --http-put-response-hop-limit 1 --http-endpoint enabled >/dev/null
echo "aws-setup: $instance's metadata: IMDSv2 only, hop limit 1 (the host's role is out of the containers' reach)"

# the operator's everyday role, assumed with MFA (deploy/aws/aws-operator-policy.json, its names filled in)
if [ -n "$operator" ]; then
  if ! aws iam get-role --role-name "$name-operator" >/dev/null 2>&1; then
    aws iam create-role --role-name "$name-operator" --description "Everyday operation of $name: no IAM, no new resources" --max-session-duration 43200 \
      --assume-role-policy-document "{\"Version\":\"2012-10-17\",\"Statement\":[{\"Effect\":\"Allow\",\"Principal\":{\"AWS\":\"$operator\"},\"Action\":\"sts:AssumeRole\",
        \"Condition\":{\"Bool\":{\"aws:MultiFactorAuthPresent\":\"true\"}}}]}" >/dev/null
  fi
  sed -e "s/{account}/$account/g" -e "s/{region}/$region/g" -e "s/{name}/$name/g" -e "s/{instance}/$instance/g" -e "s/{bucket}/$bucket/g" \
    "$(dirname "$0")/aws-operator-policy.json" > "${TMPDIR:-/tmp}/$name-operator.json"
  aws iam put-role-policy --role-name "$name-operator" --policy-name operate --policy-document "file://${TMPDIR:-/tmp}/$name-operator.json"
  rm -f "${TMPDIR:-/tmp}/$name-operator.json"
  echo "aws-setup: $operator may assume $name-operator (arn:aws:iam::$account:role/$name-operator) with MFA"
fi

# the registry: the images' repositories, and the one user that may push to them, its key on the build host only
if [ -n "$bhost" ]; then
  for r in $repos; do
    aws ecr describe-repositories --repository-names "$r" >/dev/null 2>&1 \
      || { aws ecr create-repository --repository-name "$r" --image-tag-mutability IMMUTABLE >/dev/null; echo "aws-setup: made the repository $r"; }
    # a pushed tag is never replaced: a build host's leaked push key can add images but not swap one the worlds pull. A
    # ship's own images (academy, academy-wiki, academy-viewer, academy-web) keep their last 10, each pulled by the ship that pushed it; the research
    # half's, pinned for weeks in deploy/published.json, expire only untagged: over its tags, ten junk pushes expired a
    # pinned tag, which the key could then push again (the deploy also pulls it by digest)
    aws ecr put-image-tag-mutability --repository-name "$r" --image-tag-mutability IMMUTABLE >/dev/null
    aws ecr put-image-scanning-configuration --repository-name "$r" --image-scanning-configuration scanOnPush=true >/dev/null
    case "$r" in academy-rl|academy-agents|academy-orb) keep='{"tagStatus":"untagged","countType":"sinceImagePushed","countUnit":"days","countNumber":1}' ;;
      *) keep='{"tagStatus":"any","countType":"imageCountMoreThan","countNumber":10}' ;; esac
    aws ecr put-lifecycle-policy --repository-name "$r" --lifecycle-policy-text "{\"rules\":[{\"rulePriority\":1,\"description\":\"expiry\",\"selection\":$keep,\"action\":{\"type\":\"expire\"}}]}" >/dev/null
  done
  user=$name-ecr-push
  aws iam get-user --user-name "$user" >/dev/null 2>&1 || aws iam create-user --user-name "$user" >/dev/null
  aws iam put-user-policy --user-name "$user" --policy-name push-images --policy-document "{\"Version\":\"2012-10-17\",\"Statement\":[
    {\"Effect\":\"Allow\",\"Action\":\"ecr:GetAuthorizationToken\",\"Resource\":\"*\"},
    {\"Effect\":\"Allow\",\"Action\":[\"ecr:BatchCheckLayerAvailability\",\"ecr:InitiateLayerUpload\",\"ecr:UploadLayerPart\",\"ecr:CompleteLayerUpload\",\"ecr:PutImage\"],\"Resource\":$arns}]}"
  remote=${ACADEMY_REMOTE:-}; [ -n "$remote" ] || remote='~/osrs-academy'   # the build host's data_dir, named as it is there
  if [ "$(aws iam list-access-keys --user-name "$user" --query 'length(AccessKeyMetadata)' --output text)" != 0 ]; then
    echo "aws-setup: $user has its key already, in $bhost:$remote/secrets.env (a new one: aws iam delete-access-key, its two ECR_AWS_ lines out of that file, then this again)"
  elif ! ssh "$bhost" "! grep -q '^ECR_AWS_' $remote/secrets.env 2>/dev/null"; then
    echo "aws-setup: $bhost does not answer, or its secrets.env has ECR_AWS_ lines of a key $user no longer has: take them out and run again"; exit 1
  else   # the key goes from AWS's answer into the build host's file through pipes only
    aws iam create-access-key --user-name "$user" --query 'AccessKey.[AccessKeyId,SecretAccessKey]' --output text \
      | awk '{ print "ECR_AWS_ACCESS_KEY_ID=" $1; print "ECR_AWS_SECRET_ACCESS_KEY=" $2 }' \
      | ssh "$bhost" "umask 077; mkdir -p $remote; f=$remote/secrets.env; touch \$f; [ -z \"\$(tail -c1 \$f)\" ] || echo >> \$f; cat >> \$f" \
      || { for k in $(aws iam list-access-keys --user-name "$user" --query 'AccessKeyMetadata[].AccessKeyId' --output text); do
             aws iam delete-access-key --user-name "$user" --access-key-id "$k"; done
           echo "aws-setup: $user's key did not reach $bhost and was deleted again"; exit 1; }
    echo "aws-setup: $user's key is in $bhost:$remote/secrets.env and nowhere else"
  fi
  echo "aws-setup: the repositories $repos keep 10 images each; $user may push to them, $name-host pull"
fi

# a home host's bug reports: a user that may only put under reports/, its key on that host only
if [ -n "$rhost" ]; then
  user=$name-reports-put
  aws iam get-user --user-name "$user" >/dev/null 2>&1 || aws iam create-user --user-name "$user" >/dev/null
  aws iam put-user-policy --user-name "$user" --policy-name put-reports --policy-document "{\"Version\":\"2012-10-17\",\"Statement\":[
    {\"Effect\":\"Allow\",\"Action\":\"s3:PutObject\",\"Resource\":\"arn:aws:s3:::$bucket/reports/*\"}]}"
  remote=${ACADEMY_REMOTE:-}; [ -n "$remote" ] || remote='~/osrs-academy'
  if [ "$(aws iam list-access-keys --user-name "$user" --query 'length(AccessKeyMetadata)' --output text)" != 0 ]; then
    echo "aws-setup: $user has its key already, in $rhost:$remote/secrets.env (a new one: aws iam delete-access-key, its two REPORTS_AWS_ lines out of that file, then this again)"
  elif ! ssh "$rhost" "! grep -q '^REPORTS_AWS_' $remote/secrets.env 2>/dev/null"; then
    echo "aws-setup: $rhost does not answer, or its secrets.env has REPORTS_AWS_ lines of a key $user no longer has: take them out and run again"; exit 1
  else   # the key goes from AWS's answer into the host's file through pipes only
    aws iam create-access-key --user-name "$user" --query 'AccessKey.[AccessKeyId,SecretAccessKey]' --output text \
      | awk '{ print "REPORTS_AWS_ACCESS_KEY_ID=" $1; print "REPORTS_AWS_SECRET_ACCESS_KEY=" $2 }' \
      | ssh "$rhost" "umask 077; mkdir -p $remote; f=$remote/secrets.env; touch \$f; [ -z \"\$(tail -c1 \$f)\" ] || echo >> \$f; cat >> \$f" \
      || { for k in $(aws iam list-access-keys --user-name "$user" --query 'AccessKeyMetadata[].AccessKeyId' --output text); do
             aws iam delete-access-key --user-name "$user" --access-key-id "$k"; done
           echo "aws-setup: $user's key did not reach $rhost and was deleted again"; exit 1; }
    echo "aws-setup: $user's key is in $rhost:$remote/secrets.env and nowhere else"
  fi
  echo "aws-setup: $rhost's worlds put their reports under s3://$bucket/reports/ (config.yaml there: reports_s3: s3://$bucket/reports/home)"
fi

# the website's mail: the domain's SES identity, and a user that may only send as it, its SMTP credentials on the site's host only
if [ -n "$mail" ]; then
  aws sesv2 get-email-identity --email-identity "$mail" >/dev/null 2>&1 \
    || { aws sesv2 create-email-identity --email-identity "$mail" >/dev/null; echo "aws-setup: made the SES identity $mail"; }
  aws sesv2 put-email-identity-mail-from-attributes --email-identity "$mail" --mail-from-domain "mail.$mail" --behavior-on-mx-failure USE_DEFAULT_VALUE
  user=$name-ses-send
  aws iam get-user --user-name "$user" >/dev/null 2>&1 || aws iam create-user --user-name "$user" >/dev/null
  aws iam put-user-policy --user-name "$user" --policy-name send-mail --policy-document "{\"Version\":\"2012-10-17\",\"Statement\":[
    {\"Effect\":\"Allow\",\"Action\":\"ses:SendRawEmail\",\"Resource\":\"arn:aws:ses:$region:$account:identity/$mail\"}]}"
  remote=${ACADEMY_REMOTE:-}; [ -n "$remote" ] || remote='~/osrs-academy'
  if [ "$(aws iam list-access-keys --user-name "$user" --query 'length(AccessKeyMetadata)' --output text)" != 0 ]; then
    echo "aws-setup: $user has its key already, in $mhost:$remote/secrets.env (a new one: aws iam delete-access-key, its MAIL_ lines out of that file, then this again)"
  elif ! ssh "$mhost" "! grep -q '^MAIL_' $remote/secrets.env 2>/dev/null"; then
    echo "aws-setup: $mhost does not answer, or its secrets.env has MAIL_ lines already: take them out and run again"; exit 1
  else   # the key goes from AWS's answer into the host's file through pipes only, its secret as SES's SMTP password (AWS's derivation)
    aws iam create-access-key --user-name "$user" --query 'AccessKey.[AccessKeyId,SecretAccessKey]' --output text \
      | python3 -c 'import base64, hashlib, hmac, sys
key, secret = sys.stdin.read().split()
sig = ("AWS4" + secret).encode()
for m in ("11111111", sys.argv[1], "ses", "aws4_request", "SendRawEmail"):
    sig = hmac.new(sig, m.encode(), hashlib.sha256).digest()
print("MAIL_USER=" + key)
print("MAIL_PASSWORD=" + base64.b64encode(bytes([4]) + sig).decode())' "$region" \
      | ssh "$mhost" "umask 077; mkdir -p $remote; f=$remote/secrets.env; touch \$f; [ -z \"\$(tail -c1 \$f)\" ] || echo >> \$f; cat >> \$f" \
      || { for k in $(aws iam list-access-keys --user-name "$user" --query 'AccessKeyMetadata[].AccessKeyId' --output text); do
             aws iam delete-access-key --user-name "$user" --access-key-id "$k"; done
           echo "aws-setup: $user's key did not reach $mhost and was deleted again"; exit 1; }
    echo "aws-setup: $user's SMTP credentials are in $mhost:$remote/secrets.env and nowhere else"
  fi
  echo "aws-setup: $mail's records for SES, at the domain's DNS host:"
  for t in $(aws sesv2 get-email-identity --email-identity "$mail" --query 'DkimAttributes.Tokens' --output text); do
    echo "  CNAME $t._domainkey.$mail  $t.dkim.amazonses.com"; done
  echo "  MX    mail.$mail  10 feedback-smtp.$region.amazonses.com"
  echo "  TXT   mail.$mail  \"v=spf1 include:amazonses.com ~all\""
  echo "  TXT   _dmarc.$mail  \"v=DMARC1; p=quarantine\""
  if [ "$(aws sesv2 get-account --query ProductionAccessEnabled --output text)" = True ]; then echo "aws-setup: SES mails anyone from $region"
  else echo "aws-setup: SES is in its sandbox in $region: it mails only addresses verified there until AWS grants production access"; fi
fi

# the account's record: every region's management events, signed digests (log file validation), in a bucket the host
# cannot reach. CloudTrail writes only with the trail's own name as its source
trail=$name-trail; tbucket=$name-trail-$account
if ! aws s3api head-bucket --bucket "$tbucket" >/dev/null 2>&1; then
  if [ "$region" = us-east-1 ]; then aws s3api create-bucket --bucket "$tbucket" >/dev/null
  else aws s3api create-bucket --bucket "$tbucket" --create-bucket-configuration "LocationConstraint=$region" >/dev/null; fi
fi
aws s3api put-public-access-block --bucket "$tbucket" \
  --public-access-block-configuration BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
aws s3api put-bucket-ownership-controls --bucket "$tbucket" --ownership-controls 'Rules=[{ObjectOwnership=BucketOwnerEnforced}]'
aws s3api put-bucket-encryption --bucket "$tbucket" \
  --server-side-encryption-configuration '{"Rules":[{"ApplyServerSideEncryptionByDefault":{"SSEAlgorithm":"AES256"}}]}'
aws s3api put-bucket-lifecycle-configuration --bucket "$tbucket" --lifecycle-configuration \
  '{"Rules":[{"ID":"trail","Status":"Enabled","Filter":{},"Expiration":{"Days":365},"AbortIncompleteMultipartUpload":{"DaysAfterInitiation":7}}]}'
source_arn="arn:aws:cloudtrail:$region:$account:trail/$trail"
aws s3api put-bucket-policy --bucket "$tbucket" --policy "{\"Version\":\"2012-10-17\",\"Statement\":[
  {\"Sid\":\"TlsOnly\",\"Effect\":\"Deny\",\"Principal\":\"*\",\"Action\":\"s3:*\",\"Resource\":[\"arn:aws:s3:::$tbucket\",\"arn:aws:s3:::$tbucket/*\"],
   \"Condition\":{\"Bool\":{\"aws:SecureTransport\":\"false\"}}},
  {\"Sid\":\"TrailAcl\",\"Effect\":\"Allow\",\"Principal\":{\"Service\":\"cloudtrail.amazonaws.com\"},\"Action\":\"s3:GetBucketAcl\",
   \"Resource\":\"arn:aws:s3:::$tbucket\",\"Condition\":{\"StringEquals\":{\"aws:SourceArn\":\"$source_arn\"}}},
  {\"Sid\":\"TrailWrite\",\"Effect\":\"Allow\",\"Principal\":{\"Service\":\"cloudtrail.amazonaws.com\"},\"Action\":\"s3:PutObject\",
   \"Resource\":\"arn:aws:s3:::$tbucket/AWSLogs/$account/*\",
   \"Condition\":{\"StringEquals\":{\"s3:x-amz-acl\":\"bucket-owner-full-control\",\"aws:SourceArn\":\"$source_arn\"}}}]}"
if [ "$(aws cloudtrail describe-trails --trail-name-list "$trail" --query 'length(trailList)' --output text)" = 0 ]; then
  aws cloudtrail create-trail --name "$trail" --s3-bucket-name "$tbucket" --is-multi-region-trail --enable-log-file-validation >/dev/null
else
  aws cloudtrail update-trail --name "$trail" --s3-bucket-name "$tbucket" --is-multi-region-trail --enable-log-file-validation >/dev/null
fi
aws cloudtrail start-logging --name "$trail"
echo "aws-setup: the trail $trail records every region's management events into $tbucket, validated, kept 365 days"
# GuardDuty here, its high findings (severity 7 and up) to the topic
detector=$(aws guardduty list-detectors --query 'DetectorIds[0]' --output text)
if [ "$detector" = None ] || [ -z "$detector" ]; then
  detector=$(aws guardduty create-detector --enable --finding-publishing-frequency FIFTEEN_MINUTES --query DetectorId --output text)
else
  aws guardduty update-detector --detector-id "$detector" --enable --finding-publishing-frequency FIFTEEN_MINUTES
fi
aws events put-rule --name "$name-guardduty" --description "GuardDuty's high findings to $name-alerts" \
  --event-pattern '{"source":["aws.guardduty"],"detail-type":["GuardDuty Finding"],"detail":{"severity":[{"numeric":[">=",7]}]}}' >/dev/null
aws events put-targets --rule "$name-guardduty" --targets "Id=alerts,Arn=$topic" >/dev/null
echo "aws-setup: GuardDuty ($detector) watches $region; its high findings tell $topic"

# the alarms the machine cannot raise about itself
dim="Name=InstanceId,Value=$instance"
aws cloudwatch put-metric-alarm --alarm-name "$name-status-check" --alarm-description "The worlds' host fails a status check, or is stopped" \
  --namespace AWS/EC2 --metric-name StatusCheckFailed --dimensions "$dim" --statistic Maximum --period 60 --evaluation-periods 2 \
  --threshold 1 --comparison-operator GreaterThanOrEqualToThreshold --treat-missing-data breaching --alarm-actions "$topic" --ok-actions "$topic"
aws cloudwatch put-metric-alarm --alarm-name "$name-system-recover" --alarm-description "The hardware under the worlds' host failed: recover it" \
  --namespace AWS/EC2 --metric-name StatusCheckFailed_System --dimensions "$dim" --statistic Maximum --period 60 --evaluation-periods 2 \
  --threshold 1 --comparison-operator GreaterThanOrEqualToThreshold --alarm-actions "arn:aws:automate:$region:ec2:recover" "$topic"
echo "aws-setup: the alarms $name-status-check and $name-system-recover tell $topic"

# the bill: data out of the instance in an hour, and the account's month
aws cloudwatch put-metric-alarm --alarm-name "$name-egress" --alarm-description "More than $egress GB left the worlds' host in an hour" \
  --namespace AWS/EC2 --metric-name NetworkOut --dimensions "$dim" --statistic Sum --period 3600 --evaluation-periods 1 \
  --threshold "$((egress * 1000000000))" --comparison-operator GreaterThanThreshold --treat-missing-data notBreaching --alarm-actions "$topic" --ok-actions "$topic"
notes=$(for p in 50 80 100; do printf '{"Notification":{"NotificationType":"ACTUAL","ComparisonOperator":"GREATER_THAN","Threshold":%s,"ThresholdType":"PERCENTAGE"},"Subscribers":[{"SubscriptionType":"SNS","Address":"%s"}]},' "$p" "$topic"; done)
spend="{\"BudgetName\":\"$name-monthly\",\"BudgetType\":\"COST\",\"TimeUnit\":\"MONTHLY\",\"BudgetLimit\":{\"Amount\":\"$budget\",\"Unit\":\"USD\"}}"
if aws budgets describe-budget --account-id "$account" --budget-name "$name-monthly" >/dev/null 2>&1; then
  aws budgets update-budget --account-id "$account" --new-budget "$spend"
else
  aws budgets create-budget --account-id "$account" --budget "$spend" --notifications-with-subscribers "[${notes%,}]"
fi
for m in "bounces Reputation.BounceRate 0.05" "complaints Reputation.ComplaintRate 0.001"; do set -- $m
  aws cloudwatch put-metric-alarm --alarm-name "$name-ses-$1" --alarm-description "SES: the mail's $1 rate is over $3 (the website's mail)" \
    --namespace AWS/SES --metric-name "$2" --statistic Maximum --period 3600 --evaluation-periods 1 --threshold "$3" \
    --comparison-operator GreaterThanThreshold --treat-missing-data notBreaching --alarm-actions "$topic" --ok-actions "$topic"
done
echo "aws-setup: the alarms $name-ses-bounces and $name-ses-complaints tell $topic"
echo "aws-setup: the alarm $name-egress (over $egress GB an hour) and the budget $name-monthly (\$$budget: 50, 80, 100%) tell $topic"

if [ -n "$probe" ]; then
  if [ "$region" != us-east-1 ]; then echo "aws-setup: no probe: Route 53's metrics are in us-east-1 and the topic is in $region"
  else
    check=$(aws route53 list-health-checks --query "HealthChecks[?CallerReference=='$name-probe'].Id | [0]" --output text)
    if [ "$check" = None ] || [ -z "$check" ]; then
      check=$(aws route53 create-health-check --caller-reference "$name-probe" --query HealthCheck.Id --output text \
        --health-check-config "Type=TCP,FullyQualifiedDomainName=${probe%:*},Port=${probe##*:},RequestInterval=30,FailureThreshold=3")
      aws route53 change-tags-for-resource --resource-type healthcheck --resource-id "$check" --add-tags "Key=Name,Value=$name-probe"
    fi
    aws cloudwatch put-metric-alarm --alarm-name "$name-probe" --alarm-description "$probe does not answer from outside" \
      --namespace AWS/Route53 --metric-name HealthCheckStatus --dimensions "Name=HealthCheckId,Value=$check" --statistic Minimum --period 60 \
      --evaluation-periods 3 --threshold 1 --comparison-operator LessThanThreshold --treat-missing-data breaching --alarm-actions "$topic" --ok-actions "$topic"
    echo "aws-setup: the health check $check opens $probe from outside; the alarm $name-probe tells $topic"
  fi
fi

cat <<EOF

Into config.yaml, then: just up
  backup_s3: s3://$bucket/$prefix
  reports_s3: s3://$bucket/reports   # a public host: players' bug reports go there, a developer's to GitHub
  alerts: {sns_topic: "$topic"}      # beside discord_webhook, if there is one
EOF
[ -z "$mail" ] || cat <<EOF
  mail: {backend: ses, region: $region}   # from no-reply@<domain>
EOF
[ -z "$bhost" ] || cat <<EOF
  registry: $account.dkr.ecr.$region.amazonaws.com
  build_host: $bhost
EOF
cat <<EOF
And on the host, once: sudo bash -s -- <game ports> < deploy/host/host-setup.sh installs the AWS CLI where it is missing.
EOF
