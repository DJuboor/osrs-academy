#!/usr/bin/env bash
# TestFlight, as the other apps' recipes do it: the app built for a phone (build.sh, development-signed), its build
# number the time, its App Store icon compiled into an asset catalog, wrapped as the archive Xcode would make, then
# signed for the store and uploaded by xcodebuild with the App Store Connect API key: ASC_KEY_ID, ASC_ISSUER_ID and
# ~/.appstoreconnect/private_keys/AuthKey_<id>.p8. The team's internal testers get it once Apple has processed it.
# Needs the app's record in App Store Connect (bundle id: config.yaml's ios_app_id) and target/config.json (just ios testflight).
# DESTINATION=export makes the signed .ipa without uploading it. Each upload's world is recorded in target/testflight.jsonl
# (its number, AcademyDomain, AcademyWorldAddress, commit): tfpublic.py submit takes only a build recorded with a domain.
set -euo pipefail
cd "$(dirname "$0")/.."
uv run -q --script ../deploy/config.py login-key-check # a public host's build carries its own login key
: "${ASC_KEY_ID:?set ASC_KEY_ID (the App Store Connect API key id)}" "${ASC_ISSUER_ID:?set ASC_ISSUER_ID}"
key="$HOME/.appstoreconnect/private_keys/AuthKey_${ASC_KEY_ID}.p8"
[ -f "$key" ] || { echo "no $key"; exit 1; }
team=$(security find-certificate -c "Apple Development" -p | openssl x509 -noout -subject | sed -E 's/.*OU *= *([A-Z0-9]{10}).*/\1/')
[ ${#team} = 10 ] || { echo "no Apple Development certificate in the keychain"; exit 1; }
out="${TMPDIR:-/tmp}/rsios-testflight" # outside iCloud's Desktop: it marks an .app with attributes codesign refuses
rm -rf "$out" && mkdir -p "$out"
app="$out/rsios.app"
ARCH=arm64 OUT="$app" scripts/build.sh -signidentity "Apple Development" -provisioningprofile "iOS Team Provisioning Profile: *"

# the store wants its 1024-point icon in a compiled asset catalog (Assets.car), named by CFBundleIconName
mkdir -p "$out/Assets.xcassets/AppIcon.appiconset"
"${ACADEMY_JAVA_HOME:-$(/usr/libexec/java_home -v 21)}/bin/java" tools/Icon.java "$out/icons" "$out/Assets.xcassets/AppIcon.appiconset/icon-1024.png"
cat > "$out/Assets.xcassets/AppIcon.appiconset/Contents.json" <<'JSON'
{"images": [{"filename": "icon-1024.png", "idiom": "universal", "platform": "ios", "size": "1024x1024"}], "info": {"author": "xcode", "version": 1}}
JSON
xcrun actool "$out/Assets.xcassets" --compile "$app" --platform iphoneos --minimum-deployment-target 16.0 \
  --target-device iphone --target-device ipad --app-icon AppIcon --output-partial-info-plist "$out/icons.plist" >/dev/null
for k in CFBundleIcons 'CFBundleIcons~ipad'; do plutil -remove "$k" "$app/Info.plist"; done # actool's, which name the catalog
/usr/libexec/PlistBuddy -c "Merge $out/icons.plist" "$app/Info.plist" >/dev/null
version=$(date +%Y%m%d%H%M)
plutil -replace CFBundleVersion -string "$version" "$app/Info.plist"
# exempt, so no export question: its encryption is for authentication only (the login block's RSA, the ISAAC stream
# over packet opcodes) plus standard TLS for its https requests; nothing proprietary, nothing encrypting the game's data
plutil -replace ITSAppUsesNonExemptEncryption -bool NO "$app/Info.plist"

# the archive Xcode makes, around the app
archive="$out/rsios.xcarchive"
mkdir -p "$archive/Products/Applications"
cp -R "$app" "$archive/Products/Applications/"
short=$(plutil -extract CFBundleShortVersionString raw "$app/Info.plist")
cat > "$archive/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>ApplicationProperties</key><dict>
    <key>ApplicationPath</key><string>Applications/rsios.app</string>
    <key>CFBundleIdentifier</key><string>$(plutil -extract CFBundleIdentifier raw "$app/Info.plist")</string>
    <key>CFBundleShortVersionString</key><string>$short</string>
    <key>CFBundleVersion</key><string>$version</string>
    <key>SigningIdentity</key><string>Apple Development</string>
    <key>Team</key><string>$team</string>
  </dict>
  <key>ArchiveVersion</key><integer>2</integer>
  <key>CreationDate</key><date>$(date -u +%Y-%m-%dT%H:%M:%SZ)</date>
  <key>Name</key><string>rsios</string>
  <key>SchemeName</key><string>rsios</string>
</dict></plist>
PLIST
cat > "$out/export.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>method</key><string>app-store-connect</string>
  <key>destination</key><string>${DESTINATION:-upload}</string>
  <key>signingStyle</key><string>automatic</string>
  <key>teamID</key><string>$team</string>
  <key>uploadSymbols</key><false/>
  <key>manageAppVersionAndBuildNumber</key><false/>
</dict></plist>
PLIST
xcodebuild -exportArchive -archivePath "$archive" -exportOptionsPlist "$out/export.plist" -exportPath "$out/export" \
  -allowProvisioningUpdates -authenticationKeyPath "$key" -authenticationKeyID "$ASC_KEY_ID" -authenticationKeyIssuerID "$ASC_ISSUER_ID"
commit=$(unzip -p ../client/target/client-1.0.0-classes.jar academy-build.txt 2>/dev/null || echo '?')
if [ "${DESTINATION:-upload}" = upload ]; then
  BUILD="$version" COMMIT="$commit" DOMAIN="$(plutil -extract AcademyDomain raw "$app/Info.plist")" ADDRESS="$(plutil -extract AcademyWorldAddress raw "$app/Info.plist")" \
    /usr/bin/python3 -c 'import json, os; print(json.dumps({"build": os.environ["BUILD"], "domain": os.environ["DOMAIN"], "address": os.environ["ADDRESS"], "commit": os.environ["COMMIT"]}))' >> target/testflight.jsonl
  echo "build $version ($commit) uploaded: it shows in App Store Connect's TestFlight once Apple has processed it"
else
  echo "build $version ($commit): $out/export/rsios.ipa"
fi
