"""deploy/aws/aws.py (`just aws`) and aws-setup.sh: run against a stand-in for the aws CLI that keeps its own account, so
nothing is made."""

import base64
import hashlib
import hmac
import importlib.util
import json
import os
import subprocess
import sys
from pathlib import Path

import pytest
import yaml

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("aws_stack", ROOT / "deploy/aws/aws.py")
stack = importlib.util.module_from_spec(spec)
spec.loader.exec_module(stack)
MODULUS = "AB" * 64


class Account:
    """The aws CLI's answers for one account: what `up` makes is kept, so a second run sees it."""

    def __init__(self):
        self.calls: list[list[str]] = []
        self.keys, self.groups, self.instances, self.addresses, self.zones = [], [], [], [], []

    def __call__(self, *args: str, region: str = "") -> object:
        a = list(args)
        self.calls.append(a)
        op = a[1] if a[0] in ("ec2", "route53") else a[0]
        opt = lambda k: a[a.index(k) + 1]
        tagged = lambda spec: [{"Key": "Name", "Value": spec.split("Value=")[1].split("}")[0]}, {"Key": "ManagedBy", "Value": stack.TAG}]
        if a[:2] == ["sts", "get-caller-identity"]:
            return {"Account": "123456789012"}
        if op == "describe-key-pairs":
            return {"KeyPairs": self.keys}
        if op == "create-key-pair":
            self.keys.append({"KeyName": opt("--key-name")})
            return {"KeyMaterial": "-----BEGIN KEY-----\n"}
        if op == "describe-vpcs":
            return {"Vpcs": [{"VpcId": "vpc-1"}]}
        if op == "describe-security-groups":
            return {"SecurityGroups": self.groups}
        if op == "create-security-group":
            self.groups.append({"GroupId": "sg-1", "IpPermissions": []})
            return {"GroupId": "sg-1"}
        if op == "authorize-security-group-ingress":
            self.groups[0]["IpPermissions"].append({"FromPort": int(opt("--port")), "IpRanges": [{"CidrIp": opt("--cidr")}]})
            return None
        if op == "describe-instances":
            return {"Reservations": [{"Instances": [i]} for i in self.instances if i["State"]["Name"] != "terminated"]}
        if op == "run-instances":
            i = {"InstanceId": "i-0new", "InstanceType": opt("--instance-type"), "State": {"Name": "pending"}, "Tags": tagged(opt("--tag-specifications"))}
            self.instances.append(i)
            return {"Instances": [i]}
        if op == "wait":
            for i in self.instances:
                i["State"]["Name"] = "running" if a[2] == "instance-running" else i["State"]["Name"]
            return None
        if op in ("start-instances", "stop-instances", "terminate-instances"):
            self.instances[0]["State"]["Name"] = {"start-instances": "pending", "stop-instances": "stopped"}.get(op, "terminated")
            return None
        if op == "describe-addresses":
            f = opt("--filters")
            if f.startswith("Name=instance-id"):
                return {"Addresses": [e for e in self.addresses if e.get("InstanceId") == f.split("=")[-1]]}
            return {"Addresses": [e for e in self.addresses if any(t["Key"] == "ManagedBy" for t in e.get("Tags", []))]}
        if op == "allocate-address":
            e = {"AllocationId": "eipalloc-1", "PublicIp": "203.0.113.9", "Tags": tagged(opt("--tag-specifications"))}
            self.addresses.append(e)
            return e
        if op == "associate-address":
            self.addresses[0].update(InstanceId=opt("--instance-id"), AssociationId="eipassoc-1")
            return None
        if op in ("disassociate-address", "release-address"):
            self.addresses[:] = [] if op == "release-address" else self.addresses
            return None
        if op == "list-hosted-zones-by-name":
            return {"HostedZones": self.zones}
        if op == "change-resource-record-sets":
            return None
        raise AssertionError(f"no stand-in for aws {' '.join(a)}")


@pytest.fixture
def run(tmp_path, monkeypatch):
    """`run(*argv)` runs aws.py with the stand-in account; returns (account, commands run here, the config's path)."""
    account, here = Account(), []
    monkeypatch.setattr(stack, "aws", account)
    monkeypatch.setattr(stack, "sh", lambda *cmd, stdin=None, env=None, check=True: here.append(list(cmd)) or 0)
    monkeypatch.setattr(stack, "output", lambda *cmd, env=None: here.append(list(cmd)) or f'login_modulus: "{MODULUS}"   # into config.yaml')
    monkeypatch.setattr(stack, "my_address", lambda: "198.51.100.7")
    monkeypatch.setattr(stack.shutil, "which", lambda name: "/usr/bin/mvn")
    monkeypatch.setenv("RA_CONFIG", str(tmp_path / "config.aws.yaml"))

    def go(*argv: str) -> tuple:
        stack.main(list(argv), home=tmp_path)
        return account, here, tmp_path / "config.aws.yaml"
    return go


