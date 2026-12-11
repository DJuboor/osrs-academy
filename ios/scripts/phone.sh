#!/usr/bin/env bash
# phone.sh [device] [world]: the app on your own iPhone from a clone, signed by your own Apple ID (`just ios phone`),
# on the public worlds (osrs-academy.org: public.json, with their login key) unless a world of config.yaml is named.
# Written for someone who has never built an app: each step checks what it needs and says plainly what to do when it is
# missing, then stops; run it again after. A free Apple ID will do: its apps open for seven days, then this command
# again renews them. An app identifier belongs to one Apple team, so the app gets one of your team's own:
# org.osrs-academy.client.<team>, or IOS_APP_ID. IOS_TEAM names the team when the keychain has no certificate yet.
set -euo pipefail
cd "$(dirname "$0")/.."
device=${1:-} world=${2:-osrs-academy}
step() { printf '\n== %s\n' "$1"; }
stop() { printf '\n%s\n\nThen run the same command again.\n' "$1" >&2; exit 1; }

step "1/6 Xcode"
case "$(xcode-select -p 2>/dev/null || true)" in
  *.app/Contents/Developer) ;;
  *) stop "Xcode is needed. It is free: open the App Store on this Mac, search for Xcode, click Get, and wait for it to
download (it is large). Open Xcode once and let it finish installing. If Xcode is installed already, run:
  sudo xcode-select -s /Applications/Xcode.app" ;;
esac
xcodebuild -checkFirstLaunchStatus >/dev/null 2>&1 || stop "Open Xcode once and let it finish installing its components."
xcodebuild -showsdks 2>/dev/null | grep -q iphoneos || stop "Xcode has no iOS support yet: in Xcode, Settings > Components, get iOS."

step "2/6 Java 21 and Maven"
/usr/libexec/java_home -v 21 >/dev/null 2>&1 || stop "Java 21 is needed. With Homebrew (https://brew.sh): brew install --cask temurin@21"
command -v mvn >/dev/null || stop "Maven is needed. With Homebrew (https://brew.sh): brew install maven"

step "3/6 Your Apple ID in Xcode"
team=${IOS_TEAM:-$(security find-certificate -c "Apple Development" -p 2>/dev/null | openssl x509 -noout -subject 2>/dev/null | sed -E 's/.*OU *= *([A-Z0-9]{10}).*/\1/' || true)}
[ ${#team} = 10 ] || stop "Sign Xcode in to your Apple ID (a free one will do): Xcode > Settings > Accounts > + (bottom
left) > Apple ID, and sign in. Then select the account, click Manage Certificates..., click + and choose Apple
Development, then Done."
export IOS_TEAM=$team IOS_APP_ID=${IOS_APP_ID:-org.osrs-academy.client.$(echo "$team" | tr A-Z a-z)}
echo "team $team, app $IOS_APP_ID"

step "4/6 The iPhone"
list=$(mktemp)
xcrun devicectl list devices --json-output "$list" >/dev/null 2>&1 || true
# the phone named, else the one on a cable: its identifier and its Developer Mode
read -r device mode < <(/usr/bin/python3 -c 'import json, sys
try:
    ds = json.load(open(sys.argv[1]))["result"]["devices"]
except (OSError, ValueError, KeyError):
    ds = []
name = sys.argv[2]
pick = [d for d in ds if name and name in (d.get("identifier"), d.get("deviceProperties", {}).get("name"))] if name else \
       [d for d in ds if d.get("connectionProperties", {}).get("transportType") == "wired"]
d = pick[0] if len(pick) == 1 else {}
print(d.get("identifier", "-"), d.get("deviceProperties", {}).get("developerModeStatus", "unknown"))' "$list" "$device")
rm -f "$list"
[ "$device" != - ] || stop "Plug the iPhone into this Mac with a cable, unlock it, and tap Trust when it asks \"Trust This
Computer?\". (More than one phone plugged in: name one, just ios phone \"<its name>\".)"
[ "$mode" = enabled ] || stop "Turn on Developer Mode on the iPhone: Settings > Privacy & Security > Developer Mode (near the
bottom) > on. It restarts; after the restart, unlock it and tap Turn On. If Developer Mode is not in the list, keep the
phone plugged in and unlocked: it appears once Xcode has seen the phone."
echo "phone $device, Developer Mode on"

step "5/6 Building the app (the first build takes several minutes)"
mkdir -p target
if [ "$world" = osrs-academy ]; then
  modulus=$(/usr/bin/python3 -c 'import json; print(json.load(open("public.json"))["login_modulus"])')
  /usr/bin/python3 -c 'import json; c = json.load(open("public.json")); c.pop("login_modulus"); json.dump(c, open("target/config.json", "w"), indent=2)'
else
  modulus=$(uv run -q --script ../deploy/config.py get login_modulus)
  case "$world" in public|friends|tailnet) uv run -q --script ../deploy/config.py friends ;; *) uv run -q --script ../deploy/config.py client "$world" ;; esac \
    | /usr/bin/python3 scripts/worldconfig.py > target/config.json
fi
(cd ../client && ACADEMY_LOGIN_MODULUS="$modulus" env -u JUST_JUSTFILE nice just build)
scripts/provision.sh "$IOS_APP_ID"
out="${TMPDIR:-/tmp}/rsios-device/rsios.app" # outside iCloud's Desktop: it marks an .app with attributes codesign refuses
ARCH=arm64 OUT="$out" nice scripts/build.sh -signidentity "Apple Development" -provisioningprofile "iOS Team Provisioning Profile: $IOS_APP_ID"

step "6/6 Installing and opening it"
xcrun devicectl device install app --device "$device" "$out"
if ! why=$(xcrun devicectl device process launch --device "$device" "$IOS_APP_ID" 2>&1); then
  case "$why" in
    *rust*|*rofile*|*ecurity*|*denied*) stop "Installed, but the iPhone does not trust your Apple ID yet. On the phone: Settings > General >
VPN & Device Management > your Apple ID (under Developer App) > Trust, and confirm. Then open RS Academy from its icon
(running this command again works too)." ;;
    *Locked*|*locked*) stop "Installed; unlock the iPhone and open RS Academy from its icon." ;;
    *) printf 'Installed; it did not open by itself (%s). Open RS Academy from its icon.\n' "$(echo "$why" | tail -n 1)" ;;
  esac
fi
echo "RS Academy is on the phone. With a free Apple ID it opens for seven days: run just ios phone again to renew it."
