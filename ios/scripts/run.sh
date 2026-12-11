#!/usr/bin/env bash
# Install target/rsios.app on a headless simulator (the device "rs-academy", made on first use; no Simulator window is
# opened) and start it. A new device's first boot takes minutes: install waits for it.
# ACADEMY_PROPS goes to the app as system properties: ACADEMY_PROPS='academy.driver=5300;academy.log=/tmp/rsios/app.log' turns the
# client's test driver on at this Mac's [::1]:5300 (IPv6 loopback) and sends the app's output to that file.
# shot.sh takes the screen, upright.
set -euo pipefail
cd "$(dirname "$0")/.."
[ -s target/sim.udid ] || { # this tree's own device, so nobody else's simulator is touched
  xcrun simctl list devices | grep "rs-academy" | grep -oE "[0-9A-F-]{36}" | head -1 > target/sim.udid
  [ -s target/sim.udid ] || xcrun simctl create rs-academy com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro > target/sim.udid
}
U=$(cat target/sim.udid) id=$(uv run -q --script ../deploy/config.py get ios_app_id)
xcrun simctl list devices | grep "$U" | grep -q Booted || xcrun simctl boot "$U"
xcrun simctl terminate "$U" "$id" 2>/dev/null || true
xcrun simctl install "$U" target/rsios.app
SIMCTL_CHILD_ACADEMY_PROPS="${ACADEMY_PROPS:-}" xcrun simctl launch "$U" "$id"