def test_up_makes_the_host_its_config_and_ships_and_a_second_up_makes_nothing_new(run, tmp_path):
    # Given an account with nothing of the stack's, and the client signing key here
    (tmp_path / ".config/osrs-academy").mkdir(parents=True)
    (tmp_path / ".config/osrs-academy/client-signing.pem").write_text("key")
    account, here, path = run("up", "--domain", "example.org", "--email", "me@example.org")
    made = [c[1] for c in account.calls if c[0] == "ec2" and c[1].startswith(("create", "run", "allocate", "associate"))]
    # Then it made the key, the group, the instance, the address and its association, once each
    assert made == ["create-key-pair", "create-security-group", "run-instances", "allocate-address", "associate-address"]
    run_args = next(c for c in account.calls if c[1] == "run-instances")
    assert run_args[run_args.index("--instance-type") + 1] == "r6a.xlarge" and run_args[run_args.index("--image-id") + 1] == stack.AMI
    assert (tmp_path / ".ssh/osrs-academy").stat().st_mode & 0o777 == 0o600
    # and the group lets in ssh from here only, the web and the public world's game port from anywhere
    rules = {(p["FromPort"], p["IpRanges"][0]["CidrIp"]) for p in account.groups[0]["IpPermissions"]}
    assert rules == {(22, "198.51.100.7/32"), (80, "0.0.0.0/0"), (443, "0.0.0.0/0"), (43600, "0.0.0.0/0")}
    # and the config names the host by ssh, its domain, the dev world on loopback, the backups, the login key, the instance
    cfg = yaml.safe_load(path.read_text())
    assert cfg["host"] == "osrs-academy" and cfg["address"] == "play.example.org" and cfg["domain"] == "example.org"
    assert cfg["worlds"]["dev"]["bind"] == "127.0.0.1" and cfg["login_modulus"] == MODULUS
    assert cfg["backup_s3"] == "s3://osrs-academy-backups-123456789012/backups"
    assert cfg["aws"] == {"name": "osrs-academy", "region": "us-east-1", "instance": "i-0new"}
    assert "HostName 203.0.113.9" in (tmp_path / ".ssh/config").read_text()
    # and the host was made ready (its firewall's game ports), its backups and alarms, then the commit shipped
    assert ["ssh", "osrs-academy", "sudo bash -s -- 43600"] in here
    setup = next(c for c in here if c[0] == "deploy/aws/aws-setup.sh")
    assert setup[setup.index("--bucket") + 1] == "osrs-academy-backups-123456789012" and "me@example.org" in setup
    assert setup[setup.index("--probe") + 1] == "play.example.org:43600"
    assert here[-1] == ["deploy/ship/ship.sh", "just aws up"]
    # When it runs again
    n = len(account.calls)
    run("up")
    # Then nothing new is made and it ships again, the login key not asked for twice
    assert not [c for c in account.calls[n:] if c[0] == "ec2" and c[1].startswith(("create", "run", "allocate"))]
    assert sum(c == ["deploy/stack.sh", "login-key"] for c in here) == 1 and here[-1][0] == "deploy/ship/ship.sh"


def test_up_without_the_client_signing_key_starts_the_stack_instead_of_shipping(run):
    # Given Maven here but no client signing key (a stranger's first run: ship.sh would refuse)
    _, here, _ = run("up")
    # Then the stack is started without the players' client
    assert here[-1][0] == "deploy/stack.sh" and here[-1][1] == "up"
    assert not any(c[0] == "deploy/ship/ship.sh" for c in here)


def test_up_refuses_a_config_it_did_not_make_and_takes_a_named_instance_as_it_is(run, tmp_path):
    # Given a config of a host made by hand, with no aws: keys
    path = tmp_path / "config.aws.yaml"
    path.write_text("host: rs\naddress: 192.0.2.4\nworlds:\n  express: {id: 6}\n  dev: {id: 7, bind: 127.0.0.1}\n")
    # Then up refuses: it would make a second host
    with pytest.raises(SystemExit, match="no aws: keys"):
        run("up")
    # When the config names its instance, which this did not make and which has its own address
    path.write_text(path.read_text() + 'login_modulus: "AA"\naws: {instance: i-0old, name: mine}\n')
    account = Account()
    account.instances.append({"InstanceId": "i-0old", "InstanceType": "m6a.large", "State": {"Name": "running"}, "Tags": []})
    account.addresses.append({"AllocationId": "eipalloc-9", "PublicIp": "192.0.2.4", "InstanceId": "i-0old"})
    stack.aws = account
    stack.main(["up", "--no-ship"], home=tmp_path)
    # Then it makes no key, group, instance or address, leaves ~/.ssh/config alone and sets up the host it names
    assert not [c for c in account.calls if c[0] == "ec2" and c[1].startswith(("create", "run", "allocate", "associate", "authorize"))]
    assert not (tmp_path / ".ssh/config").exists()
    assert yaml.safe_load(path.read_text())["aws"]["instance"] == "i-0old"


