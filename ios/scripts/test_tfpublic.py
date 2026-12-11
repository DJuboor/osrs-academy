"""tfpublic.py: the token Apple accepts, and what each command asks of the API (no network)."""

import argparse
import base64
import io
import json
import subprocess
from urllib.parse import urlparse

import pytest

import tfpublic


def test_submit_takes_only_a_build_made_for_a_public_host(tmp_path):
    # Given testflight.sh's record of a public build and a home one
    ledger = tmp_path / "testflight.jsonl"
    ledger.write_text(json.dumps({"build": "1", "domain": "example.org", "address": "play.example.org", "commit": "abc"}) + "\n"
                      + json.dumps({"build": "2", "domain": "", "address": "box.ts.net", "commit": "abc"}) + "\n")
    # Then the public one passes, and the home one, an unrecorded one and "latest" are refused
    assert tfpublic.public_build("1", ledger)["domain"] == "example.org"
    for n in ("2", "3", "latest"):
        with pytest.raises(tfpublic.Refused):
            tfpublic.public_build(n, ledger)


def test_token_is_es256_with_a_raw_signature(tmp_path):
    key, pub = tmp_path / "k.p8", tmp_path / "k.pub"
    subprocess.run(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-out", key], check=True, capture_output=True)
    subprocess.run(["openssl", "pkey", "-in", key, "-pubout", "-out", pub], check=True, capture_output=True)
    head, body, sig = tfpublic.token("KID", "ISSUER", key, now=1000).split(".")
    unb64 = lambda s: base64.urlsafe_b64decode(s + "=" * (-len(s) % 4))  # noqa: E731
    assert json.loads(unb64(head)) == {"alg": "ES256", "kid": "KID", "typ": "JWT"}
    assert json.loads(unb64(body)) == {"iss": "ISSUER", "iat": 1000, "exp": 1600, "aud": "appstoreconnect-v1"}
    raw = unb64(sig)
    assert len(raw) == 64
    minimal = lambda n: (b"\x00" if n[0] & 0x80 else b"") + n  # noqa: E731
    ints = b"".join(b"\x02" + bytes([len(n)]) + n for n in (minimal(raw[i:i + 32].lstrip(b"\x00")) for i in (0, 32)))
    (tmp_path / "sig").write_bytes(b"\x30" + bytes([len(ints)]) + ints)
    subprocess.run(["openssl", "dgst", "-sha256", "-verify", pub, "-signature", tmp_path / "sig"], input=f"{head}.{body}".encode(), check=True, capture_output=True)


def test_der_pads_short_integers_and_drops_the_sign_byte():
    r, s = b"\x00" + b"\x80" + b"\x11" * 31, b"\x22" * 30  # r with DER's sign byte, s two bytes short
    der = b"\x30" + bytes([4 + len(r) + len(s)]) + b"\x02" + bytes([len(r)]) + r + b"\x02" + bytes([len(s)]) + s
    assert tfpublic.der_to_raw(der) == r[1:] + b"\x00\x00" + s


class Asc:
    """A stand-in for the API: GETs answered by path, every write recorded."""

    def __init__(self, gets: dict):
        self.gets, self.writes = gets, []

    def __call__(self, req, timeout=None):
        path = urlparse(req.full_url).path
        if req.get_method() == "GET":
            return io.BytesIO(json.dumps({"data": self.gets[path]}).encode())
        body = json.loads(req.data)
        self.writes.append((req.get_method(), path, body["data"]))
        return io.BytesIO(json.dumps(body).encode())


APP = {"id": "1", "attributes": {"name": "App", "bundleId": "a.b"}}


def test_group_is_made_once_with_its_public_link(capsys):
    asc = Asc({"/v1/apps/1/betaGroups": []})
    api = tfpublic.Api("t", opener=asc)
    args = argparse.Namespace(name="Public", limit=500)
    made = {"id": "g", "attributes": {"name": "Public", "publicLinkEnabled": True, "publicLinkLimitEnabled": True, "publicLinkLimit": 500, "publicLink": "https://tf/join/x"}}

    class AfterPost(dict):  # the group list once the POST has happened
        def __getitem__(self, path):
            return [made] if asc.writes else []

    asc.gets = AfterPost()
    tfpublic.group(api, APP, args)
    assert asc.writes == [("POST", "/v1/betaGroups", {"type": "betaGroups", "attributes": {"name": "Public", "publicLinkEnabled": True, "publicLinkLimitEnabled": True, "publicLinkLimit": 500},
                                                       "relationships": {"app": {"data": {"type": "apps", "id": "1"}}}})]
    tfpublic.group(api, APP, args)
    assert len(asc.writes) == 1
    assert "unchanged; external, public link https://tf/join/x (limit 500)" in capsys.readouterr().out


def test_info_gives_apple_the_new_password_before_the_account_is_made(tmp_path, capsys):
    for name in ("d", "w"):
        (tmp_path / name).write_text(name + " text\n")
    asc = Asc({"/v1/apps/1/betaAppReviewDetail": {"id": "1", "attributes": {}}, "/v1/apps/1/betaAppLocalizations": [], "/v1/builds/b/betaBuildLocalizations": [],
               "/v1/builds": [{"id": "b", "attributes": {"version": "7", "processingState": "VALID", "expired": False}}]})
    seen = []

    def site(url, body=None):
        seen.append((len(asc.writes), url, body))
        return (201, {"ok": True}) if body else (200, {"available": True})

    args = argparse.Namespace(feedback_email="f@x", contact_first="A", contact_last="B", contact_phone="+1 555", contact_email="c@x", demo_user="applereview", demo_pass_env=None,
                              demo_signup="https://site/", description_file=tmp_path / "d", whats_new_file=tmp_path / "w", notes_file=None, privacy_url=None, build="latest")
    tfpublic.info(tfpublic.Api("t", opener=asc), APP, args, site=site)
    kinds = [(m, p) for m, p, _ in asc.writes]
    assert kinds == [("POST", "/v1/betaAppLocalizations"), ("PATCH", "/v1/betaAppReviewDetails/1"), ("POST", "/v1/betaBuildLocalizations")]
    password = asc.writes[1][2]["attributes"]["demoAccountPassword"]
    assert seen[1] == (2, "https://site/api/signup", {"name": "applereview", "password": password})  # after Apple's PATCH
    assert asc.writes[2][2] == {"type": "betaBuildLocalizations", "attributes": {"locale": "en-US", "whatsNew": "w text"}, "relationships": {"build": {"data": {"type": "builds", "id": "b"}}}}
    assert len(password) == 16 and password not in capsys.readouterr().out
