#!/usr/bin/env python3
"""The public TestFlight link, by the App Store Connect API (`just ios tf-status|tf-group|tf-info|tf-submit`).

    status                       the app, its groups (internal or external, the public link), the latest builds
    group --name Public          the external group, made if missing, its public link on; prints the link
    info ...                     the test information Apple's Beta App Review asks for, and a build's "What to Test"
    submit --build <n>           the build into the group and to Beta App Review: only one testflight.sh uploaded from a
                                 config with a `domain` (target/testflight.jsonl), never a home world's

Every command can be run again: it changes only what differs and says what it did. The key is testflight.sh's:
ASC_KEY_ID, ASC_ISSUER_ID and ~/.appstoreconnect/private_keys/AuthKey_<id>.p8; the app is IOS_APP_ID's (the recipes
pass config.yaml's ios_app_id). The reviewer's demo account is made by `info --demo-signup <site>` through the website's
own sign-up, its password kept only in App Store Connect. Standard library only: the token is signed by openssl.
"""

import argparse
import base64
import json
import os
import secrets
import string
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

API = "https://api.appstoreconnect.apple.com"
LOCALE = "en-US"


def b64(raw: bytes) -> str:
    return base64.urlsafe_b64encode(raw).rstrip(b"=").decode()


def der_to_raw(der: bytes) -> bytes:
    """openssl's ECDSA signature (DER: SEQUENCE of two INTEGERs) as the 64 bytes r||s a JWT carries."""
    def length(at: int) -> tuple[int, int]:
        n = der[at]
        if n < 0x80:
            return n, at + 1
        return int.from_bytes(der[at + 1:at + 1 + (n & 0x7F)], "big"), at + 1 + (n & 0x7F)

    if der[0] != 0x30:
        raise ValueError("not a DER sequence")
    _, at = length(1)
    out = b""
    for _ in range(2):
        if der[at] != 0x02:
            raise ValueError("not a DER integer")
        n, at = length(at + 1)
        out += int.from_bytes(der[at:at + n], "big").to_bytes(32, "big")
        at += n
    return out


def token(key_id: str, issuer: str, key: Path, now: int | None = None) -> str:
    """An ES256 token for the API, good for ten minutes."""
    now = int(time.time()) if now is None else now
    head = b64(json.dumps({"alg": "ES256", "kid": key_id, "typ": "JWT"}).encode())
    body = b64(json.dumps({"iss": issuer, "iat": now, "exp": now + 600, "aud": "appstoreconnect-v1"}).encode())
    der = subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(key)], input=f"{head}.{body}".encode(), capture_output=True, check=True).stdout
    return f"{head}.{body}.{b64(der_to_raw(der))}"


class Refused(Exception):
    """Apple's answer to a request it would not take."""


class Api:
    def __init__(self, bearer: str, opener=urllib.request.urlopen):
        self.bearer, self.opener = bearer, opener

    def call(self, method: str, path: str, body: dict | None = None, **query: str) -> dict:
        url = API + path + ("?" + urllib.parse.urlencode(query) if query else "")
        req = urllib.request.Request(url, method=method, data=json.dumps(body).encode() if body is not None else None,
                                     headers={"Authorization": "Bearer " + self.bearer, "Content-Type": "application/json"})
        try:
            with self.opener(req, timeout=60) as r:
                raw = r.read()
        except urllib.error.HTTPError as e:
            raw = e.read()
            try:
                why = "; ".join(f"{x.get('code')}: {x.get('detail') or x.get('title')}" for x in json.loads(raw)["errors"])
            except (ValueError, KeyError, TypeError):
                why = raw.decode(errors="replace")[:300]
            raise Refused(f"{method} {path}: {e.code} {why}") from None
        return json.loads(raw) if raw else {}

    def get(self, path: str, **query: str) -> dict:
        return self.call("GET", path, **query)

    def write(self, method: str, path: str, kind: str, attributes: dict | None = None, id: str | None = None, **related: tuple[str, str]) -> dict:
        """POST or PATCH one resource: its attributes, and its relationships as name=(type, id)."""
        data: dict = {"type": kind}
        if id:
            data["id"] = id
        if attributes:
            data["attributes"] = attributes
        if related:
            data["relationships"] = {name: {"data": {"type": t, "id": i}} for name, (t, i) in related.items()}
        return self.call(method, path, {"data": data})

    def set(self, kind: str, existing: dict | None, want: dict, **related: tuple[str, str]) -> str:
        """Makes the resource, or patches the attributes of `want` that differ; says which."""
        if existing is None:
            self.write("POST", f"/v1/{kind}", kind, want, **related)
            return "created"
        diff = {k: v for k, v in want.items() if existing["attributes"].get(k) != v}
        if not diff:
            return "unchanged"
        self.write("PATCH", f"/v1/{kind}/{existing['id']}", kind, diff, id=existing["id"])
        return "updated " + ", ".join(sorted(diff))