def test_down_asks_then_stops_and_terminate_releases_the_address(run, monkeypatch):
    account, _, path = run("up", "--no-ship")
    # When down is not confirmed
    monkeypatch.setattr("builtins.input", lambda prompt: "no")
    with pytest.raises(SystemExit, match="not confirmed"):
        stack.main(["down"])
    assert account.instances[0]["State"]["Name"] == "running"
    # When it is: stopped, the address kept
    monkeypatch.setattr("builtins.input", lambda prompt: "osrs-academy")
    stack.main(["down"])
    assert account.instances[0]["State"]["Name"] == "stopped" and account.addresses
    # and --terminate --yes ends it and releases the address it made
    stack.main(["down", "--terminate", "--yes"])
    assert account.instances[0]["State"]["Name"] == "terminated" and not account.addresses
    assert ["ec2", "release-address", "--allocation-id", "eipalloc-1"] in account.calls


def test_a_domain_in_route53_gets_its_records(run):
    account = Account()
    account.zones.append({"Id": "/hostedzone/Z1", "Name": "example.org."})
    stack.aws = account
    stack.records("example.org", "203.0.113.9", "us-east-1")
    change = json.loads(next(c for c in account.calls if c[1] == "change-resource-record-sets")[-1])
    assert {r["ResourceRecordSet"]["Name"] for r in change["Changes"]} == {
        "example.org", "www.example.org", "wiki.example.org", "play.example.org", "*.play.example.org"}


SETUP_AWS = """#!{python}
# the aws CLI for aws-setup.sh: each call's arguments a JSON line in $STUB/aws.log; a new account (no bucket yet)
import json, os, sys
a = sys.argv[1:]
with open(os.environ["STUB"] + "/aws.log", "a") as f:
    f.write(json.dumps(a) + "\\n")
if a[:2] == ["s3api", "head-bucket"] or (a[:2] == ["sesv2", "get-email-identity"] and "--query" not in a):
    sys.exit(1)
print({"get-caller-identity": "123456789012", "create-topic": "arn:aws:sns:us-east-1:123456789012:rs-academy-alerts",
       "describe-iam-instance-profile-associations": "arn:aws:iam::123456789012:instance-profile/rs-academy-host",
       "describe-trails": "0", "create-detector": "d1", "list-access-keys": "0",
       "create-access-key": "AKIDEXAMPLE\\tsecretEXAMPLE"}.get(a[1], ""))
"""
# ssh for aws-setup.sh: what a host's secrets.env is given lands in $STUB/<host>.env; every other command passes
SETUP_SSH = """#!{python}
import os, sys
if "cat >>" in sys.argv[-1]:
    open(os.environ["STUB"] + "/" + sys.argv[1] + ".env", "a").write(sys.stdin.read())
"""


def setup_calls(tmp_path, *args: str) -> list:
    """aws-setup.sh run on a new account with `args`: every aws call it made, as its arguments."""
    for name, stub in (("aws", SETUP_AWS), ("ssh", SETUP_SSH)):
        (tmp_path / name).write_text(stub.replace("{python}", sys.executable))
        (tmp_path / name).chmod(0o755)
    r = subprocess.run(["bash", str(ROOT / "deploy/aws/aws-setup.sh"), "--instance", "i-1", "--bucket", "b", *args], capture_output=True,
                       text=True, env={**os.environ, "PATH": f"{tmp_path}:{os.environ['PATH']}", "STUB": str(tmp_path)})
    assert r.returncode == 0, r.stdout + r.stderr
    return [json.loads(l) for l in (tmp_path / "aws.log").read_text().splitlines()]


