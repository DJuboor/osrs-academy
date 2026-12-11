#!/usr/bin/env bash
# sign-jar.sh <client.jar>: sign the Mac native libraries inside the jar (natives/macosx-universal/*.dylib, JOGL's)
# with MAC_SIGN_ID, hardened runtime and a timestamp, and put them back. Apple's notary service opens the jar and
# refuses the app while any of them is unsigned ("The binary is not signed", six libraries). Done at build, so
# the jar a world serves and the jar in the Mac zip are the same file.
set -euo pipefail
jar=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
: "${MAC_SIGN_ID:?set MAC_SIGN_ID (the Developer ID Application identity)}"
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
unzip -q "$jar" 'natives/macosx-universal/*.dylib'
for f in natives/macosx-universal/*.dylib; do codesign --force --options runtime --timestamp -s "$MAC_SIGN_ID" "$f"; done
zip -q "$jar" natives/macosx-universal/*.dylib
echo "signed $(ls natives/macosx-universal | wc -l | tr -d ' ') native libraries in $(basename "$jar")"
