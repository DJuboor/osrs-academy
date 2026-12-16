#!/usr/bin/env bash
# notarize.sh <OSRS Academy.app>: sign the app with a Developer ID and have Apple notarize it, so a Mac opens the
# download with one "downloaded from the internet" question instead of refusing it. Needs:
#   MAC_SIGN_ID                 the keychain's "Developer ID Application: <name> (<team>)" identity (made once at
#                               developer.apple.com > Certificates by the team's Account Holder; the Apple Developer
#                               Program's membership covers it and the notary service)
#   ASC_KEY_ID, ASC_ISSUER_ID   the App Store Connect API key ios/scripts/testflight.sh uploads with
#                               (~/.appstoreconnect/private_keys/AuthKey_<id>.p8)
# Every program of the bundled Java is signed again under that identity with the hardened runtime and a timestamp
# (the notary service refuses anything less), inside out; Apple's answer is stapled to the app, so it opens offline.
# SUBMIT=no stops after the signing.
set -euo pipefail
app=${1:?the app}
: "${MAC_SIGN_ID:?set MAC_SIGN_ID (the Developer ID Application identity)}"
ent="$(cd "$(dirname "$0")" && pwd)/entitlements.plist"
sign() { codesign --force --options runtime --timestamp --entitlements "$ent" -s "$MAC_SIGN_ID" "$@"; }
for rt in "$app"/Contents/runtime-*; do   # one runtime for each chip
    find "$rt" -type f | while IFS= read -r f; do
        if file -b "$f" | grep -q '^Mach-O'; then sign "$f"; fi
    done
    sign "$rt"
done
sign "$app"
[ "${SUBMIT:-yes}" = yes ] || exit 0
: "${ASC_KEY_ID:?set ASC_KEY_ID (the App Store Connect API key id)}" "${ASC_ISSUER_ID:?set ASC_ISSUER_ID}"
key="$HOME/.appstoreconnect/private_keys/AuthKey_${ASC_KEY_ID}.p8"
[ -f "$key" ] || { echo "no $key"; exit 1; }
tmp=$(mktemp -d)
ditto -c -k --keepParent "$app" "$tmp/app.zip"
xcrun notarytool submit "$tmp/app.zip" --key "$key" --key-id "$ASC_KEY_ID" --issuer "$ASC_ISSUER_ID" --wait
rm -rf "$tmp"
xcrun stapler staple "$app"