def test_the_backups_bucket_locks_each_archive_and_the_host_may_write_over_none(tmp_path):
    # Given a new account, when aws-setup.sh makes the bucket and the host's role
    calls = setup_calls(tmp_path)
    call = lambda op: next(c for c in calls if c[1] == op)
    arg = lambda op, key: json.loads(call(op)[call(op).index(key) + 1])
    # Then the bucket is made with Object Lock, each version kept 13 days (governance: an administrator may still remove one)
    assert "--object-lock-enabled-for-bucket" in call("create-bucket")
    lock = arg("put-object-lock-configuration", "--object-lock-configuration")
    assert lock == {"ObjectLockEnabled": "Enabled", "Rule": {"DefaultRetention": {"Mode": "GOVERNANCE", "Days": 13}}}
    # and a night's archive, as the current version and then an old one, is gone in time for the 14 days' promise (S3 takes
    # up to a day more), not before its lock ends
    rules = {r["ID"]: r for r in arg("put-bucket-lifecycle-configuration", "--lifecycle-configuration")["Rules"]}
    assert rules["daily"]["Expiration"]["Days"] + rules["old-versions"]["NoncurrentVersionExpiration"]["NoncurrentDays"] == 13
    # and the host's role may put a backup only where none is (If-None-Match: *), and may delete nothing
    policy = arg("put-role-policy", "--policy-document")["Statement"]
    puts = {s["Resource"]: s.get("Condition") for s in policy if s["Action"] == "s3:PutObject"}
    assert puts == {"arn:aws:s3:::b/backups/*": {"Null": {"s3:if-none-match": "false"}}, "arn:aws:s3:::b/reports/*": None}
    assert not any("Delete" in a for s in policy for a in ([s["Action"]] if isinstance(s["Action"], str) else s["Action"]))


def test_the_account_keeps_a_validated_trail_runs_guardduty_and_scans_each_image(tmp_path):
    # Given a new account, when aws-setup.sh runs with a registry
    calls = setup_calls(tmp_path, "--registry", "builder")
    made = lambda op: [c for c in calls if c[1] == op]
    # Then a trail of every region with signed digests goes to a bucket of its own, which only CloudTrail writes
    (trail,) = made("create-trail")
    assert {"--is-multi-region-trail", "--enable-log-file-validation"} <= set(trail)
    tbucket = trail[trail.index("--s3-bucket-name") + 1]
    assert tbucket == "rs-academy-trail-123456789012" and ["cloudtrail", "start-logging", "--name", "rs-academy-trail"] in calls
    policy = next(json.loads(c[c.index("--policy") + 1]) for c in made("put-bucket-policy") if tbucket in c)["Statement"]
    assert {s["Principal"].get("Service") for s in policy if s["Effect"] == "Allow"} == {"cloudtrail.amazonaws.com"}
    assert ["s3api", "put-public-access-block", "--bucket", tbucket] == made("put-public-access-block")[-1][:4]
    # and GuardDuty is on, its high findings sent to the alerts' topic
    assert "--enable" in made("create-detector")[0]
    rule = made("put-rule")[0]
    pattern = json.loads(rule[rule.index("--event-pattern") + 1])
    assert pattern["source"] == ["aws.guardduty"] and pattern["detail"]["severity"] == [{"numeric": [">=", 7]}]
    assert made("put-targets")[0][-1].endswith("Arn=arn:aws:sns:us-east-1:123456789012:rs-academy-alerts")
    topic = made("set-topic-attributes")[0]
    allowed = {s["Sid"]: s for s in json.loads(topic[topic.index("--attribute-value") + 1])["Statement"]}
    assert allowed["GuardDuty"]["Condition"]["ArnEquals"]["aws:SourceArn"] == "arn:aws:events:us-east-1:123456789012:rule/rs-academy-guardduty"
    # and every one of the seven repositories scans what is pushed to it
    scanned = [c[c.index("--repository-name") + 1] for c in made("put-image-scanning-configuration") if "scanOnPush=true" in c]
    assert len(scanned) == 7 and "academy" in scanned


def test_the_sites_mail_sends_only_as_its_domain_and_its_smtp_password_goes_to_the_site_host_alone(tmp_path):
    # Given a new account, when aws-setup.sh sets up the website's mail for example.org on the host `site`
    calls = setup_calls(tmp_path, "--mail", "example.org", "--mail-host", "site")
    call = lambda op: next(c for c in calls if c[1] == op)
    # Then the domain is an SES identity whose MAIL FROM is mail.example.org
    assert call("create-email-identity")[-1] == "example.org"
    assert "mail.example.org" in call("put-email-identity-mail-from-attributes")
    # and its sender may send raw mail as that identity and do nothing else
    policy = json.loads(call("put-user-policy")[call("put-user-policy").index("--policy-document") + 1])["Statement"]
    assert policy == [{"Effect": "Allow", "Action": "ses:SendRawEmail", "Resource": "arn:aws:ses:us-east-1:123456789012:identity/example.org"}]
    # and its SMTP credentials are SES's derivation of the new key's secret (AWS's documented one), written to that host only
    sig = b"AWS4secretEXAMPLE"
    for m in ("11111111", "us-east-1", "ses", "aws4_request", "SendRawEmail"):
        sig = hmac.new(sig, m.encode(), hashlib.sha256).digest()
    assert (tmp_path / "site.env").read_text() == f"MAIL_USER=AKIDEXAMPLE\nMAIL_PASSWORD={base64.b64encode(bytes([4]) + sig).decode()}\n"