def the_app(api: Api, bundle: str) -> dict:
    apps = api.get("/v1/apps", **{"filter[bundleId]": bundle})["data"]
    apps = [a for a in apps if a["attributes"]["bundleId"] == bundle]  # the filter matches by prefix
    if not apps:
        raise Refused(f"no app with the bundle id {bundle} in App Store Connect")
    return apps[0]


def groups(api: Api, app: str) -> list[dict]:
    return api.get(f"/v1/apps/{app}/betaGroups", limit="50")["data"]


def builds(api: Api, app: str, limit: int = 8) -> tuple[list[dict], dict]:
    d = api.get("/v1/builds", **{"filter[app]": app, "sort": "-uploadedDate", "limit": str(limit), "include": "betaAppReviewSubmission,buildBetaDetail"})
    return d["data"], {(x["type"], x["id"]): x["attributes"] for x in d.get("included", [])}


def the_build(api: Api, app: str, which: str) -> dict:
    """A build by its number, or the newest one Apple has finished processing."""
    for b in builds(api, app, 30)[0]:
        a = b["attributes"]
        if a["version"] == which or (which == "latest" and a["processingState"] == "VALID" and not a["expired"]):
            if a["processingState"] != "VALID":
                raise Refused(f"build {a['version']} is {a['processingState']}, not VALID yet")
            return b
    raise Refused(f"no processed build {which}")


def link(a: dict) -> str:
    if a.get("isInternalGroup"):
        return "internal, every build" if a.get("hasAccessToAllBuilds") else "internal, builds added by hand"
    if not a.get("publicLinkEnabled"):
        return "external, public link off"
    cap = f" (limit {a['publicLinkLimit']})" if a.get("publicLinkLimitEnabled") else ""
    return f"external, public link {a.get('publicLink')}{cap}"


def status(api: Api, app: dict, _: argparse.Namespace) -> None:
    a = app["attributes"]
    print(f"app {a['name']} ({a['bundleId']}, id {app['id']})")
    for g in groups(api, app["id"]):
        print(f"group {g['attributes']['name']}: {link(g['attributes'])}")
    rows, inc = builds(api, app["id"])
    for b in rows:
        rel = b.get("relationships", {})
        ref = lambda name: inc.get(tuple((rel.get(name, {}).get("data") or {}).get(k) for k in ("type", "id")), {})  # noqa: E731
        beta, review = ref("buildBetaDetail"), ref("betaAppReviewSubmission")
        ba = b["attributes"]
        print(f"build {ba['version']}: {ba['processingState']}{' expired' if ba['expired'] else ''}, uploaded {ba['uploadedDate']}, "
              f"internal {beta.get('internalBuildState', '?')}, external {beta.get('externalBuildState', '?')}, review {review.get('betaReviewState', 'not submitted')}")


def group(api: Api, app: dict, args: argparse.Namespace) -> None:
    want = {"publicLinkEnabled": True, "publicLinkLimitEnabled": args.limit is not None}
    if args.limit is not None:
        want["publicLinkLimit"] = args.limit
    have = next((g for g in groups(api, app["id"]) if g["attributes"]["name"] == args.name), None)
    if have and have["attributes"].get("isInternalGroup"):
        raise Refused(f"the group {args.name} is internal: a public link needs an external one")
    did = api.set("betaGroups", have, want if have else {"name": args.name, **want}, **({} if have else {"app": ("apps", app["id"])}))
    now = next(g for g in groups(api, app["id"]) if g["attributes"]["name"] == args.name)
    print(f"group {args.name}: {did}; {link(now['attributes'])}")


