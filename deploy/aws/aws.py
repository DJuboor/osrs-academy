#!/usr/bin/env -S uv run -q --script
# /// script
# requires-python = ">=3.10"
# dependencies = ["pyyaml"]
# ///
"""Your stack on an AWS instance of its own, through the aws CLI as it is signed in (`just aws <command>`).

    aws.py up [--domain example.org] [--email you@example.org] [--rl] [--name osrs-academy] [--region <region>]
              [--type r6a.xlarge] [--no-ship]
    aws.py status
    aws.py down [--terminate] [--yes]

`up` makes what is missing and leaves what is there, so a second run is an update and a ship:
  - a key pair <name> (its private key ~/.ssh/<name>), a security group <name> in the default VPC (ssh from this
    machine's address; 80, 443 and the public worlds' game ports from anywhere), an Ubuntu 24.04 instance of --type with
    100 GB of gp3, and an Elastic IP; an ssh name <name> for it in ~/.ssh/config
  - the config, RA_CONFIG or config.aws.yaml (git-ignored): written once (Express and the dev world, the dev world on
    loopback; --domain: TLS and the public names; --rl: the RL services), then only read; its `aws:` keys say which
    instance it is ({name, region, instance})
  - the host made ready (deploy/host/host-setup.sh: Docker, the firewall), its backups and alarms (deploy/aws/aws-setup.sh: the
    bucket <name>-backups-<account>, the alerts' topic, --email told), the worlds' own login key, the domain's records
    where Route 53 holds its zone
  - this commit shipped (deploy/ship/ship.sh, which builds the players' client and signs it: Maven, a JDK and the
    client signing key here), or without them or with --no-ship started (deploy/stack.sh up)
`down` stops the instance (its disk and address stay, and are billed); --terminate ends it and releases its address,
keeping the bucket's backups, the key and the security group. Both ask for the instance's name unless --yes.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
AMI = "resolve:ssm:/aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id"
TAG = "osrs-academy"  # every resource this makes carries ManagedBy=<TAG>
LIVE = "  express: {id: 6}                      # Express\n"
DEV = "  dev: {id: 7, bind: 127.0.0.1}          # the dev world: ships boot here first; never public\n"


def aws(*args: str, region: str = "") -> object:
    """One aws CLI call's JSON answer (None for no output)."""
    env = {**os.environ, "AWS_PAGER": ""} | ({"AWS_DEFAULT_REGION": region} if region else {})
    out = subprocess.run(["aws", *args, "--output", "json"], env=env, check=True, capture_output=True, text=True).stdout
    return json.loads(out) if out.strip() else None


def sh(*cmd: str, stdin: str | None = None, env: dict | None = None, check: bool = True) -> int:
    """A command here, its output shown."""
    return subprocess.run(cmd, input=stdin, text=True, env={**os.environ, **(env or {})}, check=check, cwd=ROOT).returncode


def output(*cmd: str, env: dict | None = None) -> str:
    """A command here, its output returned."""
    return subprocess.run(cmd, env={**os.environ, **(env or {})}, check=True, cwd=ROOT, capture_output=True, text=True).stdout


def my_address() -> str:
    return urllib.request.urlopen("https://checkip.amazonaws.com", timeout=10).read().decode().strip()


def config_path() -> Path:
    return Path(os.environ.get("RA_CONFIG") or ROOT / "config.aws.yaml")


def tags(name: str) -> str:
    return f"{{Key=Name,Value={name}}},{{Key=ManagedBy,Value={TAG}}}"


def find_instance(name: str, region: str, instance: str = "") -> dict | None:
    """The instance config names, else the one this made under <name>; None when there is none."""
    filters = ["--instance-ids", instance] if instance else [
        "--filters", f"Name=tag:Name,Values={name}", f"Name=tag:ManagedBy,Values={TAG}",
        "Name=instance-state-name,Values=pending,running,stopping,stopped"]
    found = [i for r in aws("ec2", "describe-instances", *filters, region=region)["Reservations"] for i in r["Instances"]]
    return found[0] if found else None


