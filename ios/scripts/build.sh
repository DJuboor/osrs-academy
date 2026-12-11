#!/usr/bin/env bash
# The iPhone client for the simulator: the AWT stand-in (awt/), the host app (src/), and the desktop client's own
# classes, compiled ahead of time by MobiVM into target/rsios.app. Needs ../client/target/client-1.0.0-classes.jar (just client build)
# and target/config.json (the world to connect to: `just ios build` writes both). The first build compiles the runtime
# and the client (about four minutes); later ones only what changed. SOOT_CHECK=N runs soot's own reaching definitions
# beside ours (src/soot/) on every method of at most N units and fails on a difference; ROBOVM_CACHE names another object
# cache than ~/.robovm/cache. ARCH=arm64 OUT=target/device/rsios.app builds for a phone (signing options as arguments).
set -euo pipefail
cd "$(dirname "$0")/.."
. scripts/classes.sh
# a public host's build carries its own login key, never 2009scape's published one
uv run -q --script ../deploy/config.py login-key-check
rm -rf target/host target/soot && mkdir -p target/host target/soot/soot/toolkits/scalar
javac -source 11 -target 11 -XDstringConcat=inline -Xlint:-options -nowarn --limit-modules java.base \
  -cp "$ios:$rt:$R/lib/robovm-bro-bridge.jar:target/awt:../client/target/client-1.0.0-classes.jar:$libs" -d target/host src/academy/ios/*.java
# soot's own SmartLocalDefs under another name (the same length, so its class files only need the bytes changed)
for c in 'SmartLocalDefs' 'SmartLocalDefs$LocalDefsAnalysis'; do
  unzip -p "$compiler" "soot/toolkits/scalar/$c.class" | LC_ALL=C sed 's/SmartLocalDefs/XmartLocalDefs/g' > "target/soot/soot/toolkits/scalar/${c/Smart/Xmart}.class"
done
javac -nowarn -cp "target/soot:$compiler" -d target/soot src/soot/toolkits/scalar/SmartLocalDefs.java
# the login screen's art: the repository's (../client/title), or RS_INSTALL_DIR's installed desktop client's when set
# (never its saved login); without either the login is the game's own title picture and a plain box
art="${RS_INSTALL_DIR:+$RS_INSTALL_DIR/title}"; art="${art:-../client/title}"
rm -rf target/title-art && mkdir -p target/title-art
for f in "$art"/*.png "$art/sprites.json"; do [ -f "$f" ] && cp "$f" target/title-art/; done
# the icon: the desktop client's star, drawn large
rm -rf target/icon && java tools/Icon.java target/icon
out="${OUT:-target/rsios.app}"
rm -rf "$out"
# the app's identifier, IOS_APP_ID or config.yaml's ios_app_id (one Apple team owns an identifier)
sed "s/@APP_ID@/${IOS_APP_ID:-$(uv run -q --script ../deploy/config.py get ios_app_id)}/" Info.plist.xml > target/Info.plist.xml
# the world it was built for, stamped where testflight.sh and a look at the .app find it: AcademyDomain (config.yaml's
# `domain`, empty at home) and AcademyWorldAddress (the address its config.json dials)
plutil -insert AcademyDomain -string "$(uv run -q --script ../deploy/config.py get domain)" target/Info.plist.xml
plutil -insert AcademyWorldAddress -string "$(/usr/bin/python3 -c 'import json; print(json.load(open("target/config.json"))["ip_address"])')" target/Info.plist.xml
java -Xss4m -Xmx4g -Dacademy.soot.check="${SOOT_CHECK:-0}" -cp "target/soot:$compiler" org.robovm.compiler.AppCompiler \
  ${ROBOVM_CACHE:+-cache "$ROBOVM_CACHE"} -target ios -os ios -arch "${ARCH:-arm64-simulator}" -bcp target/awt:target/awt-stubs \
  -cp "target/host:$client:$libs:$ios" -config robovm.xml -resources "target/config.json:target/icon/*.png:PrivacyInfo.xcprivacy" -plist target/Info.plist.xml -o rsios -d "$out" "$@" academy.ios.Main