def site_json(url: str, body: dict | None = None) -> tuple[int, dict]:
    """The website's answer (web/serve.py), as a visitor's browser gets it."""
    req = urllib.request.Request(url, data=json.dumps(body).encode() if body is not None else None, headers={"Content-Type": "application/json", "User-Agent": "tfpublic"})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status, json.loads(r.read())
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read())
        except ValueError:
            return e.code, {}


def info(api: Api, app: dict, args: argparse.Namespace, site=site_json) -> None:
    review = api.get(f"/v1/apps/{app['id']}/betaAppReviewDetail")["data"]
    kept = review["attributes"].get("demoAccountName") == args.demo_user and bool(review["attributes"].get("demoAccountPassword"))
    password, signup = os.environ.get(args.demo_pass_env or "", ""), None
    if not password and args.demo_signup and not kept:  # a new account: its password is made here and kept only by Apple
        signup = args.demo_signup.rstrip("/")
        status, d = site(f"{signup}/api/name?" + urllib.parse.urlencode({"name": args.demo_user}))
        if status != 200 or not d.get("available"):
            raise Refused(f"the sign-up will not take the name {args.demo_user}: {status} {d}")
        password = "".join(secrets.choice(string.ascii_lowercase + string.digits) for _ in range(16))
    if not password and not kept:
        raise Refused("no demo account: --demo-pass-env names the variable with its password, or --demo-signup the site that makes it")

    loc ={"description": Path(args.description_file).read_text().strip(), "feedbackEmail": args.feedback_email}
    if args.privacy_url:
        loc["privacyPolicyUrl"] = args.privacy_url
    locs = api.get(f"/v1/apps/{app['id']}/betaAppLocalizations")["data"]
    have = next((x for x in locs if x["attributes"]["locale"] == LOCALE), None)
    print("test information:", api.set("betaAppLocalizations", have, loc if have else {"locale": LOCALE, **loc}, **({} if have else {"app": ("apps", app["id"])})))

    detail = {"contactFirstName": args.contact_first, "contactLastName": args.contact_last, "contactPhone": args.contact_phone, "contactEmail": args.contact_email,
              "demoAccountRequired": True, "demoAccountName": args.demo_user}
    if password:
        detail["demoAccountPassword"] = password
    if args.notes_file:
        detail["notes"] = Path(args.notes_file).read_text().strip()
    print("review detail:", api.set("betaAppReviewDetails", review, detail).replace("demoAccountPassword", "the demo account's password"))
    if signup:  # after Apple has taken the password: a refusal there leaves no account that nobody can log in to
        status, d = site(f"{signup}/api/signup", {"name": args.demo_user, "password": password})
        if status not in (200, 201):
            raise Refused(f"the sign-up refused {args.demo_user}: {status} {d}")
        print(f"demo account {args.demo_user}: made at {signup}/signup, its password in the review detail only")
    else:
        print(f"demo account {args.demo_user}: its password {'from $' + args.demo_pass_env if password else 'as App Store Connect has it'}")

    build = the_build(api, app["id"], args.build)
    locs = api.get(f"/v1/builds/{build['id']}/betaBuildLocalizations")["data"]
    have = next((x for x in locs if x["attributes"]["locale"] == LOCALE), None)
    new = {"whatsNew": Path(args.whats_new_file).read_text().strip()}
    did = api.set("betaBuildLocalizations", have, new if have else {"locale": LOCALE, **new}, **({} if have else {"build": ("builds", build["id"])}))
    print(f"build {build['attributes']['version']} what to test: {did}")


LEDGER = Path(__file__).parent.parent / "target/testflight.jsonl"