def game_ports(cfg: dict) -> list[int]:
    """The game ports of the worlds players reach: every world but one kept on loopback."""
    return sorted(43594 + w["id"] for w in cfg["worlds"].values() if not str((w or {}).get("bind", "")).startswith("127."))


def new_config(name: str, region: str, account: str, address: str, domain: str, rl: bool) -> str:
    """The first config for a new host: Express and the dev world, backups to the bucket aws-setup.sh makes."""
    lines = ["# Made by `just aws up` (deploy/README.md, AWS); `RA_CONFIG=config.aws.yaml just <recipe>` acts on this host.",
             f"host: {name}                       # the ssh name `just aws up` wrote into ~/.ssh/config",
             f"address: {f'play.{domain}' if domain else address}", "bind: 0.0.0.0", "viewer: {bind: 127.0.0.1}"]
    if domain:
        lines += [f"domain: {domain}                # TLS on 443: the website, wiki. and play. (Caddy)",
                  "agent_bind: 127.0.0.1          # the agent layers answer the TLS proxy only"]
    if rl:
        lines += ["rl: true                       # the RL services on the CPU from the released model", "seats: {bind: 127.0.0.1}"]
    lines += ["owners: []                     # `just owner add <name>` first",
              f"backup_s3: s3://{name}-backups-{account}/backups",
              f'alerts: {{sns_topic: "arn:aws:sns:{region}:{account}:{name}-alerts"}}',
              "worlds:", LIVE.rstrip("\n"), DEV.rstrip("\n"), f"aws: {{name: {name}, region: {region}}}"]
    return "\n".join(lines) + "\n"


def set_key(path: Path, key: str, value: str) -> None:
    """A top-level key appended to the config, or written over in place where it is (its line's comment goes)."""
    text = path.read_text()
    line = f"{key}: {value}"
    text = re.sub(rf"(?m)^{key}:.*$", line, text) if re.search(rf"(?m)^{key}:", text) else text.rstrip("\n") + f"\n{line}\n"
    path.write_text(text)


def ssh_name(name: str, address: str, key: Path, home: Path) -> None:
    """~/.ssh/config's entry for the host, between this script's markers (written over on a new address)."""
    conf = home / ".ssh/config"
    conf.parent.mkdir(mode=0o700, exist_ok=True)
    text = conf.read_text() if conf.exists() else ""
    block = (f"# BEGIN {TAG} {name}\nHost {name}\n  HostName {address}\n  User ubuntu\n  IdentityFile {key}\n"
             f"  StrictHostKeyChecking accept-new\n# END {TAG} {name}\n")
    mark = re.compile(rf"# BEGIN {TAG} {re.escape(name)}\n.*?# END {TAG} {re.escape(name)}\n", re.S)
    if mark.search(text):
        text = mark.sub(block, text)
    elif re.search(rf"(?m)^Host {re.escape(name)}$", text):
        raise SystemExit(f"aws: ~/.ssh/config has a Host {name} of its own: name the stack another (--name) or remove it")
    else:
        text = text + ("\n" if text and not text.endswith("\n") else "") + block
    conf.write_text(text)
    conf.chmod(0o600)


def wait_ssh(host: str, tries: int = 60) -> None:
    for _ in range(tries):
        if sh("ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=5", host, "true", check=False) == 0:
            return
        time.sleep(5)
    raise SystemExit(f"aws: {host} does not answer ssh")