def public_build(number: str, ledger: Path = LEDGER) -> dict:
    """testflight.sh's record of the build, if it was made for a public host (a `domain`): a home build carries the
    tailnet's names and may carry 2009scape's login key, so it never goes to the Public group (security review C4)."""
    rows = [json.loads(line) for line in ledger.read_text().splitlines() if line.strip()] if ledger.is_file() else []
    row = next((r for r in rows if r.get("build") == number), None)
    if row is None:
        raise Refused(f"build {number} is not in {ledger}: only a build testflight.sh uploaded from this Mac can be submitted")
    if not row.get("domain"):
        raise Refused(f"build {number} was made for {row.get('address') or 'a home world'}, not a public host: build it with RA_CONFIG=config.aws.yaml")
    return row


def submit(api: Api, app: dict, args: argparse.Namespace) -> None:
    made = public_build(args.build)
    build = the_build(api, app["id"], args.build)
    n = build["attributes"]["version"]
    g = next((g for g in groups(api, app["id"]) if g["attributes"]["name"] == args.name), None)
    if g is None:
        raise Refused(f"no group {args.name}: tfpublic.py group --name {args.name}")
    inside = api.get(f"/v1/betaGroups/{g['id']}/relationships/builds", limit="200")["data"]
    if any(x["id"] == build["id"] for x in inside):
        print(f"build {n} ({made['domain']}, commit {made.get('commit', '?')}): already in {args.name}")
    else:
        api.call("POST", f"/v1/betaGroups/{g['id']}/relationships/builds", {"data": [{"type": "builds", "id": build["id"]}]})
        print(f"build {n}: added to {args.name}")
    review = api.get(f"/v1/builds/{build['id']}/betaAppReviewSubmission")["data"]
    if review:
        print(f"build {n}: already submitted, review {review['attributes']['betaReviewState']}")
    else:
        d = api.write("POST", "/v1/betaAppReviewSubmissions", "betaAppReviewSubmissions", build=("builds", build["id"]))
        print(f"build {n}: submitted to Beta App Review, {d['data']['attributes']['betaReviewState']}")


def parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--bundle", default=os.environ.get("IOS_APP_ID"), help="the app's bundle id (default: $IOS_APP_ID)")
    sub = p.add_subparsers(dest="command", required=True)
    sub.add_parser("status").set_defaults(run=status)
    g = sub.add_parser("group")
    g.add_argument("--name", default="Public")
    g.add_argument("--limit", type=int, help="the most testers the link takes (Apple's own cap is 10,000)")
    g.set_defaults(run=group)
    i = sub.add_parser("info")
    for flag in ("feedback-email", "contact-first", "contact-last", "contact-phone", "contact-email", "demo-user", "description-file", "whats-new-file"):
        i.add_argument("--" + flag, required=True)
    i.add_argument("--demo-pass-env", help="the environment variable that holds the demo account's password")
    i.add_argument("--demo-signup", help="or the website that makes the demo account (https://osrs-academy.org), its password made here")
    i.add_argument("--notes-file", help="the notes for Apple's reviewer")
    i.add_argument("--privacy-url")
    i.add_argument("--build", default="latest", help="the build whose What to Test is set: its number, or latest")
    i.set_defaults(run=info)
    s = sub.add_parser("submit")
    s.add_argument("--build", required=True, help="the build's number (testflight.sh prints it)")
    s.add_argument("--name", default="Public")
    s.set_defaults(run=submit)
    return p


def main(argv: list[str] | None = None) -> int:
    args = parser().parse_args(argv)
    try:
        if not args.bundle:
            raise Refused("no bundle id: --bundle or IOS_APP_ID")
        key_id, issuer = os.environ.get("ASC_KEY_ID"), os.environ.get("ASC_ISSUER_ID")
        key = Path.home() / f".appstoreconnect/private_keys/AuthKey_{key_id}.p8"
        if not key_id or not issuer or not key.is_file():
            raise Refused("set ASC_KEY_ID and ASC_ISSUER_ID, with the key at ~/.appstoreconnect/private_keys/AuthKey_<id>.p8")
        api = Api(token(key_id, issuer, key))
        args.run(api, the_app(api, args.bundle), args)
    except Refused as e:
        print(e, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