def up(a: argparse.Namespace, home: Path) -> None:
    path = config_path()
    cfg = yaml.safe_load(path.read_text()) if path.exists() else None
    mine = (cfg or {}).get("aws") or {}
    if cfg is not None and not mine:
        raise SystemExit(f"aws: {path.name} has no aws: keys, so it is no host this made: add aws: {{instance: i-..., name: ..., "
                         "region: ...}} for the instance it runs on, or move it aside")
    name = a.name or mine.get("name") or TAG
    region = a.region or mine.get("region") or os.environ.get("AWS_REGION") or os.environ.get("AWS_DEFAULT_REGION") or "us-east-1"
    account = aws("sts", "get-caller-identity", region=region)["Account"]
    print(f"aws: account {account}, region {region}, stack {name}")
    inst = find_instance(name, region, mine.get("instance", ""))
    ours = inst is None or any(t["Key"] == "ManagedBy" and t["Value"] == TAG for t in inst.get("Tags", []))
    key = home / ".ssh" / name
    if ours:   # the key, the security group and the address are this script's own to make
        if not aws("ec2", "describe-key-pairs", "--filters", f"Name=key-name,Values={name}", region=region)["KeyPairs"]:
            material = aws("ec2", "create-key-pair", "--key-name", name, "--tag-specifications", f"ResourceType=key-pair,Tags=[{tags(name)}]",
                           region=region)["KeyMaterial"]
            key.parent.mkdir(mode=0o700, exist_ok=True)
            key.write_text(material)
            key.chmod(0o600)
            print(f"aws: key pair {name}, its private key {key}")
        elif not key.exists():
            raise SystemExit(f"aws: the key pair {name} exists but {key} does not: put its private key there, or delete the pair")
        vpc = aws("ec2", "describe-vpcs", "--filters", "Name=is-default,Values=true", region=region)["Vpcs"][0]["VpcId"]
        groups = aws("ec2", "describe-security-groups", "--filters", f"Name=group-name,Values={name}", f"Name=vpc-id,Values={vpc}",
                     region=region)["SecurityGroups"]
        sg = groups[0]["GroupId"] if groups else aws(
            "ec2", "create-security-group", "--group-name", name, "--description", f"{TAG}: ssh, web and the game ports",
            "--vpc-id", vpc, "--tag-specifications", f"ResourceType=security-group,Tags=[{tags(name)}]", region=region)["GroupId"]
        ports = game_ports(cfg) if cfg else [43600]
        rules = [(22, f"{my_address()}/32"), (80, "0.0.0.0/0"), (443, "0.0.0.0/0"), *((p, "0.0.0.0/0") for p in ports)]
        have = {(p["FromPort"], r["CidrIp"]) for g in groups for p in g.get("IpPermissions", []) if "FromPort" in p for r in p["IpRanges"]}
        for port, cidr in rules:
            if (port, cidr) not in have:
                aws("ec2", "authorize-security-group-ingress", "--group-id", sg, "--protocol", "tcp", "--port", str(port),
                    "--cidr", cidr, region=region)
        if inst is None:
            inst = aws("ec2", "run-instances", "--image-id", AMI, "--instance-type", a.type, "--key-name", name,
                       "--security-group-ids", sg, "--metadata-options",  # IMDSv2, one hop: the containers can't reach the role
                       "HttpTokens=required,HttpPutResponseHopLimit=1,HttpEndpoint=enabled", "--block-device-mappings",
                       '[{"DeviceName":"/dev/sda1","Ebs":{"VolumeSize":100,"VolumeType":"gp3"}}]',
                       "--tag-specifications", f"ResourceType=instance,Tags=[{tags(name)}]", region=region)["Instances"][0]
            print(f"aws: instance {inst['InstanceId']} ({a.type}) starting")
    iid = inst["InstanceId"]
    if inst["State"]["Name"] in ("shutting-down", "terminated"):
        raise SystemExit(f"aws: {iid} is terminated: take aws.instance out of {path.name} (or move the file aside) and run again")
    if inst["State"]["Name"] in ("stopped", "stopping"):
        aws("ec2", "wait", "instance-stopped", "--instance-ids", iid, region=region)
        aws("ec2", "start-instances", "--instance-ids", iid, region=region)
        print(f"aws: {iid} starting again")
    aws("ec2", "wait", "instance-running", "--instance-ids", iid, region=region)
    addresses = aws("ec2", "describe-addresses", "--filters", f"Name=instance-id,Values={iid}", region=region)["Addresses"]
    if addresses:
        address = addresses[0]["PublicIp"]
    elif ours:
        mine_eip = aws("ec2", "describe-addresses", "--filters", f"Name=tag:Name,Values={name}", f"Name=tag:ManagedBy,Values={TAG}",
                       region=region)["Addresses"]
        eip = mine_eip[0] if mine_eip else aws("ec2", "allocate-address", "--domain", "vpc", "--tag-specifications",
                                               f"ResourceType=elastic-ip,Tags=[{tags(name)}]", region=region)
        aws("ec2", "associate-address", "--instance-id", iid, "--allocation-id", eip["AllocationId"], region=region)
        address = eip["PublicIp"]
    else:
        raise SystemExit(f"aws: {iid} has no Elastic IP: associate one, so its address outlives a stop")
    print(f"aws: {iid} at {address}")
    if cfg is None:
        path.write_text(new_config(name, region, account, address, a.domain, a.rl))
        print(f"aws: {path.name} written (edit it, then run this again)")
    if "instance" not in mine:
        set_key(path, "aws", json.dumps({"name": name, "region": region, "instance": iid}).replace('"', ""))
    cfg = yaml.safe_load(path.read_text())
    host = cfg["host"]
    if ours:
        ssh_name(name, address, key, home)
    wait_ssh(host)
    env = {"RA_CONFIG": str(path)}
    sh("ssh", host, "sudo bash -s -- " + " ".join(map(str, game_ports(cfg))), stdin=(ROOT / "deploy/host/host-setup.sh").read_text())
    bucket, _, prefix = (cfg.get("backup_s3") or f"s3://{name}-backups-{account}/backups").removeprefix("s3://").partition("/")
    setup = ["deploy/aws/aws-setup.sh", "--instance", iid, "--bucket", bucket, "--prefix", prefix or "backups", "--region", region, "--name", name]
    setup += ["--email", a.email] if a.email else []
    setup += ["--probe", f"{cfg['address']}:{game_ports(cfg)[0]}"] if cfg.get("domain") and region == "us-east-1" else []
    setup += ["--registry", cfg["build_host"]] if cfg.get("registry") and cfg.get("build_host") else []
    sh(*setup, env={"ACADEMY_REMOTE": str(cfg.get("data_dir", "~/osrs-academy"))})
    if not cfg.get("login_modulus"):   # the worlds' own login key: without it logins use 2009scape's published key
        said = output("deploy/stack.sh", "login-key", env=env)
        set_key(path, "login_modulus", re.search(r'login_modulus: "([0-9A-Fa-f]+)"', said).group(1).join('""'))
    if cfg.get("domain"):
        records(cfg["domain"], address, region)
    if a.no_ship:
        return print(f"aws: not shipped (--no-ship); RA_CONFIG={path.name} just up")
    signkey = Path(cfg.get("client_signing_key") or home / ".config/osrs-academy/client-signing.pem").expanduser()
    if shutil.which("mvn") and signkey.exists():
        sh("deploy/ship/ship.sh", "just aws up", env=env)
    else:   # ship.sh builds the players' client and signs it: without Maven or the key it would stop here
        print("aws: " + (f"no client signing key at {signkey} (just client signing-key)" if shutil.which("mvn") else "no Maven here (a JDK 11-21 and Maven)")
              + ": the stack starts without the players' client; once there is, just aws up ships it")
        sh("deploy/stack.sh", "up", env=env)
    site = f"https://{cfg['domain']}" if cfg.get("domain") else f"the game at {address}:{game_ports(cfg)[0]} (RA_CONFIG={path.name} just play)"
    print(f"aws: up: {site}; ssh {host}; RA_CONFIG={path.name} just status")


def records(domain: str, address: str, region: str) -> None:
    """The public names' A records in Route 53 where it holds the domain's zone; else what to make at the registrar."""
    names = [domain, f"www.{domain}", f"wiki.{domain}", f"play.{domain}", f"*.play.{domain}"]
    zones = [z for z in aws("route53", "list-hosted-zones-by-name", "--dns-name", domain, region=region)["HostedZones"]
             if z["Name"].rstrip(".") == domain]
    if not zones:
        return print(f"aws: point these A records at {address} where {domain}'s DNS is: " + ", ".join(names))
    change = {"Changes": [{"Action": "UPSERT", "ResourceRecordSet": {"Name": n, "Type": "A", "TTL": 300,
                                                                     "ResourceRecords": [{"Value": address}]}} for n in names]}
    aws("route53", "change-resource-record-sets", "--hosted-zone-id", zones[0]["Id"], "--change-batch", json.dumps(change), region=region)
    print(f"aws: {', '.join(names)} -> {address} (Route 53)")


def located() -> tuple[dict, str, dict]:
    path = config_path()
    if not path.exists():
        raise SystemExit(f"aws: no {path.name}: just aws up makes one")
    cfg = yaml.safe_load(path.read_text())
    mine = cfg.get("aws") or {}
    region = mine.get("region") or "us-east-1"
    inst = find_instance(mine.get("name") or TAG, region, mine.get("instance", ""))
    if inst is None:
        raise SystemExit(f"aws: no instance for {path.name}")
    return cfg, region, inst


def status() -> None:
    cfg, region, inst = located()
    print(f"aws: {inst['InstanceId']} {inst['InstanceType']} {inst['State']['Name']} {inst.get('PublicIpAddress', '')}")
    if inst["State"]["Name"] == "running":
        sh("deploy/stack.sh", "status", env={"RA_CONFIG": str(config_path())}, check=False)


def down(a: argparse.Namespace) -> None:
    cfg, region, inst = located()
    iid = inst["InstanceId"]
    name = next((t["Value"] for t in inst.get("Tags", []) if t["Key"] == "Name"), iid)
    what = "terminate (its disk goes; the bucket's backups stay)" if a.terminate else "stop (disk and address stay, billed)"
    if not a.yes and input(f"aws: {what} {iid}? type its name ({name}): ").strip() != name:
        raise SystemExit("aws: not confirmed")
    if not a.terminate:
        aws("ec2", "stop-instances", "--instance-ids", iid, region=region)
        return print(f"aws: {iid} stopping; just aws up starts it again")
    for e in aws("ec2", "describe-addresses", "--filters", f"Name=instance-id,Values={iid}", region=region)["Addresses"]:
        if any(t["Key"] == "ManagedBy" and t["Value"] == TAG for t in e.get("Tags", [])):
            aws("ec2", "disassociate-address", "--association-id", e["AssociationId"], region=region)
            aws("ec2", "release-address", "--allocation-id", e["AllocationId"], region=region)
            print(f"aws: released {e['PublicIp']}")
    aws("ec2", "terminate-instances", "--instance-ids", iid, region=region)
    print(f"aws: {iid} terminating; {config_path().name} still names it: move it aside before the next just aws up")


def main(argv: list[str], home: Path = Path.home()) -> None:
    ap = argparse.ArgumentParser(prog="just aws", description=__doc__.splitlines()[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    u = sub.add_parser("up")
    u.add_argument("--domain", default="")
    u.add_argument("--email", default="")
    u.add_argument("--rl", action="store_true", help="the RL services (seats, fight, the wall) on the CPU")
    u.add_argument("--name", default="")
    u.add_argument("--region", default="")
    u.add_argument("--type", default="r6a.xlarge")
    u.add_argument("--no-ship", action="store_true")
    sub.add_parser("status")
    d = sub.add_parser("down")
    d.add_argument("--terminate", action="store_true")
    d.add_argument("--yes", action="store_true")
    a = ap.parse_args(argv)
    if a.cmd == "up":
        up(a, home)
    elif a.cmd == "status":
        status()
    else:
        down(a)


if __name__ == "__main__":
    try:
        main(sys.argv[1:])
    except subprocess.CalledProcessError as e:
        raise SystemExit(f"aws: {' '.join(e.cmd[:4])} failed: {(e.stderr or '').strip()[-400:]}")
